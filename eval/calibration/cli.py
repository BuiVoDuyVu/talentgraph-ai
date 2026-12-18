"""Run offline calibration and synthetic fairness checks against verified bundles."""

from __future__ import annotations

import argparse
from dataclasses import dataclass
import json
from pathlib import Path
import tempfile
import time
from typing import Any, Mapping

from eval.dataset.builder import DATASET_PRESETS, DatasetBuildConfig, _read_verified_corpus, build_labeled_dataset
from eval.experiments.cli import (
    _preflight_output_json,
    _read_verified_queries_jsonl,
    _verify_qrels_against_authorized_corpus,
)
from eval.experiments.retrievers import AuthorizedDoc, build_authorized_split_corpus
from eval.metrics.cli import _safe_stderr, _validate_strict_path, load_verified_dataset_split, write_metrics_report_atomic
from eval.synthetic.cli import DEFAULT_TAXONOMY, REPO_ROOT
from eval.synthetic.generator import MAX_SEED, GeneratorConfig, generate_dataset
from eval.synthetic.taxonomy import LoadedTaxonomy, load_taxonomy
from eval.taxonomy.benchmark import EVAL1_PATH
from eval.taxonomy.normalizer import CompiledTaxonomy, compile_taxonomy

from . import CALIBRATION_VERSION
from .calibrator import (
    BASELINE_WEIGHTS,
    GRID_STEPS,
    PreparedSplit,
    calibrate,
    evaluate_held_out,
    prepare_split,
    validate_text_controls,
)
from .fairness import audit_authorized_texts, audit_fairness, audit_stage1

DEFAULT_SEED = 20260601
SPLIT_COUNTS = {"calibration": 16, "held_out": 32}


@dataclass(frozen=True)
class Inputs:
    preset: str
    seed: int
    step: int

    def __post_init__(self) -> None:
        if not isinstance(self.preset, str) or self.preset not in DATASET_PRESETS:
            raise ValueError("Invalid preset")
        if type(self.seed) is not int or not 0 <= self.seed <= MAX_SEED:
            raise ValueError("Invalid seed")
        if type(self.step) is not int or self.step not in GRID_STEPS:
            raise ValueError("Invalid grid step")


@dataclass(frozen=True)
class Corpus:
    manifest: dict[str, Any]
    jobs: list[dict[str, Any]]
    profiles: list[dict[str, Any]]
    sidecar: dict[str, dict[str, Any]]
    cv_samples: list[dict[str, Any]]


@dataclass(frozen=True)
class SplitRows:
    name: str
    queries: list[dict[str, Any]]
    qrels: dict[str, dict[str, int]]
    jobs: list[AuthorizedDoc]
    profiles: list[AuthorizedDoc]


class OfflineArgumentParser(argparse.ArgumentParser):
    def error(self, message: str) -> None:
        self.exit(2, "Error: invalid arguments. Use --help for supported options.\n")


def build_parser() -> argparse.ArgumentParser:
    parser = OfflineArgumentParser(prog="python -B -m eval.calibration.cli", allow_abbrev=False)
    parser.add_argument("--preset", choices=sorted(DATASET_PRESETS), default="small")
    parser.add_argument("--seed", type=int, default=DEFAULT_SEED)
    parser.add_argument("--step", type=int, choices=GRID_STEPS, default=10)
    parser.add_argument("--corpus-dir")
    parser.add_argument("--dataset-dir")
    parser.add_argument("--output-json")
    return parser


def _generate_bundles(root: Path, cfg: Inputs) -> tuple[Path, Path]:
    corpus_dir, dataset_dir = root / "corpus", root / "dataset"
    profiles, jobs, cvs = DATASET_PRESETS[cfg.preset]
    generate_dataset(GeneratorConfig(
        seed=cfg.seed, profiles=profiles, jobs=jobs, cv_samples_per_category=cvs,
        taxonomy_path=DEFAULT_TAXONOMY, output_dir=corpus_dir, repo_root=REPO_ROOT,
    ))
    build_labeled_dataset(DatasetBuildConfig(
        seed=cfg.seed, preset=cfg.preset, taxonomy_path=DEFAULT_TAXONOMY,
        output_dir=dataset_dir, corpus_dir=corpus_dir, repo_root=REPO_ROOT,
    ))
    return corpus_dir, dataset_dir


def _verify_inputs(
    cfg: Inputs, corpus_dir: Path, dataset_dir: Path, taxonomy: LoadedTaxonomy,
) -> tuple[Corpus, dict[str, Any], dict[str, SplitRows]]:
    corpus = Corpus(*_read_verified_corpus(
        corpus_dir, expected_seed=cfg.seed, expected_preset=cfg.preset,
        expected_taxonomy_version=taxonomy.version, expected_taxonomy_sha256=taxonomy.sha256_hex,
    ))
    manifest, init_qrels, init_meta = load_verified_dataset_split(dataset_dir, split="calibration")
    hold_manifest, hold_qrels, hold_meta = load_verified_dataset_split(dataset_dir, split="held_out")
    if manifest != hold_manifest:
        raise ValueError("Verified dataset changed between split reads")
    _verify_provenance(manifest, cfg, taxonomy, corpus.manifest)
    # The helper hashes the exact query bytes it parses against this verified manifest.
    _validate_strict_path(dataset_dir / "queries.jsonl", label="queries.jsonl")
    queries = _read_verified_queries_jsonl(dataset_dir, manifest)
    return corpus, manifest, {
        "calibration": _collect_split(corpus, taxonomy, queries, "calibration", init_qrels, init_meta),
        "held_out": _collect_split(corpus, taxonomy, queries, "held_out", hold_qrels, hold_meta),
    }


def _verify_provenance(
    manifest: Mapping[str, Any], cfg: Inputs, taxonomy: LoadedTaxonomy, corpus_manifest: Mapping[str, Any],
) -> None:
    expected = {
        "corpusBundleSha256": corpus_manifest["bundleSha256"],
        "seed": cfg.seed,
        "preset": cfg.preset,
        "taxonomyVersion": taxonomy.version,
        "taxonomySha256": taxonomy.sha256_hex,
    }
    if any(manifest.get(key) != value for key, value in expected.items()):
        raise ValueError("Dataset provenance disagrees with verified inputs")


def _collect_split(
    corpus: Corpus, taxonomy: LoadedTaxonomy, queries: list[dict[str, Any]], split: str,
    qrels: dict[str, dict[str, int]], meta: dict[str, dict[str, Any]],
) -> SplitRows:
    split_queries = [q for q in queries if q.get("split") == split]
    if len(split_queries) != SPLIT_COUNTS[split] or {q["queryId"] for q in split_queries} != set(qrels):
        raise ValueError("Unexpected query population in evaluation split")
    if any(q.get("taxonomyVersion") != taxonomy.version for q in split_queries):
        raise ValueError("Query taxonomy disagrees with the verified taxonomy")
    scope_by_id = {key: {"split": row["split"], "recordType": row["recordType"]}
                   for key, row in corpus.sidecar.items()}
    jobs, profiles = build_authorized_split_corpus(
        corpus.jobs, corpus.profiles, scope_by_id, taxonomy.by_id, split=split,
    )
    _verify_qrels_against_authorized_corpus(qrels, meta, jobs, profiles, corpus.profiles)
    return SplitRows(split, split_queries, qrels, jobs, profiles)


def _prepare(rows: SplitRows, corpus: Corpus, taxonomy: CompiledTaxonomy) -> PreparedSplit:
    job_ids = {doc.doc_id for doc in rows.jobs}
    profile_ids = {doc.doc_id for doc in rows.profiles}
    jobs = {row["jobId"]: row for row in corpus.jobs if row["jobId"] in job_ids}
    profiles = {row["profileId"]: row for row in corpus.profiles if row["profileId"] in profile_ids}
    return prepare_split(rows.name, rows.queries, rows.qrels, rows.jobs, rows.profiles, jobs, profiles, taxonomy)


def _split_texts(rows: SplitRows) -> list[str]:
    texts = [doc.authorized_text for doc in (*rows.jobs, *rows.profiles)]
    for query in rows.queries:
        text = query.get("queryText")
        if not isinstance(text, str) or not text.strip():
            raise ValueError("Missing or empty query text")
        validate_text_controls(text)
        texts.append(text)
        location = query.get("location")
        if location is not None:
            validate_text_controls(location)
            texts.append(location)
    return texts


def _metric_delta(baseline: Mapping[str, Any], calibrated: Mapping[str, Any]) -> dict[str, Any]:
    return {
        key: _metric_delta(value, calibrated[key]) if isinstance(value, dict) else calibrated[key] - value
        for key, value in baseline.items() if key != "queryCount"
    }


def _held_out_report(baseline: dict[str, Any], calibrated: dict[str, Any], weights: tuple[int, ...]) -> dict[str, Any]:
    delta = _metric_delta(baseline["macro"], calibrated["macro"])
    primary = delta["ndcgAtK"]["10"]
    return {
        "split": "held_out", "queryCount": SPLIT_COUNTS["held_out"], "evaluatedConfigurations": 2,
        "baseline": {"weights": BASELINE_WEIGHTS, "metrics": baseline},
        "calibrated": {"weights": weights, "metrics": calibrated},
        "delta": {"macro": delta, "byTaskType": _metric_delta(baseline["byTaskType"], calibrated["byTaskType"])},
        "ndcgAt10Outcome": "improved" if primary > 0 else "regressed" if primary < 0 else "matched",
    }


def _run(cfg: Inputs, corpus_dir: Path, dataset_dir: Path) -> dict[str, Any]:
    taxonomy = load_taxonomy(DEFAULT_TAXONOMY)
    eval1 = compile_taxonomy(EVAL1_PATH)
    corpus, manifest, splits = _verify_inputs(cfg, corpus_dir, dataset_dir, taxonomy)
    audit = audit_authorized_texts([*_split_texts(splits["calibration"]), *_split_texts(splits["held_out"])])
    calibration = _prepare(splits["calibration"], corpus, eval1)
    held = _prepare(splits["held_out"], corpus, eval1)
    selection = calibrate(calibration, step=cfg.step)
    result = evaluate_held_out(held, selection.weights)
    return {
        "actualRuntimeSpendUsd": 0.0, "offlineEvaluationOnly": True,
        "calibrationVersion": CALIBRATION_VERSION, "preset": cfg.preset, "seed": cfg.seed,
        "corpusBundleSha256": corpus.manifest["bundleSha256"], "datasetBundleSha256": manifest["bundleSha256"],
        "taxonomySha256": taxonomy.sha256_hex, "eval1TaxonomySha256": eval1.sha256_hex,
        "calibration": {
            "split": "calibration", "queryCount": SPLIT_COUNTS["calibration"], "heldOutUsed": False,
            "step": cfg.step, "candidateCount": selection.candidate_count,
            "selectedWeights": selection.weights, "metrics": selection.metrics,
        },
        "heldOut": _held_out_report(result.baseline.metrics, result.calibrated.metrics, selection.weights),
        "fairness": {
            "authorizedTextAudit": audit, "rankingAudit": audit_fairness(held, result, selection.weights, corpus.sidecar),
            "stage1": audit_stage1(corpus.cv_samples),
        },
    }


def execute_calibration(
    *, preset: str = "small", seed: int = DEFAULT_SEED, step: int = 10,
    corpus_dir: Path | str | None = None, dataset_dir: Path | str | None = None,
) -> dict[str, Any]:
    cfg = Inputs(preset, seed, step)
    if corpus_dir is not None and dataset_dir is not None:
        return _run(cfg, _validate_strict_path(corpus_dir, label="corpus_dir"),
                    _validate_strict_path(dataset_dir, label="dataset_dir"))
    if corpus_dir is not None or dataset_dir is not None:
        raise ValueError("Both corpus and dataset directories are required together")
    with tempfile.TemporaryDirectory(prefix="tg042-inputs-") as directory:
        return _run(cfg, *_generate_bundles(Path(directory), cfg))


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    start = time.perf_counter()
    try:
        if args.output_json is not None:
            _preflight_output_json(args.output_json, repo_root=REPO_ROOT)
        report = execute_calibration(preset=args.preset, seed=args.seed, step=args.step,
                                     corpus_dir=args.corpus_dir, dataset_dir=args.dataset_dir)
        if args.output_json is not None:
            _preflight_output_json(args.output_json, repo_root=REPO_ROOT)
            write_metrics_report_atomic(report, args.output_json, repo_root=REPO_ROOT)
        print(json.dumps({"actualRuntimeSpendUsd": 0.0, "elapsedSeconds": round(time.perf_counter() - start, 3),
                          "preset": args.preset, "selectedWeights": report["calibration"]["selectedWeights"]},
                         ensure_ascii=True, allow_nan=False, sort_keys=True))
    except (ValueError, OSError, RuntimeError):
        _safe_stderr("Error: calibration failed. Check arguments, verified inputs, or output path.")
        return 2
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

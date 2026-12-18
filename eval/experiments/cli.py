"""Offline deterministic CLI for TG-041 Comparable Ranking Experiments & Stage 1 Ablation."""

from __future__ import annotations

import argparse
from contextlib import ExitStack
import hashlib
import json
from pathlib import Path
import tempfile
import time
from typing import Any, Mapping

from eval.dataset.builder import (
    DATASET_PRESETS,
    MAX_JSONL_BYTES,
    DatasetBuildConfig,
    _read_bounded_bytes,
    _read_verified_corpus,
    _require_dict,
    _require_int,
    _strict_json_loads,
    build_labeled_dataset,
)
from eval.metrics.cli import (
    _safe_stderr,
    _validate_strict_path,
    load_verified_dataset_split,
    write_metrics_report_atomic,
)
from eval.metrics.ranking import VALID_SPLITS
from eval.synthetic.cli import DEFAULT_TAXONOMY, REPO_ROOT
from eval.synthetic.generator import MAX_SEED, GeneratorConfig, generate_dataset
from eval.synthetic.taxonomy import load_taxonomy
from eval.taxonomy.benchmark import EVAL1_PATH, _is_within_dir
from eval.taxonomy.normalizer import compile_taxonomy
from . import EXPERIMENTS_VERSION
from .retrievers import (
    DEFAULT_POOL_SIZE,
    RRF_ABLATION_KS,
    AuthorizedDoc,
    build_authorized_split_corpus,
    run_ranking_experiments,
)
from .stage1_ablation import run_stage1_ablation


def _read_verified_queries_jsonl(dataset_dir: Path, ds_manifest: Mapping[str, Any]) -> list[dict[str, Any]]:
    """Read queries.jsonl while verifying raw bytes, record count, and SHA-256 against manifest (no TOCTOU)."""
    files = ds_manifest.get("files")
    if not isinstance(files, list):
        raise ValueError("Dataset manifest missing files list")
    q_entry: dict[str, Any] | None = None
    for item in files:
        if isinstance(item, dict) and item.get("path") == "queries.jsonl":
            q_entry = item
            break
    if q_entry is None:
        raise ValueError("Dataset manifest missing queries.jsonl entry")
    expected_bytes = _require_int(q_entry, "bytes", "manifest.files[queries.jsonl]")
    expected_records = _require_int(q_entry, "records", "manifest.files[queries.jsonl]")
    if expected_bytes < 0 or expected_records < 0:
        raise ValueError("Dataset manifest queries.jsonl has negative bytes/records")
    expected_sha = q_entry.get("sha256")
    if not isinstance(expected_sha, str) or len(expected_sha) != 64:
        raise ValueError("Dataset manifest queries.jsonl missing valid sha256")

    raw = _read_bounded_bytes(dataset_dir / "queries.jsonl", max_bytes=MAX_JSONL_BYTES, label="queries.jsonl")
    if len(raw) != expected_bytes:
        raise ValueError("queries.jsonl byte length changed since manifest verification")
    if hashlib.sha256(raw).hexdigest() != expected_sha:
        raise ValueError("queries.jsonl SHA-256 mismatch against verified dataset manifest")
    try:
        text = raw.decode("utf-8")
    except UnicodeDecodeError as exc:
        raise ValueError("queries.jsonl is not valid UTF-8") from exc

    rows: list[dict[str, Any]] = []
    for idx, line in enumerate(text.splitlines()):
        rows.append(
            _require_dict(_strict_json_loads(line, label=f"queries.jsonl:{idx + 1}"), f"queries.jsonl:{idx + 1}")
        )
    if len(rows) != expected_records:
        raise ValueError("queries.jsonl record count disagrees with dataset manifest")
    return rows


def _verify_qrels_against_authorized_corpus(
    queries_qrels: Mapping[str, Mapping[str, int]],
    query_meta: Mapping[str, Mapping[str, Any]],
    job_docs: list[AuthorizedDoc],
    profile_docs: list[AuthorizedDoc],
    profiles: list[dict[str, Any]],
) -> None:
    """Fail closed if any qrel references an opted-out profile or a document outside the authorized split."""
    authorized_job_ids = {d.doc_id for d in job_docs}
    authorized_profile_ids = {d.doc_id for d in profile_docs}
    opted_out_ids = {
        p["profileId"]
        for p in profiles
        if isinstance(p, Mapping) and p.get("discoveryOptIn") is False and isinstance(p.get("profileId"), str)
    }

    for qid, qrel_map in queries_qrels.items():
        meta = query_meta.get(qid)
        if not isinstance(meta, Mapping):
            raise ValueError(f"Missing query metadata for {qid!r}")
        task_type = meta.get("taskType")
        if task_type == "JOB_SEARCH":
            allowed = authorized_job_ids
        elif task_type == "PROFILE_SEARCH":
            allowed = authorized_profile_ids
        else:
            raise ValueError(f"Invalid taskType in query metadata for {qid!r}: {task_type!r}")
        for doc_id in qrel_map.keys():
            if task_type == "PROFILE_SEARCH" and doc_id in opted_out_ids:
                raise ValueError(f"Dataset qrel references opted-out profile {doc_id!r} for query {qid!r}")
            if doc_id not in allowed:
                raise ValueError(
                    f"Dataset qrel references unauthorized or cross-split document {doc_id!r} for query {qid!r}"
                )


def execute_experiment_suite(
    *,
    preset: str = "small",
    seed: int = 20260601,
    split: str = "held_out",
    corpus_dir: Path | str | None = None,
    dataset_dir: Path | str | None = None,
    taxonomy_path: Path | str = DEFAULT_TAXONOMY,
    eval1_path: Path | str = EVAL1_PATH,
    pool_size: int = DEFAULT_POOL_SIZE,
    repo_root: Path | None = None,
) -> tuple[dict[str, Any], dict[str, Any]]:
    """Run full comparable TG-041 ranking + Stage 1 ablation suite deterministically.

    Returns (deterministic_report, runtime_telemetry).
    """
    if not isinstance(preset, str) or preset not in DATASET_PRESETS:
        raise ValueError(f"preset must be one of {sorted(DATASET_PRESETS.keys())}, got {preset!r}")
    if not isinstance(seed, int) or isinstance(seed, bool) or not (0 <= seed <= MAX_SEED):
        raise ValueError(f"seed must be an integer in [0, {MAX_SEED}], got {seed!r}")
    if not isinstance(split, str) or split not in VALID_SPLITS:
        raise ValueError(f"split must be one of {sorted(VALID_SPLITS)}, got {split!r}")
    if not isinstance(pool_size, int) or isinstance(pool_size, bool) or not (10 <= pool_size <= 2_000):
        raise ValueError(f"pool_size must be an integer in [10, 2000], got {pool_size!r}")
    if (corpus_dir is None) != (dataset_dir is None):
        raise ValueError("Provide both --corpus-dir and --dataset-dir together, or omit both")

    safe_tax = _validate_strict_path(taxonomy_path, label="taxonomy_path")
    safe_eval1 = _validate_strict_path(eval1_path, label="eval1_path")
    base_taxonomy = load_taxonomy(safe_tax)
    eval1_taxonomy = compile_taxonomy(safe_eval1)
    effective_root = repo_root or REPO_ROOT

    t0 = time.perf_counter()
    with ExitStack() as stack:
        if corpus_dir is not None and dataset_dir is not None:
            resolved_corpus = _validate_strict_path(corpus_dir, label="corpus_dir")
            resolved_dataset = _validate_strict_path(dataset_dir, label="dataset_dir")
        else:
            tmp_base = Path(stack.enter_context(tempfile.TemporaryDirectory(prefix="tg041-exp-")))
            resolved_corpus = tmp_base / "corpus"
            resolved_dataset = tmp_base / "dataset"
            profiles_n, jobs_n, cv_n = DATASET_PRESETS[preset]
            generate_dataset(
                GeneratorConfig(
                    seed=seed,
                    profiles=profiles_n,
                    jobs=jobs_n,
                    cv_samples_per_category=cv_n,
                    taxonomy_path=safe_tax,
                    output_dir=resolved_corpus,
                    repo_root=effective_root,
                )
            )
            build_labeled_dataset(
                DatasetBuildConfig(
                    seed=seed,
                    preset=preset,
                    taxonomy_path=safe_tax,
                    output_dir=resolved_dataset,
                    corpus_dir=resolved_corpus,
                    repo_root=effective_root,
                )
            )

        corpus_manifest, jobs, profiles, sidecar_by_id, cv_samples = _read_verified_corpus(
            resolved_corpus,
            expected_seed=seed,
            expected_preset=preset,
            expected_taxonomy_version=base_taxonomy.version,
            expected_taxonomy_sha256=base_taxonomy.sha256_hex,
        )
        ds_manifest, queries_qrels, query_meta = load_verified_dataset_split(resolved_dataset, split=split)
        if ds_manifest.get("corpusBundleSha256") != corpus_manifest["bundleSha256"]:
            raise ValueError("Dataset corpusBundleSha256 does not match verified corpus manifest bundleSha256")
        if ds_manifest.get("seed") != seed or ds_manifest.get("preset") != preset:
            raise ValueError("Dataset manifest seed/preset disagrees with requested experiment configuration")
        if (
            ds_manifest.get("taxonomyVersion") != base_taxonomy.version
            or ds_manifest.get("taxonomySha256") != base_taxonomy.sha256_hex
        ):
            raise ValueError("Dataset manifest taxonomy disagrees with requested taxonomy")

        all_queries = _read_verified_queries_jsonl(resolved_dataset, ds_manifest)

    split_queries = [q for q in all_queries if q.get("split") == split]
    job_docs, profile_docs = build_authorized_split_corpus(
        jobs, profiles, sidecar_by_id, base_taxonomy.by_id, split=split
    )
    _verify_qrels_against_authorized_corpus(queries_qrels, query_meta, job_docs, profile_docs, profiles)

    ranking_report = run_ranking_experiments(
        split_queries,
        queries_qrels,
        query_meta,
        job_docs,
        profile_docs,
        eval1_taxonomy,
        pool_size=pool_size,
        ks=(5, 10),
        rrf_ks=RRF_ABLATION_KS,
    )
    stage1_report, stage1_latency = run_stage1_ablation(cv_samples, split=split)
    total_ms = round((time.perf_counter() - t0) * 1000.0, 2)

    deterministic_report: dict[str, Any] = {
        "actualRuntimeSpendUsd": 0.0,
        "corpusBundleSha256": corpus_manifest["bundleSha256"],
        "datasetBundleSha256": ds_manifest["bundleSha256"],
        "eval1TaxonomySha256": eval1_taxonomy.sha256_hex,
        "eval1TaxonomyVersion": eval1_taxonomy.version,
        "experimentsVersion": EXPERIMENTS_VERSION,
        "preset": preset,
        "ranking": ranking_report,
        "seed": seed,
        "split": split,
        "stage1Ablation": stage1_report,
        "taxonomySha256": base_taxonomy.sha256_hex,
        "taxonomyVersion": base_taxonomy.version,
    }
    runtime_telemetry: dict[str, Any] = {
        "stage1LatencyMs": stage1_latency,
        "totalElapsedMs": total_ms,
    }
    return deterministic_report, runtime_telemetry


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -B -m eval.experiments.cli",
        description="Run deterministic TG-041 ranking experiments and Stage 1 quality-gate ablation.",
    )
    parser.add_argument("--preset", choices=sorted(DATASET_PRESETS.keys()), default="small")
    parser.add_argument("--seed", type=int, default=20260601)
    parser.add_argument("--split", choices=sorted(VALID_SPLITS), default="held_out")
    parser.add_argument("--pool-size", type=int, default=DEFAULT_POOL_SIZE)
    parser.add_argument("--corpus-dir", type=str, default=None)
    parser.add_argument("--dataset-dir", type=str, default=None)
    parser.add_argument("--output-json", type=str, default=None)
    return parser


def _preflight_output_json(output_path: str, *, repo_root: Path) -> None:
    if not output_path or not output_path.strip():
        raise ValueError("--output-json must not be empty when specified")
    resolved = _validate_strict_path(output_path, label="output_path")
    if resolved == resolved.parent:
        raise ValueError(f"Refusing filesystem root as output_path: {resolved}")
    if resolved.exists() and resolved.is_dir():
        raise ValueError(f"output_path must be a file path, not a directory: {resolved}")
    for ancestor in resolved.parents:
        if ancestor.exists() and not ancestor.is_dir():
            raise ValueError(f"output_path has non-directory ancestor: {ancestor}")
    effective_root = repo_root.resolve()
    allowed_repo_out = (effective_root / "eval" / "out").resolve()
    if _is_within_dir(resolved, effective_root):
        if resolved == allowed_repo_out or not _is_within_dir(resolved, allowed_repo_out):
            raise ValueError(f"Refusing repository output_path outside gitignored eval/out/: {resolved}")


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)

    try:
        if args.output_json is not None:
            _preflight_output_json(args.output_json, repo_root=REPO_ROOT)
        report, telemetry = execute_experiment_suite(
            preset=args.preset,
            seed=args.seed,
            split=args.split,
            corpus_dir=args.corpus_dir,
            dataset_dir=args.dataset_dir,
            pool_size=args.pool_size,
            repo_root=REPO_ROOT,
        )
        if args.output_json is not None:
            write_metrics_report_atomic(report, args.output_json, repo_root=REPO_ROOT)
    except (ValueError, OSError) as exc:
        _safe_stderr(f"Error: {exc}")
        return 2

    stdout_summary = {
        "actualRuntimeSpendUsd": report["actualRuntimeSpendUsd"],
        "corpusBundleSha256": report["corpusBundleSha256"],
        "datasetBundleSha256": report["datasetBundleSha256"],
        "experimentsVersion": EXPERIMENTS_VERSION,
        "prdHypothesisCheck": report["ranking"]["prdHypothesisCheck"],
        "preset": report["preset"],
        "rankingSummary": report["ranking"]["summaryTable"],
        "runtimeTelemetry": telemetry,
        "seed": report["seed"],
        "split": report["split"],
        "stage1Ablation": report["stage1Ablation"]["ablation"],
        "stage1BinaryGate": report["stage1Ablation"]["screeningMetrics"]["binaryGate"],
    }
    print(json.dumps(stdout_summary, ensure_ascii=True, allow_nan=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

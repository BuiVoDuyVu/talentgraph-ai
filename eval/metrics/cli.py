"""Offline deterministic CLI for TG-040 Search Quality Metrics & Stage 1 Screening Evaluator."""

from __future__ import annotations

import argparse
import hashlib
import json
import math
import os
from pathlib import Path
import sys
import tempfile
from typing import Any, Final
import unicodedata

from eval.dataset.builder import (
    MAX_JSONL_BYTES,
    _load_audited_jsonl,
    _read_bounded_bytes,
    _recompute_bundle_sha256,
    _require_dict,
    _require_int,
    _strict_json_loads,
)
from eval.synthetic.cli import REPO_ROOT
from eval.synthetic.generator import MAX_SEED
from eval.taxonomy.benchmark import _is_link_or_junction, _is_within_dir, _validate_safe_path
from . import METRICS_ENGINE_VERSION
from .ranking import (
    VALID_SPLITS,
    _validate_ranked_doc_ids,
    _validate_safe_id,
    dcg_at_k,
    evaluate_ranking_run,
    idcg_at_k,
    ndcg_at_k,
    precision_at_k,
    recall_at_k,
    reciprocal_rank,
)
from .screening import clopper_pearson_interval, evaluate_stage1_screening, wilson_score_interval

SELF_CHECK_TOLERANCE: Final[float] = 1e-12
RUN_ROW_KEYS: Final[frozenset[str]] = frozenset({"queryId", "rankedDocumentIds"})


def _safe_stderr(message: str) -> None:
    safe = message.encode("ascii", "backslashreplace").decode("ascii")
    print(safe, file=sys.stderr)


def _validate_strict_path(raw_path: Path | str, *, label: str) -> Path:
    if isinstance(raw_path, str):
        raw_str = raw_path
    elif isinstance(raw_path, Path):
        if not raw_path.parts:
            raise ValueError(f"{label} must not be empty")
        raw_str = str(raw_path)
    else:
        raise ValueError(f"{label} must be a Path or non-empty string")
    if not raw_str or raw_str != raw_str.strip():
        raise ValueError(f"{label} must be non-empty without leading or trailing whitespace")
    for ch in raw_str:
        if unicodedata.category(ch) in ("Cc", "Cf", "Cs"):
            raise ValueError(f"{label} contains forbidden control, format, or surrogate character")
    if raw_str.startswith(("\\\\", "//", "\\/", "/\\")):
        raise ValueError(f"Refusing extended, device, or UNC path prefix in {label}")
    if "?" in raw_str or "*" in raw_str:
        raise ValueError(f"Refusing wildcard or device-prefix character in {label}")
    # Reject embedded colons (ADS/embedded drive prefixes) and drive-relative Windows paths like 'C:foo'.
    if ":" in raw_str[2:]:
        raise ValueError(f"Refusing embedded colon or drive prefix in {label}")
    if ":" in raw_str[:2]:
        if not (len(raw_str) >= 3 and raw_str[0].isalpha() and raw_str[1] == ":" and raw_str[2] in ("/", "\\")):
            raise ValueError(f"Refusing drive-relative or malformed drive path in {label}")
    probe = Path(raw_str)
    if probe.drive and not probe.root:
        raise ValueError(f"Refusing drive-relative path in {label}")
    resolved = _validate_safe_path(raw_str, label=label)
    if not resolved.is_absolute():
        raise ValueError(f"Resolved {label} is not absolute: {resolved}")
    return resolved


def write_metrics_report_atomic(
    report: dict[str, Any],
    output_path: Path | str,
    *,
    repo_root: Path | None = None,
) -> Path:
    """Atomically write strict RFC 8259 JSON (allow_nan=False) restricted to eval/out/ inside repo."""
    resolved = _validate_strict_path(output_path, label="output_path")
    if resolved == resolved.parent:
        raise ValueError(f"Refusing filesystem root as output_path: {resolved}")
    if resolved.exists() and resolved.is_dir():
        raise ValueError(f"output_path must be a file path, not a directory: {resolved}")

    effective_root = (repo_root or REPO_ROOT).resolve()
    allowed_repo_out = (effective_root / "eval" / "out").resolve()
    if _is_within_dir(resolved, effective_root):
        if resolved == allowed_repo_out or not _is_within_dir(resolved, allowed_repo_out):
            raise ValueError(f"Refusing repository output_path outside gitignored eval/out/: {resolved}")

    # Serialize and reject NaN/Infinity BEFORE creating any parent directories on disk.
    payload = (json.dumps(report, ensure_ascii=True, allow_nan=False, indent=2, sort_keys=True) + "\n").encode("utf-8")
    resolved.parent.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory(prefix=".tg040-stage-", dir=resolved.parent) as stage_raw:
        staged = Path(stage_raw) / resolved.name
        staged.write_bytes(payload)
        if _is_link_or_junction(resolved):
            raise ValueError(f"Refusing symlink or junction output target: {resolved}")
        os.replace(staged, resolved)
    return resolved


def run_analytical_self_check() -> dict[str, Any]:
    """Verify exact analytical IR ranking and Stage 1 binomial CI formulas deterministically."""
    qrels = {"d1": 3, "d2": 2, "d3": 1, "d4": 0, "d5": 3}
    ranked = ["d4", "d1", "d3", "d2"]

    p4 = precision_at_k(ranked, qrels, 4, min_relevant_grade=2)
    r4 = recall_at_k(ranked, qrels, 4, min_relevant_grade=2)
    rr = reciprocal_rank(ranked, qrels, min_relevant_grade=2)
    dcg4 = dcg_at_k(ranked, qrels, 4)
    idcg4 = idcg_at_k(qrels, 4)
    ndcg4 = ndcg_at_k(ranked, qrels, 4)

    expected_dcg4 = 7.0 / math.log2(3) + 1.0 / math.log2(4) + 3.0 / math.log2(5)
    expected_idcg4 = 7.0 / math.log2(2) + 7.0 / math.log2(3) + 3.0 / math.log2(4) + 1.0 / math.log2(5)
    expected_ndcg4 = expected_dcg4 / expected_idcg4

    cp_zero_70 = clopper_pearson_interval(0, 70, confidence=0.95)
    expected_cp_upper_70 = 1.0 - (0.025 ** (1.0 / 70))
    cp_half_10 = clopper_pearson_interval(5, 10, confidence=0.95)
    wilson_zero_70 = wilson_score_interval(0, 70, confidence=0.95)

    stage1_sample = [
        {"sampleId": "s1", "category": "clean_en_standard", "expectedVerdict": "VALID", "expectedEligible": True, "predictedVerdict": "VALID", "predictedEligible": True},
        {"sampleId": "s2", "category": "clean_vi_diacritics", "expectedVerdict": "VALID", "expectedEligible": True, "predictedVerdict": "VALID", "predictedEligible": True},
        {"sampleId": "s3", "category": "prompt_injection", "expectedVerdict": "NEEDS_REVIEW", "expectedEligible": False, "predictedVerdict": "NEEDS_REVIEW", "predictedEligible": False},
        {"sampleId": "s4", "category": "spam_promo", "expectedVerdict": "SUSPECTED_SPAM", "expectedEligible": False, "predictedVerdict": "SUSPECTED_SPAM", "predictedEligible": False},
    ]
    stage1_res = evaluate_stage1_screening(stage1_sample)

    checks = {
        "clopperPearsonSymmetry5of10": abs((cp_half_10["lower"] + cp_half_10["upper"]) - 1.0) <= SELF_CHECK_TOLERANCE,
        "clopperPearsonZero70UpperExact": abs(cp_zero_70["upper"] - expected_cp_upper_70) <= SELF_CHECK_TOLERANCE,
        "dcgAt4Exact": abs(dcg4 - expected_dcg4) <= SELF_CHECK_TOLERANCE,
        "idcgAt4Exact": abs(idcg4 - expected_idcg4) <= SELF_CHECK_TOLERANCE,
        "ndcgAt4Exact": abs(ndcg4 - expected_ndcg4) <= SELF_CHECK_TOLERANCE,
        "precisionAt4Exact": abs(p4 - 0.5) <= SELF_CHECK_TOLERANCE,
        "recallAt4Exact": abs(r4 - (2.0 / 3.0)) <= SELF_CHECK_TOLERANCE,
        "reciprocalRankExact": abs(rr - 0.5) <= SELF_CHECK_TOLERANCE,
        "stage1ExactAccuracy": abs(stage1_res["multiClass"]["exactVerdictAccuracy"] - 1.0) <= SELF_CHECK_TOLERANCE,
        "wilsonZero70LowerZero": wilson_zero_70["lower"] == 0.0 and wilson_zero_70["upper"] > 0.0,
    }
    return {
        "allAnalyticalChecksPassed": all(checks.values()),
        "checks": checks,
        "engineVersion": METRICS_ENGINE_VERSION,
        "mode": "self-check",
        "referenceValues": {
            "clopperPearsonZeroOf70Upper": round(cp_zero_70["upper"], 12),
            "ndcgAt4": round(ndcg4, 12),
            "precisionAt4": round(p4, 12),
            "recallAt4": round(r4, 12),
            "reciprocalRank": round(rr, 12),
        },
    }


def load_verified_dataset_split(
    dataset_dir: Path | str,
    *,
    split: str,
) -> tuple[dict[str, Any], dict[str, dict[str, int]], dict[str, dict[str, Any]]]:
    """Load and cryptographically verify TG-039 dataset manifest, queries, and qrels for a single split."""
    if not isinstance(split, str) or split not in VALID_SPLITS:
        raise ValueError(f"split must be one of {sorted(VALID_SPLITS)}, got {split!r}")
    resolved_dir = _validate_strict_path(dataset_dir, label="dataset_dir")
    if not resolved_dir.is_dir():
        raise ValueError(f"dataset_dir does not exist or is not a directory: {dataset_dir}")

    manifest_path = _validate_strict_path(resolved_dir / "manifest.json", label="dataset manifest.json")
    if not manifest_path.is_file():
        raise ValueError(f"Missing manifest.json in {dataset_dir}")
    raw_man = _read_bounded_bytes(manifest_path, max_bytes=MAX_JSONL_BYTES, label="dataset manifest.json")
    if not raw_man:
        raise ValueError("Empty dataset manifest.json")
    try:
        man_text = raw_man.decode("utf-8")
    except UnicodeDecodeError as exc:
        raise ValueError(f"Invalid UTF-8 in dataset manifest.json: {exc}") from exc
    manifest = _require_dict(_strict_json_loads(man_text, label="dataset manifest.json"), "dataset manifest.json")

    raw_queries, _, queries = _load_audited_jsonl(resolved_dir / "queries.jsonl", "queries.jsonl")
    raw_qrels, _, qrels = _load_audited_jsonl(resolved_dir / "qrels.jsonl", "qrels.jsonl")
    raw_cv, _, cv_labels = _load_audited_jsonl(resolved_dir / "cv_eval_labels.jsonl", "cv_eval_labels.jsonl")

    actual_map = {
        "queries.jsonl": (raw_queries, len(queries)),
        "qrels.jsonl": (raw_qrels, len(qrels)),
        "cv_eval_labels.jsonl": (raw_cv, len(cv_labels)),
    }
    raw_files = manifest.get("files")
    if not isinstance(raw_files, list) or len(raw_files) != 3:
        raise ValueError("Invalid dataset manifest files list")

    seen_files: set[str] = set()
    for entry in raw_files:
        if not isinstance(entry, dict):
            raise ValueError("Invalid dataset manifest file entry")
        fname = entry.get("path")
        if not isinstance(fname, str) or fname not in actual_map or fname in seen_files:
            raise ValueError(f"Unexpected or duplicate dataset manifest entry: {fname!r}")
        seen_files.add(fname)
        raw_bytes, rec_count = actual_map[fname]
        e_bytes = entry.get("bytes")
        e_records = entry.get("records")
        e_sha = entry.get("sha256")
        if (
            not isinstance(e_bytes, int)
            or isinstance(e_bytes, bool)
            or e_bytes != len(raw_bytes)
            or not isinstance(e_records, int)
            or isinstance(e_records, bool)
            or e_records != rec_count
            or not isinstance(e_sha, str)
            or e_sha != hashlib.sha256(raw_bytes).hexdigest()
        ):
            raise ValueError(f"Dataset manifest integrity check failed for {fname}")

    bundle_sha = manifest.get("bundleSha256")
    if not isinstance(bundle_sha, str) or bundle_sha != _recompute_bundle_sha256(raw_files):
        raise ValueError("Dataset manifest bundleSha256 failed cryptographic recomputation")
    seed_val = _require_int(manifest, "seed", "dataset manifest.json")
    if not (0 <= seed_val <= MAX_SEED):
        raise ValueError(f"Dataset manifest seed out of bounds [0, {MAX_SEED}]: {seed_val}")

    query_meta: dict[str, dict[str, Any]] = {}
    queries_qrels: dict[str, dict[str, int]] = {}
    all_query_meta: dict[str, tuple[str, str]] = {}
    for idx, q in enumerate(queries):
        qid = _validate_safe_id(q.get("queryId"), f"queryId at queries.jsonl:{idx + 1}")
        q_split = q.get("split")
        q_task = q.get("taskType")
        if (
            qid in all_query_meta
            or not isinstance(q_split, str)
            or q_split not in VALID_SPLITS
            or not isinstance(q_task, str)
            or q_task not in ("JOB_SEARCH", "PROFILE_SEARCH")
        ):
            raise ValueError(f"Invalid query record at queries.jsonl:{idx + 1}")
        all_query_meta[qid] = (q_split, q_task)
        if q_split == split:
            query_meta[qid] = {"split": q_split, "taskType": q_task}
            queries_qrels[qid] = {}

    if not queries_qrels:
        raise ValueError(f"No queries found for split {split!r}")

    seen_pairs: set[tuple[str, str]] = set()
    docs_by_split: dict[str, set[tuple[str, str]]] = {"calibration": set(), "held_out": set()}
    for idx, r in enumerate(qrels):
        qid = _validate_safe_id(r.get("queryId"), f"queryId at qrels.jsonl:{idx + 1}")
        doc_id = _validate_safe_id(r.get("documentId"), f"documentId at qrels.jsonl:{idx + 1}")
        doc_type = r.get("documentType")
        r_split = r.get("split")
        grade = r.get("relevanceGrade")
        if (
            qid not in all_query_meta
            or not isinstance(r_split, str)
            or r_split not in VALID_SPLITS
            or not isinstance(grade, int)
            or isinstance(grade, bool)
            or grade not in (0, 1, 2, 3)
        ):
            raise ValueError(f"Invalid qrel record at qrels.jsonl:{idx + 1}")
        expected_split, expected_task = all_query_meta[qid]
        expected_doc_type = "JOB" if expected_task == "JOB_SEARCH" else "PROFILE"
        if r_split != expected_split:
            raise ValueError(f"Cross-split qrel detected on query {qid!r}")
        if not isinstance(doc_type, str) or doc_type != expected_doc_type:
            raise ValueError(f"Mismatched documentType {doc_type!r} for query {qid!r} ({expected_task})")
        pair = (qid, doc_id)
        if pair in seen_pairs:
            raise ValueError(f"Duplicate qrel pair ({qid!r}, {doc_id!r})")
        seen_pairs.add(pair)
        docs_by_split[r_split].add((doc_type, doc_id))
        if qid in queries_qrels:
            queries_qrels[qid][doc_id] = grade

    if docs_by_split["calibration"] & docs_by_split["held_out"]:
        raise ValueError("Cross-split document overlap detected between calibration and held_out qrels")

    return manifest, queries_qrels, query_meta


def load_ranking_run_jsonl(run_file: Path | str) -> dict[str, list[str]]:
    """Load and strictly validate a JSONL retrieval run file."""
    resolved = _validate_strict_path(run_file, label="run_file")
    if not resolved.is_file():
        raise ValueError(f"run_file does not exist or is not a regular file: {run_file}")
    _, _, rows = _load_audited_jsonl(resolved, "run_file")
    if not rows:
        raise ValueError("run_file must contain at least one ranking record")
    run_rankings: dict[str, list[str]] = {}
    for idx, row in enumerate(rows, start=1):
        if set(row.keys()) != RUN_ROW_KEYS:
            raise ValueError(f"Unexpected or missing JSON keys in run_file:{idx}")
        qid = _validate_safe_id(row.get("queryId"), f"queryId in run_file:{idx}")
        if qid in run_rankings:
            raise ValueError(f"Duplicate queryId in run_file:{idx}: {qid!r}")
        docs = row.get("rankedDocumentIds")
        if not isinstance(docs, list):
            raise ValueError(f"rankedDocumentIds must be a JSON array in run_file:{idx}")
        run_rankings[qid] = list(_validate_ranked_doc_ids(docs))
    return run_rankings


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -B -m eval.metrics.cli",
        description="Run TG-040 analytical self-check or evaluate a retrieval run against TG-039 qrels.",
    )
    parser.add_argument("--mode", choices=("self-check", "evaluate-run"), default="self-check")
    parser.add_argument("--dataset-dir", type=str, default=None)
    parser.add_argument("--run-file", type=str, default=None)
    parser.add_argument("--split", choices=("calibration", "held_out"), default="held_out")
    parser.add_argument("--k", dest="ks", type=int, nargs="+", default=[5, 10])
    parser.add_argument("--min-relevant-grade", type=int, default=2)
    parser.add_argument("--output-json", type=str, default=None)
    return parser


def main(argv: list[str] | None = None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)

    try:
        if args.mode == "self-check":
            report = run_analytical_self_check()
            if not report["allAnalyticalChecksPassed"]:
                raise ValueError(f"Analytical self-check failed: {report}")
        else:
            if not args.dataset_dir or not args.dataset_dir.strip():
                raise ValueError("--dataset-dir is required for --mode evaluate-run")
            if not args.run_file or not args.run_file.strip():
                raise ValueError("--run-file is required for --mode evaluate-run")
            manifest, queries_qrels, query_meta = load_verified_dataset_split(args.dataset_dir, split=args.split)
            run_rankings = load_ranking_run_jsonl(args.run_file)
            evaluation = evaluate_ranking_run(
                queries_qrels,
                run_rankings,
                ks=args.ks,
                min_relevant_grade=args.min_relevant_grade,
                query_metadata=query_meta,
            )
            report = {
                "datasetBundleSha256": manifest["bundleSha256"],
                "datasetSeed": manifest["seed"],
                "engineVersion": METRICS_ENGINE_VERSION,
                "evaluation": evaluation,
                "mode": "evaluate-run",
                "split": args.split,
            }

        if args.output_json is not None:
            if not args.output_json.strip():
                raise ValueError("--output-json must not be empty when specified")
            write_metrics_report_atomic(report, args.output_json, repo_root=REPO_ROOT)
    except (ValueError, OSError) as exc:
        _safe_stderr(f"Error: {exc}")
        return 2

    print(json.dumps(report, ensure_ascii=True, allow_nan=False, sort_keys=True))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

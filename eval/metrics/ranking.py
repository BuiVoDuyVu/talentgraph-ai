"""Verified IR search ranking metrics: Precision@K, Recall@K, MRR, and graded nDCG@K (TG-040)."""

from __future__ import annotations

import math
from typing import Any, Final, Mapping, Sequence

from eval.taxonomy.normalizer import is_safe_trimmed_string

MAX_K: Final[int] = 10_000
MAX_ID_LEN: Final[int] = 128
VALID_RELEVANCE_GRADES: Final[frozenset[int]] = frozenset({0, 1, 2, 3})
VALID_MIN_RELEVANT_GRADES: Final[frozenset[int]] = frozenset({1, 2, 3})
VALID_SPLITS: Final[frozenset[str]] = frozenset({"calibration", "held_out"})
VALID_TASK_TYPES: Final[frozenset[str]] = frozenset({"JOB_SEARCH", "PROFILE_SEARCH"})


def _validate_safe_id(value: Any, label: str) -> str:
    if not is_safe_trimmed_string(value, max_len=MAX_ID_LEN):
        raise ValueError(f"Invalid {label}: {value!r}")
    return value


def _validate_k(k: int) -> int:
    if not isinstance(k, int) or isinstance(k, bool) or not (1 <= k <= MAX_K):
        raise ValueError(f"k must be an integer in [1, {MAX_K}], got {k!r}")
    return k


def _validate_min_grade(min_relevant_grade: int) -> int:
    if (
        not isinstance(min_relevant_grade, int)
        or isinstance(min_relevant_grade, bool)
        or min_relevant_grade not in VALID_MIN_RELEVANT_GRADES
    ):
        raise ValueError(f"min_relevant_grade must be in {{1, 2, 3}}, got {min_relevant_grade!r}")
    return min_relevant_grade


def _validate_ranked_doc_ids(ranked_doc_ids: Sequence[str]) -> tuple[str, ...]:
    if isinstance(ranked_doc_ids, (str, bytes)) or not isinstance(ranked_doc_ids, Sequence):
        raise ValueError("ranked_doc_ids must be a sequence of unique non-empty strings")
    seen: set[str] = set()
    validated: list[str] = []
    for idx, doc_id in enumerate(ranked_doc_ids):
        clean_id = _validate_safe_id(doc_id, f"documentId at rank {idx + 1}")
        if clean_id in seen:
            raise ValueError(f"Duplicate documentId in ranked list: {clean_id!r}")
        seen.add(clean_id)
        validated.append(clean_id)
    return tuple(validated)


def _validate_qrels(qrels: Mapping[str, int]) -> dict[str, int]:
    if not isinstance(qrels, Mapping):
        raise ValueError("qrels must be a mapping from documentId to relevance grade in {0, 1, 2, 3}")
    validated: dict[str, int] = {}
    for doc_id, grade in qrels.items():
        clean_id = _validate_safe_id(doc_id, "qrel documentId")
        if not isinstance(grade, int) or isinstance(grade, bool) or grade not in VALID_RELEVANCE_GRADES:
            raise ValueError(f"Invalid qrel grade for {clean_id!r}: {grade!r} (expected int in {{0, 1, 2, 3}})")
        validated[clean_id] = grade
    return validated


def _ensure_finite(value: float, label: str) -> float:
    if not math.isfinite(value):
        raise ValueError(f"Non-finite metric value produced for {label}: {value!r}")
    return value


def _precision_at_k_validated(ranked: tuple[str, ...], clean_qrels: dict[str, int], k_val: int, min_grade: int) -> float:
    hits = sum(1 for doc_id in ranked[:k_val] if clean_qrels.get(doc_id, 0) >= min_grade)
    return _ensure_finite(hits / k_val, f"precision@{k_val}")


def _recall_at_k_validated(
    ranked: tuple[str, ...],
    clean_qrels: dict[str, int],
    k_val: int,
    min_grade: int,
    *,
    total_relevant: int | None = None,
) -> float:
    rel_total = (
        total_relevant
        if total_relevant is not None
        else sum(1 for grade in clean_qrels.values() if grade >= min_grade)
    )
    if rel_total == 0:
        return 0.0
    hits = sum(1 for doc_id in ranked[:k_val] if clean_qrels.get(doc_id, 0) >= min_grade)
    return _ensure_finite(hits / rel_total, f"recall@{k_val}")


def _reciprocal_rank_validated(
    ranked: tuple[str, ...], clean_qrels: dict[str, int], k_val: int | None, min_grade: int
) -> float:
    window = ranked if k_val is None else ranked[:k_val]
    for rank, doc_id in enumerate(window, start=1):
        if clean_qrels.get(doc_id, 0) >= min_grade:
            return _ensure_finite(1.0 / rank, "reciprocal_rank")
    return 0.0


def _dcg_at_k_validated(ranked: tuple[str, ...], clean_qrels: dict[str, int], k_val: int) -> float:
    total = 0.0
    for rank, doc_id in enumerate(ranked[:k_val], start=1):
        rel = clean_qrels.get(doc_id, 0)
        if rel > 0:
            total += ((1 << rel) - 1) / math.log2(rank + 1)
    return _ensure_finite(total, f"dcg@{k_val}")


def _idcg_at_k_validated(clean_qrels: dict[str, int], k_val: int) -> float:
    positive_grades = sorted((g for g in clean_qrels.values() if g > 0), reverse=True)[:k_val]
    total = 0.0
    for rank, rel in enumerate(positive_grades, start=1):
        total += ((1 << rel) - 1) / math.log2(rank + 1)
    return _ensure_finite(total, f"idcg@{k_val}")


def _ndcg_at_k_validated(ranked: tuple[str, ...], clean_qrels: dict[str, int], k_val: int) -> float:
    ideal = _idcg_at_k_validated(clean_qrels, k_val)
    if ideal == 0.0:
        return 0.0
    actual = _dcg_at_k_validated(ranked, clean_qrels, k_val)
    ratio = actual / ideal
    if ratio > 1.0 and ratio - 1.0 <= 1e-12:
        ratio = 1.0
    return _ensure_finite(ratio, f"ndcg@{k_val}")


def precision_at_k(
    ranked_doc_ids: Sequence[str],
    qrels: Mapping[str, int],
    k: int,
    *,
    min_relevant_grade: int = 2,
) -> float:
    """Compute standard TREC Precision@K (always divided by K, never len(ranked[:K]))."""
    k_val = _validate_k(k)
    min_grade = _validate_min_grade(min_relevant_grade)
    ranked = _validate_ranked_doc_ids(ranked_doc_ids)
    clean_qrels = _validate_qrels(qrels)
    return _precision_at_k_validated(ranked, clean_qrels, k_val, min_grade)


def recall_at_k(
    ranked_doc_ids: Sequence[str],
    qrels: Mapping[str, int],
    k: int,
    *,
    min_relevant_grade: int = 2,
) -> float:
    """Compute Recall@K over all relevant qrels (returns 0.0 when query has zero relevant docs)."""
    k_val = _validate_k(k)
    min_grade = _validate_min_grade(min_relevant_grade)
    ranked = _validate_ranked_doc_ids(ranked_doc_ids)
    clean_qrels = _validate_qrels(qrels)
    return _recall_at_k_validated(ranked, clean_qrels, k_val, min_grade)


def reciprocal_rank(
    ranked_doc_ids: Sequence[str],
    qrels: Mapping[str, int],
    *,
    k: int | None = None,
    min_relevant_grade: int = 2,
) -> float:
    """Compute Reciprocal Rank (1/rank of first relevant doc, optionally truncated at K)."""
    k_val = _validate_k(k) if k is not None else None
    min_grade = _validate_min_grade(min_relevant_grade)
    ranked = _validate_ranked_doc_ids(ranked_doc_ids)
    clean_qrels = _validate_qrels(qrels)
    return _reciprocal_rank_validated(ranked, clean_qrels, k_val, min_grade)


def dcg_at_k(ranked_doc_ids: Sequence[str], qrels: Mapping[str, int], k: int) -> float:
    """Compute graded DCG@K using standard exponential gain (2^rel - 1) / log2(rank + 1)."""
    k_val = _validate_k(k)
    ranked = _validate_ranked_doc_ids(ranked_doc_ids)
    clean_qrels = _validate_qrels(qrels)
    return _dcg_at_k_validated(ranked, clean_qrels, k_val)


def idcg_at_k(qrels: Mapping[str, int], k: int) -> float:
    """Compute ideal graded DCG@K over all positive qrels sorted descending."""
    k_val = _validate_k(k)
    clean_qrels = _validate_qrels(qrels)
    return _idcg_at_k_validated(clean_qrels, k_val)


def ndcg_at_k(ranked_doc_ids: Sequence[str], qrels: Mapping[str, int], k: int) -> float:
    """Compute graded nDCG@K = DCG@K / IDCG@K (0.0 when IDCG@K == 0)."""
    k_val = _validate_k(k)
    ranked = _validate_ranked_doc_ids(ranked_doc_ids)
    clean_qrels = _validate_qrels(qrels)
    return _ndcg_at_k_validated(ranked, clean_qrels, k_val)


def _aggregate_query_rows(rows: list[dict[str, Any]], ks: tuple[int, ...]) -> dict[str, Any]:
    count = len(rows)
    if count == 0:
        return {
            "mrr": 0.0,
            "mrrAtK": {str(k): 0.0 for k in ks},
            "ndcgAtK": {str(k): 0.0 for k in ks},
            "precisionAtK": {str(k): 0.0 for k in ks},
            "queryCount": 0,
            "recallAtK": {str(k): 0.0 for k in ks},
        }
    return {
        "mrr": _ensure_finite(sum(r["mrr"] for r in rows) / count, "macro_mrr"),
        "mrrAtK": {
            str(k): _ensure_finite(sum(r["mrrAtK"][str(k)] for r in rows) / count, f"macro_mrr@{k}")
            for k in ks
        },
        "ndcgAtK": {
            str(k): _ensure_finite(sum(r["ndcgAtK"][str(k)] for r in rows) / count, f"macro_ndcg@{k}")
            for k in ks
        },
        "precisionAtK": {
            str(k): _ensure_finite(sum(r["precisionAtK"][str(k)] for r in rows) / count, f"macro_p@{k}")
            for k in ks
        },
        "queryCount": count,
        "recallAtK": {
            str(k): _ensure_finite(sum(r["recallAtK"][str(k)] for r in rows) / count, f"macro_r@{k}")
            for k in ks
        },
    }


def evaluate_ranking_run(
    queries_qrels: Mapping[str, Mapping[str, int]],
    run_rankings: Mapping[str, Sequence[str]],
    *,
    ks: Sequence[int] = (5, 10),
    min_relevant_grade: int = 2,
    query_metadata: Mapping[str, Mapping[str, Any]] | None = None,
) -> dict[str, Any]:
    """Evaluate a complete ranked retrieval run against independent graded qrels."""
    if not isinstance(queries_qrels, Mapping) or not queries_qrels:
        raise ValueError("queries_qrels must be a non-empty mapping")
    if not isinstance(run_rankings, Mapping):
        raise ValueError("run_rankings must be a mapping from queryId to ranked document IDs")
    if isinstance(ks, (str, bytes)) or not isinstance(ks, Sequence) or not ks:
        raise ValueError("ks must be a non-empty sequence of unique positive integers")

    min_grade = _validate_min_grade(min_relevant_grade)
    validated_ks_list: list[int] = []
    seen_ks: set[int] = set()
    for raw_k in ks:
        k_val = _validate_k(raw_k)
        if k_val in seen_ks:
            raise ValueError(f"Duplicate cutoff K in ks: {k_val}")
        seen_ks.add(k_val)
        validated_ks_list.append(k_val)
    validated_ks = tuple(sorted(validated_ks_list))

    clean_queries: dict[str, dict[str, int]] = {}
    for qid, qrel_map in queries_qrels.items():
        clean_qid = _validate_safe_id(qid, "queryId in queries_qrels")
        clean_queries[clean_qid] = _validate_qrels(qrel_map)

    clean_runs: dict[str, tuple[str, ...]] = {}
    for qid, ranked_docs in run_rankings.items():
        if not isinstance(qid, str) or qid not in clean_queries:
            raise ValueError(f"Unexpected queryId in run_rankings not present in evaluated qrels: {qid!r}")
        clean_runs[qid] = _validate_ranked_doc_ids(ranked_docs)

    if query_metadata is not None:
        if not isinstance(query_metadata, Mapping):
            raise ValueError("query_metadata must be a mapping when provided")
        for meta_qid in query_metadata.keys():
            if not isinstance(meta_qid, str) or meta_qid not in clean_queries:
                raise ValueError(f"Unexpected queryId in query_metadata not present in evaluated qrels: {meta_qid!r}")

    per_query: list[dict[str, Any]] = []
    missing_query_ids: list[str] = []
    zero_relevant_query_ids: list[str] = []
    rows_by_task: dict[str, list[dict[str, Any]]] = {}
    rows_by_split: dict[str, list[dict[str, Any]]] = {}

    for qid in sorted(clean_queries.keys()):
        qrels_for_q = clean_queries[qid]
        if qid not in clean_runs:
            missing_query_ids.append(qid)
            ranked = ()
        else:
            ranked = clean_runs[qid]

        rel_count = sum(1 for g in qrels_for_q.values() if g >= min_grade)
        if rel_count == 0:
            zero_relevant_query_ids.append(qid)

        p_map = {str(k): _precision_at_k_validated(ranked, qrels_for_q, k, min_grade) for k in validated_ks}
        r_map = {
            str(k): _recall_at_k_validated(ranked, qrels_for_q, k, min_grade, total_relevant=rel_count)
            for k in validated_ks
        }
        mrr_k_map = {
            str(k): _reciprocal_rank_validated(ranked, qrels_for_q, k, min_grade) for k in validated_ks
        }
        ndcg_map = {str(k): _ndcg_at_k_validated(ranked, qrels_for_q, k) for k in validated_ks}
        mrr_full = _reciprocal_rank_validated(ranked, qrels_for_q, None, min_grade)

        row: dict[str, Any] = {
            "mrr": mrr_full,
            "mrrAtK": mrr_k_map,
            "ndcgAtK": ndcg_map,
            "precisionAtK": p_map,
            "queryId": qid,
            "recallAtK": r_map,
            "relevantCount": rel_count,
            "retrievedCount": len(ranked),
        }

        if query_metadata is not None and qid in query_metadata:
            meta = query_metadata[qid]
            if not isinstance(meta, Mapping):
                raise ValueError(f"Invalid query_metadata entry for {qid!r}")
            task_type = meta.get("taskType")
            split = meta.get("split")
            if task_type is not None:
                if not isinstance(task_type, str) or task_type not in VALID_TASK_TYPES:
                    raise ValueError(f"Invalid taskType in query_metadata for {qid!r}: {task_type!r}")
                row["taskType"] = task_type
                rows_by_task.setdefault(task_type, []).append(row)
            if split is not None:
                if not isinstance(split, str) or split not in VALID_SPLITS:
                    raise ValueError(f"Invalid split in query_metadata for {qid!r}: {split!r}")
                row["split"] = split
                rows_by_split.setdefault(split, []).append(row)

        per_query.append(row)

    result: dict[str, Any] = {
        "cutoffs": list(validated_ks),
        "macro": _aggregate_query_rows(per_query, validated_ks),
        "minRelevantGrade": min_grade,
        "missingQueryIds": missing_query_ids,
        "perQuery": per_query,
        "queriesWithZeroRelevant": zero_relevant_query_ids,
    }
    if rows_by_task:
        result["byTaskType"] = {
            task: _aggregate_query_rows(rows_by_task[task], validated_ks) for task in sorted(rows_by_task.keys())
        }
    if rows_by_split:
        result["bySplit"] = {
            split: _aggregate_query_rows(rows_by_split[split], validated_ks) for split in sorted(rows_by_split.keys())
        }
    return result

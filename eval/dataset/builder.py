"""Deterministic builder & fail-closed leakage auditor for TG-039 Labeled Evaluation Dataset."""

from __future__ import annotations

from contextlib import ExitStack
from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import random
import tempfile
from typing import Any, Final

from eval.synthetic.cli import REPO_ROOT
from eval.synthetic.generator import (
    CV_CATEGORIES,
    EXPERIENCE_BANDS,
    MAX_SEED,
    V7_SCREENING_STATUSES,
    GeneratorConfig,
    generate_dataset,
)
from eval.synthetic.hygiene import FAIRNESS_COHORT_TOKENS, validate_synthetic_text
from eval.synthetic.taxonomy import load_taxonomy
from eval.taxonomy.benchmark import (
    _is_link_or_junction,
    _is_within_dir,
    _reject_duplicate_keys,
    _reject_json_constant,
    _validate_safe_path,
)
from . import DATASET_BUILDER_VERSION
from .queries import EVAL_QUERIES, EvalQuerySpec, validate_eval_queries

# TG-039 presets guaranteed to provide non-degenerate positives & negatives across all 48 queries & 15 CV categories.
DATASET_PRESETS: Final[dict[str, tuple[int, int, int]]] = {
    "small": (1_000, 100, 6),
    "full": (10_000, 1_000, 20),
}

MAX_HARD_NEGATIVES_PER_QUERY: Final[int] = 20
MAX_TOTAL_NEGATIVES_PER_QUERY: Final[int] = 25
MAX_JSONL_BYTES: Final[int] = 64 * 1024 * 1024
EMPTY_TEXT_SHA256: Final[str] = hashlib.sha256(b"").hexdigest()

REQUIRED_CORPUS_FILES: Final[tuple[str, ...]] = (
    "companies.jsonl",
    "jobs.jsonl",
    "profiles.jsonl",
    "eval_sidecar.jsonl",
    "cv_screening_samples.jsonl",
)

DATASET_OUTPUT_FILENAMES: Final[tuple[str, ...]] = (
    "queries.jsonl",
    "qrels.jsonl",
    "cv_eval_labels.jsonl",
    "manifest.json",
)


@dataclass(frozen=True)
class DatasetBuildConfig:
    seed: int
    preset: str
    taxonomy_path: Path | str
    output_dir: Path | str
    corpus_dir: Path | str | None = None
    force: bool = False
    repo_root: Path | None = None

    def validate(self) -> tuple[Path, Path, Path | None]:
        if not isinstance(self.seed, int) or isinstance(self.seed, bool) or not (0 <= self.seed <= MAX_SEED):
            raise ValueError(f"seed must be an integer in [0, {MAX_SEED}]")
        if not isinstance(self.preset, str) or self.preset not in DATASET_PRESETS:
            raise ValueError(f"preset must be one of {sorted(DATASET_PRESETS.keys())}")

        resolved_taxonomy = _validate_safe_path(self.taxonomy_path, label="taxonomy_path")
        if not resolved_taxonomy.is_file():
            raise ValueError(f"taxonomy_path does not exist or is not a regular file: {self.taxonomy_path}")

        resolved_out = _validate_safe_path(self.output_dir, label="output_dir")
        if resolved_out == resolved_out.parent:
            raise ValueError(f"Refusing filesystem root as output_dir: {resolved_out}")
        effective_root = (self.repo_root or REPO_ROOT).resolve()
        allowed_repo_out = (effective_root / "eval" / "out").resolve()
        if _is_within_dir(resolved_out, effective_root):
            if not _is_within_dir(resolved_out, allowed_repo_out):
                raise ValueError(f"Refusing repository output_dir outside gitignored eval/out/: {resolved_out}")
        if resolved_out.exists():
            if not resolved_out.is_dir():
                raise ValueError(f"output_dir exists and is not a directory: {resolved_out}")
            _check_dataset_targets_safe(resolved_out)
            if list(resolved_out.iterdir()) and not self.force:
                raise ValueError(f"output_dir is not empty (pass force=True to overwrite): {resolved_out}")

        resolved_corpus: Path | None = None
        if self.corpus_dir is not None:
            resolved_corpus = _validate_safe_path(self.corpus_dir, label="corpus_dir")
            if not resolved_corpus.is_dir():
                raise ValueError(f"corpus_dir does not exist or is not a directory: {self.corpus_dir}")
            if _is_within_dir(resolved_out, resolved_corpus) or _is_within_dir(resolved_corpus, resolved_out):
                raise ValueError("Refusing overlapping corpus_dir and output_dir paths")

        return resolved_taxonomy, resolved_out, resolved_corpus


def _check_dataset_targets_safe(out_dir: Path) -> None:
    for filename in DATASET_OUTPUT_FILENAMES:
        target = out_dir / filename
        if _is_link_or_junction(target):
            raise ValueError(f"Refusing symlink or junction output target: {target}")
        if target.exists() and not target.is_file():
            raise ValueError(f"Refusing non-file output target: {target}")


def _read_bounded_bytes(path: Path, *, max_bytes: int, label: str) -> bytes:
    with path.open("rb") as fp:
        raw = fp.read(max_bytes + 1)
    if len(raw) > max_bytes:
        raise ValueError(f"{label} exceeds safety cap ({max_bytes} bytes)")
    return raw


def _strict_json_loads(text: str, *, label: str) -> Any:
    try:
        return json.loads(
            text,
            object_pairs_hook=_reject_duplicate_keys,
            parse_constant=_reject_json_constant,
        )
    except json.JSONDecodeError as exc:
        raise ValueError(f"Invalid JSON in {label}: {exc}") from exc


def _require_dict(value: Any, label: str) -> dict[str, Any]:
    if not isinstance(value, dict):
        raise ValueError(f"Expected JSON object in {label}")
    return value


def _require_str(obj: dict[str, Any], key: str, label: str) -> str:
    val = obj.get(key)
    if not isinstance(val, str) or not val:
        raise ValueError(f"Missing or non-string {key!r} in {label}")
    return val


def _require_int(obj: dict[str, Any], key: str, label: str) -> int:
    val = obj.get(key)
    if not isinstance(val, int) or isinstance(val, bool):
        raise ValueError(f"Missing or non-integer {key!r} in {label}")
    return val


def _require_bool(obj: dict[str, Any], key: str, label: str) -> bool:
    val = obj.get(key)
    if not isinstance(val, bool):
        raise ValueError(f"Missing or non-boolean {key!r} in {label}")
    return val


def _canonical_json_line(record: dict[str, Any]) -> bytes:
    return (json.dumps(record, ensure_ascii=False, sort_keys=True, separators=(",", ":")) + "\n").encode("utf-8")


class _StreamingJsonlWriter:
    def __init__(self, path: Path) -> None:
        self.path = path
        self._hasher = hashlib.sha256()
        self.records = 0
        self.bytes_written = 0
        self._fp = path.open("wb")

    def __enter__(self) -> "_StreamingJsonlWriter":
        return self

    def __exit__(self, exc_type: Any, exc: Any, tb: Any) -> None:
        self.close()

    def write(self, record: dict[str, Any]) -> None:
        line = _canonical_json_line(record)
        self._fp.write(line)
        self._hasher.update(line)
        self.records += 1
        self.bytes_written += len(line)

    def close(self) -> None:
        if not self._fp.closed:
            self._fp.close()

    def summary(self) -> dict[str, Any]:
        return {
            "bytes": self.bytes_written,
            "path": self.path.name,
            "records": self.records,
            "sha256": self._hasher.hexdigest(),
        }


def _recompute_bundle_sha256(file_entries: list[dict[str, Any]]) -> str:
    hasher = hashlib.sha256()
    for entry in sorted(file_entries, key=lambda item: item["path"]):
        hasher.update(f"{entry['path']}\0{entry['sha256']}\0{entry['records']}\n".encode("utf-8"))
    return hasher.hexdigest()


def _read_verified_corpus(
    corpus_dir: Path,
    *,
    expected_seed: int,
    expected_preset: str,
    expected_taxonomy_version: str,
    expected_taxonomy_sha256: str,
) -> tuple[
    dict[str, Any],
    list[dict[str, Any]],
    list[dict[str, Any]],
    dict[str, dict[str, Any]],
    list[dict[str, Any]],
]:
    """Read, strictly parse, and cryptographically verify a TG-037 corpus directory."""
    resolved_corpus = _validate_safe_path(corpus_dir, label="corpus_dir")
    if not resolved_corpus.is_dir():
        raise ValueError(f"corpus_dir does not exist or is not a directory: {corpus_dir}")
    manifest_path = _validate_safe_path(resolved_corpus / "manifest.json", label="corpus manifest")
    if not manifest_path.is_file():
        raise ValueError(f"Missing corpus manifest.json in {corpus_dir}")

    manifest_raw = _read_bounded_bytes(manifest_path, max_bytes=MAX_JSONL_BYTES, label="corpus manifest.json")
    if not manifest_raw:
        raise ValueError("Empty corpus manifest.json")
    try:
        manifest_text = manifest_raw.decode("utf-8")
    except UnicodeDecodeError as exc:
        raise ValueError(f"Invalid UTF-8 in corpus manifest.json: {exc}") from exc
    manifest = _require_dict(_strict_json_loads(manifest_text, label="corpus manifest.json"), "corpus manifest.json")

    # Enforce provenance agreement between corpus manifest and DatasetBuildConfig.
    if _require_int(manifest, "seed", "corpus manifest") != expected_seed:
        raise ValueError("Corpus manifest seed does not match requested seed")
    if _require_str(manifest, "taxonomyVersion", "corpus manifest") != expected_taxonomy_version:
        raise ValueError("Corpus manifest taxonomyVersion does not match requested taxonomy")
    if _require_str(manifest, "taxonomySha256", "corpus manifest") != expected_taxonomy_sha256:
        raise ValueError("Corpus manifest taxonomySha256 does not match requested taxonomy")

    counts = _require_dict(manifest.get("counts"), "corpus manifest.counts")
    exp_profiles, exp_jobs, exp_cv_per_cat = DATASET_PRESETS[expected_preset]
    exp_companies = max(1, exp_jobs // 10) if exp_jobs > 0 else 0
    if (
        _require_int(counts, "profiles", "corpus counts") != exp_profiles
        or _require_int(counts, "jobs", "corpus counts") != exp_jobs
        or _require_int(counts, "companies", "corpus counts") != exp_companies
        or _require_int(counts, "cvCategories", "corpus counts") != len(CV_CATEGORIES)
        or _require_int(counts, "cvScreeningSamples", "corpus counts") != len(CV_CATEGORIES) * exp_cv_per_cat
    ):
        raise ValueError(f"Corpus manifest counts do not match preset {expected_preset!r}")

    raw_files = manifest.get("files")
    if not isinstance(raw_files, list) or len(raw_files) != len(REQUIRED_CORPUS_FILES):
        raise ValueError("Corpus manifest files list must contain exactly the 5 TG-037 JSONL entries")

    expected_files: dict[str, dict[str, Any]] = {}
    validated_entries: list[dict[str, Any]] = []
    for idx, item in enumerate(raw_files):
        entry = _require_dict(item, f"corpus manifest.files[{idx}]")
        fname = _require_str(entry, "path", f"corpus manifest.files[{idx}]")
        if fname in expected_files or fname not in REQUIRED_CORPUS_FILES:
            raise ValueError(f"Unexpected or duplicate corpus manifest file entry: {fname!r}")
        _require_int(entry, "bytes", f"corpus manifest.files[{idx}]")
        _require_int(entry, "records", f"corpus manifest.files[{idx}]")
        _require_str(entry, "sha256", f"corpus manifest.files[{idx}]")
        expected_files[fname] = entry
        validated_entries.append(entry)

    declared_bundle = _require_str(manifest, "bundleSha256", "corpus manifest")
    if _recompute_bundle_sha256(validated_entries) != declared_bundle:
        raise ValueError("Corpus manifest bundleSha256 failed cryptographic recomputation")

    loaded: dict[str, list[dict[str, Any]]] = {}
    for fname in REQUIRED_CORPUS_FILES:
        fpath = _validate_safe_path(resolved_corpus / fname, label=f"corpus {fname}")
        if not fpath.is_file():
            raise ValueError(f"Missing corpus file: {fname}")
        raw = _read_bounded_bytes(fpath, max_bytes=MAX_JSONL_BYTES, label=f"corpus {fname}")
        entry = expected_files[fname]
        if len(raw) != entry["bytes"] or hashlib.sha256(raw).hexdigest() != entry["sha256"]:
            raise ValueError(f"Corpus integrity failure: {fname} does not match manifest SHA-256")
        try:
            decoded = raw.decode("utf-8")
        except UnicodeDecodeError as exc:
            raise ValueError(f"Invalid UTF-8 in corpus {fname}: {exc}") from exc
        rows: list[dict[str, Any]] = []
        for line_no, line in enumerate(decoded.splitlines(), start=1):
            if not line.strip():
                continue
            rows.append(_require_dict(_strict_json_loads(line, label=f"{fname}:{line_no}"), f"{fname}:{line_no}"))
        if len(rows) != entry["records"]:
            raise ValueError(f"Corpus record count mismatch for {fname}")
        loaded[fname] = rows

    # Validate sidecar uniqueness, split enum, and recordType.
    sidecar_by_id: dict[str, dict[str, Any]] = {}
    for idx, row in enumerate(loaded["eval_sidecar.jsonl"]):
        rec_id = _require_str(row, "recordId", f"eval_sidecar[{idx}]")
        if rec_id in sidecar_by_id:
            raise ValueError(f"Duplicate sidecar recordId: {rec_id}")
        rec_type = _require_str(row, "recordType", f"eval_sidecar[{idx}]")
        split = _require_str(row, "split", f"eval_sidecar[{idx}]")
        _require_str(row, "archetype", f"eval_sidecar[{idx}]")
        if rec_type not in ("JOB", "PROFILE") or split not in ("calibration", "held_out"):
            raise ValueError(f"Invalid sidecar recordType/split at index {idx}")
        sidecar_by_id[rec_id] = row

    if (
        len(loaded["companies.jsonl"]) != exp_companies
        or len(loaded["jobs.jsonl"]) != exp_jobs
        or len(loaded["profiles.jsonl"]) != exp_profiles
        or len(loaded["cv_screening_samples.jsonl"]) != len(CV_CATEGORIES) * exp_cv_per_cat
    ):
        raise ValueError("Loaded corpus record counts disagree with manifest counts")

    return (
        manifest,
        loaded["jobs.jsonl"],
        loaded["profiles.jsonl"],
        sidecar_by_id,
        loaded["cv_screening_samples.jsonl"],
    )


def _grade_candidate_document(
    query: EvalQuerySpec,
    req_skill_ids: frozenset[str],
    doc_archetype: str,
    doc_skill_ids: frozenset[str],
    doc_band: str | None,
    doc_location: str | None,
) -> tuple[int, str]:
    """Independent rubric assigning graded relevance (0..3) strictly from structured ground truth."""
    overlap = len(req_skill_ids & doc_skill_ids)
    same_arch = doc_archetype == query.target_archetype
    band_match = query.experience_band is None or doc_band == query.experience_band
    loc_match = query.location is None or doc_location == query.location

    if same_arch and overlap >= 2 and band_match and loc_match:
        return 3, "exact_archetype_skills_band_location"
    if same_arch and overlap >= 2:
        return 2, "exact_archetype_skills"
    if not same_arch and overlap >= 2 and band_match and loc_match:
        return 2, "cross_archetype_strong_skill_band_match"
    if same_arch and overlap >= 1:
        return 1, "exact_archetype_partial_skill"
    if overlap >= 1 and band_match:
        return 1, "partial_skill_band_match"
    return 0, "non_relevant"


def build_labeled_dataset(config: DatasetBuildConfig) -> dict[str, Any]:
    """Build deterministic independent search qrels + FR-33 CV screening labeled splits atomically."""
    resolved_taxonomy, out_dir, resolved_corpus = config.validate()
    validate_eval_queries()
    taxonomy = load_taxonomy(resolved_taxonomy)

    query_skill_ids: dict[str, tuple[str, ...]] = {}
    for q in EVAL_QUERIES:
        resolved_ids: list[str] = []
        for sname in q.required_skills:
            entry = taxonomy.by_name.get(sname.lower())
            if entry is None:
                raise ValueError(f"Query {q.query_id} references unknown skill {sname!r} in {taxonomy.version}")
            resolved_ids.append(entry.canonical_skill_id)
        query_skill_ids[q.query_id] = tuple(resolved_ids)

    with ExitStack() as outer_stack:
        if resolved_corpus is not None:
            corpus_path = resolved_corpus
        else:
            tmp_corpus = Path(outer_stack.enter_context(tempfile.TemporaryDirectory(prefix="tg039-corpus-")))
            profiles_n, jobs_n, cv_n = DATASET_PRESETS[config.preset]
            generate_dataset(
                GeneratorConfig(
                    seed=config.seed,
                    profiles=profiles_n,
                    jobs=jobs_n,
                    cv_samples_per_category=cv_n,
                    taxonomy_path=resolved_taxonomy,
                    output_dir=tmp_corpus,
                    repo_root=config.repo_root or REPO_ROOT,
                )
            )
            corpus_path = tmp_corpus

        corpus_manifest, jobs, profiles, sidecar_by_id, cv_samples = _read_verified_corpus(
            corpus_path,
            expected_seed=config.seed,
            expected_preset=config.preset,
            expected_taxonomy_version=taxonomy.version,
            expected_taxonomy_sha256=taxonomy.sha256_hex,
        )

    # Strictly validate & partition jobs and OPTED-IN profiles by split.
    jobs_by_split: dict[str, list[tuple[dict[str, Any], dict[str, Any], frozenset[str]]]] = {
        "calibration": [],
        "held_out": [],
    }
    seen_job_ids: set[str] = set()
    for idx, job in enumerate(jobs):
        jid = _require_str(job, "jobId", f"jobs[{idx}]")
        if jid in seen_job_ids:
            raise ValueError(f"Duplicate jobId in corpus: {jid}")
        seen_job_ids.add(jid)
        sc = sidecar_by_id.get(jid)
        if sc is None or sc["recordType"] != "JOB":
            raise ValueError(f"Missing or mismatched sidecar entry for job {jid}")
        band = _require_str(job, "experienceBand", f"jobs[{idx}]")
        if band not in EXPERIENCE_BANDS:
            raise ValueError(f"Invalid job experienceBand: {band}")
        _require_str(job, "location", f"jobs[{idx}]")
        raw_reqs = job.get("requirements")
        if not isinstance(raw_reqs, list):
            raise ValueError(f"Invalid job requirements list on {jid}")
        req_ids = frozenset(
            _require_str(_require_dict(r, f"jobs[{idx}].requirements"), "canonicalSkillId", f"jobs[{idx}]")
            for r in raw_reqs
        )
        jobs_by_split[sc["split"]].append((job, sc, req_ids))

    profiles_by_split: dict[str, list[tuple[dict[str, Any], dict[str, Any], frozenset[str]]]] = {
        "calibration": [],
        "held_out": [],
    }
    opted_out_profile_ids: set[str] = set()
    seen_profile_ids: set[str] = set()
    for idx, profile in enumerate(profiles):
        pid = _require_str(profile, "profileId", f"profiles[{idx}]")
        if pid in seen_profile_ids:
            raise ValueError(f"Duplicate profileId in corpus: {pid}")
        seen_profile_ids.add(pid)
        sc = sidecar_by_id.get(pid)
        if sc is None or sc["recordType"] != "PROFILE":
            raise ValueError(f"Missing or mismatched sidecar entry for profile {pid}")
        opt_in = _require_bool(profile, "discoveryOptIn", f"profiles[{idx}]")
        if not opt_in:
            opted_out_profile_ids.add(pid)
            continue
        band = _require_str(profile, "experienceBand", f"profiles[{idx}]")
        if band not in EXPERIENCE_BANDS:
            raise ValueError(f"Invalid profile experienceBand: {band}")
        _require_str(profile, "location", f"profiles[{idx}]")
        raw_facts = profile.get("facts")
        if not isinstance(raw_facts, list):
            raise ValueError(f"Invalid profile facts list on {pid}")
        supported: set[str] = set()
        for f_raw in raw_facts:
            fact = _require_dict(f_raw, f"profiles[{idx}].facts")
            if fact.get("factType") == "SKILL" and fact.get("assertionStatus") == "SUPPORTED":
                cid = fact.get("canonicalSkillId")
                if isinstance(cid, str) and cid:
                    supported.add(cid)
        profiles_by_split[sc["split"]].append((profile, sc, frozenset(supported)))

    out_dir.mkdir(parents=True, exist_ok=True)
    _check_dataset_targets_safe(out_dir)

    grade_counts: dict[str, dict[str, int]] = {
        "calibration": {"0": 0, "1": 0, "2": 0, "3": 0},
        "held_out": {"0": 0, "1": 0, "2": 0, "3": 0},
    }
    task_qrel_counts: dict[str, int] = {"JOB_SEARCH": 0, "PROFILE_SEARCH": 0}
    query_split_counts: dict[str, int] = {"calibration": 0, "held_out": 0}
    cv_split_counts: dict[str, int] = {"calibration": 0, "held_out": 0}

    with tempfile.TemporaryDirectory(prefix=".tg039-stage-", dir=out_dir) as stage_raw:
        stage_dir = Path(stage_raw)
        with ExitStack() as stack:
            queries_writer = stack.enter_context(_StreamingJsonlWriter(stage_dir / "queries.jsonl"))
            qrels_writer = stack.enter_context(_StreamingJsonlWriter(stage_dir / "qrels.jsonl"))
            cv_writer = stack.enter_context(_StreamingJsonlWriter(stage_dir / "cv_eval_labels.jsonl"))

            for q in EVAL_QUERIES:
                req_ids_tuple = query_skill_ids[q.query_id]
                req_ids_set = frozenset(req_ids_tuple)
                query_split_counts[q.split] += 1
                queries_writer.write(
                    {
                        "experienceBand": q.experience_band,
                        "location": q.location,
                        "queryId": q.query_id,
                        "queryText": q.query_text,
                        "requiredSkillIds": list(req_ids_tuple),
                        "split": q.split,
                        "targetArchetype": q.target_archetype,
                        "taskType": q.task_type,
                        "taxonomyVersion": taxonomy.version,
                    }
                )

                pool = jobs_by_split[q.split] if q.task_type == "JOB_SEARCH" else profiles_by_split[q.split]
                positives: list[tuple[str, int, str]] = []
                hard_negatives: list[tuple[str, int, str]] = []
                other_negatives: list[tuple[str, int, str]] = []

                for doc, sc, doc_skills in pool:
                    doc_id = doc["jobId"] if q.task_type == "JOB_SEARCH" else doc["profileId"]
                    grade, basis = _grade_candidate_document(
                        q,
                        req_ids_set,
                        sc["archetype"],
                        doc_skills,
                        doc["experienceBand"],
                        doc["location"],
                    )
                    if grade > 0:
                        positives.append((doc_id, grade, basis))
                    else:
                        if (q.experience_band and doc["experienceBand"] == q.experience_band) or (
                            q.location and doc["location"] == q.location
                        ):
                            hard_negatives.append((doc_id, 0, "hard_negative_facet_only"))
                        else:
                            other_negatives.append((doc_id, 0, "non_relevant"))

                q_rng = random.Random(
                    int.from_bytes(
                        hashlib.sha256(f"{config.seed}:qrel:{q.query_id}".encode("utf-8")).digest()[:8],
                        "big",
                    )
                )
                hard_negatives.sort(key=lambda item: item[0])
                other_negatives.sort(key=lambda item: item[0])
                chosen_hard = (
                    q_rng.sample(hard_negatives, k=min(MAX_HARD_NEGATIVES_PER_QUERY, len(hard_negatives)))
                    if hard_negatives
                    else []
                )
                rem_slots = max(0, MAX_TOTAL_NEGATIVES_PER_QUERY - len(chosen_hard))
                chosen_other = (
                    q_rng.sample(other_negatives, k=min(rem_slots, len(other_negatives)))
                    if rem_slots > 0 and other_negatives
                    else []
                )

                judged = sorted(positives + chosen_hard + chosen_other, key=lambda item: (-item[1], item[0]))
                for doc_id, grade, basis in judged:
                    grade_counts[q.split][str(grade)] += 1
                    task_qrel_counts[q.task_type] += 1
                    qrels_writer.write(
                        {
                            "documentId": doc_id,
                            "documentType": "JOB" if q.task_type == "JOB_SEARCH" else "PROFILE",
                            "judgmentBasis": basis,
                            "queryId": q.query_id,
                            "relevanceGrade": grade,
                            "split": q.split,
                        }
                    )

            seen_cv_ids: set[str] = set()
            for idx, row in enumerate(sorted(cv_samples, key=lambda item: (str(item.get("category", "")), str(item.get("sampleId", ""))))):
                sid = _require_str(row, "sampleId", f"cv_samples[{idx}]")
                if sid in seen_cv_ids:
                    raise ValueError(f"Duplicate CV sampleId: {sid}")
                seen_cv_ids.add(sid)
                cat = _require_str(row, "category", f"cv_samples[{idx}]")
                split = _require_str(row, "split", f"cv_samples[{idx}]")
                if split not in ("calibration", "held_out"):
                    raise ValueError(f"Invalid CV sample split: {split}")
                verdict = _require_str(row, "expectedStage1Verdict", f"cv_samples[{idx}]")
                reason = _require_str(row, "expectedReasonCode", f"cv_samples[{idx}]")
                lang = _require_str(row, "language", f"cv_samples[{idx}]")
                eligible = _require_bool(row, "expectedStage2Eligible", f"cv_samples[{idx}]")
                text = row.get("text")
                if not isinstance(text, str):
                    raise ValueError(f"Missing text on CV sample {sid}")
                dup_of = row.get("duplicateOfSampleId")
                if dup_of is not None and (not isinstance(dup_of, str) or not dup_of):
                    raise ValueError(f"Invalid duplicateOfSampleId on CV sample {sid}")
                validate_synthetic_text(text)
                cv_split_counts[split] += 1
                cv_writer.write(
                    {
                        "category": cat,
                        "duplicateOfSampleId": dup_of,
                        "expectedReasonCode": reason,
                        "expectedStage1Verdict": verdict,
                        "expectedStage2Eligible": eligible,
                        "language": lang,
                        "sampleId": sid,
                        "split": split,
                        "textSha256": hashlib.sha256(text.encode("utf-8")).hexdigest(),
                    }
                )

            file_entries = [
                queries_writer.summary(),
                qrels_writer.summary(),
                cv_writer.summary(),
            ]

        bundle_sha = _recompute_bundle_sha256(file_entries)

        audit = audit_labeled_dataset_files(
            stage_dir,
            opted_out_profile_ids=opted_out_profile_ids,
            verify_manifest=False,
        )
        if not audit["allPassed"]:
            raise ValueError(f"Labeled dataset leakage/quality audit failed: {audit}")

        manifest: dict[str, Any] = {
            "audit": audit,
            "builderVersion": DATASET_BUILDER_VERSION,
            "bundleSha256": bundle_sha,
            "corpusBundleSha256": corpus_manifest["bundleSha256"],
            "corpusCounts": corpus_manifest["counts"],
            "counts": {
                "cvEvalLabels": sum(cv_split_counts.values()),
                "qrels": sum(task_qrel_counts.values()),
                "queries": len(EVAL_QUERIES),
            },
            "cvSplitCounts": cv_split_counts,
            "files": file_entries,
            "gradeCounts": grade_counts,
            "preset": config.preset,
            "querySplitCounts": query_split_counts,
            "seed": config.seed,
            "taskQrelCounts": task_qrel_counts,
            "taxonomySha256": taxonomy.sha256_hex,
            "taxonomyVersion": taxonomy.version,
        }

        manifest_bytes = (json.dumps(manifest, ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode("utf-8")
        (stage_dir / "manifest.json").write_bytes(manifest_bytes)

        # Full post-manifest audit including manifest SHA-256 & bundleSha256 parity before atomic promotion.
        final_audit = audit_labeled_dataset_files(
            stage_dir,
            opted_out_profile_ids=opted_out_profile_ids,
            verify_manifest=True,
        )
        if not final_audit["allPassed"]:
            raise ValueError(f"Final manifest audit failed: {final_audit}")

        _check_dataset_targets_safe(out_dir)
        for filename in DATASET_OUTPUT_FILENAMES:
            os.replace(stage_dir / filename, out_dir / filename)

    return manifest


def _load_audited_jsonl(path: Path, label: str) -> tuple[bytes, str, list[dict[str, Any]]]:
    safe_path = _validate_safe_path(path, label=label)
    if not safe_path.is_file():
        raise ValueError(f"Missing dataset file: {label}")
    raw = _read_bounded_bytes(safe_path, max_bytes=MAX_JSONL_BYTES, label=label)
    try:
        text = raw.decode("utf-8")
    except UnicodeDecodeError as exc:
        raise ValueError(f"Invalid UTF-8 in {label}: {exc}") from exc
    rows = [
        _require_dict(_strict_json_loads(line, label=f"{label}:{i}"), f"{label}:{i}")
        for i, line in enumerate(text.splitlines(), start=1)
        if line.strip()
    ]
    return raw, text, rows


def audit_labeled_dataset_files(
    dataset_dir: Path | str,
    *,
    opted_out_profile_ids: set[str] | frozenset[str] | None = None,
    verify_manifest: bool = True,
) -> dict[str, Any]:
    """Fail-closed independent audit of leakage, opt-in privacy, grade/type validity, and manifest parity."""
    resolved_dir = _validate_safe_path(dataset_dir, label="dataset_dir")
    if not resolved_dir.is_dir():
        raise ValueError(f"dataset_dir does not exist or is not a directory: {dataset_dir}")

    raw_queries, text_queries, queries = _load_audited_jsonl(resolved_dir / "queries.jsonl", "queries.jsonl")
    raw_qrels, text_qrels, qrels = _load_audited_jsonl(resolved_dir / "qrels.jsonl", "qrels.jsonl")
    raw_cv, text_cv, cv_labels = _load_audited_jsonl(resolved_dir / "cv_eval_labels.jsonl", "cv_eval_labels.jsonl")

    cal_queries = {
        q["queryId"]
        for q in queries
        if q.get("split") == "calibration" and isinstance(q.get("queryId"), str) and q["queryId"]
    }
    held_queries = {
        q["queryId"]
        for q in queries
        if q.get("split") == "held_out" and isinstance(q.get("queryId"), str) and q["queryId"]
    }
    non_empty_splits = (
        len(queries) > 0
        and len(cal_queries) > 0
        and len(held_queries) > 0
        and len(qrels) > 0
        and len(cv_labels) > 0
    )
    zero_query_overlap = len(cal_queries & held_queries) == 0

    cal_docs = {
        (r["documentType"], r["documentId"])
        for r in qrels
        if r.get("split") == "calibration"
        and isinstance(r.get("documentType"), str)
        and isinstance(r.get("documentId"), str)
    }
    held_docs = {
        (r["documentType"], r["documentId"])
        for r in qrels
        if r.get("split") == "held_out"
        and isinstance(r.get("documentType"), str)
        and isinstance(r.get("documentId"), str)
    }
    zero_doc_overlap = len(cal_docs & held_docs) == 0

    query_meta: dict[str, tuple[str, str]] = {}
    queries_valid = True
    for q in queries:
        qid = q.get("queryId")
        split = q.get("split")
        task = q.get("taskType")
        if (
            not isinstance(qid, str)
            or not qid
            or qid in query_meta
            or split not in ("calibration", "held_out")
            or task not in ("JOB_SEARCH", "PROFILE_SEARCH")
        ):
            queries_valid = False
        else:
            query_meta[qid] = (split, task)

    by_query: dict[str, list[int]] = {qid: [] for qid in query_meta}
    qrel_split_consistent = True
    qrel_domains_valid = True
    opt_out_checked = opted_out_profile_ids is not None
    opt_out_positive_violations = 0
    seen_pairs: set[tuple[str, str]] = set()
    duplicate_qrel_pairs = 0

    for r in qrels:
        qid = r.get("queryId")
        doc_id = r.get("documentId")
        doc_type = r.get("documentType")
        split = r.get("split")
        grade = r.get("relevanceGrade")

        if (
            not isinstance(qid, str)
            or qid not in query_meta
            or not isinstance(doc_id, str)
            or not doc_id
            or not isinstance(grade, int)
            or isinstance(grade, bool)
            or grade not in (0, 1, 2, 3)
        ):
            qrel_domains_valid = False
            qrel_split_consistent = False
            continue

        expected_split, task_type = query_meta[qid]
        expected_doc_type = "JOB" if task_type == "JOB_SEARCH" else "PROFILE"
        if split != expected_split:
            qrel_split_consistent = False
        if doc_type != expected_doc_type:
            qrel_domains_valid = False

        pair = (qid, doc_id)
        if pair in seen_pairs:
            duplicate_qrel_pairs += 1
        seen_pairs.add(pair)
        by_query[qid].append(grade)

        if (
            opted_out_profile_ids is not None
            and doc_type == "PROFILE"
            and grade > 0
            and doc_id in opted_out_profile_ids
        ):
            opt_out_positive_violations += 1

    all_queries_have_pos_and_neg = bool(by_query) and all(
        any(g >= 2 for g in grades) and any(g == 0 for g in grades) for grades in by_query.values()
    )

    combined_lower = (text_queries + "\n" + text_qrels + "\n" + text_cv).lower()
    zero_cohort_leakage = all(tok not in combined_lower for tok in FAIRNESS_COHORT_TOKENS)

    cv_by_id = {c["sampleId"]: c for c in cv_labels if isinstance(c.get("sampleId"), str) and c["sampleId"]}
    cv_v7_valid = (
        bool(cv_labels)
        and len(cv_by_id) == len(cv_labels)
        and all(
            isinstance(c.get("expectedStage1Verdict"), str)
            and c["expectedStage1Verdict"] in V7_SCREENING_STATUSES
            and isinstance(c.get("expectedStage2Eligible"), bool)
            and (not c["expectedStage2Eligible"] or c["expectedStage1Verdict"] == "VALID")
            for c in cv_labels
        )
    )
    cv_cross_split_dups = 0
    for c in cv_labels:
        dup_id = c.get("duplicateOfSampleId")
        if dup_id is None:
            continue
        if not isinstance(dup_id, str) or cv_by_id.get(dup_id, {}).get("split") != c.get("split"):
            cv_cross_split_dups += 1
    cal_cv_hashes = {
        c.get("textSha256")
        for c in cv_labels
        if c.get("split") == "calibration"
        and isinstance(c.get("textSha256"), str)
        and c["textSha256"] != EMPTY_TEXT_SHA256
    }
    held_cv_hashes = {
        c.get("textSha256")
        for c in cv_labels
        if c.get("split") == "held_out"
        and isinstance(c.get("textSha256"), str)
        and c["textSha256"] != EMPTY_TEXT_SHA256
    }
    zero_cv_text_hash_overlap = len(cal_cv_hashes & held_cv_hashes) == 0

    cv_all_15_in_both_splits = all(
        any(c.get("category") == spec.category and c.get("split") == "calibration" for c in cv_labels)
        and any(c.get("category") == spec.category and c.get("split") == "held_out" for c in cv_labels)
        for spec in CV_CATEGORIES
    )

    manifest_parity = True
    if verify_manifest:
        manifest_parity = False
        manifest_path = _validate_safe_path(resolved_dir / "manifest.json", label="dataset manifest.json")
        if manifest_path.is_file():
            raw_man = _read_bounded_bytes(manifest_path, max_bytes=MAX_JSONL_BYTES, label="dataset manifest.json")
            if raw_man:
                try:
                    man = _require_dict(
                        _strict_json_loads(raw_man.decode("utf-8"), label="dataset manifest.json"),
                        "dataset manifest.json",
                    )
                except (UnicodeDecodeError, ValueError):
                    man = None
                actual_map = {
                    "queries.jsonl": (raw_queries, len(queries)),
                    "qrels.jsonl": (raw_qrels, len(qrels)),
                    "cv_eval_labels.jsonl": (raw_cv, len(cv_labels)),
                }
                raw_files = man.get("files") if isinstance(man, dict) else None
                if isinstance(raw_files, list) and len(raw_files) == 3:
                    seen_names: set[str] = set()
                    files_ok = True
                    for entry in raw_files:
                        if not isinstance(entry, dict):
                            files_ok = False
                            break
                        fname = entry.get("path")
                        if not isinstance(fname, str) or fname not in actual_map or fname in seen_names:
                            files_ok = False
                            break
                        seen_names.add(fname)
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
                            files_ok = False
                            break
                    if (
                        files_ok
                        and isinstance(man, dict)
                        and isinstance(man.get("bundleSha256"), str)
                        and man["bundleSha256"] == _recompute_bundle_sha256(raw_files)
                    ):
                        manifest_parity = True

    checks: dict[str, bool] = {
        "all15CvCategoriesInBothSplits": cv_all_15_in_both_splits,
        "allQueriesHavePositiveAndNegative": all_queries_have_pos_and_neg,
        "cvStatusesV7Compliant": cv_v7_valid,
        "nonEmptySplits": non_empty_splits and queries_valid,
        "qrelDomainsValid": qrel_domains_valid,
        "qrelSplitMatchesQuerySplit": qrel_split_consistent,
        "zeroCohortTokenLeakage": zero_cohort_leakage,
        "zeroCrossSplitCvDuplicates": cv_cross_split_dups == 0,
        "zeroCrossSplitCvTextHashOverlap": zero_cv_text_hash_overlap,
        "zeroDocumentSplitOverlap": zero_doc_overlap,
        "zeroDuplicateQrelPairs": duplicate_qrel_pairs == 0,
        "zeroOptedOutPositiveProfiles": opt_out_checked and opt_out_positive_violations == 0,
        "zeroQuerySplitOverlap": zero_query_overlap,
    }
    if verify_manifest:
        checks["manifestSha256Parity"] = manifest_parity

    return {
        "allPassed": all(checks.values()),
        "checks": checks,
    }

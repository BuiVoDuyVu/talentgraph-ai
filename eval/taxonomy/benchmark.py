"""Deterministic versioned skill taxonomy evaluation & evidence harness (TG-038)."""

from __future__ import annotations

from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
import tempfile
from typing import Any, Final
import uuid

from eval.synthetic.taxonomy import MAX_TAXONOMY_BYTES
from . import TAXONOMY_BENCHMARK_VERSION
from .normalizer import (
    STATUS_AMBIGUOUS,
    STATUS_MAPPED,
    STATUS_UNMAPPED,
    CompiledTaxonomy,
    compare_versions,
    compile_taxonomy,
    is_safe_trimmed_string,
)

REPO_ROOT: Final[Path] = Path(__file__).resolve().parents[2]
DEMO1_PATH: Final[Path] = REPO_ROOT / "backend" / "src" / "main" / "resources" / "taxonomy" / "demo-1.json"
MVP1_PATH: Final[Path] = REPO_ROOT / "backend" / "src" / "main" / "resources" / "taxonomy" / "mvp-1.json"
EVAL1_PATH: Final[Path] = REPO_ROOT / "eval" / "taxonomy" / "assets" / "eval-1.json"
DEFAULT_CASES_PATH: Final[Path] = REPO_ROOT / "eval" / "taxonomy" / "fixtures" / "normalization_cases.json"

ALLOWED_CASE_ROOT_KEYS: Final[frozenset[str]] = frozenset({"fixtureVersion", "cases"})
ALLOWED_CASE_KEYS: Final[frozenset[str]] = frozenset({"id", "category", "input", "expectedStatus", "expectedSkillId"})
ALLOWED_STATUSES: Final[frozenset[str]] = frozenset({STATUS_MAPPED, STATUS_AMBIGUOUS, STATUS_UNMAPPED})
MAX_CASES: Final[int] = 10_000
MAX_META_LEN: Final[int] = 64
MAX_RAW_CASE_INPUT_LEN: Final[int] = 4_096


@dataclass(frozen=True)
class NormalizationCase:
    case_id: str
    category: str
    raw_input: str
    expected_status: str
    expected_skill_id: str | None


def _is_link_or_junction(path: Path) -> bool:
    if path.is_symlink():
        return True
    is_junction = getattr(os.path, "isjunction", None)
    return bool(is_junction and is_junction(path))


def _validate_safe_path(raw_path: Path | str, *, label: str) -> Path:
    """Reject empty/whitespace paths, NUL chars, Windows extended/device prefixes, and symlinks/junctions."""
    if isinstance(raw_path, str):
        raw_str = raw_path
    elif isinstance(raw_path, Path):
        if not raw_path.parts:
            raise ValueError(f"{label} must not be empty")
        raw_str = str(raw_path)
    else:
        raise ValueError(f"{label} must be a Path or non-empty string")

    if not raw_str.strip():
        raise ValueError(f"{label} must not be empty")
    if "\x00" in raw_str:
        raise ValueError(f"{label} contains NUL character")
    if raw_str.startswith(("\\\\", "//")):
        raise ValueError(f"Refusing extended, device, or UNC path prefix in {label}")

    probe = Path(raw_str)
    abs_probe = probe if probe.is_absolute() else Path.cwd() / probe
    normed = Path(os.path.normpath(str(abs_probe)))

    # Check both uncollapsed and lexically collapsed ancestors so nonexistent/../<symlink> cannot bypass.
    for candidate in (abs_probe, *abs_probe.parents, normed, *normed.parents):
        if _is_link_or_junction(candidate):
            raise ValueError(f"Refusing symlink or junction in {label}: {candidate}")

    resolved = normed.resolve()
    if str(resolved).startswith(("\\\\", "//")):
        raise ValueError(f"Refusing extended or UNC resolved path in {label}")
    for candidate in (resolved, *resolved.parents):
        if _is_link_or_junction(candidate):
            raise ValueError(f"Refusing symlink or junction in resolved {label}: {candidate}")
    return resolved


def _is_within_dir(target: Path, parent: Path) -> bool:
    norm_target = Path(os.path.normcase(str(target.resolve())))
    norm_parent = Path(os.path.normcase(str(parent.resolve())))
    return norm_target == norm_parent or norm_parent in norm_target.parents


def _reject_duplicate_keys(pairs: list[tuple[str, Any]]) -> dict[str, Any]:
    obj: dict[str, Any] = {}
    for key, value in pairs:
        if key in obj:
            raise ValueError(f"Duplicate JSON object key in cases fixture: {key!r}")
        obj[key] = value
    return obj


def _reject_json_constant(token: str) -> Any:
    raise ValueError(f"Non-standard JSON constant rejected in cases fixture: {token!r}")


def load_normalization_cases(path: Path | str) -> tuple[str, str, tuple[NormalizationCase, ...]]:
    """Load and strictly validate immutable normalization benchmark cases (bounded <= 4 MiB)."""
    resolved = _validate_safe_path(path, label="cases path")
    if not resolved.exists() or not resolved.is_file():
        raise ValueError(f"Cases fixture does not exist or is not a regular file: {path}")

    with resolved.open("rb") as fp:
        raw = fp.read(MAX_TAXONOMY_BYTES + 1)
    if len(raw) == 0 or len(raw) > MAX_TAXONOMY_BYTES:
        raise ValueError(f"Cases fixture size violates bounds (1..{MAX_TAXONOMY_BYTES} bytes)")

    sha256_hex = hashlib.sha256(raw).hexdigest()
    try:
        payload = json.loads(
            raw.decode("utf-8"),
            object_pairs_hook=_reject_duplicate_keys,
            parse_constant=_reject_json_constant,
        )
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise ValueError(f"Invalid UTF-8 JSON in cases fixture {path}: {exc}") from exc

    if not isinstance(payload, dict) or set(payload.keys()) != ALLOWED_CASE_ROOT_KEYS:
        raise ValueError("Invalid cases fixture root object schema")

    fixture_version = payload["fixtureVersion"]
    if not is_safe_trimmed_string(fixture_version, max_len=MAX_META_LEN):
        raise ValueError("Invalid fixtureVersion")

    raw_cases = payload["cases"]
    if not isinstance(raw_cases, list) or not raw_cases or len(raw_cases) > MAX_CASES:
        raise ValueError(f"Cases list must contain 1..{MAX_CASES} entries")

    cases: list[NormalizationCase] = []
    seen_ids: set[str] = set()
    for idx, item in enumerate(raw_cases):
        if not isinstance(item, dict) or set(item.keys()) != ALLOWED_CASE_KEYS:
            raise ValueError(f"Invalid case schema at index {idx}")
        cid = item["id"]
        cat = item["category"]
        raw_input = item["input"]
        status = item["expectedStatus"]
        skill_id = item["expectedSkillId"]
        if not is_safe_trimmed_string(cid, max_len=MAX_META_LEN) or cid in seen_ids:
            raise ValueError(f"Invalid or duplicate case id at index {idx}")
        if not is_safe_trimmed_string(cat, max_len=MAX_META_LEN):
            raise ValueError(f"Invalid category at case {cid}")
        if not isinstance(raw_input, str) or len(raw_input) > MAX_RAW_CASE_INPUT_LEN:
            raise ValueError(f"Input must be bounded string at case {cid}")
        if status not in ALLOWED_STATUSES:
            raise ValueError(f"Invalid expectedStatus {status!r} at case {cid}")
        if status == STATUS_MAPPED:
            if not is_safe_trimmed_string(skill_id, max_len=36):
                raise ValueError(f"MAPPED case {cid} requires canonical lowercase expectedSkillId")
            try:
                parsed_uuid = str(uuid.UUID(skill_id))
            except ValueError as exc:
                raise ValueError(f"MAPPED case {cid} has invalid UUID expectedSkillId: {skill_id}") from exc
            if parsed_uuid != skill_id:
                raise ValueError(f"MAPPED case {cid} expectedSkillId must be lowercase canonical UUID: {skill_id}")
        elif skill_id is not None:
            raise ValueError(f"Non-MAPPED case {cid} must have expectedSkillId=null")
        seen_ids.add(cid)
        cases.append(
            NormalizationCase(
                case_id=cid,
                category=cat,
                raw_input=raw_input,
                expected_status=status,
                expected_skill_id=skill_id,
            )
        )

    return fixture_version, sha256_hex, tuple(cases)


def evaluate_taxonomy(compiled: CompiledTaxonomy, cases: tuple[NormalizationCase, ...]) -> dict[str, Any]:
    """Measure exact accuracy, mapped coverage, ambiguity handling, and false-mapping rate."""
    total = len(cases)
    exact_matches = 0
    mismatch_count = 0
    false_mappings = 0
    expected_mapped_total = 0
    expected_mapped_hits = 0
    expected_ambiguous_total = 0
    expected_ambiguous_hits = 0
    actual_ambiguous_total = 0
    expected_unmapped_total = 0
    expected_unmapped_hits = 0

    by_category: dict[str, dict[str, int]] = {}

    for case in cases:
        cat_stats = by_category.setdefault(case.category, {"total": 0, "exact": 0, "falseMappings": 0})
        cat_stats["total"] += 1
        result = compiled.lookup(case.raw_input)

        is_exact = (
            result.status == case.expected_status
            and result.canonical_skill_id == case.expected_skill_id
        )
        is_false_map = (
            result.status == STATUS_MAPPED
            and (case.expected_status != STATUS_MAPPED or result.canonical_skill_id != case.expected_skill_id)
        )

        if is_exact:
            exact_matches += 1
            cat_stats["exact"] += 1
        else:
            mismatch_count += 1
        if is_false_map:
            false_mappings += 1
            cat_stats["falseMappings"] += 1

        if result.status == STATUS_AMBIGUOUS:
            actual_ambiguous_total += 1
        if case.expected_status == STATUS_MAPPED:
            expected_mapped_total += 1
            if is_exact:
                expected_mapped_hits += 1
        elif case.expected_status == STATUS_AMBIGUOUS:
            expected_ambiguous_total += 1
            if is_exact:
                expected_ambiguous_hits += 1
        else:
            expected_unmapped_total += 1
            if is_exact:
                expected_unmapped_hits += 1

    amb_precision = (
        round(expected_ambiguous_hits / actual_ambiguous_total, 6)
        if actual_ambiguous_total > 0
        else 1.0
    )
    amb_recall = (
        round(expected_ambiguous_hits / expected_ambiguous_total, 6)
        if expected_ambiguous_total > 0
        else 1.0
    )

    return {
        "ambiguousPrecision": amb_precision,
        "ambiguousRecall": amb_recall,
        "ambiguousKeys": sorted(compiled.ambiguous_keys),
        "byCategory": {k: by_category[k] for k in sorted(by_category)},
        "exactAccuracy": round(exact_matches / total, 6) if total else 1.0,
        "exactMatches": exact_matches,
        "falseMappingCount": false_mappings,
        "falseMappingRate": round(false_mappings / total, 6) if total else 0.0,
        "mappedCoverage": round(expected_mapped_hits / expected_mapped_total, 6) if expected_mapped_total else 1.0,
        "mappedHits": expected_mapped_hits,
        "mappedTotal": expected_mapped_total,
        "mismatchCount": mismatch_count,
        "skillCount": len(compiled.taxonomy.entries),
        "taxonomySha256": compiled.sha256_hex,
        "taxonomyVersion": compiled.version,
        "totalCases": total,
        "uniqueNormalizedKeys": len(compiled.term_targets),
        "unmappedExactHits": expected_unmapped_hits,
        "unmappedTotal": expected_unmapped_total,
    }


def run_versioned_benchmark(
    *,
    demo1_path: Path = DEMO1_PATH,
    mvp1_path: Path = MVP1_PATH,
    eval1_path: Path = EVAL1_PATH,
    cases_path: Path = DEFAULT_CASES_PATH,
) -> dict[str, Any]:
    """Run deterministic normalization comparison across distinct taxonomy versions."""
    demo1 = compile_taxonomy(demo1_path)
    mvp1 = compile_taxonomy(mvp1_path)
    eval1 = compile_taxonomy(eval1_path)
    versions = (demo1.version, mvp1.version, eval1.version)
    if len(set(versions)) != 3:
        raise ValueError(f"Input taxonomies must have 3 distinct taxonomyVersion values, got {versions}")

    fixture_version, fixture_sha256, cases = load_normalization_cases(cases_path)

    return {
        "benchmarkVersion": TAXONOMY_BENCHMARK_VERSION,
        "casesCount": len(cases),
        "casesFixtureSha256": fixture_sha256,
        "casesFixtureVersion": fixture_version,
        "evaluations": {
            demo1.version: evaluate_taxonomy(demo1, cases),
            mvp1.version: evaluate_taxonomy(mvp1, cases),
            eval1.version: evaluate_taxonomy(eval1, cases),
        },
        "upgradeCompatibility": {
            "demo1_to_mvp1": compare_versions(demo1, mvp1),
            "mvp1_to_eval1": compare_versions(mvp1, eval1),
        },
    }


def write_json_report_atomic(
    report: dict[str, Any],
    output_path: Path | str,
    *,
    repo_root: Path | None = None,
) -> Path:
    """Atomically write JSON report while blocking extended prefixes, symlinks, junctions, and repo dirs."""
    resolved = _validate_safe_path(output_path, label="output_path")
    if resolved == resolved.parent:
        raise ValueError(f"Refusing filesystem root as output_path: {resolved}")
    if resolved.exists() and resolved.is_dir():
        raise ValueError(f"output_path must be a file path, not a directory: {resolved}")

    effective_root = (repo_root or REPO_ROOT).resolve()
    allowed_repo_out = (effective_root / "eval" / "out").resolve()
    if _is_within_dir(resolved, effective_root):
        if resolved == allowed_repo_out or not _is_within_dir(resolved, allowed_repo_out):
            raise ValueError(f"Refusing repository output_path outside gitignored eval/out/: {resolved}")

    resolved.parent.mkdir(parents=True, exist_ok=True)
    payload = (json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode("utf-8")

    with tempfile.TemporaryDirectory(prefix=".tg038-stage-", dir=resolved.parent) as stage_raw:
        staged = Path(stage_raw) / resolved.name
        staged.write_bytes(payload)
        if _is_link_or_junction(resolved):
            raise ValueError(f"Refusing symlink or junction output target: {resolved}")
        os.replace(staged, resolved)
    return resolved

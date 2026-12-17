"""Exact Python mirror of CompiledSkillTaxonomy.java (TG-007 L349) & version compatibility."""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path
from types import MappingProxyType
from typing import Any, Final, Mapping
import unicodedata

from eval.synthetic.taxonomy import (
    ALLOWED_TAXONOMY_VERSION_LEN,
    LoadedTaxonomy,
    MAX_TERM_CODE_POINTS,
    MASK_CHAR,
    SkillEntry,
    load_taxonomy,
)

STATUS_MAPPED: Final[str] = "MAPPED"
STATUS_AMBIGUOUS: Final[str] = "AMBIGUOUS"
STATUS_UNMAPPED: Final[str] = "UNMAPPED"


def is_safe_trimmed_string(value: Any, *, max_len: int) -> bool:
    """Match Java SkillTaxonomyLookup.isSafeTrimmed: trimmed, 1..max_len cp, zero Cc/Cf/Cs/mask."""
    if not isinstance(value, str):
        return False
    if not value or len(value) > max_len or value != value.strip():
        return False
    for ch in value:
        if ch == MASK_CHAR:
            return False
        if unicodedata.category(ch) in ("Cc", "Cf", "Cs"):
            return False
    return True


def normalize_term(raw: Any) -> str | None:
    """Apply TG-007 L349 whole-term normalization (NFC -> lower -> NFC -> single space -> trim).

    Preserves technical punctuation (+, #, ., /, -) so C++, C#, Node.js, Next.js, CI/CD, .NET
    never collapse. Returns None for blank, oversized (> 200 cp), or unsafe characters.
    """
    if not isinstance(raw, str):
        return None
    if not raw or len(raw) > MAX_TERM_CODE_POINTS:
        return None
    for ch in raw:
        if ch == MASK_CHAR:
            return None
        if unicodedata.category(ch) in ("Cc", "Cf", "Cs"):
            return None
    nfc = unicodedata.normalize("NFC", raw)
    folded = unicodedata.normalize("NFC", nfc.lower())
    collapsed = " ".join(folded.split())
    if not collapsed:
        return None
    return collapsed


@dataclass(frozen=True)
class NormalizationResult:
    original_term: str
    normalized_key: str | None
    canonical_skill_id: str | None
    display_name: str | None
    taxonomy_version: str
    status: str


@dataclass(frozen=True)
class CompiledTaxonomy:
    taxonomy: LoadedTaxonomy
    term_targets: Mapping[str, frozenset[str]]
    ambiguous_keys: frozenset[str]

    @property
    def version(self) -> str:
        return self.taxonomy.version

    @property
    def sha256_hex(self) -> str:
        return self.taxonomy.sha256_hex

    def lookup(self, raw_term: Any) -> NormalizationResult:
        original = raw_term if isinstance(raw_term, str) else ""
        key = normalize_term(raw_term)
        if key is None:
            return NormalizationResult(
                original_term=original,
                normalized_key=None,
                canonical_skill_id=None,
                display_name=None,
                taxonomy_version=self.version,
                status=STATUS_UNMAPPED,
            )
        targets = self.term_targets.get(key)
        if not targets:
            return NormalizationResult(
                original_term=original,
                normalized_key=key,
                canonical_skill_id=None,
                display_name=None,
                taxonomy_version=self.version,
                status=STATUS_UNMAPPED,
            )
        if len(targets) > 1:
            return NormalizationResult(
                original_term=original,
                normalized_key=key,
                canonical_skill_id=None,
                display_name=None,
                taxonomy_version=self.version,
                status=STATUS_AMBIGUOUS,
            )
        skill_id = next(iter(targets))
        entry: SkillEntry = self.taxonomy.by_id[skill_id]
        return NormalizationResult(
            original_term=original,
            normalized_key=key,
            canonical_skill_id=entry.canonical_skill_id,
            display_name=entry.display_name,
            taxonomy_version=self.version,
            status=STATUS_MAPPED,
        )


def compile_taxonomy(path: Path) -> CompiledTaxonomy:
    """Load and compile an immutable taxonomy asset into frozen whole-term lookup maps."""
    loaded = load_taxonomy(path)
    raw_index: dict[str, set[str]] = {}
    for entry in loaded.entries:
        for label in (entry.display_name, *entry.aliases):
            key = normalize_term(label)
            if key is None:
                raise ValueError(f"Taxonomy label failed normalization: {label!r}")
            raw_index.setdefault(key, set()).add(entry.canonical_skill_id)
    frozen_index = MappingProxyType({k: frozenset(v) for k, v in raw_index.items()})
    ambiguous = frozenset(k for k, v in frozen_index.items() if len(v) > 1)
    return CompiledTaxonomy(taxonomy=loaded, term_targets=frozen_index, ambiguous_keys=ambiguous)


def are_compatible(version_a: Any, version_b: Any) -> bool:
    """Two taxonomy versions are compatible iff both are safe trimmed strings and equal."""
    return (
        is_safe_trimmed_string(version_a, max_len=ALLOWED_TAXONOMY_VERSION_LEN)
        and is_safe_trimmed_string(version_b, max_len=ALLOWED_TAXONOMY_VERSION_LEN)
        and version_a == version_b
    )


def compare_versions(base: CompiledTaxonomy, target: CompiledTaxonomy) -> dict[str, Any]:
    """Compute a deterministic non-destructive upgrade compatibility report between two versions."""
    preserved_ids: list[str] = []
    missing_ids: list[str] = []
    renamed_ids: list[dict[str, str]] = []
    broken_single_terms: list[dict[str, Any]] = []
    narrowed_ambiguous_terms: list[dict[str, Any]] = []

    for skill_id, base_entry in base.taxonomy.by_id.items():
        target_entry = target.taxonomy.by_id.get(skill_id)
        if target_entry is None:
            missing_ids.append(skill_id)
        else:
            preserved_ids.append(skill_id)
            if target_entry.display_name != base_entry.display_name:
                renamed_ids.append(
                    {
                        "canonicalSkillId": skill_id,
                        "baseDisplayName": base_entry.display_name,
                        "targetDisplayName": target_entry.display_name,
                    }
                )

    for key, base_targets in sorted(base.term_targets.items()):
        target_targets = target.term_targets.get(key, frozenset())
        if len(base_targets) == 1:
            expected_id = next(iter(base_targets))
            if target_targets != {expected_id}:
                broken_single_terms.append(
                    {
                        "normalizedKey": key,
                        "baseTarget": expected_id,
                        "targetTargets": sorted(target_targets),
                    }
                )
        elif not base_targets.issubset(target_targets) or len(target_targets) < 2:
            narrowed_ambiguous_terms.append(
                {
                    "normalizedKey": key,
                    "baseTargets": sorted(base_targets),
                    "targetTargets": sorted(target_targets),
                }
            )

    added_ids = sorted(set(target.taxonomy.by_id.keys()) - set(base.taxonomy.by_id.keys()))
    added_keys = sorted(set(target.term_targets.keys()) - set(base.term_targets.keys()))

    return {
        "addedSkillCount": len(added_ids),
        "addedTermKeyCount": len(added_keys),
        "baseVersion": base.version,
        "brokenSingleTargetTerms": broken_single_terms,
        "missingBaseSkillIds": sorted(missing_ids),
        "narrowedAmbiguousTerms": narrowed_ambiguous_terms,
        "nonDestructiveSuperset": (
            not missing_ids
            and not renamed_ids
            and not broken_single_terms
            and not narrowed_ambiguous_terms
        ),
        "preservedSkillCount": len(preserved_ids),
        "renamedBaseSkills": renamed_ids,
        "targetAmbiguousKeys": sorted(target.ambiguous_keys),
        "targetSkillCount": len(target.taxonomy.entries),
        "targetVersion": target.version,
    }

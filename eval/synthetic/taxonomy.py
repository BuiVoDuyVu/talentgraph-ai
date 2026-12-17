"""Bounded loader for immutable canonical skill taxonomy assets."""

from __future__ import annotations

from dataclasses import dataclass
import hashlib
import json
import os
from pathlib import Path
from types import MappingProxyType
from typing import Any, Final, Mapping
import unicodedata
import uuid

MAX_TAXONOMY_BYTES: Final[int] = 4 * 1024 * 1024
ALLOWED_TAXONOMY_VERSION_LEN: Final[int] = 64
MAX_TERM_CODE_POINTS: Final[int] = 200
MAX_ENTRIES: Final[int] = 5_000
MAX_ALIASES_PER_ENTRY: Final[int] = 100
MASK_CHAR: Final[str] = "\u2588"
ALLOWED_ROOT_KEYS: Final[frozenset[str]] = frozenset({"taxonomyVersion", "entries"})
ALLOWED_ENTRY_KEYS: Final[frozenset[str]] = frozenset({"canonicalSkillId", "displayName", "aliases"})


@dataclass(frozen=True)
class SkillEntry:
    canonical_skill_id: str
    display_name: str
    aliases: tuple[str, ...]


@dataclass(frozen=True)
class LoadedTaxonomy:
    version: str
    sha256_hex: str
    entries: tuple[SkillEntry, ...]
    by_id: Mapping[str, SkillEntry]
    by_name: Mapping[str, SkillEntry]


def _is_link_or_junction(path: Path) -> bool:
    if path.is_symlink():
        return True
    is_junction = getattr(os.path, "isjunction", None)
    return bool(is_junction and is_junction(path))


def _reject_duplicate_keys(pairs: list[tuple[str, Any]]) -> dict[str, Any]:
    obj: dict[str, Any] = {}
    for key, value in pairs:
        if key in obj:
            raise ValueError(f"Duplicate JSON object key in taxonomy: {key!r}")
        obj[key] = value
    return obj


def _reject_json_constant(token: str) -> Any:
    raise ValueError(f"Non-standard JSON constant rejected in taxonomy: {token!r}")


def _validate_clean_string(value: Any, *, field_name: str, max_len: int) -> str:
    if not isinstance(value, str):
        raise ValueError(f"{field_name} must be a string")
    if not value or value != value.strip():
        raise ValueError(f"{field_name} must be non-empty and trimmed")
    if len(value) > max_len:
        raise ValueError(f"{field_name} exceeds maximum length of {max_len} code points")
    for ch in value:
        if ch == MASK_CHAR:
            raise ValueError(f"{field_name} contains disallowed mask character")
        cat = unicodedata.category(ch)
        if cat in ("Cc", "Cf", "Cs"):
            raise ValueError(f"{field_name} contains disallowed control/format/surrogate char (category={cat})")
    return value


def load_taxonomy(path: Path) -> LoadedTaxonomy:
    """Load and strictly validate a canonical taxonomy JSON file (bounded <= 4 MiB)."""
    probe = Path(path)
    if not probe.parts:
        raise ValueError("Taxonomy path must not be empty")
    abs_probe = probe if probe.is_absolute() else Path.cwd() / probe
    for candidate in (abs_probe, *abs_probe.parents):
        if _is_link_or_junction(candidate):
            raise ValueError(f"Refusing symlink or junction in taxonomy path: {candidate}")
    if not abs_probe.exists() or not abs_probe.is_file():
        raise ValueError(f"Taxonomy file does not exist or is not a regular file: {path}")

    with abs_probe.open("rb") as fp:
        raw = fp.read(MAX_TAXONOMY_BYTES + 1)
    if len(raw) == 0 or len(raw) > MAX_TAXONOMY_BYTES:
        raise ValueError(f"Taxonomy file size violates bounds (1..{MAX_TAXONOMY_BYTES} bytes)")

    digest = hashlib.sha256(raw).hexdigest()
    try:
        payload = json.loads(
            raw.decode("utf-8"),
            object_pairs_hook=_reject_duplicate_keys,
            parse_constant=_reject_json_constant,
        )
    except (UnicodeDecodeError, json.JSONDecodeError) as exc:
        raise ValueError(f"Invalid UTF-8 JSON in taxonomy file {path}: {exc}") from exc

    if not isinstance(payload, dict):
        raise ValueError("Taxonomy root must be a JSON object")
    unknown_root = set(payload.keys()) - ALLOWED_ROOT_KEYS
    if unknown_root:
        raise ValueError(f"Unknown taxonomy root fields: {sorted(unknown_root)}")

    version = _validate_clean_string(
        payload.get("taxonomyVersion"),
        field_name="taxonomyVersion",
        max_len=ALLOWED_TAXONOMY_VERSION_LEN,
    )

    raw_entries = payload.get("entries")
    if not isinstance(raw_entries, list) or not raw_entries:
        raise ValueError("Taxonomy entries must be a non-empty list")
    if len(raw_entries) > MAX_ENTRIES:
        raise ValueError(f"Taxonomy entries exceed limit ({MAX_ENTRIES})")

    entries: list[SkillEntry] = []
    by_id: dict[str, SkillEntry] = {}
    by_name: dict[str, SkillEntry] = {}

    for idx, item in enumerate(raw_entries):
        if not isinstance(item, dict):
            raise ValueError(f"Taxonomy entry #{idx} must be an object")
        unknown_entry = set(item.keys()) - ALLOWED_ENTRY_KEYS
        if unknown_entry:
            raise ValueError(f"Taxonomy entry #{idx} has unknown fields: {sorted(unknown_entry)}")

        raw_id = _validate_clean_string(
            item.get("canonicalSkillId"),
            field_name=f"entries[{idx}].canonicalSkillId",
            max_len=36,
        )
        try:
            parsed_uuid = str(uuid.UUID(raw_id))
        except ValueError as exc:
            raise ValueError(f"Taxonomy entry #{idx} has invalid UUID: {raw_id}") from exc
        if parsed_uuid != raw_id:
            raise ValueError(f"Taxonomy entry #{idx} canonicalSkillId must be lowercase canonical UUID: {raw_id}")
        if parsed_uuid in by_id:
            raise ValueError(f"Duplicate canonicalSkillId in taxonomy: {parsed_uuid}")

        display_name = _validate_clean_string(
            item.get("displayName"),
            field_name=f"entries[{idx}].displayName",
            max_len=MAX_TERM_CODE_POINTS,
        )
        lowered_name = display_name.lower()
        if lowered_name in by_name:
            raise ValueError(f"Duplicate displayName in taxonomy: {display_name}")

        raw_aliases = item.get("aliases")
        if not isinstance(raw_aliases, list):
            raise ValueError(f"Taxonomy entry #{idx} aliases must be a list of strings")
        if len(raw_aliases) > MAX_ALIASES_PER_ENTRY:
            raise ValueError(f"Taxonomy entry #{idx} aliases exceed limit ({MAX_ALIASES_PER_ENTRY})")
        clean_aliases = tuple(
            _validate_clean_string(a, field_name=f"entries[{idx}].aliases[{a_idx}]", max_len=MAX_TERM_CODE_POINTS)
            for a_idx, a in enumerate(raw_aliases)
        )

        entry = SkillEntry(
            canonical_skill_id=parsed_uuid,
            display_name=display_name,
            aliases=clean_aliases,
        )
        entries.append(entry)
        by_id[parsed_uuid] = entry
        by_name[lowered_name] = entry

    return LoadedTaxonomy(
        version=version,
        sha256_hex=digest,
        entries=tuple(entries),
        by_id=MappingProxyType(by_id),
        by_name=MappingProxyType(by_name),
    )

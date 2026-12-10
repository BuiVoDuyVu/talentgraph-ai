"""Verify TG-028 taxonomy assets, configuration and immutable migration baselines."""

from pathlib import Path
from typing import cast
from uuid import UUID
import json
import re
import subprocess
import sys
import unicodedata

import yaml


ROOT = Path(__file__).resolve().parents[4]
BASELINE = "e8c54f9"
RESOURCES = Path("backend/src/main/resources")
MIGRATIONS = RESOURCES / "db/migration"
DEMO_SKILLS = (
    ("Spring Framework", "spring framework"),
    ("Spring Boot", "springboot"),
    ("Java", "java"),
    ("JavaScript", "js"),
    ("PostgreSQL", "postgres"),
    ("SQL", "sql"),
)
MVP_SKILLS = {
    "JavaScript": ("ecmascript",),
    "TypeScript": ("ts",),
    "Python": ("py",),
    "Go": ("golang",),
    "C++": ("cpp",),
    "C#": ("csharp",),
    "HTML": ("html5",),
    "CSS": ("css3",),
    "Node.js": ("nodejs",),
    "Spring Boot": ("springboot", "spring-boot"),
    "React": ("reactjs", "react.js"),
    "Next.js": ("nextjs",),
    "Vue": ("vue.js", "vuejs"),
    "Tailwind CSS": ("tailwindcss",),
    "PostgreSQL": ("postgres", "psql"),
    "REST API": ("rest apis", "restful api"),
    "Kubernetes": ("k8s",),
    "CI/CD": ("cicd",),
    "AWS": ("amazon web services",),
}
type Entry = tuple[str, tuple[str, ...]]


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def verify_migration_bytes() -> None:
    paths = subprocess.check_output(
        ["git", "ls-tree", "-r", "--name-only", BASELINE, "--", MIGRATIONS.as_posix()],
        cwd=ROOT, text=True,
    ).splitlines()
    versions = {Path(path).name.split("__", 1)[0] for path in paths}
    require(len(paths) == 8 and versions == {f"V{number}" for number in range(1, 9)},
            "Expected V1-V8 in accepted CR-002 baseline")
    for path in paths:
        expected = subprocess.check_output(["git", "show", f"{BASELINE}:{path}"], cwd=ROOT)
        require((ROOT / path).read_bytes() == expected, f"Applied migration changed: {path}")


def distinct_fields(pairs: list[tuple[str, object]]) -> dict[str, object]:
    fields = dict(pairs)
    require(len(fields) == len(pairs), "Duplicate JSON field in taxonomy asset")
    return fields


def closed_object(value: object, fields: set[str]) -> dict[str, object]:
    if not isinstance(value, dict) or value.keys() != fields:
        raise ValueError("Unexpected taxonomy object fields")
    return cast(dict[str, object], value)


def bounded_list(value: object, min_size: int, max_size: int) -> list[object]:
    if not isinstance(value, list) or not min_size <= len(value) <= max_size:
        raise ValueError("Invalid taxonomy array length or type")
    return cast(list[object], value)


def term(value: object) -> str:
    if not isinstance(value, str) or not 1 <= len(value) <= 200 or value.strip() != value:
        raise ValueError("Taxonomy terms must be trimmed, nonblank strings of at most 200 code points")
    require(not any(unicodedata.category(char) in {"Cc", "Cf", "Cs"} or char == "\u2588"
                    for char in value), "Unsafe taxonomy term")
    return value


def normalized(value: str) -> str:
    nfc = unicodedata.normalize("NFC", value)
    return " ".join(unicodedata.normalize("NFC", nfc.lower()).split())


def read_entry(value: object) -> tuple[UUID, Entry]:
    item = closed_object(value, {"canonicalSkillId", "displayName", "aliases"})
    identifier = term(item["canonicalSkillId"])
    skill_id = UUID(identifier)
    require(str(skill_id) == identifier.lower(), "Invalid taxonomy canonical UUID syntax")
    display = term(item["displayName"])
    aliases = tuple(term(alias) for alias in bounded_list(item["aliases"], 0, 100))
    return skill_id, (display, aliases)


def load_taxonomy(version: str) -> dict[UUID, Entry]:
    path = ROOT / RESOURCES / "taxonomy" / f"{version}.json"
    document = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=distinct_fields)
    asset = closed_object(document, {"taxonomyVersion", "entries"})
    require(asset["taxonomyVersion"] == version, "Taxonomy version does not match filename")
    entries: dict[UUID, Entry] = {}
    for value in bounded_list(asset["entries"], 1, 5_000):
        skill_id, entry = read_entry(value)
        require(skill_id not in entries, "Duplicate canonical skill UUID")
        entries[skill_id] = entry
    return entries


def compile_terms(entries: dict[UUID, Entry]) -> dict[str, set[UUID]]:
    terms: dict[str, set[UUID]] = {}
    for skill_id, (name, aliases) in entries.items():
        for label in (name, *aliases):
            terms.setdefault(normalized(label), set()).add(skill_id)
    return terms


def verify_demo_skills(demo: dict[UUID, Entry], mvp: dict[UUID, Entry]) -> None:
    expected = {UUID(int=number): (name, (alias,))
                for number, (name, alias) in enumerate(DEMO_SKILLS, start=1)}
    require(demo == expected, "demo-1 must match the six exact TG-007 entries")
    index = compile_terms(mvp)
    for skill_id, (name, aliases) in expected.items():
        require(mvp.get(skill_id, ("", ()))[0] == name, f"mvp-1 replaced canonical identity for {name}")
        for text in (name, *aliases):
            require(index.get(normalized(text)) == {skill_id}, f"mvp-1 lost distinct identity for {text}")
    require(index.get("spring") == {UUID(int=1), UUID(int=2)}, "mvp-1 must model Spring ambiguity")
    require({skill_id for skill_id, (_, aliases) in mvp.items() if "spring" in aliases}
            == {UUID(int=1), UUID(int=2)}, "Both Spring entries must declare the exact spring alias")


def verify_mvp_coverage(entries: dict[UUID, Entry]) -> None:
    index = compile_terms(entries)
    require({key for key, ids in index.items() if len(ids) > 1} == {"spring"},
            "Only spring may resolve to multiple canonical IDs")
    for skill_id, (label, _) in entries.items():
        require(index[normalized(label)] == {skill_id}, f"Canonical display name must resolve uniquely: {label}")
    for label, aliases in MVP_SKILLS.items():
        target = index.get(normalized(label), set())
        require(len(target) == 1 and entries[next(iter(target))][0] == label, f"Missing canonical {label}")
        for alias in aliases:
            require(index.get(normalized(alias)) == target, f"Missing distinct alias {alias}")
    source = ROOT / "backend/src/main/java/com/talentgraph/ai/aiusage/provider/MockExtractionProvider.java"
    body = source.read_text(encoding="utf-8").split("SKILL_ALIASES_LONGEST_FIRST =", 1)[1].split(");", 1)[0]
    mock_terms = re.findall(r'\b(?:ci|SkillAlias)\("([^"]+)"', body)
    require(bool(mock_terms), "Unable to read MockExtractionProvider vocabulary")
    for label in mock_terms:
        require(len(index.get(normalized(label), set())) == 1, f"Mock skill must resolve uniquely: {label}")


def verify_taxonomy_config() -> None:
    app = yaml.load((ROOT / RESOURCES / "application.yml").read_text(encoding="utf-8"), Loader=yaml.BaseLoader)
    require(app["app"]["taxonomy"]["active-version"] == "${SKILL_TAXONOMY_VERSION:mvp-1}",
            "Expected configured mvp-1 taxonomy default")


def main() -> None:
    upstream = ROOT / "docs/change-requests/verify_cr002.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream)], cwd=ROOT, check=True)
    verify_migration_bytes()
    demo, mvp = load_taxonomy("demo-1"), load_taxonomy("mvp-1")
    verify_demo_skills(demo, mvp)
    verify_mvp_coverage(mvp)
    verify_taxonomy_config()
    print("PASS V1-V8 bytes, exact demo-1, MVP vocabulary and ambiguity, and active taxonomy configuration")


if __name__ == "__main__":
    main()

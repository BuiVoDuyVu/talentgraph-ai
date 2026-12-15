"""Verify TG-030 search files, migration bytes and module dependencies."""

from pathlib import Path
import re
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[4]
BASE = "c49fda0"
JAVA = Path("backend/src/main/java/com/talentgraph/ai")
MIGRATIONS = Path("backend/src/main/resources/db/migration")
NON_CODE = re.compile(
    r'"""(?:\\.|(?!""")[^\\])*"""'
    r"""|"(?:\\[^\r\n]|[^"\\\r\n])*"|'(?:\\[^\r\n]|[^'\\\r\n])*'"""
    r"|/\*.*?\*/|//[^\r\n]*",
    re.S,
)
MODULE_REFERENCE = re.compile(r"\bcom\s*\.\s*talentgraph\s*\.\s*ai\s*\.\s*(\w+)\s*\.")


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def git_bytes(*args: str) -> bytes:
    return subprocess.check_output(["git", *args], cwd=ROOT)


def verify_migrations() -> None:
    paths = git_bytes("ls-tree", "-r", "--name-only", BASE, "--", MIGRATIONS.as_posix())
    expected = set(paths.decode("ascii").splitlines())
    versions = {Path(name).name.split("__", 1)[0] for name in expected}
    current = {p.relative_to(ROOT).as_posix() for p in (ROOT / MIGRATIONS).rglob("*") if p.is_file()}
    require(len(expected) == 8 and versions == {f"V{version}" for version in range(1, 9)},
            "Accepted baseline must contain exactly V1-V8")
    require(expected == current, "TG-030 migration inventory differs from the accepted baseline")
    for name in sorted(expected):
        require((ROOT / name).read_bytes() == git_bytes("show", f"{BASE}:{name}"),
                f"Changed applied migration: {name}")


def dependencies(module: str) -> set[str]:
    result: set[str] = set()
    for path in (ROOT / JAVA / module).rglob("*.java"):
        code = NON_CODE.sub(" ", path.read_text(encoding="utf-8"))
        result.update(MODULE_REFERENCE.findall(code))
    return result - {module}


def verify_artifacts() -> None:
    for name in (
        "DiscoveryController.java", "DiscoveryProjectionPort.java", "JdbcKeywordSearchRepository.java",
        "KeywordSearchService.java", "KeywordSearchResponse.java", "SearchFilters.java", "JobPublic.java",
    ):
        require((ROOT / JAVA / "discovery" / name).is_file(), f"Missing TG-030 artifact: {name}")
    require(dependencies("discovery") == {"identity", "shared"},
            "Discovery must depend only on identity and shared")
    require(dependencies("aiusage") == {"shared"}, "AI usage must depend only on shared")


def main() -> None:
    upstream = ROOT / "docs/coordination/tasks/TG-029/verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream)], cwd=ROOT, check=True)
    verify_migrations()
    verify_artifacts()
    print("PASS TG-030: V1-V8 bytes, discovery and aiusage dependencies, search and projection artifacts")


if __name__ == "__main__":
    main()

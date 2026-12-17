"""Verify TG-033 hybrid search RRF artifacts and immutable boundaries."""

from graphlib import TopologicalSorter
from pathlib import Path
import re
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[4]
BASELINE = "4e9c4c97e47a6bbe50fe4e7531f14269d1dc353b"
JAVA = Path("backend/src/main/java/com/talentgraph/ai")
MIGRATIONS = Path("backend/src/main/resources/db/migration")
FRONTEND = Path("frontend")
ARCHIVE = Path("archive/phase1-baseline")
ROUTE_POLICY = JAVA / "identity/RoutePolicy.java"
PUBLIC_BROWSE = JAVA / "recruitment/CompanyAndJobService.java"
APP_CONFIG = Path("backend/src/main/resources/application.yml")
FROZEN = (
    "docs/architecture/ADRS.md",
    "docs/architecture/DATABASE-DESIGN.md",
    "docs/api/API-CONTRACT.md",
    "docs/architecture/AI-PIPELINE-DESIGN.md",
    "docs/security/SECURITY-PRIVACY-DESIGN.md",
    "docs/design/UI-UX-SPEC.md",
)
MODULES = {
    "administration", "aiusage", "discovery", "identity", "profiles", "recruitment", "resumes", "shared",
}
JAVA_TOKEN = re.compile(
    r'(?P<text>"""(?:\\.|(?!""")[^\\])*""")'
    r"""|(?P<string>"(?:\\[^\r\n]|[^"\\\r\n])*")|(?P<char>'(?:\\[^\r\n]|[^'\\\r\n])*')"""
    r"|(?P<comment>/\*.*?\*/|//[^\r\n]*)",
    re.S,
)
MODULE_REFERENCE = re.compile(r"\bcom\s*\.\s*talentgraph\s*\.\s*ai\s*\.\s*(\w+)\s*\.")
PUBLIC_BROWSE_FORBIDDEN = re.compile(
    r"EmbeddingProviderPort|embedding|<=>|ReciprocalRankFusion",
    re.I,
)
ARTIFACTS = (
    "discovery/ReciprocalRankFusion.java",
    "discovery/SearchProperties.java",
    "discovery/KeywordSearchService.java",
    "discovery/SearchCursor.java",
    "discovery/KeywordSearchResponse.java",
    "discovery/JdbcKeywordSearchRepository.java",
    "discovery/JdbcSemanticSearchRepository.java",
)


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def git_bytes(*args: str) -> bytes:
    return subprocess.check_output(["git", *args], cwd=ROOT)


def names(manifest: bytes) -> set[str]:
    return set(manifest.decode("utf-8").split("\0")) - {""}


def verify_bytes(path: str) -> None:
    artifact = ROOT / path
    require(artifact.is_file(), f"Missing accepted artifact: {ascii(path)}")
    require(artifact.read_bytes() == git_bytes("show", f"{BASELINE}:{path}"),
            f"Accepted artifact differs from TG-032: {ascii(path)}")


def verify_tree(directory: Path, include_ignored: bool = False) -> set[str]:
    prefix = directory.as_posix()
    baseline = names(git_bytes("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", prefix))
    if include_ignored:
        current = {path.relative_to(ROOT).as_posix() for path in (ROOT / directory).rglob("*") if path.is_file()}
    else:
        current = names(git_bytes("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", prefix))
    require(current == baseline, f"Accepted file inventory differs from TG-032: {prefix}")
    for path in sorted(baseline):
        verify_bytes(path)
    return baseline


def verify_baseline() -> None:
    migrations = verify_tree(MIGRATIONS, include_ignored=True)
    versions = {Path(path).name.split("__", 1)[0] for path in migrations}
    require(len(migrations) == 8 and versions == {f"V{number}" for number in range(1, 9)},
            "Expected V1-V8 in the accepted TG-032 baseline")
    require(len(verify_tree(ARCHIVE, include_ignored=True)) == 4, "Expected four Phase 1 archive files")
    verify_tree(FRONTEND)
    for path in (*FROZEN, ROUTE_POLICY.as_posix()):
        verify_bytes(path)


def dependencies(module: str) -> set[str]:
    result: set[str] = set()
    for path in (ROOT / JAVA / module).rglob("*.java"):
        java = JAVA_TOKEN.sub(" ", path.read_text(encoding="utf-8"))
        result.update(MODULE_REFERENCE.findall(java))
    return result - {module}


def verify_modules() -> None:
    inventory = {path.name for path in (ROOT / JAVA).iterdir() if path.is_dir()}
    require(inventory == MODULES, "Expected seven business modules and shared")
    graph = {module: dependencies(module) for module in sorted(inventory)}
    for references in graph.values():
        require(references <= MODULES, "Unknown module dependency")
    tuple(TopologicalSorter(graph).static_order())
    require(graph["discovery"] == {"identity", "shared"}, "Discovery must depend only on identity and shared")
    require(graph["aiusage"] == {"shared"}, "AI usage must depend only on shared")
    require(not graph["shared"], "Shared must not depend on business modules")


def keep_literal(match: re.Match[str]) -> str:
    return " " if match.lastgroup == "comment" else match.group()


def verify_public_browse() -> None:
    source = (ROOT / PUBLIC_BROWSE).read_text(encoding="utf-8")
    code_and_literals = JAVA_TOKEN.sub(keep_literal, source)
    require(PUBLIC_BROWSE_FORBIDDEN.search(code_and_literals) is None,
            "Public job browse must retain keyword-only retrieval")


def verify_artifacts_and_config() -> None:
    for path in ARTIFACTS:
        require((ROOT / JAVA / path).is_file(), f"Missing TG-033 artifact: {path}")
    app_yml = (ROOT / APP_CONFIG).read_text(encoding="utf-8")
    require("hybrid-pool-size: ${SEARCH_HYBRID_POOL_SIZE:100}" in app_yml,
            "Expected default app.search.hybrid-pool-size=100 in application.yml")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    upstream = ROOT / "docs/coordination/tasks/TG-032/verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream)], cwd=ROOT, check=True)
    verify_baseline()
    verify_modules()
    verify_public_browse()
    verify_artifacts_and_config()
    print("PASS TG-033: immutable baselines, module boundaries, keyword-only public browse and hybrid RRF artifacts")


if __name__ == "__main__":
    main()

"""Verify TG-031 embedding artifacts, scheduler defaults and unchanged boundaries."""

from graphlib import TopologicalSorter
from pathlib import Path
import re
import subprocess
import sys

import yaml


ROOT = Path(__file__).resolve().parents[4]
BASELINE = "465c127abce69ced654210a65d50e85a18aed892"
JAVA = Path("backend/src/main/java/com/talentgraph/ai")
RESOURCES = Path("backend/src/main/resources")
MIGRATIONS = RESOURCES / "db/migration"
ROUTE_POLICY = JAVA / "identity/RoutePolicy.java"
FRONTEND = Path("frontend")
MODULES = {
    "administration", "aiusage", "discovery", "identity", "profiles", "recruitment", "resumes",
    "shared",
}
NON_CODE = re.compile(
    r'"""(?:\\.|(?!""")[^\\])*"""'
    r"""|"(?:\\[^\r\n]|[^"\\\r\n])*"|'(?:\\[^\r\n]|[^'\\\r\n])*'"""
    r"|/\*.*?\*/|//[^\r\n]*",
    re.S,
)
MODULE_REFERENCE = re.compile(r"\bcom\s*\.\s*talentgraph\s*\.\s*ai\s*\.\s*(\w+)\s*\.")
SCHEDULER_DEFAULTS = {
    "application.yml": "${EMBEDDING_SCHEDULER_ENABLED:true}",
    "application-test.yml": False,
    "application-postgres-it.yml": False,
}


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def git_bytes(*args: str) -> bytes:
    return subprocess.check_output(["git", *args], cwd=ROOT)


def names(manifest: bytes) -> set[str]:
    return set(manifest.decode("utf-8").split("\0")) - {""}


def baseline_files(path: Path) -> set[str]:
    return names(git_bytes("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", path.as_posix()))


def verify_bytes(path: str) -> None:
    source = ROOT / path
    require(source.is_file(), f"Missing accepted artifact: {path}")
    require(source.read_bytes() == git_bytes("show", f"{BASELINE}:{path}"),
            f"Accepted artifact differs from TG-030: {path}")


def verify_migrations() -> None:
    baseline = baseline_files(MIGRATIONS)
    versions = {Path(path).name.split("__", 1)[0] for path in baseline}
    current = {
        path.relative_to(ROOT).as_posix()
        for path in (ROOT / MIGRATIONS).rglob("*")
        if path.is_file()
    }
    require(len(baseline) == 8 and versions == {f"V{number}" for number in range(1, 9)},
            "Expected V1-V8 in the accepted TG-030 baseline")
    require(current == baseline, "TG-031 must preserve the V1-V8 migration inventory")
    for path in sorted(baseline):
        verify_bytes(path)


def verify_unchanged_surface() -> None:
    verify_bytes(ROUTE_POLICY.as_posix())
    baseline = baseline_files(FRONTEND)
    current = names(
        git_bytes("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", FRONTEND.as_posix())
    )
    require(current == baseline, "Frontend file inventory differs from the TG-030 baseline")
    for path in sorted(baseline):
        verify_bytes(path)


def dependencies(module: str) -> set[str]:
    result: set[str] = set()
    for path in (ROOT / JAVA / module).rglob("*.java"):
        java = NON_CODE.sub(" ", path.read_text(encoding="utf-8"))
        result.update(MODULE_REFERENCE.findall(java))
    return result - {module}


def verify_modules() -> None:
    inventory = {path.name for path in (ROOT / JAVA).iterdir() if path.is_dir()}
    require(inventory == MODULES, "Expected seven business modules and shared")
    graph = {module: dependencies(module) for module in sorted(inventory)}
    for module, references in graph.items():
        require(references <= MODULES, f"Unknown module dependency in {module}")
    tuple(TopologicalSorter(graph).static_order())
    require(graph["discovery"] == {"identity", "shared"},
            "Discovery must depend only on identity and shared")
    require(graph["aiusage"] == {"shared"}, "AI usage must depend only on shared")
    require(not graph["shared"], "Shared must not depend on business modules")


def verify_artifacts() -> None:
    expected = {
        "EmbeddingMaterializationService.java",
        "EmbeddingMaterializationRepository.java",
        "EmbeddingVectorCodec.java",
        "EmbeddingMaterializationScheduler.java",
        "EmbeddingProperties.java",
    }
    present = {path.name for path in (ROOT / JAVA / "discovery").rglob("*.java")}
    require(expected <= present, f"Missing TG-031 artifacts: {', '.join(sorted(expected - present))}")


def verify_scheduler_defaults() -> None:
    for filename, expected in SCHEDULER_DEFAULTS.items():
        config = yaml.safe_load((ROOT / RESOURCES / filename).read_text(encoding="utf-8"))
        app = config.get("app") if isinstance(config, dict) else None
        embedding = app.get("embedding") if isinstance(app, dict) else None
        actual = embedding.get("scheduler-enabled") if isinstance(embedding, dict) else None
        require(actual == expected and type(actual) is type(expected),
                f"Unexpected app.embedding.scheduler-enabled in {filename}")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    upstream = ROOT / "docs/coordination/tasks/TG-030/verify.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream)], cwd=ROOT, check=True)
    verify_migrations()
    verify_unchanged_surface()
    verify_modules()
    verify_artifacts()
    verify_scheduler_defaults()
    print("PASS TG-031: V1-V8 bytes, RoutePolicy and frontend, module boundaries and embedding artifacts/defaults")


if __name__ == "__main__":
    main()

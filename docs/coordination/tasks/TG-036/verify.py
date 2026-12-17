"""Verify TG-036 discovery UI artifacts, static security hygiene, and immutable boundaries."""

from pathlib import Path
import re
import subprocess
import sys


ROOT = Path(__file__).resolve().parents[4]
BASELINE = "429174158d0d988dc3cba1e490fa08c0a45e76dc"
BACKEND = Path("backend")
MIGRATIONS = Path("backend/src/main/resources/db/migration")
ARCHIVE = Path("archive/phase1-baseline")
FRONTEND_SRC = Path("frontend/src")
FROZEN = (
    "docs/architecture/ADRS.md",
    "docs/architecture/DATABASE-DESIGN.md",
    "docs/api/API-CONTRACT.md",
    "docs/architecture/AI-PIPELINE-DESIGN.md",
    "docs/security/SECURITY-PRIVACY-DESIGN.md",
    "docs/design/UI-UX-SPEC.md",
    "backend/src/main/java/com/talentgraph/ai/identity/RoutePolicy.java",
    "backend/src/main/java/com/talentgraph/ai/identity/IdentitySecurity.java",
    "backend/src/main/resources/application.yml",
)
UI_ARTIFACTS = (
    "features/discovery/CandidateRecommendationsPanel.tsx",
    "features/discovery/CandidateJobSearchPanel.tsx",
    "features/discovery/RecruiterProfileSearchPanel.tsx",
    "features/discovery/DiscoveryUi.test.tsx",
)
FORBIDDEN_UI_PATTERNS = (
    (re.compile(r"\bdangerouslySetInnerHTML\b"), "dangerouslySetInnerHTML"),
    (re.compile(r"\b(?:localStorage|sessionStorage)\b"), "browser web storage"),
    (re.compile(r"\bdocument\.cookie\b"), "document.cookie"),
    (re.compile(r"\beval\s*\("), "eval()"),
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
            f"Accepted artifact differs from TG-035: {ascii(path)}")


def verify_tree(directory: Path, include_ignored: bool = False) -> set[str]:
    prefix = directory.as_posix()
    baseline = names(git_bytes("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", prefix))
    if include_ignored:
        current = {path.relative_to(ROOT).as_posix() for path in (ROOT / directory).rglob("*") if path.is_file()}
    else:
        current = names(git_bytes("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", prefix))
    require(current == baseline, f"Accepted file inventory differs from TG-035: {prefix}")
    for path in sorted(baseline):
        verify_bytes(path)
    return baseline


def verify_baseline() -> None:
    migrations = verify_tree(MIGRATIONS, include_ignored=True)
    versions = {Path(path).name.split("__", 1)[0] for path in migrations}
    require(len(migrations) == 8 and versions == {f"V{number}" for number in range(1, 9)},
            "Expected V1-V8 in the accepted TG-035 baseline")
    baseline_backend = names(git_bytes("ls-tree", "-r", "-z", "--name-only", BASELINE, "--", BACKEND.as_posix()))
    current_backend = names(
        git_bytes("ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", BACKEND.as_posix())
    )
    require(current_backend == baseline_backend, "Accepted backend file inventory differs from TG-035")
    require(git_bytes("diff", BASELINE, "--", BACKEND.as_posix()) == b"",
            "Accepted backend contents differ from TG-035")
    require(len(verify_tree(ARCHIVE, include_ignored=True)) == 4, "Expected four Phase 1 archive files")
    for path in FROZEN:
        verify_bytes(path)


def verify_frontend_artifacts() -> None:
    for rel in UI_ARTIFACTS:
        target = ROOT / FRONTEND_SRC / rel
        require(target.is_file(), f"Missing TG-036 UI artifact: {rel}")
    for path in sorted((ROOT / FRONTEND_SRC).rglob("*.ts*")):
        if path.name.endswith(".test.ts") or path.name.endswith(".test.tsx"):
            continue
        text = path.read_text(encoding="utf-8")
        for pattern, label in FORBIDDEN_UI_PATTERNS:
            require(pattern.search(text) is None, f"Forbidden {label} in {path.relative_to(ROOT).as_posix()}")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    upstream_cr002 = ROOT / "docs/change-requests/verify_cr002.py"
    subprocess.run([sys.executable, "-I", "-B", str(upstream_cr002)], cwd=ROOT, check=True)
    verify_baseline()
    verify_frontend_artifacts()
    print("PASS TG-036: immutable backend/baselines, zero forbidden UI sinks and C5/C6/R3 artifacts")


if __name__ == "__main__":
    main()

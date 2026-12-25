"""TG-050F forward verifier allowing redacted NFR-08 warning preview in ci.yml."""
from hashlib import sha256
from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import re
import subprocess
import sys
from types import ModuleType

ROOT = Path(__file__).resolve().parents[4]
PREVIOUS = "docs/coordination/tasks/TG-050/verify.py"
REVIEWED = "a219590c3ef149e38c0e4b16933db360bc72718b60ff4b6ce46a559697187b57"
WORKFLOW = ".github/workflows/ci.yml"
WARN_START = '              if re.search(r"\\[WARNING\\]|\\bWARN\\s|\\bwarning:", text, re.IGNORECASE):\n'
WARN_END = '                  raise SystemExit(f"Unexpected build or runtime warning in {path.name}")\n'


def require(ok: bool, reason: str) -> None:
    if not ok:
        raise ValueError(reason)


def load_tg050() -> ModuleType:
    path = ROOT / PREVIOUS
    require(path.resolve() == path and sha256(path.read_bytes()).hexdigest() == REVIEWED, "TG-050 changed")
    spec = spec_from_file_location("tg050", path)
    if not spec or not spec.loader:
        raise ImportError("Cannot load TG-050")
    module = module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def verify_baseline(tg048: ModuleType) -> None:
    broker = tg048.broker
    existing = tuple(p for p in broker.PROTECTED if p != broker.JAVA + tg048.SECURITY)
    tasks = ("TG-044", "TG-045", "TG-046", "TG-046H", "TG-047")
    protected = (
        *existing,
        *(f"docs/coordination/tasks/{task}/verify.py" for task in tasks),
        tg048.TEST + "DiscoveryRedisIT.java",
        "docker-compose.yml",
        ".env.example",
        ".env.docker.example",
        broker.RESOURCES + "application.yml",
        broker.RESOURCES + "application-postgres-it.yml",
        broker.RESOURCES + "application-local.yml",
        broker.JAVA + "resumes/ProcessingJobScheduler.java",
        broker.JAVA + "shared/ports/ProfileScreeningSummaryPort.java",
        broker.JAVA + "shared/health/DatabaseReadinessIndicator.java",
        broker.JAVA + "discovery/KeywordSearchService.java",
    )
    names = broker.git("ls-tree", "-r", "--name-only", tg048.BASE, "--", *protected).decode().splitlines()
    require(all(any(n == p or n.startswith(p + "/") for n in names) for p in protected), "Missing baseline")
    for rev in (("--cached", tg048.BASE), ()):
        require(not broker.git("diff", "--name-only", "--no-ext-diff", *rev, "--", *protected), "Protected diff")
    require(not broker.git("ls-files", "--others", "--exclude-standard", "-z", "--", *protected), "Protected file")
    tg048.tg047.old.BASE = tg048.BASE
    tg048.tg047.old.verify_bytes(names)
    migrations = {n for n in names if n.startswith(broker.MIGRATIONS + "/")}
    actual = {p.relative_to(ROOT).as_posix() for p in (ROOT / broker.MIGRATIONS).rglob("*") if not p.is_dir()}
    require(len(migrations) == 10 and migrations == actual, "Expected unchanged V1-V10")


def verify_ci_diagnostics(tg048: ModuleType) -> None:
    broker = tg048.broker
    base_ci = broker.git("show", tg048.BASE + ":" + WORKFLOW).decode("utf-8").replace("\r\n", "\n")
    curr_ci = broker.read(WORKFLOW).replace("\r\n", "\n")
    require(WARN_START in base_ci and WARN_END in base_ci, "Missing base NFR-08 warning block")
    require(WARN_START in curr_ci and WARN_END in curr_ci, "Missing current NFR-08 warning block")

    base_head, base_rest = base_ci.split(WARN_START, 1)
    base_mid, base_tail = base_rest.split(WARN_END, 1)
    require(base_mid == "", "Unexpected base NFR-08 warning body")

    curr_head, curr_rest = curr_ci.split(WARN_START, 1)
    curr_mid, curr_tail = curr_rest.split(WARN_END, 1)

    require(curr_head == base_head, "Disallowed edit in ci.yml before NFR-08 warning block")
    require(curr_tail == base_tail, "Disallowed edit in ci.yml after NFR-08 warning block")
    for token in (
        "matches[:5]",
        "Bearer",
        "authorization|cookie|set-cookie|password|secret|token",
        "+ sensitive",
        "[REDACTED]",
        "for value in credentials:",
        "safe[:200]",
    ):
        require(token in curr_mid, f"Missing redacted NFR-08 diagnostic guard: {token}")
    require("continue-on-error" not in curr_mid and not re.search(r"\bpass\b", curr_mid), "Unsafe NFR-08 diagnostic block")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    tg050 = load_tg050()
    tg048 = tg050.load_tg048()
    verify_baseline(tg048)
    verify_ci_diagnostics(tg048)
    tg048.tg046.verify_dag()
    tg048.tg046.verify_settings()
    tg048.tg046.verify_cache()
    tg048.tg047.old.verify_relay()
    tg048.tg046.verify_ci()
    tg048.tg047.tg046h.verify_hardening()
    tg048.tg047.verify_v10_and_queries()
    tg048.verify_identity()
    tg048.verify_controls()
    tg050.verify_tg050()
    subprocess.run([sys.executable, "-I", "-B", "docs/change-requests/verify_cr002.py"], cwd=ROOT, check=True)
    print("PASS TG-050F: TG-050 baselines preserved with redacted NFR-08 warning diagnostics in ci.yml")


if __name__ == "__main__":
    main()

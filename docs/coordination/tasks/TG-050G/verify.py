"""TG-050G: allow only the PostgreSQL 18 volume target change in Compose."""
from hashlib import sha256
from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import subprocess
import sys
from types import ModuleType

ROOT = Path(__file__).resolve().parents[4]
BASE = "88e8852e63b8e38b635d29ff3839444c5054d4d0"
PREVIOUS = "docs/coordination/tasks/TG-050F/verify.py"
REVIEWED = "43edc8e7c5cd7d5cb995d204413e7471c44d3963421657c0ff6219530d295f42"
COMPOSE = "docker-compose.yml"
PG_VOLUME = "postgres_data:/var/lib/postgresql"


def require(ok: bool, reason: str) -> None:
    if not ok:
        raise ValueError(reason)


def load_tg050f() -> ModuleType:
    path = ROOT / PREVIOUS
    require(path.resolve() == path and sha256(path.read_bytes()).hexdigest() == REVIEWED, "TG-050F changed")
    spec = spec_from_file_location("tg050f", path)
    if not spec or not spec.loader:
        raise ImportError("Cannot load TG-050F")
    module = module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def verify_locked(tg048: ModuleType, base: str, protected: tuple[str, ...]) -> list[str]:
    broker = tg048.broker
    names = broker.git("ls-tree", "-r", "--name-only", base, "--", *protected).decode().splitlines()
    require(all(any(n == p or n.startswith(p + "/") for n in names) for p in protected), "Missing baseline")
    for rev in (("--cached", base), ()):
        require(not broker.git("diff", "--name-only", "--no-ext-diff", *rev, "--", *protected), "Protected diff")
    require(not broker.git("ls-files", "--others", "--exclude-standard", "-z", "--", *protected), "Protected file")
    tg048.tg047.old.BASE = base
    tg048.tg047.old.verify_bytes(names)
    return names


def verify_baseline(tg048: ModuleType, tg050f: ModuleType) -> None:
    # Both TG-050 verifiers postdate the original TG-048 baseline.
    verify_locked(tg048, BASE, (tg050f.PREVIOUS, PREVIOUS))
    broker = tg048.broker
    existing = tuple(p for p in broker.PROTECTED if p != broker.JAVA + tg048.SECURITY)
    tasks = ("TG-044", "TG-045", "TG-046", "TG-046H", "TG-047")
    protected = (
        *existing,
        *(f"docs/coordination/tasks/{task}/verify.py" for task in tasks),
        tg048.TEST + "DiscoveryRedisIT.java",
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
    names = verify_locked(tg048, tg048.BASE, protected)
    migrations = {n for n in names if n.startswith(broker.MIGRATIONS + "/")}
    actual = {p.relative_to(ROOT).as_posix() for p in (ROOT / broker.MIGRATIONS).rglob("*") if not p.is_dir()}
    require(len(migrations) == 10 and migrations == actual, "Expected unchanged V1-V10")


def verify_compose_pg18_volume(tg048: ModuleType) -> None:
    path = ROOT / COMPOSE
    require(path.resolve() == path and path.is_file(), "Invalid Compose path")
    current = path.read_bytes().decode("utf-8").replace("\r\n", "\n")
    postgres = tg048.tg046.strict_yaml(current)["services"]["postgres"]
    require("PGDATA" not in postgres.get("environment", {}), "PGDATA override forbidden")
    require(postgres["volumes"] == [
        PG_VOLUME,
        "./infra/postgres/init-docker-postgres.sh:/docker-entrypoint-initdb.d/01-init-talentgraph.sh:ro",
    ], "Unexpected PostgreSQL mounts")
    original = tg048.broker.git("show", tg048.BASE + ":" + COMPOSE).decode("utf-8")
    lines = original.replace("\r\n", "\n").split("\n")
    require(lines[13] == "      - " + PG_VOLUME + "/data", "Unexpected Compose baseline at line 14")
    lines[13] = "      - " + PG_VOLUME
    require(current == "\n".join(lines), "Only the PostgreSQL volume on line 14 may change")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    tg050f = load_tg050f()
    tg050 = tg050f.load_tg050()
    tg048 = tg050.load_tg048()
    verify_compose_pg18_volume(tg048)
    verify_baseline(tg048, tg050f)
    tg050f.verify_ci_diagnostics(tg048)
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
    print("PASS TG-050G: PostgreSQL 18 volume target verified, TG-050F guards preserved")


if __name__ == "__main__":
    main()

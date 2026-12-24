"""TG-046H pre-TG-047 baseline hardening governance verifier."""
from hashlib import sha256
from importlib.util import module_from_spec, spec_from_file_location
from pathlib import Path
import re
import subprocess
import sys
from types import ModuleType

ROOT = Path(__file__).resolve().parents[4]
BASE = "ef63564befdb1ec60a9f5a3d77c507a24cf1ff0c"
PREVIOUS = "docs/coordination/tasks/TG-046/verify.py"
REVIEWED = "355021f1a3bc895aa444dc6545af403b72245c467b932669f84eeb8e83b0665f"


def require(ok: bool, message: str) -> None:
    if not ok:
        raise ValueError(message)


def load_tg046() -> ModuleType:
    path = ROOT / PREVIOUS
    require(path.resolve() == path and sha256(path.read_bytes()).hexdigest() == REVIEWED, "TG-046 verifier changed")
    spec = spec_from_file_location("tg046", path)
    if not spec or not spec.loader:
        raise ImportError("Missing TG-046 helper")
    module = module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


tg046 = load_tg046()
old = tg046.old
broker = tg046.broker


def verify_baseline() -> None:
    route_policy = broker.JAVA + "identity/RoutePolicy.java"
    protected = tuple(p for p in broker.PROTECTED if p != route_policy) + (
        old.PREVIOUS, tg046.PREVIOUS, PREVIOUS,
        broker.RESOURCES + "application-postgres-it.yml",
        broker.RESOURCES + "application-local.yml",
        broker.JAVA + "resumes/ProcessingJobScheduler.java",
        broker.JAVA + "shared/health/DatabaseReadinessIndicator.java",
    )
    names = broker.git("ls-tree", "-r", "--name-only", BASE, "--", *protected).decode().splitlines()
    require(all(any(n == p or n.startswith(p + "/") for n in names) for p in protected), "Incomplete baseline")
    for rev in (("--cached", BASE), ()):
        require(not broker.git("diff", "--name-only", "--no-ext-diff", *rev, "--", *protected), "Protected diff")
    require(not broker.git("ls-files", "--others", "--exclude-standard", "-z", "--", *protected),
            "Untracked protected file")
    expected = {n for n in names if n.startswith(broker.MIGRATIONS + "/")}
    actual = {p.relative_to(ROOT).as_posix() for p in (ROOT / broker.MIGRATIONS).rglob("*") if not p.is_dir()}
    require(actual == expected and len(actual) == 9, "Expected exactly V1-V9")
    old.BASE = BASE
    old.verify_bytes(names)


def verify_hardening() -> None:
    # 1. Ghost routes removed and 1-to-1 RequestMappingHandlerMapping parity test present.
    route_policy = tg046.java_code(broker.JAVA + "identity/RoutePolicy.java")
    require("/admin/processing-jobs" not in route_policy and "/admin/cleanups" not in route_policy,
            "Ghost admin routes still present in RoutePolicy")
    parity_test = broker.read("backend/src/test/java/com/talentgraph/ai/identity/RoutePolicyParityTest.java")
    require("RequestMappingHandlerMapping" in parity_test and "containsExactlyElementsOf" in parity_test,
            "Missing 1-to-1 RoutePolicy parity test")

    # 2. Set-based OutboxRepository.reclaimExpired() without per-row SELECT+UPDATE loop.
    outbox_repo = tg046.java_code(broker.MESSAGING + "OutboxRepository.java")
    reclaim = re.search(r"void reclaimExpired\s*\(\s*\)\s*\{(.*?)\n    \}", outbox_repo, re.S)
    require(bool(reclaim), "Missing reclaimExpired method")
    reclaim_body = reclaim[1]
    require("WITH expired AS" in reclaim_body and "FROM expired" in reclaim_body
            and "FOR UPDATE SKIP LOCKED" in reclaim_body and "db.query(" not in reclaim_body,
            "reclaimExpired must use a single set-based SQL update")

    # 3. Early-break on BROKER_UNAVAILABLE in OutboxRelayService.relayOnce().
    outbox_relay = tg046.java_code(broker.MESSAGING + "OutboxRelayService.java")
    relay_once = re.search(r"public int relayOnce\s*\(\s*\)\s*\{(.*?)\n    \}", outbox_relay, re.S)
    require(bool(relay_once) and "BROKER_UNAVAILABLE" in relay_once[1] and "break;" in relay_once[1],
            "Missing BROKER_UNAVAILABLE early-break in relayOnce")

    # 4. AuditTrailService HMAC key guard aligned with KeysetCursor (allMatch + CHANGE_ME_LOCAL_).
    audit = tg046.java_code(broker.JAVA + "administration/AuditTrailService.java")
    require("allMatch(" in audit and "CHANGE_ME_LOCAL_" in audit and "acceptsProfiles(" not in audit,
            "Unsafe AuditTrailService HMAC key profile guard")

    # 5. Stage1CvQualityGate NFKC + zero-width strip + Vietnamese prompt-injection patterns.
    gate = tg046.java_code(broker.JAVA + "resumes/parsing/Stage1CvQualityGate.java")
    require("Normalizer.Form.NFKC" in gate and "Character.FORMAT" in gate
            and "VIETNAMESE_PROMPT_INJECTION_PATTERN" in gate,
            "Missing NFKC/zero-width/Vietnamese prompt-injection defense")

    # 6. UploadContentValidator rejects path traversal & control characters in originalFilename.
    validator = tg046.java_code(broker.JAVA + "resumes/UploadContentValidator.java")
    require("hasUnsafeFilename(" in validator and '".."' in validator and "isISOControl(" in validator,
            "Missing filename traversal guard in UploadContentValidator")

    # 7. PostgreSQL 18 image parity in Compose & CI (zero pg16 remaining).
    compose = tg046.strict_yaml(broker.read("docker-compose.yml"))
    require(compose["services"]["postgres"]["image"] == "pgvector/pgvector:pg18",
            "docker-compose.yml must use pgvector/pgvector:pg18")
    ci_raw = broker.read(tg046.WORKFLOW)
    ci = tg046.strict_yaml(ci_raw)
    require(ci["jobs"]["backend-verify"]["services"]["postgres"]["image"] == "pgvector/pgvector:pg18",
            "ci.yml backend-verify must use pgvector/pgvector:pg18")
    require("pgvector/pgvector:pg16" not in broker.read("docker-compose.yml")
            and "pgvector/pgvector:pg16" not in ci_raw, "Residual pg16 image reference")


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    verify_baseline()
    tg046.verify_dag()
    tg046.verify_settings()
    tg046.verify_cache()
    old.verify_relay()
    tg046.verify_ci()
    verify_hardening()
    subprocess.run([sys.executable, "-I", "-B", "docs/change-requests/verify_cr002.py"], cwd=ROOT, check=True)
    print("PASS TG-046H: baseline hardening, pg18 parity, V1-V9, DAG, broker/Redis isolation and CI")


if __name__ == "__main__":
    main()

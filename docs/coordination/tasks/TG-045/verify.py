"""TG-045 outbox governance and opt-in disposable recovery gate."""

import argparse
from hashlib import sha256
from importlib.util import module_from_spec, spec_from_file_location
from io import BytesIO
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
from types import ModuleType
from uuid import uuid4

ROOT = Path(__file__).resolve().parents[4]
BASE = "2aa6e7242a1499e205abdf87840792b35051ab0d"
PREVIOUS = "docs/coordination/tasks/TG-044/verify.py"
REVIEWED = "831f3885a5ab54d769ead02973f105d6619bd2f9b6a8511572b905f72bf7ab18"
APPLIED_V9 = "912335cfe6636c63e57e043312a92ec8b88174fe68bafcc544fd9fc3983d5c22"
LIVE_CASES = 12


def require(ok: bool, reason: str) -> None:
    if not ok:
        raise ValueError(reason)


def load_broker_checks() -> ModuleType:
    # The live Linux job can have a shallow checkout. Verify the helper before loading it.
    path = ROOT / PREVIOUS
    require(path.resolve() == path and sha256(path.read_bytes()).hexdigest() == REVIEWED,
            "TG-044 verifier changed")
    spec = spec_from_file_location("tg044", path)
    if not spec or not spec.loader:
        raise ImportError("TG-044 helper missing")
    module = module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


broker = load_broker_checks()
MIGRATIONS = broker.MIGRATIONS
V9 = MIGRATIONS + "/V9__transactional_outbox.sql"
PROTECTED = tuple(p for p in broker.PROTECTED if p != MIGRATIONS) + (
    PREVIOUS, "docker-compose.yml", ".env.example", ".env.docker.example",
    broker.JAVA + "resumes/ProcessingJobScheduler.java",
    broker.JAVA + "shared/health/DatabaseReadinessIndicator.java",
)


def verify_bytes(names: list[str]) -> None:
    requests = "".join(f"{BASE}:{name}\n" for name in names).encode()
    blobs = BytesIO(subprocess.check_output(["git", "cat-file", "--batch"], cwd=ROOT, input=requests))
    for name in names:
        path = ROOT / name
        require(path.resolve() == path and path.is_file(), "Missing or linked baseline")
        _, kind, size = blobs.readline().split()
        original = blobs.read(int(size))
        require(kind == b"blob" and blobs.read(1) == b"\n", "Invalid baseline entry")
        content = path.read_bytes()
        if name == "fixtures/synthetic/manifest.json" and content == original.replace(b"\n", b"\r\n"):
            continue
        require(content == original, "Baseline bytes differ: " + name)


def verify_baseline() -> None:
    names = broker.git("ls-tree", "-r", "--name-only", BASE, "--", *PROTECTED, MIGRATIONS).decode().splitlines()
    require(all(any(n == p or n.startswith(p + "/") for n in names) for p in PROTECTED), "Incomplete baseline")
    applied = {n for n in names if n.startswith(MIGRATIONS + "/")}
    actual = {p.relative_to(ROOT).as_posix() for p in (ROOT / MIGRATIONS).rglob("*") if not p.is_dir()}
    require(len(applied) == 8 and actual == applied | {V9}, "Expected V1-V8 plus only V9")
    for rev in (("--cached", BASE), ()):
        diff = broker.git("diff", "--name-only", "-z", "--no-ext-diff", *rev, "--", *PROTECTED, MIGRATIONS)
        require(set(diff.decode().split("\0")) <= {"", V9}, "Protected diff")
    require(not broker.git("ls-files", "--others", "--exclude-standard", "-z", "--", *PROTECTED),
            "Untracked protected file")
    verify_bytes(names)
    require(sha256((ROOT / V9).read_bytes()).hexdigest() == APPLIED_V9, "Applied V9 bytes differ")
    if broker.git("ls-files", "--", V9):
        require(sha256(broker.git("show", ":" + V9)).hexdigest() == APPLIED_V9, "Staged V9 differs")


def verify_ddl(source: str) -> None:
    sql = " ".join(re.sub(r"--[^\n]*", "", source).split())
    required = (
        "CREATE TABLE public.outbox_event ( id UUID PRIMARY KEY,",
        "processing_job_id UUID NOT NULL REFERENCES public.processing_job(id) ON DELETE CASCADE",
        "processing_version INTEGER NOT NULL CHECK (processing_version >= 1)",
        "CHECK (event_type IN ('RESUME_PROCESSING_REQUESTED'))",
        "CHECK (schema_version = 'resume-job-v1')", "correlation_id UUID NOT NULL",
        "payload_json JSONB NOT NULL CHECK ( jsonb_typeof(payload_json) = 'object' AND octet_length(payload_json::text) <= 4096 )",
        "CHECK (state IN ('PENDING', 'PUBLISHING', 'PUBLISHED', 'FAILED', 'CANCELLED'))",
        "CHECK (last_error_code IS NULL OR last_error_code IN ( 'BROKER_UNAVAILABLE', 'BROKER_UNCONFIRMED', "
        "'BROKER_UNROUTED', 'ATTEMPTS_EXHAUSTED', 'JOB_NOT_PENDING' ))",
        "UNIQUE (processing_job_id, event_type)", "CHECK (attempts >= 0)", "CHECK (generation >= 0)",
        "CHECK (state <> 'PUBLISHING' OR (lease_until IS NOT NULL AND generation > 0))",
        "CHECK (state <> 'PUBLISHED' OR (published_at IS NOT NULL AND lease_until IS NULL))",
        "CHECK (state <> 'PENDING' OR lease_until IS NULL)", "CHECK (payload_json = jsonb_build_object(",
        "CREATE INDEX outbox_event_due ON public.outbox_event (next_attempt_at, id) WHERE state = 'PENDING';",
        "CREATE INDEX outbox_event_expiry ON public.outbox_event (lease_until, id) WHERE state = 'PUBLISHING';",
        "CREATE INDEX outbox_event_job ON public.outbox_event (processing_job_id);",
        "GRANT SELECT, INSERT, UPDATE, DELETE ON public.outbox_event TO talentgraph_app;",
    )
    require(all(clause in sql for clause in required), "Missing V9 outbox guard")
    require(not re.search(r"budget|cost_entry|\b(?:ALTER|DROP|REVOKE|TRUNCATE|EXECUTE)\b", sql, re.I),
            "Forbidden V9 operation")
    require(sql.count(";") == 7 and sql.upper().count("GRANT ") == 1, "Unexpected V9 statements")


PG_PASSWORDS = {
    ("spring", "datasource", "password"): "$" + "{TG_TEST_APP_PASSWORD}",
    ("spring", "flyway", "password"): "$" + "{TG_TEST_MIGRATOR_PASSWORD}",
}
DOTTED_OVERRIDE = re.compile(r"outbox\.|\.outbox|\.messaging|rabbitmq\.|\.rabbitmq|autoconfigure\.exclude")
UNSAFE_BROKER = re.compile(r"guest|amqps?://", re.I)


def verify_profile_key(profile: str, path: tuple[str, ...], value: object) -> None:
    key = re.sub(r"[-_\s]", "", path[-1].casefold())
    require(not DOTTED_OVERRIDE.search(key) and not UNSAFE_BROKER.search(key), "Unsafe profile key")
    if "password" in key:
        require(profile == "-postgres-it" and path in PG_PASSWORDS and value == PG_PASSWORDS[path],
                "Unexpected password setting")
    if profile == "-postgres-it":
        full = re.sub(r"[-_\s]", "", ".".join(path).casefold())
        require("rabbitmq" not in key and "spring.autoconfigure" not in full,
                "PostgreSQL profile must inherit broker isolation")


def verify_profile_tree(profile: str, value: object, path: tuple[str, ...] = ()) -> None:
    if isinstance(value, dict):
        for key, entry in value.items():
            require(isinstance(key, str) and key != "<<", "Unsupported profile key")
            child = (*path, key)
            verify_profile_key(profile, child, entry)
            verify_profile_tree(profile, entry, child)
    elif isinstance(value, list):
        for entry in value:
            verify_profile_tree(profile, entry, (*path, "[]"))
    else:
        require(isinstance(value, str) and not UNSAFE_BROKER.search(value), "Unsafe broker value")


def read_profile(profile: str) -> dict[str, object]:
    import yaml

    class ProfileLoader(yaml.BaseLoader):
        def construct_mapping(self, node: yaml.MappingNode, deep: bool = False) -> dict[str, object]:
            mapping = super().construct_mapping(node, deep)
            require(len(mapping) == len(node.value), "Duplicate profile key")
            return mapping

    source = broker.read(broker.RESOURCES + "application" + profile + ".yml")
    require(not any(isinstance(token, yaml.AliasToken) for token in yaml.scan(source)), "Profile alias")
    root = yaml.load(source, Loader=ProfileLoader)
    verify_profile_tree(profile, root)
    if profile == "-postgres-it":
        for path, expected in PG_PASSWORDS.items():
            require(broker.profile_section(root, *path[:-1]).get(path[-1]) == expected,
                    "Missing PostgreSQL credential placeholder")
    return broker.profile_section(root)


def verify_settings() -> None:
    import yaml
    broker.verify_compose()
    broker.verify_settings()
    for profile in ("", "-test", "-postgres-it"):
        root = read_profile(profile)
        settings = broker.profile_section(root, "app", "messaging", "outbox")
        expected = {"relay-enabled": "false"} if profile else {
            "relay-enabled": "true", "poll-interval-ms": "1000", "lease-seconds": "30", "batch-size": "20",
            "max-attempts": "5", "base-backoff-ms": "1000", "max-backoff-ms": "30000"}
        require(settings == expected, "Unsafe relay settings")
    workflow = yaml.load(broker.read(".github/workflows/ci.yml"), Loader=yaml.BaseLoader)
    steps = workflow["jobs"]["backend-verify"]["steps"]
    live = [s["run"] for s in steps if "--rabbitmq-it" in s.get("run", "")]
    require(len(live) == 1 and '"docs/coordination/tasks/TG-045/verify.py", "--rabbitmq-it"' in
            " ".join(live[0].split()) and PREVIOUS not in live[0], "Wrong live verifier")


def verify_scheduler() -> None:
    scheduler = broker.read(broker.MESSAGING + "OutboxRelayScheduler.java")
    config = broker.read(broker.MESSAGING + "RabbitMqConfiguration.java")
    # Check the declaration and its guard together, ignoring commented-out annotations.
    code = re.sub(r"//[^\n]*|/\*.*?\*/", "", scheduler, flags=re.S)
    config = re.sub(r"//[^\n]*|/\*.*?\*/", "", config, flags=re.S)
    guard = re.search(r"\bAtomicBoolean\s+(\w+)\s*=\s*new\s+AtomicBoolean\(\s*\)", code)
    require(guard is not None, "Missing single-flight flag")
    flag = re.escape(guard[1])
    require(bool(re.search(r"@Scheduled\s*\([^)]*\)\s*public\s+void\s+tick\s*\(\s*\)\s*\{\s*"
                           r"if\s*\(\s*!\s*" + flag + r"\.compareAndSet\(\s*false,\s*true\s*\)\s*\)\s*return;", code))
            and bool(re.search(r"finally\s*\{\s*" + flag + r"\.set\(false\);", code)), "Unsafe scheduled sweep")
    require(bool(re.search(r'@Bean\s+@ConditionalOnProperty\(\s*name\s*=\s*"app\.messaging\.outbox\.relay-enabled"'
                           r'\s*,\s*havingValue\s*=\s*"true"\s*\)\s+OutboxRelayScheduler\s+outboxRelayScheduler\(',
                           config)), "Missing relay bean condition")
    for name in ("OutboxRelayService", "OutboxRelayScheduler", "OutboxWakeup"):
        source = broker.read(broker.MESSAGING + name + ".java")
        require(not re.search(r"\bLOG\s*\.\s*(?:warn|error)\s*\(", source), "Unsafe relay logging")


def verify_cleanup(resume: str) -> None:
    for scope in ("Profile", "Resume"):
        lock = re.search(r"void prelockDerivedFor" + scope + r"\([^{}]*\) \{(.*?)\n    \}", resume, re.S)
        require(bool(lock and "ORDER BY oe.id ASC FOR UPDATE OF oe" in lock[1]), "Missing ordered outbox lock")
        purge = re.search(r"void purgeDerivedFor" + scope + r"\([^{}]*\) \{(.*?)\n    \}", resume, re.S)
        require(bool(purge and re.search(r'DELETE FROM outbox_event[^;]+;\s*db\.update\(\s*"+\s*'
                                         r'DELETE FROM processing_job', purge[1])), "D1/D2 outbox cleanup")
    require("DELETE FROM outbox_event WHERE processing_job_id IN (SELECT id FROM processing_job WHERE resume_id = ?)"
            in " ".join(resume.split()), "D2 outbox purge must not require a profile")


def verify_relay() -> None:
    verify_scheduler()
    folder = broker.MESSAGING
    relay = broker.read(folder + "OutboxRelayService.java")
    repo = broker.read(folder + "OutboxRepository.java")
    for guard in ("PROPAGATION_REQUIRES_NEW", "PROPAGATION_NOT_SUPPORTED", "codec.decode(",
                  "message.messageId()", "message.jobId()", "message.processingVersion()",
                  "message.correlationId()", "publisher.publishOutbox(", "FENCED_ABORTED"):
        require(guard in relay, "Missing relay guard: " + guard)
    for guard in ("FOR UPDATE OF oe SKIP LOCKED", "oe.attempts < ?", "oe.next_attempt_at <= clock_timestamp()",
                  "pj.state = 'PENDING'", "r.revoked_at IS NULL AND p.revoked_at IS NULL",
                  "pj.state IN ('COMPLETED', 'FAILED', 'CANCELLED')", "lease_until <= clock_timestamp()",
                  "OR pj.processing_version <> oe.processing_version", "WHERE state = 'PENDING' AND attempts >= ?",
                  "generation = ? AND lease_until > clock_timestamp()"):
        require(guard in repo, "Missing repository guard: " + guard)
    require("AFTER_COMMIT" in broker.read(folder + "OutboxWakeup.java") and
            "dispatch(" not in broker.read(folder + "ResumeJobPublisher.java"), "Direct publish path")
    require("@ConditionalOnProperty" not in broker.read(folder + "OutboxConfiguration.java"),
            "Outbox persistence must work independently of the broker")
    require("Propagation.MANDATORY" in broker.read(folder + "OutboxWriter.java"), "Non-atomic writer")
    for name in ("ResumeService", "ScreeningService"):
        service = broker.read(broker.JAVA + "resumes/" + name + ".java")
        require(service.count("outbox.enqueue(") == 1, "Missing or duplicate writer path")
    verify_cleanup(broker.read(broker.JAVA + "resumes/ResumeService.java"))


def check_live_log(log: Path, env: dict[str, str], code: int) -> None:
    body = log.read_text("utf8", errors="replace")
    require(all(env[k] not in body for k in env if k.endswith("_PASSWORD")), "Private log leak")
    require(code == 0, "Live broker tests failed")
    for marker in ("resume_delivery", "outbox_relay status=PUBLISHED", "outbox_relay status=FENCED_ABORTED"):
        require(re.search(r"correlationId=[0-9a-fA-F-]{36}\b.*" + marker, body) is not None, "Missing " + marker)
    require(not re.search(r"tg17-private-|\beyJ[\w-]+\.[\w-]+\.[\w-]+|tg_(?:dev_)?refresh=[A-Za-z0-9_-]{16,}", body),
            "Sensitive data in captured log")
    expected = f"Tests run: {LIVE_CASES}, Failures: 0, Errors: 0, Skipped: 0"
    require(f"[INFO] {expected}\n" in body and "BUILD SUCCESS" in body, "Missing live ITs")
    require(not re.search(r"\[WARNING\]|\bWARN\s|\bwarning:", body, re.I), "Unexpected Maven warning")
    print("PASS 12/12 rabbitmq-it, zero warnings")


def integration_maven(pg: str, runner: str, env: dict[str, str], log: Path) -> None:
    repo = Path.home() / ".m2/repository"
    require(repo.is_dir(), "Warm Maven dependencies with unit tests first")
    keys = [item for key in env for item in ("-e", key)]
    args = ["docker", "run", "--rm", "--name", runner, "--network", "container:" + pg,
            "--user", "1000:1000", "--workdir", "/tmp", *keys,
            "-v", f"{repo}:/cache:ro", "-v", f"{ROOT / 'backend/src'}:/input/src:ro",
            "-v", f"{ROOT / 'backend/pom.xml'}:/input/pom.xml:ro", broker.MAVEN, "sh", "-ec",
            "cp -R /input/src /input/pom.xml . && mvn -o -B -Dmaven.repo.local=/cache "
            "test -Dgroups=rabbitmq-it -Dtest.excludedGroups= -DfailIfNoTests=true"]
    with log.open("wb") as output:
        result = subprocess.run(args, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT,
                                env={**os.environ, **env}, timeout=1200)
    check_live_log(log, env, result.returncode)


def live_gate() -> None:
    net = "tg045-" + uuid4().hex[:12]
    app, migrator = secrets.token_hex(24), secrets.token_hex(24)
    credential = os.environ.get("TG_TEST_RABBITMQ_PASSWORD") or secrets.token_hex(24)
    log = Path(os.environ.get("RUNNER_TEMP", ROOT / "backend/target")) / "rabbitmq.log"
    log.parent.mkdir(parents=True, exist_ok=True)
    ids: list[str] = []
    broker.docker("network", "create", "--internal", net)
    try:
        ids.append(broker.launch(net + "-pg", broker.PG, net, dict(POSTGRES_DB="talentgraph_test",
            POSTGRES_USER="postgres", POSTGRES_PASSWORD=secrets.token_hex(24)),
            "--health-cmd", "pg_isready -h 127.0.0.1 -U postgres -d talentgraph_test", "--health-interval", "5s",
            "--health-retries", "30"))
        ids.append(broker.launch(net + "-mq", broker.BROKER, net, dict(RABBITMQ_DEFAULT_USER="talentgraph_broker",
            RABBITMQ_DEFAULT_PASS=credential), "--user", "rabbitmq", "--network-alias", "rabbitmq",
            "--health-cmd", "rabbitmq-diagnostics -q ping", "--health-interval", "10s", "--health-retries", "15"))
        broker.healthy(ids[0])
        broker.bootstrap(ids[0], app, migrator)
        broker.healthy(ids[1])
        env = dict(**broker.MOCK, TG_TEST_DB_URL="jdbc:postgresql://127.0.0.1:5432/talentgraph_test",
                   TG_TEST_APP_USER="talentgraph_app", TG_TEST_APP_PASSWORD=app,
                   TG_TEST_MIGRATOR_USER="talentgraph_migrator", TG_TEST_MIGRATOR_PASSWORD=migrator,
                   RABBITMQ_HOST="rabbitmq", RABBITMQ_USER="talentgraph_broker", RABBITMQ_PASSWORD=credential,
                   HOME="/tmp", MAVEN_CONFIG="/tmp/maven",
                   JAVA_TOOL_OPTIONS="-XX:TieredStopAtLevel=1 -XX:ActiveProcessorCount=3 -Xmx650m")
        integration_maven(ids[0], net + "-runner", env, log)
    finally:
        broker.cleanup(net, ids)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--rabbitmq-it", action="store_true")
    if parser.parse_args().rabbitmq_it:
        live_gate()
        return
    Path(__file__).read_bytes().decode("ascii")
    verify_baseline()
    verify_ddl(broker.read(V9))
    verify_settings()
    verify_relay()
    subprocess.run([sys.executable, "-I", "-B", "docs/change-requests/verify_cr002.py"], cwd=ROOT, check=True)
    print("PASS TG-045: V1-V8 intact, V9 outbox, broker isolation, relay and CI")


if __name__ == "__main__":
    main()

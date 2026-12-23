"""TG-044 governance and opt-in disposable broker integration gate."""

import argparse
from io import BytesIO
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import time
from uuid import uuid4

ROOT = Path(__file__).resolve().parents[4]
BASE = "b8940ab1777d9b38f7574057cde1cdf512359eb7"
BROKER = "rabbitmq:4.4.2-alpine"
PG = "pgvector/pgvector:pg18"
MAVEN = "maven:3.9-eclipse-temurin-21"
JAVA = "backend/src/main/java/com/talentgraph/ai/"
RESOURCES = "backend/src/main/resources/"
MIGRATIONS = RESOURCES + "db/migration"
MESSAGING = JAVA + "resumes/messaging/"
MOCK = dict(AI_PROVIDER_MODE="mock", AI_PAID_DISPATCH_ENABLED="false",
            AI_LIFETIME_CAP_USD="20.000000", OPENAI_API_KEY="")


def require(ok: bool, reason: str) -> None:
    if not ok:
        raise ValueError(reason)


def docker(*args: str, env: dict[str, str] | None = None, stdin: bytes | None = None,
           check: bool = True) -> str:
    result = subprocess.run(["docker", *args], check=check, input=stdin, stdout=subprocess.PIPE,
                            cwd=ROOT, timeout=240, env={**os.environ, **(env or {})})
    return result.stdout.decode().strip()


def launch(name: str, image: str, net: str, settings: dict[str, str], *options: str) -> str:
    keys = [item for key in settings for item in ("-e", key)]
    return docker("run", "-d", "--network", net, "--name", name, *options, *keys, image, env=settings)


def healthy(name: str) -> None:
    for _ in range(90):
        status = docker("inspect", "-f", "{{.State.Health.Status}}", name)
        if status == "healthy":
            require(not docker("port", name), "Published IT ports")
            print("Healthy, no published ports:", name, flush=True)
            return
        require(status != "unhealthy", "Unhealthy service")
        time.sleep(2)
    raise TimeoutError("IT service startup timeout")


def bootstrap(pg: str, app: str, migrator: str) -> None:
    roles = {"APP_DB_USER": "talentgraph_app", "MIGRATOR_DB_USER": "talentgraph_migrator",
             "APP_DB_PASSWORD": app, "MIGRATOR_DB_PASSWORD": migrator}
    keys = [item for key in roles for item in ("-e", key)]
    docker("exec", "-i", *keys, pg, "sh", env=roles,
           stdin=(ROOT / "infra/postgres/init-docker-postgres.sh").read_bytes())
    # V1 repeats the privileged vector setup. Keep actual warnings, omit PostgreSQL NOTICEs.
    docker("exec", pg, "psql", "-v", "ON_ERROR_STOP=1", "-U", "postgres", "-d", "talentgraph_test",
           "-c", "ALTER ROLE talentgraph_migrator SET client_min_messages = WARNING")


def integration_maven(pg: str, runner: str, env: dict[str, str], log: Path) -> None:
    repo = Path.home() / ".m2/repository"
    require(repo.is_dir(), "Warm Maven dependencies with unit tests first")
    keys = [item for key in env for item in ("-e", key)]
    args = ["docker", "run", "--rm", "--name", runner, "--network", "container:" + pg,
            "--user", "1000:1000", "--workdir", "/tmp", *keys,
            "-v", f"{repo}:/cache:ro", "-v", f"{ROOT / 'backend/src'}:/input/src:ro",
            "-v", f"{ROOT / 'backend/pom.xml'}:/input/pom.xml:ro", MAVEN, "sh", "-ec",
            "cp -R /input/src /input/pom.xml . && mvn -o -B -Dmaven.repo.local=/cache "
            "test -Dgroups=rabbitmq-it -Dtest.excludedGroups= -DfailIfNoTests=true"]
    with log.open("wb") as output:
        result = subprocess.run(args, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT,
                                env={**os.environ, **env}, timeout=1200)
    body = log.read_text("utf8", errors="replace")
    require(all(env[k] not in body for k in env if k.endswith("_PASSWORD")), "Private log leak")
    require(result.returncode == 0, "Live broker tests failed")
    require(re.search(r"correlationId=[0-9a-fA-F-]{36}\b.*resume_delivery", body) is not None, "Missing correlation")
    require(not re.search(r"tg17-private-|\beyJ[\w-]+\.[\w-]+\.[\w-]+|tg_(?:dev_)?refresh=[A-Za-z0-9_-]{16,}", body),
            "Sensitive data in captured log")
    require(re.search(r"Tests run: 7, Failures: 0, Errors: 0, Skipped: 0", body) is not None, "Missing live ITs")
    require(not re.search(r"\[WARNING\]|\bWARN\s|\bwarning:", body, re.I), "Unexpected Maven warning")
    print("PASS 7/7 rabbitmq-it, zero warnings")


def live_gate() -> None:
    net = "tg044-" + uuid4().hex[:12]
    app, migrator = secrets.token_hex(24), secrets.token_hex(24)
    broker_credential = os.environ.get("TG_TEST_RABBITMQ_PASSWORD") or secrets.token_hex(24)
    log = Path(os.environ.get("RUNNER_TEMP", ROOT / "backend/target")) / "rabbitmq.log"
    log.parent.mkdir(parents=True, exist_ok=True)
    ids: list[str] = []
    docker("network", "create", "--internal", net)
    try:
        ids.append(launch(net + "-pg", PG, net, dict(POSTGRES_DB="talentgraph_test",
            POSTGRES_USER="postgres", POSTGRES_PASSWORD=secrets.token_hex(24)),
            "--health-cmd", "pg_isready -h 127.0.0.1 -U postgres -d talentgraph_test", "--health-interval", "5s",
            "--health-retries", "30"))
        ids.append(launch(net + "-mq", BROKER, net, dict(RABBITMQ_DEFAULT_USER="talentgraph_broker",
            RABBITMQ_DEFAULT_PASS=broker_credential), "--user", "rabbitmq", "--network-alias", "rabbitmq",
            "--health-cmd", "rabbitmq-diagnostics -q ping", "--health-interval", "10s", "--health-retries", "15"))
        healthy(ids[0])
        bootstrap(ids[0], app, migrator)
        healthy(ids[1])
        env = dict(**MOCK, TG_TEST_DB_URL="jdbc:postgresql://127.0.0.1:5432/talentgraph_test",
                   TG_TEST_APP_USER="talentgraph_app", TG_TEST_APP_PASSWORD=app,
                   TG_TEST_MIGRATOR_USER="talentgraph_migrator", TG_TEST_MIGRATOR_PASSWORD=migrator,
                   RABBITMQ_HOST="rabbitmq", RABBITMQ_USER="talentgraph_broker", RABBITMQ_PASSWORD=broker_credential,
                   HOME="/tmp", MAVEN_CONFIG="/tmp/maven",
                   JAVA_TOOL_OPTIONS="-XX:TieredStopAtLevel=1 -XX:ActiveProcessorCount=3 -Xmx650m")
        integration_maven(ids[0], net + "-runner", env, log)
    finally:
        cleanup(net, ids)


def cleanup(net: str, ids: list[str]) -> None:
    runner = docker("ps", "-aq", "--filter", "name=^/" + net + "-runner$")
    # The --rm runner may disappear between ps and rm. Verify the final state independently.
    if runner:
        docker("rm", "-fv", runner, check=False)
    if ids:
        docker("rm", "-fv", *ids, check=False)
    docker("network", "rm", net, check=False)
    containers = docker("ps", "-aq", "--filter", "name=" + net)
    network = docker("network", "ls", "-q", "--filter", "name=^" + net + "$")
    require(not containers, "IT containers left behind")
    require(not network, "IT network left behind")
    print("Removed disposable IT stack", net)

PROTECTED = (
    MIGRATIONS, "archive/phase1-baseline", "eval", "fixtures/synthetic", "frontend",
    "docs/evaluation/EVALUATION-REPORT.md", "docs/api/API-CONTRACT.md", "docs/architecture/ADRS.md",
    "docs/architecture/AI-PIPELINE-DESIGN.md", "docs/architecture/DATABASE-DESIGN.md",
    "docs/design/UI-UX-SPEC.md", "docs/security/SECURITY-PRIVACY-DESIGN.md",
    RESOURCES + "taxonomy/demo-1.json", RESOURCES + "taxonomy/mvp-1.json",
    JAVA + "identity/RoutePolicy.java", JAVA + "identity/IdentitySecurity.java",
    JAVA + "discovery/MatchingEngine.java",
)


def read(path: str) -> str:
    target = ROOT / path
    require(target.resolve() == target and target.is_file(), "Invalid input path")
    return target.read_text(encoding="utf8")


def git(*args: str) -> bytes:
    return subprocess.check_output(["git", *args], cwd=ROOT)


def verify_baseline() -> None:
    for rev in (("--cached", BASE), ()):
        require(not git("diff", "--name-only", "--no-ext-diff", *rev, "--", *PROTECTED), "Protected diff")
    require(not git("ls-files", "--others", "--exclude-standard", "-z", "--", *PROTECTED),
            "Unexpected file in protected tree")
    names = git("ls-tree", "-r", "--name-only", BASE, "--", *PROTECTED).decode().splitlines()
    require(all(any(n == p or n.startswith(p + "/") for n in names) for p in PROTECTED), "Incomplete baseline")
    migrations = {name for name in names if name.startswith(MIGRATIONS + "/")}
    actual = {p.relative_to(ROOT).as_posix() for p in (ROOT / MIGRATIONS).rglob("*") if p.is_file()}
    require(actual == migrations and len(actual) == 8, "Expected exactly V1-V8, no outbox")
    verify_bytes(names)


def verify_bytes(names: list[str]) -> None:
    request = "".join(f"{BASE}:{name}\n" for name in names).encode()
    blobs = BytesIO(subprocess.check_output(["git", "cat-file", "--batch"], cwd=ROOT, input=request))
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


def verify_compose() -> None:
    import yaml
    doc = yaml.load(read("docker-compose.yml"), Loader=yaml.BaseLoader)
    mq = doc["services"]["rabbitmq"]
    require(mq["image"] == BROKER and mq["user"] == "rabbitmq", "Broker image/user")
    require(mq["networks"] == ["talentgraph-internal"] and not {"ports", "network_mode", "privileged"} & mq.keys(),
            "Broker must stay private")
    require(doc["networks"]["talentgraph-internal"]["internal"] == "true", "Internal network")
    require(mq["volumes"] == ["rabbitmq_data:/var/lib/rabbitmq"], "Broker volume")
    require(mq["healthcheck"]["test"] == ["CMD", "rabbitmq-diagnostics", "-q", "ping"], "Broker health")
    backend = doc["services"]["backend"]
    require(backend["depends_on"]["rabbitmq"]["condition"] == "service_healthy", "Startup order")
    env = backend["environment"]
    require(env["RABBITMQ_ENABLED"] == "true" and env["RABBITMQ_HOST"] == "rabbitmq"
            and env["RABBITMQ_PORT"] == "5672", "Broker settings")
    for key, docker_key in (("RABBITMQ_USER", "RABBITMQ_DEFAULT_USER"), ("RABBITMQ_PASSWORD", "RABBITMQ_DEFAULT_PASS")):
        required = "$" + "{" + key + ":?Set " + key + "}"
        require(mq["environment"][docker_key] == env[key] == required, "Required credential")


def profile_section(value: object, *names: str) -> dict[str, object]:
    for key in names:
        if not isinstance(value, dict) or key not in value:
            raise ValueError("Missing profile section: " + key)
        value = value[key]
    if not isinstance(value, dict):
        raise ValueError("Malformed profile section")
    return value


def verify_profile_values(value: object) -> None:
    if isinstance(value, list):
        for entry in value:
            verify_profile_values(entry)
        return
    if not isinstance(value, dict):
        require(not re.search(r"guest|amqps?://", str(value), re.I), "Unsafe broker credentials")
        return
    for key, entry in value.items():
        # Credentials come directly from the environment. Reject hidden defaults and dotted overrides.
        require(not re.search(r"password|rabbitmq\.|\.rabbitmq|autoconfigure\.exclude", key, re.I),
                "Unsafe profile key")
        verify_profile_values(entry)


def verify_application(filename: str, enabled: str) -> None:
    import yaml
    settings: object = yaml.load(read(RESOURCES + filename), Loader=yaml.BaseLoader)
    excluded = profile_section(settings, "spring", "autoconfigure").get("exclude")
    rabbit = "org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration"
    require(isinstance(excluded, list) and rabbit in excluded, "Missing RabbitAutoConfiguration exclusion")
    broker = profile_section(settings, "app", "messaging", "rabbitmq")
    require(broker.get("enabled") == enabled, "Unsafe broker default")
    verify_profile_values(settings)


def verify_message_privacy() -> None:
    forbidden = ("objectKey", "rawText", "extractedText", "email", "phone", "profileId")
    for record in ("ResumeProcessingMessage.java", "DeadLetterEvent.java"):
        source = read(MESSAGING + record).replace("_", "").casefold()
        require(not any(field.casefold() in source for field in forbidden), "Private message field: " + record)


def verify_settings() -> None:
    verify_application("application.yml", "$" + "{RABBITMQ_ENABLED:false}")
    verify_application("application-test.yml", "false")
    verify_message_privacy()
    for suffix, enabled, host in (("", "false", "localhost"), (".docker", "true", "rabbitmq")):
        lines = read(".env" + suffix + ".example").splitlines()
        expected = {"ENABLED": enabled, "HOST": host, "PORT": "5672", "USER": "talentgraph_broker",
                    "PASSWORD": "CHANGE_ME_LOCAL_RABBITMQ_PASSWORD"}
        for key, value in expected.items():
            matches = [line for line in lines if line.startswith("RABBITMQ_" + key + "=")]
            require(matches == [f"RABBITMQ_{key}={value}"], "Invalid example")
    source = "\n".join(read(p.relative_to(ROOT).as_posix()) for p in (ROOT / MESSAGING).rglob("*.java"))
    for banned in ("SimpleMessageConverter", "ObjectInputStream", "enableDefaultTyping", "activateDefaultTyping"):
        require(banned not in source, "Unsafe message conversion")
    for marker in ("FAIL_ON_UNKNOWN_PROPERTIES", "FAIL_ON_TRAILING_TOKENS", "STRICT_DUPLICATE_DETECTION",
                   "AFTER_COMMIT", "AcknowledgeMode.MANUAL", "setDefaultRequeueRejected(false)",
                   "tg.resume.processing.queue", "tg.resume.retry.exchange", "tg.resume.dlx", "reject-publish"):
        require(marker in source, "Missing dispatch guard: " + marker)
    ci = read(".github/workflows/ci.yml")
    require("5672:" not in ci and "--rabbitmq-it" in ci and ci.count("rabbitmq.log") >= 2
            and ci.count("TG_TEST_RABBITMQ_PASSWORD") >= 2, "Live CI or log guard missing")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--rabbitmq-it", action="store_true")
    if parser.parse_args().rabbitmq_it:
        live_gate()
        return
    Path(__file__).read_bytes().decode("ascii")
    verify_baseline()
    verify_compose()
    verify_settings()
    subprocess.run([sys.executable, "-I", "-B", "docs/change-requests/verify_cr002.py"], cwd=ROOT, check=True)
    print("PASS TG-044: immutable baseline, isolated broker, strict delivery guards and CI")


if __name__ == "__main__":
    main()

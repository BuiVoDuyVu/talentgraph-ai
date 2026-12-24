"""TG-046 governance and isolated live Redis proof."""
import argparse
import ast
from collections.abc import Callable
from hashlib import sha256
from importlib.util import module_from_spec, spec_from_file_location
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
from types import ModuleType
from uuid import uuid4

ROOT = Path(__file__).resolve().parents[4]
BASE = "0bd66681f5844b31652d34d9b4300b68c7d04ca0"
PREVIOUS = "docs/coordination/tasks/TG-045/verify.py"
REVIEWED = "bf62dcbe6066437e6db6d53b3c82c902e74eca27fe3f8ca6c70a96b6f41d7d47"
REDIS = "redis:7.4.2-alpine"
SERVER = 'exec redis-server --appendonly no --save "" --maxmemory 128mb --maxmemory-policy allkeys-lru --requirepass "$REDIS_PASSWORD"'
PING = 'REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping | grep -qx PONG'


def require(ok: bool, message: str) -> None:
    if not ok:
        raise ValueError(message)


def load_helpers() -> ModuleType:
    path = ROOT / PREVIOUS
    require(path.resolve() == path and sha256(path.read_bytes()).hexdigest() == REVIEWED, "TG-045 changed")
    spec = spec_from_file_location("tg045", path)
    if not spec or not spec.loader:
        raise ImportError("Missing TG-045 helper")
    module = module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


old = load_helpers()
broker = old.broker


def check_log(log: Path, env: dict[str, str], code: int) -> None:
    text = log.read_text("utf8", errors="replace")
    require(all(v not in text for k, v in env.items() if k.endswith(("_PASSWORD", "_KEY")) and v),
            "Credential leaked in Redis gate")
    require(not re.search(r"tg17-private-|\beyJ[\w-]+\.[\w-]+\.[\w-]+|tg_(?:dev_)?refresh=[A-Za-z0-9_-]{16,}|RedisDepth", text),
            "Sensitive test telemetry")
    require(not re.search(r"\[WARNING\]|\bWARN\s|\bwarning:", text, re.I), "Unexpected Redis gate warning")
    require(code == 0 and "BUILD SUCCESS" in text and
            "[INFO] Tests run: 8, Failures: 0, Errors: 0, Skipped: 0\n" in text, "Incomplete live Redis suite")
    for marker in ("op=srch status=hit", "op=qemb status=hit", "op=epoch status=bypass"):
        require(bool(re.search(r"correlationId=[0-9a-fA-F-]{36}\b.*discovery_cache " + marker, text)),
                "Missing correlated Redis evidence " + marker)
    require("op=demb status=hit" in text, "Missing document reuse")
    measured = re.search(r"TG046 measured baseline=([0-9/ ]+) cached=([0-9/ ]+) calls=(\d+)/(\d+) reduction=([0-9.]+) settled=0\.000000", text)
    require(measured is not None, "Missing measurement")
    baseline, cached = int(measured[3]), int(measured[4])
    require(baseline == 60 and 0 < cached <= baseline * 0.4 and float(measured[5]) >= 60, "Dedup target")
    print(measured[0])
    print("PASS 8/8 redis-it, 0 warnings, 0 leaks")


def integration_maven(pg: str, runner: str, env: dict[str, str], log: Path) -> None:
    repo = Path.home() / ".m2/repository"
    require(repo.is_dir(), "Warm Maven dependencies with unit tests first")
    keys = [item for key in env for item in ("-e", key)]
    args = ["docker", "run", "--rm", "--name", runner, "--network", "container:" + pg,
            "--user", "1000:1000", "--workdir", "/tmp", *keys,
            "-v", f"{repo}:/cache:ro", "-v", f"{ROOT / 'backend/src'}:/input/src:ro",
            "-v", f"{ROOT / 'backend/pom.xml'}:/input/pom.xml:ro", broker.MAVEN, "sh", "-ec",
            'test "$(id -u)" = 1000 && test "$HOME" = /tmp && cp -R /input/src /input/pom.xml . && '
            "mvn -o -B -Dmaven.repo.local=/cache test -Dgroups=redis-it -Dtest.excludedGroups= -DfailIfNoTests=true"]
    with log.open("wb") as output:
        result = subprocess.run(args, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT,
                                env={**os.environ, **env}, timeout=1200)
    check_log(log, env, result.returncode)


def start_redis(net: str, password: str) -> str:
    return broker.docker("run", "-d", "--network", net, "--name", net + "-redis", "--network-alias", "redis",
                         "--user", "redis", "--health-cmd", PING, "--health-interval", "3s",
                         "--health-retries", "30", "-e", "REDIS_PASSWORD", REDIS, "sh", "-ec", SERVER,
                         env={"REDIS_PASSWORD": password})


def live_gate() -> None:
    net = "tg046-" + uuid4().hex[:12]
    app, migrator = secrets.token_hex(24), secrets.token_hex(24)
    credential = os.environ.get("TG_TEST_REDIS_PASSWORD") or secrets.token_hex(24)
    log = Path(os.environ.get("RUNNER_TEMP", ROOT / "backend/target")) / "redis.log"
    log.parent.mkdir(parents=True, exist_ok=True)
    ids: list[str] = []
    broker.docker("network", "create", "--internal", net)
    try:
        require(broker.docker("network", "inspect", "-f", "{{.Internal}}", net) == "true", "Non-private network")
        ids.append(broker.launch(net + "-pg", broker.PG, net, dict(POSTGRES_DB="talentgraph_test",
            POSTGRES_USER="postgres", POSTGRES_PASSWORD=secrets.token_hex(24)),
            "--health-cmd", "pg_isready -h 127.0.0.1 -U postgres -d talentgraph_test", "--health-interval", "5s",
            "--health-retries", "30"))
        ids.append(start_redis(net, credential))
        broker.healthy(ids[0])
        broker.bootstrap(ids[0], app, migrator)
        broker.healthy(ids[1])
        env = dict(**broker.MOCK, TG_TEST_DB_URL="jdbc:postgresql://127.0.0.1:5432/talentgraph_test",
                   TG_TEST_APP_USER="talentgraph_app", TG_TEST_APP_PASSWORD=app,
                   TG_TEST_MIGRATOR_USER="talentgraph_migrator", TG_TEST_MIGRATOR_PASSWORD=migrator,
                   REDIS_HOST="redis", REDIS_PASSWORD=credential, CACHE_HMAC_KEY=secrets.token_hex(32),
                   HOME="/tmp", MAVEN_CONFIG="/tmp/maven",
                   JAVA_TOOL_OPTIONS="-XX:TieredStopAtLevel=1 -XX:ActiveProcessorCount=3 -XX:+UseSerialGC -Xmx640m")
        integration_maven(ids[0], net + "-runner", env, log)
    finally:
        broker.cleanup(net, ids)


def verify_baseline() -> None:
    protected = (*broker.PROTECTED, old.PREVIOUS, PREVIOUS, broker.RESOURCES + "application-postgres-it.yml",
                 broker.RESOURCES + "application-local.yml", broker.JAVA + "resumes/ProcessingJobScheduler.java",
                 broker.JAVA + "shared/health/DatabaseReadinessIndicator.java")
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


def verify_dag() -> None:
    from graphlib import TopologicalSorter
    java = ROOT / broker.JAVA
    modules = {"identity", "profiles", "recruitment", "resumes", "discovery", "administration", "aiusage", "shared"}
    require({p.name for p in java.iterdir() if p.is_dir()} == modules, "Unexpected modules")
    edges: dict[str, set[str]] = {module: set() for module in modules}
    for module in modules:
        for path in (java / module).rglob("*.java"):
            refs = re.findall(r"\bcom\.talentgraph\.ai\.(\w+)\.", path.read_text("utf8"))
            edges[module].update((set(refs) & modules) - {module})
    tuple(TopologicalSorter(edges).static_order())
    require(not edges["shared"] and not edges["aiusage"] - {"shared"}, "Reversed SPI dependency")


def strict_yaml(text: str) -> dict[str, object]:
    import yaml

    class UniqueLoader(yaml.BaseLoader):
        def construct_mapping(self, node: yaml.MappingNode, deep: bool = False) -> dict[str, object]:
            result = super().construct_mapping(node, deep)
            require(len(result) == len(node.value) and "<<" not in result, "Duplicate or merged YAML")
            return result

    require(not any(isinstance(t, (yaml.AliasToken, yaml.AnchorToken, yaml.TagToken))
                    for t in yaml.scan(text)), "Indirect YAML")
    return broker.profile_section(yaml.load(text, Loader=UniqueLoader))


def normalized(key: str) -> str:
    return re.sub("[^a-z0-9]", "", key.casefold())


def profile_tree(value: object, path: tuple[str, ...] = ()) -> None:
    if isinstance(value, list):
        for entry in value:
            profile_tree(entry, (*path, "[]"))
        return
    if not isinstance(value, dict):
        require(isinstance(value, str) and not re.search(r"guest|(?:redis|amqp)s?://", value, re.I), "Unsafe scalar")
        return
    seen: set[str] = set()
    for key, child in value.items():
        full = (*path, key)
        relaxed = normalized(key)
        require(relaxed not in seen and bool(relaxed), "Duplicate relaxed key")
        seen.add(relaxed)
        if "." in key:
            require(path == ("logging", "level") and key in {
                "org.springframework.web.servlet.PageNotFound",
                "org.springframework.amqp.rabbit.connection.CachingConnectionFactory"}, "Dotted override")
        if any(token in relaxed for token in ("cache", "redis", "hmackey", "password", "autoconfigure")):
            require(key == key.lower() and re.fullmatch("[a-z-]+", key) is not None, "Relaxed override")
        profile_tree(child, full)


def verify_profile(suffix: str) -> None:
    file = broker.RESOURCES + "application" + suffix + ".yml"
    current = strict_yaml(broker.read(file))
    profile_tree(current)
    old.verify_profile_tree(suffix, current)
    # Exact effective tree also denies unrecognized overrides in unrelated subtrees or lists.
    expected = strict_yaml(broker.git("show", BASE + ":" + file).decode())
    if suffix != "-postgres-it":
        exclusions = expected["spring"]["autoconfigure"]["exclude"]
        for name in ("RedisAutoConfiguration", "RedisRepositoriesAutoConfiguration"):
            exclusions.insert(1 if name == "RedisAutoConfiguration" else 2,
                              "org.springframework.boot.autoconfigure.data.redis." + name)
        cache = {"hmac-key": "$" + "{CACHE_HMAC_KEY:}", "redis": {
            "enabled": "$" + "{REDIS_ENABLED:false}", "host": "$" + "{REDIS_HOST:localhost}",
            "port": "$" + "{REDIS_PORT:6379}", "timeout-ms": "1000", "query-embedding-ttl-seconds": "300",
            "document-embedding-ttl-seconds": "600", "search-result-ttl-seconds": "60", "max-entry-bytes": "32768"}}
        expected["app"]["cache"] = {"redis": {"enabled": "false"}} if suffix else cache
    require(current == expected, "Unexpected profile override " + file)


def required(name: str) -> str:
    return "$" + "{" + name + ":?Set " + name + "}"


def verify_inventory(resources: Path) -> None:
    expected = {"application" + suffix + ".yml" for suffix in ("", "-test", "-local", "-postgres-it")}
    actual = {p.relative_to(resources).as_posix() for p in resources.rglob("*")
              if p.name.lower().startswith("application") and p.suffix.lower() in {".yml", ".yaml", ".properties"}}
    require(actual == expected, "Unexpected application profile")


def verify_settings() -> None:
    verify_inventory(ROOT / broker.RESOURCES)
    for suffix in ("", "-test", "-postgres-it"):
        verify_profile(suffix)
    old.verify_settings()
    compose = strict_yaml(broker.read("docker-compose.yml"))
    services = compose["services"]
    require(set(services) == {"postgres", "rabbitmq", "redis", "backend", "frontend"}, "Unexpected service")
    redis = services["redis"]
    require(set(redis["healthcheck"]) == {"test", "interval", "timeout", "retries"}, "Redis healthcheck")
    require(set(redis) == {"image", "user", "networks", "environment", "command", "healthcheck"}, "Redis isolation")
    require(redis["image"] == REDIS and redis["user"] == "redis" and redis["networks"] == ["talentgraph-internal"],
            "Redis identity")
    require(redis["environment"] == {"REDIS_PASSWORD": required("REDIS_PASSWORD")}, "Redis password")
    require(redis["command"] == ["sh", "-ec", SERVER.replace("$", "$$")] and
            redis["healthcheck"]["test"] == ["CMD-SHELL", PING.replace("$", "$$")], "Ephemeral Redis or ping")
    backend = services["backend"]
    require(backend["depends_on"]["redis"] == {"condition": "service_healthy"}, "Redis startup")
    expected = dict(REDIS_ENABLED="true", REDIS_HOST="redis", REDIS_PORT="6379",
                    **{"REDIS_PASSWORD": required("REDIS_PASSWORD"), "CACHE_HMAC_KEY": required("CACHE_HMAC_KEY")})
    require(all(backend["environment"].get(k) == v for k, v in expected.items()), "Backend Redis settings")
    for suffix, enabled, host in (("", "false", "localhost"), (".docker", "true", "redis")):
        example = broker.read(".env" + suffix + ".example").splitlines()
        values = dict(REDIS_ENABLED=enabled, REDIS_HOST=host, REDIS_PORT="6379",
                      **{"REDIS_PASSWORD": "CHANGE_ME_LOCAL_REDIS_PASSWORD", "CACHE_HMAC_KEY": "CHANGE_ME_LOCAL_CACHE_HMAC_KEY"})
        lines = [v for v in example if re.match(r"(?i)^\s*(?:export\s+)?(?:redis|cache)", v)]
        require(lines == [f"{k}={v}" for k, v in values.items()], "Unsafe example")


def java_code(path: str) -> str:
    # Preserve quoted strings (including URLs) while removing both Java comment forms.
    tokens = r'("(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\')|//[^\n]*|/\*.*?\*/'
    return re.sub(tokens, lambda m: m[1] or " ", broker.read(path), flags=re.S)


def verify_cache() -> None:
    pom = broker.read("backend/pom.xml")
    require("spring-boot-starter-data-redis" in pom and "postgres-it,rabbitmq-it,redis-it" in pom, "Redis dependency")
    folder = ROOT / broker.JAVA / "discovery"
    files = {p.relative_to(folder).as_posix(): java_code(p.relative_to(ROOT).as_posix())
             for p in folder.rglob("*.java")}
    require(not re.search(r"ObjectInputStream|JdkSerializationRedisSerializer|(?:enable|activate|set)DefaultTyping"
                          r"|JsonTypeInfo", "\n".join(files.values())), "Unsafe deserialization")
    cache = "\n".join(src for path, src in files.items() if path.startswith("cache/"))
    require(not re.search(r"\.\s*(?:warn|error)\s*\(", cache), "Unsafe cache logging")
    guards = {
        "cache/SearchPageCodec": ("FAIL_ON_UNKNOWN_PROPERTIES", "FAIL_ON_TRAILING_TOKENS",
            "STRICT_DUPLICATE_DETECTION", "AES/GCM/NoPadding", "updateAAD(", "IV_BYTES = 12"),
        "cache/RedisCacheKeyCodec": ("HmacSHA256",),
        "cache/RedisCacheConfiguration": ("allMatch(",),
        "cache/CacheEpochs": ("afterCommit()", "registerSynchronization(", "account:", "GLOBAL"),
        "cache/ScopedDiscoveryCache": ("discovery_cache op=",),
        "DiscoveryCacheSnapshot": ("last_sequence FROM revocation_cursor", "journal.coverage(", "OLDER_SNAPSHOT"),
        "KeywordSearchService": ("jobsByIds", "profilesByIds", "cache.putPage", "fence.sequence()"),
        "EmbeddingMaterializationService": ("row.authorityId()", "cache.putVector", "EmbeddingVectorCodec.encode"),
        "SemanticQueryEmbedding": ("cache.putVector", "EmbeddingVectorCodec.encode")}
    for name, markers in guards.items():
        require(all(m in files.get(name + ".java", "") for m in markers), "Missing guard " + name)
    verify_invalidation()


def verify_invalidation() -> None:
    for path, marker in (("identity/AccountModerationPort", "account"),
                         ("identity/AdminPopulationGuard", "account"),
                         ("shared/revocation/LocalRevocationJournal", "membership"),
                         ("shared/revocation/LocalRevocationJournal", "replay"),
                         ("profiles/CleanupService", "account"),
                         ("profiles/ProfileService", "account"),
                         ("discovery/DiscoveryProjectionPort", "company"),
                         ("discovery/DiscoveryProjectionPort", "profile")):
        source = java_code(broker.JAVA + path + ".java")
        require(bool(re.search(r"\binvalidation\." + marker + r"\s*\(", source)), "Missing invalidation " + path)


SCAN = "Check NFR-08 captured logs"
CLEANUP = "Remove private logs"
POLICY = "Check Compose isolation with Trivy"
WORKFLOW = ".github/workflows/ci.yml"


def checked_steps(job: dict[str, object], backend: bool) -> dict[str, str]:
    allowed = {SCAN: "$" + "{{ !cancelled() }}", CLEANUP: "always()"} if backend else {}
    require(not {"if", "continue-on-error"}.intersection(job), "Conditional CI job")
    scripts: dict[str, str] = {}
    for step in job["steps"]:
        name = step.get("name", "")
        require("continue-on-error" not in step and step.get("if") == allowed.get(name), "Conditional step " + name)
        if not name or "run" not in step:
            continue
        require(name not in scripts, "Duplicate step " + name)
        if name in (SCAN, "Run live RabbitMQ and PostgreSQL 18 tests", "Run live Redis and PostgreSQL 18 tests"):
            require(step.get("shell") == "python", "Wrong live shell")
        else:
            require("shell" not in step, "Unexpected shell")
        scripts[name] = step["run"]
    return scripts


def verify_live_steps(scripts: dict[str, str], reference: str) -> None:
    # Compare executable ASTs against the accepted TG-045 runner. Comments cannot satisfy the gate.
    for task, service in (("TG-045", "RabbitMQ"), ("TG-046", "Redis")):
        name = "Run live " + service + " and PostgreSQL 18 tests"
        expected = reference.replace("TG-045", task).replace("rabbitmq", service.lower())
        expected = expected.replace("RABBITMQ", service.upper())
        actual = ast.parse(scripts.get(name, ""))
        require(ast.dump(actual) == ast.dump(ast.parse(expected)), "Inactive or unmasked runner " + task)
        command = f'subprocess.run([sys.executable, "-I", "-B", "docs/coordination/tasks/{task}/verify.py", '
        command += f'"--{service.lower()}-it"], check=True)'
        require(ast.dump(actual.body[-1]) == ast.dump(ast.parse(command).body[0]), "Missing checked run " + task)
    scan = ast.unparse(ast.parse(scripts.get(SCAN, "")))
    for name in ("unit.log", "postgres.log", "rabbitmq.log", "redis.log"):
        require(name in scan and name in shell(scripts.get(CLEANUP, "")), "Missing log " + name)
    require(all(s in scan for s in ("TG_TEST_REDIS_PASSWORD", "TG_TEST_RABBITMQ_PASSWORD", "len(existing) != 4",
                                    "unit, postgres, rabbit, redis", "WARN", "discovery_cache")), "NFR-08")


def shell(script: str) -> str:
    return "\n".join(line for line in re.sub(r"(?m)(?:^|[ \t]+)#.*$", "", script).splitlines() if line.strip())


REDIS_RULE = '''package talentgraph.compose.TG046
import rego.v1
safe if {
    cache := input.services.redis
    backend := input.services.backend
    cache.image == "redis:7.4.2-alpine"
    cache.user == "redis"
    cache.networks == ["talentgraph-internal"]
    input.networks["talentgraph-internal"].internal == true
    not cache.ports
    not cache.network_mode
    not cache.privileged
    not cache.volumes
    not cache.entrypoint
    not cache.cap_add
    not cache.devices
    not cache.security_opt
    not cache.mounts
    not cache.healthcheck.disable
    object.keys(input.services) == {"postgres", "rabbitmq", "redis", "backend", "frontend"}
    object.keys(cache) == {"image", "user", "networks", "environment", "command", "healthcheck"}
    object.keys(cache.healthcheck) == {"test", "interval", "timeout", "retries"}
    backend.environment.REDIS_ENABLED == "true"
    backend.environment.REDIS_HOST == "redis"
    backend.environment.REDIS_PORT == "6379"
    cache.environment.REDIS_PASSWORD == "PASSWORD_PLACEHOLDER"
    backend.environment.REDIS_PASSWORD == cache.environment.REDIS_PASSWORD
    backend.environment.CACHE_HMAC_KEY == "HMAC_PLACEHOLDER"
    backend.depends_on.redis.condition == "service_healthy"
    cache.command == ["sh", "-ec", `SERVER`]
    cache.healthcheck.test == ["CMD-SHELL", `PING`]
}
deny contains "Unsafe Redis Compose configuration" if {
    not safe
}'''


def verify_policies(script: str, accepted: str) -> None:
    # Pin TG044 in full and reuse its checked Docker + jq invocation for the second policy.
    require(script.startswith(accepted) and "not broker.ports" in accepted and "not safe" in accepted,
            "Changed TG044 policy or invocation")
    suffix = script[len(accepted):]
    runner = shell(accepted).split("\nPOLICY\n")[1].replace("tg044", "tg046").replace("TG044", "TG046")
    runner = runner.replace("compose-scan", "redis-scan")
    rule = REDIS_RULE.replace("PASSWORD_PLACEHOLDER", required("REDIS_PASSWORD"))
    rule = rule.replace("HMAC_PLACEHOLDER", required("CACHE_HMAC_KEY"))
    rule = rule.replace("`SERVER`", "`" + SERVER.replace("$", "$$") + "`")
    rule = rule.replace("`PING`", "`" + PING.replace("$", "$$") + "`")
    header = "cat > \"$RUNNER_TEMP/tg046.rego\" <<'POLICY'"
    require(shell(suffix) == "\n".join((header, rule, "POLICY", runner)), "Unsafe TG046 policy or scan")
    require("#   id: TG046" in suffix and "#   severity: HIGH" in suffix, "Wrong TG046 metadata")


def verify_ci() -> None:
    source = broker.read(WORKFLOW)
    jobs = strict_yaml(source)["jobs"]
    accepted = strict_yaml(broker.git("show", BASE + ":" + WORKFLOW).decode())["jobs"]
    require(not re.search(r"(?<![0-9])6379(?![0-9])", source.replace('backend.environment.REDIS_PORT == "6379"', "")),
            "Published Redis port")
    backend = checked_steps(jobs["backend-verify"], True)
    previous = checked_steps(accepted["backend-verify"], True)
    verify_live_steps(backend, previous["Run live RabbitMQ and PostgreSQL 18 tests"])
    security = checked_steps(jobs["compose-and-security-config"], False)
    original = checked_steps(accepted["compose-and-security-config"], False)
    require(security.get("Scan both Dockerfiles") == original["Scan both Dockerfiles"], "Dockerfile scan")
    verify_policies(security.get(POLICY, ""), original[POLICY])


def must_reject(check: Callable[[], None], label: str) -> int:
    try:
        check()
    except (ValueError, SyntaxError):
        return 1
    raise AssertionError("Accepted negative probe: " + label)


def probe_change(check: Callable[[], None], path: str, before: str, after: str) -> int:
    from unittest.mock import patch
    original = broker.read
    text = original(path)
    require(before in text, "Missing probe target " + before)

    def changed(name: str) -> str:
        return text.replace(before, after) if name == path else original(name)

    with patch.object(broker, "read", changed):
        return must_reject(check, before)


def probe_settings() -> int:
    from tempfile import TemporaryDirectory
    total = 0
    target_dir = ROOT / "backend/target"
    target_dir.mkdir(exist_ok=True)
    with TemporaryDirectory(dir=target_dir) as folder:
        for suffix in ("", "-test", "-local", "-postgres-it"):
            (Path(folder) / ("application" + suffix + ".yml")).touch()
        verify_inventory(Path(folder))
        for name in ("application.properties", "application-extra.yml", "application.yaml"):
            extra = Path(folder) / name
            extra.touch()
            total += must_reject(lambda: verify_inventory(Path(folder)), name)
            extra.unlink()
    for key, value in (("entrypoint", "[redis-server]"), ("cap_add", "[NET_ADMIN]"), ("ports", "[6379]")):
        target = "    image: " + REDIS
        total += probe_change(verify_settings, "docker-compose.yml", target, target + "\n    " + key + ": " + value)
    total += probe_change(verify_settings, "docker-compose.yml", "  redis:\n    image:",
                          "  redis_public: {image: redis}\n  redis:\n    image:")
    target = "    healthcheck:\n      test: ['CMD-SHELL', 'REDISCLI_AUTH"
    total += probe_change(verify_settings, "docker-compose.yml", target,
                          target.replace("      test:", "      disable: true\n      test:"))
    return total


def probe_java() -> int:
    base = broker.JAVA + "discovery/cache/"
    total = 0
    for call in ("otherLogger.warn(", "logger . error (", "LOG.warn("):
        total += probe_change(verify_cache, base + "CacheEpochs.java", "LOG.info(", call)
    for path, token in (("discovery/cache/SearchPageCodec", "cipher.updateAAD("),
                        ("identity/AdminPopulationGuard", "invalidation.account("),
                        ("shared/revocation/LocalRevocationJournal", "invalidation.replay(")):
        for replacement in ("/* " + token + " */", "// " + token):
            total += probe_change(verify_cache, broker.JAVA + path + ".java", token, replacement)
    return total


def probe_steps() -> int:
    total = 0
    for option in ("if: false", "continue-on-error: true"):
        for name in ("backend-verify", "compose-and-security-config"):
            prefix = "  " + name + ":\n"
            total += probe_change(verify_ci, WORKFLOW, prefix, prefix + "    " + option + "\n")
        for name in ("Run live RabbitMQ and PostgreSQL 18 tests", "Run live Redis and PostgreSQL 18 tests",
                     SCAN, POLICY, "Scan both Dockerfiles"):
            prefix = "      - name: " + name + "\n"
            if name == SCAN and option.startswith("if"):
                total += probe_change(verify_ci, WORKFLOW, "if: $" + "{{ !cancelled() }}", option)
            else:
                total += probe_change(verify_ci, WORKFLOW, prefix, prefix + "        " + option + "\n")
    for port in ("127.0.0.1:16380:6379", "6379:6379", "6379"):
        total += probe_change(verify_ci, WORKFLOW, "127.0.0.1:5432:5432", port)
    return total


def probe_scripts() -> int:
    total = 0
    for rule, service in (("tg044", "broker"), ("tg046", "cache")):
        command = "aquasec/trivy:0.76.2 config --misconfig-scanners yaml --config-check /checks/" + rule + ".rego"
        for replacement in ("true", "# " + command):
            total += probe_change(verify_ci, WORKFLOW, command, replacement)
        guard = "not " + service + ".ports"
        total += probe_change(verify_ci, WORKFLOW, guard, "# " + guard)
        script = broker.read(WORKFLOW)
        start = script.index("safe if {", script.index("package talentgraph.compose." + rule.upper()))
        body = script[start:script.index("          deny contains", start)]
        total += probe_change(verify_ci, WORKFLOW, body, "safe if { true }\n")
    for task, flag in (("TG-045", "rabbitmq"), ("TG-046", "redis")):
        first = 'subprocess.run([sys.executable, "-I", "-B", "docs/coordination/tasks/' + task + '/verify.py",'
        command = first + '\n                          "--' + flag + '-it"], check=True)'
        total += probe_change(verify_ci, WORKFLOW, command, "# " + command.replace("\n", " "))
        total += probe_change(verify_ci, WORKFLOW, command, command.replace("check=True", "check=False"))
    return total


def main() -> None:
    parser = argparse.ArgumentParser()
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--redis-it", action="store_true")
    group.add_argument("--negative-probes", action="store_true")
    options = parser.parse_args()
    if options.redis_it:
        live_gate()
        return
    Path(__file__).read_bytes().decode("ascii")
    verify_baseline()
    verify_dag()
    verify_settings()
    verify_cache()
    verify_ci()
    if options.negative_probes:
        total = probe_settings() + probe_java() + probe_steps() + probe_scripts()
        print(f"PASS TG-046 rejected {total} negative probes", flush=True)
    subprocess.run([sys.executable, "-I", "-B", "docs/change-requests/verify_cr002.py"], cwd=ROOT, check=True)
    print("PASS TG-046: frozen baselines, DAG, Redis and broker isolation, profiles, codecs and CI")


if __name__ == "__main__":
    main()

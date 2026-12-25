"""TG-048 scoped security checks and disposable, mock-only Redis integration tests."""

import argparse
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
BASE = "0185119850cf1c8a851ebb73fda5d89b84f91577"
PREVIOUS = "docs/coordination/tasks/TG-047/verify.py"
REVIEWED = "1ab55e141913fa1833df67e9ffa9a7e9668da085355bde61a30246c84ef0975e"
TEST = "backend/src/test/java/com/talentgraph/ai/"
SECURITY = "identity/IdentitySecurity.java"


def require(ok: bool, reason: str) -> None:
    if not ok:
        raise ValueError(reason)


def previous() -> ModuleType:
    path = ROOT / PREVIOUS
    require(path.resolve() == path and sha256(path.read_bytes()).hexdigest() == REVIEWED, "TG-047 changed")
    spec = spec_from_file_location("tg047", path)
    if not spec or not spec.loader:
        raise ImportError("Cannot load TG-047")
    module = module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


tg047 = previous()
tg046 = tg047.tg046
broker = tg047.broker


def verify_baseline() -> None:
    existing = tuple(p for p in broker.PROTECTED if p != broker.JAVA + SECURITY)
    tasks = ("TG-044", "TG-045", "TG-046", "TG-046H", "TG-047")
    protected = (*existing, *(f"docs/coordination/tasks/{task}/verify.py" for task in tasks),
                 ".github/workflows/ci.yml", TEST + "DiscoveryRedisIT.java", "docker-compose.yml",
                 ".env.example", ".env.docker.example", broker.RESOURCES + "application.yml",
                 broker.RESOURCES + "application-postgres-it.yml", broker.RESOURCES + "application-local.yml",
                 broker.JAVA + "resumes/ProcessingJobScheduler.java", broker.JAVA + "shared/ports/ProfileScreeningSummaryPort.java",
                 broker.JAVA + "shared/health/DatabaseReadinessIndicator.java", broker.JAVA + "discovery/KeywordSearchService.java")
    names = broker.git("ls-tree", "-r", "--name-only", BASE, "--", *protected).decode().splitlines()
    require(all(any(n == p or n.startswith(p + "/") for n in names) for p in protected), "Missing baseline")
    for rev in (("--cached", BASE), ()):
        require(not broker.git("diff", "--name-only", "--no-ext-diff", *rev, "--", *protected), "Protected diff")
    require(not broker.git("ls-files", "--others", "--exclude-standard", "-z", "--", *protected), "Protected file")
    tg047.old.BASE = BASE
    tg047.old.verify_bytes(names)
    migrations = {n for n in names if n.startswith(broker.MIGRATIONS + "/")}
    actual = {p.relative_to(ROOT).as_posix() for p in (ROOT / broker.MIGRATIONS).rglob("*") if not p.is_dir()}
    require(len(migrations) == 10 and migrations == actual, "Expected unchanged V1-V10")


def verify_identity() -> None:
    source = tg046.java_code(broker.JAVA + SECURITY)
    require("addresses.directLoopback(req)" in source and "addresses.clientAddress(req)" in source,
            "Direct probe and proxy addresses must remain distinct")
    expected = [("auth", "10"), ("anonymous", "120"), ("anonymous", "120"),
                ("account", "120"), ("upload", "uploadPerMin")]
    require(re.findall(r'limits\.take\("([a-z]+)/".*?,\s*(\w+)\);', source) == expected,
            "Unexpected source, general, account or upload policy")
    require('"app.rate-limits.upload-per-minute", Integer.class, 3' in source, "Upload default changed")
    limiter = tg046.java_code(broker.JAVA + "identity/RateLimits.java")
    require('take("login/" + name, 5)' in limiter and limiter.count("take(") == 2, "Login policy changed")
    require(all(t in limiter for t in ("MAX_BUCKETS = 16384", "Duration.ofMinutes(10)", "pollFirstEntry()",
                                       "synchronized int recordAttempt", "store.retryAfter(", "RATE_LIMITED")),
            "Missing shared quota or bounded fallback")
    resolver = tg046.java_code(broker.JAVA + "shared/web/ClientAddressResolver.java")
    require(all(t in resolver for t in ('req.getHeaders("X-Forwarded-For")', 'req.getHeaders("X-Forwarded-Proto")',
                                        "app.security.trusted-proxies", "hops.size() - 1", "trusted(current)",
                                        "headers.hasMoreElements()", 'value.contains(",")')), "Proxy checks")
    require(not re.search(r'\.getHeader\s*\(\s*"X-Forwarded-', resolver, re.I), "Single-field proxy read")


def verify_controls() -> None:
    redis = tg046.java_code(broker.JAVA + "discovery/cache/RedisRateLimitStore.java")
    require(all(t in redis for t in ('"tg:v1:rl:"', "keys.tag(", "redis.call('TIME')", "'EX', 600",
                                     "redis.take(", "OptionalInt.empty()")), "Redis limiter checks")
    pom = broker.read("backend/pom.xml")
    require("postgres-it,rabbitmq-it,redis-it,security-redis-it</test.excludedGroups>" in pom, "Live test isolation")
    for name in ("shared/web/ClientAddressResolverTest", "identity/RateLimitsTest",
                 "identity/ProxySecurityWebTest", "identity/SecurityRedisIT"):
        require("@Test" in broker.read(TEST + name + ".java"), "Missing test " + name)
    headers = tg046.java_code(broker.JAVA + "shared/web/SecurityHeadersFilter.java")
    nginx = re.sub(r"#.*", "", broker.read("infra/nginx/default.conf"))
    require("addresses.isSecureTransport(request)" in headers and "map $scheme $transport_security" in nginx,
            "TLS-only HSTS")
    for token in ("Permissions-Policy", "max-age=31536000", "default-src 'none'", "Content-Security-Policy"):
        require(token in headers and token in nginx, "Missing header " + token)
    verify_nginx(nginx)


def verify_nginx(nginx: str) -> None:
    api = nginx.split("location /api/ {", 1)[1].split("}", 1)[0]
    require("add_header" not in api and not re.search(r"proxy_hide_header\s+Content-Security-Policy", nginx, re.I)
            and "$upstream_http_content_security_policy" in nginx, "API CSP must pass through exactly once")
    hidden = ("Cache-Control", "X-Content-Type-Options", "X-Frame-Options", "Referrer-Policy",
              "Permissions-Policy", "Strict-Transport-Security")
    for field in hidden:
        require(api.count(f"proxy_hide_header {field};") == 1, "Missing upstream suppression for " + field)
    for field in (*hidden, "Content-Security-Policy"):
        require(nginx.count(f"add_header {field} ") == 1, "Expected one server header for " + field)
    compact = " ".join(nginx.split())
    for rule in ('map $scheme $transport_security { default ""; https "max-age=31536000"; }',
                 'add_header Strict-Transport-Security $transport_security always;',
                 'map $upstream_http_content_security_policy $api_fallback_csp { default ""; "" "default-src \'none\'"; }',
                 '~^/api/ $api_fallback_csp;', 'add_header Content-Security-Policy $response_csp always;'):
        require(rule in compact, "Incorrect TLS or CSP rule")


def verify_log(log: Path, env: dict[str, str], status: int) -> None:
    text = log.read_text("utf-8", errors="replace")
    require(all(v not in text for key, v in env.items() if key.endswith(("_PASSWORD", "_KEY")) and v),
            "Security IT credential leak")
    require(not re.search(r"Tg48PrivateMarker|tg17-private-|\beyJ[\w-]+\.[\w-]+\.[\w-]+|tg_(?:dev_)?refresh=[A-Za-z0-9_-]{16,}",
                          text), "Sensitive security IT output")
    require(not re.search(r"\[WARNING\]|\bWARN\s|\bwarning:", text, re.I), "Security IT warning")
    require(status == 0 and "BUILD SUCCESS" in text and "SecurityRedisIT" in text and
            "[INFO] Tests run: 5, Failures: 0, Errors: 0, Skipped: 0\n" in text, "Incomplete security Redis suite")
    print("PASS 5/5 security-redis-it, zero warnings and no matched sensitive markers")


def run_security_tests(net: str, credential: str) -> None:
    env = {**broker.MOCK, "REDIS_ENABLED": "true", "REDIS_HOST": "redis", "REDIS_PASSWORD": credential,
           "CACHE_HMAC_KEY": secrets.token_hex(32), "HOME": "/tmp", "MAVEN_CONFIG": "/tmp/maven",
           "JAVA_TOOL_OPTIONS": "-XX:TieredStopAtLevel=1 -XX:ActiveProcessorCount=3 -XX:+UseSerialGC -Xmx640m"}
    log = Path(os.environ.get("RUNNER_TEMP", ROOT / "backend/target")) / "security-redis.log"
    log.parent.mkdir(parents=True, exist_ok=True)
    repo = Path.home() / ".m2/repository"
    require(repo.is_dir(), "Warm Maven dependencies with unit tests first")
    keys = [item for key in env for item in ("-e", key)]
    args = ["docker", "run", "--rm", "--name", net + "-runner", "--network", net,
            "--user", "1000:1000", "--workdir", "/tmp", *keys, "-v", f"{repo}:/cache:ro",
            "-v", f"{ROOT / 'backend/src'}:/input/src:ro", "-v", f"{ROOT / 'backend/pom.xml'}:/input/pom.xml:ro",
            broker.MAVEN, "sh", "-ec", "cp -R /input/src /input/pom.xml . && "
            "mvn -o -B -Dmaven.repo.local=/cache test -Dgroups=security-redis-it "
            "-Dtest=SecurityRedisIT -Dtest.excludedGroups= -DfailIfNoTests=true"]
    with log.open("wb") as stream:
        result = subprocess.run(args, cwd=ROOT, stdout=stream, stderr=subprocess.STDOUT,
                                env={**os.environ, **env}, timeout=1200)
    verify_log(log, env, result.returncode)


def live_gate() -> None:
    net = "tg048-" + uuid4().hex[:12]
    credential = secrets.token_hex(24)
    ids: list[str] = []
    broker.docker("network", "create", "--internal", net)
    try:
        require(broker.docker("network", "inspect", "-f", "{{.Internal}}", net) == "true", "Non-private network")
        ids.append(tg046.start_redis(net, credential))
        broker.healthy(ids[0])
        run_security_tests(net, credential)
    finally:
        broker.cleanup(net, ids)


def main() -> None:
    Path(__file__).read_bytes().decode("ascii")
    parser = argparse.ArgumentParser()
    parser.add_argument("--security-redis-it", action="store_true")
    args = parser.parse_args()
    verify_baseline()
    tg046.verify_dag()
    tg046.verify_settings()
    tg046.verify_cache()
    print("PASS TG-046 verify_dag(), verify_settings(), verify_cache()")
    tg047.old.verify_relay()
    tg046.verify_ci()
    tg047.tg046h.verify_hardening()
    tg047.verify_v10_and_queries()
    verify_identity()
    verify_controls()
    subprocess.run([sys.executable, "-I", "-B", "docs/change-requests/verify_cr002.py"], cwd=ROOT, check=True)
    print("PASS TG-048: V1-V10, protected bytes, proxy, headers, five rate buckets and Redis fallback")
    if args.security_redis_it:
        live_gate()


if __name__ == "__main__":
    main()

from hashlib import sha256
from pathlib import Path
from urllib.parse import unquote, urlsplit
from zipfile import ZipFile
import tomllib
import yaml
import re
import os

root = Path(__file__).resolve().parents[4]
def read(path):
    return path.read_text(encoding="utf-8-sig")

def check(condition, detail):
    if not condition:
        raise ValueError(detail)

def digest(path):
    return sha256(path.read_bytes()).hexdigest()

baselines = {
    "architecture/ADRS.md": "55cc85b87c59225d51482117858a6f14787975b98e1a03d4d308c0db12ceade6",
    "architecture/DATABASE-DESIGN.md": "915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378",
    "api/API-CONTRACT.md": "d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc",
    "architecture/AI-PIPELINE-DESIGN.md": "89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b",
    "security/SECURITY-PRIVACY-DESIGN.md": "ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607",
}
baselines["design/UI-UX-SPEC.md"] = "88ef20bfb50185947c9422ed005386b9dd686b2c579849da520ddacda1f54813"
for name, expected in baselines.items():
    check(digest(root / "docs" / name) == expected, name)
print("PASS upstream SHA-256 6/6")
def prose(path):
    return re.sub(r"(?ms)^ {0,3}(\x60{3,}|~{3,})[^\n]*\n.*?^ {0,3}\1[ \t]*$", "", read(path))

def anchors(path):
    body = prose(path)
    found = set(re.findall(r'<(?:a|span)\s+(?:id|name)="([^"]+)"', body))
    for heading in re.findall(r"(?m)^#{1,6}[ \t]+(.+)$", body):
        base = re.sub(r"[^\w -]", "", heading.lower()).replace(" ", "-")
        slug, i = base, 0
        while slug in found:
            i += 1
            slug = f"{base}-{i}"
        found.add(slug)
    return found

count = 0
excluded = {".git", "target", "__pycache__", "node_modules", "dist", "coverage", ".vite", ".local-data"}
def workspace_files():
    for directory, dirs, names in os.walk(root):
        dirs[:] = [name for name in dirs if name not in excluded]
        for name in names:
            if name == ".env" or (name.startswith(".env.") and name not in {".env.example", ".env.docker.example"}):
                continue
            yield Path(directory) / name

for path in sorted(p for p in workspace_files() if p.suffix.lower() == ".md"):
    body = prose(path)
    links = re.findall(r"\[[^\]\n]*\]\(\s*(<[^>\n]+>|[^\s)\n]+)(?:\s+[\"'][^)\n]*[\"'])?\s*\)", body)
    links += re.findall(r"(?m)^ {0,3}\[[^]\n]+\]:\s*(<[^>\n]+>|\S+)", body)
    for link in links:
        u = urlsplit(link.strip("<>"))
        if u.scheme or u.netloc:
            continue
        target = path.parent / unquote(u.path) if u.path else path
        check(target.exists(), (path, link))
        if u.fragment:
            check(unquote(u.fragment) in anchors(target), (path, link))
        count += 1
print("PASS local Markdown links and anchors", count)


historical = {
    "TalentGraph-AI-TG-001-v0.2/docs/product/MVP-SCOPE.md": "37017315cab379b87b3ec23e65762d2a187e8d2b4d0f328161a2aaf1df4c4212",
    "TalentGraph-AI-TG-001-v0.2/docs/product/PRD.md": "15f783e562916d2703478736f4bf381dbb1b34f31767ef5dd656a02609098cad",
    "TalentGraph-AI-TG-001-v0.2/docs/product/PRODUCT-ROADMAP.md": "59aaf0b659022b379ef56cdce94a4780f93c143bad4785b044b71eac45df5e55",
    "TalentGraph-AI-Baseline-TG001-v0.3-TG002-v0.2.zip": "7137afdd0408e1657eb3bff99ee75bddcd12173a2d1971e867c467adb9ac0d8e"
}
for name, expected in historical.items():
    check(digest(root / name) == expected, name)
print("PASS historical ZIP and three extracted documents")

patterns = [r"-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----", r"\bsk-[\w-]{20,}",
            r"\b(?:AKIA|ASIA)[A-Z0-9]{16}\b", r"\bgh[pousr]_[A-Za-z0-9]{32,}",
            r"(?i)(?:password|secret|api[_-]?key)\s*[:=]\s*['\x22][^'\x22\n]{4,}['\x22]"]
def scan(label, content):
    assignments = re.findall(r"(?im)^\s*(?:export\s+)?[A-Z0-9_]*(?:PASSWORD|SECRET|API_KEY|HMAC_KEY|ACCESS_TOKEN)[ \t]*=[ \t]*([^\r\n]*)$", content)
    for value in assignments:
        value = value.strip().strip(chr(34) + chr(39))
        check(not value or value.startswith("CHANGE_ME_LOCAL_"), f"unexpected credential assignment in {label}")
    yaml_secrets = re.findall(r"(?im)^\s*[A-Z0-9_]*(?:PASSWORD|SECRET|API_KEY|HMAC_KEY|ACCESS_TOKEN)[ \t]*:[ \t]*([^\r\n]*)$", content)
    for raw in yaml_secrets:
        value = raw.strip().strip(chr(34) + chr(39))
        check(not value or re.fullmatch(r"\$\{[A-Za-z0-9_]+(?::\?[^{}]+)?\}|CHANGE_ME_LOCAL_[A-Z0-9_]+", value),
              f"unexpected YAML credential in {label}")
    for email in re.findall(r"[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}", content):
        check(email == "demo" + "@example.invalid", f"unexpected email in {label}")
    # psql quotes a bound variable in PASSWORD :'name'; it is not a literal.
    content = re.sub(r"(?i)\bPASSWORD[ \t]+:'\w+'", "PASSWORD <bound>", content)
    for pattern in patterns:
        check(re.search(pattern, content) is None, f"credential-pattern hit in {label}")
for path in workspace_files():
    if path.suffix.lower() == ".zip":
        with ZipFile(path) as archive:
            for item in archive.infolist():
                scan(item.filename, archive.read(item).decode("utf-8", errors="replace"))
    else:
        scan(path.relative_to(root), path.read_bytes().decode("utf-8", errors="replace"))
print("PASS workspace credential-pattern scan, zero matches")

events = [line.strip("|").split("|") for line in read(root / "docs/product/ACCEPTANCE-LOG.md").splitlines() if line.startswith("| 20")]
accepted = {row[1].strip() for row in events if row[3].strip() == "ACCEPTED"}
check(accepted == {f"TG-{i:03}" for i in range(1, 18)}, "accepted IDs")
board = read(root / "docs/TASK-BOARD.md")
rows = re.findall(r"^\| M[\d.]+ \| (TG-\d{3}) \| [^|]+ \| ([A-Z_]+) \|", board, re.M)
check(len(rows) == 58 and set(dict(rows)) == {f"TG-{i:03}" for i in range(1, 59)}, "board coverage")
check({task for task, state in rows if state == "ACCEPTED"} == accepted, "board acceptance")
check(dict(rows)["TG-016"] == "ACCEPTED", "TG-016 board state")
check(dict(rows)["TG-017"] == "ACCEPTED", "TG-017 board state")

print("PASS distinct accepted tasks 17/58 and board coverage 58/58")

task = Path(__file__).parent
task_events = [(row[2].strip(), row[3].strip()) for row in events if row[1].strip() == "TG-017"]
check(task_events == [
    ("v0.1.0", "AUTHORIZED"),
    ("v0.1.0", "IMPLEMENTATION_COMPLETE"),
    ("v0.1.0", "IN_REVIEW"),
    ("v0.1.0", "CHANGES_REQUESTED"),
    ("v0.2.0", "IN_REVIEW"),
    ("v0.2.0", "REVIEW_PASS"),
    ("v0.2.0", "ACCEPTED"),
], "TG-017 events")

ci = root / ".github/workflows/ci.yml"
# BaseLoader preserves Actions' 'on' key and string-valued environment.
workflow = yaml.load(read(ci), Loader=yaml.BaseLoader)
check(workflow["on"] == {"push": {"branches": ["main", "feature/**"]},
                         "pull_request": {"branches": ["main"]}}, "triggers")
check(workflow["permissions"] == {"contents": "read"}, "permissions")
check(workflow["concurrency"]["cancel-in-progress"] == "true"
      and "github.ref" in workflow["concurrency"]["group"], "concurrency")
env = {"AI_PROVIDER_MODE": "mock", "AI_PAID_DISPATCH_ENABLED": "false",
       "AI_LIFETIME_CAP_USD": "10.000000", "OPENAI_API_KEY": ""}
check(workflow["env"] == env and not re.search(r"\bsecrets[.\[]", read(ci), re.I), "CI AI policy")
jobs = workflow["jobs"]
gov, back, front, compose = ("governance-and-secrets", "backend-verify", "frontend-verify",
                             "compose-and-security-config")
check(set(jobs) == {gov, back, front, compose}, "four CI jobs")
for name, job in jobs.items():
    check(name == gov or job.get("needs") == gov, f"AI guard dependency for {name}")
    for section in [job, *job["steps"]]:
        check("permissions" not in section and not env.keys() & section.get("env", {}).keys(),
              f"permission or AI override in {name}")
    for step in job["steps"]:
        if "uses" in step:
            check(re.fullmatch(r"[\w.-]+/[\w./-]+@(?:v\d+(?:\.\d+)*|[0-9a-f]{40})", step["uses"]),
                  "action must have an explicit version")

def setup(job, action):
    return next(step.get("with", {}) for step in jobs[job]["steps"]
                if step.get("uses", "").startswith(action + "@"))

def commands(job, *required):
    script = "\n".join(step.get("run", "") for step in jobs[job]["steps"])
    for command in required:
        check(command in script, f"{job}: {command}")

check(jobs[gov]["runs-on"].startswith("windows-"), "Windows scheduler regression runner")
check(setup(gov, "actions/checkout")["fetch-depth"] == "0", "checkout history")
check(setup(gov, "actions/setup-python")["python-version"] == "3.12", "Python")
commands(gov, 'test "$AI_PROVIDER_MODE" = mock', 'test "$AI_PAID_DISPATCH_ENABLED" = false',
         'test -z "${OPENAI_API_KEY:-}"', 'python -I -B docs/coordination/tasks/TG-017/verify.py',
         'python -I -B scripts/automation/test_scheduler.py', "$version = '8.30.1'", "Get-FileHash", "dir . --config .gitleaks.toml")
pg = jobs[back]["services"]["postgres"]
check(pg["image"] == "pgvector/pgvector:pg16" and pg["env"]["POSTGRES_DB"] == "talentgraph_test"
      and pg["ports"] == ["127.0.0.1:5432:5432"] and "pg_isready" in pg["options"], "PostgreSQL service")
check(setup(back, "actions/setup-java") == {"distribution": "temurin", "java-version": "21",
                                           "cache": "maven"}, "Java")
commands(back, "openssl rand -hex 24", "::add-mask::", "infra/postgres/init-docker-postgres.sh",
         "mvn -B test", "mvn -B test -Dgroups=postgres-it -Dtest.excludedGroups=",
         "if p.is_file()", "correlationId=", "tg17-private-", "sensitive", "credentials")
node = setup(front, "actions/setup-node")
check(node["node-version"] == "22" and node["cache"] == "npm" and
      jobs[front]["defaults"]["run"]["working-directory"] == "frontend", "Node")
commands(front, "npm ci", "npm run typecheck", "npm test", "npm run build")
commands(compose, "docker compose --env-file .env.docker.example config --quiet", "backend/Dockerfile",
         "frontend/Dockerfile", "config --severity HIGH,CRITICAL --exit-code 1",
         "COMPOSE_BAKE=false docker compose --env-file .env.docker.example build")

config = tomllib.loads(read(root / ".gitleaks.toml"))
check(set(config) == {"extend", "allowlists"} and config["extend"] == {"useDefault": True},
      "Gitleaks default rules")
digests, fixtures = config["allowlists"]
check(set(digests) == {"description", "condition", "paths", "regexes"} and digests["condition"] == "AND"
      and digests["paths"] == [r"^docs/coordination/tasks/TG-[0-9]{3}/(?:verify\.py|IMPLEMENTATION-REPORT\.md)$"]
      and set(digests["regexes"]) == {f"^{d}$" for d in [*baselines.values(), *historical.values()]},
      "Gitleaks scoped hashes")
check(set(fixtures) == {"description", "regexes"} and set(fixtures["regexes"]) ==
      {r"^CHANGE_ME_LOCAL_[A-Z0-9_]+$", r"^demo@example\.invalid$"}, "fixture allowlist")

java = root / "backend/src/test/java/com/talentgraph/ai"
check(re.search(r'"SHOW server_version_num",\s*Integer.class\)\)\.isGreaterThanOrEqualTo\(160000\)',
                read(java / "AuthAndRbacIT.java")), "postgres 16+")
test = read(java / "TelemetryRedactionTest.java")
for item in ["ListAppender<ILoggingEvent>", "com.talentgraph.ai", "org.springframework.web",
             'MDC.get("correlationId")', "/api/v1/auth/registrations", "/api/v1/health",
             "Bearer ", "tg_refresh", "201, capture", "401, capture", "403, capture", "422, capture"]:
    check(item in test, f"telemetry test: {item}")
demo = read(task / "DEMO-1-EVIDENCE.md")
for item in ["PASS", "tg017review", "local-http", "/api/v1/health", "/api/v1/ready",
             "/auth", "/candidate", "localStorage", "sessionStorage", "document.cookie",
             "/admin", "Access restricted", "DELETE /api/v1/auth/sessions/current"]:
    check(item in demo, f"demo: {item}")
check("v0.2.0 · ACCEPTED" in read(task / "IMPLEMENTATION-REPORT.md"), "review handoff")
print("PASS TG-017 events, four CI jobs, AI guard, scan policies, PostgreSQL alignment and demo artifacts")

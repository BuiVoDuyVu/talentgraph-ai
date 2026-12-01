from hashlib import sha256
from pathlib import Path
from urllib.parse import unquote, urlsplit
from zipfile import ZipFile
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
check(accepted == {f"TG-{i:03}" for i in range(1, 16)}, "accepted IDs")
board = read(root / "docs/TASK-BOARD.md")
rows = re.findall(r"^\| M[\d.]+ \| (TG-\d{3}) \| [^|]+ \| ([A-Z_]+) \|", board, re.M)
check(len(rows) == len(dict(rows)) == 58, "board coverage")
check({task for task, state in rows if state == "ACCEPTED"} == accepted, "board acceptance")
check(dict(rows)["TG-015"] == "ACCEPTED", "TG-015 board state")

print("PASS distinct accepted tasks 15/58 and board coverage 58/58")
task_events = [(row[2].strip(), row[3].strip()) for row in events if row[1].strip() == "TG-015"]
check(task_events == [("v0.1.0", event) for event in
                      ("AUTHORIZED", "IMPLEMENTATION_COMPLETE", "IN_REVIEW", "CHANGES_REQUESTED")]
      + [("v0.2.0", "IN_REVIEW"), ("v0.2.0", "CHANGES_REQUESTED"), ("v0.3.0", "IN_REVIEW"),
         ("v0.3.0", "REVIEW_PASS"), ("v0.3.0", "ACCEPTED")], "TG-015 events")

# Read the indentation-based blocks used by this manifest without a YAML dependency.
def blocks(body, indent):
    result = {}
    current = None
    for line in body.splitlines():
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        depth = len(line) - len(line.lstrip())
        if depth == indent:
            key, sep, value = line.strip().partition(":")
            check(sep and key not in result, "invalid or duplicate mapping key")
            current = key
            result[key] = value.strip()
        else:
            check(depth > indent and current is not None, "unexpected indentation")
            result[current] += "\n" + line
    return result

manifest = blocks(read(root / "docker-compose.yml"), 0)
services = blocks(manifest["services"], 2)
check(set(services) == {"postgres", "backend", "frontend"}, "service set")
pg, api, ui = (blocks(services[name], 4) for name in ("postgres", "backend", "frontend"))
network = blocks(manifest["networks"], 2)
check(blocks(network["talentgraph-internal"], 4) == {"driver": "bridge", "internal": "true"}, "DB network")
check(set(blocks(manifest["volumes"], 2)) == {"postgres_data", "private_storage", "revocation_journal"}, "volume set")
check(pg["image"] == "pgvector/pgvector:pg16" and "ports" not in pg and
      pg["networks"] == "[talentgraph-internal]", "DB isolation")
for service in (pg, api, ui):
    check(not {"network_mode", "privileged", "env_file", "sysctls"}.intersection(service), "unexpected service override")
check(pg["volumes"].split() == ["-", "postgres_data:/var/lib/postgresql/data", "-",
      "./infra/postgres/init-docker-postgres.sh:/docker-entrypoint-initdb.d/01-init-talentgraph.sh:ro"], "postgres mounts")
check(api["build"] == "./backend" and blocks(ui["build"], 6) ==
      {"context": ".", "dockerfile": "frontend/Dockerfile"}, "build contexts")
for service, port, dependency, url in [
    (api, "SERVER_PORT:-8080}:8080", "postgres", "http://127.0.0.1:8080/api/v1/ready"),
    (ui, "FRONTEND_PORT:-5173}:8080", "backend", "http://127.0.0.1:8080/"),
]:
    check(service["ports"].strip() == '- "127.0.0.1:${' + port + '"', "loopback only")
    check(blocks(blocks(service["depends_on"], 6)[dependency], 8) == {"condition": "service_healthy"}, "startup order")
    check(url in blocks(service["healthcheck"], 6)["test"], "HTTP healthcheck")
check("pg_isready" in blocks(pg["healthcheck"], 6)["test"], "database healthcheck")
check(api["volumes"].split() == ["-", "private_storage:/var/lib/talentgraph/storage", "-",
      "revocation_journal:/var/lib/talentgraph/journal"], "backend mounts")
db_env = blocks(pg["environment"], 6)
api_env = blocks(api["environment"], 6)
for env, key, source in [(db_env, "POSTGRES_PASSWORD", "POSTGRES_SUPERUSER_PASSWORD"),
                         (db_env, "APP_DB_PASSWORD", "POSTGRES_PASSWORD"),
                         (db_env, "MIGRATOR_DB_PASSWORD", "POSTGRES_ADMIN_PASSWORD"),
                         (api_env, "POSTGRES_PASSWORD", "POSTGRES_PASSWORD"),
                         (api_env, "POSTGRES_ADMIN_PASSWORD", "POSTGRES_ADMIN_PASSWORD")]:
    check(env[key] == "${" + source + ":?Set " + source + "}", key)
expected = {"POSTGRES_HOST": "postgres", "POSTGRES_PORT": "5432", "AI_PROVIDER_MODE": "mock",
            "AI_PAID_DISPATCH_ENABLED": "false", "AI_LIFETIME_CAP_USD": "10.000000", "OPENAI_API_KEY": ""}
for key, value in expected.items():
    check(api_env[key].strip('"') == value, key)
for name, user in [("backend", "talentgraph"), ("frontend", "nginx")]:
    stages = re.split(r"(?m)^FROM ", read(root / name / "Dockerfile"))
    check(len(stages) == 3 and re.findall(r"(?m)^USER (\S+)$", stages[-1]) == [user], "non-root " + name)
frontend_runtime = read(root / "frontend/Dockerfile").rsplit("\nFROM ", 1)[-1]
check("    && grep -q '^pid /tmp/nginx.pid;' /etc/nginx/nginx.conf" in frontend_runtime.split("\nUSER nginx\n")[0],
      "missing build-time Nginx PID check")
nginx = read(root / "infra/nginx/default.conf")
check(re.findall(r"(?m)^\s*listen\s+([^;]+);", nginx) == ["8080"], "Nginx listener")
api_location = re.search(r"(?m)^\s*location /api/\s*\{([^{}]*)\}", nginx)
check(api_location, "Nginx API location")
hidden_headers = re.findall(r"(?m)^\s*proxy_hide_header\s+([\w-]+);[ \t]*$", api_location.group(1))
check(sorted(hidden_headers) == sorted(["Cache-Control", "X-Content-Type-Options", "X-Frame-Options", "Referrer-Policy"]),
      "upstream headers hidden inside /api/")
for directive in ["location /api/ {", "proxy_pass http://backend:8080/api/;", "try_files $uri $uri/ /index.html;",
                  "client_max_body_size 11m;", "X-Content-Type-Options nosniff always;", "Referrer-Policy no-referrer always;",
                  "X-Frame-Options DENY always;", "add_header Content-Security-Policy", "default-src 'self'", "script-src 'self'",
                  "object-src 'none'", "base-uri 'none'", "frame-ancestors 'none'", "connect-src 'self'",
                  "~^/api/ no-store;", "add_header Cache-Control $api_cache_control always;"]:
    check(directive in nginx, directive)
init = root / "infra/postgres/init-docker-postgres.sh"
check(b"\r" not in init.read_bytes() and init.read_bytes().startswith(b"#!/bin/sh\n"), "POSIX LF script")
for statement in ["psql -v ON_ERROR_STOP=1", "ALTER DATABASE", "ALTER SCHEMA public OWNER TO",
                  "CREATE EXTENSION IF NOT EXISTS vector;", "REVOKE ALL ON SCHEMA public FROM PUBLIC;"]:
    check(statement in read(init), statement)
example = dict(line.split("=", 1) for line in read(root / ".env.docker.example").splitlines() if line and not line.startswith("#"))
for key in ["POSTGRES_SUPERUSER_PASSWORD", "POSTGRES_PASSWORD", "POSTGRES_ADMIN_PASSWORD"]:
    check(re.fullmatch("CHANGE_ME_LOCAL_[A-Z_]+", example[key]), key)
for key in ("AI_PROVIDER_MODE", "AI_PAID_DISPATCH_ENABLED", "AI_LIFETIME_CAP_USD", "OPENAI_API_KEY"):
    check(example[key] == expected[key], "template " + key)
print("PASS TG-015 events, Compose topology, security invariants, runtime users, Nginx, LF bootstrap and environment template")

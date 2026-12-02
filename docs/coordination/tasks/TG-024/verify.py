from hashlib import sha256
from pathlib import Path
from urllib.parse import unquote, urlsplit
from zipfile import ZipFile
import json
import os
import re
import yaml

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
    "design/UI-UX-SPEC.md": "88ef20bfb50185947c9422ed005386b9dd686b2c579849da520ddacda1f54813",
}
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
    "TalentGraph-AI-Baseline-TG001-v0.3-TG002-v0.2.zip": "7137afdd0408e1657eb3bff99ee75bddcd12173a2d1971e867c467adb9ac0d8e",
}
for name, expected in historical.items():
    check(digest(root / name) == expected, name)
print("PASS historical ZIP and three extracted documents")

patterns = [
    r"-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----",
    r"\bsk-[\w-]{20,}",
    r"\b(?:AKIA|ASIA)[A-Z0-9]{16}\b",
    r"\bgh[pousr]_[A-Za-z0-9]{32,}",
    r"(?i)(?:password|secret|api[_-]?key)\s*[:=]\s*['\x22][^'\x22\n]{4,}['\x22]",
]


def scan(label, content):
    assignments = re.findall(
        r"(?im)^\s*(?:export\s+)?[A-Z0-9_]*(?:PASSWORD|SECRET|API_KEY|HMAC_KEY|ACCESS_TOKEN)[ \t]*=[ \t]*([^\r\n]*)$",
        content,
    )
    for value in assignments:
        value = value.strip().strip(chr(34) + chr(39))
        check(not value or value.startswith("CHANGE_ME_LOCAL_"), f"unexpected credential assignment in {label}")
    yaml_secrets = re.findall(
        r"(?im)^\s*[A-Z0-9_]*(?:PASSWORD|SECRET|API_KEY|HMAC_KEY|ACCESS_TOKEN)[ \t]*:[ \t]*([^\r\n]*)$",
        content,
    )
    for raw in yaml_secrets:
        value = raw.strip().strip(chr(34) + chr(39))
        check(
            not value or re.fullmatch(r"\$\{[A-Za-z0-9_]+(?::\?[^{}]+)?\}|CHANGE_ME_LOCAL_[A-Z0-9_]+", value),
            f"unexpected YAML credential in {label}",
        )
    for email in re.findall(r"[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}", content):
        check(email == "demo" + "@example.invalid", f"unexpected email in {label}")
    content = re.sub(r"(?i)\bPASSWORD[ \t]+:'\w+'", "PASSWORD <bound>", content)
    for pattern in patterns:
        check(re.search(pattern, content) is None, f"credential-pattern hit in {label}")


for path in workspace_files():
    if path.suffix.lower() in {".zip", ".docx"}:
        with ZipFile(path) as archive:
            for item in archive.infolist():
                scan(f"{path.name}!{item.filename}", archive.read(item).decode("utf-8", errors="replace"))
    elif path.suffix.lower() == ".pdf":
        scan(path.relative_to(root), path.read_bytes().decode("latin-1", errors="replace"))
    else:
        scan(path.relative_to(root), path.read_bytes().decode("utf-8", errors="replace"))
print("PASS workspace credential-pattern scan, zero matches")

events = [
    line.strip("|").split("|")
    for line in read(root / "docs/product/ACCEPTANCE-LOG.md").splitlines()
    if line.startswith("| 20")
]
accepted = {row[1].strip() for row in events if row[3].strip() == "ACCEPTED"}
check(accepted == {f"TG-{i:03}" for i in range(1, 25)}, "accepted IDs 1..24")
board = read(root / "docs/TASK-BOARD.md")
rows = re.findall(r"^\| M[\d.]+ \| (TG-\d{3}) \| [^|]+ \| ([A-Z_]+) \|", board, re.M)
check(len(rows) == 58 and set(dict(rows)) == {f"TG-{i:03}" for i in range(1, 59)}, "board coverage 58/58")
check({task for task, state in rows if state == "ACCEPTED"} == accepted, "board acceptance sync")
check(dict(rows)["TG-024"] == "ACCEPTED", "TG-024 board state")
print("PASS distinct accepted tasks 24/58 (Phase 4 2/7) and board coverage 58/58")

task_events = [(row[2].strip(), row[3].strip()) for row in events if row[1].strip() == "TG-024"]
check(
    task_events
    == [
        ("v0.1.0", "AUTHORIZED"),
        ("v0.1.0", "IMPLEMENTATION_COMPLETE"),
        ("v0.1.0", "IN_REVIEW"),
        ("v0.1.0", "CHANGES_REQUESTED"),
        ("v0.2.0", "IN_REVIEW"),
        ("v0.2.0", "CHANGES_REQUESTED"),
        ("v0.3.0", "IN_REVIEW"),
        ("v0.3.0", "REVIEW_PASS"),
        ("v0.3.0", "ACCEPTED"),
    ],
    f"TG-024 events mismatch: {task_events}",
)

for ts_file in (root / "frontend/src").rglob("*.ts*"):
    if ".test." in ts_file.name:
        continue
    src = read(ts_file)
    for forbidden in ("localStorage", "sessionStorage", "indexedDB", "document.cookie"):
        check(forbidden not in src, f"forbidden browser storage {forbidden} in {ts_file}")
    check("outline-none" not in src, f"forbidden outline-none in {ts_file}")
    check(
        re.search(r"(?:bg|text|border)-(?:surface|lavender|violet|ink|mint|canvas)/[0-9]+", src) is None,
        f"dropped Tailwind v3 hex-variable opacity utility in {ts_file}",
    )
print("PASS zero browser storage tokens, zero outline-none, zero dropped Tailwind opacity utilities")

expected_bundle = "0bfa69bf51e8ef27ea5c39a8eff7a3ae1e1cb1658f18153fdaaa1662bdd57476"
for base_dir in [root / "fixtures/synthetic", root / "backend/src/main/resources/fixtures/synthetic"]:
    manifest = json.loads(read(base_dir / "manifest.json"))
    check(manifest["bundleSha256"] == expected_bundle, f"bundleSha256 mismatch in {base_dir}")
    canonical = json.dumps(manifest["entries"], separators=(",", ":"), ensure_ascii=False).encode("utf-8")
    check(sha256(canonical).hexdigest() == expected_bundle, f"canonical entries mismatch in {base_dir}")
    for entry in manifest["entries"]:
        fpath = base_dir / entry["resourceName"]
        check(fpath.is_file(), f"missing curated fixture {fpath}")
        check(fpath.stat().st_size == entry["byteSize"], f"size mismatch {fpath}")
        check(digest(fpath) == entry["sha256Hex"], f"sha256 mismatch {fpath}")
print("PASS curated synthetic fixture manifest & digests 3/3")

resume_ctrl = read(root / "backend/src/main/java/com/talentgraph/ai/resumes/ResumeController.java")
check("/download" not in resume_ctrl and "octet-stream" not in resume_ctrl, "A2 forbids raw CV download route")

parsing_dir = root / "backend/src/main/java/com/talentgraph/ai/resumes/parsing"
required_parsing_files = [
    "ParserProperties.java",
    "TextNormalizer.java",
    "PiiRedactor.java",
    "SimHash64.java",
    "OoxmlSecurityInspector.java",
    "SafeDocumentParser.java",
    "Stage1CvQualityGate.java",
    "OwnerDuplicateDetector.java",
    "Stage1ScreeningEvaluator.java",
]
for fname in required_parsing_files:
    check((parsing_dir / fname).is_file(), f"missing TG-024 parsing deliverable {fname}")
upload_validator = read(root / "backend/src/main/java/com/talentgraph/ai/resumes/UploadContentValidator.java")
check("OoxmlSecurityInspector" in upload_validator, "UploadContentValidator must delegate DOCX checks to OoxmlSecurityInspector")
print("PASS TG-024 parsing, Stage 1 Quality Gate, OOXML inspector, and owner-scoped duplicate deliverables")

modules = ["identity", "profiles", "recruitment", "resumes", "discovery", "administration", "aiusage"]
edges = {m: set() for m in modules}
base_java = root / "backend/src/main/java/com/talentgraph/ai"
for m in modules:
    mod_dir = base_java / m
    if not mod_dir.exists():
        continue
    for java_file in mod_dir.rglob("*.java"):
        for target in re.findall(r"import\s+(?:static\s+)?com\.talentgraph\.ai\.([a-z]+)\.", read(java_file)):
            if target in edges and target != m:
                edges[m].add(target)

visiting, visited = set(), set()


def dfs(node):
    visiting.add(node)
    for nxt in edges[node]:
        check(nxt not in visiting, f"module dependency cycle detected: {node} -> {nxt} ({edges})")
        if nxt not in visited:
            dfs(nxt)
    visiting.remove(node)
    visited.add(node)


for m in modules:
    if m not in visited:
        dfs(m)
print("PASS acyclic feature-module dependency graph:", {k: sorted(v) for k, v in edges.items() if v})

workflow = yaml.load(read(root / ".github/workflows/ci.yml"), Loader=yaml.BaseLoader)
check(
    workflow["env"]["AI_PROVIDER_MODE"] == "mock"
    and workflow["env"]["AI_PAID_DISPATCH_ENABLED"] == "false"
    and workflow["env"]["AI_LIFETIME_CAP_USD"] == "100.000000"
    and workflow["env"]["OPENAI_API_KEY"] == "",
    "CI mock AI & USD 100 guard intact",
)
check("v0.3.0 · ACCEPTED" in read(Path(__file__).parent / "IMPLEMENTATION-REPORT.md"), "TG-024 implementation status")
print("PASS TG-024 deliverables, Stage 1 CV Quality Gate, acyclic DAG, and governance checks")

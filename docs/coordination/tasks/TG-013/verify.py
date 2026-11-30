from hashlib import sha256
from pathlib import Path
from urllib.parse import unquote, urlsplit
from zipfile import ZipFile
import re
import os

root = Path.cwd()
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
excluded = {".git", "target", "__pycache__", "node_modules", "dist", "coverage", ".vite"}
def workspace_files():
    for directory, dirs, names in os.walk(root):
        dirs[:] = [name for name in dirs if name not in excluded]
        for name in names:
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
    for email in re.findall(r"[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}", content):
        check(email == "demo" + "@example.invalid", f"unexpected email in {label}")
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
check(accepted == {f"TG-{i:03}" for i in range(1, 13)}, "accepted IDs")
board = read(root / "docs/TASK-BOARD.md")
rows = re.findall(r"^\| M[\d.]+ \| (TG-\d{3}) \| [^|]+ \| ([A-Z_]+) \|", board, re.M)
check(len(rows) == len(dict(rows)) == 58, "board coverage")
check({task for task, state in rows if state == "ACCEPTED"} == accepted, "board acceptance")
check(dict(rows)["TG-013"] == "IN_REVIEW", "TG-013 board state")
tg013_events = [(row[2].strip(), row[3].strip()) for row in events if row[1].strip() == "TG-013"]
check(tg013_events == [
    ("v0.1.0", "AUTHORIZED"),
    ("v0.1.0", "IMPLEMENTATION_COMPLETE"),
    ("v0.1.0", "IN_REVIEW"),
    ("v0.1.0", "CHANGES_REQUESTED"),
    ("v0.2.0", "IN_REVIEW"),
], "TG-013 event history")
print("PASS distinct accepted tasks 12/58")
env = dict(line.split("=", 1) for line in read(root / ".env.example").splitlines() if line and not line.startswith("#"))
for key, value in {"AI_PROVIDER_MODE": "mock", "AI_PAID_DISPATCH_ENABLED": "false", "AI_LIFETIME_CAP_USD": "10.000000", "OPENAI_API_KEY": ""}.items():
    check(env.get(key) == value, key)
for key, value in env.items():
    if key.endswith(("_PASSWORD", "_HMAC_KEY")):
        check(value.startswith("CHANGE_ME_LOCAL_"), key)
print("PASS mock defaults, empty provider key and placeholder credentials")

specification = read(root / "docs/design/UI-UX-SPEC.md")
expected = re.findall(r"\x60(--tg-[\w-]+): ([^\x60]+)\x60 \|", specification)
src = root / "frontend/src"
actual = re.findall(r"(--tg-[\w-]+):\s*([^;]+);", read(src / "styles/tokens.css"))
check(len(expected) == len(dict(expected)) == 35 and sorted(actual) == sorted(expected), "semantic tokens")
theme = read(root / "frontend/tailwind.config.ts")
check(all(f"var({name})" in theme for name, _ in expected), "Tailwind bindings")
print("PASS exact semantic tokens and Tailwind bindings 35/35")

for path in src.rglob("*"):
    if path.suffix not in {".tsx", ".ts", ".css"} or ".test." in path.name:
        continue
    check(not re.search(r"\b(?:bell\w*|notification\w*|FR-22|expert|advanced|basic|interview)\b",
                        read(path), re.I), f"excluded UI terminology in {path}")
check([row[3].strip() for row in events if row[1].strip() == "TG-012"] ==
      ["AUTHORIZED", "IMPLEMENTATION_COMPLETE", "IN_REVIEW", "REVIEW_PASS", "ACCEPTED"],
      "TG-012 event history")
print("PASS UI exclusions and TG-012 closure")

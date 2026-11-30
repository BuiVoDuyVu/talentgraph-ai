# TG-009 implementation report

2026-11-30 · Brief v1.0.0 · Catalog v0.1.0 · READY_FOR_REVIEW · USD 0

Codex recorded twelve architecture decisions in the [catalog](../../../architecture/ADRS.md) at SHA-256 55cc85b87c59225d51482117858a6f14787975b98e1a03d4d308c0db12ceade6. TG-008 v0.2.0 matches Round 2 REVIEW_PASS at ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607. All five Round 1 findings closed. The existing delegated acceptance event brings the distinct count to 8/58, Phase 1 8/10.

## Authority and downstream handoff

The 08:41 AM PO authorization and TG-010 brief v1.3.0 supersede the older demo pause in TG-009 brief v1.0.0 and the TG-008 review. The PO approved the v0.2.0 design. Antigravity independently reviews this catalog at the digest above. After REVIEW_PASS and technical closure, TG-010 documents the approved design and undergoes its own review before TG-011 Git initialization. TG-012 through TG-015 own backend, frontend, migrations and local service setup. The internal demo and TG-058 gates remain in force.

## Verification boundary

Python checks exact upstream file identities, document structure, traceability, recorded authority fields, credential patterns and handoff counts. The email check permits only the exact reserved-domain synthetic redaction fixture already present in TG-007. Engineering rationale and semantic fidelity require independent reading. Runtime behavior, browser flows, authorization, contention, worker fencing, restore, recall, p95 and capacity are NOT_VERIFIED. No paid experiment, installation or product source change.

## Architecture interview notes

**Vì sao giữ modular monolith và PostgreSQL chung?** Một transaction có thể cập nhật stage cùng audit history. Tách dịch vụ hoặc vector store buộc hai bên đồng bộ quyền sau opt-out. Ở TG-047/050, so sánh API p95, throughput, query plan và recall trên cùng corpus khi worker bật và tắt. Chỉ xem xét tách khi số đo cho thấy nhu cầu scale độc lập hoặc isolation.

**Worker cũ thức dậy sau khi hết lease thì sao?** SKIP LOCKED phân phối công việc. Khi publish, generation và lease_until theo database clock phải còn hợp lệ dù chưa có worker khác nhận job. TG-025 thử dừng worker giữa claim và commit.

**Restore bản sao trước lúc xóa profile có làm dữ liệu hiện lại không?** D1 đóng băng đơn, D2 quy định dữ liệu nào phụ thuộc nguồn. Khi restore, service giữ readiness đóng, xác minh MAC chain với checkpoint độc lập rồi replay các revocation. TG-054 thử thiếu phần cuối journal và thử replay lặp.

**Vì sao xác minh JWT lại cần đọc database?** Chữ ký xác nhận token đã được cấp. Live session_epoch mới cho biết quyền hiện tại. Khi refresh token đã dùng bị phát lại, việc tăng epoch thu hồi cả successor. TG-016 thử hai lần refresh tranh chấp.

**Timeout sau dispatch xử lý ngân sách ra sao?** Giữ nguyên worst-case hold ở UNCERTAIN. Operator đối soát rồi mới settle hoặc release theo bằng chứng. TG-026/029 thử hai admission cùng lúc bằng mock để kiểm tra một khoản tiền không bị cam kết hai lần.

Đây là design rationale. Mọi số đo latency, throughput, recall và kết quả concurrency, restore, security runtime đều là NOT_VERIFIED.

## PowerShell reproduction

```powershell
Set-Location -LiteralPath 'F:\talentgraph-ai'
python -X utf8 -c "from pathlib import Path; import re; p=Path('docs/coordination/tasks/TG-009/IMPLEMENTATION-REPORT.md'); src=re.search(r'(?ms)^\x60{3}python\n(.*?)^\x60{3}$',p.read_text(encoding='utf-8')).group(1); exec(compile(src,str(p),'exec'))"
```

```python
from hashlib import sha256
from pathlib import Path
from urllib.parse import unquote, urlsplit
from zipfile import ZipFile
import re

root = Path.cwd()
def read(path):
    return path.read_text(encoding="utf-8-sig")

def check(condition, detail):
    if not condition:
        raise ValueError(detail)

def digest(path):
    return sha256(path.read_bytes()).hexdigest()

baselines = {
    "architecture/DATABASE-DESIGN.md": "915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378",
    "api/API-CONTRACT.md": "d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc",
    "architecture/AI-PIPELINE-DESIGN.md": "89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b",
    "security/SECURITY-PRIVACY-DESIGN.md": "ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607",
}
for name, expected in baselines.items():
    check(digest(root / "docs" / name) == expected, name)
print("PASS upstream SHA-256 4/4")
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
for path in sorted(root.rglob("*.md")):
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

catalog = root / "docs/architecture/ADRS.md"
s = read(catalog)
index, records = s.split("\n## ADR-001\n", 1)
records, matrix = ("## ADR-001\n" + records).split("## Requirements traceability\n")
ids = [f"ADR-{i:03}" for i in range(1, 13)]
rows = re.findall(r"(?m)^\| \[(ADR-\d{3})\]\(#([^)]+)\) \| (.+)$", index)
check([r[0] for r in rows] == ids, "index parity")
parts = re.split(r"(?m)^## (ADR-\d{3})$", records)
check(parts[1::2] == ids, "body parity")
mandatory = ["Metadata", "Context", "Decision", "Alternatives Considered",
             "Consequences & Trade-offs", "Revisit Triggers & Verification Plan"]
authorities = {"ACCEPTED — Explicit PO Approval",
               "ACCEPTED — Delegated Technical Acceptance under Standing Authorization"}
for (identifier, anchor, row), body in zip(rows, parts[2::2]):
    check(anchor == identifier.lower(), identifier)
    check(re.findall(r"(?m)^### (.+)$", body) == mandatory, identifier)
    sections = re.split(r"(?m)^### .+$", body)[1:]
    meta = dict(re.findall(r"(?m)^- (Status|Date|Authority|Governing Specs|Related FRs/NFRs): (.+)$", sections[0]))
    check(len(meta) == 5 and meta["Status"] in authorities and meta["Status"] == row.split(" | ")[1], identifier)
    check(meta["Authority"] == row.split(" | ")[2], identifier)
    alternatives = re.findall(r"(?m)^- (.+)$", sections[3])
    check(len(set(alternatives)) >= 2 and all(len(a.split()) >= 6 for a in alternatives), identifier)
    for label in ("Positive", "Negative", "Residual Risks"):
        check("- " + label + ": " in sections[4], identifier)
    check("NOT_VERIFIED" in sections[5] and re.search(r"TG-\d{3}", sections[5]), identifier)
print("PASS 12 ADRs, index/body parity, authority, sections, alternatives and verification plans")
requirements = [f"{prefix}-{i:02}" for prefix, n in (("FR", 20), ("NFR", 10)) for i in range(1, n+1)]
mapped = re.findall(r"(?m)^\| ((?:N?FR)-\d+) \| [^|\n]+ \| ([^|\n]+) \| ([^|\n]+) \|$", matrix)
check([r[0] for r in mapped] == requirements, "matrix coverage")
for req, adrs, milestones in mapped:
    check(set(adrs.split(", ")) <= set(ids) and re.search(r"TG-\d{3}", milestones), req)
    for i, body in enumerate(parts[2::2]):
        related = re.search(r"(?m)^- Related FRs/NFRs: (.+)$", body)[1].split(", ")
        check((req in related) == (ids[i] in adrs.split(", ")), (req, ids[i]))
check("FR-21, FR-22 and FR-23 remain deferred under change control" in matrix, "deferred scope")
print("PASS FR 20/20, NFR 10/10, bidirectional mapping and 3 deferred FRs")
log = read(root / "docs/product/ACCEPTANCE-LOG.md")
accepted = set(re.findall(r"(?m)^\| [^|\n]+ \| (TG-\d+) \| [^|\n]+ \| ACCEPTED \|", log))
check(accepted == {f"TG-{i:03}" for i in range(1, 9)}, "accepted IDs")
print("PASS distinct accepted tasks TG-001..TG-008 (8/58)")

patterns = [r"-----BEGIN (?:[A-Z0-9]+ )*PRIVATE KEY-----", r"\bsk-[\w-]{20,}",
            r"\b(?:AKIA|ASIA)[A-Z0-9]{16}\b", r"\bgh[pousr]_[A-Za-z0-9]{32,}",
            r"(?i)(?:password|secret|api[_-]?key)\s*[:=]\s*['\x22][^'\x22\n]{4,}['\x22]"]
def scan(label, content):
    for email in re.findall(r"[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}", content):
        check(email == "demo" + "@example.invalid", f"unexpected email in {label}")
    for pattern in patterns:
        check(re.search(pattern, content) is None, f"credential-pattern hit in {label}")
for path in root.rglob("*"):
    if path.is_file():
        if path.suffix.lower() == ".zip":
            with ZipFile(path) as archive:
                for item in archive.infolist():
                    scan(item.filename, archive.read(item).decode("utf-8", errors="replace"))
        else:
            scan(path.relative_to(root), path.read_bytes().decode("utf-8", errors="replace"))
print("PASS workspace credential-pattern scan, zero matches")
check(not (root / ".git").exists(), "early Git initialization")
print("PASS .git absent")
print("ADRS SHA-256", digest(catalog))
```

## Observed stdout

Python 3.13.7, PowerShell process exit 0.

```text
PASS upstream SHA-256 4/4
PASS local Markdown links and anchors 318
PASS 12 ADRs, index/body parity, authority, sections, alternatives and verification plans
PASS FR 20/20, NFR 10/10, bidirectional mapping and 3 deferred FRs
PASS distinct accepted tasks TG-001..TG-008 (8/58)
PASS workspace credential-pattern scan, zero matches
PASS .git absent
ADRS SHA-256 55cc85b87c59225d51482117858a6f14787975b98e1a03d4d308c0db12ceade6
```

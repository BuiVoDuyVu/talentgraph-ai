# TG-010 implementation report

v0.1.0 · Codex · 2026-11-30 · READY_FOR_REVIEW

## Delivery and authority

[Specification](../../../design/UI-UX-SPEC.md) SHA-256 88ef20bfb50185947c9422ed005386b9dd686b2c579849da520ddacda1f54813. The approved design is v0.2.0. This engineering handoff is v0.1.0 under [brief v1.4.0](TASK-BRIEF.md). The TG-009 review referenced the earlier v1.3.0 brief; the published v1.4.0 and owner instruction govern this submission. Standing authority covers the roadmap row and preserves final owner acceptance at TG-058. TG-009 was accepted after matching the reviewed ADR digest. TG9-L-001 was resolved in the host note and knowledge heading.

## Evidence boundaries

The Figma session opened, but all three live page metadata requests returned the Starter quota limit. The design inventory and scratch-browser findings come from Antigravity’s approved handoff. Typography sizes, spacing and responsive grid values are engineering defaults where the brief specifies roles or breakpoints only. Production React, Playwright, axe-core, screen reader behavior, responsive layout, latency and server enforcement are NOT_VERIFIED. Incremental cost USD 0. Independent TG-010 review remains pending.

### TG-010 — UI/UX và kiến trúc frontend

**Vì sao dùng semantic tokens cho Tailwind và shadcn/ui?** Một badge lấy nền, viền và chữ từ cùng nhóm token. Khi màu cảnh báo đổi, chỉ cập nhật theme và kiểm tra lại contrast của cặp màu. Từng component vẫn giữ đúng ý nghĩa và icon.

**Tại sao Skill Gap Analysis cần UNKNOWN?** Nếu CV không nhắc đến kỹ năng, hệ thống thiếu bằng chứng để kết luận. Chỉ MANUAL mới xác nhận CONFIRMED_MISSING. Với D2, ACCEPT_FROM_CV giữ liên kết bằng chứng, còn KEEP_INDEPENDENTLY ghi nhận lựa chọn độc lập và bỏ trích dẫn.

**Khi nào hiển thị empty state của tìm kiếm?** Với 200 có danh sách rỗng, giữ bộ lọc và gợi ý điều chỉnh. Với 200 KEYWORD_FALLBACK, hiển thị chế độ suy giảm kể cả khi vẫn có kết quả. Với 503 SEARCH_UNAVAILABLE, giữ truy vấn để người dùng retry.

**D1 ảnh hưởng thế nào đến recruiter pipeline?** Khi profile bị thu hồi, chỉ hiển thị lịch sử tối giản và khóa stage command mới. Khi ứng viên chỉ opt-out, phải loại họ khỏi discovery và shortlist nhưng recruiter vẫn có thể chuyển stage hợp lệ trên hồ sơ ứng tuyển hiện có.

**Kiểm tra accessibility khi chuyển sang mobile ra sao?** Dùng Playwright kiểm tra focus khi mở và đóng drawer, keyboard order và reflow ở 390×844. Chạy axe-core và kiểm tra thủ công thông báo lỗi bằng screen reader. Các kết quả runtime hiện là NOT_VERIFIED.

## Reproduction

Run in PowerShell. The Python standard-library check reads the report itself and uses the current workspace as its root.

```powershell
Set-Location -LiteralPath 'F:\talentgraph-ai'
python -X utf8 -c "from pathlib import Path; import re; p=Path('docs/coordination/tasks/TG-010/IMPLEMENTATION-REPORT.md'); src=re.search(r'(?ms)^\x60{3}python\n(.*?)^\x60{3}$',p.read_text(encoding='utf-8')).group(1); exec(compile(src,str(p),'exec'))"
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
    "architecture/ADRS.md": "55cc85b87c59225d51482117858a6f14787975b98e1a03d4d308c0db12ceade6",
    "architecture/DATABASE-DESIGN.md": "915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378",
    "api/API-CONTRACT.md": "d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc",
    "architecture/AI-PIPELINE-DESIGN.md": "89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b",
    "security/SECURITY-PRIVACY-DESIGN.md": "ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607",
}
for name, expected in baselines.items():
    check(digest(root / "docs" / name) == expected, name)
print("PASS upstream SHA-256 5/5")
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

catalog = root / "docs/design/UI-UX-SPEC.md"
s = read(catalog)
brief = read(root / "docs/coordination/tasks/TG-010/TASK-BRIEF.md")
api = read(root / "docs/api/API-CONTRACT.md")
primary = "https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH?node-id="
check(all(primary + page in s for page in ("1-2", "2-2", "3-2")), "approved pages")
for key in ("RMrqEZwZS8AsDKdMjdf84I", "p3rcRGhKjJQb7avBsMC2eh?node-id=1-2"):
    check("https://www.figma.com/design/" + key in s, key)
print("PASS Figma IDs 3/3 and approved pages 3/3")
token = r"\x60(--tg-[\w-]+): ([^\x60]+)\x60"
expected = dict(re.findall(token, brief))
mapped = re.findall(r"(?m)^\| " + token + r" \| \x60([^|\x60]+)\x60 \| \x60([^|\x60]+)\x60 \|$", s)
check(len(mapped) == len(expected) == 35 and {k:v for k,v,_,_ in mapped} == expected, "theme")
matrix = s.split("## Component states\n")[1].split("\n## ")[0]
states = ["Default", "Hover", "Focus", "Active", "Disabled", "Loading", "Error"]
rows = [line.strip("|").split("|") for line in matrix.splitlines() if line.startswith("|")]
check([v.strip() for v in rows[0][1:]] == states, "states")
check(len(rows[2:]) == 9 and all(len(row) == 8 and all(v.strip() for v in row) for row in rows[2:]), "state cells")
print("PASS exact token values and aliases 35/35, component families 9/9, interactive states 6/6")
operations = {}
for line in api.splitlines():
    fields = [v.strip().strip(chr(96)) for v in line.strip("|").split("|")]
    if len(fields) == 8 and fields[0] in {"GET","PUT","PATCH","DELETE","POST"}:
        operations[" ".join(fields[:2])] = set(fields[6].split(", "))
expected_ids = [f"{prefix}{i}" for prefix,n in zip("PCRASM",(3,7,5,4,4,3)) for i in range(1,n+1)]
seen, coverage = [], set()
for line in s.split("## Screen and contract inventory\n")[1].split("\n## ")[0].splitlines():
    if not re.match(r"^\| [A-Z]\d+ \|", line):
        continue
    sid, name, endpoints, req, edge = (v.strip() for v in line.strip("|").split("|"))
    used = [v.strip(chr(96)) for v in endpoints.split("<br>")]
    check(set(used) <= operations.keys() and name and edge, sid)
    labels = set(req.split(", "))
    derived = set.union(*(operations[v] for v in used))
    check(derived == {r for r in labels if r.startswith("FR-")}, sid + " requirement drift")
    seen.append(sid)
    coverage.update(labels)
check(seen == expected_ids, "26 unique screen rows")
check(coverage == {f"FR-{i:02}" for i in range(1,21)} | {"NFR-05","NFR-06","NFR-07"}, "requirements")
check("FR-21, FR-22 and FR-23 are excluded from every screen" in s, "exclusions")
print("PASS screens 26/26, exact TG-006 method/path and FR sets, MVP FR 20/20, NFR 3/3, deferred FR excluded")
events = [tuple(c.strip() for c in line.strip("|").split("|")[:4]) for line in read(root / "docs/product/ACCEPTANCE-LOG.md").splitlines() if line.startswith("| 20")]
check({tid for _,tid,_,state in events if state == "ACCEPTED"} == {f"TG-{i:03}" for i in range(1,10)}, "acceptance count")
check(("Premium v0.2.0","DESIGN_APPROVED") in [(v,st) for _,tid,v,st in events if tid=="TG-010"] and events[-1][1:] == ("TG-010","v0.1.0","IN_REVIEW"), "design and review events")
check("READY_FOR_REVIEW" in read(root / "docs/coordination/WORKFLOW-STATUS.md") and digest(catalog) in read(root / "docs/coordination/WORKFLOW-STATUS.md"), "handoff digest")
print("PASS accepted 9/58, TG-010 DESIGN_APPROVED and IN_REVIEW, handoff digest")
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
print("UI-UX-SPEC SHA-256", digest(catalog))
```

## Observed stdout

Python 3.13.7, exit 0.

```text
PASS upstream SHA-256 5/5
PASS local Markdown links and anchors 328
PASS Figma IDs 3/3 and approved pages 3/3
PASS exact token values and aliases 35/35, component families 9/9, interactive states 6/6
PASS screens 26/26, exact TG-006 method/path and FR sets, MVP FR 20/20, NFR 3/3, deferred FR excluded
PASS accepted 9/58, TG-010 DESIGN_APPROVED and IN_REVIEW, handoff digest
PASS workspace credential-pattern scan, zero matches
PASS .git absent
UI-UX-SPEC SHA-256 88ef20bfb50185947c9422ed005386b9dd686b2c579849da520ddacda1f54813
```

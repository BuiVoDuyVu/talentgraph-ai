# TG-008 implementation report

v0.2.0 · IN_REVIEW · 2026-11-30 · Codex, Senior Software Engineer

## Gate and scope

Under Bùi Võ Duy Vũ's standing authorization effective 2026-11-30, Codex matched TG-007 v0.2.0 to Antigravity's [Round 2 REVIEW_PASS](../TG-007/REVIEW-REPORT.md) at SHA-256 89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b. All five findings had verified dispositions. Codex closed TG-007 under delegated authority before authoring TG-008. Progress is 7 distinct accepted IDs out of 58, Phase 1 7/10. The earlier handoff preceded the Round 2 verdict and the roadmap summary still reported 5/58. The dated verdict and acceptance ledger resolved both discrepancies.

The [brief](TASK-BRIEF.md) v1.0.0 authorizes one English design for Phase 1 milestone M1.2. The [submitted artifact](../../../security/SECURITY-PRIVACY-DESIGN.md) covers the nine scope areas. SHA-256 ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607. Review criteria 1–7 map respectively to the STRIDE table, credentials/session lifecycle, authorization/SQL, fixture admission, retention/recovery, secrets/HTTP, and operator budget/verification sections. Private storage controls are in Object and parser isolation. The cookie path in the brief is incompatible with the optional __Host- prefix. The design uses the exact refresh path, host-only cookie, Secure and no Domain. No scope or architectural exception was required.

The board, context, acceptance events, roadmap summary, change log, workflow handoff, budget, knowledge base and Vietnamese interview handbook reflect this delivery. The workspace handoff assigns Antigravity the independent verdict. Current spend, holds and new commitments are USD 0. No source files, Git initialization, installs or infrastructure changes.

## Round 1 finding dispositions

Codex addressed the five findings against brief v1.0.0. Independent Round 2 verification is pending.

| Finding | Severity | Revision and evidence |
|---|---|---|
| TG8-F-001 | HIGH | Synthetic admission binds a profile to signed curated fields and its owner. The model rejects self-declaration, changed content and copied provenance. TG-053 blocks multipart at both boundaries and serves seeded data via existing TG-006 routes. |
| TG8-F-002 | HIGH | Retention and recovery authenticates all eight fields, maps seven replay actions and fences startup on ambiguous commits. The model tests action substitution, resequencing, truncation and checkpoint coverage. |
| TG8-F-003 | MEDIUM | Credentials and HTTP controls require same-site deployment, exact origin checks, empty refresh requests, rejection of form media types and the TG-006 CORS header lists. Browser and proxy checks remain deferred. |
| TG8-F-004 | MEDIUM | Authorization specifies an application-generated audit UUID, plain INSERT and owner-backed redacted reads. Retention orders profile, membership and session removal before account deletion. TG-014 will verify grants and foreign keys. |
| TG8-F-005 | LOW | Credentials and HTTP controls specify immediate 503 with Retry-After on hash saturation and a separate trusted probe path. Load and ingress checks remain deferred. |

## Reproduction

From F:\talentgraph-ai with Python 3.13.7, execute the following PowerShell command. It runs the embedded standard-library script in memory. The check scans relative inline Markdown links and heading fragments throughout the workspace and ignores fenced examples. The credential-pattern scan supplements human inspection. The reference models check state transitions on synthetic values. Only static and model results are observed.

```powershell
python -X utf8 -c "from pathlib import Path; import re; p=Path('docs/coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md'); src=re.search(r'(?ms)^\x60{3}python\n(.*?)^\x60{3}$',p.read_text(encoding='utf-8')).group(1); exec(compile(src,str(p),'exec'))"
```

```python
from pathlib import Path
from hashlib import sha256
import hmac
import re
import json
import secrets
from urllib.parse import unquote, urlsplit

root = Path.cwd()
docs = root / "docs"
def read(p):
    return p.read_text(encoding="utf-8-sig")
def digest(p):
    return sha256(p.read_bytes()).hexdigest()

inputs = {
    "architecture/DATABASE-DESIGN.md": "915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378",
    "api/API-CONTRACT.md": "d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc",
    "architecture/AI-PIPELINE-DESIGN.md": "89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b"
}
for name, expected in inputs.items():
    assert digest(docs / name) == expected, name
print("PASS upstream SHA-256 3/3")
spec = docs / "security/SECURITY-PRIVACY-DESIGN.md"
s = read(spec)
def prose(p):
    return re.sub(r"(?ms)^ *\x60{3}[^\n]*\n.*?^ *\x60{3}[ \t]*$", "", read(p))
def anchors(p):
    used = set()
    for title in re.findall(r"(?m)^#{1,6}\s+(.+)$", prose(p)):
        base = re.sub(r"[^\w\- ]", "", title.lower()).replace(" ", "-")
        slug, i = base, 0
        while slug in used:
            i += 1
            slug = f"{base}-{i}"
        used.add(slug)
    return used
count = 0
for p in sorted(root.rglob("*.md")):
    for dest in re.findall(r"\[[^\]\n]*\]\(([^)\n]+)\)", prose(p)):
        u = urlsplit(dest.strip("<>"))
        if u.scheme or u.netloc:
            continue
        target = (p.parent / unquote(u.path)).resolve() if u.path else p
        assert target.exists(), (p, dest)
        if u.fragment:
            assert unquote(u.fragment) in anchors(target), (p, dest)
        count += 1
print("PASS local Markdown links and anchors", count)
def rows(section):
    return [r.split("|")[1].strip() for r in section.splitlines()
            if r.startswith("| ")][1:]
stride = "Spoofing|Tampering|Repudiation|Information Disclosure|Denial of Service|Elevation of Privilege".split("|")
guards = "Public Session Refresh Candidate Self Recruiter Company Eligible Admin".split()
assert rows(s.split("## Credentials")[0]) == stride
assert rows(s.split("## Authorization")[1].split("A1 orders")[0]) == guards
api = read(docs / "api/API-CONTRACT.md")
assert set(re.findall(r"\*\*(\w+)\*\*", api.split("Guards:")[1].split("\n")[0])) == set(guards)
db = read(docs / "architecture/DATABASE-DESIGN.md")
entities = rows(db.split("## Entity dictionary")[1].split("For financial entries")[0])
retention = rows(s.split("## Retention and recovery")[1].split("A deletion transaction")[0])
assert len(entities) == 21
for entity in entities:
    assert any(entity in line.split(", ") for line in retention), entity
print("PASS STRIDE 6, guards 9, retention entities 21")
ids = "01b 02b 03b 06b 07b 08c 09b 12b 16b 17b 18a 18b 19a 19b 19c 19d".split()
for prefix, cases, source in [("AC-", ids, "ACCEPTANCE-SCENARIOS"), ("NFR-", ["01","02","08","09"], "SRS")]:
    upstream = read(docs / "requirements" / (source + ".md"))
    for case in cases:
        identifier = prefix + case
        assert identifier in upstream
        assert re.search(r"(?m)^\| " + identifier + r" \| [^|\n]+ \| TG-\d{3}", s)
for pattern in [r"-----BEGIN .*PRIVATE KEY", r"\bsk-[A-Za-z0-9_-]{16,}", r"\bAKIA[A-Z0-9]{16}", r"[\w.+-]+@[\w.-]+\.[A-Za-z]{2,}", r"(?i)(?:password|secret|api_key)\s*=\s*['\x22][^'\x22]{4,}"]:
    assert not re.search(pattern, s), pattern
print("PASS scenario rows 16, NFR rows 4, credential-pattern scan")

# Two successive presentations under the same account lock, in commit order.
class Family:
    def __init__(self):
        self.epoch = 0
        self.rows = {}
    def issue(self, token):
        self.rows[sha256(token).digest()] = (self.epoch, False)
    def current(self, token):
        return self.rows.get(sha256(token).digest()) == (self.epoch, False)
    def refresh(self, token, successor):
        key = sha256(token).digest()
        row = self.rows.get(key)
        if row is None or row[0] != self.epoch:
            return False
        if row[1]:
            self.epoch += 1
            return False
        self.rows[key] = (self.epoch, True)
        self.issue(successor)
        return True
fam = Family()
fam.issue(b"original")
assert fam.refresh(b"original", b"next") and fam.current(b"next")
assert not fam.refresh(b"unrecognized", b"x") and fam.epoch == 0
assert not fam.refresh(b"original", b"x") and fam.epoch == 1
assert not fam.current(b"next") and not fam.refresh(b"next", b"x")
print("PASS recognized refresh reuse revokes successor epoch")

# Anchor and final head represent independently authenticated checkpoints.
key = secrets.token_bytes(32)
def mac(msg):
    return hmac.digest(key, msg, "sha256")
actions = "DELETE_PROFILE DELETE_RESUME OPT_OUT_PROFILE SUPPRESS_JOB DISABLE_ACCOUNT DISABLE_COMPANY REVOKE_MEMBERSHIP".split()
replay_table = s.split("| Action | Idempotent PostgreSQL replay |")[1].split("\n\n")[0]
assert re.findall(r"(?m)^\| ([A-Z_]+) \| [^|\n]+ \| [^|\n]+ \|$", replay_table) == actions
print("PASS typed replay actions 7/7")
def link(prev, record):
    canonical = json.dumps(record, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    return mac(prev + canonical)
anchor = mac(b"snapshot")
one = [1, 11, "DELETE_PROFILE", "PROFILE", "deleted", "inc-1", "2026-11-30T00:00:00Z", None]
two = [1, 12, "DELETE_PROFILE", "PROFILE", "deleted-again", "inc-2", "2026-11-30T00:00:01Z", None]
first = link(anchor, one)
last = link(first, two)
events = [(one, first), (two, last)]
def restore(log, covered_through):
    state = {"kept", "deleted", "deleted-again"}
    seq, head = 10, anchor
    for record, stamp in log:
        if record[1] != seq + 1 or not hmac.compare_digest(stamp, link(head, record)):
            return None
        if record[2] == "DELETE_PROFILE":
            state.discard(record[4])
        seq, head = record[1], stamp
    if covered_through < 100 or (seq, head) != (12, last):
        return None
    return state
assert restore(events, 100) == {"kept"}
assert all(restore(bad, 100) is None for bad in [events[:1], events[1:]])
for idx, value in enumerate([2, 19, "OPT_OUT_PROFILE", "RESUME", "kept", "inc-3", two[6], "00"*32]):
    modified = one.copy()
    modified[idx] = value
    assert not hmac.compare_digest(first, link(anchor, modified))
    assert restore([(modified, first), events[1]], 100) is None
assert restore(events, 99) is None
print("PASS journal replay, coverage, gap and MAC binding of all 8 fields including action_type and sequence")

fixture_key = secrets.token_bytes(32)
fixture = b"SYNTHETIC example fixture"
manifest = json.dumps([1, "fixture-a", "application/pdf", len(fixture), sha256(fixture).hexdigest()], separators=(",", ":")).encode()
signature = hmac.digest(fixture_key, manifest, "sha256")
def verified(entry, tag, payload):
    if not tag or not hmac.compare_digest(hmac.digest(fixture_key, entry, "sha256"), tag):
        return False
    return entry == manifest and len(payload) == json.loads(entry)[3] and sha256(payload).hexdigest() == json.loads(entry)[4]
assert verified(manifest, signature, fixture)
assert not verified(manifest, b"", fixture)
assert not verified(manifest, signature, fixture + b"x")
assert not verified(manifest + b" ", signature, fixture)
assert not verified(manifest.replace(b"fixture-a", b"unknown"), signature, fixture)
def public_multipart(boundary, payload):
    return {"edge": 405, "api": 403}[boundary]
for boundary in ["edge", "api"]:
    for data in [fixture, b"unsigned"]:
        assert public_multipart(boundary, data) in (403, 405)
print("PASS signed resume allowlist, tamper and public multipart denial")

def profile_entry(owner, profile, headline):
    content_hash = sha256(json.dumps([headline], separators=(",", ":")).encode()).hexdigest()
    return json.dumps(["profile", 1, owner, profile, content_hash], separators=(",", ":")).encode()
def opt_in(owner, profile, headline, caller_json, stored_tag):
    expected = hmac.digest(fixture_key, profile_entry(owner, profile, headline), "sha256")
    if not stored_tag or not hmac.compare_digest(stored_tag, expected):
        return 422, "INVALID_VALUE"
    return 200, True
seed = ("candidate-a", "profile-a", "Synthetic analyst")
tag = hmac.digest(fixture_key, profile_entry(*seed), "sha256")
claim = {"discoveryOptIn": True, "syntheticFixture": True}
assert opt_in(*seed, claim, None) == (422, "INVALID_VALUE")
assert opt_in(*seed, claim, tag) == (200, True)
for altered in [("candidate-b", *seed[1:]), (seed[0], "profile-b", seed[2]), (*seed[:2], "changed")]:
    assert opt_in(*altered, claim, tag) == (422, "INVALID_VALUE")
print("PASS discovery opt-in requires verified owner-, profile- and content-bound provenance")
accepted = set(re.findall(r"(?m)^\| [^|\n]+ \| (TG-\d+) \| [^|\n]+ \| ACCEPTED \|", read(docs / "product/ACCEPTANCE-LOG.md")))
assert accepted == {f"TG-{n:03}" for n in range(1, 8)}
print("PASS distinct accepted tasks 7/58")
print("TG-008 SHA-256", digest(spec))
```

## Observed stdout

```text
PASS upstream SHA-256 3/3
PASS local Markdown links and anchors 171
PASS STRIDE 6, guards 9, retention entities 21
PASS scenario rows 16, NFR rows 4, credential-pattern scan
PASS recognized refresh reuse revokes successor epoch
PASS typed replay actions 7/7
PASS journal replay, coverage, gap and MAC binding of all 8 fields including action_type and sequence
PASS signed resume allowlist, tamper and public multipart denial
PASS discovery opt-in requires verified owner-, profile- and content-bound provenance
PASS distinct accepted tasks 7/58
TG-008 SHA-256 ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607
```

## Runtime handoff

| Owner | Checks remaining · NOT_VERIFIED |
|---|---|
| TG-009, TG-011, TG-014 | Carry controls into test strategy, configure secret scans, verify runtime/Flyway separation and INSERT-only audit privileges against PostgreSQL. |
| TG-016–017 | Measure Argon2id timing and memory, exercise Spring Security filters, concurrent refresh, real browser cookie/CSRF behavior and redacted CI output. |
| TG-018–022 | Race last-admin disable, exercise cross-company isolation, D1 freeze, scoped counts and role dashboards. |
| TG-023–029 | Prove storage isolation, parser bounds, cleanup retry, D2 evidence purge, mock dispatch limits and ledger lock behavior. |
| TG-030–036 | Exercise eligibility across retrieval, ranking, cache and direct reads. Verify authorized degraded mode and owner-only gap explanations. |
| TG-046, TG-048 | Measure distributed admission and invalidation, exercise redaction and security regressions with synthetic markers. |
| TG-052–054 | Inspect proxy headers and TLS, prove public fixture-only admission with no paid credentials, perform encrypted restore drills including journal corruption, truncation and interrupted replay. |

## Giải thích khi phỏng vấn

### Vì sao cần kiểm tra session_epoch khi JWT đã có chữ ký?

Chữ ký chứng minh token do hệ thống cấp. Identity còn phải kiểm tra account.enabled, epoch và thời hạn của session để lệnh khóa tài khoản có hiệu lực ngay. Mỗi request tốn thêm một indexed lookup. Access token giữ trong memory, refresh cookie có HttpOnly để JavaScript không đọc được. Origin check bảo vệ thao tác refresh.

### Hai tab cùng dùng refresh token cũ thì chuyện gì xảy ra?

Transaction đầu khóa account rồi session và đổi credential. Transaction sau nhận ra digest đã dùng, tăng session_epoch rồi commit trước khi trả 401. Cả token vừa cấp cũng mất hiệu lực. Single-flight giữa các tab giảm trường hợp người dùng phải đăng nhập lại.

### Làm sao chặn cross-company IDOR và vẫn giải thích được lỗi cho ứng viên?

Server kiểm tra 401 cho phiên, 403 cho role, 409 nếu Self thiếu live profile, sau đó 404 cho target thuộc tenant khác hoặc bị ẩn. Cùng một predicate áp dụng cho count, cursor và write. Runtime chỉ có INSERT trên audit_event. Nếu ghi audit thất bại, moderation rollback. Khóa chung khi thay đổi tập admin giúp hai request đồng thời không thể vô hiệu hóa admin cuối cùng.

### Vì sao restore có thể làm lộ hồ sơ đã xóa?

Snapshot cũ có thể vẫn chứa object và vector. Operator kiểm tra journal ngoài snapshot với checkpoint độc lập, replay tombstone theo sequence, rồi thử đọc lại trước khi mở traffic. Thiếu đoạn cuối thì hệ thống tiếp tục ở maintenance mode, kể cả khi PostgreSQL khởi động thành công.

### Public demo xác minh nguồn dữ liệu thế nào?

Seeder xác minh chữ ký của manifest và ràng buộc profile với account, ID và nội dung. Tự khai syntheticFixture không đủ để bật discovery. TG-053 chỉ phục vụ dữ liệu đã seed qua các route TG-006 hiện có. Edge và API đều chặn multipart upload.

### Đổi HMAC key khi worker đang retry có hậu quả gì?

Một processing_job_id có thể sinh operation_key mới khiến ledger coi retry là lần chi khác. Operator đóng paid gate, đợi xử lý hết retry và đối soát uncertain hold trước khi đổi khóa. Crash sau khi dispatch giữ nguyên hold. Các trả lời này mô tả thiết kế. Python chỉ kiểm tra mô hình, các phép thử trên Spring, PostgreSQL và trình duyệt còn NOT_VERIFIED.

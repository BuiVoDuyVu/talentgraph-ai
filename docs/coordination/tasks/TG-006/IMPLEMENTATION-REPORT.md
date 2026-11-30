# TG-006 brief verification

Brief v1.0.0. Workflow AWAITING_PLAN_APPROVAL. Delivery PLANNED.

Verified the 16 prerequisite document paths in section 5, the accepted TG-005 artifact digest, the TG-006 roadmap and board entry, allowed files, and the static review criteria. The board and acceptance log record 5/58 accepted. The brief assigns one English API contract covering FR-01 through FR-20 with runtime verification deferred.

A1 implements the accepted permission matrix's non-disclosure rule. Recommend 404 for hidden scoped targets and 403 for route-level role denial. A2 is an unresolved product choice. Owner inspection of upload metadata, status and extraction evidence is required. Recommend deferring raw-file re-download. The alternative is an authenticated owner-only download route. The instruction to execute approved work did not select either A2 behavior.

Brief section 18 groups prerequisites for several different gates. Apply the shared protocol in chronological order: independent review pass, then owner acceptance. Use the full SRS descriptions for optional FR-21 through FR-23, including advanced analytics. All remain deferred.

API artifact and static contract checks pending the section 19 decision. Runtime HTTP tests NOT_RUN. Incremental cost USD 0.

## Implementation submission on 2026-11-30

The Product Owner explicitly confirmed brief v1.0.0 and both recommended choices. A1 uses non-disclosing scoped 404s and role-level 403s. A2 defers raw CV download for all roles. Codex completed [API contract v0.1.0](../../../api/API-CONTRACT.md) and submitted it for independent review. Progress remains 5/58. This submission incurred USD 0.

Reviewed route groups against the TG-003 permission matrix and negative cases, state edges and primary FR/UC mapping. Reviewed D1, D2, upload identity, admission/closure serialization, revision-bound moderation, cleanup replay after recreation and six-place USD representation against TG-005. The API adds an original target ID header on profile deletion to avoid deleting a replacement profile after a lost response. The application payload binds the candidate's observed listing content revision. A request identity identifies a replay while a revision guards a new decision. The contract limits cursor guarantees under changing visibility and uses an explicit degraded search mode.

### Reproduce the static review

From the workspace root run this PowerShell block. It inspects the submitted Markdown and baseline. The assertions check catalog coverage, code references, enum membership, links and example structure. They do not exercise HTTP or prove implementation correctness.

```powershell
$env:PYTHONIOENCODING='utf-8'
$OutputEncoding = [Text.UTF8Encoding]::new($false)
@'
from pathlib import Path
import hashlib, json, re
from collections import Counter
p = Path("docs/api/API-CONTRACT.md")
s = p.read_text(encoding="utf-8")
db = Path("docs/architecture/DATABASE-DESIGN.md").read_bytes()
assert hashlib.sha256(db).hexdigest() == "915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378"
trace = Path("docs/requirements/REQUIREMENTS-TRACEABILITY.md").read_text(encoding="utf-8")
pairs = dict(re.findall(r"^\| (FR-\d+) .*?\[(UC-\d+)\]", trace, re.M))
state = Path("docs/requirements/STATE-TRANSITIONS.md").read_text(encoding="utf-8")
modules, routes, covered, ucs, count = set(), set(), set(), set(), Counter()
catalog = s.split("## Endpoint catalog")[1].split("## Payload dictionary")[0]
errors = dict((code,int(status)) for status,codes in re.findall(r"^\| (\d{3}) \| ([A-Z_, ]+) \|",s,re.M) for code in codes.split(", "))
for line in catalog.splitlines():
    if line.startswith("### "):
        module = line[4:]
        modules.add(module)
    if not re.match(r"^\| (GET|POST|DELETE|PATCH|PUT) \|", line):
        continue
    method,path,guard,req,success,extra,fr,uc = [v.strip() for v in line.strip("|").split("|")]
    assert (method,path) not in routes
    routes.add((method,path))
    assert guard in {"Public","Session","Refresh","Self","Company","Eligible","Admin"}
    assert re.fullmatch(r"(200|201|202|204)(/200)?( [A-Za-z<>]+)?",success), success
    assert extra == "—" or all(e in errors for e in extra.split(","))
    f,u = set(fr.split(", ")),set(uc.split(", "))
    assert all(pairs[k] in u for k in f)
    covered.update(f)
    ucs.update(u)
    count[module] += 1
assert covered == {f"FR-{n:02}" for n in range(1,21)}
assert ucs == {f"UC-{n:02}" for n in range(1,16)}
assert modules == {"Identity","Profiles","Recruitment","Resumes","Discovery","Administration","AI Usage"}
assert all(not re.search(r"/(file|download|comparison|notifications|versions|taxonomy|dispatch)(/|\x60|$)",path) for _,path in routes)
for link in re.findall(r"\]\(([^)]+)\)",s):
    target,_,anchor = link.partition("#")
    dst = p.parent / target if target else p
    assert dst.is_file()
    if anchor:
        assert anchor in [re.sub(r"[^\w -]","",h.lower()).replace(" ","-") for h in re.findall(r"^#+ (.+)$",dst.read_text(encoding="utf-8"),re.M)]
blocks = [json.loads(t) for t in re.findall(r"```json\n(.*?)\n```",s,re.S)]
def check(x):
    if isinstance(x,dict):
        for key,value in x.items():
            assert key not in {"passwordDigest","objectKey","rawCv","actorAccountId","hiringProbability","billingRef"}
            if key.endswith("Usd"):
                assert re.fullmatch(r"\d{1,8}\.\d{6}",value)
            check(value)
    if isinstance(x,list):
        for item in x: check(item)
for x in blocks:
    check(x)
    if "errorCode" in x:
        assert errors[x["errorCode"]] == x["status"]
for names,source in [("DRAFT PUBLISHED CLOSED",state),("PENDING PROCESSING COMPLETED FAILED CANCELLED",state),("SUBMITTED IN_REVIEW OFFERED REJECTED",state),("PENDING IN_PROGRESS FAILED COMPLETED",db.decode()),("HELD DISPATCHING UNCERTAIN SETTLED RELEASED",db.decode()),("SUPPORTED CONFIRMED_MISSING UNKNOWN",db.decode()),("HYBRID KEYWORD_FALLBACK KEYWORD_ONLY",Path("docs/coordination/tasks/TG-006/TASK-BRIEF.md").read_text(encoding="utf-8"))]:
    assert all(re.search(r"\b"+n+r"\b",s) and n in source for n in names.split())
assert any(x.get("degraded") for x in blocks) and any(x.get("status")==503 and x["retryable"] for x in blocks)
print("Unique endpoints:",len(routes),dict(count))
print("MVP FR:",len(covered),"UC:",len(ucs),"modules:",len(modules),"JSON examples:",len(blocks))
print("PASS: upstream digest, row mappings, statuses, example redaction/money, local links, enum membership, deferred routes")
print("Artifact SHA-256:",hashlib.sha256(p.read_bytes()).hexdigest())
'@ | python -
```

Observed stdout:

```text
Unique endpoints: 65 {'Identity': 7, 'Profiles': 10, 'Recruitment': 26, 'Resumes': 5, 'Discovery': 5, 'Administration': 10, 'AI Usage': 2}
MVP FR: 20 UC: 15 modules: 7 JSON examples: 12
PASS: upstream digest, row mappings, statuses, example redaction/money, local links, enum membership, deferred routes
Artifact SHA-256: 4c1bd9fefb2cb1126dffaba05398ad6216cfb45cd03eb1abab8f7524996969ee
```

### Review and downstream work

Independent verdict pending. Spring MVC serialization, CSRF/session transport, multipart backpressure and limits, cross-owner HTTP negative tests, OpenAPI generation, DB transaction races and query performance are NOT_VERIFIED. TG-007 specifies extraction internals, TG-008 security and retention, TG-010 prototype behavior, TG-016 through TG-036 executable features and contract tests. The [interview handbook](../../../INTERVIEW-HANDBOOK.md) covers the trade-offs and failure scenarios.

## TG-006 — Hợp đồng HTTP và quyền riêng tư

1. **Vì sao cần cả commandId và expectedRevision?** Khi mất phản hồi, client gửi lại đúng commandId để nhận sự kiện đã ghi. Nếu hai recruiter thực hiện hai quyết định khác nhau trên cùng revision, chỉ một quyết định được ghi. Lệnh còn lại nhận 409 và phải đọc lại hồ sơ đơn.
2. **Vì sao API trả 404 khi đoán ID của công ty khác?** Nếu có thể phân biệt ID tồn tại và ID sai, người dùng sẽ suy ra dữ liệu riêng. Đường dẫn chứa companyId giúp xác định công ty đang thao tác khi mở nhiều tab. Server vẫn kiểm tra membership ở lúc ghi. Candidate gọi chức năng admin nhận 403 ngay ở cấp vai trò.
3. **Vì sao dùng cursor?** Khóa sắp xếp cùng ID giúp đọc tiếp từ vị trí cuối, tránh phải bỏ qua nhiều hàng bằng offset. Kết quả có thể dịch chuyển khi thứ hạng hoặc quyền thay đổi. Mỗi trang phải kiểm tra quyền hiện tại. Upload cũng cần giới hạn dung lượng và số request nhận đồng thời để bảo vệ tài nguyên.
4. **Khi tìm kiếm không trả về ai, UI nên hiển thị gì?** Nếu truy vấn chạy thành công thì 200 với danh sách rỗng. Nếu chỉ còn keyword thì vẫn có thể trả 200 kèm KEYWORD_FALLBACK. Nếu cả hai nhánh lỗi, 503 cho phép UI mời thử lại. Trạng thái UNKNOWN của kỹ năng không chứng minh ứng viên thiếu kỹ năng đó.
5. **Xóa CV khác xóa profile thế nào?** D2 giữ dữ liệu được lưu độc lập rõ ràng, còn bằng chứng gắn với CV bị xóa. D1 đóng băng lịch sử đơn ngay khi thu hồi profile. Công ty chỉ đọc các trường nghiệp vụ tối giản. Client tra biên nhận cleanup bằng tài khoản ngay cả khi bản ghi nguồn đã bị purge.
6. **Tại sao biểu diễn USD bằng chuỗi sáu chữ số thập phân?** Đơn giá có thể nhỏ hơn một cent. Chuỗi giữ đúng độ chính xác giữa JSON và NUMERIC(14,6). Timeout của provider vẫn giữ phần ngân sách đã giữ chỗ, cho tới khi có kết quả đối soát.
7. **Vì sao duyệt nội dung job cần hai revision?** rowRevision bảo vệ lệnh ghi đồng thời. contentRevision xác định nội dung admin đã xem. Sửa nội dung xóa clearance cũ. Lỗi REVISION_CONFLICT trong cùng error envelope giúp frontend biết lúc cần tải lại.

Đây là thiết kế wire contract. Thời gian phản hồi, transaction trên PostgreSQL, phân quyền HTTP và khả năng chịu tải multipart cần đo trong các task triển khai.

## Round 2 submission · TG-006 v0.2.0 · 2026-11-30

Round 1 CHANGES_REQUESTED was verified against the v0.1.0 digest and the accepted database design. Codex addressed the seven findings under the approved brief. Antigravity owns the independent Round 2 decision. The public surface still has 65 routes. Existing review records above describe the earlier version.

| Finding | Correction and review focus |
|---|---|
| TG6-F-001 HIGH | Job browse and application history use descending timestamp and descending ID. Compare equal timestamps at a page boundary. TG-014 should measure the actual database plan. |
| TG6-F-002 HIGH | Recruiter guard admits company creation. Generate a new ID and commit the initial membership with the company. Existing company routes require live membership. |
| TG6-F-003 HIGH | Public browse accepts keyword and metadata filters without embedding. Both protected searches accept semantic-only and define labeled keyword fallback and dual outage. |
| TG6-F-004 HIGH | Account moderation compares session epoch. Job moderation exposes row and content revisions. Validate reason codes per action and filter redacted audit records using scope, time and opaque identifiers. |
| TG6-F-005 MEDIUM | Candidate and recruiter histories accept stage filters. Initial and subsequent event examples include prior stage and actor role without personal identifiers. |
| TG6-F-006 MEDIUM | Profile and fact writes expose the current ETag. Only a manual assertion may confirm absence. Distinguish a candidate account from a live profile, owner receipt replay and revoked upload lookup. |
| TG6-F-007 LOW | Resume and usage metadata, nullable non-skill mapping fields and the new explanation example support the downstream client views. TG-014/023/029 must bind the new timestamp and size projections to actual persistence. |

### Reproduce the v0.2.0 verification

Run from the repository root. This block reuses the original static checks above with the two new guard names, then checks the revised contract. Spring MVC, PostgreSQL concurrency, execution plans and browser behavior are NOT_VERIFIED. No additional cost.

```powershell
$OutputEncoding=[Text.UTF8Encoding]::new($false)
@'
from pathlib import Path
import re
report = Path("docs/coordination/tasks/TG-006/IMPLEMENTATION-REPORT.md").read_text(encoding="utf8")
base = report.split("\n@'\n",1)[1].split("\n'@ | python -",1)[0]
exec(base.replace('"Refresh","Self"', '"Refresh","Candidate","Recruiter","Self"'))
rows = [line.split(" | ") for line in catalog.splitlines() if re.match(r"^\| (GET|POST|PUT|PATCH|DELETE) ",line)]
def row(method,path):
    return next(r for r in rows if r[:2]==["| "+method,chr(96)+path+chr(96)])
assert len(rows)==65 and len(blocks)==13
assert all(x+" DESC then id DESC" in s for x in ["publishedAt","submittedAt"])
assert "submitted_at DESC, id DESC" in db.decode()
assert row("POST","/companies")[2]=="Recruiter" and row("GET","/me/companies")[2]=="Recruiter"
assert "CompanyCreate = {name:text,description:text}" in s
assert all(r[1].startswith(chr(96)+"/companies/{companyId}") for r in rows if r[2]=="Company")
assert row("GET","/jobs")[2:4]==["Public","BrowseFilters"]
assert "HYBRID|SEMANTIC_ONLY|KEYWORD_ONLY" in s and "SEMANTIC_ONLY|KEYWORD_FALLBACK" in s
assert "expectedSessionEpoch:rev" in s and "reasonCode:ReasonCode" in s and "JobModerationResult = {jobId:uuid,state:JobState,rowRevision:rev,contentRevision:rev,clearedContentRevision:rev?,auditId:uuid}" in s
assert "targetToken:text,correlationId:uuid" in s and "AuditFilters" in row("GET","/admin/audit-events")[3]
assert all("stage?:Stage" in row("GET",path)[3] for path in ["/me/applications","/companies/{companyId}/applications"])
events=[e for obj in blocks for e in obj.get("history",([obj] if "actorKind" in obj else []))]
assert [(e["actorKind"],e["priorStage"]) for e in events]==[("CANDIDATE",None),("RECRUITER","SUBMITTED")]
assert all("INVALID_STATE" in r[5] for r in rows if r[2]=="Self")
assert "NOT_FOUND" in row("POST","/resumes")[5] and row("GET","/cleanups")[2]=="Candidate"
assert "ETag with the quoted current profile revision" in s and "only MANUAL can assert CONFIRMED_MISSING" in s
assert all(field in s for field in ["uploadedAt:instant,byteSize:int","taxonomyVersion:text?,ambiguityStatus:","kind:AI_EXTRACTION|AI_EMBEDDING|NON_AI_IMPORT,envelopeId:uuid?,occurredAt:instant"])
example=next(obj for obj in blocks if "gaps" in obj)
assert {g["status"] for g in example["gaps"]}=={"SUPPORTED","UNKNOWN","CONFIRMED_MISSING"}
assert all((c["score"] is None)==(c["status"]!="AVAILABLE") for c in example["components"].values())
print("PASS: targeted static checks for TG6-F-001 through TG6-F-007")
'@ | python -
```

Observed stdout:

```text
Unique endpoints: 65 {'Identity': 7, 'Profiles': 10, 'Recruitment': 26, 'Resumes': 5, 'Discovery': 5, 'Administration': 10, 'AI Usage': 2}
MVP FR: 20 UC: 15 modules: 7 JSON examples: 13
PASS: upstream digest, row mappings, statuses, example redaction/money, local links, enum membership, deferred routes
Artifact SHA-256: d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc
PASS: targeted static checks for TG6-F-001 through TG6-F-007
```

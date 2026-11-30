# TG-007 implementation report

Brief v1.0.1 · Artifact v0.1.0 · READY_FOR_REVIEW · 2026-11-30

Codex verified the TG-006 Round 2 digest and closed it before authoring the [AI pipeline design](../../../architecture/AI-PIPELINE-DESIGN.md). Re-read the lead's governance revision v1.0.1 before final handoff. It authorizes P1/P2 and preserves the technical scope. P1 selects the future gated model class and 1536 dimensions; P2 fails scan-only PDFs permanently. These are implementation choices under delegated authority. No paid dispatch is approved. Incremental cost USD 0.

### Reproduce on Windows

From the workspace root, use the existing Python runtime and installed jsonschema package.

```powershell
$OutputEncoding=[Text.UTF8Encoding]::new($false)
@'
from pathlib import Path
from hashlib import sha256
from decimal import Decimal as D, ROUND_CEILING
from fractions import Fraction
from collections import Counter
import json, math, re, unicodedata
from jsonschema import Draft202012Validator, FormatChecker
d=Path("docs")
p=d/"architecture/AI-PIPELINE-DESIGN.md"
s=p.read_text(encoding="utf8")
api=(d/"api/API-CONTRACT.md").read_text(encoding="utf8")
db=(d/"architecture/DATABASE-DESIGN.md").read_text(encoding="utf8")
for path,h in [(d/"architecture/DATABASE-DESIGN.md","915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378"),(d/"api/API-CONTRACT.md","d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc")]:
    assert sha256(path.read_bytes()).hexdigest()==h
for link in re.findall(r"\]\(([^)]+)\)",s):
    assert (p.parent/link).is_file()
schema,=[json.loads(x) for x in re.findall(r"```json\n(.*?)\n```",s,re.S)]
Draft202012Validator.check_schema(schema)
v=Draft202012Validator(schema,format_checker=FormatChecker())
uid="00000000-0000-4000-8000-000000000001"
item=dict(factType="SKILL",value="SQL",originalTerm="SQL",canonicalSkillId=uid,taxonomyVersion="demo",ambiguityStatus="MAPPED",evidence=[dict(path="/text",start=28,end=31)])
payload=dict(extractionId=uid,sourceRevision=1,schemaVersion="extract-1",promptVersion="p1",modelVersion="mock-v1",taxonomyVersion="demo",suggestions=[item],unknownFields=[])
assert v.is_valid(payload)
item["canonicalSkillId"]=None
assert not v.is_valid(payload)
item.update(factType="EDUCATION",taxonomyVersion=None,ambiguityStatus=None)
assert v.is_valid(payload)
assert not v.is_valid(dict(payload,role="ADMIN"))
source=unicodedata.normalize("NFC","🧪 demo@example.invalid uses SQL")
redacted=source[:2]+"█"*20+source[22:]
assert len(redacted)==len(source) and source[28:31]==redacted[28:31]=="SQL" and "@" not in redacted
scores=Counter()
for results in [["a","a","b"],["b","a","c"]]:
    for rank,k in enumerate(dict.fromkeys(results),1):
        scores[k]+=Fraction(1,60+rank)
assert scores["a"]==scores["b"] and scores["c"]==Fraction(1,63)
assert sorted(scores,key=lambda k:(-scores[k],k))==["a","b","c"]
norm=lambda t:" ".join(unicodedata.normalize("NFC",t).casefold().split())
assert all(norm(a)!=norm(b) for a,b in [("Spring Framework","Spring Boot"),("Java","JavaScript"),("PostgreSQL","SQL")])
good=lambda vec: len(vec)==1536 and all(map(math.isfinite,vec)) and 0<math.hypot(*vec)<math.inf
assert good([1.]+[0.]*1535) and not good([0.]*1536) and not good([float("nan")]*1536)
amount=((1001*D(".000002")+13*D(".000003"))*D("1.1")).quantize(D(".000001"),rounding=ROUND_CEILING)
assert amount==D(".002246")
for group in ["ProcessingState","Failure"]:
    values=re.search(group+r" = ([A-Z_|]+)",api)[1].split("|")
    assert all(re.search(r"\b"+x+r"\b",s) for x in values)
for group in ["MAPPED AMBIGUOUS UNMAPPED","SUPPORTED CONFIRMED_MISSING UNKNOWN","AVAILABLE UNKNOWN UNAVAILABLE","HYBRID SEMANTIC_ONLY KEYWORD_ONLY KEYWORD_FALLBACK","HELD DISPATCHING UNCERTAIN SETTLED RELEASED"]:
    assert all(w in s and w in api for w in group.split())
print("PASS baseline digests, links, schema meta-validation and four payload checks")
print("PASS code-point SQL [28,31), RRF a/b tie then c, taxonomy distinctions, finite vector guards")
print("PASS six-decimal ceiling",amount,"and upstream enum vocabulary")
print("Design SHA-256",sha256(p.read_bytes()).hexdigest())
'@ | python -
```

Observed output:

```text
PASS baseline digests, links, schema meta-validation and four payload checks
PASS code-point SQL [28,31), RRF a/b tie then c, taxonomy distinctions, finite vector guards
PASS six-decimal ceiling 0.002246 and upstream enum vocabulary
Design SHA-256 3d96b8f5bd36c1deacf6e8a31bf8efc3dacb491701428f37b1a31a9a068a4fe5
```

Runtime PDFBox/POI, unsafe-file fixtures, live adversarial/provider tests, PostgreSQL/pgvector and relevance/latency benchmarks NOT_VERIFIED. TG-008 addresses security, TG-024–036 build and test the pipeline, TG-038 validates taxonomy, TG-041/042 measure real model quality and TG-047/050 measure index/load costs.

## Interview notes

1. **Vì sao phải đếm code point?** Một ký tự ngoài BMP chiếm hai đơn vị UTF-16 trong Java. Thay từng code point nhạy cảm bằng một ký tự mặt nạ giữ nguyên tọa độ bằng chứng; bỏ qua mọi đoạn cắt qua mặt nạ.
2. **Có JSON hợp lệ thì tin được kỹ năng không?** Schema kiểm tra hình dạng. Validator còn đối chiếu đoạn văn bản, loại dữ liệu và bằng chứng; mục không được chứng minh chuyển thành unknown. Thiếu bằng chứng không phải là ứng viên xác nhận thiếu kỹ năng.
3. **Hai bộ máy tìm kiếm có thang điểm khác nhau thì hợp nhất thế nào?** RRF dùng thứ hạng duy nhất của mỗi ID trong từng danh sách. Hai kết quả cùng tổng điểm được xếp theo ID; k=60 là cấu hình ban đầu cần đánh giá bằng tập có nhãn.
4. **Tại sao timeout vẫn chiếm ngân sách?** Nhà cung cấp có thể đã nhận request. Giữ UNCERTAIN và đối soát trước khi giải phóng. Mỗi lần thử mới cần hạn mức riêng và tiền giữ chỗ làm tròn lên tới micro-USD.
5. **Vì sao chọn parser Java và mock?** Dùng cùng modular monolith giảm công vận hành. Mock kiểm tra được validator và trạng thái mà không tốn tiền. Giới hạn CPU/heap trong JVM vẫn cần test bằng fixture; kết quả mock chưa đo chất lượng của mô hình thật.

## Round 2 submission — v0.2.0 under brief v1.0.1

| Finding | Disposition submitted to Antigravity |
|---|---|
| TG7-F-001 | Added traceability for eleven MVP requirements and their scenario IDs. Confirmed report, logs and handbook on disk. |
| TG7-F-002 | Separated strict provider schema from wire schema. Server grounds unique verbatim quotes to document-absolute code-point ranges; nullable lineIndex narrows repeated quotes to a line; mask overlap and residual ambiguity fail. |
| TG7-F-003 | Extraction uses opaque request UUID plus durable attempt ordinal. Embedding admissions use an opaque per-attempt UUID and ordinal 1. No entity ID or raw content digest appears in the exposed key. |
| TG7-F-004 | Defined document-wide and per-image-page low-text thresholds, empty source, window split and hard budget denial outcomes. |
| TG7-F-005 | Added six-entry taxonomy fixture, privacy rationale and explicit maximum fusion pool depth. |

The entity-based operation keys in brief v1.0.1 conflict with the accepted TG-005 ledger and TG-006 API. This revision applies the reviewer’s opaque-key disposition. The changelog already contained the TG-006 closure and first submission when inspected. It now identifies both versions explicitly.

Run from the workspace root using the existing Python environment.

```powershell
$OutputEncoding=[Text.UTF8Encoding]::new($false)
@'
from pathlib import Path
from hashlib import sha256
from decimal import Decimal as D, ROUND_CEILING
from fractions import Fraction
from collections import Counter
import json, math, re, unicodedata
from jsonschema import Draft202012Validator, FormatChecker
d=Path("docs")
p=d/"architecture/AI-PIPELINE-DESIGN.md"
s=p.read_text(encoding="utf8")
api=(d/"api/API-CONTRACT.md").read_text(encoding="utf8")
db=(d/"architecture/DATABASE-DESIGN.md").read_text(encoding="utf8")
for path,h in [(d/"architecture/DATABASE-DESIGN.md","915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378"),(d/"api/API-CONTRACT.md","d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc")]:
    assert sha256(path.read_bytes()).hexdigest()==h
for link in re.findall(r"\]\(([^)]+)\)",s):
    assert (p.parent/link).is_file()
provider,schema,tax=[json.loads(x) for x in re.findall(r"```json\n(.*?)\n```",s,re.S)]
Draft202012Validator.check_schema(schema)
v=Draft202012Validator(schema,format_checker=FormatChecker())
uid="00000000-0000-4000-8000-000000000001"
item=dict(factType="SKILL",value="SQL",originalTerm="SQL",canonicalSkillId=uid,taxonomyVersion="demo",ambiguityStatus="MAPPED",evidence=[dict(path="/text",start=28,end=31)])
payload=dict(extractionId=uid,sourceRevision=1,schemaVersion="extract-1",promptVersion="p1",modelVersion="mock-v1",taxonomyVersion="demo",suggestions=[item],unknownFields=[])
assert v.is_valid(payload)
item["canonicalSkillId"]=None
assert not v.is_valid(payload)
item.update(factType="EDUCATION",taxonomyVersion=None,ambiguityStatus=None)
assert v.is_valid(payload)
assert not v.is_valid(dict(payload,role="ADMIN"))
source=unicodedata.normalize("NFC","🧪 demo@example.invalid uses SQL")
redacted=source[:2]+"█"*20+source[22:]
assert len(redacted)==len(source) and source[28:31]==redacted[28:31]=="SQL" and "@" not in redacted
scores=Counter()
for results in [["a","a","b"],["b","a","c"]]:
    for rank,k in enumerate(dict.fromkeys(results),1):
        scores[k]+=Fraction(1,60+rank)
assert scores["a"]==scores["b"] and scores["c"]==Fraction(1,63)
assert sorted(scores,key=lambda k:(-scores[k],k))==["a","b","c"]
norm=lambda t:" ".join(unicodedata.normalize("NFC",t).casefold().split())
assert all(norm(a)!=norm(b) for a,b in [("Spring Framework","Spring Boot"),("Java","JavaScript"),("PostgreSQL","SQL")])
good=lambda vec: len(vec)==1536 and all(map(math.isfinite,vec)) and 0<math.hypot(*vec)<math.inf
assert good([1.]+[0.]*1535) and not good([0.]*1536) and not good([float("nan")]*1536)
amount=((1001*D(".000002")+13*D(".000003"))*D("1.1")).quantize(D(".000001"),rounding=ROUND_CEILING)
assert amount==D(".002246")
for group in ["ProcessingState","Failure"]:
    values=re.search(group+r" = ([A-Z_|]+)",api)[1].split("|")
    assert all(re.search(r"\b"+x+r"\b",s) for x in values)
for group in ["MAPPED AMBIGUOUS UNMAPPED","SUPPORTED CONFIRMED_MISSING UNKNOWN","AVAILABLE UNKNOWN UNAVAILABLE","HYBRID SEMANTIC_ONLY KEYWORD_ONLY KEYWORD_FALLBACK","HELD DISPATCHING UNCERTAIN SETTLED RELEASED"]:
    assert all(w in s and w in api for w in group.split())
print("PASS baseline digests, links, schema meta-validation and four payload checks")
print("PASS code-point SQL [28,31), RRF a/b tie then c, taxonomy distinctions, finite vector guards")
print("PASS six-decimal ceiling",amount,"and upstream enum vocabulary")
print("Design SHA-256",sha256(p.read_bytes()).hexdigest())
from uuid import UUID
from collections import defaultdict

Draft202012Validator.check_schema(provider)
def strict(node):
    assert set(node) <= {"type","required","properties","additionalProperties","items","enum"}
    if node["type"] == "object":
        assert node["additionalProperties"] is False
        assert set(node["required"]) == set(node["properties"])
        for child in node["properties"].values():
            strict(child)
    if node["type"] == "array":
        strict(node["items"])
strict(provider)
props=provider["properties"]
model=props["suggestions"]["items"]["properties"]
assert set(props)=={"suggestions","unknownFields"}
assert set(model)=={"factType","value","originalTerm","quote","lineIndex"}
mv=Draft202012Validator(provider)
proposal=dict(factType="SKILL",value="SQL",originalTerm="SQL",quote="SQL",lineIndex=None)
def accepts(item):
    return mv.is_valid(dict(suggestions=[item],unknownFields=[]))
assert accepts(proposal) and accepts(dict(proposal,lineIndex=0))
assert not accepts(dict(proposal,start=0)) and not accepts(dict(proposal,canonicalSkillId=uid))
assert not accepts({k:v for k,v in proposal.items() if k!="lineIndex"})
wire=schema["properties"]["suggestions"]["items"]["properties"]
ev=wire["evidence"]["items"]
assert set(ev["required"])=={"path","start","end"} and ev["properties"]["end"]["minimum"]==1
assert not Draft202012Validator(ev).is_valid(dict(path="/text",start=0,end=0))
def ground(source, window, base, quote, line, masks):
    if not 1<=len(quote)<=512:
        return None
    offset=0
    scope=window
    if line is not None:
        lines=window.split("\n")
        if not 0<=line<len(lines):
            return None
        offset=sum(len(part)+1 for part in lines[:line])
        scope=lines[line]
    hits=[i for i in range(len(scope)) if scope.startswith(quote,i)]
    if len(hits)!=1:
        return None
    start=base+offset+hits[0]
    end=start+len(quote)
    if any(start<b and a<end for a,b in masks) or source[start:end]!=quote:
        return None
    return start,end

assert ground(source,redacted[2:],2,"SQL",None,[(2,22)])==(28,31)
source2="🧪\nSQL\n🧪 SQL"
assert ground(source2,source2[2:],2,"SQL",1,[])==(8,11)
assert ground(source2,source2[2:],2,"SQL",None,[]) is None
for quote,line in [("AA",0),("B",None),("AAA",1),("",0)]:
    assert ground("AAA","AAA",0,quote,line,[]) is None
assert ground("SQL","SQL",0,"SQL",None,[(2,3)]) is None
print("PASS strict provider fields, finalized wire fields, nullable line anchor and Unicode offsets [28,31), [8,11)")

lookup=defaultdict(set)
assert tax["taxonomyVersion"]
for entry in tax["entries"]:
    for term in [entry["displayName"],*entry["aliases"]]:
        lookup[norm(term)].add(UUID(entry["canonicalSkillId"]))
names=["Spring Framework","Spring Boot","Java","JavaScript","PostgreSQL","SQL"]
assert all(len(lookup[norm(n)])==1 for n in names)
assert len(set.union(*(lookup[norm(n)] for n in names)))==6
assert lookup["postgres"]==lookup["postgresql"] and lookup["js"]==lookup["javascript"]
def api_enum(pattern):
    return set(re.search(pattern,api)[1].split("|"))
facts=api_enum(r"factType:([A-Z_|]+)")
assert all(set(node["enum"])==facts for node in [model["factType"],props["unknownFields"]["items"],wire["factType"],schema["properties"]["unknownFields"]["items"]])
assert set(wire["ambiguityStatus"]["enum"])=={None,*api_enum(r"ambiguityStatus:\(([A-Z_|]+)\)")}
for pattern,expected in [(r"ProcessingState = ([A-Z_|]+)","PENDING PROCESSING COMPLETED FAILED CANCELLED"),(r"Failure = ([A-Z_|]+)","SCAN_ONLY_UNSUPPORTED CORRUPT_ARCHIVE OVERSIZED UNSAFE_CONTENT INVALID_EXTRACTION ATTEMPTS_EXHAUSTED"),(r"assertionStatus:([A-Z_|]+)","SUPPORTED CONFIRMED_MISSING"),(r"retrievalMode:([A-Z_|]+)","HYBRID SEMANTIC_ONLY KEYWORD_ONLY KEYWORD_FALLBACK"),(r"Component = \{status:([A-Z_|]+)","AVAILABLE UNKNOWN UNAVAILABLE"),(r"state:(HELD\|[A-Z_|]+)","HELD DISPATCHING UNCERTAIN SETTLED RELEASED")]:
    values=api_enum(pattern)
    assert values==set(expected.split()) and all(re.search(r"\b"+x+r"\b",s) for x in values)
print("PASS taxonomy UUIDs, aliases, three distinct pairs and TG-006 enum sets")

def classify(pages):
    counts=[sum(unicodedata.category(c).startswith("L") or unicodedata.category(c)=="Nd" for c in t) for t,img in pages]
    images=[i for i,(t,img) in enumerate(pages) if img]
    if images and (sum(counts)<50 or any(counts[i]<20 for i in images)):
        return "FAILED","SCAN_ONLY_UNSUPPORTED",0,0
    if not images and not any(t.strip() for t,img in pages):
        return "FAILED","INVALID_EXTRACTION",0,0
    return "CONTINUE"
scan=("FAILED","SCAN_ONLY_UNSUPPORTED",0,0)
assert classify([("Page 1",True)])==scan
assert classify([("é"*49,True)])==scan
assert classify([("A"*50,False),("１"*19,True)])==scan
assert classify([("A"*30,False),("１"*20,True)])=="CONTINUE"
assert classify([(" \n",False)])==("FAILED","INVALID_EXTRACTION",0,0)
def window(t):
    if len(t)<=8000 or t[8000].isspace() or t[7999].isspace():
        return t[:8000]
    return t[:max((i for i,c in enumerate(t[:8000]) if c.isspace()),default=0)]
for sep in [" ","\n"]:
    assert window("🧪"*7998+sep+"Java")=="🧪"*7998
assert not window("a"*8001)
gate=next(l for l in s.splitlines() if "A hard gate denial" in l)
assert all(x in gate for x in ["immediately terminates","FAILED / ATTEMPTS_EXHAUSTED","zero backoff retries","redacted gate-denial","zero paid calls"])
assert all(x in s for x in ["<opaque_request_uuid>:<attempt_ordinal>","<attempt_uuid>:1","GET /admin/ai-usage/entries"])
assert "opaque request UUID plus attempt ordinal" in db and "Only return opaque operation identities" in api
print("PASS per-page and total scan thresholds, blank document, window snap, terminal gate policy and ledger contract")

scenarios=(d/"requirements/ACCEPTANCE-SCENARIOS.md").read_text(encoding="utf8")
rows=dict(re.findall(r"^\| FR-(\d+) \| (AC-[^|]+) \|",s,re.M))
assert set(rows)==set("07 08 09 10 11 12 13 14 15 19 20".split())
for n,ids in rows.items():
    assert set(re.findall(r"AC-\d+[a-z]",ids))==set(re.findall(r"^\| (AC-"+n+r"[a-z])\b",scenarios,re.M))
assert "FR-21, FR-22 and FR-23 remain deferred" in s
print("PASS 11 MVP requirements and all linked acceptance scenario IDs")
'@ | python -X utf8 -
```

Observed stdout (exit 0):

```text
PASS baseline digests, links, schema meta-validation and four payload checks
PASS code-point SQL [28,31), RRF a/b tie then c, taxonomy distinctions, finite vector guards
PASS six-decimal ceiling 0.002246 and upstream enum vocabulary
Design SHA-256 89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b
PASS strict provider fields, finalized wire fields, nullable line anchor and Unicode offsets [28,31), [8,11)
PASS taxonomy UUIDs, aliases, three distinct pairs and TG-006 enum sets
PASS per-page and total scan thresholds, blank document, window snap, terminal gate policy and ledger contract
PASS 11 MVP requirements and all linked acceptance scenario IDs
```

Live provider schema acceptance, Java parsing and grounding, PostgreSQL/pgvector performance and billing integration remain NOT_VERIFIED. The upstream handoffs and runtime verification boundaries above still apply. Incremental spend USD 0. Antigravity owns the independent Round 2 verdict.

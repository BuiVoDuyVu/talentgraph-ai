# TG-005 implementation handoff

## Round 2 outcome

Antigravity issued REVIEW_PASS for the submitted digest. All eight findings are VERIFIED_FIXED. See the [independent report](REVIEW-REPORT.md) for the two non-blocking implementation reminders. No artifact revision is required. Owner acceptance is pending.

## Round 2 request — READY_FOR_REVIEW

Task TG-005. Governing brief v1.0.0 approved in chat. The Product Owner explicitly selected D1 read-only minimized application history and D2 independent storage only by explicit owner choice. Submitted artifact v0.2.0 SHA-256 `915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378`. Acceptance remains with the owner after independent review.

| Round 1 finding | Codex disposition for independent verification |
|---|---|
| TG5-F-001 HIGH | Revised cleanup dictionary and ERD. Stable target and owner lookup survives live-FK detachment. A fresh profile identity distinguishes recreation. Profile-wide cleanup drains overlapping resume receipts without waiting under locks. |
| TG5-F-002 HIGH | Versioned structured job requirements and owner skill assertions distinguish SUPPORTED, CONFIRMED_MISSING and UNKNOWN. D2 prohibits implicit provenance conversion. See AC-14a/b and AC-15a/b in the design. |
| TG5-F-003 HIGH | Source and keyword projection change in one commit. Vectors rebuild asynchronously with content and model gates. Live eligibility and structured filters apply to both paths. |
| TG5-F-004 HIGH | Micro-USD ceiling rounding, provider/billing uniqueness, both budget limits, durable claim, ambiguous exposure, terminal reconciliation and overage freeze specified. |
| TG5-F-005 MEDIUM | Publication/closure timestamps, composite keyset pagination and concrete reverse FK indexes added. |
| TG5-F-006 MEDIUM | Under the application lock, authorized replay precedes revision comparison. D1 freezes new transitions at revocation and retains minimized history after FK detachment. Stage audit has redacted attribution. |
| TG5-F-007 MEDIUM | Specified domain, staging and ledger lock orders, modes and live clock guards. Source ownership uses a locked join and restricted writer. The trade-off with copied composite keys and cross-owner negative test is explicit. |
| TG5-F-008 LOW | Added cleanup transitions, zero-norm/dimension checks, singleton key type, and out-of-snapshot revocations for TG-008/TG-054. |

All eight dispositions are Codex responses. Antigravity owns the independent verdict. No finding is marked independently verified here.

**Files.** Revised DATABASE-DESIGN.md, this report, coordination status, task board, context, change log, budget tracker, knowledge base, interview handbook and acceptance log. Updated the two designated Google Docs separately from the design. No new product entities beyond the original 21 and no repository source, migration or test files. Brief, independent report and accepted baselines remain reviewer inputs.

**Acceptance evidence.** The run below checks the entity/relationship, ownership and traceability criteria. The eight walkthroughs, lookup rules and owner decisions were also inspected against TG-003/TG-004. Model schedules illustrate expected serialized behavior. PostgreSQL two-connection waits, absence of runtime deadlocks, vector query plans, throughput and restore behavior remain NOT_VERIFIED. Builds, migrations, provider calls and benchmarks were NOT_RUN. Incremental cost USD 0, no commitments or holds recorded. TG-006 receives replay, read-only and receipt contracts; TG-007 receives vector/evidence rules; TG-008 and TG-054 receive retention/restore; TG-014 receives constraint and transaction fixtures.

**Knowledge transfer.** A job row or project ledger lock protects a shared decision across rows. Its cost is contention at a popular job or budget row. Synchronous FTS incurs GIN writes to preserve immediate keyword availability; exact vectors give the baseline for comparing ANN recall/p95 at TG-047/050. Normalized assertions protect individual ownership and provenance while bounded extraction JSON preserves source evidence. The four interview examples in the handbook cover those choices and the corresponding failure cases.

**Reproduction.** From the workspace root in PowerShell with the existing Python interpreter, execute the entire block below. It only reads local Markdown. The first draft of the field check used an over-escaped Unicode arrow and failed to match the transition label. Correcting the check and rerunning produced the recorded output.

```powershell
@'
from pathlib import Path
from itertools import permutations
from decimal import Decimal as USD
from hashlib import sha256
import re
root = Path("docs")
path = root / "architecture/DATABASE-DESIGN.md"
read = lambda p: p.read_text(encoding="utf8")
s = read(path)
def rows(text):
    return [[v.strip() for v in l.strip("|").split("|")] for l in text.splitlines() if l.startswith("| ")]
dictionary = rows(s.split("|---|---|---|---|---|---|\n")[1].split("For financial entries")[0])
entities = {v[0]: v for v in dictionary}
assert len(entities) == len(dictionary) == 21
expected = {(fk.split()[-1],name,fk.split()[0]) for name,_,_,fks,_,_ in dictionary for fk in fks.split(", ") if len(fk.split()) == 3}
nullable = {("application","profile_id"),("profile_fact","extraction_id"),("cleanup","owner_account_id"),("cleanup","profile_id"),("cleanup","resume_id"),("search_document","profile_id"),("search_document","job_id"),("cost_entry","envelope_id")}
one = {("profile","account_id"),("extraction","processing_job_id"),("search_document","profile_id"),("search_document","job_id")}
blocks = re.findall(r"^~~~mermaid\nerDiagram\n(.*?)^~~~$",s.replace(chr(96)*3,"~~~"),re.M|re.S)
assert len(blocks) == 3
edges=set()
for block in blocks:
    for line in block.splitlines():
        if line in ("    audit_event {","        uuid id PK","    }"): continue
        parent,left,style,right,child,fk = re.fullmatch(r'    (\w+) (\|\||\|o)(--|\.\.)(o\{|o\||\|\{) (\w+) : "(\w+)"',line).groups()
        edge=parent,child,fk
        assert edge not in edges and parent in entities and child in entities
        edges.add(edge)
        assert (left=="|o")==((child,fk) in nullable)
        assert right == ("o|" if (child,fk) in one else "|{" if child=="stage_event" else "o{")
        assert (style=="--")== (fk in entities[child][2].split(", "))
assert edges==expected and len(edges)==26
assert set(entities)=={x for p,c,_ in edges for x in (p,c)}|{"audit_event"}
assert 'audit_event {\n        uuid id PK\n    }' in blocks[2]
def mapping(doc,idx):
    return {r[idx]:r[1-idx] for r in rows(doc) if len(r)>1 and re.fullmatch(r"FR-\d+",r[idx])}
m=mapping(s,0)
assert m==mapping(read(path.with_name("SYSTEM-ARCHITECTURE.md")),1)
assert len(m)==20 and set(m.values())=={v[1] for v in dictionary}
for href in re.findall(r"\]\(([^)]+)\)",s):
    target,_,anchor=href.partition("#")
    body=read(path.parent/target) if target else s
    assert not anchor or any(h.lower().replace(" ","-")==anchor for h in re.findall(r"^#+ (.+)$",body,re.M))
domain=s.split("in this order: ")[1].split(".")[0].split(" \u2192 ")
money=["project_budget","budget_envelope","cost_entry"]
assert set(domain+money)==set(entities) and len(domain+money)==21
for sequence in ["account company profile job application stage_event","account company membership profile job application stage_event","account profile resume processing_job extraction profile_fact cleanup search_document embedding","company membership profile shortlist","account profile cleanup","company job search_document audit_event"]:
    indices=[domain.index(k) for k in sequence.split()]
    assert indices==sorted(indices)
print("PASS: 21 entities, 26 FK edges, 3 ERDs, 20 FRs, 7 owners, local links and design lock order")
for order in permutations(["apply","retry","close"]):
    opened=True; count=0
    for op in order:
        if op=="close": opened=False
        elif opened and not count: count+=1
    assert count==int(order[0]!="close")
for order in permutations(["publish","expire","delete"]):
    live=valid=True; output=False
    for op in order:
        if op=="delete": live=False; output=False
        elif op=="expire": valid=False
        elif live and valid: output=True
        assert live or not output
    assert not output
def command(events,key,prior,target,live=True):
    if key in events: return "replay" if events[key]==(prior,target) else "conflict"
    if not live or prior!=len(events): return "denied"
    events[key]=(prior,target); return "committed"
ev={}
assert command(ev,"C1",0,"IN_REVIEW")=="committed"
assert command(ev,"C2",1,"OFFERED")=="committed"
assert command(ev,"C1",0,"IN_REVIEW")=="replay" and command(ev,"C1",0,"REJECTED")=="conflict"
assert command(ev,"C3",2,"X",False)=="denied" and len(ev)==2
for order in permutations(["A","B"]):
    exposures={}; cap=USD("1")
    for key in order:
        if sum(exposures.values())+USD(".70")<=cap: exposures[key]=USD(".70")
    assert list(exposures)==[order[0]]
    assert cap-sum(exposures.values())==USD(".30") # timeout retains exposure
    for actual in [USD(".50"),USD("1.10")]:
        e=exposures.copy(); settled=set(); frozen=False
        for key in [order[0],order[0]]:
            if key not in settled:
                frozen=actual>e[key]; e[key]=actual; settled.add(key)
        assert len(settled)==1 and sum(e.values())==actual and frozen==(actual>USD(".70"))
receipt={("owner","PROFILE","P1"):"COMPLETED"}
assert receipt["owner","PROFILE","P1"]=="COMPLETED" and ("other","PROFILE","P1") not in receipt and ("owner","PROFILE","P2") not in receipt
facts={"from_cv":"R1","saved_independently":None}
facts={k:v for k,v in facts.items() if v!="R1"}
assert list(facts)==["saved_independently"]
facts.clear(); assert not facts
assertions={"java":"SUPPORTED","go":"CONFIRMED_MISSING"}
assert assertions.get("rust","UNKNOWN")=="UNKNOWN"
src_rev="B"; fts_rev="B"; vector_rev="A"
assert fts_rev==src_rev and vector_rev!=src_rev
assert USD(".0000001").quantize(USD(".000001"),rounding="ROUND_CEILING")==USD(".000001")
print("PASS: application/closure, claim/expiry/deletion, stage replay, D1/D2, receipt identity, reservation/timeout/duplicate settlement/overage reference cases")
for entity,fields in {
    "job":["published_at","closed_at","taxonomy version","content_revision"],
    "cleanup":["owner_account_id","target_scope","target_id","next_attempt_at","generation","lease_until"],
    "profile_fact":["assertion_status","taxonomy_version","EXTRACTION_ACCEPTED","OWNER_AUTHORED"],
    "search_document":["tsvector","content_hash","source_revision","canonical_skill_ids","employment_type"],
    "stage_event":["prior_revision","target_stage","command_id","actor_kind","redacted_actor_ref"],
    "cost_entry":["provider","billing_ref","operation_key","reserved_max","actual_settled"]
}.items():
    assert all(f in " ".join(entities[entity]) for f in fields)
for guard in ["HELD \u2192 RELEASED","HELD \u2192 DISPATCHING","DISPATCHING \u2192 UNCERTAIN","UNCERTAIN \u2192 RELEASED","FAILED \u2192 PENDING","clock_timestamp()","NUMERIC(14, 6)","expires_at > clock_timestamp()","vector_dims(vec)","out-of-snapshot"]:
    assert guard in s, guard
print("PASS: revised dictionary fields, clock guards, ledger and cleanup edges, micro-USD, vector and restore hooks")
print("Artifact SHA-256:",sha256(path.read_bytes()).hexdigest())
'@ | python -
```

```text
PASS: 21 entities, 26 FK edges, 3 ERDs, 20 FRs, 7 owners, local links and design lock order
PASS: application/closure, claim/expiry/deletion, stage replay, D1/D2, receipt identity, reservation/timeout/duplicate settlement/overage reference cases
PASS: revised dictionary fields, clock guards, ledger and cleanup edges, micro-USD, vector and restore hooks
Artifact SHA-256: 915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378
```

**Independent review request:** verify brief v1.0.0, the digest above and findings TG5-F-001 through TG5-F-008 against v0.2.0. Record the round 2 verdict in REVIEW-REPORT.md.

## Historical v0.1.0 handoff

## Round 1 intake

Antigravity reviewed the matching v0.1.0 artifact against brief v1.0.0 and reported TG5-F-001 through TG5-F-008. The owner approved that brief and requested revision to v0.2.0. The two policy choices in section 19 are pending. The original submission and verification record follows as history.

**Artifact v0.1.0 | Earlier task-board brief unversioned | Antigravity brief pending**

## Executive summary and scope

Codex previously executed the TG-005 task-board brief after explicit Product Owner approval in chat. The [database design](../../../architecture/DATABASE-DESIGN.md) is IN_REVIEW. This report identifies it for migration to the independent-review process. SHA-256 of the submitted file: `8dd5ee63949604a32951eb8b0d3f2368cf84717f7511d02cc1ce3d788a27009d`.

**Original delivery.** Created docs/architecture/DATABASE-DESIGN.md. Updated the task board, project context, roadmap, acceptance log, change log, budget tracker, knowledge base, interview handbook and the two designated Google Docs. **Coordination setup.** Added this report, PROTOCOL.md and WORKFLOW-STATUS.md. Updated AGENTS.md, project context, team roles in the roadmap, the board handoff link, decision log and change log. The design itself was left at its submitted revision.

## Acceptance criteria and evidence

| Earlier approved criterion | Implementation and verification |
|---|---|
| MVP ownership and logical model | Three ERD views, 21 dictionary entities, 25 foreign-key relationships and 20 MVP FR mappings to seven owners. Prior static checks PASS. |
| Integrity and concurrency | Unique candidate/job identity and a shared job-row lock cover separate invariants. Claim generation and expiry fence stale publication. Budget reservations serialize on the project and envelope. The prior in-memory reference model checked 16 event orders, PASS for modeled outcomes. |
| Access paths and indexing | Proposed B-tree, partial worker indexes, GIN and exact vector baseline are documented with workload and trade-offs. Measured query plans and recall NOT_VERIFIED. |
| Privacy and lifecycle | Owner scoping, immediate revocation, provenance, deferred physical cleanup and minimized history are specified. Runtime deletion and authorization enforcement NOT_VERIFIED. |
| Baseline consistency | Original static comparison against TG-003 and TG-004 documented in the [change log](../../../CHANGE-LOG.md#tg-005-database-design-review). Independent assessment NOT_RUN. |

## Commands, limitations and cost

Previous design checks ran via PowerShell input piped to Python (`@'…'@ | python -`). They compared dictionary/ERD keys and owners, FR mappings and links, and exercised a reference model of serialized events. The script ran inline. The [prior evidence](../../../CHANGE-LOG.md#tg-005-database-design-review) records its scope. Build, migrations, PostgreSQL isolation tests, load tests and benchmarks: NOT_RUN. The design phase produced no deployable code.

For handoff verification from the workspace root, run `Get-FileHash docs/architecture/DATABASE-DESIGN.md -Algorithm SHA256` and compare with the digest above. Inspect the board, decision log and acceptance log alongside the actual owner message. To reproduce the design inspection, compare each labeled ERD edge to the child's foreign-key dictionary and each FR owner to SYSTEM-ARCHITECTURE.md. Check replay before closure, stale stage writes, cancellation against publication and ambiguous provider settlement in both orders. Use two real database connections during implementation to test blocking and rollback.

Security depends on active membership and current source visibility even on replay. Budget safety depends on all cost writers observing the same lock order. Serializing popular jobs or a shared budget row can cause contention. Index performance remains a future measurement. Recorded cost USD 0, no paid experiments or commitments recorded. The [interview handbook](../../../INTERVIEW-HANDBOOK.md) explains why uniqueness alone cannot order a submission against job closure.

## Independent review request

Antigravity: provide a versioned TASK-BRIEF.md that identifies the earlier task-board scope or records any differences. After approval linkage is verified, review the exact artifact above and publish findings in REVIEW-REPORT.md. Round 0, no independent findings received. Codex will respond here to each verified finding against the reviewed revision.

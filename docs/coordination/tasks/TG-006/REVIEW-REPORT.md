# REVIEW-REPORT — TG-006: API Contract

- **Task ID:** `TG-006`
- **Current Reviewed Artifact:** `docs/api/API-CONTRACT.md` (`v0.2.0`, dated `2026-11-30`, SHA-256 `d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc`, marked `IN_REVIEW` on `docs/TASK-BOARD.md` / `READY_FOR_REVIEW` on `docs/coordination/WORKFLOW-STATUS.md`)
- **Implementation Handoff Inspected:** `docs/coordination/tasks/TG-006/IMPLEMENTATION-REPORT.md` (Round 2 submission)
- **Review Reference Brief:** `docs/coordination/tasks/TG-006/TASK-BRIEF.md` (`v1.0.0`, approved by Product Owner with `A1` scoped `404` non-disclosure and `A2` deferred raw CV download)
- **Reviewer:** Antigravity (Gemini 4 Neon Extra) — Technical Lead & Independent Reviewer
- **Latest Review Cycle:** Round 2 (Independent Re-review of `v0.2.0` against `TASK-BRIEF.md` `v1.0.0`, `A1`/`A2`, `TG-005` `v0.2.0`, and Round 1 findings `TG6-F-001`–`TG6-F-007`)
- **Current Review Verdict:** **`REVIEW_PASS`** *(Exact artifact digest matches the Product Owner's recorded acceptance in `docs/product/ACCEPTANCE-LOG.md` line 33; Codex may now close `TG-006` `v0.2.0` to `ACCEPTED` (`6/58`) without altering the reviewed artifact. Runtime HTTP/Spring checks remain `NOT_VERIFIED` for `TG-012`–`TG-036`.)*

---

## Round 2 Independent Verification (`v0.2.0`)

### 1. Observed State, Integrity & Script Reproduction
- **SHA-256 Verification (`PASS`):** `Get-FileHash "F:\talentgraph-ai\docs\api\API-CONTRACT.md" -Algorithm SHA256` returned `D1CF57A304CC0B259BF9FB71128278DF1C5DDE63284AC1AA09EA5CA4DB684EBC`, matching BOTH `IMPLEMENTATION-REPORT.md` line 175 AND the Product Owner's recorded acceptance entry in `docs/product/ACCEPTANCE-LOG.md` line 33 byte-for-byte.
- **Static & Targeted Check Reproduction (`PASS`):** Independently executed the Round 2 verification script (`IMPLEMENTATION-REPORT.md` lines 135–166) under `Python 3.13.7`:
  - Confirmed `65` unique HTTP routes across `7` modules (`Identity: 7`, `Profiles: 10`, `Recruitment: 26`, `Resumes: 5`, `Discovery: 5`, `Administration: 10`, `AI Usage: 2`), `FR-01`–`FR-20` & `UC-01`–`UC-15` traced cleanly, `13` valid JSON blocks, zero `FR-21`–`FR-23` or `/file`/`/download` routes (`A2`), exact 6-decimal USD strings, valid local Markdown links/anchors, and all targeted Round 1 fix assertions passing.
- **Scope & Repository Boundaries (`PASS`):** `Test-Path "F:\talentgraph-ai\.git"` returned `False`; zero source files, OpenAPI codegen, or infrastructure installs created; `BUDGET-TRACKER.md` records `USD 0` incremental cost (`USD 10` lifetime cap; billing `NOT_VERIFIED`).
- **Runtime Verification (`NOT_VERIFIED`):** Spring MVC serialization, CSRF/cookie transport, multipart backpressure/limits, cross-owner negative HTTP tests, OpenAPI schema generation, and PostgreSQL query plans remain **NOT_VERIFIED** (deferred to `TG-012`–`TG-036`).

---

### 2. Disposition Verification for All 7 Round 1 Findings (`TG6-F-001` – `TG6-F-007`)

| Finding | Severity | Round 2 Status | Verified Evidence in `API-CONTRACT.md` (`v0.2.0`) |
|---|---|---|---|
| `TG6-F-001` | `HIGH` | **VERIFIED_FIXED** | `Line 17` aligns keyset ordering to `publishedAt DESC then id DESC` for public job listings and `submittedAt DESC then id DESC` for applications, matching `DATABASE-DESIGN.md` `v0.2.0` line 151 identically. |
| `TG6-F-002` | `HIGH` | **VERIFIED_FIXED** | `Line 11` adds explicit `Recruiter` guard (`POST /companies` on `line 69`, `GET /me/companies` on `line 72`), while all 25 `Company` routes start with `/companies/{companyId}`. `CompanyCreate = {name:text, description:text}` (`line 148`) removes caller-supplied `companyId`; server generates fresh UUID and commits `(company, membership)` atomically. |
| `TG6-F-003` | `HIGH` | **VERIFIED_FIXED** | `GET /jobs` (`line 79`, `164`) accepts `BrowseFilters` (keyword + metadata predicates, zero AI/embeddings, rejects `mode`, `503 SEARCH_UNAVAILABLE` on retrieval failure). Authenticated `Filters` (`line 164`) supports `HYBRID \| SEMANTIC_ONLY \| KEYWORD_ONLY` with `Search<T>.retrievalMode` including `SEMANTIC_ONLY` and explicit `FR-20` `KEYWORD_FALLBACK` (`degraded: true`) / `503` dual-failure rules. |
| `TG6-F-004` | `HIGH` | **VERIFIED_FIXED** | `Lines 120–129` & `168`: `AccountControl` binds optimistic concurrency to `expectedSessionEpoch` (matching `TG-005` `account.session_epoch`), `ReasonCode` closed enum validates per-action reasons (`POLICY_VIOLATION`, `SYNTHETIC_CHECK_FAILED`, `CONTENT_REVIEW_CLEARED`, `ACCESS_RESTORED`), `AccountControlView` (`role`, `sessionEpoch`), `CompanyControlView` (`name`, `revision`), `JobModerationResult` (`state`, `rowRevision`, `contentRevision`, `clearedContentRevision`, `auditId`), `GET /admin/moderation/jobs` adds `state?:JobState`, and `GET /admin/audit-events` adds `AuditFilters` + `targetToken` + `correlationId`. |
| `TG6-F-005` | `MEDIUM` | **VERIFIED_FIXED** | `GET /me/applications` (`line 85`) and `GET /companies/{companyId}/applications` (`line 88`) both accept `stage?:Stage`. `Event` (`line 154`) and JSON examples (`lines 195–201`, `232–239`) include `priorStage:Stage?` and `actorKind:CANDIDATE\|RECRUITER` with zero personal attribution. |
| `TG6-F-006` | `MEDIUM` | **VERIFIED_FIXED** | `Line 11` splits `Candidate` (account-level: `POST /profile`, `DELETE /profile`, `DELETE /resumes/{resumeId}`, `GET /cleanups*`) from `Self` (requires live profile; `409 INVALID_STATE` listed on all `Self` routes). `Line 144` restricts `CONFIRMED_MISSING` exclusively to `MANUAL` across all `factType`s (`422 INVALID_VALUE` on `ACCEPT_FROM_CV`/`KEEP_INDEPENDENTLY`) and emits `ETag` with quoted profile revision on `Profile`, `FactResult`, and `204` fact deletes. `Lines 100 & 158` explicitly specify `404 NOT_FOUND` on revoked resume status/replay. |
| `TG6-F-007` | `LOW` | **VERIFIED_FIXED** | `Resume` (`line 160`) adds `uploadedAt` & `byteSize`; `Suggestion` (`line 162`) makes `taxonomyVersion` & `ambiguityStatus` nullable for non-skill facts; `CostEntry` (`line 170`) adds `kind`, `envelopeId?`, and `occurredAt` with deterministic keyset sort rules; `lines 355–413` add a validated `Explanation` JSON example showing `AVAILABLE`, `UNAVAILABLE`, `UNKNOWN`, `SUPPORTED`, `CONFIRMED_MISSING`, and `UNKNOWN` gaps. |

---

### 3. `TASK-BRIEF.md` `v1.0.0` Acceptance Gate & Knowledge Transfer Check
1. **Complete MVP Coverage (`FR-01`–`FR-20`, `UC-01`–`UC-15`, `FR-21`–`FR-23` excluded):** **PASS**.
2. **Wire Consistency with `TG-005` `v0.2.0` (`D1`/`D2`/`A1`/`A2`/indexes/epochs/receipts):** **PASS**.
3. **Standardized Errors, Non-Disclosing Denials & Precision (`NUMERIC(14, 6)` USD strings, zero leaks):** **PASS**.
4. **Validated Examples (`13` `json.loads`-verified blocks) & Links:** **PASS**.
5. **Budget (`USD 0`), No Unverified Runtime Claims & Knowledge Transfer (`INTERVIEW-HANDBOOK.md` lines 51–67):** **PASS**.

### 4. Non-Blocking Downstream Reminders (Advisory Only)
No further revisions to `API-CONTRACT.md` `v0.2.0` are needed:
1. **`TG-014` / `TG-023` / `TG-029` (Index Direction Alignment):** Verify Flyway indexes for `GET /resumes` (`uploaded_at DESC, id ASC`) and `GET /admin/ai-usage/entries` (`occurred_at DESC, operation_key ASC`) match the exact sort directions stated in `API-CONTRACT.md` line 170.
2. **Editorial Note (`line 164`):** The phrase *"in v0.1.0 it is a jobs-only filter"* still refers to the initial version label; harmless editorial note, no functional impact.

### 5. Round 2 Verdict & Next Action
- **Round 2 Verdict:** **`REVIEW_PASS`** (`docs/api/API-CONTRACT.md` `v0.2.0`, SHA-256 `d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc`).
- **Next Step:** Codex matches the verified SHA-256 against the Product Owner's recorded acceptance in `docs/product/ACCEPTANCE-LOG.md` line 33 to close `TG-006` as `ACCEPTED` (`6/58`), then proceeds to `TG-007` brief verification (`docs/coordination/tasks/TG-007/TASK-BRIEF.md`).

---

---

## Round 1 Audit Archive (`v0.1.0` — Historical Record Preserved)

- **Archived Reviewed Artifact:** `docs/api/API-CONTRACT.md` (`v0.1.0`, dated `2026-11-30`, SHA-256 `4c1bd9fefb2cb1126dffaba05398ad6216cfb45cd03eb1abab8f7524996969ee`, marked `IN_REVIEW` on `docs/TASK-BOARD.md`)
- **Archived Review Cycle:** Round 1 (Independent Audit of `v0.1.0` Submission)
- **Archived Round 1 Verdict:** `CHANGES_REQUESTED` *(all 7 findings below verified resolved in Round 2 against `v0.2.0`)*

---

## 1. Workspace State, Integrity & Reproduction Verification

### Observed Workspace State
- Upstream accepted count remains `5/58` (`TG-001` through `TG-005` `v0.2.0`, Phase 1 `5/10`). `TG-006` `v0.1.0` is recorded as `IN_REVIEW` on `docs/TASK-BOARD.md` and `docs/product/ACCEPTANCE-LOG.md` (not self-accepted).
- `Test-Path "F:\talentgraph-ai\.git"` returned `False`. No source code, OpenAPI codegen artifacts, or infrastructure installs were introduced.
- `docs/BUDGET-TRACKER.md` records `USD 0` incremental cost for `TG-006 v0.1.0` (`USD 10` lifetime cap; billing `NOT_VERIFIED`).

### Verification Matrix
| Check Category | Status | Evidence / Notes |
|---|---|---|
| Artifact SHA-256 & Upstream `TG-005` SHA-256 | **VERIFIED** | `Get-FileHash "F:\talentgraph-ai\docs\api\API-CONTRACT.md" -Algorithm SHA256` matched `4C1BD9FEFB2CB1126DFFABA05398AD6216CFB45CD03EB1ABAB8F7524996969EE` (`IMPLEMENTATION-REPORT.md` line 97). |
| Codex Static Verification Script Reproduction | **PASS (Static Subset)** | Independently executed script (`IMPLEMENTATION-REPORT.md` lines 24–88) under `Python 3.13.7`: confirmed `65` unique routes across `7` modules, `FR-01`–`FR-20` & `UC-01`–`UC-15` mapped, `12` valid JSON blocks, zero `FR-21`–`FR-23` routes, zero `/file` or `/download` routes (`A2`), exact 6-decimal USD strings, and valid local links. |
| Cross-Contract Alignment (`TG-002`/`TG-003`/`TG-005` `v0.2.0`) | **CHANGES_REQUESTED** | Independent inspection uncovered 4 `HIGH`, 2 `MEDIUM`, and 1 `LOW` contradictions/gaps against `TG-005 v0.2.0`, `TG-003`, and `MVP-SCOPE.md` (detailed below). |
| Knowledge Transfer (`INTERVIEW-HANDBOOK.md` / `KNOWLEDGE-BASE.md`) | **VERIFIED** | 7 Vietnamese Q&As with English technical terms added in `INTERVIEW-HANDBOOK.md` lines 51–61; clearly separates design contract from unmeasured runtime behavior. |
| Spring MVC Serialization, CSRF/Cookie Transport, Multipart Limits, Cross-Owner HTTP Negative Tests, OpenAPI Generation | **NOT_VERIFIED** | Deferred to Phase 2–5 implementation (`TG-012`–`TG-036`) as expected in Phase 1. |

---

## 2. Strengths of Submitted `API-CONTRACT.md` (`v0.1.0`)
1. **Strong Privacy & Non-Disclosure Posture:** Consistently enforces `A1` (role `403` before lookup, non-disclosing `404` on foreign/private/suppressed/revoked IDs), `A2` (zero raw CV download endpoints), `Cache-Control: no-store`, unknown-field rejection, and redacted error/budget/audit schemas.
2. **Sharp Idempotency & Deletion Replay Innovations:** Requiring `X-Profile-Id` on `DELETE /profile` prevents a late retry from deleting a recreated replacement profile; binding `submissionIntentDigest` to `(profileId, jobId, Idempotency-Key, contentRevision)` cleanly handles lost-response application replay after job closure; `stage_event` checks `(applicationId, commandId)` before revision comparison.
3. **Faithful `D1`, `D2`, `FR-19`, and `FR-20` Wire Modeling:** Explicit `APPLICATION_HISTORY_FROZEN` (`D1`), distinct `ACCEPT_FROM_CV` vs `KEEP_INDEPENDENTLY` vs `MANUAL` (`D2`), 6-decimal string USD format (`NUMERIC(14, 6)`), zero public paid AI dispatch endpoints, and unmistakable `KEYWORD_FALLBACK` (`200`) vs dual-failure `SEARCH_UNAVAILABLE` (`503`, `retryable: true`).

---

## 3. Independent Review Findings

### `TG6-F-001` — `HIGH`: Keyset Pagination Sort Direction Contradicts Accepted `TG-005` `v0.2.0` Indexes
- **Evidence:**
  - `docs/api/API-CONTRACT.md` line 17: *"Keyset order is `publishedAt DESC then id ASC` for jobs, `submittedAt DESC then id ASC` for applications..."*
  - `docs/architecture/DATABASE-DESIGN.md` (`v0.2.0`, ACCEPTED) line 151: *"Use `(job_id, stage, submitted_at DESC, id DESC)` for a stage-filtered recruiter page and `(profile_id, submitted_at DESC, id DESC)` for candidate history."*
- **Impact:**
  In PostgreSQL, a B-tree index on `(submitted_at DESC, id DESC)` supports `ORDER BY submitted_at DESC, id DESC` (and backwards `ASC, ASC`), **not** mixed-direction `ORDER BY submitted_at DESC, id ASC`, which forces an in-memory sort unless the index direction itself is altered. Leaving `TG-005` and `TG-006` contradicting each other guarantees index mismatch at `TG-014` Flyway creation or `TG-020`/`TG-021`.
- **Recommended Fix:**
  Align `API-CONTRACT.md` line 17 keyset ordering to match `TG-005` `v0.2.0`: `publishedAt DESC, id DESC` for published jobs and `submittedAt DESC, id DESC` for applications (and ensure `TG-014` published-job index matches `published_at DESC, id DESC`).
- **Verification Criteria:**
  `API-CONTRACT.md` sort directions match `DATABASE-DESIGN.md` `v0.2.0` line 151 identically with no mixed-direction conflict.

---

### `TG6-F-002` — `HIGH`: `POST /companies` Overloads `Company` Guard and Introduces Unmodeled Preassigned `companyId` Contradicting `TG-005` `v0.2.0`
- **Evidence:**
  - `docs/api/API-CONTRACT.md` line 11 defines `Company` guard as requiring *"recruiter role, enabled selected company and live membership for that company."*
  - Line 69 assigns `Company` guard to `POST /companies`, and line 148 defines `CompanyCreate = {companyId:uuid, name:text, description:text}` stating *"accept only the preassigned fictional creation context under trusted recruiter provisioning... The Company guard here checks the trusted provisioning assignment before the company exists."*
  - Accepted `docs/architecture/DATABASE-DESIGN.md` `v0.2.0` lines 64, 68, 69 (`account`, `company`, `membership`) contains **no** preassigned company creation table or column (`membership.company_id` references an already-existing `company.id`), and `API-CONTRACT.md` line 15 states *"Inputs never set generated IDs except selecting existing targets or a preassigned company context."*
- **Impact:**
  1. `POST /companies` cannot be implemented against the accepted `TG-005` `v0.2.0` schema without inventing an unapproved provisioning table/column.
  2. Overloading `Company` guard to mean *"active member of existing enabled company"* on 25 routes and *"no company exists yet"* on `POST /companies` weakens authorization clarity (while `GET /me/companies` on line 72 separately uses `Session` + `ROLE_DENIED`).
- **Recommended Fix:**
  1. Introduce an explicit **`Recruiter`** guard (authenticated enabled `RECRUITER` account) and apply it to `POST /companies` and `GET /me/companies`, reserving **`Company`** strictly for `/companies/{companyId}/...` routes where an enabled company and active membership already exist.
  2. Remove caller-supplied `companyId` from `CompanyCreate` (`{name:text, description:text}`): the server generates `companyId` (UUID) and atomically inserts `company` + `membership` for the authenticated recruiter within `TG-005` schema (preventing self-enrolment into any existing company by design; any recruiter creation limit belongs to `TG-008`/service policy without unmodeled client-supplied IDs).
- **Verification Criteria:**
  `CompanyCreate` requires no undocumented `TG-005` provisioning column, `Recruiter` vs `Company` guards have zero overlapping contradictions, and `PERMISSION-MATRIX.md` line 12 (*no self-enrolment into an existing company*) remains strictly enforced.

---

### `TG6-F-003` — `HIGH`: Missing `SEMANTIC_ONLY` Retrieval Mode (`FR-12`, `MVP-SCOPE`, `TG-032`) and Missing Public Job Filters (`FR-04`, `UC-04`)
- **Evidence:**
  - `docs/api/API-CONTRACT.md` line 164 restricts `Filters.mode` to `HYBRID | KEYWORD_ONLY` (no `SEMANTIC_ONLY`), whereas `docs/product/MVP-SCOPE.md` lines 18 & 47 require *"Three retrieval modes testable on same eligible synthetic corpus"* (*keyword, semantic and hybrid*) and `TG-032` implements standalone semantic retrieval.
  - `docs/api/API-CONTRACT.md` line 79 defines public `GET /jobs` with `Input: PageArgs` only (zero search/filter parameters), while line 110 restricts `GET /search/jobs` to `Self` (`CANDIDATE` only). Yet `docs/requirements/USE-CASES.md` `UC-04` line 77 (Actors: **Visitor and candidate**) requires *"Validate filters and stable page bounds"*, and `docs/requirements/PERMISSION-MATRIX.md` line 14 grants Visitor, Candidate, Recruiter, and Admin access to published listings/job browse.
- **Impact:**
  1. MVP testing (`TG-032`/`TG-036`) cannot exercise semantic-only retrieval through the API contract on the same eligible corpus and filters.
  2. Anonymous visitors, recruiters, and admins cannot filter or keyword-browse published jobs on `GET /jobs` (while keeping `HYBRID` / `SEMANTIC_ONLY` behind authenticated `Self` `GET /search/jobs` remains necessary to prevent public unauthenticated AI/embedding abuse under `BUDGET-POLICY.md`).
- **Recommended Fix:**
  1. Extend `Filters.mode` on `/search/jobs` and `/companies/{companyId}/search/profiles` to `HYBRID | KEYWORD_ONLY | SEMANTIC_ONLY` (default `HYBRID`), and explicitly specify `FR-20` behavior when `SEMANTIC_ONLY` is requested while semantic retrieval is unavailable (e.g., return `200 KEYWORD_FALLBACK` with `degraded: true` and safe `degradedReason`, matching `FR-20` / `AC-20a`, or `503 SEARCH_UNAVAILABLE` if keyword path also fails).
  2. Add non-AI keyword & metadata filters (`query?`, `skills?`, `experienceBand?`, `location?`, `employmentType?`) to public `GET /jobs` (`Page<JobPublic>`, keyword/FTS only, zero embedding/AI calls), and specify `503 SEARCH_UNAVAILABLE` / `TEMPORARILY_UNAVAILABLE` on retrieval failure (`UC-04` line 75).
- **Verification Criteria:**
  All three retrieval modes (`KEYWORD_ONLY`, `SEMANTIC_ONLY`, `HYBRID`) are explicitly callable and documented with `FR-20` fallback semantics; public `GET /jobs` supports validated filtering without exposing any AI/embedding path to anonymous traffic.

---

### `TG6-F-004` — `HIGH`: Administration Moderation Contracts Contradict `TG-005` `account` Schema, Omit `reasonCode` Input, and Return Unusable Minimal Views
- **Evidence:**
  - `docs/api/API-CONTRACT.md` lines 120, 125 & 168 require `expectedRevision` and return `revision` for `PATCH /admin/accounts/{accountId}` and `GET /admin/moderation/accounts`, but accepted `docs/architecture/DATABASE-DESIGN.md` `v0.2.0` line 64 (`account`) has `session_epoch` and **no** `revision` column.
  - Line 168 defines `Control = {enabled:bool, expectedRevision:rev, reason:text}` and `ModerateJob = {expectedRevision:rev, contentRevision:rev, reason:text}` (free-text `reason`), yet defines `Audit = {auditId:uuid, action:text, targetKind:text, reasonCode:text, occurredAt:instant}; omit raw free-text reasons and internal actor IDs` — there is **no `reasonCode` input** to populate `Audit.reasonCode`.
  - Lines 124–129 & 168: `GET /admin/moderation/accounts` and `GET /admin/moderation/companies` return bare `ControlTarget = {targetId, enabled, revision}` (omitting `role` for accounts and fictional `name` for companies); `GET /admin/moderation/jobs` omits `state` filtering; `GET /admin/audit-events` omits `action`/`targetToken`/time filters and omits `correlationId` & `targetToken` from `Audit`; and job `POST .../clearance` & `/suppression` return ambiguous `Moderation.revision` instead of explicit `rowRevision`, `contentRevision`, `clearedContentRevision`, and `state`.
- **Impact:**
  Direct contract-to-schema mismatch on `account.revision` and `Audit.reasonCode`, plus unusable admin moderation/audit lists for `TG-010` Figma screens and `TG-018`/`TG-019` implementation.
- **Recommended Fix:**
  1. For `PATCH /admin/accounts/{accountId}`, bind optimistic concurrency explicitly to `expectedSessionEpoch` (bumping `account.session_epoch` on every admin enable/disable toggle, matching `TG-005` `v0.2.0` line 64 cleanly without schema drift!).
  2. Replace free-text `reason` with a validated closed `reasonCode` enum on `Control` and `ModerateJob` (e.g., `POLICY_VIOLATION`, `SYNTHETIC_CHECK_FAILED`, `CONTENT_REVIEW_CLEARED`, `ADMIN_CLEANUP`, `ACCOUNT_RESTORED`, etc., optionally noting non-logged/redacted operator note handling if retained).
  3. Differentiate `AccountControlView = {accountId, role, enabled, sessionEpoch}` and `CompanyControlView = {companyId, name, enabled, revision}`, add optional `state?:JobState` filter on `GET /admin/moderation/jobs`, return explicit `JobModerationResult = {jobId, state, rowRevision, contentRevision, clearedContentRevision?, auditId}` on clearance/suppression, and include `targetToken` + `correlationId` (plus optional `action`/`targetToken`/`from`/`to` query filters) on `GET /admin/audit-events` (`TG-005` lines 81 & 154).
- **Verification Criteria:**
  Zero undeclared `TG-005` columns required; every `Audit` field traces cleanly to validated request/system inputs; admin moderation payloads provide sufficient non-PII metadata for `TG-010` and `TG-018`/`TG-019`.

---

### `TG6-F-005` — `MEDIUM`: Missing `stage?:Stage` Filter on Application Lists and Missing Audit Fields (`priorStage`, `actorKind`) on `Event`
- **Evidence:**
  - `docs/api/API-CONTRACT.md` line 88 (`GET /companies/{companyId}/applications`) accepts only `PageArgs, jobId?:uuid`, omitting `stage?:Stage`, even though `docs/architecture/DATABASE-DESIGN.md` `v0.2.0` line 151 explicitly builds `(job_id, stage, submitted_at DESC, id DESC)` for stage-filtered recruiter pages.
  - Line 154 defines `Event = {revision:rev, stage:Stage, occurredAt:instant}`, omitting `priorStage` and `actorKind` (`CANDIDATE | RECRUITER`) stored in `TG-005` `stage_event` (line 73).
- **Impact:**
  Recruiter pipeline filtering (`TG-021`/`TG-022`) cannot filter applications by recruitment stage at the API boundary, and application stage history omits prior stage and non-PII actor role context (`FR-06`, `STATE-TRANSITIONS.md`).
- **Recommended Fix:**
  Add optional `stage?:Stage` query filter to `GET /companies/{companyId}/applications` (and `GET /me/applications`), and extend `Event` to `{revision:rev, priorStage:Stage?, stage:Stage, actorKind:CANDIDATE|RECRUITER, occurredAt:instant}` (preserving zero personal attribution on purge).
- **Verification Criteria:**
  `GET /companies/{companyId}/applications` filter parameters align with `TG-005` line 151; `Event` fields match `TG-005` `stage_event` without adding PII.

---

### `TG6-F-006` — `MEDIUM`: Unpaired `If-Match` Without `ETag` on `DELETE /profile/facts/{factId}`, Ambiguous Non-Skill `CONFIRMED_MISSING`, and Missing-Profile / Revoked-Upload Error Codes
- **Evidence:**
  - `docs/api/API-CONTRACT.md` lines 59 & 144 require `If-Match` (quoted decimal profile revision) ONLY on `DELETE /profile/facts/{factId}` and return `204` empty body, while `ETag` is never returned anywhere in the contract (meaning sequential deletes cannot discover the incremented revision without an extra `GET /profile`).
  - Line 144 states *"Only a manual owner assertion can set CONFIRMED_MISSING for a skill"*, leaving unstated that `ACCEPT_FROM_CV` is also barred from asserting `CONFIRMED_MISSING` for non-skill facts (`EDUCATION`, `EXPERIENCE`, etc.; `TG-005` line 67: *"Only the owner may assert absence. Never derive absence from a parser omission"*).
  - Line 100 (`POST /resumes`) omits `INVALID_STATE` (or explicit code) for replaying an `Idempotency-Key` belonging to a revoked resume (`line 158: Revocation denies old status or replay`).
  - Profile-dependent `Self` routes (`POST /jobs/{jobId}/applications`, `POST /resumes`, `PUT /saved-jobs/{jobId}`, `GET /recommendations/jobs`, `GET /me/applications`) do not state the exact status/error code when an authenticated `CANDIDATE` has no live profile yet (or deleted their profile), whereas `POST /profile`, `GET /cleanups*`, and post-purge `DELETE /profile` / `DELETE /resumes/{resumeId}` must succeed without a live profile.
- **Impact:**
  Client/server contract ambiguity on sequential fact deletes, pre-profile candidate flows (`TG-010` onboarding), revoked upload retries, and non-skill absence rules.
- **Recommended Fix:**
  1. Either emit `ETag: "<revision>"` consistently on `Profile` / `FactResult` / `DELETE /profile/facts/{factId}` OR return `200 {revision:rev}` on `DELETE /profile/facts/{factId}` (and consistently document `If-Match` / `ETag` usage).
  2. State unambiguously that `CONFIRMED_MISSING` is allowed **only** for `MANUAL` (or explicit owner assertion) across **all** `factType`s and is always rejected (`422 INVALID_VALUE`) for `ACCEPT_FROM_CV`.
  3. Specify the exact error code on `POST /resumes` when replaying a revoked `requestKey` (`409 INVALID_STATE` or `404 NOT_FOUND`) and split/clarify account-level `Candidate` routes (no live profile required: `POST /profile`, `GET /cleanups*`, post-purge `DELETE` replay) vs live-profile `Self` routes (returning `409 INVALID_STATE` or `404 NOT_FOUND` consistently when no live profile exists).
- **Verification Criteria:**
  Sequential fact deletion returns authoritative revision; `CONFIRMED_MISSING` is rejected on `ACCEPT_FROM_CV` for all `factType`s; candidate-without-profile and revoked-upload-replay errors are explicitly listed in the endpoint catalog.

---

### `TG6-F-007` — `LOW`: Payload Completeness & Missing `Explanation` JSON Example
- **Evidence:**
  - `Resume` (`line 160`) omits `uploadedAt:instant` and `byteSize:int` (needed for candidate upload list UX and chronological ordering).
  - `Suggestion` (`line 162`) requires non-null `taxonomyVersion` and `ambiguityStatus` even on non-skill `factType`s (`EXPERIENCE`, `EDUCATION`, `PROJECT`, `CERTIFICATE`, `LANGUAGE`).
  - `CostEntry` (`line 170`) omits `kind` (`AI_EXTRACTION | AI_EMBEDDING | NON_AI_IMPORT`), `envelopeId:uuid?`, and `occurredAt:instant` needed for admin usage summaries and pagination.
  - `## Synthetic wire examples` (`lines 174–349`) omits a validated JSON example for `GET /recommendations/jobs/{jobId}/explanation` demonstrating `AVAILABLE` vs `UNKNOWN` (`score: null`, no `hiringProbability`) and `SUPPORTED` / `CONFIRMED_MISSING` / `UNKNOWN` skill gaps (`FR-14`/`FR-15`).
- **Impact:**
  Minor UX/frontend alignment gaps when designing `TG-010` screens and `TG-023`/`TG-027`/`TG-029`/`TG-035` DTOs.
- **Recommended Fix:**
  Add `uploadedAt`/`byteSize` to `Resume`, make `Suggestion.taxonomyVersion` and `ambiguityStatus` nullable for non-skill facts, add `kind`/`envelopeId?`/`occurredAt` to `CostEntry`, and add one validated `Explanation` JSON example to `## Synthetic wire examples` (ensuring `json.loads` passes).
- **Verification Criteria:**
  Updated payloads and new `Explanation` JSON block pass static Python + `json.loads` validation cleanly.

---

## 4. Reviewer Sign-off & Next Action
- **Round 1 Verdict:** **`CHANGES_REQUESTED`** (`docs/api/API-CONTRACT.md` `v0.1.0` is **not** recommended for Product Owner acceptance until `TG6-F-001`–`TG6-F-006` are resolved and `TG6-F-007` is addressed in `v0.2.0`).
- **Next Step:** Codex inspects `TG6-F-001`–`TG6-F-007` against `docs/api/API-CONTRACT.md` (`v0.1.0`) and `docs/architecture/DATABASE-DESIGN.md` (`v0.2.0`), updates `docs/api/API-CONTRACT.md` to `v0.2.0`, re-runs static/JSON checks, updates `IMPLEMENTATION-REPORT.md` and `WORKFLOW-STATUS.md` to `READY_FOR_REVIEW`, and hands off for Round 2 independent verification.

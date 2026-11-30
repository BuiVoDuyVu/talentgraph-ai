# REVIEW-REPORT — TG-005: Database Design & ERD

- **Task ID:** `TG-005`
- **Current Reviewed Artifact:** `docs/architecture/DATABASE-DESIGN.md` (`v0.2.0`, dated `2026-11-29`, SHA-256 `915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378`, marked `IN_REVIEW` on `docs/TASK-BOARD.md` / `READY_FOR_REVIEW` on `docs/coordination/WORKFLOW-STATUS.md`)
- **Implementation Handoff Inspected:** `docs/coordination/tasks/TG-005/IMPLEMENTATION-REPORT.md`
- **Review Reference Brief:** `docs/coordination/tasks/TG-005/TASK-BRIEF.md` (`v1.0.0`, approved by Product Owner)
- **Owner Policy Confirmations Applied:** `D1` (read-only minimized application history frozen on profile deletion) and `D2` (explicit independent storage choice separating `EXTRACTION_ACCEPTED` vs `OWNER_AUTHORED`)
- **Reviewer:** Antigravity (Gemini 4 Hydrogen Extra) — Technical Lead & Independent Reviewer
- **Latest Review Cycle:** Round 2 (Re-review of `v0.2.0` against `TASK-BRIEF.md` `v1.0.0`, `D1`/`D2`, and Round 1 findings `TG5-F-001`–`TG5-F-008`)
- **Current Review Verdict:** **`REVIEW_PASS`** *(Ready for Product Owner final acceptance — `AWAITING_OWNER_ACCEPTANCE`; runtime PostgreSQL checks remain `NOT_VERIFIED` for `TG-014`+ as expected in Phase 1)*

---

## Round 2 Independent Verification (`v0.2.0`)

### 1. Observed State, Integrity & Script Reproduction
- **SHA-256 Verification (`PASS`):** `Get-FileHash "F:\talentgraph-ai\docs\architecture\DATABASE-DESIGN.md" -Algorithm SHA256` returned `915AC48220183D6F56D9CEAEB5185FE4EC877C1317F82A062E149C2A9C59F378`, matching `IMPLEMENTATION-REPORT.md` line 5 verbatim.
- **Static & Reference-Model Reproduction (`PASS`):** Independently executed the Python verification script from `IMPLEMENTATION-REPORT.md` lines 29–139 against local `docs/architecture/DATABASE-DESIGN.md` (`v0.2.0`) and `docs/architecture/SYSTEM-ARCHITECTURE.md` under `Python 3.13.7`:
  - `21` entities across `3` Mermaid ERD views (`12 + 11 + 3 = 26` FK edges + `audit_event` standalone block), `20` MVP FRs mapped to `7` module owners matching `SYSTEM-ARCHITECTURE.md`, all local Markdown links/anchors resolved, and canonical lock ordering verified across domain and ledger sequences.
  - Permutations and reference state checks passed for application/closure, worker claim/expiry/deletion, `stage_event` replay-first handling, `D1`/`D2` provenance & freeze, `cleanup` owner/target receipt lookup, `0.70 + 0.70` vs `1.00` concurrent budget reservation/timeout/duplicate settlement/overage freeze, synchronous FTS vs stale vector gating, and `ROUND_CEILING` micro-USD rounding.
- **Scope & Repository Boundaries (`PASS`):** `Test-Path ".git"` returned `False`; zero source files, Flyway migrations, or infrastructure installs created; `BUDGET-TRACKER.md` records `USD 0` incremental spend (`USD 10` remaining; account billing `NOT_VERIFIED`); `ACCEPTANCE-LOG.md` remains at `4/58` accepted (`TG-005` `v0.2.0` marked `IN_REVIEW`, not self-accepted).
- **Runtime Database Checks (`NOT_VERIFIED`):** Two-connection PostgreSQL lock waits, deadlock absence, `SKIP LOCKED` execution, `tsvector`/`pgvector` query plans (`EXPLAIN (ANALYZE, BUFFERS)`), and backup re-revocation are **NOT_VERIFIED** (deferred to `TG-014`–`TG-054`).

---

### 2. Disposition Verification for All 8 Round 1 Findings (`TG5-F-001` – `TG5-F-008`)

| Finding | Severity | Round 2 Status | Verified Evidence in `DATABASE-DESIGN.md` (`v0.2.0`) |
|---|---|---|---|
| `TG5-F-001` | `HIGH` | **VERIFIED_FIXED** | `profile.id` is now a fresh UUID per creation (`line 66`, optional dotted `account_id` edge on `line 16`). `cleanup` (`lines 38–40`, `78`, `124–132`) carries optional `owner_account_id → account`, immutable non-FK `target_id`, `target_scope`, partial unique active target keys, `generation`/`lease_until`/`next_attempt_at`, and explicit drain/adopt/detach ordering for overlapping `RESUME` and `PROFILE` deletions. |
| `TG5-F-002` | `HIGH` | **VERIFIED_FIXED** | `profile_fact` (`lines 67`, `116`, `118`) defines `fact_type`, `canonical_skill_id`, `taxonomy_version`, `assertion_status` (`SUPPORTED` vs `CONFIRMED_MISSING`; omitted = `UNKNOWN`), unique `(profile_id, canonical_skill_id, taxonomy_version)` for mapped skills preventing `SUPPORTED` + `CONFIRMED_MISSING` contradiction, and owner-only absence assertions. `job` (`line 70`) adds a validated structured requirements array bound to `content_revision`. |
| `TG5-F-003` | `HIGH` | **VERIFIED_FIXED** | `search_document` (`lines 79`, `120`, `153`) updates synchronously in the source transaction (including `authorized_text`, `tsvector`, `content_hash`, `source_revision`, `canonical_skill_ids`, `experience_band`, `location`, `employment_type`), splits partial GIN indexes (`job_id IS NOT NULL` vs `profile_id IS NOT NULL`), enforces live eligibility joins, and leaves `embedding` async gated by `embedding.content_hash = search_document.content_hash` and active model/dimension (`FR-20` safe). |
| `TG5-F-004` | `HIGH` | **VERIFIED_FIXED** | `cost_entry` (`line 84`) adds `provider` and enforces `UNIQUE (provider, billing_ref) WHERE billing_ref IS NOT NULL` with `provider` required whenever `billing_ref` is present. Lines `60` & `134–144` specify `NUMERIC(14, 6)` USD with ceiling rounding, formal transitions (`START → HELD|SETTLED`, `HELD → RELEASED|DISPATCHING`, `DISPATCHING → UNCERTAIN|SETTLED`, `UNCERTAIN → SETTLED|RELEASED`), terminal `SETTLED`/`RELEASED`, active envelope ceiling sum `<= cap_usd`, and overage gate freeze. |
| `TG5-F-005` | `MEDIUM` | **VERIFIED_FIXED** | `job` dictionary (`line 70`) adds `published_at`, `closed_at` and presence `CHECK`s. Access paths (`line 151`, `154`) specify `(job_id, stage, submitted_at DESC, id DESC)`, `(profile_id, submitted_at DESC, id DESC)`, and enumerate all secondary FK purge/join indexes (`membership(account_id)`, `session(account_id)`, `shortlist(profile_id)`, `saved_job(job_id)`, `profile_fact(profile_id)`, `profile_fact(extraction_id)`, `cleanup(profile_id)`, `cleanup(resume_id)`, `cleanup(owner_account_id, target_scope, target_id)`). |
| `TG5-F-006` | `MEDIUM` | **VERIFIED_FIXED** | `Two manual stage decisions` (`line 95`) explicitly specifies looking up `(application_id, command_id)` **first** under the `application` lock before comparing current revision, returning authorized exact replays even after subsequent transitions. `stage_event` (`line 73`) specifies `prior_revision`, `prior_stage`, `target_stage`, `command_id`, `actor_kind`, `redacted_actor_ref` with no personal account FK. |
| `TG5-F-007` | `MEDIUM` | **VERIFIED_FIXED** | `Line 90` establishes a complete 18-entity domain lock order (`account → ... → audit_event`) and separate 3-entity ledger order (`project_budget → budget_envelope → cost_entry`), differentiates `FOR SHARE` / `FOR UPDATE` / `FOR KEY SHARE`, adds transaction-scoped advisory locks for staging locators (`line 97`), mandates `clock_timestamp()` (`lines 90, 97, 98, 107, 152`) over transaction-start `now()`, and explicitly justifies the `profile_fact` cross-owner lock-and-join trade-off (`line 103`). |
| `TG5-F-008` | `LOW` | **VERIFIED_FIXED** | Added `cleanup` transition table (`lines 124–130`), unconstrained `vector` + `vector_dims(vec) = dimensions` + non-finite/zero-norm rejection (`lines 80, 120`), `project_budget.id` `SMALLINT` singleton = `1` exception (`line 60`), and external **out-of-snapshot revocation log** handoff to `TG-008`/`TG-054` (`lines 159, 199`). |

---

### 3. Policy Decisions D1/D2 & `TASK-BRIEF.md` `v1.0.0` Acceptance Gate Check

- **Policy Decision D1 (`lines 72, 95, 114, 159`):** Verified. Profile deletion freezes new stage transitions immediately at revocation (`profile.revoked_at` locked against stage writers), purges `profile_id = NULL` and personal attribution/digests, and retains minimized read-only application history at its last committed stage while opt-out preserves active company stage processing.
- **Policy Decision D2 (`lines 67, 116, 159`):** Verified. Ordinary CV acceptance (`EXTRACTION_ACCEPTED`) retains `extraction_id` + `evidence_path` and purges with source CV deletion; explicit independent save or manual entry (`OWNER_AUTHORED`) strips `extraction_id`, `evidence_path`, quoted source, and offsets, surviving single-CV deletion and purging only on full profile deletion.
- **`TASK-BRIEF.md` `v1.0.0` Acceptance Criteria (1–8):**
  1. Entity/ERD/Module/FR traceability: **PASS** (`21` entities, `26` FK edges, `7` modules, `FR-01`–`FR-20`).
  2. Concurrency/locking/clock semantics across all 8 critical flows: **PASS**.
  3. `cleanup` post-purge lookup & overlapping deletion safety: **PASS**.
  4. `FR-14`/`FR-15` `SUPPORTED` / `CONFIRMED_MISSING` / `UNKNOWN` + `D2`: **PASS**.
  5. `search_document` sync FTS + live eligibility + async `embedding` + `FR-20`: **PASS**.
  6. `cost_entry` state table, `(provider, billing_ref)`, `NUMERIC(14, 6)` + upward rounding: **PASS**.
  7. Round 1 findings (`TG5-F-001`–`TG5-F-008`) resolved: **PASS** (`0` open `CRITICAL`/`HIGH`/`MEDIUM`/`LOW` defects).
  8. Incremental cost `USD 0` & no fabricated runtime claims: **PASS** (`NOT_VERIFIED` runtime items cleanly tabled in `lines 188–199`).
- **Knowledge Transfer (`IMPLEMENTATION-REPORT.md` & `INTERVIEW-HANDBOOK.md`):** Verified (`lines 3–11` of `INTERVIEW-HANDBOOK.md` accurately explain D1/D2, `cleanup` post-purge keys & out-of-snapshot revocation log, sync FTS vs async vectors/HNSW trade-off, and `clock_timestamp()`/`command_id`/ledger mechanics in Vietnamese with English terms, distinguishing design from unmeasured runtime).

---

### 4. Non-Blocking Implementation Reminders for Downstream Tasks (Advisory Only)
No revisions to `DATABASE-DESIGN.md` `v0.2.0` are required. Carry these concrete checks into implementation:
1. **`TG-021` / `TG-014` (`D1` Stage Freeze vs `profile` Lock Order):** When rejecting stage transitions on a revoked/purged profile (`line 95`), either lock `profile` (`FOR SHARE`) *before* `application` (`FOR UPDATE`) in canonical order, or persist a `subject_revoked` boolean directly on `application` during `UC-14` revocation so stage writes need not acquire a lock on `profile` after `application`.
2. **`TG-014` / `TG-030` / `TG-047` (Index Coverage):** Benchmark whether unfiltered recruiter application lists also need `(job_id, submitted_at DESC, id DESC)` alongside `(job_id, stage, submitted_at DESC, id DESC)`, and verify concrete indexes for `search_document` filter attributes (`canonical_skill_ids`, `location`, `employment_type`, `experience_band`).

---

### 5. Round 2 Verdict & Next Step
- **Round 2 Verdict:** **`REVIEW_PASS`** (`DATABASE-DESIGN.md` `v0.2.0`, SHA-256 `915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378`).
- **Next Workflow State:** `AWAITING_OWNER_ACCEPTANCE` — submit `DATABASE-DESIGN.md` `v0.2.0` to Product Owner **Bùi Võ Duy Vũ** for final `TG-005` acceptance before planning `TG-006` (API Contract).

---

---

## Round 1 Audit Archive (`v0.1.0` — Historical Record Preserved)

- **Archived Reviewed Artifact:** `docs/architecture/DATABASE-DESIGN.md` (`v0.1.0`, dated `2026-11-29`, SHA-256 `8dd5ee63949604a32951eb8b0d3f2368cf84717f7511d02cc1ce3d788a27009d`, marked `IN_REVIEW` on `docs/TASK-BOARD.md`)
- **Archived Review Cycle:** Round 1 (Independent Audit of `v0.1.0` Baseline Submission)
- **Archived Round 1 Verdict:** `CHANGES_REQUESTED` *(all 8 findings below verified resolved in Round 2 against `v0.2.0`)*

---

## 1. Workspace State & Verification Scope

### Observed Workspace State
- `TG-001` (`v0.3.0`, historical `v0.2.0`), `TG-002` (`v0.2.0`), `TG-003` (`v0.1.1`), and `TG-004` (`v0.1.0`) are **ACCEPTED** (`4/58` tasks, `4/10` Phase 1).
- `docs/architecture/DATABASE-DESIGN.md` (`v0.1.0`, SHA-256 `8DD5EE63949604A32951EB8B0D3F2368CF84717F7511D02CC1CE3D788A27009D` verified locally via `Get-FileHash`) already exists and is marked `IN_REVIEW` across `docs/TASK-BOARD.md`, `docs/PROJECT-CONTEXT.md`, `docs/CHANGE-LOG.md`, and `docs/product/ACCEPTANCE-LOG.md` under the earlier unversioned summary brief on `docs/TASK-BOARD.md`.
- Codex established `docs/coordination/PROTOCOL.md`, `docs/coordination/WORKFLOW-STATUS.md`, and `docs/coordination/tasks/TG-005/IMPLEMENTATION-REPORT.md`, and reconciled `AGENTS.md`, `docs/DECISION-LOG.md`, `docs/product/PRODUCT-ROADMAP.md`, and `docs/CHANGE-LOG.md` for the two-agent workflow (`Antigravity` + `Codex`).
- No source code, `.git` repository, Flyway migrations, or PostgreSQL instance exist in `F:\talentgraph-ai` (deferred to `TG-011`–`TG-014`).

### Verification Status Matrix
| Check Category | Status | Evidence / Notes |
|---|---|---|
| Baseline traceability (`FR-01`–`FR-20`, 7 modules) | **VERIFIED** | 21 dictionary entities, 25 ERD edges, and all 20 MVP FRs traced directly in `DATABASE-DESIGN.md` against `SYSTEM-ARCHITECTURE.md` and `REQUIREMENTS-TRACEABILITY.md`. |
| ERD-to-Dictionary structural consistency | **PARTIAL / DEFECTS FOUND** | Edge counts (12 + 10 + 3 = 25) and primary keys match, but `job.published_at` is omitted from the dictionary (line 69 vs 116) and `cleanup` / `cost_entry` / `profile_fact` lack columns required by stated invariants. |
| Concurrency, locking, privacy & budget logic audit | **CHANGES_REQUESTED** | Strong baseline architecture, but 4 `HIGH`, 3 `MEDIUM`, and 1 `LOW` defects/gaps found (detailed below). |
| PostgreSQL DDL, constraints, two-connection concurrency tests, `EXPLAIN (ANALYZE, BUFFERS)` | **NOT_VERIFIED** | Out of scope for Phase 1 design (`TG-014`+ required for runtime verification). |
| Codex static Python scripts mentioned in `CHANGE-LOG.md` | **NOT_VERIFIED** | Referenced in `docs/CHANGE-LOG.md` line 5, but script source and raw execution output are not stored in the workspace. |

---

## 2. Strengths of Submitted `DATABASE-DESIGN.md` (`v0.1.0`)
1. **Clear Modular Monolith Ownership:** Each of the 21 entities maps cleanly to exactly one write owner across the 7 `TG-004` modules (`Identity`: 2, `Profiles`: 3, `Recruitment`: 7, `Resumes`: 3, `Discovery`: 2, `Administration`: 1, `AI Usage`: 3).
2. **Sound Concurrency Fundamentals:** Distinguishes single-row checks, unique keys, optimistic revisions, and cross-row lock boundaries; explicitly requires `job` serialization between application insert and listing closure; protects `application` against re-matching purged rows; uses `SKIP LOCKED` + generation fencing for workers.
3. **Strong Privacy & Budget Philosophy:** Keeps document bytes in private object storage; forbids cross-owner upload deduplication by digest alone; isolates extracted suggestions from owner-confirmed facts; prohibits navigable FKs from `audit_event` to personal data; serializes AI budget reservations on `project_budget` -> `budget_envelope` and handles overages/timeouts conservatively.

---

## 3. Independent Review Findings

### `TG5-F-001` — `HIGH`: `cleanup` Receipt Loses Owner and Target Identity After Physical Profile/Resume Purge
- **Evidence:**
  - `docs/architecture/DATABASE-DESIGN.md` lines 38–39 (`profile |o..o{ cleanup : "profile_id"`, `resume |o..o{ cleanup : "resume_id"`), line 77 (`cleanup` dictionary row), line 85 (*"An active cleanup retains its target identity and locator until confirmed steps allow detachment. Profile-wide cleanup owns the deletion of the profile anchor."*), and line 109 (*"Detach completed cleanup references after confirming physical deletion. Keep only minimized receipt identity for its approved lifetime."*).
  - `docs/requirements/USE-CASES.md` `UC-14` lines 264 & 268 (*"Repeated requests return the same cleanup status... Owner requests deletion. Cleanup service can purge only the affected scope. Admin sees redacted progress."*).
- **Impact:**
  Once `profile` (and its `resume` rows) are physically deleted, `cleanup.profile_id` and `cleanup.resume_id` must be detached (`NULL`). Because `cleanup` has no `account_id` (or `owner_account_id`) and no non-FK `target_id` / `target_scope` column, a completed cleanup receipt becomes completely unlinked from the account owner, unqueryable by deleted target ID for idempotent `DELETE` / status checks, and unable to cleanly coordinate overlapping `RESUME` and `PROFILE` cleanups when the `RESUME` cleanup FK still points to `resume`.
- **Recommended Fix:**
  1. Add `owner_account_id` (FK to `account(id)`, cleared only when `account` itself is purged) and immutable non-FK `target_id` (opaque UUID of the deleted profile/resume) plus `target_scope` (`PROFILE` | `RESUME`) on `cleanup`.
  2. Define partial unique keys for active cleanups (`WHERE state <> 'COMPLETED'`) vs historical completed receipts, and specify how initiating a `PROFILE` cleanup supersedes or drains an active `RESUME` cleanup under the `account`/`profile` lock so `DELETE FROM resume` is not blocked by a residual FK.
- **Verification Criteria:**
  Walkthrough proves an owner can call `GET /cleanups` (or retry `DELETE`) after physical `profile` and `resume` rows are purged, and an active `RESUME` cleanup cannot deadlock or block a subsequent `PROFILE` purge.

---

### `TG5-F-002` — `HIGH`: Missing Persistence Model for `CONFIRMED_MISSING` vs `UNKNOWN` Skill Gaps (`FR-15`) and Structured Job Requirements (`FR-14`)
- **Evidence:**
  - `docs/requirements/SRS.md` line 31 (`FR-15`): *"Distinguish confirmed missing skill, evidence unknown, and supported skill."*
  - `docs/requirements/BUSINESS-RULES.md` lines 189 & 201 (`TG3-BR-11`): *"A gap requires evidence of absence. Missing evidence yields unknown... An unmentioned skill appears as unknown. A confirmed gap can receive guidance without an invented credential or score of zero for unknown evidence."*
  - `docs/architecture/DATABASE-DESIGN.md` lines 65–66 (`profile`, `profile_fact`) and line 69 (`job`).
- **Impact:**
  `profile_fact` only describes *"Typed professional fact, original wording, normalized value, provenance kind and evidence path"* with no assertion polarity (`PRESENT` vs `CONFIRMED_ABSENT`) or `taxonomy_version`, and `job` only lists unmodeled text fields (`title, description, requirements`). Without persisting explicit owner-confirmed absence and structured requirement criteria (skills/experience/education/other), `Discovery` (`TG-034`, `TG-035`, `TG-036`) cannot deterministically separate `confirmed missing` from `unknown` nor compute the 45%/30%/20%/5% candidate fit breakdown reproducibly.
- **Recommended Fix:**
  1. Add `fact_type` (`SKILL`, `EXPERIENCE`, `EDUCATION`, `PROJECT`, `CERTIFICATE`, `LANGUAGE`), `assertion_status` (`PRESENT`, `CONFIRMED_ABSENT`), `taxonomy_version` (nullable), and structured typed fields/bounded attributes to `profile_fact` with a `CHECK` constraint ensuring `CONFIRMED_ABSENT` can only be `OWNER_AUTHORED` (never directly emitted as a confirmed fact by AI extraction).
  2. Specify structured requirement storage on `job` (normalized child requirement table or schema-validated structured requirements tied to `job.content_revision` alongside `requirements` text).
- **Verification Criteria:**
  Trace `AC-14a`, `AC-14b`, `AC-15a`, and `AC-15b` directly to `profile_fact` and `job` columns showing distinct storage/evaluation of `SUPPORTED`, `CONFIRMED_MISSING`, and `UNKNOWN`.

---

### `TG5-F-003` — `HIGH`: `search_document` Synchronization vs Async Rebuild Breaks FTS Fallback (`FR-12`, `FR-20`) and Lacks Filter Predicates
- **Evidence:**
  - `docs/architecture/DATABASE-DESIGN.md` line 78 (`search_document`): *"Store authorized search text, source revision, content hash, tsvector and projection version... Derived data. Recheck eligibility and current source revision on reads. Replace or purge affected projections."*
  - `docs/architecture/DATABASE-DESIGN.md` line 124: *"Recompute affected profile projections and invalidate their old revision synchronously on revocation."*
  - `docs/architecture/DATABASE-DESIGN.md` line 143: *"search_document, embedding joined to live job or profile eligibility."*
- **Impact:**
  1. If `search_document` rebuild is asynchronous on normal edits/publications while reads require `search_document.source_revision = profile.revision` (or `job.content_revision`), then every profile edit or job edit/republication leaves the record invisible to **keyword search (`FR-04`, `FR-12`, `FR-20`)** until an async worker runs — even though `FR-20` requires keyword search to remain available when the async AI/embedding pipeline is down!
  2. `search_document` does not specify where filterable `FR-12` attributes (canonical skills, experience level/band, location, employment type, company) are stored or indexed to share a common eligible corpus across FTS and vector queries.
- **Recommended Fix:**
  1. Specify **synchronous** `search_document` upsert/delete (for `authorized_text`, `tsvector`, `content_hash`, `source_revision`, and filterable attributes) inside the `profile`/`profile_fact` update, opt-in/opt-out, and `job` publish/suppress/close transactions, while keeping `embedding` asynchronous and gating vector eligibility via `embedding.content_hash = search_document.content_hash AND embedding.model_version = :activeModel`.
  2. Define the filterable columns/arrays on `search_document` (or live joined indexed columns on `job`/`profile`) and note partial GIN indexes separating `job` (`WHERE job_id IS NOT NULL`) and `profile` (`WHERE profile_id IS NOT NULL`) posting lists.
- **Verification Criteria:**
  Walkthrough confirms an edited opted-in profile or newly published job is immediately searchable via FTS (`FR-20`) with zero stale embeddings returned before async vector rebuild completes.

---

### `TG5-F-004` — `HIGH`: `cost_entry` State Machine, `(provider, billing_ref)` Column, and Micro-USD Precision Are Underspecified (`FR-19`, `TG3-BR-15`)
- **Evidence:**
  - `docs/architecture/DATABASE-DESIGN.md` line 59 (*"Select precision and rounding fixtures before TG-014"*), line 83 (`cost_entry` dictionary: omits `provider` / `provider_account`), lines 100 & 107 (mentions `HELD`, `DISPATCHING`, `UNCERTAIN`, `SETTLED`, `RELEASED`, and *"One billing reference cannot settle multiple attempts for the same provider account"*), and line 120 (*"unique confirmed billing item identity within provider account when supplied"*).
- **Impact:**
  1. Without a `provider` (or `provider_account_ref`) column on `cost_entry`, the stated unique constraint `UNIQUE (provider, billing_ref) WHERE billing_ref IS NOT NULL` cannot be implemented as written.
  2. Without an explicit state transition table for `cost_entry`, it is unclear when `HELD` may safely move to `RELEASED` (only confirmed non-dispatch *before* committing `DISPATCHING`) vs `DISPATCHING -> UNCERTAIN` (on crash/timeout during HTTP call) vs `UNCERTAIN -> SETTLED | RELEASED` (only upon external billing reconciliation), risking either leaked permanent holds on pre-network cancellations or unsafe hold release after ambiguous timeouts.
  3. Deferring currency precision entirely to `TG-014` risks choosing coarse decimal precision (e.g., 2–4 decimals) that underflows small per-token/embedding charges (`~$0.00002`).
- **Recommended Fix:**
  1. Add `provider` (or `provider_account_ref`) and `operation_key` format guidance to `cost_entry` with `UNIQUE (provider, billing_ref) WHERE billing_ref IS NOT NULL`.
  2. Add a formal `cost_entry` state transition table (`START -> HELD | SETTLED`, `HELD -> DISPATCHING | RELEASED`, `DISPATCHING -> SETTLED | UNCERTAIN`, `UNCERTAIN -> SETTLED | RELEASED`) with explicit commit points and overage gate-freeze rules (`project_budget.execution_gate_enabled = FALSE`).
  3. Specify recommended micro-USD scale (`NUMERIC(14, 6)` or `NUMERIC(12, 6)`), upward rounding on reservations, and exact `SUM(budget_envelope.authorized_ceiling) <= project_budget.cap_usd` handling (excluding unallocated reserve).
- **Verification Criteria:**
  All 4 `AC-19a`–`AC-19d` cases and crash-before-dispatch vs crash-during-dispatch map unambiguously to `cost_entry` state transitions and column checks.

---

### `TG5-F-005` — `MEDIUM`: Dictionary/Index Alignment Gaps (`job.published_at`, `job.closed_at`, `application` Keyset Index, Secondary FK Purge Indexes)
- **Evidence:**
  - `docs/architecture/DATABASE-DESIGN.md` line 69 (`job` dictionary) omits `published_at` and `closed_at`, yet line 116 specifies *"Partial B-tree on publication time and stable job ID for PUBLISHED rows (store published_at when publishing)."*
  - Line 116 specifies *"Index application by job/stage/id"* (sorting by random UUID `id` rather than `submitted_at` for recruiter dashboards).
  - Line 119 states generically *"Index referencing FKs used for purge or join when not covered by a key prefix"* without listing concrete purge indexes (`shortlist(profile_id)`, `saved_job(job_id)`, `membership(account_id)`, `session(account_id)`, `profile_fact(extraction_id)`, `cleanup(profile_id)`, `cleanup(resume_id)`).
- **Impact:**
  Dictionary-to-index mismatch; sub-optimal sort plans on recruiter application lists ordered by submission time; risk of omitted FK indexes causing sequential scans/table locks during `profile` or `resume` purge.
- **Recommended Fix:**
  Add `published_at` and `closed_at` to `job` dictionary (with `CHECK (state <> 'PUBLISHED' OR published_at IS NOT NULL)`), update recruiter application index design to include `submitted_at` (`(job_id, stage, submitted_at DESC, id DESC)` or `(job_id, submitted_at DESC, id DESC)`), and explicitly enumerate the required secondary FK purge/join indexes.
- **Verification Criteria:**
  Every column named in Access Paths appears in the Entity Dictionary, and every purge FK has a listed index prefix.

---

### `TG5-F-006` — `MEDIUM`: `stage_event` Replay-First Check Order and Post-Deletion `application` Policy Ambiguity
- **Evidence:**
  - `docs/architecture/DATABASE-DESIGN.md` line 94 (*"Two manual stage decisions"*), line 71 (`application` lifecycle), line 72 (`stage_event` redacted actor), and `docs/requirements/PERMISSION-MATRIX.md` line 18.
- **Impact:**
  1. If a recruiter's stage update (`command_id = C1`, `expected_revision = 1`) commits (`revision` becomes `2`), and a lost-response retry arrives (or after a second transition moves `revision` to `3`), checking `application.revision == expected_revision` *before* looking up `(application_id, command_id)` in `stage_event` would wrongly return `409 Conflict` instead of the idempotent replay!
  2. `application` lifecycle (line 71) leaves ambiguous whether a candidate-deleted/purged `application` (`profile_id IS NULL`) remains mutable by recruiters or becomes read-only minimized history; `stage_event` should also explicitly state `actor_kind` + `redacted_actor_ref` (no raw `account_id` FK) so candidate `SUBMITTED` events carry no personal attribution after purge.
- **Recommended Fix:**
  Explicitly document: under `application` row lock, look up `(application_id, command_id)` in `stage_event` **first**; verify matching intended transition (`target_stage` / `prior_revision`) before returning the idempotent outcome; only if `command_id` is new, enforce `application.revision == expected_revision`. Document PO Policy Decision D1 on post-deletion `application` mutability and specify `stage_event` non-PII actor columns.
- **Verification Criteria:**
  Concurrency walkthrough explicitly exercises a lost-response replay after revision advance and verifies zero personal FKs on `stage_event`.

---

### `TG5-F-007` — `MEDIUM`: Cross-Owner `profile_fact` Integrity, `clock_timestamp()` Precision, and Complete Lock Hierarchy
- **Evidence:**
  - `docs/architecture/DATABASE-DESIGN.md` line 66 & line 108 (`profile_fact` uses independent `profile_id` and `extraction_id` FKs), line 106 (*"Use the database clock at the guarded update, not a timestamp captured at transaction start"*), and line 89 (`account, company, membership, profile, job, application, resume, processing job`).
- **Impact:**
  1. Relying solely on application locks/validation for `profile_fact(profile_id, extraction_id)` allows a buggy code path to link Profile A's fact to Profile B's extraction unless a composite FK enforces ownership at the DB level.
  2. In PostgreSQL, `now()` and `CURRENT_TIMESTAMP` return **transaction start time**, NOT instantaneous statement/lock-acquisition time; failing to name `clock_timestamp()` explicitly risks implementing lease expiry checks (`lease_until > now()`) that falsely accept expired workers delayed waiting on locks!
  3. Lock order in line 89 omits `shortlist`, `saved_job`, `profile_fact`, `cleanup`, `search_document`, and omits specifying `FOR KEY SHARE` / `FOR SHARE` vs `FOR UPDATE` on authority parents (`account`, `company`, `membership`, `profile`), creating potential lock contention or deadlock ambiguity (e.g., ensuring `application` stage updates never lock `profile` after `application`, and `application` submission checks/locks `company` before `profile` if locking `company`).
- **Recommended Fix:**
  Either add `profile_id` to `processing_job`/`extraction` with a composite FK from `profile_fact` (recommended defense-in-depth) or explicitly justify the trade-off; mandate `clock_timestamp()` for all lease/expiry guards; and complete the canonical lock hierarchy across all concurrent entity paths with explicit lock strength (`FOR KEY SHARE` vs `FOR SHARE` vs `FOR UPDATE`).
- **Verification Criteria:**
  No cyclic lock edge exists across any pair of concurrent transactions in the expanded lock matrix; `clock_timestamp()` is explicitly mandated for lease/session checks.

---

### `TG5-F-008` — `LOW`: Missing `cleanup` State Vocabulary, `pgvector` Zero-Norm / Dimension Guard, `project_budget` PK Type Consistency, and Backup Re-Revocation Handoff
- **Evidence:**
  - `docs/architecture/DATABASE-DESIGN.md` line 59 (`id` UUID rule) vs line 81 (`project_budget` singleton check); line 77 (`cleanup` states); line 79 (`embedding` validation); line 124 (*"Reapply revocations before restored data becomes readable"*).
- **Impact:**
  1. `cleanup` lacks an explicit state vocabulary/transition table (`PENDING -> IN_PROGRESS -> COMPLETED | FAILED` + per-step receipts).
  2. `embedding` should explicitly guard against zero-vectors (`norm > 0` before storing, because `pgvector` cosine distance `<=>` yields `NaN` on zero-norm vectors) and clarify unconstrained `vector` + `CHECK (vector_dims(vec) = dimensions)` vs fixed `vector(N)` required before HNSW/IVFFlat at `TG-047`.
  3. Clarify `project_budget.id` fixed UUID singleton vs integer `1` per line 59.
  4. Explicitly record that reapplying post-backup revocations on restore (`line 124`) requires an **out-of-snapshot revocation log** in `TG-008`/`TG-054` (since restoring an older DB snapshot alone cannot know about deletions performed after that snapshot).
- **Recommended Fix:**
  Document these items cleanly in `DATABASE-DESIGN.md` `v0.2.0` and update the handoff table to `TG-007`/`TG-008`/`TG-047`/`TG-054`.
- **Verification Criteria:**
  `cleanup` state table present; `embedding` norm/dimension checks and `project_budget` PK type consistent; `TG-008`/`TG-054` restore dependency explicitly logged.

---

## 4. Missing or Contradictory Baseline Items Requiring Product Owner Decision
Before Codex revises `DATABASE-DESIGN.md` to `v0.2.0`, the Product Owner should resolve:
1. **Approval of `TASK-BRIEF.md` (`v1.0.0`)** and instruction to revise `DATABASE-DESIGN.md` `v0.1.0` -> `v0.2.0` (recommended over accepting `v0.1.0` as-is due to 4 `HIGH` findings), updating `docs/coordination/WORKFLOW-STATUS.md` to `APPROVED` / `CHANGES_REQUESTED` once approved.
2. **D1 (`FR-18` Profile Deletion vs Applications):** Should purged candidate `application` rows (`profile_id = NULL`) be retained as **read-only minimized history**, remain stage-mutable by company recruiters, or be deleted on profile purge?
3. **D2 (`FR-02`/`FR-18` Resume Deletion vs Confirmed Facts):** Should accepted facts linked to a deleted `resume` (`EXTRACTION_ACCEPTED`) be purged with the `resume` unless separately asserted as `OWNER_AUTHORED`, or auto-convert on explicit candidate edit/confirmation?

---

## 5. Reviewer Sign-off
- **Current Verdict:** `CHANGES_REQUESTED` (`DATABASE-DESIGN.md` `v0.1.0` is **not** recommended for acceptance until `TG5-F-001`–`TG5-F-007` are addressed or explicitly deferred by Product Owner decision).
- **Next Step:** Await Product Owner review and approval of `docs/coordination/tasks/TG-005/TASK-BRIEF.md` (`v1.0.0`) and policy decisions D1/D2 before Codex executes revisions.

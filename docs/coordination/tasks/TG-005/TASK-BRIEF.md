# TASK-BRIEF — TG-005: Database Design & ERD

## 1. Task ID
`TG-005` — Database Design & ERD (Phase 1, Milestone `M1.2 Technical Design`)

## 2. Brief Version
`v1.0.0` (2026-11-29)

> **Coordination & Scope Linkage:** This brief formalizes and expands the earlier unversioned summary brief on `docs/TASK-BOARD.md` (under which Codex previously submitted `docs/architecture/DATABASE-DESIGN.md` `v0.1.0`, SHA-256 `8dd5ee63949604a32951eb8b0d3f2368cf84717f7511d02cc1ce3d788a27009d`, currently marked `IN_REVIEW`, and recorded in `docs/coordination/tasks/TG-005/IMPLEMENTATION-REPORT.md`).
>
> **Scope Delta vs Earlier Task-Board Plan:** The core MVP scope (`20` MVP FRs, `7` modules, documentation-only design, no DDL/code/Git, `USD 0` budget) is **unchanged**. This `v1.0.0` brief adds explicit normative detail required to eliminate schema ambiguities discovered during independent review: (a) `cleanup` post-purge owner/target lookup (`owner_account_id` + non-FK `target_id`), (b) `FR-15` `CONFIRMED_MISSING` vs `UNKNOWN` skill-gap persistence and structured `job` requirements, (c) synchronous `search_document` FTS updates vs async `embedding` invalidation, (d) `cost_entry` formal state transitions, `provider` billing uniqueness key, and micro-USD scale (`NUMERIC(14, 6)`), (e) complete dictionary/index alignment (`job.published_at`, `submitted_at` pagination, purge FK indexes), (f) `stage_event` replay-first order, and (g) PostgreSQL `clock_timestamp()` lease checks + complete lock hierarchy. Because these additions tighten schema requirements beyond the earlier summary brief, Codex must execute revisions (`v0.1.0` -> `v0.2.0`) **only after** Product Owner approval of `TASK-BRIEF.md` `v1.0.0`.

## 3. Objective
Design a complete, normalized, concurrency-safe, privacy-preserving logical PostgreSQL database model and Entity Relationship Diagram (ERD) for TalentGraph AI MVP (`FR-01` through `FR-20`), enforcing the accepted `TG-001`–`TG-004` domain boundaries, single-module write ownership, transactional invariants, search/vector indexing strategy, deletion propagation, and atomic AI budget reservation.

## 4. Business Context
TalentGraph AI is a synthetic-data recruitment and explainable search portfolio demonstrating Junior-or-stronger Software Engineering rigor under a hard USD 10 lifetime budget cap. All MVP workflows — identity/RBAC, candidate profile control, company/job moderation and publishing, idempotent application admission, manual recruiter stages, private resume ingestion, durable async extraction, hybrid FTS + `pgvector` search, explainable fit and skill-gap tracking, immediate deletion/revocation, and fail-closed AI budget control — converge on PostgreSQL transactional integrity. Errors in keys, lock ordering, clock comparisons, vector compatibility, or deletion propagation would silently cause data leaks, double applications, stale worker overwrites, or overspending.

## 5. Prerequisites
All upstream Phase 1 baselines are **ACCEPTED** and verified in the workspace:
- `TG-001` (`v0.3.0` amended, `v0.2.0` retained): `docs/product/PRD.md`, `docs/product/MVP-SCOPE.md`, `docs/product/PRODUCT-ROADMAP.md`, `docs/product/BUDGET-POLICY.md`, `docs/product/ACCEPTANCE-LOG.md`
- `TG-002` (`v0.2.0`): `docs/requirements/SRS.md`, `docs/requirements/USER-STORIES.md`, `docs/requirements/ACCEPTANCE-SCENARIOS.md`
- `TG-003` (`v0.1.1`): `docs/requirements/BUSINESS-RULES.md`, `docs/requirements/USE-CASES.md`, `docs/requirements/STATE-TRANSITIONS.md`, `docs/requirements/PERMISSION-MATRIX.md`, `docs/requirements/REQUIREMENTS-TRACEABILITY.md`
- `TG-004` (`v0.1.0`): `docs/architecture/SYSTEM-ARCHITECTURE.md`, `docs/DECISION-LOG.md` (7-module Spring Boot Modular Monolith, initially bounded in-JVM worker with PostgreSQL durable jobs, PostgreSQL FTS + `pgvector`, centralized AI Usage gate)

## 6. Scope
1. **Logical ERD & Full Entity Dictionary** covering all MVP entities across the 7 approved modules (`Identity`, `Profiles`, `Recruitment`, `Resumes`, `Discovery`, `Administration`, `AI Usage`), specifying:
   - Single write owner per entity and permitted cross-module transaction boundaries.
   - Primary keys, composite/foreign keys, referential actions (`RESTRICT`, `CASCADE`, explicit purge ordering), optionality, cardinality, and closed state/role vocabularies.
   - Unique constraints and partial unique indexes (business identity, idempotency keys, scoped uniqueness).
   - Optimistic concurrency (`revision` / `content_revision`) and retry/attempt/lease columns.
   - Exact column semantics for attributes referenced by access paths or business rules (e.g., `job.published_at`, `job.closed_at`, `profile_fact` assertion status for confirmed missing vs unknown, structured job requirement projections, `cost_entry.provider`, `cleanup.owner_account_id` and non-FK `target_id`).
2. **State & Lifecycle Integrity**:
   - Align `Job`, `Resume processing job`, and `Application` states with `TG-003` `STATE-TRANSITIONS.md`.
   - Define explicit valid state transitions for `cleanup` (`FR-18` / `UC-14`) and `cost_entry` (`FR-19` / `UC-15`).
   - Resolve or explicitly document policy flags for: (a) `profile` deletion vs retained minimized `application` mutability, and (b) `extraction`-linked vs `OWNER_AUTHORED` `profile_fact` survival on single-resume deletion.
3. **Transactions, Concurrency, Locking & Clock Semantics**:
   - Canonical lock acquisition hierarchy covering **all** mutable entities touched by concurrent transactions (no lock-order cycles across modules).
   - Explicit lock modes (`FOR SHARE` / `FOR KEY SHARE` vs `FOR UPDATE` vs `SKIP LOCKED`) and `READ COMMITTED` transaction boundaries.
   - Guarded writes using PostgreSQL `clock_timestamp()` (explicitly avoiding transaction-start `now()`/`CURRENT_TIMESTAMP` skew for lease expiry and session expiry checks).
   - Detailed walkthroughs of all 8 critical concurrency/failure scenarios:
     1. Application retry (`submission_intent_digest`) vs job closure.
     2. Two competing manual stage decisions + `(application_id, command_id)` replay-first lookup order.
     3. Job content revision vs admin clearance/suppression and company disablement.
     4. Upload replay (`request_key` + `content_digest`), mismatched digest conflict, and orphan staging object grace-period reclamation.
     5. Worker claim (`SKIP LOCKED`), lease expiry fence (`clock_timestamp()`), completion vs deletion/cancellation race.
     6. Candidate discovery opt-out vs `shortlist` reads/counts and existing scoped `application` projection.
     7. Concurrent AI budget reservation (`project_budget` -> `budget_envelope` -> `cost_entry`) with two competing requests (`0.70 + 0.70` vs `1.00`), timeout (`HELD -> DISPATCHING -> UNCERTAIN`), single settlement, overage freeze, and pre-dispatch `HELD -> RELEASED`.
     8. Profile-wide `cleanup` vs active `RESUME` cleanup vs `profile` recreation serialization on `account`.
4. **Access Paths, Indexing, FTS & `pgvector` Design**:
   - Map every major read/write workload to exact query predicates, keyset pagination, and proposed indexes (including secondary FK indexes required for purges and joins).
   - Address `search_document` synchronous vs async refresh so FTS fallback (`FR-20`) stays live on profile/job edits while stale `embedding` rows (`content_hash` / `model_version` / `dimensions`) are excluded immediately.
   - Address `pgvector` exact search baseline (`TG-032`/`TG-033`), vector dimension validation, finite/non-zero-norm checks (preventing cosine `<=>` `NaN`), and clear handoff criteria for HNSW/IVFFlat benchmarking at `TG-047`.
5. **Privacy, Synthetic Data & Deletion Propagation**:
   - Trace every private source (`resume` object locator) through `processing_job`, `extraction`, `profile_fact`, `search_document`, `embedding`, `saved_job`, `shortlist`, `application`, `stage_event`, `cleanup`, `audit_event`, and `cost_entry`.
   - Ensure immediate revocation (`revoked_at` / `discovery_opt_in`) before async purge, post-purge `cleanup` receipt lookup without breaking physical deletion, and zero PII/CV leakage into `audit_event` or `cost_entry`.
6. **Traceability & Verification Handoff**:
   - 100% traceability from `FR-01`–`FR-20` to entity write owners and invariants.
   - Concrete two-connection concurrency and constraint verification plan for `TG-014`+ (explicitly marking runtime execution as `NOT_VERIFIED` at Phase 1).

## 7. Out of Scope
- Writing Java/Spring Boot, React, SQL, or Flyway migration files (`TG-011`–`TG-014`).
- Initializing Git or installing PostgreSQL, Docker, or software packages (`TG-011`–`TG-015`).
- Defining HTTP status codes, URI routes, or JSON wire payloads (`TG-006`).
- Defining AI prompt templates, exact LLM/embedding model names, or parser byte/timeout constants (`TG-007`), except noting DB schema compatibility hooks (such as decimal precision requirements and vector dimension constraints).
- Defining exact retention TTLs, JWT storage policy, or backup encryption/re-revocation runbooks (`TG-008` / `TG-054`), except ensuring schema hooks support them.
- Implementing or enabling optional `FR-21`–`FR-23`, RabbitMQ/outbox (`TG-044`/`TG-045`), Redis (`TG-046`), or premature HNSW/IVFFlat tuning (`TG-047`).
- Making any paid API call or incurring any monetary cost.

## 8. Technical Requirements
1. **PostgreSQL Engine Baseline**: Design for PostgreSQL 16+ with `pgvector` and built-in FTS (`tsvector` / `GIN`). Use timezone-aware timestamps (`TIMESTAMPTZ`), opaque `UUID` primary keys (except composite associative keys and singleton `project_budget`), and exact fixed-point decimals (`NUMERIC(14, 6)` or justified micro-USD precision) for USD currency.
2. **Modular Monolith Write Isolation**: Every entity has **exactly one** owning module among the 7 `TG-004` modules. Cross-module updates happen via explicit domain service invocations inside a single PostgreSQL transaction (no cross-module direct table mutation).
3. **Referential & Cross-Row Integrity**:
   - Enforce identity, cardinality, valid enum domains, and non-negative counters via DB `PRIMARY KEY`, `FOREIGN KEY`, partial `UNIQUE`, and `CHECK` constraints.
   - Enforce cross-row sums (`project_budget` / `budget_envelope`), state transition rules, content-revision clearance matching, and worker lease fences via row locks + guarded `UPDATE ... WHERE` checks inside explicit transactions.
   - Ensure `profile_fact` cross-owner safety (either via composite FK carrying `profile_id` or explicit transaction lock chain verification documented as a deliberate trade-off).
   - Support `FR-15` skill-gap three-way distinction (`SUPPORTED` vs `CONFIRMED_MISSING` vs `UNKNOWN`) cleanly in persistence (`profile_fact` assertion status + structured `job` requirement attributes).
4. **Search & Retrieval Safety**:
   - Common eligibility predicates (`job.state = 'PUBLISHED'`, `cleared_content_revision = content_revision`, `company.enabled = TRUE`; `profile.discovery_opt_in = TRUE`, `revoked_at IS NULL`, `synthetic_fixture = TRUE`, `account.enabled = TRUE`) MUST filter both FTS and `pgvector` paths before ranking/RRF.
   - Separate job vs profile FTS indexes (e.g., partial GIN indexes) or justify single GIN overhead.
   - Exclude obsolete `embedding` rows whenever `embedding.content_hash != search_document.content_hash` or `model_version` mismatches.
5. **AI Budget Hard Cap**:
   - Serialize all budget mutations (`project_budget` lock first, then `budget_envelope` lock) to enforce `SUM(SETTLED) + SUM(HELD + DISPATCHING + UNCERTAIN) <= cap` at **both** project (`<= USD 10.000000`) and approved envelope levels.
   - Require `provider` (or `provider_account_ref`) alongside `billing_ref` for idempotent provider billing deduplication (`UNIQUE (provider, billing_ref) WHERE billing_ref IS NOT NULL`).
   - Allow recording actual settled overages (`actual > reserved`) while immediately freezing `project_budget.execution_gate_enabled`.

## 9. Implementation Strategy
1. Review all findings from `docs/coordination/tasks/TG-005/REVIEW-REPORT.md` (when revising `DATABASE-DESIGN.md` after PO approval).
2. Normalize and refine the 3 Mermaid ERDs (`People & Recruitment`, `Private Sources & Derived Data`, `Cost Control & Audit`) so every relationship edge, optionality marker, and composite/identifying FK matches the Entity Dictionary 1-to-1.
3. Update the Entity Dictionary to eliminate missing columns (`job.published_at`, `job.closed_at`, `cleanup.owner_account_id`, `cleanup.target_id`, `cost_entry.provider`, `profile_fact` assertion status/type/taxonomy version, structured `job` requirement summary, filterable `search_document` metadata).
4. Formalize the `cleanup` and `cost_entry` state transition tables alongside `TG-003` state constraints.
5. Expand the Invariants & Transaction Boundaries section with complete lock ordering, `FOR KEY SHARE`/`FOR SHARE`/`FOR UPDATE` choices, `clock_timestamp()` lease guards, and `stage_event` replay-first handling.
6. Verify every table, edge, FR mapping, and concurrency trace using reproducible local static Markdown/model validation scripts (no live DB installation in Phase 1).
7. Record `IMPLEMENTATION-REPORT.md` and update official project logs/board (`TASK-BOARD.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `INTERVIEW-HANDBOOK.md`, `KNOWLEDGE-BASE.md`, `WORKFLOW-STATUS.md`).

## 10. Expected Deliverables
1. Revised `docs/architecture/DATABASE-DESIGN.md` (updated to `v0.2.0`, `IN_REVIEW`, English).
2. `docs/coordination/tasks/TG-005/IMPLEMENTATION-REPORT.md` documenting changes, static/model verification commands and exact results, and open decisions handed to `TG-006`/`TG-007`/`TG-008`/`TG-014`.
3. Updated tracking & knowledge documents (`docs/TASK-BOARD.md`, `docs/CHANGE-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/BUDGET-TRACKER.md`, `docs/INTERVIEW-HANDBOOK.md`, `docs/KNOWLEDGE-BASE.md`, `docs/coordination/WORKFLOW-STATUS.md`, `docs/coordination/PROTOCOL.md` as needed).

## 11. File Ownership
- **Technical Lead / Independent Reviewer (Antigravity):** Owns writing ONLY `docs/coordination/tasks/TG-005/TASK-BRIEF.md` and `docs/coordination/tasks/TG-005/REVIEW-REPORT.md`. Read-only on all other files.
- **Implementation Engineer (Codex):** Owns writing `docs/architecture/DATABASE-DESIGN.md`, `docs/coordination/tasks/TG-005/IMPLEMENTATION-REPORT.md`, `docs/coordination/PROTOCOL.md`, `docs/coordination/WORKFLOW-STATUS.md`, `docs/TASK-BOARD.md`, `docs/CHANGE-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/BUDGET-TRACKER.md`, `docs/INTERVIEW-HANDBOOK.md`, `docs/KNOWLEDGE-BASE.md`, `docs/product/ACCEPTANCE-LOG.md`.
- **Prohibited Changes:** Must NOT modify accepted baselines (`PRD.md`, `MVP-SCOPE.md`, `PRODUCT-ROADMAP.md`, `BUDGET-POLICY.md`, `SRS.md`, `USER-STORIES.md`, `ACCEPTANCE-SCENARIOS.md`, `BUSINESS-RULES.md`, `USE-CASES.md`, `STATE-TRANSITIONS.md`, `PERMISSION-MATRIX.md`, `REQUIREMENTS-TRACEABILITY.md`, `SYSTEM-ARCHITECTURE.md`) or historical baseline archives (`TalentGraph-AI-TG-001-v0.2/`, `*.zip`). Must NOT create source code, `.git`, or infrastructure files.

## 12. Acceptance Criteria
1. All 21+ logical entities appear consistently across Mermaid ERDs, Entity Dictionary, module write-ownership assignments (`7` modules), and `FR-01`–`FR-20` traceability.
2. Every critical concurrency race (duplicate apply vs close, concurrent manual stages + replay, content revision vs clearance/suppression, upload replay/conflict + staging cleanup, worker claim/expiry/deletion fence, opt-out vs shortlist, concurrent budget reservations + ambiguous timeout + overage, cleanup vs profile recreation) has a deterministic, deadlock-free lock order, commit boundary, and expected outcome matching `TG-003` and `TG-004`.
3. `cleanup` preserves post-purge status lookup and idempotency via `owner_account_id` + non-FK `target_id` without blocking physical `profile`/`resume` deletion.
4. `profile_fact` and `job` explicitly support `FR-14`/`FR-15` deterministic fit components and `SUPPORTED` / `CONFIRMED_MISSING` / `UNKNOWN` skill-gap separation without inventing credentials.
5. `search_document` and `embedding` prevent leaked/opted-out/revoked/incompatible hits across both FTS and vector paths, and keep FTS available during degraded/offline embedding states (`FR-20`).
6. `cost_entry` has explicit transition guards (`HELD -> DISPATCHING -> UNCERTAIN/SETTLED`, pre-dispatch `HELD -> RELEASED`), `(provider, billing_ref)` idempotency, and sufficient micro-USD decimal precision.
7. All `CRITICAL` and `HIGH` findings in `REVIEW-REPORT.md` are resolved (and `MEDIUM` findings either resolved or explicitly justified/deferred with PO approval).
8. Incremental spending = `USD 0`. No unverified runtime benchmarks claimed as executed.

## 13. Testing Requirements
Since `TG-005` is a Phase 1 design task (prior to `TG-011`–`TG-014` Git/Spring/PostgreSQL setup):
- **Static & Structural Verification (Required now):**
  - Validate that every ERD entity name, edge FK, cardinality, and identifying relationship matches the Entity Dictionary.
  - Validate 100% `FR-01`–`FR-20` coverage and single-module write ownership against `TG-004`.
  - Validate all local Markdown anchors and links resolve cleanly.
  - Validate all Mermaid syntax blocks have balanced entities and valid ER syntax.
- **Logical Interleaving Verification (Required now):**
  - Documented logical trace / Python state-interleaving check covering: application submit vs close, concurrent stage update + lost-response replay, worker expiry (`clock_timestamp()`) vs completion vs deletion, and concurrent AI reservation (`0.70 + 0.70` vs `1.00`) + timeout + overage.
- **Deferred Runtime Database Verification (Must be specified for `TG-014`–`TG-033`):**
  - Explicitly hand off two-connection PostgreSQL integration tests (deadlock absence, `SKIP LOCKED`, `clock_timestamp()` expiry, `UNIQUE`/`CHECK` rejection, `tsvector` + `pgvector` eligibility filtering, `EXPLAIN (ANALYZE, BUFFERS)`) as `NOT_VERIFIED` at design phase.

## 14. Security Considerations
- **Zero Secrets / Zero Real CVs:** No credentials, API keys, or genuine candidate PII anywhere in schema docs or fixtures.
- **Private-by-Default & Server-Side Auth:** `profile.discovery_opt_in` defaults to `FALSE`; `session` validity binds to `account.enabled` and `account.session_epoch`; `membership` checks active recruiter status at commit time.
- **Untrusted Inputs:** Extraction payloads are isolated from confirmed `profile_fact` rows; `search_document` never indexes unapproved/private raw resumes; `audit_event` and `cost_entry` never store raw CV text or navigable personal FKs that violate `FR-18`.
- **Injection & Object Storage Safety:** Private object locators live behind server-side authorization; staging objects cannot be exposed or prematurely reaped; `audit_event` should be append-only (`INSERT`-only DB privilege at `TG-014`/`TG-048`).

## 15. Budget Constraints
- **Hard Total Project Cap:** `USD 10.00` lifetime across all 58 tasks.
- **Approved Budget for `TG-005`:** `USD 0.00`.
- Zero paid API calls, zero paid tools, zero cloud provisioning, zero multi-agent paid orchestration.
- Schema must enforce both project-level (`<= USD 10`) and approved-envelope ceilings atomically before any future paid dispatch (`TG-026`/`TG-029`).

## 16. Risks and Trade-offs
1. **Job-row exclusive serialization on application admission vs closure (`application` vs `job`):** Serializing `apply` and `close` with `FOR UPDATE` on `job` is simple and prevents phantom admits after close, at the cost of queueing concurrent applications on a single hot job. Trade-off is acceptable for MVP synthetic load; revisit with `FOR SHARE` vs `FOR UPDATE` only after measured lock contention (`TG-047`/`TG-050`).
2. **Synchronous `search_document` FTS updates vs async `embedding` updates:** Updating `search_document.tsvector` synchronously in profile/job writes adds slight write latency to transactions (GIN maintenance) but guarantees immediate FTS consistency and reliable `FR-20` degraded fallback, while keeping external vector generation asynchronous.
3. **Exact `pgvector` scan in MVP vs HNSW/IVFFlat:** Exact distance guarantees 100% deterministic recall under strict multi-predicate eligibility filtering without HNSW post-filter recall drop or high RAM usage; deferring ANN indexing to `TG-047` keeps MVP reproducible and requires measured recall/p95 before switching.
4. **Profile deletion vs active company application history:** Preserving minimized `application` (`profile_id = NULL`) vs hard-deleting applications involves a product/privacy trade-off (`TG3-BR-14` vs `PERMISSION-MATRIX.md`). Requires explicit Product Owner policy confirmation before `TG-006`/`TG-008`.
5. **Single `project_budget` serialization row:** Serializing all paid AI reservations on one `project_budget` row caps concurrent paid AI dispatch throughput, which is an intentional safety trade-off for a hard USD 10 cap.

## 17. Knowledge Transfer Requirements
In `IMPLEMENTATION-REPORT.md` and `docs/INTERVIEW-HANDBOOK.md` (Vietnamese with English technical terms per `AGENTS.md`), Codex must clearly cover (distinguishing **designed behavior** from **unmeasured runtime behavior**):
1. **What & Why:** Why PostgreSQL + FTS + `pgvector` was modeled this way, and how 21+ entities map to the 7 modules.
2. **How & Architecture:** Lock order, composite/partial unique keys, `clock_timestamp()` fencing, FTS/vector eligibility joins, and ledger accounting.
3. **Trade-offs & Alternatives:** Exact vs HNSW vector search; synchronous `search_document` vs eventual consistency; single `project_budget` row lock vs lock-free counters; normalized `profile_fact` vs raw JSONB blobs.
4. **Failure Modes:** Lost HTTP response after job closure, worker lease expiry during slow parse, `NaN` cosine zero-vectors, crash between `HELD` and `DISPATCHING`, and restore-from-backup re-revocation.
5. **Scaling Limits:** Hot `job` row contention, GIN write amplification, `project_budget` serialization bottleneck, and exact triggers (`TG-047`/`TG-050`) to evolve.
6. **Interview Q&A:** At least 4 concrete Junior-to-Mid interview questions & answers grounded directly in these database design choices.

## 18. Definition of Done
`TG-005` may transition to `REVIEW_PASS` / `AWAITING_OWNER_ACCEPTANCE` ONLY when:
1. Product Owner explicitly approves this `TASK-BRIEF.md` (`v1.0.0`) and resolves the policy decisions listed in Section 19.
2. Codex updates `docs/architecture/DATABASE-DESIGN.md` addressing all findings in `docs/coordination/tasks/TG-005/REVIEW-REPORT.md` and increments its version.
3. Codex writes `docs/coordination/tasks/TG-005/IMPLEMENTATION-REPORT.md` with exact commands, static/model check outputs, and limitations.
4. Antigravity completes independent verification and issues `REVIEW_PASS` in `REVIEW-REPORT.md`.
5. Product Owner records explicit acceptance (`ACCEPTED` on `TASK-BOARD.md` and `ACCEPTANCE-LOG.md`).

## 19. Required Product Owner Approval
Before Codex begins revisions on `TG-005`, Product Owner **Bùi Võ Duy Vũ** must explicitly approve:
1. **This `TASK-BRIEF.md` (`v1.0.0`)** as the governing scope and acceptance bar for `TG-005` (including revising the existing `DATABASE-DESIGN.md` `v0.1.0` to resolve the independent review findings, rather than accepting `v0.1.0` as-is).
2. **Policy Decision D1 (`FR-18` Profile Deletion vs Applications):** When a candidate deletes their profile (`FR-18`), should existing retained minimized `application` rows (`profile_id = NULL`, no personal details) become **read-only history** for the company recruiter, or may the recruiter still manually advance stages on that anonymized reference, or should applications be deleted on profile purge? *(Recommended: retain as read-only minimized history if already decided, or mark frozen `CANCELLED_BY_DELETION`/read-only minimized history — confirm preferred business rule for `TG-006`/`TG-008`.)*
3. **Policy Decision D2 (`FR-02`/`FR-18` Resume Deletion vs Confirmed Facts):** When a candidate accepts an AI-extracted skill/fact onto their profile and later deletes the source `resume` (`FR-18`), should accepted facts linked to that extraction be **purged along with the resume** (`EXTRACTION_ACCEPTED` strictly tied to `extraction_id`) unless separately re-saved as `OWNER_AUTHORED`, OR should user-confirmed facts automatically convert to `OWNER_AUTHORED` upon explicit edit/confirmation? *(Recommended: explicit UX choice or keep `EXTRACTION_ACCEPTED` purged with source while manual edits/creations become `OWNER_AUTHORED` — currently `DATABASE-DESIGN.md` v0.1.0 keeps extraction-linked facts purged with source unless separately owner-authored.)*
4. **Disposition of Existing `v0.1.0` Submission:** Confirm transitioning `docs/coordination/WORKFLOW-STATUS.md` to `APPROVED` / `CHANGES_REQUESTED` so Codex updates `DATABASE-DESIGN.md` (`v0.1.0` -> `v0.2.0`) and responds to `TG5-F-001`–`TG5-F-008` in `IMPLEMENTATION-REPORT.md`. *(Note: `PROTOCOL.md`, `WORKFLOW-STATUS.md`, and `AGENTS.md` have already been initialized by Codex for the two-agent workflow.)*

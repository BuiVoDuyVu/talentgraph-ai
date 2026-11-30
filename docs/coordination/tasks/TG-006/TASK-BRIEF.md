# TASK-BRIEF — TG-006: API Contract

## 1. Task ID
`TG-006` — API Contract (Phase 1, Milestone `M1.2 Technical Design`)

## 2. Brief Version
`v1.0.0` (2026-11-29)

> **Coordination Note:** `TG-005` (`docs/architecture/DATABASE-DESIGN.md` `v0.2.0`, SHA-256 `915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378`) has passed independent Round 2 review (`REVIEW_PASS`) and was accepted by the Product Owner (`5/58` tasks, `5/10` Phase 1). This brief initiates `TG-006` under `docs/coordination/PROTOCOL.md`. Codex must verify this brief (`BRIEF_READY`), raise any baseline discrepancies in `IMPLEMENTATION-REPORT.md`, and wait for explicit Product Owner approval before authoring `docs/api/API-CONTRACT.md`.

## 3. Objective
Define a complete, consistent, RESTful HTTP/JSON API contract (`docs/api/API-CONTRACT.md`) covering all TalentGraph AI MVP capabilities (`FR-01` through `FR-20`), enforcing the accepted `TG-003` business/permission/state rules, `TG-004` 7-module ownership boundaries, and `TG-005` transactional/idempotency/concurrency/privacy guarantees (`D1` and `D2` included), so `TG-007`–`TG-010` and Phase 2–5 implementation can proceed without wire-level ambiguity.

## 4. Business Context
TalentGraph AI delivers a synthetic recruitment and explainable search portfolio targeted at Junior-or-stronger engineering quality under a USD 10 lifetime budget cap. Frontend flows (`TG-010` Figma prototype and React SPA) and backend Spring Boot controllers (`TG-012`–`TG-036`) depend on unambiguous HTTP routes, request/response schemas, status codes, standardized error envelopes, cursor pagination, idempotency headers/fields, optimistic concurrency conflict payloads, degraded search labeling, and privacy-safe deletion receipts. Without an explicit wire contract, frontend/backend drift, silent information leaks (existence of private resumes or foreign-company resources), broken retries, or accidental exposure of paid AI dispatch endpoints could occur.

## 5. Prerequisites
All upstream Phase 1 baselines are **ACCEPTED** and verified in the workspace:
- `TG-001` (`v0.3.0`, historical `v0.2.0`): `docs/product/PRD.md`, `docs/product/MVP-SCOPE.md`, `docs/product/PRODUCT-ROADMAP.md`, `docs/product/BUDGET-POLICY.md`, `docs/product/ACCEPTANCE-LOG.md`
- `TG-002` (`v0.2.0`): `docs/requirements/SRS.md`, `docs/requirements/USER-STORIES.md`, `docs/requirements/ACCEPTANCE-SCENARIOS.md`
- `TG-003` (`v0.1.1`): `docs/requirements/BUSINESS-RULES.md`, `docs/requirements/USE-CASES.md`, `docs/requirements/STATE-TRANSITIONS.md`, `docs/requirements/PERMISSION-MATRIX.md`, `docs/requirements/REQUIREMENTS-TRACEABILITY.md`
- `TG-004` (`v0.1.0`): `docs/architecture/SYSTEM-ARCHITECTURE.md`, `docs/DECISION-LOG.md`
- `TG-005` (`v0.2.0`): `docs/architecture/DATABASE-DESIGN.md` (including owner-confirmed policies `D1` and `D2`)

## 6. Scope
Produce **one authoritative English specification** at `docs/api/API-CONTRACT.md` defining:
1. **API Conventions & Cross-Cutting Contracts:**
   - Versioned base path (`/api/v1`), JSON naming convention (`camelCase` across JSON bodies, ISO-8601 UTC timestamps, exact string-or-decimal money representation avoiding IEEE-754 float drift), content types (`application/json`, `multipart/form-data`), and safe health/readiness check contract.
   - Standardized machine-readable error envelope (e.g., RFC 9457 `ProblemDetail` or unified error schema) containing `status`, `errorCode`, `message` (redacted, safe), `correlationId`, `timestamp`, `path`, `retryable`, and optional `fieldErrors[]`.
   - Consistent non-disclosing denial semantics (`401` vs `403` vs `404` policy so unauthorized actors never learn whether private/foreign/suppressed/opted-out IDs exist).
   - Pagination conventions: cursor/keyset pagination (`cursor`, `limit` default `20`, max `100` per `SRS`, `hasMore`, `nextCursor`) aligned with `TG-005` indexes (`(published_at, id)`, `(submitted_at, id)`, rank/tie-break cursors).
2. **Complete MVP Endpoint Catalog (`FR-01`–`FR-20`)** organized by the 7 `TG-004` modules, specifying for **every** endpoint:
   - HTTP method + URI path + responsible module owner
   - Required authentication & authorization rule (referencing `PERMISSION-MATRIX.md`, active `account.enabled`, `session.epoch`, active company `membership`, synthetic fixture guard)
   - Required headers/parameters (`Idempotency-Key` / `commandId`, `If-Match` / `expectedRevision`, company context path scoping)
   - Request schema with field types, nullability, validation bounds, and enum vocabularies
   - Success status code(s) and response schema (distinguishing creation vs idempotent replay representation)
   - Failure/conflict status codes and `errorCode`s (`400`, `401`, `403`, `404`, `409`, `413`, `415`, `422`, `429`, `503`)
   - Concrete JSON request/response/error examples for critical normal, replay, conflict, and degraded flows.
3. **Wire-Level Contracts Handed Off from `TG-003` / `TG-004` / `TG-005`:**
   - **`Identity` (`FR-01`):** Candidate-only public registration (explicitly rejecting/ignoring privileged role fields), sign-in, session refresh, sign-out, current actor inspection (`/me`), and generic credential-failure responses. Clearly tag refresh-token transport details (HttpOnly cookie vs body + CSRF) as coordinated with `TG-008`.
   - **`Profiles` (`FR-02`, `FR-09`, `FR-18`, `D2`):** Profile CRUD with `revision` conflict (`409`), `discoveryOptIn` toggle (`false` by default) + `syntheticFixture` declaration, `profile_fact` review endpoints strictly implementing **`D2`**:
     - `Accept from CV` (`EXTRACTION_ACCEPTED` linked to `extractionId` + `evidencePath`)
     - Explicit `Keep independently on profile` / manual creation (`OWNER_AUTHORED`, stripping `extractionId` and CV evidence)
     - Explicit owner absence assertion (`CONFIRMED_MISSING`) vs removal (`UNKNOWN`) and conflict resolution on `(canonicalSkillId, taxonomyVersion)`.
   - **`Profiles` Deletion & Cleanup (`FR-18`, `UC-14`, `D1`):**
     - `DELETE /api/v1/profile` and `DELETE /api/v1/resumes/{resumeId}` returning `202 Accepted` (and `200`/`202` idempotent replay semantics) with `CleanupReceipt` (`cleanupId`, `targetScope`, `targetId`, `state`, redacted step statuses, timestamps).
     - `GET /api/v1/cleanups` and `GET /api/v1/cleanups/{cleanupId}` (and lookup by `(targetScope, targetId)`) remaining readable by authenticated `owner_account_id` after physical `profile`/`resume` purge, without exposing internal storage secrets or object locators.
   - **`Recruitment` (`FR-03`–`FR-06`, `FR-16`, `D1`):**
     - Fictional company management & company-scoped path design (`/companies/{companyId}/...` preventing guessed cross-company access).
     - Job draft/edit/publish/close endpoints exposing both `rowRevision` (optimistic locking) and `contentRevision` / `clearedContentRevision` (moderation binding).
     - Public job browse/detail + candidate `PUT`/`DELETE` idempotent saved jobs.
     - Candidate `POST /jobs/{jobId}/applications` with deterministic `Idempotency-Key` / `submissionIntentDigest` rules: exact replay returns existing application (`200 OK`) even after job closure; changed intent -> `409 Conflict`; closed/unpublished/foreign job on fresh submission -> `404`/`409`.
     - Recruiter company-scoped application list, detail, dashboard aggregates, and manual stage transitions (`commandId` + `expectedRevision` + `targetStage`):
       - Replay-first contract (`commandId` returns original outcome on exact replay even after later transitions, `409` on mismatched `commandId` reuse, `409` on stale `expectedRevision`, `422`/`409` on invalid stage edge).
       - **`D1` behavior:** When candidate opts out, application endpoints hide profile/skills/contact/CV evidence while allowing stage updates; when candidate deletes profile (`subjectRevoked` / `profileId = NULL`), stage transitions return `409 Conflict` (`APPLICATION_HISTORY_FROZEN`) while authorized company `GET` reads still return minimized read-only history.
     - Company-scoped manual shortlist (`PUT`/`DELETE`/`GET` under `/companies/{companyId}/shortlist`), enforcing live synthetic discovery eligibility on add, list, direct lookup, and counts.
   - **`Resumes` (`FR-07`, `FR-08`, `FR-09`, `FR-10`):**
     - Multipart synthetic PDF/DOCX upload (`<= 10 MiB` bound) with `Idempotency-Key` (`requestKey`): `202 Accepted` on creation, `200 OK` on identical replay, `409 Conflict` on same `requestKey` with different bytes.
     - Candidate-only status polling (`GET /resumes/{resumeId}`, `GET /processing-jobs/{jobId}`) exposing `PENDING | PROCESSING | COMPLETED | FAILED | CANCELLED`, attempt count, and safe non-leaking failure codes (`SCAN_ONLY_UNSUPPORTED`, `CORRUPT_ARCHIVE`, `OVERSIZED`, etc.).
     - Candidate-only extraction review endpoint (`GET /resumes/{resumeId}/extraction`) exposing `originalTerm`, `canonicalSkillId`, `taxonomyVersion`, `ambiguityStatus`, `unknownFields`, and bounded `evidence` offsets separately from confirmed `profile_fact`s.
     - Explicit confirmation that no public/recruiter/admin raw CV download endpoint exists (`PERMISSION-MATRIX.md`); if candidate self-download is exposed or omitted in MVP, specify explicitly and enforce owner-only authorization (`TG-008` controls storage serving).
   - **`Discovery` (`FR-11`–`FR-15`, `FR-20`):**
     - Candidate job search (`GET /search/jobs`) & authorized recruiter eligible profile search (`GET /companies/{companyId}/search/profiles` or role-gated `/search/profiles` — require explicit `companyId` or recruiter scope), supporting shared filters (`query`, `skills[]`, `experienceBand`, `location`, `employmentType`, `mode` parameter restricted appropriately).
     - Explicit search response metadata: `retrievalMode` (`HYBRID`, `KEYWORD_FALLBACK`, `KEYWORD_ONLY`), `degraded` (`boolean`), `degradedReason`, `scoringVersion`/`modelVersion` where relevant, `items[]`, and `page` (`nextCursor`, `limit`, `hasMore`). Clear distinction between `200 OK` empty `items: []` vs `503 Service Unavailable` (`SEARCH_UNAVAILABLE`, `retryable: true`) when both keyword and semantic paths fail (`AC-20b`).
     - Candidate-only job recommendation & explainable fit/skill-gap endpoints (`GET /recommendations/jobs`, `GET /recommendations/jobs/{jobId}/explanation`), exposing component breakdown (`skill`, `semantic`, `experience`, `other`) with explicit `status: AVAILABLE | UNKNOWN | UNAVAILABLE` (never `0` for missing evidence, never `hiringProbability`), and skill gaps explicitly separated into `SUPPORTED`, `CONFIRMED_MISSING`, and `UNKNOWN` with non-fabricated learning directions.
   - **`Administration` & `AI Usage` (`FR-17`, `FR-19`):**
     - Scoped admin moderation endpoints (account enable/disable, company enable/disable, job clearance targeting `contentRevision` & suppression requiring non-empty `reason` -> atomic `audit_event`).
     - Admin read-only redacted operational views: processing job summaries, cleanup progress summaries, redacted `audit_event` log query, and redacted `AI Usage` budget/ledger summaries (`projectCapUsd`, `settledUsd`, `outstandingHoldsUsd`, `remainingAllowanceUsd`, `executionGateEnabled`, `envelopes[]`, redacted `cost_entry` list with `operationKey`, `state`, `provider`, `modelVersion`, tokens, USD strings — zero secrets/raw CVs).
     - Explicit separation confirming **no public/UI endpoint triggers paid AI provider calls arbitrarily or modifies the USD 10 ceiling without owner-authorized offline/admin reconciliation** (budget admission occurs internally on authorized processing/embedding workflows under `TG-026`/`TG-029`, and reconciliation/envelope governance belongs to `TG-008`/`TG-029`).
4. **Cross-Reference & Traceability:**
   - Map every `FR-01`–`FR-20` and `UC-01`–`UC-15` to concrete endpoints, HTTP methods, and auth checks.
   - Explicitly list deferred optional capabilities (`FR-21`–`FR-23`) as out-of-contract / unexposed.
   - Document unresolved handoffs to `TG-007` (exact extraction payload JSON schema details, model names, vector dimensions), `TG-008` (cookie/JWT transport, CSRF, rate limiting, synthetic fixture technical verification, retention TTLs), and `TG-010` (UI state mapping).

## 7. Out of Scope
- Writing Java controllers, DTO classes, OpenAPI Springdoc annotations, TypeScript API clients, SQL/Flyway files, or tests (`TG-011`–`TG-036`).
- Initializing Git or installing Swagger/Node/Maven/Docker tools (`TG-011`–`TG-015`).
- Exposing endpoints for optional `FR-21`–`FR-23` (profile comparison, resume version history/notifications, admin taxonomy management).
- Designing LLM prompts, token limits, parser internal bounds, or scoring math weights (`TG-007`, `TG-034`/`TG-042`).
- Finalizing auth transport secrets/cookie flags/CSRF/retention schedules (`TG-008`), except defining clean schema/header hooks and noting `TG-008` alignment points.
- Making any paid API calls or incurring any monetary cost.

## 8. Technical Requirements
1. **Strict Baseline Alignment:** Every endpoint, state transition, permission check, and concurrency invariant must strictly match `TG-003` (`PERMISSION-MATRIX.md`, `STATE-TRANSITIONS.md`, `USE-CASES.md`), `TG-004` (`SYSTEM-ARCHITECTURE.md`), and `TG-005` (`DATABASE-DESIGN.md` `v0.2.0`).
2. **No Existence Leaks:** Attempting to read/mutate a private profile, opted-out profile, unpublished/suppressed job, another candidate's resume/cleanup/application, or a foreign company's job/shortlist/application must return a uniform non-disclosing error (`404 Not Found` for scoped resource IDs; `403 Forbidden` only where role/route permission itself fails without leaking hidden resource IDs).
3. **Exact Idempotency & Revision Semantics:**
   - Clearly distinguish **request idempotency tokens** (`Idempotency-Key` / `commandId` / `requestKey`) from **optimistic locking revisions** (`expectedRevision` / `rowRevision` / `contentRevision`).
   - Specify canonical components of `submissionIntentDigest` for `POST /jobs/{jobId}/applications` (stable fields only, excluding unstable timestamps/headers).
   - Specify exact replay vs conflict HTTP status codes (`200 OK` vs `409 Conflict`) and payloads across `UC-05`, `UC-06`, `UC-07`, `UC-12`, `UC-14`.
4. **Precision & Redaction on Wire:**
   - Represent USD amounts (`projectCapUsd`, `reservedMaxUsd`, `actualSettledUsd`, `remainingAllowanceUsd`) as exact fixed-point decimal strings (6 decimal places, matching `NUMERIC(14, 6)`) rather than binary floating-point numbers.
   - Never expose storage object keys/credentials, `passwordDigest`, session verifier digests, raw CV content, `audit_event` internal actor account IDs, or AI provider secrets in any response or error payload.
5. **Degraded Mode & Explainability Honesty:**
   - Search responses must make `HYBRID` vs `KEYWORD_FALLBACK` (`degraded: true`) unmistakable; dual-path failure must return `503` (`retryable: true`), never `200 OK` with `items: []`.
   - Fit explanation responses must represent `UNKNOWN` / `UNAVAILABLE` explicitly (`null` score + reason, never numeric `0`), never include a hiring probability field, and never fabricate external learning URLs/courses.

## 9. Implementation Strategy
1. Audit all 20 MVP FRs (`FR-01`–`FR-20`), `UC-01`–`UC-15`, `PERMISSION-MATRIX.md`, `STATE-TRANSITIONS.md`, and `DATABASE-DESIGN.md` `v0.2.0` (`D1`, `D2`, lock/replay/cleanup/ledger rules) to build an exhaustive endpoint inventory.
2. Lock down cross-cutting rules first: URI conventions, auth/company context selection, non-disclosing denial rules, `ProblemDetail`/error code catalog, keyset cursor format, `Idempotency-Key` & revision conflict rules, and micro-USD string serialization.
3. Author endpoint contracts module-by-module (`Identity`, `Profiles`, `Recruitment`, `Resumes`, `Discovery`, `Administration`, `AI Usage`) with exact request/response schemas, status matrices, and JSON examples for tricky races (apply vs close replay, stage replay after subsequent transition, `D1` freeze, `D2` dual provenance actions, `cleanup` post-purge receipt read, degraded search fallback, dual failure `503`).
4. Cross-check every endpoint against: (a) `PERMISSION-MATRIX.md` (every role + negative case), (b) `DATABASE-DESIGN.md` `v0.2.0` columns/constraints/revisions, (c) `FR-01`–`FR-20` completeness, and (d) deferred `FR-21`–`FR-23` exclusion.
5. Run reproducible static Python verification checking endpoint-to-FR/UC/module coverage, status/error code table consistency, link/anchor validity, JSON example syntax (`json.loads` across all JSON fenced blocks!), and absence of banned patterns (`FR-21`–`FR-23` endpoints, float money fields, raw PII examples).
6. Write `docs/coordination/tasks/TG-006/IMPLEMENTATION-REPORT.md` and update `WORKFLOW-STATUS.md`, `TASK-BOARD.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md`, `KNOWLEDGE-BASE.md`, `INTERVIEW-HANDBOOK.md`, and `ACCEPTANCE-LOG.md` (`IN_REVIEW`).

## 10. Expected Deliverables
1. `docs/api/API-CONTRACT.md` (`TG-006 v0.1.0`, `IN_REVIEW`, English).
2. `docs/coordination/tasks/TG-006/IMPLEMENTATION-REPORT.md` containing exact verification script/command, stdout results, JSON block validation output, known limitations (`NOT_VERIFIED` runtime Spring MVC / serialization checks), and downstream handoffs (`TG-007`, `TG-008`, `TG-010`, `TG-016`–`TG-036`).
3. Synchronized project tracking & knowledge docs (`docs/coordination/WORKFLOW-STATUS.md`, `docs/TASK-BOARD.md`, `docs/CHANGE-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/BUDGET-TRACKER.md`, `docs/KNOWLEDGE-BASE.md`, `docs/INTERVIEW-HANDBOOK.md` in Vietnamese with English technical terms, `docs/product/ACCEPTANCE-LOG.md`).

## 11. File Ownership
- **Technical Lead / Independent Reviewer (Antigravity):** Owns writing ONLY `docs/coordination/tasks/TG-006/TASK-BRIEF.md` and `docs/coordination/tasks/TG-006/REVIEW-REPORT.md`. Read-only on all other files.
- **Implementation Engineer (Codex):** Owns writing `docs/api/API-CONTRACT.md`, `docs/coordination/tasks/TG-006/IMPLEMENTATION-REPORT.md`, `docs/coordination/WORKFLOW-STATUS.md`, `docs/TASK-BOARD.md`, `docs/CHANGE-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/BUDGET-TRACKER.md`, `docs/KNOWLEDGE-BASE.md`, `docs/INTERVIEW-HANDBOOK.md`, `docs/product/ACCEPTANCE-LOG.md`.
- **Prohibited Changes:** Must NOT modify accepted `TG-001`–`TG-005` baseline documents (`docs/product/PRD.md`, `MVP-SCOPE.md`, `PRODUCT-ROADMAP.md`, `BUDGET-POLICY.md`, `docs/requirements/*`, `docs/architecture/SYSTEM-ARCHITECTURE.md`, `docs/architecture/DATABASE-DESIGN.md`), historical archives (`TalentGraph-AI-TG-001-v0.2/`, `*.zip`), or `docs/coordination/tasks/TG-005/*`. Must NOT create source code, `.git`, or infrastructure files.

## 12. Acceptance Criteria
1. **Complete MVP Coverage:** Every `FR-01`–`FR-20`, `UC-01`–`UC-15`, and negative case in `PERMISSION-MATRIX.md` maps cleanly to explicit endpoints, authorization guards, and error codes; `FR-21`–`FR-23` have zero active endpoints.
2. **Wire Consistency with `TG-005` `v0.2.0`:** All revision fields (`revision`, `rowRevision`, `contentRevision`, `clearedContentRevision`), idempotency keys (`Idempotency-Key`/`requestKey`, `commandId`, `submissionIntentDigest`), pagination cursors, `D1` freeze/read-only application responses, `D2` dual provenance actions, `FR-15` `SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN` payloads, and `cleanup` post-purge owner lookup (`owner_account_id`, `targetScope`, `targetId`) align 1-to-1 with `DATABASE-DESIGN.md` `v0.2.0`.
3. **Standardized Errors & Security:** Unified error schema with `correlationId` and `retryable`, consistent non-disclosing `404`/`403` behavior, exact string-decimal USD formatting (no float money), and zero exposed secrets, storage locators, raw CV bytes, or personal audit references.
4. **Validated Examples & Traceability:** Every fenced JSON example parses cleanly (`json.loads`), covers normal, replay, conflict, degraded search, and dual-failure `503` cases, and all local links/anchors resolve.
5. **Budget & Phase Gate Compliance:** Incremental cost = `USD 0`; no runtime HTTP execution claimed as verified.

## 13. Testing Requirements
Since `TG-006` is a Phase 1 design task (prior to `TG-011`–`TG-016` Git/Spring/MockMvc setup):
- **Static & Structural Verification (Required now):**
  - Parse all endpoint tables and verify 100% traceability across `FR-01`–`FR-20`, `UC-01`–`UC-15`, and the `7` modules.
  - Validate every fenced `json` code block in `docs/api/API-CONTRACT.md` with Python `json.loads(...)`.
  - Verify all local Markdown links/anchors resolve and no `FR-21`–`FR-23` endpoint paths exist.
  - Verify consistency of status codes, error codes, and enum vocabularies (`Job`, `ProcessingJob`, `Application`, `Cleanup`, `CostEntry`, `AssertionStatus`, `RetrievalMode`) against `TG-003` and `TG-005`.
- **Deferred Runtime Verification (Handed to `TG-016`–`TG-036`):**
  - Explicitly mark Spring MockMvc / contract tests, serialization checks, multipart upload limits, negative cross-company/cross-owner HTTP tests, and OpenAPI schema generation as `NOT_VERIFIED` at Phase 1.

## 14. Security Considerations
- **Zero Secrets & Zero Real CVs:** All JSON examples use clearly fictional synthetic fixtures and redacted tokens (`tok_...` or placeholder UUIDs), never real credentials, emails, or real CVs.
- **Role & Ownership Enforcement:** Server derives `accountId`, `role`, and active company `membership` solely from trusted authenticated session state; caller-supplied IDs only select target resources to verify.
- **Non-Disclosing Denials:** Foreign company IDs, private/opted-out profiles, draft/suppressed jobs, and foreign resumes/applications/cleanups do not leak existence via distinct `403` vs `404` responses or verbose error messages.
- **Upload & Privacy Boundaries:** No public or admin endpoint returns raw CV bytes (`FR-07`, `FR-17`, `PERMISSION-MATRIX.md`). Candidate self-registration cannot accept `role=ADMIN` or `role=RECRUITER`. No public endpoint triggers unapproved paid AI calls.

## 15. Budget Constraints
- **Hard Total Project Cap:** `USD 10.00` lifetime across all 58 tasks.
- **Approved Budget for `TG-006`:** `USD 0.00`.
- Zero paid API calls, zero paid tools, zero cloud provisioning, zero new subscriptions.
- Contract must keep AI usage endpoints read-only redacted summaries for `ADMIN` and forbid unapproved paid dispatch paths (`BUDGET-POLICY.md`).

## 16. Risks and Trade-offs
1. **Single Markdown contract (`docs/api/API-CONTRACT.md`) vs separate hand-authored `openapi.yaml` in Phase 1:** Maintaining one Markdown contract prevents dual-document drift during rapid `TG-006`–`TG-010` iteration; automated OpenAPI generation can later be derived directly from Spring Boot annotations (`TG-012`+) and validated against `API-CONTRACT.md`.
2. **Strict `404` non-disclosure vs `403` debugging ergonomics:** Returning `404` on foreign-company or unauthorized scoped resource IDs protects privacy (`PERMISSION-MATRIX.md`) at the cost of slightly less descriptive client errors; mitigated by `correlationId` in redacted server diagnostics.
3. **Path-scoped company context (`/companies/{companyId}/...`) vs header-only (`X-Company-Id`):** Explicit path scoping makes multi-company recruiter intent (`PERMISSION-MATRIX.md`) unambiguous in REST routes, browser history, and Spring Security route guards, avoiding accidental cross-company tab bleed.
4. **Refresh token transport alignment (`HttpOnly` cookie vs JSON body):** Finalizing cookie security attributes, CSRF strategy, and token TTLs belongs to `TG-008`; `TG-006` defines the logical auth endpoints and marks transport bindings as a `TG-008` handoff to avoid premature security lock-in.

## 17. Knowledge Transfer Requirements
In `IMPLEMENTATION-REPORT.md` and `docs/INTERVIEW-HANDBOOK.md` (Vietnamese with English technical terms), Codex must explain clearly (separating **designed contract** from **unmeasured runtime behavior**):
1. **What & Why:** Why REST conventions, unified error envelopes, cursor pagination, and path-scoped multi-company routes matter for maintainability and security.
2. **How & Architecture:** Idempotency keys (`Idempotency-Key` / `commandId`) vs optimistic locking (`expectedRevision`), `D1`/`D2` API behavior, and degraded `FR-20` search contracts.
3. **Trade-offs & Alternatives:** `404` vs `403` for private resource lookups; keyset cursor vs offset pagination; path-scoped `/companies/{companyId}` vs header context; string-formatted micro-USD vs float/integer cents.
4. **Failure Modes:** Lost HTTP response replay after job closure or stage advance, mismatched `Idempotency-Key` payload conflict, dual search outage (`503`) vs valid empty (`200`), and stale `contentRevision` moderation race.
5. **Scaling Limits:** Cursor pagination stability under concurrent inserts/deletes and multipart upload backpressure.
6. **Interview Q&A:** At least 4 concrete Junior-to-Mid interview questions & answers grounded in `TG-006` API design decisions.

## 18. Definition of Done
`TG-006` may transition to `REVIEW_PASS` / `AWAITING_OWNER_ACCEPTANCE` ONLY when:
1. Product Owner explicitly approves this `TASK-BRIEF.md` (`v1.0.0`) and resolves any open design decision in Section 19.
2. Codex authors `docs/api/API-CONTRACT.md` (`v0.1.0`) and `docs/coordination/tasks/TG-006/IMPLEMENTATION-REPORT.md` with reproducible static/JSON validation results and updated tracking/knowledge docs.
3. Antigravity completes independent review and issues `REVIEW_PASS` in `docs/coordination/tasks/TG-006/REVIEW-REPORT.md`.
4. Product Owner records explicit acceptance (`ACCEPTED` on `TASK-BOARD.md` and `ACCEPTANCE-LOG.md`).

## 19. Required Product Owner Approval
Before Codex begins writing `docs/api/API-CONTRACT.md`, Product Owner **Bùi Võ Duy Vũ** must explicitly approve:
1. **This `TASK-BRIEF.md` (`v1.0.0`)** as the scope, architecture alignment, and acceptance bar for `TG-006` (`USD 0` incremental cost).
2. **Design Choice A1 (`404` Non-Disclosure vs `403` on Scoped Resources):** Confirm returning `404 Not Found` whenever an authenticated caller queries or mutates a private/foreign/opted-out/unpublished resource ID (preventing resource-ID enumeration), reserving `403 Forbidden` for role-level denials on general role routes (e.g., Candidate calling `/admin/*`). *(Recommended: Yes — directly enforces `PERMISSION-MATRIX.md` line 5.)*
3. **Design Choice A2 (Candidate Raw CV Download in MVP):** Confirm whether candidates need a self-service `GET /api/v1/resumes/{resumeId}/file` download endpoint in MVP (strictly owner-only, denied to recruiters and admins) OR whether candidate MVP flows only inspect upload metadata, processing status, and extracted evidence (`GET /resumes/{resumeId}` + `GET /resumes/{resumeId}/extraction`) while deferring raw file re-download. *(Recommended: Either omit raw re-download in MVP for tighter blast radius, or include strictly owner-only `GET /resumes/{resumeId}/file` backed by `TG-008` authorization — please confirm preference before `TG-006` & `TG-010`.)*

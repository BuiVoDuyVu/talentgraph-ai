# TASK-BRIEF — TG-018: Candidate Profiles, Fact Provenance (D2), Privacy & Minimal Admin Account Controls

## 1. Task ID & Version
- **Task ID:** `TG-018` — Candidate & Recruiter Profiles (Phase 3, Milestone `M3.1 Core Domain`)
- **Brief Version:** `v1.0.0` (`2026-12-01`)
- **Authorization:** Standing roadmap authorization under **`Full Autonomous Development — Final Acceptance Only`** + Product Owner Option 2 temporary implementation delegation (`docs/DECISION-LOG.md`, `2026-12-01 21:12 +07:00`, `USD 0.00` spend).
- **Active Branch:** `feature/TG-018-profiles-admin-controls` (branched off accepted `TG-017` head `8de105aabf1c3b74196f05de29e4ff683c3f0450`).

## 2. Objective
Deliver the Phase 3 M3.1 foundation for **Candidate Profiles, Fact Provenance (`D2`), Discovery Opt-In Privacy (`AC-02a/b`), Recruiter Identity Boundary, and Minimal Admin Account Controls + Redacted Audit Viewing (`FR-02`, `FR-09`, `FR-15`, `FR-17`, `AC-01b`, `AC-02a/b`, `AC-17a/b`)** across the Spring Boot modular monolith (`identity`, `profiles`, `administration`, `shared`) and the React 18 TypeScript SPA (`C2`, `A1`, `A3`), strictly following [API-CONTRACT.md](../../../api/API-CONTRACT.md) (`TG-006 v0.2.0`), [DATABASE-DESIGN.md](../../../architecture/DATABASE-DESIGN.md) (`TG-005 v0.2.0`), [SECURITY-PRIVACY-DESIGN.md](../../../security/SECURITY-PRIVACY-DESIGN.md) (`TG-008 v0.2.0`), [PERMISSION-MATRIX.md](../../../requirements/PERMISSION-MATRIX.md) (`TG-003 v0.1.1`), and [UI-UX-SPEC.md](../../../design/UI-UX-SPEC.md) (`TG-010 v0.1.0`).

## 3. Prerequisites
- Phase 1 (`10/10`) and Phase 2 (`7/7`, `TG-011`–`TG-017` including Live Demo #1 and CI pipeline; `17/58` total) accepted.

## 4. Exact Scope & Technical Requirements

### 4.1 Shared API, Cursor & Identity Port (`backend/`)
1. **Public Identity Context & Port (`com.talentgraph.ai.identity`):**
   - Expose public immutable `ActorRole`, `ActorView`, `AuthenticatedPrincipal`, and `AccountModerationPort` (wrapping the shared transaction advisory lock `pg_advisory_xact_lock(840016)`, `expectedSessionEpoch` check, same-state `409 INVALID_STATE`, last-enabled-admin `409 INVALID_STATE`, and atomic epoch bump) so `profiles` and `administration` interact solely through Identity's owning API.
2. **HMAC-Bound Keyset Cursor (`com.talentgraph.ai.shared.api.KeysetCursor`):**
   - Encode/verify opaque base64url cursors (max `2048` chars) bound with HMAC-SHA-256 to `(callerScope, route, filtersHash, sort, rankingVersion)` using `CURSOR_HMAC_KEY` (ephemeral in `local`/`test`/`postgres-it` when unset, never hardcoded in Git). Any tampered, expired-format, or cross-scope/cross-filter cursor returns `400 INVALID_CURSOR`.
   - Provide shared `PageResponse<T>` (`{items, page: {limit, hasMore, nextCursor}}`) and strict `limit` validation (`1..100`, default `20`).
3. **Contract Validation & ETag Helpers (`com.talentgraph.ai.shared.api.ContractValidation`):**
   - Trim & bound text (`1..200` / `1..4000` Unicode code points, rejecting ISO control characters).
   - Parse quoted decimal `If-Match` header (`"<nonneg-int>"`, rejecting missing/unquoted/invalid with `400 INVALID_REQUEST`) and format `ETag: "<revision>"`.

### 4.2 Profiles Module (`com.talentgraph.ai.profiles`)
1. **Endpoints (`TG-006 v0.2.0`):**
   - `POST /api/v1/profile` (`Candidate`) → `201 Created` `Profile` + `ETag: "0"` (`Cache-Control: no-store`). Rejects duplicate/revoking profile or pending `PROFILE` cleanup with `409 INVALID_STATE`. Caller `syntheticFixture: true` NEVER grants server-verified provenance (`synthetic_fixture = false`, `discovery_opt_in = false` on self-registration).
   - `GET /api/v1/profile` (`Self`) → `200 OK` `Profile` + `ETag: "<revision>"` (returns `409 INVALID_STATE` via `Self` guard if no live profile exists).
   - `PATCH /api/v1/profile` (`Self`) → `200 OK` `Profile` + `ETag: "<newRevision>"`. Requires `expectedRevision` and at least one changed field (`422 INVALID_VALUE` if no change). Stale revision → `409 REVISION_CONFLICT`.
   - `POST /api/v1/profile/facts` (`Self`) → `201 Created` `FactResult = {revision, fact}` + `ETag: "<newRevision>"`.
   - `PUT /api/v1/profile/facts/{factId}` (`Self`) → `200 OK` `FactResult` + `ETag: "<newRevision>"`. Foreign/missing `factId` → `404 NOT_FOUND`.
   - `DELETE /api/v1/profile/facts/{factId}` (`Self`) → requires quoted `If-Match` header; `204 No Content` + `ETag: "<newRevision>"`; foreign/missing `factId` → `404 NOT_FOUND`; stale `If-Match` → `409 REVISION_CONFLICT`.
2. **Privacy, Synthetic Provenance & `D2` Invariants:**
   - Implement `SyntheticProfileProvenance` (HMAC-SHA-256 canonical binding over `(releaseVersion, accountId, profileId, headline, location, experienceBand)`) + offline `SyntheticProfileSeeder` for curated verified fixtures in local/test runs (never exposed over HTTP).
   - Requesting `discoveryOptIn = true` on an unverified profile or modified content fails closed with `422 INVALID_VALUE` and zero writes.
   - Any edit to `headline`, `location`, `experienceBand` (or `syntheticFixture = false`) breaking provenance atomically clears `synthetic_fixture = false`, `fixture_provenance_hash = null`, `discovery_opt_in = false`, and synchronously removes any `search_document` for that `profile_id` in the same transaction (`AC-02b`).
   - Explicit `discoveryOptIn = false` synchronously disables discovery and deletes `search_document` for that `profile_id` in the same transaction.
   - Enforce **`D2`** on `POST/PUT /profile/facts`:
     - `SKILL` requires both `canonicalSkillId` and `taxonomyVersion`; non-`SKILL` requires both omitted (`422 INVALID_VALUE`).
     - Duplicate `(profile_id, canonical_skill_id, taxonomy_version)` on `POST` returns `409 INTENT_CONFLICT`.
     - Only `MANUAL` may assert `CONFIRMED_MISSING` (`ACCEPT_FROM_CV` and `KEEP_INDEPENDENTLY` with `CONFIRMED_MISSING` return `422 INVALID_VALUE`).
     - `ACCEPT_FROM_CV` requires valid same-profile unrevoked `extractionId` + `evidencePath` locked in `TG-005` canonical order (`account → profile → resume → processing_job → extraction → profile_fact`), returning `422 INVALID_EVIDENCE` on missing/foreign/revoked/uncompleted source; saves `EXTRACTION_ACCEPTED` even for edited values.
     - `KEEP_INDEPENDENTLY` and `MANUAL` reject supplied `extractionId`/`evidencePath` (`422 INVALID_VALUE`) and persist `OWNER_AUTHORED` with `extraction_id = NULL` and `evidence_path = NULL`.

### 4.3 Administration Module (`com.talentgraph.ai.administration`)
1. **Endpoints (`TG-006 v0.2.0`):**
   - `GET /api/v1/admin/moderation/accounts` (`Admin`) → `200 OK` `Page<AccountControlView>` (`{accountId, role, enabled, sessionEpoch}`, keyset ordered `id ASC`).
   - `PATCH /api/v1/admin/accounts/{accountId}` (`Admin`) → input `AccountControl = {enabled, expectedSessionEpoch, reasonCode}`; enforces compatible `ReasonCode` (`ACCESS_RESTORED` for enabling, `POLICY_VIOLATION`/`SYNTHETIC_CHECK_FAILED` for disabling), delegates account lock/epoch/last-admin guard to Identity's `AccountModerationPort` in the same transaction, inserts an append-only redacted `audit_event` row (plain `INSERT` without `RETURNING`, server-derived `action_type`, HMAC opaque `target_ref`, `correlationId`, zero raw logins/free-text), returns `200 OK` `AccountResult = {accountId, role, enabled, sessionEpoch, auditId}`. Audit insert failure rolls back the account change atomically.
   - `GET /api/v1/admin/audit-events` (`Admin`) → queries `audit_event_redacted` exclusively with optional `AuditFilters` (`action`, `targetToken`, `from`, `to`; rejects `from >= to` with `422 INVALID_VALUE`) + `KeysetCursor` (`id ASC`), returns `200 OK` `Page<Audit>`.

### 4.4 Frontend (`C2` Profile & Facts, `A1`/`A3` Admin Console, Recruiter Context)
1. **Auth Integration (`frontend/src/features/auth/`):** Add an in-memory authenticated fetch helper `authedFetch` on `AuthProvider` (automatically retrying once after single-flight `refreshSession()` on `401`, never storing tokens in browser storage).
2. **Candidate Profile Workspace (`frontend/src/features/profiles/` on `/candidate`):**
   - Full `C2` flow: create private synthetic profile, edit metadata + opt-in toggle (with explicit `422` unverified opt-in feedback and `409` reload recovery), manage facts (`MANUAL` add with `SUPPORTED`/`CONFIRMED_MISSING`, `D2` explicit `KEEP_INDEPENDENTLY` conversion showing `ProvenanceChip`, `DELETE` using `If-Match` from server `ETag`).
3. **Admin Account & Audit Workspace (`frontend/src/features/admin/` on `/admin`):**
   - Account moderation list (`GET /admin/moderation/accounts`) with `PATCH /admin/accounts/{accountId}` enable/disable + required `ReasonCode` selector + `expectedSessionEpoch` conflict handling.
   - Read-only redacted audit viewer (`GET /admin/audit-events`) with filter controls and collapsed `TechnicalDetailsDrawer` for `correlationId` / `auditId`.
4. **Recruiter Identity Context (`/recruiter`):** Display authenticated Recruiter actor context cleanly while keeping company/job CRUD scoped to `TG-019`.

### 4.5 Verification, Adversarial Review & Docs
- Unit tests + live PostgreSQL 18 `@Tag("postgres-it")` `ProfilesAndAdminIT.java` covering `AC-01b`, `AC-02a/b`, `AC-17a/b`, `D2` provenance rules, `ETag`/`If-Match` sequential deletes, unverified opt-in `422`, opt-out synchronous `search_document` removal, concurrent last-admin HTTP disable race (`409 INVALID_STATE`), audit rollback atomicity, cursor tampering `400 INVALID_CURSOR`, and `A1` cross-role denial (`401`/`403`/`409`/`404`).
- Frontend Vitest tests (`Profiles.test.tsx`, `Admin.test.tsx`) + `tsc --noEmit` + `vite build`.
- Independent adversarial code review via isolated read-only `research` subagent before Round 1 `REVIEW_PASS`.
- `docs/coordination/tasks/TG-018/verify.py`, `IMPLEMENTATION-REPORT.md`, `REVIEW-REPORT.md`, and synchronized tracking/knowledge docs (`INTERVIEW-HANDBOOK.md` `>= 4` Vietnamese Q&As on optimistic locking `ETag`/`If-Match`, D2 provenance, HMAC keyset cursors, and transactional audit rollback).

## 5. Out of Scope
- Profile/resume deletion & cleanup receipts (`DELETE /profile`, `GET /cleanups` — `TG-023`/`TG-025`), companies/jobs/memberships (`TG-019`), applications (`TG-020`), resume upload/parsing (`TG-023`/`TG-024`), search/embeddings (`TG-030`–`TG-033`).
- Modifying frozen Phase 1 baselines (`TG-001`–`TG-010`), spending `> USD 0`, or pushing to remotes.

## 6. Mandatory Acceptance & Quality Gates
1. `python -I -B docs/coordination/tasks/TG-018/verify.py` exits `0`.
2. `gitleaks git . --config .gitleaks.toml --redact --no-banner` exits `0` (`0` leaks).
3. Java 21 `mvn.cmd -o -B test` passes `100%` (`0` failures/skipped).
4. Live PostgreSQL 18 `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` passes `100%` (`PostgresSchemaAndFlywayIT`, `AuthAndRbacIT`, `ProfilesAndAdminIT`).
5. Frontend `npm.cmd run typecheck`, `npm.cmd test`, and `npm.cmd run build` pass `100%`.
6. `docker compose --env-file .env.docker.example config --quiet` exits `0`.
7. Independent adversarial review subagent audit completes with `0` open `CRITICAL`/`HIGH`/`MEDIUM` findings.
8. Zero secrets committed, `USD 0.00` spend.

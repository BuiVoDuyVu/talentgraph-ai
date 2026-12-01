# Implementation Report — TG-019: Company & Job Management, Moderation & Public Job Directory

`TG-019 · v0.2.0 · ACCEPTED · 2026-12-01`

## 1. Execution Context & Governance
- **Branch:** `feature/TG-019-company-job-management` (branched from accepted `TG-018` commit `925c6ebb0bf2c953ea2aee9b28126b7d015ca34c`).
- **Execution Authority:** Standing roadmap approval (`Full Autonomous Development — Final Acceptance Only`) + Product Owner **Option 2** temporary implementation delegation (`docs/DECISION-LOG.md`, `2026-12-01 21:12 +07:00`) while Codex is on weekly ChatGPT Plus cooldown (`resetTime = 2026-12-07T00:49:00+07:00`).
- **Independent Adversarial Review:** Performed by isolated read-only `research` subagent (`ed044e1e-4771-4c2d-9a18-0cfba0f37efd`). Round 1 identified 15 findings (`2 CRITICAL`, `4 HIGH`, `6 MEDIUM`, `3 LOW`); all 15 findings plus 2 Round 2 polish notes were remediated in `v0.2.0`, earning `REVIEW_PASS` (`0` open `CRITICAL`/`HIGH`/`MEDIUM`, `0` regressions).
- **Recorded Spend:** `USD 0.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`).

## 2. Delivered Scope

### 2.1 Backend (`recruitment`, `discovery`, `administration`, `shared`)
- **Recruitment Domain (`RecruitmentController`, `CompanyAndJobService`, `RecruitmentModerationPort`, `RecruitmentModels`):**
  - Implemented all 12 Recruitment endpoints for `TG-019`: `POST /companies`, `GET /companies/{companyId}`, `PATCH /companies/{companyId}`, `GET /me/companies`, `POST/GET /companies/{companyId}/jobs`, `GET/PUT /companies/{companyId}/jobs/{jobId}`, `POST .../publish`, `POST .../close`, `GET /jobs`, `GET /jobs/{jobId}`.
  - Enforces commit-time authority recheck (`account -> session -> company -> membership -> job`) in `TG-005` canonical order with non-locking membership pre-check before `FOR UPDATE` (`TG19-L-1`), atomic `REPEATABLE_READ` + SQL `company`/`membership` joins on company job reads (`TG19-H-3`), exact `contentRevision`/`rowRevision` semantics (edits clear `cleared_content_revision`, revert published jobs to `DRAFT`, and delete `search_document`), fresh `published_at` on publish/republish, and terminal `CLOSED` state.
  - Public `GET /api/v1/jobs` uses strict `INNER JOIN search_document sd ON sd.job_id = j.id AND sd.job_id IS NOT NULL AND sd.source_revision = j.content_revision` (hitting partial GIN `search_job_fts` and excluding stale revisions), tuple keyset comparison `(j.published_at, j.id) < (?, ?)` via UTC `OffsetDateTime`, repeated `skills` UUIDs (max 20, duplicate skill requirements rejected `422`), rejects `mode` (`400 INVALID_REQUEST`), and maps DB/transaction failure to `503 SEARCH_UNAVAILABLE` + `Retry-After`.
  - Added `ContractValidation.requireMultilineText` normalizing `\r\n`/`\r` to `\n` while rejecting all other ISO control characters for 4000-char fields, and `requireOnlyQueryParams(request, Set.of())` across all write controllers.
- **Discovery Projection Port (`DiscoveryProjectionPort`):**
  - Synchronously upserts `search_document` (hashing all projected fields + pruning stale `embedding` rows on `content_hash` change) on publish and company re-enable, and invalidates projections on edit, close, suppression, and company disable in deterministic `search_document.id ASC` order without querying `job` from `discovery` (`TG19-H-2`).
- **Administration Company & Job Moderation (`AdministrationController`, `AdministrationService`):**
  - Implemented `GET /admin/moderation/companies`, `PATCH /admin/companies/{companyId}`, `GET /admin/moderation/jobs` (`?state=`), `POST /admin/jobs/{jobId}/clearance`, and `POST /admin/jobs/{jobId}/suppression` calling `RecruitmentModerationPort` and `AuditTrailService` (`Propagation.MANDATORY`) atomically in the same transaction.

### 2.2 Frontend (`P1`/`P2`, `R1`/`R2`, `A1`/`A2`)
- `PublicJobDirectory.tsx` (`/`) & `PublicJobDetail.tsx` (`/jobs/:jobId`): Live public browse with keyword/location/band/employment filters, `<nav>` pagination, `seqRef` cancellation, `503`/`400`/`422` error handling, `whitespace-pre-line` rendering, and disabled-company `404` exclusion.
- `RecruiterWorkspace.tsx` (`/recruiter`): Company create/list/edit (`PATCH`), job create/edit (`PUT` with clearance-reset banner and multi-row structured skill requirements + `minimumLevel`), publish/close, cursor pagination, `409` reload recovery, form-scoped `aria-invalid`/`aria-describedby` errors, and `TechnicalDetailsDrawer`.
- `AdminModerationWorkspace.tsx` (`/admin`): Company moderation & job clearance/suppression queues with state filtering, cursor pagination, Reload/Retry controls, distinct `INVALID_STATE`/`REVISION_CONFLICT` feedback, and `auditId`/`correlationId` drawer.

## 3. Verification Evidence (`v0.2.0`)
- **Backend Unit & MockMvc (Java 21, offline Maven):** `35/35` PASS (`0` failures/skipped), including `503 SEARCH_UNAVAILABLE` mapping in `IdentityWebTest`.
- **Backend Live PostgreSQL 18 (`postgres-it`, `talentgraph_test`):** `16/16` PASS (`0` failures/skipped) across `PostgresSchemaAndFlywayIT` (`4/4`), `AuthAndRbacIT` (`7/7`), `ProfilesAndAdminIT` (`3/3`), and `CompanyAndJobIT` (`2/2`, including two-connection `publish vs suppress` and `publish vs company disable` races, stale `source_revision` exclusion, `embedding` cascade, full A1 matrix, invalid cursors across all 5 routes, and atomic audit rollback).
- **Frontend:** `npm.cmd run typecheck` PASS, `npm.cmd test` (`43/43` Vitest PASS), `npm.cmd run build` PASS.
- **Security & Governance:** `python -I -B docs/coordination/tasks/TG-019/verify.py` PASS (`19/58`, `6/6` baselines, `4/4` archive, `0` secrets, `0` browser storage tokens), `gitleaks git . --config .gitleaks.toml --redact --no-banner` PASS (`0` leaks), `docker compose config --quiet` PASS.

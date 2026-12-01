# TASK-BRIEF — TG-019: Company & Job Management, Moderation & Public Job Directory

## 1. Task ID & Version
- **Task ID:** `TG-019` — Company & Job Management (Phase 3, Milestone `M3.1 Core Domain`)
- **Brief Version:** `v1.0.0` (`2026-12-01`)
- **Authorization:** Standing roadmap authorization under **`Full Autonomous Development — Final Acceptance Only`** + Product Owner Option 2 temporary implementation delegation (`docs/DECISION-LOG.md`, `2026-12-01 21:12 +07:00`, `USD 0.00` spend).
- **Active Branch:** `feature/TG-019-company-job-management` (branched off accepted `TG-018` commit `925c6ebb0bf2c953ea2aee9b28126b7d015ca34c`).

## 2. Objective
Deliver the full `TG-006 v0.2.0` / `TG-005 v0.2.0` / `TG-008 v0.2.0` / `TG-010 v0.1.0` **Company Membership, Job Lifecycle, Admin Company/Job Moderation, Synchronous Job Search Projection, and Public Job Directory (`FR-03`, `FR-04`, `FR-17`, `AC-03a/b`, `AC-04a/b`, `AC-17a/b`)** across backend (`recruitment`, `discovery`, `administration`, `shared`) and frontend (`P1`, `P2`, `R1`/`R2`, `A1`/`A2`).

## 3. Scope & Technical Requirements

### 3.1 Discovery Projection Port (`com.talentgraph.ai.discovery`)
- Extend `DiscoveryProjectionPort` with:
  - `upsertJobProjection(UUID jobId, long contentRevision, String authorizedText, List<UUID> canonicalSkillIds, String experienceBand, String location, String employmentType)` (transactional `MANDATORY` upsert into `search_document` using `ON CONFLICT (job_id) WHERE job_id IS NOT NULL DO UPDATE`, computing SHA-256 `content_hash` and `to_tsvector('simple', authorized_text)` and invalidating stale `embedding` rows when `content_hash` changes).
  - `invalidateJobProjection(UUID jobId)` (transactional `MANDATORY` delete from `search_document WHERE job_id = ?`, cascading `embedding`).
  - `invalidateCompanyJobProjections(UUID companyId)` (transactional `MANDATORY` delete for all jobs of a disabled company).

### 3.2 Recruitment Module (`com.talentgraph.ai.recruitment`)
- Implement all 12 Recruitment endpoints for `TG-019`:
  - `POST /api/v1/companies` (`Recruiter`), `GET /api/v1/companies/{companyId}` (`Public`), `PATCH /api/v1/companies/{companyId}` (`Company`), `GET /api/v1/me/companies` (`Recruiter`).
  - `POST /api/v1/companies/{companyId}/jobs` (`Company`), `GET /api/v1/companies/{companyId}/jobs` (`Company`), `GET /api/v1/companies/{companyId}/jobs/{jobId}` (`Company`), `PUT /api/v1/companies/{companyId}/jobs/{jobId}` (`Company`), `POST /api/v1/companies/{companyId}/jobs/{jobId}/publish` (`Company`), `POST /api/v1/companies/{companyId}/jobs/{jobId}/close` (`Company`).
  - `GET /api/v1/jobs` (`Public`, keyword/metadata browse only — rejects `mode` & unknown query params, keyset ordered `publishedAt DESC, id DESC`, returns `503 SEARCH_UNAVAILABLE` on DB failure), `GET /api/v1/jobs/{jobId}` (`Public`).
- Enforce commit-time authority recheck (`account -> session -> company -> membership -> job`) under `TG-005` lock order, `A1` `404` ordering for foreign/disabled companies and hidden/draft/closed/suppressed jobs, `contentRevision` + `rowRevision` semantics (edit bumps both, clears `cleared_content_revision`, returns published job to `DRAFT`, deletes `search_document`), fresh `publishedAt` on publish/republish with synchronous `search_document` upsert, and terminal `CLOSED` state.
- Expose `RecruitmentModerationPort` so `administration` calls the owning module (`recruitment`) in the same transaction for company toggle, job clearance, and job suppression.

### 3.3 Administration Module (`com.talentgraph.ai.administration`)
- Implement the 5 company/job moderation endpoints:
  - `GET /api/v1/admin/moderation/companies` (`Admin`), `PATCH /api/v1/admin/companies/{companyId}` (`Admin`).
  - `GET /api/v1/admin/moderation/jobs` (`Admin`, optional exact `state`), `POST /api/v1/admin/jobs/{jobId}/clearance` (`Admin`), `POST /api/v1/admin/jobs/{jobId}/suppression` (`Admin`).
- Enforce compatible `ReasonCode` (`CONTENT_REVIEW_CLEARED` for clearance, `ACCESS_RESTORED` for company enable, `POLICY_VIOLATION | SYNTHETIC_CHECK_FAILED` for company disable/job suppression), lock in canonical `TG-005` order, record atomic redacted `audit_event` in the same transaction, and synchronously invalidate/re-establish `search_document` projections.

### 3.4 Frontend (`P1`/`P2`, `R1`/`R2`, `A1`/`A2`)
- Wire `/` (`PublicJobDirectory`) and `/jobs/:jobId` (`PublicJobDetail`) to live public endpoints with filters, pagination, loading/error/empty states.
- Wire `/recruiter` (`RecruiterWorkspace`) for company create/list/edit, job create/edit/publish/close, structured skill requirements, and `409` conflict recovery.
- Extend `/admin` (`AdminModerationWorkspace`) with company enable/disable and job clearance/suppression controls.

## 4. Mandatory Quality & Acceptance Gates
1. `python -I -B docs/coordination/tasks/TG-019/verify.py` exits `0`.
2. `gitleaks git . --config .gitleaks.toml --redact --no-banner` exits `0` (`0` leaks).
3. Java 21 `mvn.cmd -o -B test` passes `100%`.
4. Live PostgreSQL 18 `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` passes `100%` (including `CompanyAndJobIT`).
5. Frontend `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` pass `100%`.
6. Independent adversarial `research` subagent review completes with `0` open `CRITICAL`/`HIGH`/`MEDIUM` findings (`REVIEW_PASS`).
7. `USD 0.00` spend, zero secrets committed, zero frozen baseline modifications.

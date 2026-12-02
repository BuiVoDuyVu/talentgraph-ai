# TASK-BRIEF — TG-020: Job Applications, Saved Jobs & Candidate Application Tracking

## 1. Task ID & Version
- **Task ID:** `TG-020` — Job Applications (Phase 3, Milestone `M3.1 Core Domain`)
- **Brief Version:** `v1.0.0` (`2026-12-01`)
- **Authorization:** Standing roadmap authorization under **`Full Autonomous Development — Final Acceptance Only`** + Product Owner Option 2 temporary implementation delegation (`docs/DECISION-LOG.md`, `2026-12-01 21:12 +07:00`, `USD 0.00` spend).
- **Active Branch:** `feature/TG-020-job-applications` (branched off accepted `TG-019` commit `8893949e346a46c0cde216795c9408ba854df73b`).

## 2. Objective
Deliver the `TG-006 v0.2.0` / `TG-005 v0.2.0` / `TG-008 v0.2.0` **Saved Jobs, Idempotent Job Application Submission (with `apply-v1` SHA-256 intent digest & closure serialization), Candidate Application History, and Candidate Dashboard Counts (`FR-04`, `FR-05`, `FR-06`, `AC-04b`, `AC-05a/b`, `AC-06a`)** across backend (`recruitment`) and frontend (`P2` job detail save/apply + `C1` candidate dashboard, saved jobs & application history).

## 3. Scope & Technical Requirements

### 3.1 Backend (`com.talentgraph.ai.recruitment`)
- Implement all 7 `Self`-guarded candidate recruitment endpoints:
  - `PUT /api/v1/saved-jobs/{jobId}` (`204 No Content`, idempotent on visible published job of enabled company; `404` for hidden/draft/closed/suppressed/disabled-company job; `409 INVALID_STATE` if caller lacks live profile).
  - `DELETE /api/v1/saved-jobs/{jobId}` (`204 No Content`, idempotent set subtraction within owner's profile with zero cross-owner lookup).
  - `GET /api/v1/saved-jobs` (`200 OK Page<JobPublic>`, filtered by current visibility, keyset `id ASC`, `REPEATABLE_READ`).
  - `POST /api/v1/jobs/{jobId}/applications`:
    - Requires canonical UUID `Idempotency-Key` header (`400 INVALID_REQUEST` if missing/malformed) and `{contentRevision}` body (`requireOnlyFields`).
    - Computes `submissionIntentDigest` = lowercase hex SHA-256 of `"apply-v1\n" + lowercase(profileId) + "\n" + lowercase(jobId) + "\n" + lowercase(idempotencyKey) + "\n" + contentRevision` (no trailing LF, never returned in response).
    - Acquires locks in `TG-005` canonical order (`account -> session -> company FOR SHARE -> profile FOR SHARE -> job FOR UPDATE`).
    - Under the shared `job FOR UPDATE` lock: first checks existing `(profile_id, job_id)` application — identical digest returns **`200 OK`** with existing `Application` even after job closure; different digest returns **`409 INTENT_CONFLICT`**.
    - For a new pair: requires enabled company + `PUBLISHED` + `cleared_content_revision = content_revision` (`404 NOT_FOUND`), exact `job.content_revision == contentRevision` (`409 REVISION_CONFLICT`), inserts `application` (`stage = 'SUBMITTED'`, `revision = 1`) and initial `stage_event` (`revision = 1`, `prior_revision = NULL`, `prior_stage = NULL`, `target_stage = 'SUBMITTED'`, `command_id = idempotencyKey`, `actor_kind = 'CANDIDATE'`) atomically, returning **`201 Created`** `Application`.
  - `GET /api/v1/me/applications` (`200 OK Page<Application>`, optional exact `stage` filter, keyset tuple `(submitted_at, id) < (?, ?)` ordered `submitted_at DESC, id DESC`, batch-loaded `history` in `REPEATABLE_READ`).
  - `GET /api/v1/me/applications/{applicationId}` (`200 OK Application`, `404` for foreign/missing/purged, `REPEATABLE_READ`).
  - `GET /api/v1/me/dashboard` (`200 OK Counts = {submitted, inReview, offered, rejected}`, profile-scoped aggregate).

### 3.2 Frontend (`P2` & `C1`)
- Extend `PublicJobDetail.tsx` (`/jobs/:jobId`) with Candidate Save/Unsave (`PUT`/`DELETE /saved-jobs/{jobId}`) and Apply (`POST /jobs/{jobId}/applications` reusing stable `Idempotency-Key` across retries, handling `201`/`200`/`409 REVISION_CONFLICT`/`409 INTENT_CONFLICT`/`409 INVALID_STATE`).
- Add `CandidateApplicationsPanel.tsx` on `/candidate` showing dashboard stage counts (`GET /me/dashboard`), saved jobs (`GET /saved-jobs` + remove + pagination), and application history (`GET /me/applications` with stage filter, pagination, and expandable event timeline).

## 4. Mandatory Quality & Acceptance Gates
1. `python -I -B docs/coordination/tasks/TG-020/verify.py` exits `0`.
2. `gitleaks git . --config .gitleaks.toml --redact --no-banner` exits `0` (`0` leaks).
3. Java 21 `mvn.cmd -o -B test` passes `100%`.
4. Live PostgreSQL 18 `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` passes `100%` (including `JobApplicationsIT` with two-connection `apply vs close` and `duplicate apply` concurrency races!).
5. Frontend `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` pass `100%`.
6. Independent adversarial `research` subagent review completes with `0` open `CRITICAL`/`HIGH`/`MEDIUM` findings (`REVIEW_PASS`).
7. `USD 0.00` spend, zero secrets committed, zero frozen baseline modifications.

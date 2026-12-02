# TASK-BRIEF — TG-021: Recruitment Pipeline, Manual Shortlist & Eligible Profile Projection

## 1. Task ID & Version
- **Task ID:** `TG-021` — Recruitment Pipeline (Phase 3, Milestone `M3.2 Product UI`)
- **Brief Version:** `v1.0.0` (`2026-12-02`)
- **Authorization:** Standing roadmap authorization under **`Full Autonomous Development — Final Acceptance Only`** + Product Owner Option 2 temporary implementation delegation (`docs/DECISION-LOG.md`, `2026-12-01 21:12 +07:00`, `USD 0.00` spend).
- **Active Branch:** `feature/TG-021-recruitment-pipeline` (branched off accepted `TG-020` commit `a72e33add73f279b672b39177d036aed3ae61e67`).

## 2. Objective
Deliver the `TG-006 v0.2.0` / `TG-005 v0.2.0` / `TG-008 v0.2.0` **Recruiter Application Pipeline, Idempotent Manual Stage Transitions (with D1 revocation freeze & transactional audit), Company Dashboard Counts, Manual Shortlist, and Eligible Candidate Profile Projection (`FR-06`, `FR-12`, `FR-16`, `AC-06a/b`, `AC-12b`, `AC-16a/b`)** across backend (`recruitment`, `discovery`, `identity`) and frontend (`R4` Pipeline & `R5` Manual Shortlist inside `RecruiterWorkspace`).

## 3. Scope & Technical Requirements

### 3.1 Backend (`recruitment`, `discovery`, `identity`)
- Implement all 7 `Company`/`Eligible`-guarded Recruitment endpoints + 1 `Eligible`-guarded Discovery endpoint:
  - `GET /api/v1/companies/{companyId}/applications` (`200 OK Page<Application>`, optional `jobId` UUID and exact `stage` filters, `REPEATABLE_READ`, keyset tuple `(submitted_at, id) < (?, ?)` ordered `submitted_at DESC, id DESC`, batch-loaded `history` ordered `revision ASC`, workflow fields only — zero candidate PII/profileId/digest).
  - `GET /api/v1/companies/{companyId}/applications/{applicationId}` (`200 OK Application`, `404` for foreign/disabled company/inactive membership/missing app).
  - `POST /api/v1/companies/{companyId}/applications/{applicationId}/stages` (`StageCommand = {commandId, expectedRevision, targetStage}`):
    - Obeys `TG-005` canonical lock order `account -> session -> company -> membership -> profile -> job -> application -> stage_event -> audit_event`.
    - Under `application FOR UPDATE`, resolves `(application_id, command_id)` BEFORE checking D1 freeze or `expectedRevision`: exact match (`actor_kind = 'RECRUITER'`, `prior_revision == expectedRevision`, `target_stage == targetStage`) returns original `Event` with **`200 OK`** even after later transitions or subsequent profile revocation; changed payload or collision with candidate `command_id` returns **`409 INTENT_CONFLICT`**.
    - Unseen `commandId` against a revoked/purged profile (`subject_revoked = TRUE` OR `profile_id IS NULL` OR `profile.revoked_at IS NOT NULL`) returns **`409 APPLICATION_HISTORY_FROZEN`**.
    - Stale revision returns **`409 REVISION_CONFLICT`**; illegal edge returns **`422 INVALID_EDGE`** (legal edges strictly `SUBMITTED -> IN_REVIEW | REJECTED`, `IN_REVIEW -> OFFERED | REJECTED`; `OFFERED` and `REJECTED` are terminal).
    - Valid transition updates `application` (`stage`, `revision + 1`), appends `stage_event` (`actor_kind = 'RECRUITER'`, opaque `redacted_actor_ref`), and appends an atomic `audit_event` (`APPLICATION_STAGE_TRANSITION`) via `AuditTrailService` (`Propagation.MANDATORY`), returning **`201 Created`** `Event`.
  - `GET /api/v1/companies/{companyId}/dashboard` (`200 OK Counts = {submitted, inReview, offered, rejected}`, company-scoped aggregate).
  - `GET /api/v1/companies/{companyId}/shortlist` (`200 OK Page<Projection>`, live eligibility join `profile.revoked_at IS NULL AND synthetic_fixture = TRUE AND fixture_provenance_hash IS NOT NULL AND discovery_opt_in = TRUE AND account.enabled = TRUE` before pagination, `profile.id ASC`, `REPEATABLE_READ`, batch-loaded `SUPPORTED` `SKILL` facts only).
  - `PUT /api/v1/companies/{companyId}/shortlist/{profileId}` (`204 No Content`, bodyless `requireEmptyBody`, locks `{recruiterAccount, candidateAccount}` in UUID ASC order `FOR SHARE` -> `session` -> `company` -> `membership` -> `profile`, inserts idempotently only if eligible, `404` otherwise).
  - `DELETE /api/v1/companies/{companyId}/shortlist/{profileId}` (`204 No Content`, bodyless `requireEmptyBody`, set subtraction strictly scoped to `companyId` with zero cross-company or profile disclosure).
  - `GET /api/v1/companies/{companyId}/profiles/{profileId}` (`discovery` module, `200 OK Projection`, live company/membership + profile eligibility check in `REPEATABLE_READ`, `404` otherwise, `SUPPORTED` `SKILL` facts only).

### 3.2 Frontend (`R4` & `R5` in `RecruiterWorkspace`)
- Add `RecruiterPipelinePanel.tsx` showing company dashboard counts, job & stage filtered paginated application queue, expandable stage history, D1 frozen read-only badge, legal-edge manual stage buttons reusing stable `commandId` across transient retries, `409 REVISION_CONFLICT` / `APPLICATION_HISTORY_FROZEN` reload recovery, and filter-revert error handling.
- Add `RecruiterShortlistPanel.tsx` showing paginated eligible shortlisted candidate projections, manual profile inspection (`GET /companies/{companyId}/profiles/{profileId}`), add-to-shortlist (`PUT`), and remove-from-shortlist (`DELETE`), with explicit separation from application stages.

## 4. Mandatory Quality & Acceptance Gates
1. `python -I -B docs/coordination/tasks/TG-021/verify.py` exits `0`.
2. `gitleaks git . --config .gitleaks.toml --redact --no-banner` exits `0` (`0` leaks).
3. Java 21 `mvn.cmd -o -B test` passes `100%`.
4. Live PostgreSQL 18 `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` passes `100%` (including `RecruitmentPipelineIT` with two-connection competing recruiter stage transitions, replay after later transition & after D1 revocation, D1 freeze before & after purge, opt-out vs shortlist/direct-projection revocation vs manual stage preservation, and cross-company isolation).
5. Frontend `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` pass `100%`.
6. Independent adversarial `research` subagent review completes with `0` open `CRITICAL`/`HIGH`/`MEDIUM` findings (`REVIEW_PASS`).
7. `USD 0.00` spend, zero secrets committed, zero frozen baseline modifications.

# TG-025 — Persistent Processing Jobs, Stage 1 Screening Worker, Human Review Queue & Resubmission UI

- **Task ID:** `TG-025` (Milestone `M4.1` — Document Ingestion, Phase 4 `3/7`)
- **Brief Version:** `v1.0.0` (`2026-12-02`)
- **Authority:** Standing Product Owner Roadmap Authority (`Full Autonomous Development — Final Acceptance Only`) + `CR-001` Master Project Update V2.0 (`fcd081c`) + Option 2 Temporary Implementation Delegation (Codex weekly cooldown until `2026-12-07T00:49:00+07:00`)
- **Baseline:** `TG-024 v0.3.0 ACCEPTED` (`726059d`, `24/58`, Phase 4 `2/7`, Flyway `V1`–`V7`, `USD 0.00` / `USD 100.00` cap)
- **Budget Ceiling:** `USD 0.00` incremental spend for this task (local processing + PostgreSQL only; mock AI default intact).

---

## 1. Objective

Implement the durable PostgreSQL-backed **Persistent Processing & Stage 1 Screening Worker** (`FR-08`, `FR-26`–`FR-30`, `TG-005`, `TG-007`, `ADR-014`, `ADR-016`), the **V2.0 Stage 1 Screening, Human Review Queue & Recruiter Job Screening Summary HTTP endpoints** (`API-CONTRACT-V2-ADDENDUM.md`), and the **Figma `v0.2.0`-consistent Candidate `C3`, Recruiter `R1`/`R2`, and Admin `A2` UI extensions** (`UI-UX-SPEC-V2-ADDENDUM.md`), strictly preserving the acyclic 7-module DAG and `USD 0.00` mock default.

---

## 2. Requirements & Design Contracts

1. **Durable Worker & Lease / Generation / Backoff Semantics (`Resumes` — `TG-007`):**
   - `ProcessingJobProperties` (`app.processing.*`): `schedulerEnabled=true`, `pollIntervalMs=5000`, `leaseSeconds=120`, `maxAttempts=3`, `batchSize=2` (one claim per free parser slot).
   - **Expired Lease Reclamation & Revocation Sweep:** Reclaim `state = 'PROCESSING' AND lease_until <= clock_timestamp()` via `FOR UPDATE OF pj SKIP LOCKED` in short transactions (cancelling revoked resumes/profiles, marking terminal `FAILED / ATTEMPTS_EXHAUSTED` + `PROCESSING_FAILED` (`retry_eligible=false`) when `attempts >= maxAttempts`, otherwise transitioning to `PENDING` with incremented `generation` and deterministic backoff).
   - **Claim:** Claim due `PENDING` jobs (`attempts < maxAttempts`, `next_attempt_at IS NULL OR next_attempt_at <= clock_timestamp()`, live non-revoked resume & profile) via `FOR UPDATE OF pj SKIP LOCKED`, incrementing `generation` and `attempts` and setting DB-clock `lease_until = clock_timestamp() + make_interval(secs => leaseSeconds)`. Zero I/O inside SQL transactions.
   - **Deterministic `TG-007` Backoff:** Attempt 1 -> `5000 ms`, Attempt 2 -> `10000 ms`, plus `0..1000 ms` from the first two unsigned bytes of `SHA-256(jobId + ":" + attempt) % 1001`.
   - **Fenced Publication (strict `TG-005` lock order):** Run `Stage1ScreeningEvaluator` (plus optional `Stage2ExtractionHook` SPI for `TG-026`/`TG-027`) outside SQL locks. At publish time lock `profile FOR SHARE -> resume FOR SHARE -> processing_job FOR UPDATE -> cv_screening_result FOR UPDATE`; verify live non-revoked profile/resume, matching `source_revision`, `state = 'PROCESSING'`, exact `generation`, and `lease_until > clock_timestamp()`. Re-verify `duplicate_of_resume_id` under `profile FOR SHARE` if non-null so concurrent revocations never cause stale duplicate pointers or FK errors. If any fence fails (deleted, cancelled, superseded lease), abort cleanly with zero writes and never recreate purged data.
   - **Human-Approved Re-Enqueued Jobs:** When `cv_screening_result.review_decision = 'APPROVE_FOR_STAGE2'` and `screening_status = 'VALID'`, do NOT overwrite Admin's override back to `NEEDS_REVIEW`; invoke `Stage2ExtractionHook` and publish `COMPLETED` cleanly under fence.
   - **Scheduler:** `ProcessingJobScheduler` (`@Scheduled(fixedDelayString = "${app.processing.poll-interval-ms:5000}")`, `@ConditionalOnProperty(name = "app.processing.scheduler-enabled", havingValue = "true", matchIfMissing = true)`).
2. **Acyclic `shared.ports` SPIs & V2.0 HTTP Endpoints (`API-CONTRACT-V2-ADDENDUM.md`):**
   - Register routes in `RoutePolicy.java` (`401 -> 403 -> 409 -> 404` + `Cache-Control: no-store`):
     - `GET /api/v1/resumes/{resumeId}/screening` (`Guard.Self`) -> `200 ScreeningView` (same-profile non-revoked `duplicateOfResumeId` only; zero raw CV download/paths).
     - Additive nullable `screeningStatus` field on `ResumeView` (`GET /api/v1/resumes`, `GET /api/v1/resumes/{resumeId}`, `POST /api/v1/resumes`) while preserving all 6 existing fields (`resumeId`, `uploadedAt`, `byteSize`, `processingJobId`, `mediaType`, `state`).
     - `GET /api/v1/admin/screening/summary` (`Guard.Admin`) -> `200 ScreeningSummary` (latest `processing_version` non-revoked resumes only; all 8 statuses present; median duration).
     - `GET /api/v1/admin/screening/review-queue` (`Guard.Admin`) -> `200 Page<ScreeningReviewItem>` (optional validated `status` filter; HMAC keyset cursor matching `cv_screening_review_queue` partial index; pseudonymized `profileRef` via `AuditEventRecorder.opaqueToken`).
     - `POST /api/v1/admin/screening/{resumeId}/decision` (`Guard.Admin`) -> `200 ScreeningReviewItem` (requires `expectedProcessingJobId` optimistic lock -> `409 REVISION_CONFLICT`, `decision` in `{APPROVE_FOR_STAGE2, CONFIRM_NON_ELIGIBLE}`, closed-allowlist `reasonCode`, zero free-text note; atomic `audit_event`; fail-closed `409 INVALID_STATE` if `APPROVE_FOR_STAGE2` is attempted on `QUARANTINED`/`INVALID_FILE`/`PROCESSING_FAILED` or missing `normalized_text_sha256`; re-enqueues bounded `v_{n+1}` `PENDING` job on `APPROVE_FOR_STAGE2`; NEVER mutates any `application.stage`).
     - `GET /api/v1/companies/{companyId}/jobs/{jobId}/screening-summary` (`Guard.Company`) -> `200 JobScreeningSummary` (`totalApplications == validEligibleApplicantCount + pendingOrReviewCount + nonEligibleOrDetachedCount`; zero private profile or cross-candidate duplicate disclosure).
   - Shared ports (`ScreeningAdminPort`, `ProfileScreeningSummaryPort` in `shared.ports`) preserve the strict acyclic 7-module DAG.
3. **Frontend V2.0 UI Extensions (`UI-UX-SPEC-V2-ADDENDUM.md`, Figma `v0.2.0` Tokens, WCAG 2.2 AA):**
   - `StatusBadge.tsx`: add all 8 `ScreeningStatus` chips using solid Figma `v0.2.0` tokens.
   - `C3` (`CandidateResumesPanel.tsx`): display `screeningStatus` badge alongside `state`, **"Inspect screening"** detail drawer/panel (`GET /resumes/{resumeId}/screening`) showing redacted `evidenceSummary`, **"Document readability score (not hiring score)"**, closed `reasonCodes`, non-accusatory `DUPLICATE` reuse notice, and **"Upload revised synthetic CV"** action focusing `#resume-file-input` for non-eligible/reviewable documents.
   - `R1`/`R2` (`RecruiterWorkspace.tsx`): compact **Job Screening Summary Strip** per authorized job (`GET /companies/{companyId}/jobs/{jobId}/screening-summary`) with company/job async sequence fencing.
   - `A2` (`AdminModerationWorkspace.tsx`): **Stage 1 Screening Telemetry & Human Review Queue** section (`GET /admin/screening/summary`, `GET /admin/screening/review-queue`, `POST /admin/screening/{resumeId}/decision`) with status filter, pagination, action-matched `ReasonCode` selector, and atomic audit refresh.

---

## 3. Out of Scope (Deferred to Scheduled Tasks)

- Mock/OpenAI Stage 2 LLM provider client (`TG-026`).
- Stage 2 structured output & quote-to-code-point evidence validator + `C4` Evidence Inspector (`TG-027`).
- Versioned skill taxonomy normalization (`TG-028`) and USD 100 AI usage admin ledger endpoints (`TG-029`).

---

## 4. Verification & Acceptance Criteria

- Unit tests verifying deterministic `TG-007` SHA-256 backoff formula, closed-enum `reasonCode` & `ScreeningDecision` validation, and `ProcessingJobProperties` bounds.
- Live PostgreSQL 18 integration test (`PersistentProcessingAndScreeningIT`, `@Tag("postgres-it")`) verifying:
  - End-to-end claim -> local Stage 1 parse -> `COMPLETED` + `VALID` (`stage2Eligible=true`) and `DUPLICATE` (`COMPLETED` + `DUPLICATE` + `duplicateOfResumeId` for same owner, zero cross-owner disclosure).
  - Scan-only PDF -> `FAILED / SCAN_ONLY_UNSUPPORTED` + `INVALID_FILE` (`stage2Eligible=false`).
  - Expired lease reclamation (`lease_until <= clock_timestamp()`) -> generation increment + backoff retry + stale worker generation fence (late worker with old generation cannot overwrite!) + terminal `ATTEMPTS_EXHAUSTED` after 3 attempts.
  - Concurrent deletion/cancellation fence (cancelled/revoked resume is never published or recreated by an in-flight worker).
  - Admin human review queue pagination, `409 REVISION_CONFLICT` on stale `expectedProcessingJobId`, fail-closed `409 INVALID_STATE` blocking `APPROVE_FOR_STAGE2` on `QUARANTINED`/`INVALID_FILE`, valid `APPROVE_FOR_STAGE2` re-enqueuing `v2` + worker completing `v2` without overwriting Admin's `VALID` override + atomic `audit_event`, `CONFIRM_NON_ELIGIBLE` + atomic `audit_event`, zero mutation of `application.stage`, and RBAC isolation (`CANDIDATE`/`RECRUITER` -> `403` on `/admin/screening/**`, wrong recruiter -> `403`/`404` on `/companies/{id}/jobs/{id}/screening-summary`).
  - Recruiter `GET /companies/{companyId}/jobs/{jobId}/screening-summary` exact counts across valid, pending/review, non-eligible, and D1-detached applications.
- Frontend Vitest coverage for `C3` screening inspection & resubmission focus, `R1`/`R2` job screening summary strip, and `A2` review queue decision + conflict handling + `tsc --noEmit` + `vite build`.
- All existing Maven unit (`>= 75`), live PostgreSQL 18 IT (`>= 29`), Vitest (`>= 57`), `TG-025/verify.py`, acyclic DAG, and Gitleaks (`0` leaks) PASS + independent adversarial `research` review `REVIEW_PASS`.

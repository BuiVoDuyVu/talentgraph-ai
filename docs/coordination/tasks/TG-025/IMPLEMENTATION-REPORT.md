# TG-025 Implementation Report

- **Task:** `TG-025` — Persistent Processing Jobs, Stage 1 Screening Worker, Human Review Queue & Resubmission UI (`M4.1`, Phase 4 `3/7`)
- **Artifact Version:** `v0.2.0 · ACCEPTED` (`2026-12-02`)
- **Brief Version:** `v1.0.0` ([TASK-BRIEF.md](TASK-BRIEF.md))
- **Branch:** `feature/TG-025-persistent-processing-jobs` (off `TG-024` `726059d`)
- **Recorded Incremental Spend:** `USD 0.00` (local PostgreSQL & Java worker only; mock AI default intact; project lifetime spend `USD 0.00` / `USD 100.00`)

---

## 1. Deliverables Implemented

1. **Durable PostgreSQL-Backed Worker & Lease/Generation/Backoff Engine (`Resumes`):**
   - `ProcessingJobProperties` (`app.processing.*` in `application.yml`): validated `schedulerEnabled=true`, `pollIntervalMs=5000`, `leaseSeconds=120`, `maxAttempts=3`, `batchSize=2`.
   - `ProcessingJobWorker`: short `FOR UPDATE OF pj SKIP LOCKED` expired-lease reclamation (`lease_until <= clock_timestamp()`), revoked-pending sweep, due-job claiming (`generation++`, `attempts++`, DB-clock `120s` lease), exact `TG-007` SHA-256 deterministic backoff (`5000/10000 ms + (firstTwoUnsignedBytes % 1001)`), zero SQL locks during file I/O & parsing, canonical `TG-005` lock order (`profile FOR SHARE -> resume FOR SHARE -> processing_job FOR UPDATE -> cv_screening_result FOR UPDATE`) with generation/lease/source-revision/revocation fencing at publish, live duplicate-target re-verification under `profile FOR SHARE`, preservation of Admin `APPROVE_FOR_STAGE2` overrides on `v2` execution, and clean `Stage2ExtractionHook` SPI for `TG-026`/`TG-027`.
   - `ProcessingJobScheduler`: 5-second `@Scheduled` poller gated by `app.processing.scheduler-enabled` (disabled cleanly in isolated tests).
2. **Acyclic `shared.ports` SPIs & V2.0 HTTP Endpoints (`API-CONTRACT-V2-ADDENDUM.md`):**
   - Added `ScreeningAdminPort` & `ProfileScreeningSummaryPort` under `shared.ports` keeping the 7-module DAG strictly acyclic.
   - Registered all 5 new routes in `RoutePolicy.java` (`401 -> 403 -> 409 -> 404`, `Cache-Control: no-store`, zero raw CV download per `A2`).
   - Added `GET /api/v1/resumes/{resumeId}/screening` (`Self`, same-profile non-revoked `duplicateOfResumeId` only) and backward-compatible additive `screeningStatus` on `ResumeView`.
   - Added `GET /api/v1/admin/screening/summary`, `GET /api/v1/admin/screening/review-queue` (HMAC keyset cursor + status filter + pseudonymized `profileRef`), and `POST /api/v1/admin/screening/{resumeId}/decision` (strict `expectedProcessingJobId` optimistic lock, closed-allowlist `reasonCode`, zero free-text `note`, fail-closed `409 INVALID_STATE` blocking `APPROVE_FOR_STAGE2` on `QUARANTINED`/`INVALID_FILE`/unparsed files, atomic `audit_event`, bounded `v_{n+1}` re-enqueue, zero `application.stage` mutation).
   - Added `GET /api/v1/companies/{companyId}/jobs/{jobId}/screening-summary` (`Company`, aggregate counts only).
3. **Frontend V2.0 UI Extensions (`UI-UX-SPEC-V2-ADDENDUM.md`, Figma `v0.2.0` Tokens):**
   - Extended `StatusBadge.tsx` and `lib/api/types.ts` with all 8 `ScreeningStatus` chips using solid Figma `v0.2.0` tokens.
   - Extended `C3` (`CandidateResumesPanel.tsx`): `screeningStatus` badge, **Inspect screening** panel with **"Document readability score (not hiring score)"**, closed `reasonCodes`, non-accusatory `DUPLICATE` reuse notice, and **"Upload revised synthetic CV"** focus helper.
   - Extended `R1`/`R2` (`RecruiterWorkspace.tsx`): compact **Job Screening Summary** strip with company-switch async sequence fencing.
   - Added `A2` (`AdminScreeningPanel.tsx` in `AdminModerationWorkspace.tsx`): Stage 1 telemetry cards, filterable paginated human review queue, action-matched `ReasonCode` selectors, disabled Stage 2 approval for `QUARANTINED`/unparsed files, and atomic audit trail refresh.

---

## 2. Round 1 Finding Dispositions (`v0.1.0` -> `v0.2.0`)

All 11 Round 1 findings (`3 HIGH`, `6 MEDIUM`, `2 LOW`) from isolated adversarial reviewer `b4c6a847` have been remediated:

| Finding | Severity | Disposition | Concrete Implementation |
|---|---|---|---|
| `HIGH-1` | HIGH | **FIXED** | Updated `ScreeningService.classifyLatestByProfileIds` `has_pending` predicate to require `(screening_status IN ('NEEDS_REVIEW', 'SUSPECTED_SPAM') AND human_review_required = TRUE AND review_decision IS NULL)` alongside `PENDING_SCREENING` and retryable `PROCESSING_FAILED`, so confirmed non-eligible `NEEDS_REVIEW` shifts immediately to `nonEligibleOrDetachedCount` while unreviewed `SUSPECTED_SPAM` counts as `pendingOrReviewCount`. Added live PostgreSQL 18 regression test in `PersistentProcessingAndScreeningIT`. |
| `HIGH-2` | HIGH | **FIXED** | Upgraded `ScreeningService.decideScreeningUnderLock` resume lock from `FOR SHARE` to `FOR NO KEY UPDATE` (preserving `TG-005` order without blocking sibling FK `FOR KEY SHARE` checks), serializing concurrent Admin decisions before `processing_job` lookup and `processing_version + 1` allocation. Added live 2-thread concurrency race test in `PersistentProcessingAndScreeningIT` verifying deterministic `{200, 409 REVISION_CONFLICT}`. |
| `HIGH-3` | HIGH | **FIXED** | Added distinct-namespace per-profile advisory lock (`pg_advisory_xact_lock(hashtextextended('tg-stage1-publish:' || profileId, 0))`) before `profile FOR SHARE` in `ProcessingJobWorker.publishOutcomeUnderLock`, verified duplicate target is both non-revoked AND latest-version `VALID`, re-checked owner duplicates even when initially null to serialize concurrent identical uploads, and re-enqueued `PENDING` without consuming an attempt if mid-flight duplicate-target revocation flips `DUPLICATE -> VALID` while a `Stage2ExtractionHook` is active. |
| `MEDIUM-1` | MEDIUM | **FIXED** | Declared `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)` on `AdministrationService.getScreeningSummary` and `listScreeningReviewQueue` so multi-query summary telemetry executes in a single MVCC snapshot. |
| `MEDIUM-2` | MEDIUM | **FIXED** | Added `JOIN profile p ON p.id = r.profile_id AND p.revoked_at IS NULL` in `ScreeningService.getScreeningSummary`, `listReviewQueue`, and `classifyLatestByProfileIds`, and `LEFT JOIN profile p` revoked-profile defense-in-depth in `PipelineService.getJobScreeningSummary`. |
| `MEDIUM-3` | MEDIUM | **FIXED** | Added `generation = generation + 1` on retry/exhausted transitions in `ProcessingJobWorker.publishOutcomeUnderLock`; split `reclaimExpiredLeases()` into two separate short transactions updating `processing_job` (unsigned `id ASC`) strictly before `cv_screening_result` (`processing_job_id ASC`); updated `ResumeService.revokeAllForProfileUnderLock` to table-by-table `resume -> processing_job (id ASC) -> cv_screening_result (processing_job_id ASC)`; wrapped per-job execution in `pollOnce()` with `try/catch (RuntimeException)` isolation. |
| `MEDIUM-4` | MEDIUM | **FIXED** | Added the 8-status `countsByStatus` breakdown list (`aria-label="Stage 1 counts by screening status"`) using `StatusBadge` + `font-mono` counts in `AdminScreeningPanel.tsx`, and replaced `busyResumeId` with `busyAction: { resumeId, decision } | null` so only the clicked action button spins. |
| `MEDIUM-5` | MEDIUM | **FIXED** | Incremented `jobsSeqRef` & `summarySeqRef` and cleared `screeningSummaries`, `loadingSummaryJobId`, and `jobsLoading` inside both `createCompany()` and `loadCompanies()`'s empty `else` branch in `RecruiterWorkspace.tsx`. |
| `MEDIUM-6` | MEDIUM | **FIXED** | Updated `CandidateResumesPanel.inspectScreening()` to refresh `processingJobId` alongside `screeningStatus`, added `SUSPECTED_SPAM` to `needsResubmission`, and replaced `<div aria-label="Screening reason codes">` with semantic `<ul aria-label="Screening reason codes">` + `<li>` items. |
| `LOW-1` | LOW | **FIXED** | Added `@DefaultValue` annotations on `ProcessingJobProperties`, injected `ParserProperties.ruleVersion()` into `ResumeService` and `ProcessingJobWorker`, and preserved the appended human-review code as element 16 in `ScreeningService.appendReasonCode()`. |
| `LOW-2` | LOW | **FIXED** | Included `deletingResumeId !== null` in `CandidateResumesPanel` `<Card aria-busy>`, displayed same-profile short `duplicateOfResumeId` in the non-accusatory duplicate notice, and added inline **"Reload review queue"** recovery on `409 REVISION_CONFLICT` in `AdminScreeningPanel.tsx`. |

---

## 3. Verification Summary (`v0.2.0`)

- `mvn.cmd -o -B test`: **78/78 PASS** (`ProcessingJobWorkerUnitTest` 3/3 + all 75 prior unit/MockMvc tests).
- `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='`: **32/32 PASS** on live PostgreSQL 18 (`PersistentProcessingAndScreeningIT` 3/3 including live 2-thread concurrent Admin `FOR NO KEY UPDATE` race `{200, 409 REVISION_CONFLICT}` and `CONFIRM_NON_ELIGIBLE` `NEEDS_REVIEW` summary shift, plus all 29 prior live ITs).
- `npm.cmd run typecheck && npm.cmd test && npm.cmd run build`: **60/60 Vitest PASS** (`13/13` files including `ScreeningUi.test.tsx`), `tsc --noEmit` clean, `vite build` clean (`bg-surface`, `bg-surface-subtle`, `bg-emerald-soft`, `bg-warning-soft`, `bg-error-soft`, `bg-lavender`, `:focus-visible` verified in compiled CSS).
- `TG-025/verify.py`, `test_scheduler.py`, and `gitleaks protect --staged`: verified clean (`0` leaks, `6/6` frozen Phase 1 SHA-256 baselines intact, acyclic 7-module DAG intact).

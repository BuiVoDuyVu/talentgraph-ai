# TG-025 Independent Adversarial Review Report

- **Task:** `TG-025` — Persistent Processing Jobs, Stage 1 Screening Worker, Human Review Queue & Resubmission UI (`M4.1`, Phase 4 `3/7`)
- **Reviewed Artifact Version:** `v0.2.0` (`2026-12-02`)
- **Branch:** `feature/TG-025-persistent-processing-jobs` (off `TG-024` `726059d`)
- **Reviewer:** Isolated read-only adversarial `research` subagent (`b4c6a847-0daa-4633-9e97-721233cbbc38`)
- **Final Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL, `0` HIGH, `0` MEDIUM, `0` LOW)

---

## 1. Audit Summary Across Rounds

- **Round 1 (`v0.1.0` -> `CHANGES_REQUESTED`):** Identified 11 findings (`3 HIGH`, `6 MEDIUM`, `2 LOW`) covering `classifyLatestByProfileIds` confirmed-non-eligible/spam-review classification, `resume FOR NO KEY UPDATE` concurrent Admin decision serialization, serialized same-profile publish duplicate parity & Stage 2 re-enqueue guard, `REPEATABLE_READ` propagation on Admin summary/queue, `profile.revoked_at` defense-in-depth, table-by-table reclaim/revoke lock ordering & generation bumps, `A2` `countsByStatus` & isolated button spinners, `RecruiterWorkspace` company-switch sequence fencing, `C3` `processingJobId` sync / `SUSPECTED_SPAM` CTA / semantic `<ul>`, `@DefaultValue`/`ruleVersion`/`appendReasonCode`, and `C3`/`A2` polish.
- **Round 2 (`v0.2.0` -> `REVIEW_PASS`):** Verified **11/11 Round 1 findings CLOSED** with **0 open findings and 0 regressions**, confirming deadlock-free canonical `TG-005` lock ordering across all 6 interacting write paths, strict acyclic 7-module DAG, `A2` non-disclosure, and Figma `v0.2.0` / WCAG 2.2 AA compliance.

---

## 2. Finding Closure Ledger (`11/11 CLOSED`)

| ID | Round | Severity | Summary | Status |
|---|---|---|---|---|
| `HIGH-1` | R1 | HIGH | `classifyLatestByProfileIds` accurately separates confirmed non-eligible `NEEDS_REVIEW` (`nonEligibleOrDetachedCount`) from unreviewed `NEEDS_REVIEW`/`SUSPECTED_SPAM` (`pendingOrReviewCount`) | **CLOSED (R2)** |
| `HIGH-2` | R1 | HIGH | `resume FOR NO KEY UPDATE` serializes concurrent Admin decisions before latest `processing_job` lookup & `processing_version + 1` allocation (`{200, 409 REVISION_CONFLICT}` verified under 2-thread race) | **CLOSED (R2)** |
| `HIGH-3` | R1 | HIGH | Distinct-namespace per-profile publish advisory lock + live latest-version `VALID` duplicate re-verification + concurrent identical-upload serialization + Stage 2 re-enqueue if mid-flight target revocation flips `DUPLICATE -> VALID` | **CLOSED (R2)** |
| `MEDIUM-1` | R1 | MEDIUM | `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)` on `AdministrationService.getScreeningSummary` and `listScreeningReviewQueue` | **CLOSED (R2)** |
| `MEDIUM-2` | R1 | MEDIUM | `profile.revoked_at IS NULL` defense-in-depth across `ScreeningService` reads and `PipelineService.getJobScreeningSummary` | **CLOSED (R2)** |
| `MEDIUM-3` | R1 | MEDIUM | `generation = generation + 1` on retry/exhaustion, two-transaction unsigned-UUID-ordered `reclaimExpiredLeases()`, table-by-table `revokeAllForProfileUnderLock()`, and per-job exception isolation in `pollOnce()` | **CLOSED (R2)** |
| `MEDIUM-4` | R1 | MEDIUM | `A2` 8-status `countsByStatus` telemetry list (`StatusBadge` + `font-mono`) and `busyAction` isolated button spinners | **CLOSED (R2)** |
| `MEDIUM-5` | R1 | MEDIUM | `RecruiterWorkspace` sequence fencing & state reset on `createCompany()` and empty `loadCompanies()` | **CLOSED (R2)** |
| `MEDIUM-6` | R1 | MEDIUM | `C3` `processingJobId` sync on `inspectScreening()`, `SUSPECTED_SPAM` resubmission CTA, and semantic `<ul aria-label="Screening reason codes">` | **CLOSED (R2)** |
| `LOW-1` | R1 | LOW | `@DefaultValue` on `ProcessingJobProperties`, `ParserProperties.ruleVersion()` injection, and preserving `added` at slot 16 in `appendReasonCode()` | **CLOSED (R2)** |
| `LOW-2` | R1 | LOW | `deletingResumeId !== null` in `<Card aria-busy>`, same-profile short `duplicateOfResumeId` notice, and inline **"Reload review queue"** action on `409 REVISION_CONFLICT` | **CLOSED (R2)** |

---

## 3. Verified Quality Gates

- `mvn.cmd -o -B test`: **78/78 PASS** (`0` failures, `0` errors).
- `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='`: **32/32 PASS** on live PostgreSQL 18 (`BUILD SUCCESS`).
- Frontend `npm.cmd run typecheck && npm.cmd test && npm.cmd run build`: **60/60 Vitest PASS** (`13/13` files), `tsc --noEmit` clean, `vite build` clean.
- `TG-025/verify.py`, `test_scheduler.py`, and `gitleaks protect --staged`: verified clean (`0` leaks, `6/6` frozen Phase 1 SHA-256 baselines preserved, acyclic 7-module DAG intact, mock AI & `USD 100.000000` CI guard intact).

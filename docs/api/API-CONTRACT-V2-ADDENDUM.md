# TalentGraph AI — HTTP API Contract V2.0 Addendum

- **Version:** `2.0.0` (`2026-12-02`)
- **Authority:** Master Project Update V2.0 (`CR-001`) + [`ADRS-V2.md`](../architecture/ADRS-V2.md)
- **Companion Baseline:** Preserves frozen Phase 1 [`API-CONTRACT.md`](API-CONTRACT.md) byte-for-byte. All routes below inherit its exact `/api/v1` prefix, `Cache-Control: no-store`, `401 -> 403 -> 409 -> 404` guard order, error envelope, keyset pagination (`limit 1..100`), and **A2** prohibition on raw CV download routes.

---

## 1. Backward-Compatible Existing Endpoint Extensions

1. **`GET /api/v1/resumes` & `GET /api/v1/resumes/{resumeId}` (`TG-023` -> extended in `TG-025`):**
   - Preserve all existing fields (`resumeId`, `uploadedAt`, `byteSize`, `processingJobId`, `mediaType`, `state`).
   - Optionally expose additive nullable summary field `screeningStatus` (`PENDING_SCREENING | VALID | INVALID_FILE | QUARANTINED | DUPLICATE | SUSPECTED_SPAM | NEEDS_REVIEW | PROCESSING_FAILED`) once `TG-025` activates the screening worker.
2. **`GET /api/v1/admin/ai-usage` (`TG-029`):**
   - Reflects the updated `USD 100.000000` `projectCapUsd` ceiling (`V7`) and adds deterministic alert telemetry:
     - `utilizationPercent`: integer or fixed decimal string (`0.00`..`100.00`)
     - `alertLevel`: `NONE | ALERT_25 | ALERT_50 | ALERT_75 | ALERT_90 | HARD_STOP_100`
     - `hardStopActive`: boolean (`true` when `settled + held + dispatching + uncertain >= cap_usd` or `cap` unreconciled)
     - `averageCostPerScreenedResumeUsd`: `Usd` (string with 6 decimals; `"0.000000"` in mock mode)
     - `stage1AvoidedAiCalls`: nonnegative integer

---

## 2. New V2.0 Stage 1 Screening & Review Endpoints (`TG-025` / `TG-029`)

### Resumes (Candidate Self-Inspection)

| Method | Path | Guard | Input | Success | Additional Error Codes | FR |
|---|---|---|---|---|---|---|
| `GET` | `/resumes/{resumeId}/screening` | `Self` | — | `200 ScreeningView` | `INVALID_STATE`, `NOT_FOUND` | `FR-24`–`FR-28` |

### Administration (Monitoring & Human Review Queue)

| Method | Path | Guard | Input | Success | Additional Error Codes | FR |
|---|---|---|---|---|---|---|
| `GET` | `/admin/screening/summary` | `Admin` | — | `200 ScreeningSummary` | `ROLE_DENIED` | `FR-28`, `FR-29` |
| `GET` | `/admin/screening/review-queue` | `Admin` | `PageArgs`, `status?` | `200 Page<ScreeningReviewItem>` | `ROLE_DENIED`, `INVALID_VALUE` | `FR-29` |
| `POST` | `/admin/screening/{resumeId}/decision` | `Admin` | `ScreeningDecisionInput` | `200 ScreeningReviewItem` | `ROLE_DENIED`, `NOT_FOUND`, `REVISION_CONFLICT`, `INVALID_STATE`, `INVALID_VALUE` | `FR-29`, `FR-30` |

### Recruitment (Scoped Valid-CV Summary on Authorized Applications — `TG-025`/`TG-034`)

| Method | Path | Guard | Input | Success | Additional Error Codes | FR |
|---|---|---|---|---|---|---|
| `GET` | `/companies/{companyId}/jobs/{jobId}/screening-summary` | `Company` | — | `200 JobScreeningSummary` | `ROLE_DENIED`, `NOT_FOUND` | `FR-28`, `FR-32` |

> **Strict Privacy & Multi-Tenant Rules:**
> - **Zero raw CV download:** None of these routes return object keys, file paths, raw PDF/DOCX bytes, or unredacted full resume text.
> - **Zero cross-owner duplicate disclosure:** `duplicateOfResumeId` is ONLY returned to the owning candidate (`Self`) when both resumes belong to the same `profile_id` and neither is revoked. Admin/Recruiter views NEVER receive cross-profile duplicate links.
> - **No automatic candidate rejection:** `POST /admin/screening/{resumeId}/decision` ONLY approves a document for Stage 2 processing (`APPROVE_FOR_STAGE2` -> `VALID`, `stage2Eligible=true`, re-enqueuing a bounded processing attempt if not revoked) or confirms document non-eligibility (`CONFIRM_NON_ELIGIBLE` -> retains non-eligible status and prompts candidate resubmission). It NEVER mutates any `application.stage`.

---

## 3. V2.0 Wire Shapes

```text
ScreeningStatus = PENDING_SCREENING | VALID | INVALID_FILE | QUARANTINED | DUPLICATE | SUSPECTED_SPAM | NEEDS_REVIEW | PROCESSING_FAILED
ConfidenceLevel = HIGH | MEDIUM | LOW
ScreeningDecision = APPROVE_FOR_STAGE2 | CONFIRM_NON_ELIGIBLE

ScreeningView = {
  resumeId: uuid,
  processingJobId: uuid,
  screeningStatus: ScreeningStatus,
  reasonCodes: string[],            // bounded safe enum/code list (max 16)
  evidenceSummary: string,          // redacted, safe candidate-facing explanation (max 500 chars; zero raw secrets/paths)
  qualityScore: int?,               // 0..100 document usability/processability ONLY (null until parsed)
  confidenceLevel: ConfidenceLevel,
  ruleVersion: string,
  processingDurationMs: int?,
  retryEligible: bool,
  humanReviewRequired: bool,
  stage2Eligible: bool,
  duplicateOfResumeId: uuid?,       // ONLY same-profile non-revoked match; null otherwise
  reviewedAt: instant?,
  updatedAt: instant
}

ScreeningReviewItem = {
  resumeId: uuid,
  processingJobId: uuid,
  profileRef: string,               // pseudonymized or scoped ID; zero private email/PII
  screeningStatus: ScreeningStatus,
  reasonCodes: string[],
  evidenceSummary: string,          // redacted summary only
  qualityScore: int?,
  confidenceLevel: ConfidenceLevel,
  ruleVersion: string,
  humanReviewRequired: bool,
  stage2Eligible: bool,
  reviewDecision: ScreeningDecision?,
  reviewReasonCode: string?,
  reviewedAt: instant?,
  updatedAt: instant
}

ScreeningDecisionInput = {
  expectedProcessingJobId: uuid,    // required optimistic concurrency token matching latest processing_job_id (409 REVISION_CONFLICT / INVALID_STATE on mismatch)
  decision: ScreeningDecision,      // APPROVE_FOR_STAGE2 | CONFIRM_NON_ELIGIBLE
  reasonCode: string                // required bounded governance code (e.g. HUMAN_VERIFIED_VALID, CONFIRMED_SPAM, CONFIRMED_UNSAFE); zero raw free-text stored per API-CONTRACT.md
}

ScreeningSummary = {
  countsByStatus: { [status: ScreeningStatus]: int },
  pendingHumanReviewCount: int,
  stage1BlockedOrReusedCount: int,
  stage2EligibleCount: int,
  medianProcessingDurationMs: int?
}

JobScreeningSummary = {
  jobId: uuid,
  totalApplications: int,
  validEligibleApplicantCount: int,
  pendingOrReviewCount: int,
  nonEligibleOrDetachedCount: int
}
```

---

## 4. Safe Stage 1 Reason Codes (Bounded Allowlist)

All `reasonCodes` stored in `cv_screening_result` and exposed over HTTP MUST come from a closed allowlist (zero arbitrary parser exceptions):

- File/Format: `UNSUPPORTED_FORMAT`, `CORRUPT_DOCUMENT`, `ENCRYPTED_DOCUMENT`, `ACTIVE_CONTENT_BLOCKED`, `ZIP_BOMB_LIMIT_EXCEEDED`, `OVERSIZED_DOCUMENT`, `SCAN_ONLY_UNSUPPORTED`
- Content/Readability: `EMPTY_OR_UNREADABLE_TEXT`, `VERY_LOW_TEXT_VOLUME`, `REPEATED_GARBAGE_TEXT`, `NON_RESUME_DOCUMENT`, `KEYWORD_STUFFING_SUSPECTED`, `SPAM_OR_ADVERTISING_PATTERN`, `PROMPT_INJECTION_SIGNAL`
- Duplication: `EXACT_BINARY_DUPLICATE`, `EXACT_NORMALIZED_TEXT_DUPLICATE`, `NEAR_DUPLICATE_REVISION`
- Positive/Review: `LEGITIMATE_RESUME_VERIFIED`, `MULTILINGUAL_EDGE_CASE_REVIEW`, `SHORT_OR_JUNIOR_REVIEW`, `HUMAN_APPROVED_FOR_STAGE2`, `HUMAN_CONFIRMED_NON_ELIGIBLE`, `TRANSIENT_PARSER_TIMEOUT`

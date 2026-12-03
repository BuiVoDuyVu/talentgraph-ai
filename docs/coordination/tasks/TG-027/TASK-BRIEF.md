# TG-027 — Stage 2 Structured Outputs, Quote-to-Code-Point Evidence Validator & C4 Evidence Inspector

- **Task ID:** `TG-027` (Milestone `M4.2` — AI Extraction & Usage Governance, Phase 4 `5/7`)
- **Brief Version:** `v1.0.0` (`2026-12-03`)
- **Author:** Antigravity (Technical Lead & Independent Reviewer)
- **Execution Lead:** Codex (Senior Software Engineer — Backend, Frontend/UI, Testing, Official Records & Git) with Antigravity Independent Adversarial Review
- **Authority:** Standing Product Owner Roadmap Authority (`Full Autonomous Development — Final Acceptance Only`) + `CR-001` Master Project Update V2.0 (`fcd081c`) + `AGENTS.md` Project Engineering Standards
- **Predecessor:** `TG-026 v0.2.1` (`REVIEW_PASS` on `feature/TG-026-ai-provider-integration`, awaiting Codex acceptance commit `26/58`)
- **Budget Ceiling:** `USD 0.00` incremental external spend (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, zero live external API calls).

---

## 1. Objective

Implement the Stage 2 **Structured Output Validator, Verbatim Quote-to-Code-Point Evidence Resolver, Committed Extraction Read API, and `C4` Evidence Inspector UI** (`FR-02`, `FR-09`, `FR-10`, `FR-30`, `TG-005`, `TG-006`, `TG-007`, `TG-010`, `ADR-014`, `ADR-015`):
1. Wire `Stage2ExtractionHook` inside `Resumes` to invoke `ExtractionProviderPort` **strictly** for Stage-1-eligible (`VALID` or Admin-approved) synthetic resumes, passing both mock and future gated provider outputs through the **exact same server-side validator**.
2. Enforce strict closed-object JSON parsing, verbatim quote-to-offset resolution against the immutable normalized source text and PII mask spans, protected-attribute & embedded-instruction defense, and atomic `extraction` persistence under `ProcessingJobWorker`'s fenced publish transaction.
3. Expose `GET /api/v1/resumes/{resumeId}/extraction` (`Self` guard; `409 EXTRACTION_PENDING`, `409 INVALID_STATE`, `404 NOT_FOUND`, `200 Extraction`).
4. Deliver the Figma `v0.2.0` dark `navy-deep` **`C4` Evidence Inspector UI** integrated with `C3` Resume Upload & `C2` Profile Facts (`ACCEPT_FROM_CV` and `KEEP_INDEPENDENTLY` D2 provenance actions).

---

## 2. Backend Requirements & Design Contracts (`Resumes` + `shared.ports`)

### 2.1 Strict Provider Output Parser & Guard (`TG-007` lines 39–114)
- Parse raw provider JSON (`<= 32,768` UTF-8 bytes) strictly as **exactly one JSON object**:
  - **Reject duplicate JSON keys** (configure Jackson `StreamReadFeature.STRICT_DUPLICATE_DETECTION` or streaming parser check), unknown properties (`additionalProperties: false`), trailing tokens after the root object, invalid field types, malformed JSON, `suggestions.size() > 100`, `unknownFields.size() > 6`, duplicate values in `unknownFields`, or invalid `factType` enum values (`SKILL`, `EXPERIENCE`, `EDUCATION`, `PROJECT`, `CERTIFICATE`, `LANGUAGE`).
  - Whole-envelope structural violations, embedded instruction/action attempts, personal identifiers, or protected attributes (age, gender, ethnicity, religion, health) fail the entire extraction cleanly as terminal `FAILED / INVALID_EXTRACTION` (`retryEligible = false`) — **never** partially commit an unsafe envelope.
  - Never accept model-supplied `extractionId`, `sourceRevision`, `schemaVersion`, `promptVersion`, `modelVersion`, `taxonomyVersion`, `canonicalSkillId`, `ambiguityStatus`, or absence assertions (`CONFIRMED_MISSING`). Server assigns all trusted IDs and versions.

### 2.2 Verbatim Quote-to-Code-Point Offset Resolver (`TG-007` line 41)
- Given `normalizedText`, `RedactedWindow` (`windowText`, `baseOffsetCp`, `mergedMasks`), and each proposed suggestion `{factType, value, originalTerm, quote, lineIndex}`:
  - Validate `value` (`1..200` cp), `originalTerm` (`1..200` cp), `quote` (`1..512` cp), non-blank, zero `\u2588` mask characters, and **exact literal support** for both `value` and `originalTerm` inside `quote` (reject negation/unsupported proficiency/inference).
  - Search literal code points in `windowText`, **including overlapping occurrences**:
    - When `lineIndex == null`: search the entire `windowText`.
    - When `lineIndex != null`: require `0 <= lineIndex < windowLines.length` and search ONLY matches wholly within that LF-delimited line, keeping offsets relative to `windowText`.
  - Require **exactly ONE** match (`count == 1`). Never silently pick the first ambiguous hit!
  - Compute window-relative half-open code-point range `[winStartCp, winEndCp)` (`1 <= end - start <= 512`).
  - Add `baseOffsetCp` to obtain absolute `[absStartCp, absEndCp)` within `normalizedText` (`0 <= absStartCp < absEndCp <= normalizedCodePointLength`, `<= 100_000`).
  - Verify `redactedWindow.intersectsMask(absStartCp, absEndCp) == false`.
  - Slice `normalizedText` at `[absStartCp, absEndCp)` (converting code points to UTF-16 ONLY at slicing boundaries) and verify the slice equals `quote` **exact code-point-for-code-point**!
  - **Item-level entailment drop rule (`TG-007` line 41):** If an individual suggestion fails quote/ambiguity/mask/support checks, drop that item and add its `factType` to `unknownFields` (deduplicated). **If the model proposed >= 1 suggestion and ALL proposed items fail**, fail the entire extraction as `FAILED / INVALID_EXTRACTION`. A genuinely empty valid model response (`suggestions: []` with valid `unknownFields`) is permitted.

### 2.3 Server-Finalized Wire Envelope & Minimal `demo-1` Taxonomy Bridge
- Finalize the committed `extraction.payload_json` strictly conforming to the `TG-007` **Server-Finalized Extraction Wire Schema** (`schemaVersion = "extract-1"`, `extractionId = processingJobId`, `sourceRevision`, `promptVersion`, `modelVersion`, `taxonomyVersion`, `suggestions`, `unknownFields`), with `evidence: [{path: "/text", start: absStartCp, end: absEndCp}]` compatible with `ProfileService.evidencePathPresent` (`/suggestions/{i}/evidence/{j}`).
- **Taxonomy Bridge (clean boundary for `TG-028`):** Define a clean `SkillTaxonomyLookup` interface (expanded in `TG-028`) backed in `TG-027` by the exact 6-entry `TG-007` `demo-1` fixture (`Spring Framework`, `Spring Boot`, `Java`, `JavaScript`, `PostgreSQL`, `SQL`) using NFC/casefold/trim/single-space whole-term matching without cross-technology coercion (`Spring Framework != Spring Boot`, `Java != JavaScript`, `PostgreSQL != SQL`). For `factType == SKILL`: emit `taxonomyVersion = "demo-1"`, `ambiguityStatus = MAPPED | AMBIGUOUS | UNMAPPED`, and `canonicalSkillId` ONLY when `MAPPED` (else `null`). For non-`SKILL` types: `canonicalSkillId = null`, `taxonomyVersion = null`, `ambiguityStatus = null`.

### 2.4 Wiring `Stage2ExtractionHook` & `ProcessingJobWorker`
- Implement `Stage2ExtractionHook` in `Resumes` (`Stage2ExtractionService`) invoking `ExtractionProviderPort.extract(...)` (via `shared.ports`, preserving acyclic module DAG: `resumes -> [identity, shared]`, `aiusage -> [shared]`!).
- Enforce **Stage 1 eligibility gate**: `Stage2ExtractionHook` runs ONLY when Stage 1 produces `VALID` (or after Admin `APPROVE_FOR_STAGE2` re-enqueues processing).
- On **hard gate denial** (`response.gateDenied() == true`): immediately terminate job as terminal `FAILED / ATTEMPTS_EXHAUSTED` with zero backoff retries (`TG-007` line 379).
- On **transient provider failure** (`response.retryEligible() == true`): schedule retry via `ProcessingJobWorker` SHA-256 backoff while attempts remain, else `FAILED / ATTEMPTS_EXHAUSTED`.
- On **validation/permanent failure** (`INVALID_EXTRACTION`): terminate job immediately as `FAILED / INVALID_EXTRACTION` with zero retries.
- On **validated success**: inside `ProcessingJobWorker`'s fenced publish transaction (under `profile -> resume -> processing_job` lock order, verifying `PROCESSING`, `generation`, `source_revision`, `processing_version`, `lease_until > clock_timestamp()`, and live unrevoked profile/resume), atomically `INSERT INTO extraction (...) ON CONFLICT (processing_job_id) DO NOTHING` and transition `processing_job` to `COMPLETED`.

### 2.5 API Endpoint: `GET /api/v1/resumes/{resumeId}/extraction` (`TG-006`)
- Register route in `RoutePolicy.java` (`Self` / `CANDIDATE` only; `401` unauthenticated, `403 ROLE_DENIED` for `RECRUITER`/`ADMIN`).
- Enforce live owner profile + live unrevoked resume (`404 NOT_FOUND` if missing, foreign, or revoked).
- Inspect the resume's current/latest `processing_job` (or committed `extraction`):
  - If a validated `extraction` exists for the resume's completed job -> `200 OK` returning exact `TG-006` `Extraction` payload (never returning raw file bytes or unredacted PII).
  - If `processing_job.state` is `PENDING` or `PROCESSING` -> `409 EXTRACTION_PENDING`.
  - If `processing_job.state` is `FAILED` or `CANCELLED` (or Stage 1 ended non-eligible without extraction) -> `409 INVALID_STATE`.
- **Zero raw-file download route (`A2`)** and zero raw text/PII leakage in error responses or logs.

---

## 3. Frontend Requirements (`C4` Evidence Inspector — Figma `v0.2.0` + `UI-UX-SPEC-V2-ADDENDUM`)

- Build dark `navy-deep` **`C4` Evidence Inspector** component (`frontend/src/features/resumes/EvidenceInspectorPanel.tsx`) accessible directly from `C3` (`CandidateResumesPanel.tsx`) for resumes with Stage 1 `VALID` / completed extraction:
  - Display **Stage 1 eligibility banner** (`Stage 1 Quality Gate: VALID → Stage 2 Extraction Complete`) plus collapsed **Technical details** (`extractionId`, `schemaVersion`, `promptVersion`, `modelVersion`, `taxonomyVersion`, `sourceRevision`, `correlationId`).
  - Render validated suggestions grouped/labeled clearly with `factType`, `value`, `originalTerm`, `ambiguityStatus` badge (`MAPPED`, `UNMAPPED`, `AMBIGUOUS`), and exact `evidence` code-point range (`path: /text [start..end)`) — **never synthesize missing offsets** and **never render a raw CV download button**.
  - Render explicit `unknownFields` notice for categories lacking explicit evidence.
  - Wire explicit **D2 provenance controls** (`POST /api/v1/profile/facts` with current `expectedRevision`):
    - **`Accept from CV` (`ACCEPT_FROM_CV`)** forwarding `extractionId` and `evidencePath` (`/suggestions/{i}/evidence/0`) — disabled with clear adjacent reason for `UNMAPPED`/`AMBIGUOUS` skills (which lack a canonical skill UUID until `TG-028`/manual mapping) while offering **`Save independently` (`KEEP_INDEPENDENTLY`)** (omitting extraction/evidence fields cleanly!).
    - Handle `409 EXTRACTION_PENDING` (clear waiting state with manual Refresh button — no invented percentage bar!), `409 INVALID_STATE` (safe explanation + link to upload revised synthetic CV), and `409 REVISION_CONFLICT` (reload profile revision before retry).
    - Strict TypeScript (`0` `any`), WCAG 2.2 AA (`:focus-visible`, solid contrast-tested dark `navy-deep` surfaces, isolated per-suggestion `busyAction` loading states, keyboard operable, responsive `1440×960` & `390×844`).

---

## 4. Engineering Standards & Out of Scope

- Follow `AGENTS.md` engineering standards: single-purpose functions `< 30` lines where practical, `<= 2` nesting levels, early returns, named constants, strict TypeScript without `any`, complete Python type hints in `TG-027/verify.py`, Conventional Commits.
- **Out of Scope:** Full production multi-domain skill taxonomy asset & normalization expansion (`TG-028`), atomic transactional `project_budget -> budget_envelope -> cost_entry` holds/settlement & `A4` UI + Live Phase 4 Demo #3 (`TG-029`).
- **Immutability:** Zero edits to applied Flyway `V1`–`V7`, zero edits to the 6 frozen Phase 1 SHA-256 docs.

---

## 5. Verification & Acceptance Criteria

1. **Backend Unit Tests:**
   - Strict JSON parser rejects duplicate keys (`{"suggestions":[],"suggestions":[]}`), unknown properties, trailing tokens, `> 32 KiB`, `> 100` suggestions, `> 6` unknownFields, duplicate unknownFields, protected attributes, and model-supplied metadata/absence assertions.
   - Verbatim quote-to-offset resolver verifies: exact single match with `lineIndex` & `lineIndex=null`, overlapping occurrence detection (`"aba"` in `"ababa"` -> ambiguous -> dropped!), emoji/surrogate code-point slicing (`🧪 ████████████████████ uses SQL` -> `[28, 31)`), mask-span intersection rejection, `baseOffsetCp` addition, single-item drop into `unknownFields`, and all-proposed-items-failed -> `FAILED / INVALID_EXTRACTION`.
   - Minimal `demo-1` taxonomy bridge keeps `Spring Framework != Spring Boot`, `Java != JavaScript`, `PostgreSQL != SQL` distinct and nulls mapping fields for non-skill facts.
   - `Stage2ExtractionService` handles hard gate denial (`FAILED / ATTEMPTS_EXHAUSTED`, zero retry), transient provider failure (`retryEligible = true`), and permanent failure (`FAILED / INVALID_EXTRACTION`).
2. **Live PostgreSQL 18 Integration Tests (`@Tag("postgres-it")`):**
   - End-to-end synthetic PDF & DOCX upload -> `ProcessingJobWorker` runs Stage 1 `VALID` + Stage 2 mock extraction -> commits `extraction` row -> `GET /api/v1/resumes/{id}/extraction` returns `200 Extraction` with validated `/text` code-point spans -> `POST /api/v1/profile/facts` (`ACCEPT_FROM_CV`) succeeds with `/suggestions/{i}/evidence/0` and stores `EXTRACTION_ACCEPTED`!
   - `GET /resumes/{id}/extraction` returns `409 EXTRACTION_PENDING` while `PENDING`/`PROCESSING`, `409 INVALID_STATE` on `FAILED` (e.g. scan-only PDF), `404 NOT_FOUND` for foreign candidate or revoked resume, and `403 ROLE_DENIED` for Recruiter/Admin.
   - Resume deletion (`DELETE /resumes/{id}`) purges `extraction` and detaches source-linked facts while preserving `KEEP_INDEPENDENTLY` facts.
   - Admin `APPROVE_FOR_STAGE2` on a `NEEDS_REVIEW` resume triggers Stage 2 extraction cleanly on subsequent worker execution!
3. **Frontend Tests:** Vitest suite covering `C4` Evidence Inspector (`200` validated spans + `ACCEPT_FROM_CV` + `KEEP_INDEPENDENTLY` + `UNMAPPED` skill disablement + `409 EXTRACTION_PENDING` + `409 REVISION_CONFLICT` + zero raw CV download button) + `tsc --noEmit` + `vite build`.
4. **Static & Security Checks:** `TG-027/verify.py` (reusing workspace scan, 6 frozen baselines, 7 applied migrations, acyclic 7-module DAG), `python -B scripts/automation/test_scheduler.py`, CI-configured Gitleaks (`0` findings), and Independent Antigravity Adversarial Review (`REVIEW_PASS`).

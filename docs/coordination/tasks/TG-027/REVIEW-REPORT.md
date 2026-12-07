# TG-027 Independent Enterprise InfoSec & Contract Review Report (Round 3 — v0.2.1 `REVIEW_PASS`)

- **Task ID:** `TG-027` (Milestone `M4.2` — AI Extraction & Usage Governance, Phase 4 `5/7`)
- **Branch / Parent:** `feature/TG-027-structured-outputs-validation` vs `9da32af` (`TG-026 v0.2.2 ACCEPTED`)
- **Reviewed Submissions:** `v0.1.0` (`10da38096670f3b1`, Round 1) → `v0.2.0` (`8ecad9400e44632e`, Round 2) → **`v0.2.1`** (`30300e967d7cd0fe203cdaaf89709d08abc50b8b14209aebd835de5e07d151cb`, `222` files, Round 3)
- **Reviewer:** Antigravity Independent Read-Only Adversarial Reviewer (`83a64f5d-ad44-4fb6-81c9-c7e95cc26d41`) + Antigravity Technical Lead Gate Verification
- **Final Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`12/12`** cumulative findings across Rounds 1–2 verified `CLOSED`; `0` regressions; `0` weakened assertions; `0` baseline mutations)
- **Date:** `2026-12-07`
- **External Spend:** `USD 0.00` (mock default; `AI_PAID_DISPATCH_ENABLED=false`)

---

## 1. Contract Adjudication — `FactWrite` vs Unmapped `SKILL` `KEEP_INDEPENDENTLY`

**Technical Lead Ruling: CONFIRMED — preserve the existing frozen `TG-006` `FactWrite` contract and current `C4` disablement behavior.**

- Frozen Phase 1 [API Contract](../../../api/API-CONTRACT.md) (`FactWrite`, line 144) explicitly mandates: *"For SKILL require mapped identity and taxonomy version, otherwise omit both."*
- Applied immutable `V2__identity_and_profiles.sql` enforces at the PostgreSQL schema layer: `CHECK ((fact_type = 'SKILL' AND canonical_skill_id IS NOT NULL AND taxonomy_version IS NOT NULL) OR (fact_type <> 'SKILL' AND canonical_skill_id IS NULL AND taxonomy_version IS NULL))`.
- `ProfileService.java` enforces this identically across `ACCEPT_FROM_CV`, `KEEP_INDEPENDENTLY`, and `MANUAL`.
- `EvidenceInspectorPanel.tsx` is therefore **correct** to disable both `Accept from CV` and `Save independently` for `UNMAPPED` / `AMBIGUOUS` `SKILL` suggestions with an explicit adjacent explanation, while enabling both actions for `MAPPED` skills and all non-`SKILL` professional facts (`EXPERIENCE`, `EDUCATION`, `PROJECT`, `CERTIFICATE`, `LANGUAGE`). Broader taxonomy coverage belongs to `TG-028`.

---

## 2. Independent Verification Gates Observed on Submitted `v0.1.0` (`10da38096670f3b1`)

| Gate | Observed Result |
|---|---|
| Source fingerprint reproduction (`git ls-files` over `backend/src`, `frontend/src`, `TG-027/verify.py`) | **PASS** — exact match `10da38096670f3b1` (`219` files). |
| `python -B docs/coordination/tasks/TG-027/verify.py` & `verify_cr001.py` | **PASS** — `6/6` frozen Phase 1 SHA-256 baselines, `7/7` applied migrations, `557` local Markdown links/anchors, `0` credential matches, acyclic 7-module DAG. |
| `python -B scripts/automation/test_scheduler.py` | **PASS** — isolated scheduler regression suite clean. |
| Frontend `format:check`, `lint`, `typecheck`, `vitest`, `vite build` | **PASS** — `14/14` test files (`62/62` tests on submitted revision; updated to `63/63` after `MEDIUM-3` C4 fix). |
| Backend unit tests (`mvn.cmd -o -B test`) | **PASS** — `123/123` tests, `0` failures/errors/skips, `0` CI-regex warnings, NFR-08 sensitive-log check PASS (`correlationId=` present, `0` secret tokens). |
| Live PostgreSQL 18 IT (`mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=`) | **PASS** — `36/36` tests, `0` failures/errors/skips, `0` CI-regex warnings, NFR-08 sensitive-log check PASS. |
| Gitleaks (`gitleaks dir . --config .gitleaks.toml --redact --no-banner` on review package) | **PASS** — `0` leaks found (`3.28 MB` scanned). |
| Diff audit (`Stage1CvQualityGate.java`, `PersistentProcessingAndScreeningIT.java`) | **CLEAN** — `Stage1CvQualityGate.java` diff is formatting + `containsInstruction` extraction only (`0` Stage 1 regressions); `0` weakened assertions in existing ITs. |

---

## 3. Round 1 Findings (OWASP ASVS 5.0 L2, OWASP API Top 10, OWASP LLM Top 10, `TG-006`/`TG-007`/`TG-008`)

### HIGH

#### `HIGH-1` — Backend (Codex): Raw `processing_job_id` passed as `operationKey` (`TG-007` / `TG-008`) AND missing `generation` fence in `ExtractionRepository.liveFixture` allows duplicate AI calls
- **Locations:** `backend/src/main/java/com/talentgraph/ai/resumes/extraction/Stage2ExtractionService.java:52`, `ExtractionRepository.java:23-43`, `Stage2ExtractionHook.java:12-18`, `ProcessingJobWorker.java:389-396`.
- **Issues:**
  1. `Stage2ExtractionService` passes literal `input.jobId().toString()` as `ExtractionRequest.operationKey`, which `OpenAiHttpProvider.logSafeOutcome` logs directly. [AI Pipeline Design](../../../architecture/AI-PIPELINE-DESIGN.md) and [Security & Privacy Design](../../../security/SECURITY-PRIVACY-DESIGN.md) mandate `<opaque_request_uuid>:<attempt_ordinal>` derived from a domain-separated keyed HMAC-SHA-256 of `processing_job_id` (formatted as RFC 4122 UUID) with zero raw job UUID exposure.
  2. `ExtractionRepository.liveFixture` checks `j.state='PROCESSING' AND j.lease_until>clock_timestamp()` without `AND j.generation=?`. A stalled worker whose lease expired and was reclaimed (`generation` incremented) can still match the successor worker's active lease and trigger a duplicate provider call before publish fencing rejects it.
- **Required Remediation:** Add `long generation` and `int attempts` to `Stage2ExtractionHook.Stage2Input` (from `ClaimedJob` in `ProcessingJobWorker`), enforce `AND j.generation=?` in `ExtractionRepository.liveFixture`, and derive `operationKey` via keyed HMAC-SHA-256 (`"tg-operation-key-v1:"`, configured via `app.ai.operation-key-hmac-key` with ephemeral fallback in `local`/`test`/`postgres-it`) formatted as `<opaqueUuid>:<attempts>`.

#### `HIGH-2` — Backend (Codex): `ProviderOutputValidator.safeText` allows ISO control & Unicode BiDi/format characters and untrimmed `value`/`originalTerm` (breaking `POST /profile/facts` & enabling whole-envelope safety bypass)
- **Locations:** `backend/src/main/java/com/talentgraph/ai/resumes/extraction/ProviderOutputValidator.java:111-126, 143-157, 165-169`.
- **Issues:**
  1. `safeText` rejects only NUL (`\0`) and lone surrogates, allowing `\n`, `\r`, `\t`, `\u001B`, `\u007F`, `\u0085`, and `Character.FORMAT` (`\u200B`, `\u202E`) plus leading/trailing spaces into committed `value` and `originalTerm`. When a candidate later clicks **Accept from CV** or **Save independently**, `ProfileController` -> `ContractValidation.normalizeText` rejects ISO control characters with `422 INVALID_VALUE`, breaking [API Contract](../../../api/API-CONTRACT.md) lines 15 & 162.
  2. Invisible format characters (e.g., `"ig\u200Bnore previous instructions"` or `"fe\u200Bmale"`) evade `SENSITIVE` / `containsInstruction` whole-envelope termination and silently drop at offset resolution instead of failing the entire extraction as `FAILED / INVALID_EXTRACTION`.
- **Required Remediation:** Reject all `Character.isISOControl(cp)` (disallowing `\n` strictly in `value` and `originalTerm`; permitting `\n` in `quote` only if multi-line quotes with `lineIndex == null` are supported) and all `Character.getType(cp) == Character.FORMAT` as whole-envelope `InvalidExtraction`. Enforce `value.equals(value.strip())` and `term.equals(term.strip())`.

#### `HIGH-3` — Backend (Codex): `ProviderOutputValidator` allows `SKILL` cross-technology coercion (`value` vs `originalTerm` mismatch) AND token-boundary spoofing (`C` from `C++`/`C#`, `Java` from `Java_Legacy`)
- **Locations:** `backend/src/main/java/com/talentgraph/ai/resumes/extraction/ProviderOutputValidator.java:116-140, 159-163`.
- **Issues:**
  1. On a quote mentioning both skills (`"Skills: Java, PostgreSQL"`), a model emitting `{factType:"SKILL", value:"Java", originalTerm:"PostgreSQL", quote:"Skills: Java, PostgreSQL"}` passes both independent `supports()` checks while taxonomy lookup uses only `originalTerm`, committing `"Java"` bound to `PostgreSQL`'s `canonicalSkillId`.
  2. `supports()` uses `(?<![\p{L}\p{N}])...(?![\p{L}\p{N}])`, allowing `"C"` to match inside `"C++"`/`"C#"` and `"Java"` inside `"Java_Legacy"`, contradicting `MockExtractionProvider.isTokenInteriorCodePoint`.
- **Required Remediation:** Exclude token-interior code points (`[\p{L}\p{N}_+#\u2588]` plus dot-joined tokens matching `MockExtractionProvider.hasCleanTokenBoundaries`) in `supports()`. For `factType == "SKILL"`, require `value` and `originalTerm` to match after taxonomy normalization OR resolve to the exact same non-null `canonicalSkillId`; otherwise drop the item into `unknownFields`.

---

### MEDIUM

#### `MEDIUM-1` — Backend (Codex): `EvidenceOffsetResolver.negated()` causes whole-line false-positive drops on benign resumes and misses contracted/numeric negations
- **Locations:** `backend/src/main/java/com/talentgraph/ai/resumes/extraction/EvidenceOffsetResolver.java:11-13, 58-62`.
- **Issue:** Scanning the entire LF line for `\b(?:no|not|never|without|none|lacks?|không|chưa)\b` drops valid facts from benign sentences (`"Built PostgreSQL migration with no downtime"`, `"Java service without external frameworks"`, `"Certificate: AWS Developer (No. 12345)"`) while missing contractions and zero-experience phrasing (`"don't know Java"`, `"haven't used SQL"`, `"cannot write PostgreSQL"`, `"0 years experience with SQL"`, `"unfamiliar with Java"`).
- **Required Remediation:** Scope negation detection to the local clause around `[begin, end)` (splitting on `.,;!?\n`), add contracted/non-proficiency cues (`don't`, `doesn't`, `haven't`, `didn't`, `cannot`, `can't`, `unfamiliar with`, `(?:0|zero)\s+years?(?:\s+of)?\s+experience`), and exempt non-negating idioms (`no downtime`, `no data loss`, `not limited to`, `not only`, `No.\s*\d+`).

#### `MEDIUM-2` — Backend (Codex): `ProviderOutputValidator.SENSITIVE` false-positives on engineering terms (`health`, `race`, `age`) and omits `modelVersion` validation
- **Locations:** `backend/src/main/java/com/talentgraph/ai/resumes/extraction/ProviderOutputValidator.java:38-40, 76, 96-107`.
- **Issue:** Bare `\bhealth\b`, `\brace\b`, and `\bage\b` kill legitimate resumes containing `"Spring Boot health check"`, `"race condition"`, or `"cache age eviction"`. Unchecked `model` (`null`/blank/`> 200` cp) causes a PostgreSQL constraint failure and 3 stalled retries instead of immediate `INVALID_EXTRACTION`.
- **Required Remediation:** Scope `health`, `race`, and `age` to contextual protected-attribute phrases (e.g., `health\s+(?:status|condition|issue|problem|record|history)|mental\s+health`, `race\s*[:\-]|racial`, `age\s*[:\-]\s*\d+|aged\s+\d+|\d+\s+years?\s+old`) and validate `model` (`non-null`, `non-blank`, `1..200` cp, no ISO control/format chars).

#### `MEDIUM-3` — Frontend (Antigravity — **REMEDIATED IN WORKING TREE, PENDING ROUND 2 RE-CHECK**): `EvidenceInspectorPanel` conflict+refresh deadlock, cross-resume save race, and stale `PENDING_SCREENING` banner
- **Locations:** `frontend/src/features/resumes/EvidenceInspectorPanel.tsx`, `CandidateResumesPanel.tsx`, `EvidenceInspector.test.tsx`.
- **Issue:** Clicking `Refresh extraction` after `409 REVISION_CONFLICT` cleared `actionError` without clearing `revisionConflict`, hiding the `Reload profile` button while leaving all Save actions disabled; switching resumes mid-save could tag `resumeB`'s suggestion `0` with `resumeA`'s save result; and a cached `PENDING_SCREENING` list row could render `PENDING_SCREENING → Stage 2 Extraction Complete` on a `200` extraction.
- **Remediation Applied by Antigravity (`C4` Owner):** Kept the conflict alert & `Reload profile` button visible whenever `actionError || revisionConflict` is true, added `seqRef` cross-resume save/reload guarding (still forwarding `onFactSaved` to keep parent profile revision accurate), removed the stale `screeningStatus` prop so a `200` extraction always displays `Stage 1 Quality Gate: VALID → Stage 2 Extraction Complete`, and added dedicated Vitest regression coverage in `EvidenceInspector.test.tsx`.

#### `MEDIUM-4` — Backend (Codex): Missing `TASK-BRIEF.md` Section 5 acceptance-criteria tests & overly broad exception assertion
- **Locations:** `backend/src/test/java/com/talentgraph/ai/resumes/extraction/ProviderOutputValidatorTest.java:57-68, 89-96`, `PersistentProcessingAndScreeningIT.java:234-247, 312-330, 425-436, 450-552`.
- **Required Remediation:**
  - Replace `.isInstanceOf(Exception.class)` in `ProviderOutputValidatorTest.java:67` with `.isInstanceOfAny(JsonProcessingException.class, ProviderOutputValidator.InvalidExtraction.class)`.
  - Add unit tests for: (a) duplicate keys inside a **nested** suggestion object; (b) `unknownFields.size() > 6`; (c) type coercion (`"lineIndex": "0"`, `true`, `1.5`, invalid `factType`); (d) exact `TG-007` emoji + mask offset fixture (`"🧪 demo@example.invalid uses SQL"` -> `[28, 31)`); (e) regression tests for `HIGH-1`..`HIGH-3` and `MEDIUM-1`..`MEDIUM-2`.
  - Add PostgreSQL IT assertions for: (a) candidate without profile -> `409 INVALID_STATE` (`A1`), extra query param -> `400 INVALID_REQUEST`, `Cache-Control: no-store` on `200 Extraction`; (b) explicit HTTP `409` status check on `EXTRACTION_PENDING` and `INVALID_STATE`; (c) `profile_fact` count with `provenance_kind='EXTRACTION_ACCEPTED'` is `0` after resume cleanup; (d) `extraction` row count is `0` after stale-worker / deletion-cancel fencing.

---

### LOW

#### `LOW-1` — Backend (Codex): Missing redacted structured SLF4J operational logging on Stage 2 denials & validation failures
- **Location:** `backend/src/main/java/com/talentgraph/ai/resumes/extraction/Stage2ExtractionService.java:36-72`.
- **Required Remediation:** Emit a redacted structured log (`stage2_extraction_outcome`) with HMAC `operationKey`, `providerId`, `modelVersion`, `safeReason`, `gateDenied`, and `retryEligible` (zero raw CV text, quotes, or raw `jobId`).

#### `LOW-2` — Backend (Codex): Dedicated read DTO & deterministic `unknownFields` ordering, `REPEATABLE_READ` A1 consistency, `SkillTaxonomyLookup.version()`, and IT mojibake
- **Locations:** `ExtractionController.java:22`, `ProviderOutputValidator.java:63-72, 103, 127-139`, `ExtractionReadService.java:22`, `SkillTaxonomyLookup.java:5-9`, `Stage2ExtractionService.java:67`, `PersistentProcessingAndScreeningIT.java:524`.
- **Required Remediation:**
  - Expose a dedicated `ExtractionView` DTO with `List<String> unknownFields` (backed by `LinkedHashSet`) instead of returning validator-internal `Envelope` with an unordered `Set`.
  - Annotate `ExtractionReadService.read` with `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)` and verify live profile (`409 INVALID_STATE`) before resume lookup (`404 NOT_FOUND`).
  - Add `String version()` to `SkillTaxonomyLookup` (removing hardcoded `DemoSkillTaxonomy.VERSION` in validator/service) and defensively null `canonicalSkillId` whenever `!"MAPPED".equals(mapping.ambiguityStatus())`.
  - Fix UTF-8 mojibake `â€”` -> `—` in `PersistentProcessingAndScreeningIT.java:524`.

---

## 4. Round 2 Closure Verification & New Findings (`v0.2.0` — `8ecad9400e44632e`)

### 4.1 Independent Verification Gates Observed on Submitted `v0.2.0` (`8ecad9400e44632e4a94461fefc1158c77e60cb846ec50300602a54518dc264b`)

| Gate | Observed Result |
|---|---|
| Source fingerprint reproduction (`222` files) | **PASS** — exact match `8ecad9400e44632e4a94461fefc1158c77e60cb846ec50300602a54518dc264b`. |
| `TG-027/verify.py`, `verify_cr001.py`, `test_scheduler.py` | **PASS** — `6/6` frozen Phase 1 SHA-256 baselines, `7/7` applied migrations, `569` local Markdown links/anchors, `0` credential patterns, acyclic 7-module DAG. |
| Frontend `format:check`, `lint`, `typecheck`, `vitest`, `vite build` | **PASS** — `14/14` test files (`63/63` tests), Vite production build clean. |
| Backend unit tests (`mvn.cmd -o -B test`) | **PASS** — `183/183` tests, `0` failures/errors/skips, `0` CI-regex warnings, NFR-08 sensitive-log check PASS (`correlationId=` present, `0` secret tokens). |
| Live PostgreSQL 18 IT (`-Dgroups=postgres-it`) | **PASS** — `36/36` tests, `0` failures/errors/skips, `0` CI-regex warnings, NFR-08 sensitive-log check PASS. |
| Gitleaks (`dir . --config .gitleaks.toml` on review package) | **PASS** — `0` leaks found (`3.33 MB` scanned). |

### 4.2 Round 1 Findings Disposition (`9/9 CLOSED`)

| ID | Owner | Disposition | Verification Evidence (`83a64f5d`) |
|---|---|---|---|
| `HIGH-1` | Backend (Codex) | **CLOSED** | `Stage2ExtractionHook` / `ProcessingJobWorker` forward `generation` & `attempts`; `ExtractionRepository.liveFixture` enforces `AND j.generation=?`; `ExtractionOperationKey` derives domain-separated HMAC-SHA-256 RFC 4122 UUID + `:<attempts>`; verified in `PersistentProcessingAndScreeningIT` *(new profile/arg check tracked as `R2-MEDIUM-1`)*. |
| `HIGH-2` | Backend (Codex) | **CLOSED** | `ProviderOutputValidator.hasSafeCharacters` & `safeText` reject ISO control chars (allowing `\n` strictly in `quote`), `Character.FORMAT`, isolated surrogates, and untrimmed `value`/`originalTerm`. |
| `HIGH-3` | Backend (Codex) | **CLOSED** | `EvidenceOffsetResolver` enforces token-interior boundaries (`_`, `+`, `#`, `\u2588`, combining/format marks, dotted terms); `ProviderOutputValidator.sameSkill` blocks cross-skill coercion while preserving valid aliases. |
| `MEDIUM-1` | Backend (Codex) | **CLOSED** | `EvidenceOffsetResolver` scopes negation to enclosing clause (`[,;!?\n]` or non-alnum `.`), catches contractions/zero-experience cues, and exempts benign idioms via per-match lookahead (`O(n)` zero ReDoS). |
| `MEDIUM-2` | Backend (Codex) | **CLOSED** | Contextual protected-attribute regexes for `health`/`race`/`age` and `validModelVersion` length/safe-char checks *(untrimmed whitespace edge case tracked as `R2-LOW-1`)*. |
| `MEDIUM-3` | Frontend (Antigravity) | **CLOSED** | `EvidenceInspectorPanel.tsx` keeps `Reload profile` visible after conflict + refresh, guards cross-resume saves via `seqRef`, renders `VALID` banner on `200`, and preserves original `evidenceIndex` *(new `reloadingProfile` race tracked as `R2-MEDIUM-2`)*. |
| `MEDIUM-4` | Backend (Codex) | **CLOSED** | Tightened exception assertion; added nested duplicate keys, `>6` `unknownFields`, type coercion, emoji+mask `[28, 31)`, `A1 409`, `400` extra query param, single `no-store`, and cleanup/fencing DB row assertions. |
| `LOW-1` | Backend (Codex) | **CLOSED** | Redacted `stage2_extraction_outcome` SLF4J event with opaque `operationKey`, regex-bounded identifiers, and zero raw CV text/quotes/jobId, verified via `CapturedOutput`. |
| `LOW-2` | Backend (Codex) | **CLOSED** | Dedicated `ExtractionView` DTO (`List<String> unknownFields`), `REPEATABLE_READ` + `hasLiveProfile` before `findOwned`, `SkillTaxonomyLookup.version()`, `mappedId` defensive nulling, mojibake dash fixed. |

### 4.3 New Round 2 Findings (`2` MEDIUM, `1` LOW)

#### `R2-MEDIUM-1` — Backend (Codex): `ExtractionOperationKey` fails open on mixed profiles (`prod,test`) and accepts `null` `jobId` / non-positive `attempts`
- **Location:** `backend/src/main/java/com/talentgraph/ai/resumes/extraction/ExtractionOperationKey.java:32-56`.
- **Issues:**
  1. `environment.acceptsProfiles(Profiles.of("local", "test", "postgres-it"))` is an OR (`anyMatch`) check: mixed profiles like `prod,test` silently fall back to an ephemeral random key instead of failing closed (diverging from `AiDispatchGate.java:261-262`'s strict `allMatch` rule). Also strip before checking `CHANGE_ME_LOCAL_` prefix so `"  CHANGE_ME_LOCAL_..."` cannot bypass placeholder rejection.
  2. `forAttempt(UUID jobId, int attempts)` does not validate `jobId != null` or `attempts >= 1` (`null` hashes `"tg-operation-key-v1:null"`; `attempts <= 0` emits invalid ordinals `<uuid>:0`).
- **Required Remediation:** Require `jobId != null` and `attempts >= 1` (`IllegalArgumentException`); enforce `allMatch` over `active.length > 0 ? active : environment.getDefaultProfiles()` against `Set.of("local", "test", "postgres-it")`; strip before checking `CHANGE_ME_LOCAL_`; add unit tests in `ExtractionOperationKeyTest.java` covering `prod,test`, placeholder in non-local profile, `null` `jobId`, and `attempts <= 0`.

#### `R2-MEDIUM-2` — Frontend (Antigravity — **REMEDIATED IN WORKING TREE, PENDING ROUND 3 RE-CHECK**): `EvidenceInspectorPanel` spinner-locks `Reload profile` if `Refresh extraction` is clicked mid-reload
- **Location:** `frontend/src/features/resumes/EvidenceInspectorPanel.tsx:486-520`, `EvidenceInspector.test.tsx`.
- **Issue:** `InspectorHeader` received `busy={busyKey !== null}` (omitting `reloadingProfile`), and `handleReloadProfile` shared `seqRef` with `loadExtraction()`. Clicking `Refresh extraction` while `GET /api/v1/profile` was in flight incremented `seqRef`, causing `handleReloadProfile`'s `finally` block to skip `setReloadingProfile(false)` and leave `Reload profile` / `aria-busy="true"` permanently stuck.
- **Remediation Applied by Antigravity (`C4` Owner):** Passed `busy={busyKey !== null || reloadingProfile}` to `InspectorHeader`, isolated `handleReloadProfile` onto its own `reloadSeqRef` (invalidated on `resumeId` switch), and added a deferred-reload Vitest regression assertion in `EvidenceInspector.test.tsx`.

#### `R2-LOW-1` — Backend (Codex): `ProviderOutputValidator.validModelVersion` accepts untrimmed whitespace (`" mock "`)
- **Location:** `backend/src/main/java/com/talentgraph/ai/resumes/extraction/ProviderOutputValidator.java:160-167`.
- **Required Remediation:** Add `model.equals(model.strip()) &&` to `validModelVersion(String model)` and include `" mock "` in `ProviderOutputValidatorTest.rejectsMissingOversizedAndUnsafeModelVersions()`.

---

## 5. Round 3 Final Closure Verification (`v0.2.1` — `REVIEW_PASS`)

### 5.1 Independent Verification Gates Observed on `v0.2.1` (`30300e967d7cd0fe203cdaaf89709d08abc50b8b14209aebd835de5e07d151cb`)

| Gate | Observed Result |
|---|---|
| Source fingerprint reproduction (`222` files) | **PASS** — exact match `30300e967d7cd0fe203cdaaf89709d08abc50b8b14209aebd835de5e07d151cb`. |
| `TG-027/verify.py`, `verify_cr001.py`, `test_scheduler.py` | **PASS** — `6/6` frozen Phase 1 SHA-256 baselines, `7/7` applied migrations, `574` local Markdown links/anchors, `0` credential patterns, acyclic 7-module DAG. |
| Frontend `format:check`, `lint`, `typecheck`, `vitest`, `vite build` | **PASS** — `14/14` test files (`63/63` tests), Vite production build clean. |
| Backend unit tests (`mvn.cmd -o -B test`) | **PASS** — `186/186` tests, `0` failures/errors/skips, `0` CI-regex warnings, NFR-08 sensitive-log check PASS (`correlationId=` present, `0` secret tokens). |
| Live PostgreSQL 18 IT (`-Dgroups=postgres-it`) | **PASS** — `36/36` tests, `0` failures/errors/skips, `0` CI-regex warnings, NFR-08 sensitive-log check PASS. |
| Gitleaks (`dir . --config .gitleaks.toml` on review package) | **PASS** — `0` leaks found (`3.34 MB` scanned). |

### 5.2 Round 2 Findings Disposition (`3/3 CLOSED` — Cumulative `12/12 CLOSED`)

| ID | Owner | Disposition | Verification Evidence (`83a64f5d`) |
|---|---|---|---|
| `R2-MEDIUM-1` | Backend (Codex) | **CLOSED** | `ExtractionOperationKey.java:34-37,51-59` validates `jobId != null` and `attempts >= 1`, checks `!configured.strip().startsWith("CHANGE_ME_LOCAL_")` while preserving valid key bytes, and enforces `allMatch` over `active.length > 0 ? active : environment.getDefaultProfiles()` against `Set.of("local", "test", "postgres-it")`. Verified by new unit tests in `ExtractionOperationKeyTest.java:43-66` (mixed active/default `prod,test`, padded placeholder under `prod`, `null` `jobId`, `attempts <= 0`). |
| `R2-MEDIUM-2` | Frontend (Antigravity) | **CLOSED** | `EvidenceInspectorPanel.tsx:400,437,440,488-507,519` passes `busy={busyKey !== null || reloadingProfile}` to `InspectorHeader` and isolates `handleReloadProfile` behind `reloadSeqRef`. Verified by deferred-reload & transient `503` recovery assertions in `EvidenceInspector.test.tsx:386-404,513-543`. |
| `R2-LOW-1` | Backend (Codex) | **CLOSED** | `ProviderOutputValidator.java:160-168` enforces `model.equals(model.strip())` in `validModelVersion`. Verified by `" mock "` rejection in `ProviderOutputValidatorTest.java:203`. |

### 5.3 Final Clearance

**`REVIEW_PASS`** issued on **`TG-027 v0.2.1`** (`30300e967d7cd0fe203cdaaf89709d08abc50b8b14209aebd835de5e07d151cb`, `0` open findings, `0` regressions, `USD 0.00`). Database and local commit slot returned to **Codex** via [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md) to record delegated technical acceptance (`27/58`) and commit `TG-027` locally on `feature/TG-027-structured-outputs-validation`.

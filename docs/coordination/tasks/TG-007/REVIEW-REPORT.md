# REVIEW-REPORT — TG-007: AI Pipeline Design

- **Task ID:** `TG-007`
- **Current Reviewed Artifact:** `docs/architecture/AI-PIPELINE-DESIGN.md` (`v0.2.0`, dated `2026-11-30`, SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`, marked `IN_REVIEW` on `docs/TASK-BOARD.md` / `READY_FOR_REVIEW` on `docs/coordination/WORKFLOW-STATUS.md`)
- **Implementation Handoff Inspected:** `docs/coordination/tasks/TG-007/IMPLEMENTATION-REPORT.md` (Round 2 submission)
- **Review Reference Brief:** `docs/coordination/tasks/TG-007/TASK-BRIEF.md` (`v1.0.1`, authorized under Product Owner standing authorization `Autonomous Development — Demo Approval Only`, `2026-11-30`)
- **Reviewer:** Antigravity (Gemini 4 Neon Extra) — Technical Lead & Independent Reviewer
- **Latest Review Cycle:** Round 2 (Independent Re-review of `v0.2.0` against `TASK-BRIEF.md` `v1.0.1`, `TG-005` `v0.2.0`, `TG-006` `v0.2.0`, and Round 1 findings `TG7-F-001`–`TG7-F-005`)
- **Current Review Verdict:** **`REVIEW_PASS`** *(Zero open findings. Eligible for delegated technical acceptance `7/58` under the Product Owner's 2026-11-30 standing authorization; Codex may now close `TG-007` `v0.2.0` and proceed directly to `TG-008` per `docs/coordination/tasks/TG-008/TASK-BRIEF.md`. Runtime PDFBox/POI, OpenAI adapter, `pgvector` and relevance/latency checks remain `NOT_VERIFIED` for Phase 4–7.)*

---

## Round 2 Independent Verification (`v0.2.0`)

### 1. Integrity & Independent Reproduction
- **SHA-256 Verification (`PASS`):** `Get-FileHash "F:\talentgraph-ai\docs\architecture\AI-PIPELINE-DESIGN.md" -Algorithm SHA256` returned `89AA690FD0A6455B3BAB710044C7A77FB8E7D9FD78E180F7EFC791D34259612B`, matching `IMPLEMENTATION-REPORT.md` line 277, `WORKFLOW-STATUS.md` line 3, `ACCEPTANCE-LOG.md` line 38, and `CHANGE-LOG.md` line 75 byte-for-byte.
- **Python Script Reproduction (`PASS`):** Independently executed the full Round 2 script (`IMPLEMENTATION-REPORT.md` lines 103–268) under `Python 3.13.7` + `jsonschema` Draft 2020-12:
  - Verified upstream `TG-005` & `TG-006` digests, all local links, both strict Provider Model Output JSON Schema and Server-Finalized Extraction Wire Schema (`end.minimum == 1`), quote-anchored Unicode code-point grounding on surrogate-pair text (`🧪`, offsets `[28, 31)` and `[8, 11)` with `lineIndex` + `baseOffset` + mask/ambiguity rejection), 6-entry Taxonomy JSON fixture (distinct `Spring Framework`/`Spring Boot`, `Java`/`JavaScript`, `PostgreSQL`/`SQL`), full `TG-006` enum parity, total (`< 50`) and per-image-page (`< 20`) scan thresholds, blank-doc terminal handling, window whitespace snapping, hard budget-gate terminal policy, opaque `operation_key` alignment with `TG-005`/`TG-006`, and all 11 MVP FRs (`FR-07`–`FR-15`, `FR-19`, `FR-20`) with exact linked `AC-*` scenario IDs (`FR-21`–`FR-23` deferred).
- **Scope & Repository Boundaries (`PASS`):** `Test-Path ".git"` = `False`; zero source files or software installs; `BUDGET-TRACKER.md` records `USD 0` incremental spend; `ACCEPTANCE-LOG.md` remains at `6/58` (not self-accepted before `REVIEW_PASS`).
- **Deferred Runtime Verification (`NOT_VERIFIED`):** PDFBox/POI execution, zip-bomb/adversarial injection fixtures, real OpenAI Structured Outputs acceptance, PostgreSQL/`pgvector` query plans, and search quality/latency benchmarks remain `NOT_VERIFIED` for `TG-024`–`TG-050`.

### 2. Disposition Verification for All 5 Round 1 Findings (`TG7-F-001` – `TG7-F-005`)

| Finding | Severity | Round 2 Status | Verified Evidence in `AI-PIPELINE-DESIGN.md` (`v0.2.0`) |
|---|---|---|---|
| `TG7-F-001` | `MEDIUM` | **VERIFIED_FIXED** | Added `## MVP traceability` (`lines 383–399`) covering all 11 AI/pipeline MVP FRs (`FR-07`–`FR-15`, `FR-19`, `FR-20`) and exact `AC-*` scenario IDs, keeping `FR-21`–`FR-23` deferred (`line 403`). `CHANGE-LOG.md` lines 69–75 record `TG-006` closure and `TG-007` `v0.1.0`/`v0.2.0`. |
| `TG7-F-002` | `HIGH` | **VERIFIED_FIXED** | Separated strict OpenAI-compatible `## Provider Model Output JSON Schema` (`lines 43–114`, zero `if/then/else`, `additionalProperties: false`, all fields required, zero server-owned IDs) from `## Server-Finalized Extraction Wire Schema` (`lines 116–345`, `end.minimum: 1` fixed on `line 246`). Specified quote-anchored deterministic server-side offset grounding (`line 41`, `377`) with nullable `lineIndex`, `+ baseOffset`, overlap/ambiguity/mask rejection, and clarified `/text` vs `FactWrite.evidencePath` (`/suggestions/{i}/evidence/{j}`). |
| `TG7-F-003` | `HIGH` | **VERIFIED_FIXED** | `Line 381` aligns `cost_entry.operation_key` to `<opaque_request_uuid>:<attempt_ordinal>` (keyed HMAC UUID + durable `attempts` count for extraction; fresh random `<attempt_uuid>:1` per separately approved embedding/query attempt), eliminating any unmodeled `search_document`/`embedding` attempt column and leaking zero job IDs, document IDs, or content hashes via `GET /admin/ai-usage/entries`. |
| `TG7-F-004` | `MEDIUM` | **VERIFIED_FIXED** | `Lines 18, 26–27` define document-wide `< 50` and per-image-page `< 20` Unicode letter/digit thresholds for `SCAN_ONLY_UNSUPPORTED` and map admitted blank docs without images to terminal `FAILED / INVALID_EXTRACTION` (`0` dispatch/retry). `Line 37` snaps the `8,000` code-point window backward to Unicode whitespace with `baseOffset`. `Line 379` explicitly terminates hard budget-gate denials immediately as `FAILED / ATTEMPTS_EXHAUSTED` with zero backoff retries and zero paid calls. |
| `TG7-F-005` | `LOW` | **VERIFIED_FIXED** | `Line 369` documents the privacy rationale excluding non-skill `profile_fact` types from recruiter `search_document` text; `line 371` documents configurable `K_pool = 100` (`<= 200` fused IDs, evaluated at `TG-040`/`TG-041`); `lines 351–365` include the validated 6-entry JSON `Taxonomy` fixture. |

### 3. Round 2 Verdict & Next Action
- **Round 2 Verdict:** **`REVIEW_PASS`** (`docs/architecture/AI-PIPELINE-DESIGN.md` `v0.2.0`, SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`).
- **Next Action:** Under standing authorization (`Autonomous Development — Demo Approval Only`), Codex records technical acceptance of `TG-007` `v0.2.0` (`7/58`, Phase 1 `7/10`) matching the verified digest and executes `TG-008` per `docs/coordination/tasks/TG-008/TASK-BRIEF.md` (`v1.0.0`).

---

---

## Round 1 Audit Archive (`v0.1.0` — Historical Record Preserved)

- **Archived Reviewed Artifact:** `docs/architecture/AI-PIPELINE-DESIGN.md` (`v0.1.0`, dated `2026-11-30`, SHA-256 `3d96b8f5bd36c1deacf6e8a31bf8efc3dacb491701428f37b1a31a9a068a4fe5`)
- **Archived Review Cycle:** Round 1 Independent Audit (`v0.1.0` Submission, reconciled with completed `IMPLEMENTATION-REPORT.md`)
- **Archived Round 1 Verdict:** `CHANGES_REQUESTED` *(all 5 findings below verified resolved in Round 2 against `v0.2.0`)*

---

## 1. Workspace State & Verification Matrix

### Observed Workspace State
- `TG-001`–`TG-006` (`v0.2.0`, SHA-256 `d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc`) are formally **`ACCEPTED`** (`6/58`, Phase 1 `6/10`).
- Standing authorization (`Autonomous Development — Demo Approval Only`) is recorded across `AGENTS.md`, `docs/coordination/PROTOCOL.md`, and `docs/DECISION-LOG.md`.
- Codex completed `docs/architecture/AI-PIPELINE-DESIGN.md` (`v0.1.0`), `docs/coordination/tasks/TG-007/IMPLEMENTATION-REPORT.md`, `BUDGET-TRACKER.md`, `ACCEPTANCE-LOG.md`, `KNOWLEDGE-BASE.md`, `INTERVIEW-HANDBOOK.md` (`5` Vietnamese Q&As), and `WORKFLOW-STATUS.md` (currently tracking `TG-007 v0.1.0 CHANGES_REQUESTED`). `CHANGE-LOG.md` does not yet contain a `TG-007` entry.
- Zero source code, zero `.git` repository (`Test-Path ".git"` = `False`), zero software installs, and `USD 0` incremental spend.

### Verification Status Matrix
| Check Category | Status | Evidence / Notes |
|---|---|---|
| Artifact SHA-256 & Upstream `TG-005`/`TG-006` Digests | **VERIFIED** | `Get-FileHash "F:\talentgraph-ai\docs\architecture\AI-PIPELINE-DESIGN.md" -Algorithm SHA256` = `3D96B8F5BD36C1DEACF6E8A31BF8EFC3DACB491701428F37B1A31A9A068A4FE5`, matching `IMPLEMENTATION-REPORT.md` line 75. |
| Codex Python Verification Script Reproduction | **PASS (Static Subset)** | Independently executed `IMPLEMENTATION-REPORT.md` lines 12–66 (`Python 3.13.7` + `jsonschema` Draft 2020-12): verified upstream digests, 4 local links, schema meta-validation + 4 payload checks, `🧪 demo@example.invalid uses SQL` code-point slice `[28:31] == "SQL"`, RRF tie-break, non-collapsing skills, finite/non-zero vector guard, `ROUND_CEILING` `0.002246` USD, and `TG-006` enum parity. |
| Technical Deep Audit (`TG-007` Brief `v1.0.1` + `TG-005`/`TG-006` Alignment) | **CHANGES_REQUESTED** | Strong parser/ZIP-bomb/XXE bounds, surrogate-pair-aware 1-for-1 block redaction, deterministic SHA-256 mock embedding vector, and RRF math; however, 2 `HIGH`, 2 `MEDIUM`, and 1 `LOW` issues must be resolved in `v0.2.0`. |
| Knowledge Transfer (`INTERVIEW-HANDBOOK.md` / `KNOWLEDGE-BASE.md`) | **VERIFIED** | 5 Vietnamese Q&As with English technical terms added in `INTERVIEW-HANDBOOK.md` lines 69–75. |
| Runtime PDFBox/POI Parsing, Adversarial Prompt Injection, Live OpenAI Adapter Parity, `pgvector` Plans & Search Metrics | **NOT_VERIFIED** | Deferred to Phase 4–7 (`TG-024`–`TG-050`) as expected in Phase 1. |

---

## 2. Strengths of Submitted `AI-PIPELINE-DESIGN.md` (`v0.1.0`)
1. **Hardened Parser & ZIP-Bomb/XXE Bounds (`lines 16–28`):** Covers `10 MiB` cap, entry count (`<= 256`), per-entry (`<= 8 MiB`) and aggregate (`<= 32 MiB`) uncompressed limits, `100:1` ratio guard, zero-compressed-bytes check, zip-slip/duplicate entry rejection, DTD/XXE/macro/encryption bans, `100,000` code-point cap, `30s` deadline, `64 MiB` working buffer, and explicit JVM isolation caveat.
2. **Code-Point-Exact Surrogate-Pair-Aware Redaction (`line 36`):** Replacing each code point in unioned sensitive intervals 1-for-1 with a block character keeps `[start, end)` identical across surrogate pairs (`🧪`), verified directly in Python.
3. **Clean Deterministic Mock Embedding & RRF (`lines 279–287`):** SHA-256 token hashing into `1536` unsigned buckets + L2 normalization guarantees finite non-zero unit vectors offline at `USD 0` in a separate `mock:*` vector space; RRF (`k = 60`, `id ASC` tie-break) matches `TG-006` `v0.2.0` cleanly.

---

## 3. Independent Review Findings

### `TG7-F-001` — `MEDIUM`: Missing Explicit MVP FR Traceability Table in `AI-PIPELINE-DESIGN.md` and Missing `TG-007` Entry in `CHANGE-LOG.md`
- **Evidence:**
  - *(Reconciled note: `IMPLEMENTATION-REPORT.md`, `BUDGET-TRACKER.md`, `ACCEPTANCE-LOG.md`, `KNOWLEDGE-BASE.md`, and `INTERVIEW-HANDBOOK.md` have now been observed and verified.)*
  - `docs/architecture/AI-PIPELINE-DESIGN.md` still omits an explicit **MVP FR Traceability Table** mapping `FR-07`–`FR-15`, `FR-19`, and `FR-20` (and `AC-07`–`AC-15`, `AC-19`, `AC-20`, while keeping `FR-21`–`FR-23` deferred) to pipeline stages and verification boundaries as required by `TASK-BRIEF.md` Section 12 criterion 7.
  - `docs/CHANGE-LOG.md` has not been updated with `TG-006` acceptance closure or `TG-007` submission.
- **Impact:**
  Traceability auditability across `TG-002`–`TG-007` is incomplete, and `CHANGE-LOG.md` lags behind `ACCEPTANCE-LOG.md` and `WORKFLOW-STATUS.md`.
- **Recommended Fix:**
  Add a compact MVP FR traceability table (`FR-07`–`FR-15`, `FR-19`, `FR-20`; `FR-21`–`FR-23` deferred) to `AI-PIPELINE-DESIGN.md` `v0.2.0`, and synchronize `docs/CHANGE-LOG.md` with `TG-006` closure and `TG-007` `v0.2.0` submission.
- **Verification Criteria:**
  Traceability table covers all 11 AI/pipeline MVP FRs (`FR-07`–`FR-15`, `FR-19`, `FR-20`) verified by Python check, and `CHANGE-LOG.md` matches `ACCEPTANCE-LOG.md`.

---

### `TG7-F-002` — `HIGH`: Missing OpenAI-Compatible Model Output JSON Schema & Unreliable Direct LLM Character-Offset Counting
- **Evidence:**
  - `docs/architecture/AI-PIPELINE-DESIGN.md` lines 38–40 state: *"Model proposes only fact type, literal professional value, original term, evidence and unknown categories. Server assigns trusted IDs/versions, maps skills and validates the final envelope below. Never accept model-supplied identity, version, normalized skill mapping or assertion of absence."*
  - Yet lines 46–271 provide **only** the server-finalized `Extraction` wire schema (containing `extractionId`, `canonicalSkillId`, `taxonomyVersion`, `ambiguityStatus`, and Draft 2020-12 `allOf` / `if` / `then` / `else` constructs, which OpenAI Structured Outputs `strict: true` rejects), and omit the actual **Model Output JSON Schema** sent to `ExtractionProvider`!
  - Furthermore, line 40 expects the LLM to emit raw `[start, end)` integer code-point indices directly over an `8,000`-code-point window (`lines 36, 40`), and line 172 sets `evidence.items.properties.end.minimum` to `0` instead of `1` (contradicting `0 <= start < end`).
  - Finally, line 163 sets `Suggestion.evidence[].path` to `"/text"`, without explicitly clarifying its relationship to `TG-006` `API-CONTRACT.md` line 268's `FactWrite.evidencePath` (`"/suggestions/0/evidence/0"` JSON Pointer).
- **Impact:**
  1. `TG-026`/`TG-027` cannot pass the Draft 2020-12 `if/then/else` wire schema to OpenAI Structured Outputs (`strict: true`), and lacks an exact contract for the raw provider response.
  2. Real LLMs (`gpt-4o-mini`) reliably fail at counting exact raw character offsets across multi-kilobyte text, causing unnecessary `INVALID_EXTRACTION` failures during `TG-026`/`TG-041` experiments unless offsets are deterministically grounded server-side from verbatim model quotes!
- **Recommended Fix:**
  1. Add a separate, strict **Provider Model Output JSON Schema** (compatible with OpenAI Structured Outputs `strict: true`: no `if`/`then`/`else`, `additionalProperties: false`, all fields in `required`, zero server-owned IDs/versions/mappings) distinct from the **Server-Finalized `Extraction` Wire Schema** (and fix `end.minimum: 1` on the wire schema).
  2. Adopt **quote-anchored deterministic server-side offset grounding**: the model emits verbatim `quote` (`1–512` code points copied from the redacted window, optionally paired with a `lineIndex` from line-numbered input) rather than raw character arithmetic; the deterministic Java validator resolves exact `[start, end)` Unicode code-point offsets in the redacted/normalized text (rejecting zero matches, masked-interval overlaps, or unanchored ambiguous repeats) and persists the verified `[start, end)` spans in `Extraction.evidence` (keeping `TG-006`'s wire contract unchanged!).
  3. Explicitly note that `Suggestion.evidence[].path = "/text"` identifies the normalized document stream while `TG-006` `FactWrite.evidencePath = "/suggestions/{i}/evidence/{j}"` is the JSON Pointer into the committed `Extraction` document.
- **Verification Criteria:**
  Both strict Model Output JSON Schema and Server-Finalized Extraction Wire Schema parse cleanly via `json.loads`; Python reference check proves verbatim quote grounding resolves exact `[start, end)` on surrogate-pair text while rejecting masked overlaps and ungrounded quotes.

---

### `TG7-F-003` — `HIGH`: `cost_entry.operation_key` Leaks Internal IDs/Content Hashes & Relies on Unmodeled `embedding` Attempt Counter
- **Evidence:**
  - `docs/architecture/AI-PIPELINE-DESIGN.md` line 291 defines: *"Unique internal identities `extract:<processing_job_id>:<generation>`, `embed:<document_id>:<content_hash>:<model_version>:<attempt>`, `qembed:<request_uuid>` (new UUID per separately authorized attempt). Expose opaque operation tokens only."*
  - Accepted `docs/architecture/DATABASE-DESIGN.md` `v0.2.0` line 84 defines `cost_entry.operation_key` as *"globally unique operation_key (opaque request UUID plus attempt ordinal)"*, and lines 79–80 (`search_document`, `embedding`) have **no** durable `attempt` counter column.
  - Accepted `docs/api/API-CONTRACT.md` `v0.2.0` line 170 exposes `CostEntry.operationKey` directly on `GET /admin/ai-usage/entries` requiring *"Only return opaque operation identities"*.
- **Impact:**
  1. Storing raw `extract:<processing_job_id>:<generation>` or `embed:<document_id>:<content_hash>:<model_version>:<attempt>` in `cost_entry.operation_key` would leak internal `processing_job_id`, `document_id`, and `content_hash` values through `GET /admin/ai-usage/entries` (contradicting `TG-005` line 84 and `TG-006` line 170).
  2. Referencing `<attempt>` for embeddings without a persisted attempt sequence on `search_document`/`embedding` creates an undefined key component on retry after crash/timeout.
- **Recommended Fix:**
  Specify an opaque `operation_key` format matching `TG-005` `v0.2.0` line 84 (e.g., `<opaque_request_uuid>:<attempt_ordinal>` for durable `processing_job` attempts where `request_uuid` is a separate non-navigable UUID or HMAC/UUIDv5 token, and a fresh `<attempt_uuid>:1` for each separately authorized embedding or query-embedding attempt), guaranteeing `operationKey` exposed in `GET /admin/ai-usage/entries` never embeds `processing_job_id`, `document_id`, or `content_hash`!
- **Verification Criteria:**
  `operation_key` design matches `DATABASE-DESIGN.md` `v0.2.0` line 84 and `API-CONTRACT.md` `v0.2.0` line 170 without requiring unmodeled `search_document` columns or exposing internal IDs/hashes.

---

### `TG7-F-004` — `MEDIUM`: Scan-Only Watermark Bypass, Post-Admission Empty-Text Gap, Window Split Boundary, and Budget-Refusal Retry Clarity
- **Evidence:**
  - `AI-PIPELINE-DESIGN.md` line 18 defines `SCAN_ONLY_UNSUPPORTED` strictly as *"visible image content and **zero** Unicode letters/digits"*, and states *"Empty or blank content without page images is invalid input"* without mapping a post-admission admitted empty-text file (valid PDF/DOCX container with 0 text and 0 images) in the Failure table (`lines 20–28`).
  - Line 36 bounds the single MVP window to `<= 8,000` code points without specifying word/line-boundary snapping (preventing mid-word truncation of a skill or token) or clarifying window-relative vs document-absolute offset coordinates when `baseOffset > 0`.
  - Line 289 states *"Refused extraction dispatch with no allowed mock fails safely with `ATTEMPTS_EXHAUSTED` when no executable attempt remains"* without clearly stating that a hard budget-gate denial (disabled gate, zero headroom, unverified pricing) terminates immediately rather than wasting 3 backoff retries.
- **Impact:**
  Scanned PDFs containing brief scanner watermarks (`"Page 1"` / `"Scanned by..."`) would bypass `SCAN_ONLY_UNSUPPORTED` and hit AI extraction; admitted blank PDFs lack a defined terminal `Failure` code; mid-word truncation at `8,000` code points corrupts edge tokens; and hard budget refusals could needlessly spin retries.
- **Recommended Fix:**
  1. Tighten `SCAN_ONLY_UNSUPPORTED` detection to deterministic low-text-with-images heuristics (e.g., raster images present AND `< 50` non-whitespace Unicode letters/digits total or `< 20` per image-bearing page) — `0` AI calls, `0` retries.
  2. Map post-admission valid PDF/DOCX with zero extractable text and no images explicitly in the Failure table (e.g., terminal `FAILED / INVALID_EXTRACTION`, `0` AI calls, `0` retries).
  3. Specify snapping the `<= 8,000` code-point window end backward to the last newline/whitespace boundary, and confirm deterministic grounding maps window offsets cleanly to document-absolute `[start, end)` via `+ baseOffset`.
  4. Explicitly state that a hard AI gate refusal (disabled gate, zero headroom, unverified tariff/reconciliation) fails immediately to terminal `FAILED / ATTEMPTS_EXHAUSTED` (with redacted operational gate-denial log and `0` paid calls) without burning backoff retries.
- **Verification Criteria:**
  All four edge cases are unambiguously covered in `AI-PIPELINE-DESIGN.md` `v0.2.0` and exercised in the Python reference verification.

---

### `TG7-F-005` — `LOW`: Projection Privacy Rationale, RRF Pool Depth Note, and Worked Taxonomy Asset Fixture
- **Evidence:**
  - `AI-PIPELINE-DESIGN.md` line 279 includes only `headline`, `location`, `experienceBand`, and owner-confirmed `SKILL` triples in profile `search_document` projections (deliberately excluding `EXPERIENCE`/`EDUCATION`/`PROJECT`/`CERTIFICATE`/`LANGUAGE` to match `TG-006` `Projection`), without stating that privacy-leakage rationale explicitly.
  - Line 281 caps per-list RRF inputs at `100` unique eligible items without noting the resulting bounded hybrid pagination depth (`<= 200` fused hits in MVP, configurable for `TG-040`/`TG-041` evaluation).
  - Section `Taxonomy (FR-10)` (`line 275`) lacks a compact fenced JSON example showing the versioned taxonomy asset schema and non-collapsing entries (`Spring Framework` vs `Spring Boot`, `Java` vs `JavaScript`, `PostgreSQL` vs `SQL`).
- **Impact:**
  Minor clarity polish improving maintainability for `TG-028`, `TG-033`, `TG-038`, and `TG-040`.
- **Recommended Fix:**
  Add a 1-sentence privacy rationale on profile projection fields, note the configurable `K_pool = 100` RRF window for Phase 6 evaluation, and include one validated JSON taxonomy asset example tested by the Python script.
- **Verification Criteria:**
  Updated text and taxonomy JSON example parse cleanly and pass non-collapsing assertions in Python.

---

## 4. Reviewer Sign-off & Next Action
- **Round 1 Verdict:** **`CHANGES_REQUESTED`** (`AI-PIPELINE-DESIGN.md` `v0.1.0` is blocked from technical acceptance until `TG7-F-002` and `TG7-F-003` (`HIGH`) along with `TG7-F-001`, `TG7-F-004` (`MEDIUM`), and `TG7-F-005` (`LOW`) are resolved in `v0.2.0`).
- **Next Step:** Codex revises `docs/architecture/AI-PIPELINE-DESIGN.md` to `v0.2.0` addressing `TG7-F-001`–`TG7-F-005`, appends Round 2 verification results & new SHA-256 to `docs/coordination/tasks/TG-007/IMPLEMENTATION-REPORT.md`, updates `CHANGE-LOG.md` & `WORKFLOW-STATUS.md` (`READY_FOR_REVIEW`), and returns for Antigravity Round 2 independent verification.

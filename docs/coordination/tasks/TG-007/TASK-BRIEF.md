# TASK-BRIEF — TG-007: AI Pipeline Design

## 1. Task ID
`TG-007` — AI Pipeline Design (Phase 1, Milestone `M1.2 Technical Design`)

## 2. Brief Version
`v1.0.1` (2026-11-30)

> **Standing Authorization & Governance Update (`2026-11-30`):** Product Owner **Bùi Võ Duy Vũ** has issued standing roadmap pre-authorization (**Autonomous Development — Demo Approval Only**) covering all 58 tasks within the approved requirements, architecture, and USD 10 lifetime budget cap. Under this standing authorization: (a) per-task plan approval and per-document acceptance pauses are replaced by Antigravity independent quality gates (`REVIEW_PASS`), (b) Product Owner approval remains **mandatory** at Demo Approval Gates (`TG-010`, `TG-017`, `TG-022`, `TG-029`, `TG-036`, `TG-058`) and Exception Approval Gates (any spending `> USD 0`, major architecture/scope change, system-impacting installs, destructive/irreversible actions, sensitive permissions, public repo/deployment, serious security/privacy/data-loss risk, or unresolvable blocker after 3 fix rounds), and (c) standing authorization does **not** certify future task completion.
>
> **Execution Sequence for Codex:** (1) Record the standing authorization in `AGENTS.md`, `docs/coordination/PROTOCOL.md`, and `docs/DECISION-LOG.md`; (2) close `TG-006` (`docs/api/API-CONTRACT.md` `v0.2.0`, SHA-256 `d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc`) to `ACCEPTED` (`6/58`) per `TG-006/REVIEW-REPORT.md` (`REVIEW_PASS`) and `ACCEPTANCE-LOG.md` line 33; (3) execute `TG-007` directly under this brief (`v1.0.1`, adopting the in-scope `P1`/`P2` defaults in Section 19) and submit `docs/architecture/AI-PIPELINE-DESIGN.md` (`v0.1.0`) for Antigravity independent review (`READY_FOR_REVIEW`).

## 3. Objective
Design an end-to-end, deterministic-where-possible, privacy-redacted, prompt-injection-resistant, and budget-bounded AI & document processing pipeline (`docs/architecture/AI-PIPELINE-DESIGN.md`) covering Java PDF/DOCX parsing and normalization, durable job retry/lease timing, provider adapter boundaries (mock default + gated OpenAI experiment path), strict evidence-bound structured extraction, versioned skill normalization, redacted versioned embedding generation, deterministic RRF/fallback mechanics, and conservative micro-USD worst-case cost estimation.

## 4. Business Context
TalentGraph AI combines structured resume extraction, full-text search, semantic retrieval, and explainable candidate-facing matching under a strict **USD 10 lifetime project cap** and a **synthetic-data-only** portfolio constraint. AI outputs are untrusted suggestions (`BR-03`, `BR-04`), never verified credentials or automated hiring decisions (`BR-07`). Without rigorous parser resource bounds, Unicode text normalization rules, evidence-offset verification, PII redaction before outbound provider calls, strict JSON schema validation, taxonomy non-collapsing guarantees, vector compatibility checks, and worst-case ceiling cost estimation, downstream Phase 4–5 implementation (`TG-024`–`TG-036`) risks parser DoS/zip bombs, prompt injection, hallucinated skills, vector-space corruption, or unexpected AI charges.

## 5. Prerequisites
All upstream Phase 1 baselines are **ACCEPTED** (with `TG-006` `v0.2.0` passing independent Round 2 `REVIEW_PASS` and matching the Product Owner's recorded acceptance):
- `TG-001` (`v0.3.0`, historical `v0.2.0`): `docs/product/PRD.md`, `docs/product/MVP-SCOPE.md`, `docs/product/PRODUCT-ROADMAP.md`, `docs/product/BUDGET-POLICY.md`, `docs/product/ACCEPTANCE-LOG.md`
- `TG-002` (`v0.2.0`): `docs/requirements/SRS.md`, `docs/requirements/USER-STORIES.md`, `docs/requirements/ACCEPTANCE-SCENARIOS.md`
- `TG-003` (`v0.1.1`): `docs/requirements/BUSINESS-RULES.md`, `docs/requirements/USE-CASES.md`, `docs/requirements/STATE-TRANSITIONS.md`, `docs/requirements/PERMISSION-MATRIX.md`, `docs/requirements/REQUIREMENTS-TRACEABILITY.md`
- `TG-004` (`v0.1.0`): `docs/architecture/SYSTEM-ARCHITECTURE.md`, `docs/DECISION-LOG.md`
- `TG-005` (`v0.2.0`): `docs/architecture/DATABASE-DESIGN.md` (SHA-256 `915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378`, including `D1`/`D2`)
- `TG-006` (`v0.2.0`): `docs/api/API-CONTRACT.md` (SHA-256 `d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc`, including `A1`/`A2`, `Extraction`/`Suggestion` envelope, `Failure` enum, `Search` modes, and `Explanation` contract)

## 6. Scope
Produce **one authoritative English technical design document** at `docs/architecture/AI-PIPELINE-DESIGN.md` covering:
1. **Pipeline Topology & Module Boundaries (`TG-004` Alignment):**
   - Stage-by-stage data flow inside the Spring Boot Modular Monolith and bounded in-JVM worker: `Ingested Private Object` → `Java Parser & Normalizer` → `Pre-Provider Redactor` → `AI Usage Budget Gate & Provider Adapter` → `Schema & Evidence Validator` → `Skill Normalizer` → `Committed Extraction` → `Owner Review (D2)` → `Synchronous FTS Search Document` → `Async Versioned Embedding Worker` → `Eligible Hybrid/Semantic/Keyword Retrieval & RRF`.
   - Strict rule: no database transactions or row locks held during PDF/DOCX parsing, object storage I/O, or outbound provider HTTP calls.
2. **Java PDF/DOCX Parsing, Safety Bounds & Deterministic Text Normalization (`FR-07`, `NFR-02`, `TG-024`):**
   - Exact file validation & parser limits (Java-first Apache PDFBox / Apache POI direction): max compressed upload `10 MiB`, magic-byte + media-type + extension matching, DOCX ZIP entry count / max uncompressed bytes / max compression ratio (zip-bomb protection) + XXE disabled on XML parsers, PDF page cap & encrypted/password-protected rejection, wall-time cap (`30s` default from `SRS`) + max extracted character/code-point cap + bounded worker concurrency/memory guardrails.
   - Deterministic Unicode normalization pipeline (e.g., NFC, consistent LF line endings, control-character stripping, deterministic whitespace rules) so zero-based half-open Unicode code-point offsets `[start, end)` (`<= 512` code points per span per `TG-006` line 162) are 100% reproducible for `sourceRevision`.
   - Deterministic scan-only PDF detection heuristic (`SCAN_ONLY_UNSUPPORTED`, `0` AI calls, `0` retries) and exact mapping of all parser/ingestion errors to `TG-006`'s `Failure` enum (`SCAN_ONLY_UNSUPPORTED`, `CORRUPT_ARCHIVE`, `OVERSIZED`, `UNSAFE_CONTENT`, `INVALID_EXTRACTION`, `ATTEMPTS_EXHAUSTED`).
3. **Durable Job Processing, Lease & Retry Mechanics (`FR-08`, `NFR-03`, `TG-025`):**
   - Exact lease TTL, heartbeat/non-heartbeat choice, recovery polling interval, max `3` total attempts (`SRS`), exponential backoff + jitter schedule, and `clock_timestamp()` publication fence matching `TG-005` `processing_job`.
   - Complete classification table: permanent failures (immediate `FAILED`, no retry) vs transient failures (requeue to `PENDING` with `next_attempt_at` if `attempts < 3`, else `FAILED` with `ATTEMPTS_EXHAUSTED`).
   - Exact behavior when a transient AI provider timeout occurs (`DISPATCHING → UNCERTAIN` hold retained; retry requires a **fresh** affordable approved reservation with a new `operation_key` and never reuses the ambiguous attempt!).
4. **Pre-Provider Redaction & Prompt-Injection Defense (`BR-04`, `BR-05`, `BR-08`, `FR-09`, `TG-026`, `TG-027`):**
   - Deterministic pre-provider redaction rules stripping/replacing direct identifiers (emails, phone numbers, physical addresses, URLs/handles, personal IDs) with stable length-preserving or offset-mapped placeholders **while preserving exact code-point offset traceability** back to normalized source text! (Critical design point: specify clearly how `evidence` offsets remain valid after redaction!)
   - Prompt-injection defense architecture: system/user message separation, explicit untrusted-data framing, zero tool/function calling, zero outbound URL fetching, bounded `max_tokens` output, strict JSON Schema validation (`additionalProperties: false`), sensitive-attribute rejection (age, gender, religion, ethnicity, etc.), and deterministic post-model verification of every `evidence` span against the normalized source text.
5. **Versioned Extraction JSON Schema & Validation Rules (`FR-09`, `TG-027`):**
   - Complete versioned extraction schema (`schemaVersion`, `promptVersion`, `modelVersion`, `taxonomyVersion`) aligned 1-to-1 with `TG-006` `Extraction` and `Suggestion` envelopes (`SKILL`, `EXPERIENCE`, `EDUCATION`, `PROJECT`, `CERTIFICATE`, `LANGUAGE`; `unknownFields[]`; `evidence[{path, start, end}]`).
   - Exact handling of malformed JSON, schema violation, hallucinated quotes/out-of-bounds offsets, oversized extraction payloads (bounded byte/item limits matching `TG-005` `extraction`), and partial vs whole-response rejection (specifically: never fabricate credentials, never turn an omission into `CONFIRMED_MISSING`, retain unknowns explicitly).
6. **Versioned Skill Normalization & Taxonomy Contract (`FR-10`, `TG-028`, `TG-038`):**
   - Versioned application-asset taxonomy structure (`taxonomyVersion`, `canonicalSkillId` UUID, display name, exact alias list, explicit **do-not-collapse** boundary examples such as `Spring Framework` vs `Spring Boot`, `Java` vs `JavaScript`, `PostgreSQL` vs `SQL`, and ambiguous token rules).
   - Normalization pipeline: deterministic token/case/punctuation matching -> `MAPPED` vs `AMBIGUOUS` vs `UNMAPPED` (retaining `originalTerm` always, setting `taxonomyVersion` and `ambiguityStatus` to `null` on non-skill suggestions per `TG-006` `v0.2.0`).
   - Taxonomy version upgrade / derivation invalidation rules (no silent mutation of existing `profile_fact` or `job` requirements).
7. **Embedding Generation, Versioning, Compatibility & Retrieval/RRF Mechanics (`FR-11`–`FR-15`, `FR-20`, `TG-031`–`TG-035`):**
   - Canonical projection text construction for `job` and opted-in `profile` (`search_document.authorized_text`), excluding private/unapproved/raw CV bytes, and exact `content_hash` (SHA-256 over canonical UTF-8 projection text + `projection_version`).
   - `model_version` composite identity (`provider:model:preprocessVersion:dim`), vector dimension validation (`vector_dims(vec) = dimensions`), finite + non-zero L2 norm guard (`norm > 0` preventing cosine `<=>` `NaN`), and zero cross-version vector mixing.
   - Deduplication & invalidation rules scoped strictly to authorized owner/projection + `content_hash` + `model_version` (`BR-09`, `AC-11a/b`), plus query-embedding caching boundaries (`TG-046` deferred).
   - Deterministic retrieval & RRF specification: exact cosine distance baseline (`<=>`), common pre-ranking eligibility & metadata filters, per-list item deduplication, RRF formula (`1 / (k + rank)` with explicit default `k = 60`, missing-list contribution = `0`), deterministic tie-break (`id ASC`), and `HYBRID` / `SEMANTIC_ONLY` / `KEYWORD_ONLY` / `KEYWORD_FALLBACK` (`FR-20`) failure semantics.
   - Candidate-facing explainable fit & skill-gap boundary (`FR-14`/`FR-15`): versioned `scoringVersion`, explicit separation of `SUPPORTED` / `CONFIRMED_MISSING` / `UNKNOWN` (and `AVAILABLE` / `UNKNOWN` / `UNAVAILABLE` components with `score: null`, never substituting `0`), explicitly noting initial weights (`45% / 30% / 20% / 5%`) and aggregation/calibration remain unvalidated hypotheses finalized in `TG-034`/`TG-042`.
8. **AI Provider Boundary, Mock Default & Worst-Case Budget Reservation Math (`FR-19`, `BUDGET-POLICY.md`, `TG-026`, `TG-029`):**
   - Provider interface contract (`ExtractionProvider`, `EmbeddingProvider`) with:
     - **In-process Deterministic Mock Provider (default for local dev & CI, `USD 0`)**: deterministic rule/fixture-based extraction and deterministic normalized non-zero unit-vector hashing so all MVP tests and demos run offline reproducibly without API keys!
     - **Gated OpenAI Adapter (off by default)**: requires explicit PO approval, reconciled billing, non-public environment, synthetic fixture check, pinned model snapshot ID, live pricing verification, and atomic `AI Usage` reservation (`project_budget` → `budget_envelope` → `cost_entry`).
   - Exact worst-case cost reservation formula: `ceil_micro_usd((maxInputTokens * inputRate + maxOutputTokens * outputRate) * (1 + taxFeeBuffer))` rounded UP to `NUMERIC(14, 6)` (`ROUND_CEILING`), plus deterministic `operation_key` construction (`extract:<processing_job_id>:<generation>` / `embed:<document_id>:<content_hash>:<model_version>:<attempt>` / `qembed:<request_uuid>`), and fail-closed refusal when pricing/reconciliation/headroom is unavailable.

## 7. Out of Scope
- Writing Java/Python source code, Flyway migrations, prompt text resource files, Docker files, or installing PDFBox/POI/OpenAI SDK (`TG-011`–`TG-036`).
- Initializing Git or calling any live OpenAI API or spending any portion of the USD 10 budget.
- Designing threat models, JWT/cookie transport, storage IAM, or retention TTLs (`TG-008`) — except respecting `TG-008` boundaries for redaction and private storage.
- Implementing OCR, multi-provider routing, local LLM hosting, RAG chat, fine-tuning, or HNSW/IVFFlat tuning (`TG-047`).
- Finalizing calibrated matching weights or fairness audit outcomes (`TG-034`/`TG-042`/`TG-043`) or exposing optional `FR-21`–`FR-23`.

## 8. Technical Requirements
1. **Strict Upstream Alignment:** Every enum (`Failure`, `ProcessingState`, `ambiguityStatus`, `assertionStatus`, `RetrievalMode`, `Component.status`, `CostEntry.state`), field constraint (`<= 512` code-point evidence spans, `NUMERIC(14, 6)` micro-USD, `10 MiB` max file, max `3` attempts), and module boundary MUST match `TG-003`–`TG-006` without drift.
2. **Offset-Safe Redaction:** Must explicitly solve how evidence offsets `[start, end)` remain accurate and verifiable when direct identifiers are redacted before provider calls (e.g., deterministic length-preserving redaction tokens or explicit redacted-to-normalized offset mapping — never breaking evidence offset validation!).
3. **Zero Silent Failures or Hallucinated Data:** Every validation failure, prompt-injection attempt, scan-only PDF, zero-norm vector, model mismatch, or budget denial must map to a deterministic observable state (`FAILED` with safe `Failure` code, `KEYWORD_FALLBACK`, `503`, or refused dispatch with zero paid calls).
4. **Reproducible Mock Parity:** Mock extraction and mock embedding providers must satisfy the **exact same** schema validation, evidence-offset checks, vector-dimension/non-zero-norm checks, and `AI Usage` telemetry pipeline (at `USD 0.000000`) as the gated OpenAI adapter so CI verifies the real validation code paths.
5. **Honest Budget & Pricing Governance:** Must NOT hardcode stale OpenAI prices as permanent truth; document an illustrative pricing calculation fixture clearly labeled **illustrative — verify live provider rates before any paid approval**, and require fail-closed behavior if current pricing is unverified.

## 9. Implementation Strategy
1. Update `AGENTS.md`, `docs/coordination/PROTOCOL.md`, and `docs/DECISION-LOG.md` to record Product Owner Bùi Võ Duy Vũ's standing authorization (`Autonomous Development — Demo Approval Only`, dated `2026-11-30`), explicitly preserving all Demo Approval Gates (`TG-010`, `TG-017`, `TG-022`, `TG-029`, `TG-036`, `TG-058`) and Exception Approval Gates.
2. Close `TG-006` `v0.2.0` to `ACCEPTED` (`6/58`) by verifying SHA-256 `d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc` against `TG-006/REVIEW-REPORT.md` (`REVIEW_PASS`) and `ACCEPTANCE-LOG.md` line 33.
3. Audit all `TG-007` handoffs across `SRS.md`, `TG-003`, `TG-004`, `TG-005` `v0.2.0`, and `TG-006` `v0.2.0`, applying the in-scope `P1`/`P2` defaults under standing authorization.
4. Author `docs/architecture/AI-PIPELINE-DESIGN.md` (`v0.1.0`, English) with structured tables, end-to-end ASCII/Mermaid pipeline diagram, complete JSON Schema for extraction output, exact parser/retry/backoff bounds, offset-preserving redaction specification, taxonomy & alias rules, embedding/RRF specification, mock vs gated OpenAI contract, and worst-case micro-USD reservation math with worked numerical examples.
5. Run reproducible static Python verification validating: (a) upstream `TG-005` & `TG-006` digests, (b) every fenced JSON/JSON-Schema example parses cleanly (`json.loads`), (c) evidence offset examples actually slice the sample normalized text identically (`text[start:end]` verified in Python!), (d) RRF deterministic tie-break & missing-list reference calculation, (e) micro-USD ceiling reservation formula reference calculation, (f) exact enum consistency with `TG-005` & `TG-006`, and (g) valid local links/anchors.
6. Write `docs/coordination/tasks/TG-007/IMPLEMENTATION-REPORT.md` and update `WORKFLOW-STATUS.md`, `TASK-BOARD.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md`, `KNOWLEDGE-BASE.md`, `INTERVIEW-HANDBOOK.md`, and `ACCEPTANCE-LOG.md` (`IN_REVIEW`).

## 10. Expected Deliverables
1. Governance update in `AGENTS.md`, `docs/coordination/PROTOCOL.md`, and `docs/DECISION-LOG.md` recording `Autonomous Development — Demo Approval Only` (standing authorization from `2026-11-30`).
2. Formal closure of `TG-006` `v0.2.0` to `ACCEPTED` (`6/58`) on `TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `PROJECT-CONTEXT.md`, and `CHANGE-LOG.md`.
3. `docs/architecture/AI-PIPELINE-DESIGN.md` (`TG-007 v0.1.0`, `IN_REVIEW`, English).
4. `docs/coordination/tasks/TG-007/IMPLEMENTATION-REPORT.md` containing reproducible Python verification script, exact stdout, SHA-256 digest, explicit `NOT_VERIFIED` runtime limitations, and downstream handoffs (`TG-008`, `TG-024`–`TG-036`, `TG-038`, `TG-041`–`TG-042`, `TG-047`).
5. Synchronized project tracking & knowledge documents (`WORKFLOW-STATUS.md`, `TASK-BOARD.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md`, `KNOWLEDGE-BASE.md`, `INTERVIEW-HANDBOOK.md`, `ACCEPTANCE-LOG.md`).

## 11. File Ownership
- **Technical Lead / Independent Reviewer (Antigravity):** Owns writing ONLY `docs/coordination/tasks/TG-007/TASK-BRIEF.md` and `docs/coordination/tasks/TG-007/REVIEW-REPORT.md`. Read-only on all other files.
- **Implementation Engineer (Codex):** Owns writing `AGENTS.md`, `docs/coordination/PROTOCOL.md`, `docs/DECISION-LOG.md`, `docs/architecture/AI-PIPELINE-DESIGN.md`, `docs/coordination/tasks/TG-007/IMPLEMENTATION-REPORT.md`, `docs/coordination/WORKFLOW-STATUS.md`, `docs/TASK-BOARD.md`, `docs/CHANGE-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/BUDGET-TRACKER.md`, `docs/KNOWLEDGE-BASE.md`, `docs/INTERVIEW-HANDBOOK.md`, `docs/product/ACCEPTANCE-LOG.md`.
- **Prohibited Changes:** Must NOT modify accepted `TG-001`–`TG-006` baseline documents (`docs/product/PRD.md`, `MVP-SCOPE.md`, `PRODUCT-ROADMAP.md`, `BUDGET-POLICY.md`, `docs/requirements/*`, `docs/architecture/SYSTEM-ARCHITECTURE.md`, `docs/architecture/DATABASE-DESIGN.md`, `docs/api/API-CONTRACT.md`), historical archives, or prior `tasks/TG-005/*` & `tasks/TG-006/*` files. Must NOT create source code, `.git`, or infrastructure files.

## 12. Acceptance Criteria
1. **End-to-End Pipeline & Safety Bounds:** Concrete parser limits (PDF/DOCX size, zip ratio/entries, XXE, page/character limits, `30s` wall time, scan-only heuristic) and exact mapping to all 6 `TG-006` `Failure` codes.
2. **Durable Retry & Lease Consistency:** Concrete lease TTL, max `3` attempts, exponential backoff + jitter, permanent vs transient matrix, `clock_timestamp()` fence, and budget-safe retry rules (fresh reservation required after timeout).
3. **Extraction Schema, Offset-Safe Redaction & Prompt-Injection Defense:** Validated JSON Schema matching `TG-006` `Extraction`/`Suggestion`, explicit offset-preserving redaction algorithm, prompt-injection threat/mitigation matrix, sensitive-attribute ban, and Python-verified `text[start:end]` evidence offset examples.
4. **Skill Normalization & Taxonomy Rules:** Versioned alias asset format, `MAPPED`/`AMBIGUOUS`/`UNMAPPED` rules, explicit non-collapsing guardrails, and `null` skill-mapping fields for non-skill facts matching `TG-006` `v0.2.0`.
5. **Embedding Versioning, Compatibility & RRF:** Canonical projection & `content_hash`, composite `model_version`, dimension + finite/non-zero-norm checks, exact pgvector cosine baseline, deterministic RRF (`k = 60`, `id ASC` tie-break), `HYBRID`/`SEMANTIC_ONLY`/`KEYWORD_ONLY`/`KEYWORD_FALLBACK` alignment, and honest `FR-14`/`FR-15` unknown handling (`TG-034`/`TG-042` hypothesis label).
6. **Mock Parity & Micro-USD Budget Math:** Deterministic offline mock contract (`USD 0`) + gated OpenAI contract with exact `ROUND_CEILING` micro-USD formula, worked numerical examples, deterministic `operation_key`, and fail-closed unverified-pricing rule.
7. **Traceability, Budget & Honesty:** All relevant MVP FRs (`FR-07`–`FR-15`, `FR-19`, `FR-20`) traced; `FR-21`–`FR-23` excluded; incremental spend = `USD 0`; runtime parser/LLM/pgvector measurements explicitly marked `NOT_VERIFIED`.

## 13. Testing Requirements
Since `TG-007` is a Phase 1 design task:
- **Static & Reference-Model Verification (Required now via reproducible Python script):**
  - Verify upstream `TG-005` & `TG-006` SHA-256 digests and all local Markdown links/anchors.
  - Validate all fenced JSON / JSON Schema blocks with `json.loads(...)`.
  - Exercise a minimal Python reference check verifying: (a) offset-safe redaction + `normalized_text[start:end]` slice matching for sample evidence spans, (b) deterministic RRF fusion with duplicate-item dedup, missing-list `0` contribution, and `id ASC` tie-break, (c) alias normalization preserving distinct related skills (`Spring Framework` != `Spring Boot`), (d) zero-norm vector rejection, and (e) `ROUND_CEILING` micro-USD worst-case reservation math.
  - Verify 100% enum agreement with `TG-005` & `TG-006`.
- **Deferred Runtime Verification (Handed to `TG-024`–`TG-043`):**
  - Explicitly mark Apache PDFBox/POI parsing tests, zip-bomb/corrupt/scan-only fixtures, live prompt-injection adversarial tests, mock vs gated OpenAI integration tests, and Precision/Recall/MRR/nDCG/latency benchmarks as `NOT_VERIFIED` at Phase 1.

## 14. Security Considerations
- **Prompt Injection (`BR-04`, `NFR-02`):** Resume text is strictly untrusted data — zero tool calls, strict schema validation, source-text offset verification, and bounded output tokens.
- **PII & Sensitive Attributes (`BR-05`, `BR-08`):** Deterministic pre-provider redaction strips direct identifiers before any outbound call; extraction schema explicitly forbids inferring age, gender, ethnicity, religion, or protected attributes; zero raw CV text or secrets in telemetry/logs/errors/`cost_entry`.
- **Parser DoS (`NFR-02`):** Hard bounds on upload bytes (`10 MiB`), DOCX zip expansion ratio/entry count, XXE disabling, PDF page/object limits, extracted text length, and `30s` wall-time deadline inside bounded worker concurrency.
- **Public Demo & Key Isolation (`BUDGET-POLICY.md`):** Paid provider disabled by default; zero production API keys in repo, CI, or public demo; mock provider used everywhere unless explicitly approved locally by Product Owner.

## 15. Budget Constraints
- **Hard Total Project Cap:** `USD 10.00` lifetime across all 58 tasks.
- **Approved Budget for `TG-007`:** `USD 0.00`.
- Zero paid OpenAI calls, zero benchmark experiments, zero new paid services/tools in `TG-007`.
- Design must guarantee fail-closed enforcement and upward micro-USD rounding before any future paid call (`TG-026`/`TG-029`/`TG-041`).

## 16. Risks and Trade-offs
1. **Length-preserving redaction vs offset-map translation:** Replacing PII with fixed-length mask tokens (e.g., `[REDACTED____]` matching original code-point length) keeps `[start, end)` offsets directly identical between redacted text and normalized source text with zero translation bugs, at the tiny cost of revealing approximate token length (mitigated because synthetic fixtures contain no real PII); alternatively, an explicit offset map hides length completely at slightly higher implementation complexity. `TG-007` should select one cleanly and document the trade-off.
2. **Whole-response schema rejection vs partial item salvage:** Rejecting an entire malformed LLM response prevents partially corrupted JSON from sneaking past validation, while stripping individual items with unverified evidence spans (recording their fields in `unknownFields`) preserves valid evidence-backed suggestions. Must state exact acceptance threshold clearly.
3. **Fixed `1536`-dim OpenAI `text-embedding-3-small` vs truncated `512`-dim or local embeddings:** `1536` dims is standard and simple (`~66 MB` raw for 11k docs at Phase 6); `512` dims reduces memory/index size at potential recall cost; local models cut API cost to `$0` but add local hardware/JVM-Python runtime dependencies (`BUDGET-POLICY.md` requires review before deviating from the approved OpenAI provider baseline).
4. **In-JVM Java parser safety vs isolated worker process:** Running PDFBox/POI in-JVM fits MVP local simplicity (`TG-004`), with residual OOM/CPU contention risk mitigated by strict byte/page/time/concurrency bounds and documented trigger to split into a separate process when measured contention demands it.

## 17. Knowledge Transfer Requirements
In `IMPLEMENTATION-REPORT.md` and `docs/INTERVIEW-HANDBOOK.md` (Vietnamese with English technical terms), Codex must explain clearly (separating **designed pipeline** from **unmeasured runtime/ML results**):
1. **What & Why:** End-to-end resume-to-search AI pipeline architecture and why deterministic parsing, redaction, schema validation, and mock parity are essential.
2. **How:** Offset-safe redaction, Unicode code-point evidence verification, non-collapsing skill normalization, RRF (`k = 60`), and micro-USD worst-case reservation math.
3. **Trade-offs & Alternatives:** In-JVM Java parsing vs Python microservice; whole vs partial extraction validation; exact `1536`-dim OpenAI embeddings vs reduced dims/local models; fixed RRF vs learned rankers.
4. **Failure Modes:** Zip-bomb DOCX, scan-only PDF, prompt injection inside CV text, hallucinated skill with fake offset, zero-norm vector cosine `NaN`, provider timeout during `DISPATCHING`, and semantic outage `KEYWORD_FALLBACK`.
5. **Scaling & Evaluation Limits:** Why Phase 1 cannot claim Precision@10 or latency targets; how `TG-037`–`TG-043` and `TG-047`/`TG-050` will benchmark real models, weights, and indexes.
6. **Interview Q&A:** At least 4 concrete Junior-to-Mid interview questions & answers grounded in `TG-007` AI engineering decisions.

## 18. Definition of Done
`TG-007` transitions to `ACCEPTED` (`7/58`, Phase 1 `7/10`) under the Product Owner's standing authorization (`Autonomous Development — Demo Approval Only`, `2026-11-30`) ONLY when:
1. `AGENTS.md`, `docs/coordination/PROTOCOL.md`, and `docs/DECISION-LOG.md` accurately record the standing authorization while preserving all Demo Approval Gates and Exception Approval Gates.
2. `TG-006` `v0.2.0` is formally closed as `ACCEPTED` (`6/58`) by Codex using the verified SHA-256 and recorded PO decision.
3. Codex delivers `docs/architecture/AI-PIPELINE-DESIGN.md`, `docs/coordination/tasks/TG-007/IMPLEMENTATION-REPORT.md` with reproducible static/reference-model checks, and updated tracking/knowledge documents.
4. Antigravity completes independent review and records `REVIEW_PASS` (zero open `CRITICAL` or `HIGH` findings) in `docs/coordination/tasks/TG-007/REVIEW-REPORT.md`.
5. Codex records `TG-007` acceptance referencing both `REVIEW_PASS` + artifact SHA-256 and the standing authorization (`2026-11-30`) — never before `REVIEW_PASS`.

## 19. Authorization & In-Scope Design Defaults (`Standing Authorization Applied`)
Under Product Owner **Bùi Võ Duy Vũ**'s standing authorization (`2026-11-30`, `Autonomous Development — Demo Approval Only`), no per-task pause is required for `TG-007` (`USD 0` incremental cost; zero exception triggers). The following in-scope defaults are authorized by the Technical Lead within the accepted `TG-001`–`TG-006` baseline:
1. **Brief `v1.0.1`:** Authorized for immediate execution at `USD 0` incremental cost (offline mock default; zero live OpenAI calls in `TG-007`).
2. **In-Scope Default `P1` (Target OpenAI Model & Embedding Dimension Baseline):** Default to offline deterministic Mock Provider (`USD 0`) in local dev and CI; target a low-cost JSON-Schema-capable OpenAI extraction model (`gpt-4o-mini` class, pinned snapshot & live pricing verified prior to any future spending approval at `TG-026`) + `text-embedding-3-small` at **`1536` dimensions**, keeping the provider interface model-agnostic.
3. **In-Scope Default `P2` (Scan-Only PDF Fail-Fast Policy):** Fail scan-only / image-only PDFs deterministically at the Java parser gate as permanent `SCAN_ONLY_UNSUPPORTED` (`0` AI calls, `0` retries, keeping OCR out of MVP per `PRD` Section 3).
4. **Exception Gate Reminder:** Any paid API experiment, deviation from OpenAI/PostgreSQL baseline, or system-impacting tool install remains strictly gated by explicit Product Owner exception approval.

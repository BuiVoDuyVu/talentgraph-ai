# TG-031 — Embedding Generation, Vector Validation & Asynchronous Materialization

- **Task ID:** `TG-031` (Milestone `M5.1` — Search Engine, **Phase 5 `2/7`**)
- **Brief Version:** `v1.0.0` (`2026-12-15`)
- **Author:** Antigravity (Technical Lead, Solution Architect & Independent Reviewer)
- **Execution Lead:** Codex (Senior Software Engineer — Discovery Embedding Materialization, Vector Validation, Post-Lock Fence, Scheduled Worker, Unit & Live PostgreSQL 18 `pgvector` ITs, `TG-031/verify.py`, Official Records & Git) with Antigravity Independent `SEC-STD-001` Adversarial Review
- **Authority:** Standing Product Owner Roadmap Authority (`Full Autonomous Development — Final Acceptance Only`) + `CR-002` (`V2.1.0`, `e8c54f9`) + [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) + [AGENTS.md](../../../../AGENTS.md)
- **Predecessor:** `TG-030 v0.2.0 ACCEPTED` at `465c127abce69ced654210a65d50e85a18aed892` (`30/58` accepted roadmap tasks; Phase 5 `1/7`, `M5.1` `1/4`; `V1`–`V8` applied; `USD 20.00` ceiling active)
- **Branch:** `feature/TG-031-embedding-generation` (branched from `465c127`)
- **Budget Ceiling:** `USD 0.00` incremental external spend (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, zero live external API calls).

---

## 1. Objective

Deliver **Versioned Embedding Generation & Asynchronous `pgvector` Materialization** (`FR-11`, `AC-11a`, `AC-11b`, `TG-004`, `TG-005`, `TG-007`, `ADR-010`, `ADR-013`, `ADR-015`, `SEC-STD-001`) advancing **Phase 5 (`M5.1 Search Engine`, `2/4`)**:

1. Materialize deterministic, model-space-versioned embeddings (`mock:hash-1536:v1:1536` by default; `openai:text-embedding-3-small:v1:1536` only under explicit future approval) into PostgreSQL `embedding` (`pgvector`) strictly from eligible `v2` `search_document.authorized_text` projections via `EmbeddingProviderPort` and `AiModelRouterPort`.
2. Enforce **zero SQL transactions across provider/network I/O** paired with a **post-lock eligibility, revision, content-hash, and model-space fence** in canonical `TG-005` lock order before persisting any vector, ensuring concurrent edits, opt-outs, CV revocations, profile deletions, job closures, suppressions, or company disablements can NEVER resurrect or store stale vectors.
3. Enforce **strict vector & model-space validation** (exact `modelSpace`, exact configured `dimensions`, all floats finite, double-precision L2 norm `> 0`, zero silent model substitution) and **content-hash idempotency** (zero redundant provider calls when `(document_id, model_version, content_hash)` already exists, including across non-skill profile edits).
4. Provide bounded **asynchronous background materialization** (`@Scheduled`, disabled in `test` and `postgres-it` profiles for deterministic testing) with fail-closed budget/outage isolation so keyword search (`TG-030`) stays 100% available with zero stale vectors during any provider outage or gate denial.

---

## 2. Backend Requirements & Architecture Contracts

### 2.1 Module Boundary Discipline & Immutability (`TG-004`, `TG-030/verify.py`)
- **Pure 7-Module Acyclic DAG (Zero New Cycles):**
  - `discovery` owns `search_document` and `embedding` (`TG-005` L177) and invokes `EmbeddingProviderPort` + `AiModelRouterPort` strictly through `com.talentgraph.ai.shared.ports`.
  - **`discovery` MUST depend ONLY on `identity` and `shared`** (NEVER import `aiusage`, `profiles`, `recruitment`, `resumes`, or `administration`).
  - **`aiusage` MUST depend ONLY on `shared`**.
  - **`shared` MUST have ZERO outgoing module dependencies (`shared -> []`)**.
  - Extend `AiModelRouterPort` (`com.talentgraph.ai.shared.ports`) with `int activeEmbeddingDimensions();` (implemented in `TieredAiProviderGateway` returning `budgetProps.embeddingDimensions()`, validated in `AiBudgetProperties` to be in `[1, 4096]`) so `discovery` reads active model space and dimensions through the shared SPI without parsing strings or importing `aiusage`.
- **ZERO New Flyway Migrations:** `V4__resumes_processing_and_discovery.sql` already defines `embedding(document_id, model_version, content_hash, vec, dimensions, created_at)` with `ON DELETE CASCADE`, `PRIMARY KEY (document_id, model_version, content_hash)`, `CHECK (vector_dims(vec) = dimensions)`, and `CHECK (vector_norm(vec) > 0)`. **`V1`–`V8` MUST remain untouched and byte-identical to `465c127`.**
- **ZERO New HTTP Endpoints & ZERO Frontend Changes:** `TG-031` is pure backend materialization and verification; semantic search endpoints activate in `TG-032`, hybrid RRF in `TG-033`, and UI `C5`/`C6`/`R5` + Live Demo #4 in `TG-036`.

### 2.2 Eligible Corpus, Redacted Input & Opaque Operation Keys (`TG-005` L120, `TG-007` L369 & L381)
1. **Eligible `search_document` Selection (Only Canonical `v2` Projections):**
   - **Jobs:** `search_document sd JOIN job j ON j.id = sd.job_id JOIN company c ON c.id = j.company_id` WHERE `sd.job_id IS NOT NULL AND sd.projection_version = 'v2' AND c.enabled = TRUE AND j.state = 'PUBLISHED' AND j.cleared_content_revision = j.content_revision AND sd.source_revision = j.content_revision`.
   - **Profiles:** `search_document sd JOIN profile p ON p.id = sd.profile_id JOIN account a ON a.id = p.account_id` WHERE `sd.profile_id IS NOT NULL AND sd.projection_version = 'v2' AND p.revoked_at IS NULL AND p.synthetic_fixture = TRUE AND p.fixture_provenance_hash IS NOT NULL AND p.discovery_opt_in = TRUE AND a.enabled = TRUE AND a.role = 'CANDIDATE' AND sd.source_revision = p.revision`.
   - **Pending Filter (`NOT EXISTS`):** Exclude any document that already has a compatible row in `embedding` matching `(document_id = sd.id, model_version = activeModelSpace, content_hash = sd.content_hash, dimensions = activeDimensions)`.
   - Order pending batch candidates deterministically (`sd.updated_at ASC, sd.id ASC`) with a bounded `LIMIT ?` (`1..50`).
2. **Redacted Input & Fresh Opaque Operation Key (`TG-007` L377 & L381):**
   - Feed ONLY `sd.authorized_text` (the redacted, allowlisted `v2` compact UTF-8 JSON array produced by `CanonicalProjectionSerializer` in `TG-030` — zero non-skill profile facts, zero `CONFIRMED_MISSING`, zero raw resumes, zero direct contacts, zero evidence) as `EmbeddingRequest.redactedCanonicalText`.
   - Verify `authorized_text` is non-blank and within `32,768` code points before dispatch; if blank or over-bound, fail cleanly (`PERMANENT_FAILURE`, zero provider calls).
   - Generate a fresh random opaque key **`UUID.randomUUID() + ":1"`** (`<attempt_uuid>:1`) per individual embedding attempt. **NEVER** include `documentId`, `profileId`, `jobId`, `contentHash`, or `modelSpace` in `operationKey` (`TG-007` L381).
   - Set `requestedModelSpace = router.activeEmbeddingModelSpace()`, `expectedDimensions = router.activeEmbeddingDimensions()`, `stage1Eligible = true`, and `syntheticProvenanceVerified = true` ONLY from the live SQL-verified eligibility snapshot (never blindly hardcoded without live DB proof).

### 2.3 Strict Vector Validation & `pgvector` Codec (`FR-11`, `AC-11a`, `TG-007` L369)
Create a dedicated, reusable vector validator & formatter in `discovery` (designed to be reused directly by `TG-032` query embeddings):
1. Verify `response != null && response.success()` and `response.vector() != null`.
2. **Strict Model-Space Match:** Require `expectedModelSpace.equals(response.modelSpace())` — **NEVER** silently substitute or persist a vector from a different provider/model/preprocess/dimension space!
3. **Strict Dimension & Numerical Checks:**
   - Require `vector.length == expectedDimensions` (`1..4096`, default `1536`).
   - Require every element `Float.isFinite(v)` (reject `NaN`, `+Infinity`, `-Infinity`).
   - Compute `double sumSquares = sum((double) v * (double) v)` and `double norm = Math.sqrt(sumSquares)`. Require `Double.isFinite(sumSquares) && sumSquares > 0.0d && Double.isFinite(norm) && norm > 0.0d`.
   - Also guard against PostgreSQL float32 underflow (`vector_norm(vec) > 0` in `V4`): ensure at least one element satisfies `Math.abs(v) > 0.0f` and `float32` squared-sum is strictly positive (reject subnormal-only vectors whose `float` squares underflow to `0.0f`).
4. **Safe `pgvector` Formatting:** Format validated finite floats as `[v0,v1,...]` using exact non-locale formatting (`Float.toString` / `StringBuilder`, zero commas/NaN/Infinity) and bind strictly via parameterized `?::vector`.

### 2.4 Three-Phase Execution: Zero Transaction Across Provider I/O + Canonical Post-Lock Fence (`TG-005` L120, L159, L197)
1. **Phase A — Short Read-Only Snapshot (`REPEATABLE_READ`):**
   - Load the candidate eligible `search_document` metadata `(documentId, ownerKind, ownerId, sourceRevision, contentHash, authorizedText, projectionVersion)` and check if an exact `(document_id, activeModelSpace, content_hash, activeDimensions)` row already exists.
   - If already embedded → return **`REUSED`** immediately (`0` provider calls).
   - If missing or ineligible → return **`STALE_OR_INELIGIBLE`** immediately (`0` provider calls).
   - Commit and close the read transaction **before** Phase B.
2. **Phase B — Provider Invocation Outside Any SQL Transaction:**
   - Assert `!TransactionSynchronizationManager.isActualTransactionActive()` (fail-closed `IllegalStateException` if called inside an open SQL transaction — zero DB locks held across provider/network I/O!).
   - Call `EmbeddingProviderPort.embed(request)` and validate the response via the strict vector/model-space validator.
   - Map failures into typed outcomes (`GATE_DENIED`, `TRANSIENT_FAILURE`, `PERMANENT_FAILURE`, `INVALID_VECTOR`) with safe redacted codes only (zero raw text, vectors, SQL, or secrets logged per NFR-08).
3. **Phase C — Short Write Transaction with Strict `TG-005` Lock Order & Post-Lock Fence:**
   - Acquire locks strictly in canonical `TG-005` order:
     - **Profile document:** `SELECT ... FROM profile p JOIN account a ON a.id = p.account_id WHERE p.id = ? FOR SHARE OF p, a` → `SELECT ... FROM search_document WHERE id = ? FOR UPDATE`.
     - **Job document:** `SELECT ... FROM company WHERE id = ? FOR SHARE` → `SELECT ... FROM job WHERE id = ? FOR SHARE` → `SELECT ... FROM search_document WHERE id = ? FOR UPDATE`.
     *(Note: Look up `company_id` before locking `company -> job -> search_document` cleanly, matching `RecruitmentModerationPort.lockJobInOrder`, so cyclic lock acquisition is impossible!)*
   - **Re-verify EVERY invariant under locks:**
     1. Owning profile/account or job/company is STILL live and eligible (matching exact `Section 2.2` predicates).
     2. `search_document` STILL exists with matching `owner_id`, `source_revision == snapshot.sourceRevision()`, `content_hash == snapshot.contentHash()`, and `projection_version == 'v2'`.
     3. Active model space & dimensions STILL match `(requestedModelSpace, expectedDimensions)`.
   - If ANY check fails → **abort publish cleanly (`STALE_OR_INELIGIBLE`), insert ZERO rows** (deleted/opted-out/edited/closed/disabled data is NEVER resurrected!).
   - If all checks pass:
     - `INSERT INTO embedding(document_id, model_version, content_hash, vec, dimensions) VALUES (?, ?, ?, ?::vector, ?) ON CONFLICT (document_id, model_version, content_hash) DO NOTHING`.
     - Prune obsolete/incompatible vectors for this document: `DELETE FROM embedding WHERE document_id = ? AND (content_hash <> ? OR model_version <> ? OR dimensions <> ?)`.
     - Return **`CREATED`** (or **`REUSED`** if a concurrent worker already inserted the identical `(document_id, model_version, content_hash)` row).

### 2.5 Asynchronous Background Worker, Model-Change Invalidation & Fail-Closed Paid Safety (`AC-11b`, `SEC-STD-001` §5)
1. **Configuration (`app.embedding.*`, validated `@ConfigurationProperties`):**
   - `application.yml`:
     - `app.embedding.scheduler-enabled: ${EMBEDDING_SCHEDULER_ENABLED:true}`
     - `app.embedding.poll-interval-ms: ${EMBEDDING_POLL_INTERVAL_MS:5000}` (bounded `>= 500`)
     - `app.embedding.batch-size: ${EMBEDDING_BATCH_SIZE:10}` (bounded `1..50`)
   - `application-postgres-it.yml` & `application-test.yml`: set `app.embedding.scheduler-enabled: false` (matching `app.processing.scheduler-enabled: false` so integration tests invoke materialization deterministically with zero background races against existing tests).
2. **Scheduled Poller (`EmbeddingMaterializationScheduler`):**
   - `@ConditionalOnProperty(name = "app.embedding.scheduler-enabled", havingValue = "true", matchIfMissing = true)`
   - Single-flight guard (`AtomicBoolean` in-process lock) so overlapping timer ticks never run concurrent batches.
   - Swallows operational runtime exceptions safely (NFR-08 redacted log only; never crashes the application or disrupts FTS search).
3. **Fail-Closed Batch & Paid-Retry Discipline (`TG-007` L381, `SEC-STD-001` §5):**
   - On `GATE_DENIED`, **stop the current batch immediately** (do not fire redundant gate denials for remaining documents in the same poll).
   - If `router.isPaidDispatchConfigured()` is `true` AND any attempt returns `costUncertain == true` (ambiguous post-dispatch failure retaining an `UNCERTAIN` hold!), **halt automatic paid polling** (`AtomicBoolean paidAutoRetryHalted`) so background ticks NEVER automatically mint a fresh `<attempt_uuid>:1` replacement paid attempt on recovery (`TG-007` L381)!
   - On a single document's `PERMANENT_FAILURE` / `INVALID_VECTOR` (e.g., invalid input bounds), skip that document and continue processing remaining eligible documents in the batch so one bad document cannot starve the corpus.
4. **Model-Change Purge (`purgeIncompatibleEmbeddings`):**
   - Provide an explicit, transactional maintenance operation `purgeIncompatibleEmbeddings()` (and allow calling it cleanly) that deletes `embedding` rows whose `(model_version, dimensions)` no longer matches `(activeModelSpace, activeDimensions)` OR whose `content_hash` no longer matches `search_document.content_hash`, so model upgrades leave zero stale or mixed-space vectors (`TG-007` L369).

---

## 3. Governance, Immutability & Out of Scope

- **Immutability:** Zero edits to `V1`–`V8` (`git diff --quiet 465c127 -- backend/src/main/resources/db/migration`), 6 frozen Phase 1 SHA-256 docs, or 4 Phase 1 archive artifacts.
- **Verifier (`docs/coordination/tasks/TG-031/verify.py`):**
  - 100% ASCII source & output, complete Python type hints, `< 30`-line helper functions.
  - Chain `python -I -B docs/coordination/tasks/TG-030/verify.py`.
  - Verify `V1`–`V8` byte-identical to `465c127`.
  - Verify 7-module DAG (`discovery -> [identity, shared]` ONLY, `aiusage -> [shared]` ONLY, `shared -> []`).
  - Verify `TG-031` embedding materialization artifacts exist in `discovery`, `application-postgres-it.yml` & `application-test.yml` disable `app.embedding.scheduler-enabled`, and `RoutePolicy.java` remains unchanged (zero unauthorized routes added).
- **Out of Scope:** `pgvector <=>` semantic search query endpoints (`TG-032`), Hybrid RRF fusion (`TG-033`), Matching Engine & Explainable Score (`TG-034`/`TG-035`), Search/Recommendation UI `C5`/`C6`/`R5` & Live MVP Demo #4 (`TG-036`), cross-request Redis query caching (`TG-046`), HNSW/IVFFlat ANN indexing (`TG-047`), and any paid external API calls (`USD 0.00`).

---

## 4. Verification & Acceptance Criteria

1. **Backend Unit Tests:**
   - **Vector validator & `pgvector` codec (`AC-11a`):** accepts valid unit-normalized `1536`-dim vector; rejects wrong dimensions, `NaN`, `+Infinity`, `-Infinity`, all-zero vector, float32-underflow subnormal vector, null/empty vector, and `modelSpace` mismatch (`NO silent model substitution`).
   - **Materialization workflow & fail-closed batching (`AC-11b`, `TG-007` L381):** verifies refusal when called inside an active SQL transaction; verifies opaque `<uuid>:1` operation key format with zero leaked IDs/hashes/models; verifies immediate batch halt on `GATE_DENIED`; verifies automatic paid polling halts fail-closed on `costUncertain == true` when `isPaidDispatchConfigured() == true`; verifies per-document permanent failure does not starve other eligible documents.
   - **Configuration validation:** verifies `AiBudgetProperties.embeddingDimensions` bounds (`[1, 4096]`) and `app.embedding.*` poll-interval/batch-size bounds.
2. **Live PostgreSQL 18 + `pgvector` Integration Tests (`@Tag("postgres-it")`):**
   - **End-to-end deterministic materialization (`AC-11a`):** materialize eligible published cleared job and eligible verified synthetic opted-in profile via `MockEmbeddingProvider`; verify persisted `embedding` rows have `model_version = 'mock:hash-1536:v1:1536'`, `dimensions = 1536`, `vector_dims(vec) = 1536`, `vector_norm(vec) > 0` (`~1.0`), `content_hash = search_document.content_hash`, and deterministic identical vectors for identical `authorized_text`.
   - **Ineligible exclusion & zero-leakage capture (`TG-007` L369):** seed draft/closed/suppressed/disabled-company jobs, opted-out/unverified/revoked/disabled-account profiles, and legacy `v1` `search_document` rows — assert ZERO `embedding` rows are created for any of them. Capture the outbound `EmbeddingRequest` for an eligible profile with `PROJECT`/`EXPERIENCE`/`CONFIRMED_MISSING` facts and contact-bearing fields — assert `redactedCanonicalText` matches `search_document.authorized_text` with zero private facts/contacts and `operationKey` is opaque `<uuid>:1`.
   - **Idempotent reuse & non-skill edit preservation (`AC-11a`):** re-run materialization on unchanged corpus → `0` new provider calls; add a `PROJECT` fact to the opted-in profile (bumping `profile.revision` & `search_document.source_revision` without changing `content_hash`) → re-run materialization → existing `embedding` row survives with `0` new provider calls.
   - **Synchronous invalidation & async rebuild (`AC-11b`):**
     - Skill edit / CV delete (`EXTRACTION_ACCEPTED` skill removed, `OWNER_AUTHORED` skill retained) → old `embedding` deleted synchronously while FTS remains immediately searchable; materialization builds fresh `content_hash` vector.
     - Opt-out, profile deletion, job `PUT` edit, job close, job suppression, and company disable → `search_document` and `embedding` removed synchronously (`0` leftover rows).
     - Incompatible/old `model_version` row → `purgeIncompatibleEmbeddings()` removes it without touching current-model vectors.
   - **Concurrent mutation post-lock fence (No Resurrection, `TG-005` L159 & L197):** inject a test hook in `EmbeddingProviderPort.embed(...)` that verifies `!TransactionSynchronizationManager.isActualTransactionActive()`, then mutates the target concurrently before returning a valid vector (test at least: profile opt-out, profile skill edit changing `content_hash`, and job closure/company disable) → verify Phase C returns `STALE_OR_INELIGIBLE` and persists **ZERO** stale or resurrected `embedding` rows!
   - **Provider outage isolation (`AC-11b`, `AC-20b`):** simulate `EmbeddingProviderPort` transient failure and gate denial after editing an eligible profile/job → verify stale vector was already purged synchronously, ZERO invalid rows stored, and `GET /api/v1/search/jobs` + `GET /api/v1/companies/{companyId}/search/profiles` continue returning up-to-date keyword results cleanly.
3. **Full Governance, Frontend & Security Gates (`USD 0.00`):**
   - `npm.cmd run format:check`, `lint`, `typecheck`, `npm.cmd test`, `npm.cmd run build` PASS.
   - `mvn.cmd -o -B test` and `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` (`V1`–`V8`, explicit `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, empty `OPENAI_API_KEY`; `0` CI-regex warnings, NFR-08 PASS).
   - `python -I -B docs/coordination/tasks/TG-031/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, dynamic CI latest-task command (auto-selecting `TG-031/verify.py`), `python -I -B scripts/automation/test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`, Trivy Dockerfile check (`0` HIGH/CRITICAL), and CI-parity Gitleaks (`0` leaks).
   - Hand off **`TG-031 v0.1.0 READY_FOR_REVIEW`** via `docs/coordination/tasks/TG-031/IMPLEMENTATION-REPORT.md` (with exact non-Markdown SHA-256 `raw_digest` fingerprint) and `docs/coordination/WORKFLOW-STATUS.md` for Antigravity independent `SEC-STD-001` review before local commit.

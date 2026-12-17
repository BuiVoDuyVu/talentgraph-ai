# TG-032 — Semantic Search (`pgvector` Exact Cosine Retrieval & Transparent Fallback)

- **Task ID:** `TG-032` (Milestone `M5.1` — Search Engine, **Phase 5 `3/7`**)
- **Brief Version:** `v1.0.0` (`2026-12-17`)
- **Author:** Antigravity (Technical Lead, Solution Architect & Independent Reviewer)
- **Execution Lead:** Codex (Senior Software Engineer — Discovery Semantic Search Backend, Query Embedding Orchestration, `pgvector <=>` Exact Cosine Retrieval, Keyset Pagination, Fallback/Dual-Outage Handling, Unit & Live PostgreSQL 18 `pgvector` ITs, `TG-032/verify.py`, Official Records & Git) with Antigravity Independent `SEC-STD-001` Adversarial Review
- **Authority:** Standing Product Owner Roadmap Authority (`Full Autonomous Development — Final Acceptance Only`) + `CR-002` (`V2.1.0`, `e8c54f9`) + [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) + [AGENTS.md](../../../../AGENTS.md)
- **Predecessor:** `TG-031 v0.2.0 ACCEPTED` at `3f921ed6cee305aee861ec81e6416990e5998db0` (`31/58` accepted roadmap tasks; Phase 5 `2/7`, `M5.1` `2/4`; `V1`–`V8` applied; `USD 20.00` ceiling active)
- **Branch:** `feature/TG-032-semantic-search` (branched from `3f921ed`)
- **Budget Ceiling:** `USD 0.00` incremental external spend (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, zero live external API calls).

---

## 1. Objective

Deliver **Authorized Exact `pgvector` Semantic Search** (`FR-12`, `FR-20`, `AC-12a`, `AC-12b`, `AC-20a`, `AC-20b`, `TG-004`, `TG-005`, `TG-006`, `TG-007`, `ADR-010`, `SEC-STD-001`) advancing **Phase 5 (`M5.1 Search Engine`, `3/4`)**:

1. Activate healthy **`mode=SEMANTIC_ONLY`** retrieval on existing authenticated endpoints **`GET /api/v1/search/jobs`** (`Guard.Self`) and **`GET /api/v1/companies/{companyId}/search/profiles`** (`Guard.Company`) using exact PostgreSQL `pgvector` cosine distance (`<=>`) over the identical live-authorized, filtered `v2` corpus with strict model-space, dimension, and `content_hash` compatibility enforcement.
2. Execute query embedding **strictly outside any SQL transaction** AFTER authorization, filter validation, and cursor validation (zero provider calls on `401`/`403`/`404`/`409`/`422`/`400`), using `ProjectionText.searchable(...)`, fresh opaque `<uuid>:1` operation keys, and `EmbeddingVectorCodec` strict validation (zero silent model substitution, zero cross-request query cache in MVP per `TG-007` L369).
3. Enforce deterministic **`cosine_distance ASC, id ASC`** ranking with exact quantized `NUMERIC(scale=6)` keyset pagination bound via HMAC `KeysetCursor` to `(scope, route, filtersHash, modelSpace, sort, version)`, returning `retrievalMode = "SEMANTIC_ONLY"`, `degraded = false`, `degradedReason = null`, `scoringVersion = "semantic-cosine-1"`, and `modelVersion = activeModelSpace`.
4. Implement transparent **`200 KEYWORD_FALLBACK`** (`degraded = true`, `degradedReason = "SEMANTIC_UNAVAILABLE"`, `modelVersion = null`) whenever semantic retrieval or query embedding fails while keyword search is healthy, and fail-closed **`503 SEARCH_UNAVAILABLE`** (`retryable = true`, fixed message, single `Cache-Control: no-store`) on dual outage, while keeping `mode=HYBRID` cleanly on `KEYWORD_FALLBACK` until `TG-033` and keeping public browse `GET /api/v1/jobs` 100% keyword-only.

---

## 2. Backend Requirements & Architecture Contracts

### 2.1 Module Boundaries & Immutability (`TG-004`, `TG-031/verify.py`)
- **Pure 7-Module Acyclic DAG:**
  - **`discovery` MUST depend ONLY on `identity` and `shared`** (reuse `EmbeddingProviderPort`, `AiModelRouterPort`, `EmbeddingVectorCodec`, `ProjectionText`, `ProfileProjectionPort`, `SearchFilters`, `JobPublic`, `KeysetCursor`).
  - **`aiusage` MUST depend ONLY on `shared`**; **`shared` MUST have ZERO outgoing dependencies (`shared -> []`)**.
- **ZERO New Migrations, ZERO New HTTP Routes, ZERO Frontend Changes:**
  - `V1`–`V8` (`backend/src/main/resources/db/migration/`), `identity/RoutePolicy.java`, and `frontend/` MUST remain byte-identical to `3f921ed`.
  - Exact `pgvector` cosine distance (`<=>`) runs before optional ANN tuning at `TG-047` (`TG-005` L153, `TG-007` L371).
  - Public browse `GET /api/v1/jobs` (`CompanyAndJobService.browsePublicJobs`) MUST remain strictly keyword-only (zero embedding/AI calls, rejects `mode` with `400 INVALID_REQUEST`).

### 2.2 Authorization-First & Transaction-Free Query Embedding (`SEC-STD-001` §1/§4/§5, `TG-007` L369 & L381)
For `mode=SEMANTIC_ONLY` on `GET /api/v1/search/jobs` and `GET /api/v1/companies/{companyId}/search/profiles`:

1. **Validate & Authorize BEFORE Provider Dispatch (Zero Wasted Calls on Denied/Invalid Requests):**
   - `IdentitySecurity` enforces `401` / `403` / `409` (`Self` guard) and single `Cache-Control: no-store`.
   - Parse and validate `SearchFilters.parse(parameters, jobs)` (`422 INVALID_VALUE` on invalid params, `employmentType` rejected on profile search, `400 INVALID_CURSOR` on blank cursor).
   - Check live scope authorization in a short read-only check BEFORE invoking `EmbeddingProviderPort`:
     - Jobs: `!repository.hasLiveProfile(accountId)` → `409 INVALID_STATE`.
     - Profiles: `companies.requireActiveCompanyMember(companyId, accountId)` → `404 NOT_FOUND`.
   - Validate and decode `cursor` shape & HMAC signature BEFORE invoking `EmbeddingProviderPort` (`400 INVALID_CURSOR` on tampered, cross-scope, cross-company, changed-filter, changed-mode, or changed-model-space cursor!).
     - **Model-Space Cursor Binding:** Bind `activeModelSpace` into the `SEMANTIC_ONLY` cursor scope/hash (`sort = "cosine:asc,id:asc"` when `query != null`, `"id:asc"` when `query == null`), so a cursor issued under one model space cannot paginate under another model space, and a `SEMANTIC_ONLY` cursor cannot silently replay onto `KEYWORD_FALLBACK` (`sort = "fts_rank:desc,id:asc"`).
2. **Behavior When `query == null` (`mode=SEMANTIC_ONLY`):**
   - No query vector is needed and **ZERO** `EmbeddingProviderPort.embed` calls occur.
   - Validate active model configuration (`router.activeEmbeddingModelSpace()`, `router.activeEmbeddingDimensions()`).
   - Query the identical live-authorized, filtered `v2` corpus joined to compatible `embedding` rows (`e.model_version = activeModelSpace AND e.dimensions = activeDimensions AND e.content_hash = sd.content_hash AND vector_dims(e.vec) = activeDimensions AND vector_norm(e.vec) > 0`), ordered by **`id ASC`** with `id > ?` keyset pagination.
   - Return `200 OK` with `retrievalMode = "SEMANTIC_ONLY"`, `degraded = false`, `degradedReason = null`, `scoringVersion = "semantic-cosine-1"`, and `modelVersion = activeModelSpace`.
3. **Query Embedding When `query != null` (`mode=SEMANTIC_ONLY`):**
   - **Transaction-Free Enforcement:** Assert `!TransactionSynchronizationManager.isActualTransactionActive()` before invoking `EmbeddingProviderPort.embed(...)` (zero SQL locks or transactions held across provider/network I/O!).
   - **Redacted Query Input:** Apply `ProjectionText.searchable(filters.query())` so direct contact strings are never sent to outbound embedding providers; if the sanitized query is `null` or blank, treat query vector as unusable and fall back cleanly to `200 KEYWORD_FALLBACK` (`SEMANTIC_UNAVAILABLE`, `modelVersion = null`) with zero provider calls!
   - **Fresh Opaque Key (`TG-007` L381):** Call `EmbeddingProviderPort.embed(...)` with `operationKey = UUID.randomUUID() + ":1"` (never embed `accountId`, `companyId`, query text, or model space), `requestedModelSpace = activeModelSpace`, `expectedDimensions = activeDimensions`, `stage1Eligible = true`, `syntheticProvenanceVerified = true`.
   - **Strict Codec Validation:** Validate returned `EmbeddingResponse` through `EmbeddingVectorCodec.encode(response, activeModelSpace, activeDimensions)` (exact `modelSpace`, exact `dimensions`, finite floats, positive double L2 norm, finite positive float32 squared norm — zero silent model substitution).
   - **No Cross-Request Query Cache:** Do NOT cache query vectors across requests (`TG-046` owns scoped caching per `TG-007` L369).

### 2.3 Exact `pgvector <=>` Retrieval, Visibility Recheck & Deterministic Pagination (`TG-005` L120, `TG-006` L164, `TG-007` L371)
Inside a `REPEATABLE_READ` read-only transaction (started AFTER Step 2.2 query embedding finishes):

1. **Live Visibility & Scope Recheck Before Serving (`TG-005` L120, `TG-006` L164):**
   - Re-verify live authorization (`hasLiveProfile` / `requireActiveCompanyMember`) inside the `REPEATABLE_READ` snapshot so any account/company/profile revocation occurring during query embedding takes effect immediately before ranking or returning items.
2. **Identical Authorized Filtered Corpus + Strict Vector Compatibility Join:**
   - Reuse the EXACT live eligibility and filter predicates from `JdbcKeywordSearchRepository` (`projection_version = 'v2'`, `sd.source_revision = j.content_revision` / `p.revision`, `sd.canonical_skill_ids @> ?::uuid[]`, `sd.experience_band = ?`, `sd.employment_type = ?` [jobs only], `lower(sd.location) LIKE lower(?) ESCAPE '\'`).
   - Inner-join `embedding e ON e.document_id = sd.id` with strict compatibility guards in SQL:
     ```sql
     e.model_version = ?
     AND e.dimensions = ?
     AND e.content_hash = sd.content_hash
     AND vector_dims(e.vec) = ?
     AND vector_norm(e.vec) > 0
     AND (e.vec <=> q.vec) <> 'NaN'::float8
     ```
     where `CROSS JOIN (SELECT ?::vector AS vec) q` binds the validated `pgvector` literal strictly as a JDBC parameter.
   - **Incompatible/stale exclusion:** Documents with missing embeddings, stale `content_hash`, different `model_version`, or wrong `dimensions` are excluded cleanly from `SEMANTIC_ONLY` results (never mixed across vector spaces!).
3. **Quantized Cosine Distance & Exact Keyset Tuple Predicate:**
   - Compute finite clamped distance rounded to 6 decimal places:
     `ROUND(GREATEST(0.0, LEAST(2.0, (e.vec <=> q.vec)))::numeric, 6) AS cosine_distance`
     (prevents float32 `-1e-7` / `2.0000001` boundary jitter and guarantees exact `NUMERIC(scale=6)` values in `[0.000000, 2.000000]`).
   - Order by **`cosine_distance ASC, id ASC LIMIT ?`** (`limit + 1`).
   - Keyset predicate for `after != null`:
     `WHERE cosine_distance > ? OR (cosine_distance = ? AND id > ?)`
     with cursor key `distance.toPlainString() + "|" + id` validated strictly against `[0-2]\.[0-9]{6}` and parsed as `BigDecimal` + `UUID`.
4. **Payload Privacy & Wire Envelope (`TG-006` L164):**
   - Hydrate recruiter profile hits via `ProfileProjectionPort.sanitizeProjection` inside the SAME `REPEATABLE_READ` snapshot (zero `accountId`, `login`, `CONFIRMED_MISSING`, non-skill facts, or raw CV leakage).
   - Return `ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(...)` (single `Cache-Control: no-store` header via `IdentitySecurity.deduplicateNoStore`).
   - Healthy `SEMANTIC_ONLY` envelope:
     ```json
     {
       "retrievalMode": "SEMANTIC_ONLY",
       "degraded": false,
       "degradedReason": null,
       "scoringVersion": "semantic-cosine-1",
       "modelVersion": "mock:hash-1536:v1:1536",
       "items": [],
       "page": { "limit": 20, "hasMore": false, "nextCursor": null }
     }
     ```
   - Healthy empty semantic corpus (valid query vector + healthy DB + 0 matching compatible vectors) returns **`200 OK`** with `retrievalMode = "SEMANTIC_ONLY"`, `degraded = false`, `degradedReason = null`, `modelVersion = activeModelSpace`, `items = []` (NOT false degradation!).

### 2.4 Mode Routing, Transparent Fallback & Dual Outage (`FR-20`, `AC-20a`, `AC-20b`, `TG-006` L164)
| Requested `mode` | Semantic Path State | Keyword Path State | HTTP Status & Response Envelope |
|---|---|---|---|
| `KEYWORD_ONLY` | Not invoked (`0` embed calls) | Healthy | `200`, `retrievalMode = "KEYWORD_ONLY"`, `degraded = false`, `degradedReason = null`, `scoringVersion = "keyword-fts-1"`, `modelVersion = null` |
| `KEYWORD_ONLY` | Not invoked | Failed (`DataAccess`/`Tx`) | `503 SEARCH_UNAVAILABLE` (`retryable = true`, `Retry-After: 5`, `"Search temporarily unavailable."`) |
| `SEMANTIC_ONLY` | Healthy (valid query vector or `query == null`) | Not required (even if unavailable!) | `200`, `retrievalMode = "SEMANTIC_ONLY"`, `degraded = false`, `degradedReason = null`, `scoringVersion = "semantic-cosine-1"`, `modelVersion = activeModelSpace` |
| `SEMANTIC_ONLY` | Failed (provider exception, null, `gateDenied`, `transientFailure`, `permanentFailure`, invalid/mismatched vector, blank after redaction, or semantic DB error) | Healthy | `200`, `retrievalMode = "KEYWORD_FALLBACK"`, `degraded = true`, `degradedReason = "SEMANTIC_UNAVAILABLE"`, `scoringVersion = "keyword-fts-1"`, `modelVersion = null` |
| `SEMANTIC_ONLY` | Failed | Failed (`DataAccess`/`Tx`) | `503 SEARCH_UNAVAILABLE` (`retryable = true`, `Retry-After: 5`, `"Search temporarily unavailable."`) |
| `HYBRID` (default until `TG-033`) | Deferred to `TG-033` (`0` embed calls) | Healthy | `200`, `retrievalMode = "KEYWORD_FALLBACK"`, `degraded = true`, `degradedReason = "SEMANTIC_UNAVAILABLE"`, `scoringVersion = "keyword-fts-1"`, `modelVersion = null` |
| `HYBRID` | Deferred to `TG-033` | Failed (`DataAccess`/`Tx`) | `503 SEARCH_UNAVAILABLE` (`retryable = true`, `Retry-After: 5`, `"Search temporarily unavailable."`) |

- **CRITICAL CURSOR RULE ON FALLBACK:** If a request arrives with a `cursor` minted during `SEMANTIC_ONLY` (`sort = "cosine:asc,id:asc"`) and semantic retrieval degrades to `KEYWORD_FALLBACK`, the fallback path MUST decode the cursor against `KEYWORD_FALLBACK`'s own sort/scope (rejecting the incompatible semantic cursor with **`400 INVALID_CURSOR`** rather than mixing ranking spaces across pages!). Conversely, a `KEYWORD_FALLBACK` cursor (`mode=SEMANTIC_ONLY` while degraded) MUST be rejected with **`400 INVALID_CURSOR`** once semantic recovers!
- **CRITICAL ERROR REDACTION (NFR-08):** Never leak provider error messages, SQL errors, vectors, query text, or secrets in HTTP responses or logs.

---

## 3. Governance, Immutability & Out of Scope

- **Immutability:** Zero edits to `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 SHA-256 docs, or 4 Phase 1 archive artifacts (`git diff --quiet 3f921ed -- ...`).
- **Verifier (`docs/coordination/tasks/TG-032/verify.py`):**
  - 100% ASCII source & output, complete Python type hints, `< 30`-line helper functions.
  - Chain `python -I -B docs/coordination/tasks/TG-031/verify.py`.
  - Verify `V1`–`V8`, `RoutePolicy.java`, and `frontend/` byte-identical to `3f921ed`.
  - Verify pure 7-module DAG (`discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`).
  - Verify `TG-032` semantic search artifacts exist in `discovery`, and verify `CompanyAndJobService.java` (public browse) contains ZERO references to `EmbeddingProviderPort`, `embedding`, or `<=>` (using Java code-stripping).
- **Out of Scope:** Hybrid RRF fusion (`TG-033`), Matching Engine & Explainable Score (`TG-034`/`TG-035`), Search/Recommendation UI `C5`/`C6`/`R5` & Live MVP Demo #4 (`TG-036`), cross-request Redis query caching (`TG-046`), HNSW/IVFFlat ANN indexing (`TG-047`), and any paid external API calls (`USD 0.00`).

---

## 4. Verification & Acceptance Criteria

1. **Backend Unit Tests:**
   - Mode routing & response envelope: `SEMANTIC_ONLY` healthy (`degraded = false`, `degradedReason = null`, `scoringVersion = "semantic-cosine-1"`, `modelVersion = activeModelSpace`), `SEMANTIC_ONLY` fallback (`KEYWORD_FALLBACK`, `degraded = true`, `degradedReason = "SEMANTIC_UNAVAILABLE"`, `modelVersion = null`) across provider exception / `null` / `gateDenied` / `transientFailure` / `permanentFailure` / invalid vector / model-space mismatch / blank-after-redaction query / semantic DB outage, and dual outage → `503 SEARCH_UNAVAILABLE` (`retryable = true`, fixed message).
   - Authorization & validation precedence: zero `EmbeddingProviderPort.embed` calls on `409 INVALID_STATE` (no profile), `404 NOT_FOUND` (foreign/disabled company), `422 INVALID_VALUE` (bad params or `employmentType` on profile search), `400 INVALID_CURSOR`, `mode=KEYWORD_ONLY`, `mode=HYBRID`, or `mode=SEMANTIC_ONLY` with `query == null`.
   - Transaction-free enforcement: asserts `!TransactionSynchronizationManager.isActualTransactionActive()` during `EmbeddingProviderPort.embed(...)`, fresh random opaque `<uuid>:1` `operationKey`, and redacted query text (no contact strings sent to provider).
   - Cursor integrity: rejects malformed distance (`-0.000001`, `2.000001`, `NaN`, wrong scale), model-space change, mode change, cross-scope, and semantic↔fallback transition cursors with `400 INVALID_CURSOR`.
2. **Live PostgreSQL 18 + `pgvector` Integration Tests (`@Tag("postgres-it")`):**
   - **Jobs semantic search (`GET /api/v1/search/jobs?mode=SEMANTIC_ONLY`, `AC-12a`, `AC-20a`):**
     - Deterministic materialized `1536`-dim corpus with explicit cosine distance ordering + equal-distance tie-break (`cosine_distance ASC, id ASC`) across multi-page keyset pagination (`limit=1`, `limit=2`).
     - Identical filter parity (`skills` AND `@>`, `experienceBand`, `employmentType`, `location` escaped `%_\\`, and `query == null` `id ASC` with `0` embed calls).
     - Strict compatibility & visibility exclusion: excludes un-embedded jobs, wrong `model_version` rows, wrong `dimensions` rows, stale `content_hash` rows, stale `source_revision` rows, draft/closed/suppressed/disabled-company jobs, and legacy `v1` rows; healthy empty semantic corpus returns `200 SEMANTIC_ONLY` with `degraded = false` and `items = []`.
     - Proves `401`/`403`/`409` guard order, single `Cache-Control: no-store` header on all reads and errors, and `400 INVALID_CURSOR` on tampered, cross-candidate, changed-filter, changed-mode, and changed-model-space cursors.
   - **Profiles semantic search (`GET /api/v1/companies/{companyId}/search/profiles?mode=SEMANTIC_ONLY`, `AC-12a`, `AC-12b`, `AC-20a`):**
     - Deterministic materialized `1536`-dim verified synthetic opted-in corpus with cosine distance ordering + tie-break pagination, identical filters, `422` for `employmentType`, `401`/`403`/`404` guards, and `ProfileProjection` JSON parity with direct detail (`GET /companies/{companyId}/profiles/{profileId}`).
     - **Privacy isolation (`AC-12b`):** Non-skill facts (`PROJECT`, `EXPERIENCE`, `EDUCATION`) and `CONFIRMED_MISSING` assertions never affect semantic distance or surface in payloads; opt-out, CV delete, and profile deletion immediately drop or update semantic visibility.
     - **Live revocation during query embedding:** Hook inside `EmbeddingProviderPort.embed(...)` verifies `!TransactionSynchronizationManager.isActualTransactionActive()`, then opts out a profile or disables the company before returning the query vector → Phase 3 `REPEATABLE_READ` recheck excludes the revoked profile or returns `404 NOT_FOUND` for the disabled company!
   - **Transparent Fallback, Healthy Keyword Independence & Dual Outage (`AC-20a`, `AC-20b`):**
     - Provider failure (`transientFailure`, `gateDenied`, model-space mismatch, runtime exception) on `mode=SEMANTIC_ONLY` returns `200 KEYWORD_FALLBACK` (`degraded = true`, `degradedReason = "SEMANTIC_UNAVAILABLE"`, `modelVersion = null`) with authorized keyword hits and zero provider/SQL leakage.
     - Semantic-only cursor rejected with `400 INVALID_CURSOR` if semantic degrades mid-pagination to `KEYWORD_FALLBACK`.
     - Healthy `SEMANTIC_ONLY` succeeds (`200 SEMANTIC_ONLY`, `degraded = false`) even when keyword retrieval throws `DataAccessException`.
     - Dual outage (semantic fails AND keyword fallback fails) returns `503 SEARCH_UNAVAILABLE` (`retryable = true`, `Retry-After: 5`, `"Search temporarily unavailable."`, single `Cache-Control: no-store`).
     - Public browse `GET /api/v1/jobs` continues passing all existing assertions and performs `0` embedding provider calls.
3. **Full Governance, Frontend & Security Gates (`USD 0.00`):**
   - `npm.cmd run format:check`, `lint`, `typecheck`, `npm.cmd test`, `npm.cmd run build` PASS.
   - `mvn.cmd -o -B test` and `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` (`V1`–`V8`, explicit `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, empty `OPENAI_API_KEY`; `0` CI-regex warnings, NFR-08 PASS).
   - `python -I -B docs/coordination/tasks/TG-032/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, dynamic CI latest-task command (auto-selecting `TG-032/verify.py`), `python -I -B scripts/automation/test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`, Trivy Dockerfile check (`0` HIGH/CRITICAL), and CI-parity Gitleaks (`0` leaks).
   - Hand off **`TG-032 v0.1.0 READY_FOR_REVIEW`** via `docs/coordination/tasks/TG-032/IMPLEMENTATION-REPORT.md` (with exact non-Markdown SHA-256 `raw_digest` fingerprint) and `docs/coordination/WORKFLOW-STATUS.md` for Antigravity independent `SEC-STD-001` review before local commit.

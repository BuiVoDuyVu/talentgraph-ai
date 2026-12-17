# TG-033 Task Brief — Hybrid Search & Reciprocal Rank Fusion (RRF)

- **Task ID:** `TG-033` (Phase 5 `4/7`, Milestone `M5.1` `4/4` — completes `M5.1 Search Engine`)
- **Version:** `v1.0.0` | **Date:** `2026-12-17`
- **Branch / Parent:** `feature/TG-033-hybrid-search-rrf` from `TG-032 v0.2.0 ACCEPTED` commit `4e9c4c97e47a6bbe50fe4e7531f14269d1dc353b`
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`) + PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (`USD 0.00 / USD 20.00` ceiling, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`).
- **Governing Specifications:**
  - [SRS](../../../requirements/SRS.md) & [Acceptance Scenarios](../../../requirements/ACCEPTANCE-SCENARIOS.md): `FR-12`, `FR-13`, `FR-20`, `AC-12a/b`, `AC-13a/b`, `AC-20a/b`
  - [API Contract](../../../api/API-CONTRACT.md) (L164), [AI Pipeline Design](../../../architecture/AI-PIPELINE-DESIGN.md) (L369–L371), [Database Design](../../../architecture/DATABASE-DESIGN.md) (L120, L153), [ADRs](../../../architecture/ADRS.md) (`ADR-010`)
  - [Enterprise InfoSec Coding Standard (`SEC-STD-001`)](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)

---

## 1. Objective

Activate live deterministic **`HYBRID`** retrieval (the default `mode` on `GET /api/v1/search/jobs` and `GET /api/v1/companies/{companyId}/search/profiles`) by fusing authorized, identically filtered PostgreSQL full-text (`keyword-fts-1`) and `pgvector` exact cosine (`semantic-cosine-1`) candidate pools via **Reciprocal Rank Fusion (`1 / (60 + rank)`)** with configurable `K_pool = 100` per list, exact deterministic tie-breaking (`id ASC`), HMAC-signed keyset pagination, transparent `KEYWORD_FALLBACK` on semantic outage, and redacted retryable `503 SEARCH_UNAVAILABLE` on keyword/dual outage.

---

## 2. Hard Invariants & Out-of-Scope Boundaries

1. **Zero New Migrations & Zero Frozen Mutations:** Flyway `V1`–`V8`, all `6/6` frozen Phase 1 docs, all `4/4` Phase 1 archives, `RoutePolicy.java`, and `frontend/` MUST remain byte-identical to `4e9c4c97e47a6bbe50fe4e7531f14269d1dc353b`.
2. **Acyclic 7-Module DAG:** `discovery` depends ONLY on `identity` and `shared`; `aiusage` depends ONLY on `shared`; `shared` has `0` business-module dependencies.
3. **Public Browse Keyword-Only:** `GET /api/v1/jobs` (`CompanyAndJobService.java`) NEVER invokes embeddings, `<=>`, or RRF, and continues rejecting `mode` with `400 INVALID_REQUEST`.
4. **Zero Unapproved Spend & Zero Cross-Request Query Cache:** `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `USD 0.00` incremental/cumulative spend under the `USD 20.00` lifetime cap; query embedding fails closed on non-mock/paid configs and maintains no cross-request cache (`TG-046`).
5. **Out of Scope:** Matching Engine fit components (`TG-034`), Explainable Score (`TG-035`), Recommendation/Skill Gap UI & Live Demo #4 (`TG-036`), ANN/HNSW tuning (`TG-047`), and Redis query caching (`TG-046`).

---

## 3. Functional & Security Contracts

1. **Deterministic RRF Engine (`ReciprocalRankFusion`):**
   - Configurable `app.search.hybrid-pool-size` (`SearchProperties`, default `100`, env `SEARCH_HYBRID_POOL_SIZE`, validated `[1, 1000]`).
   - Constant `k = 60` (`TG-007` L371).
   - For each input list (`keywordIds`, `semanticIds`), take up to `K_pool` unique eligible IDs keeping first occurrence and renumbering distinct ranks starting at `1`.
   - Sum `1 / (60 + rank)` per list containing the ID (absent list contributes `0`) using **exact reduced rational arithmetic** (`RrfScore(num, den)`, `gcd(num, den) == 1`, overflow-safe `BigInteger` comparison — zero floating-point drift).
   - Sort descending by exact RRF score, then ascending by canonical `UUID` (`id ASC`). At default `K_pool = 100`, at most `200` distinct fused IDs are covered.
2. **Admission, Privacy & Transaction Boundaries (`KeywordSearchService`):**
   - Preflight `REPEATABLE_READ` snapshot enforces `401 -> 403 -> 409/404 -> 422 -> 400` BEFORE any provider dispatch (`0` provider calls on invalid/denied/tampered/cross-mode/cross-model/cross-`K_pool` requests).
   - Query embedding (`query != null`) runs outside any SQL transaction via `SemanticQueryEmbedding` (contact-redacted text, random opaque `<uuid>:1` key, strict `EmbeddingVectorCodec` validation). Queryless `HYBRID` (`query == null`) makes `0` provider calls and fuses keyword `id ASC` (`<= K_pool`) with compatible-vector `id ASC` (`<= K_pool`).
   - Post-I/O serving runs in a single `REPEATABLE_READ` read-only snapshot that:
     1. Rechecks live session (`LiveSessionReader.requireLive`) + live profile (`409`) / active company membership (`404`) + active model equality; post-I/O `ApiException`s propagate directly without fallback.
     2. On `cursor.fallback() != null`, performs a lightweight semantic health probe (degrading cleanly to `KEYWORD_FALLBACK` on semantic SQL failure) and keyword health probe (propagating `503 SEARCH_UNAVAILABLE` on keyword SQL failure), then immediately throws `400 INVALID_CURSOR` without full-pool fetch, hydration, or cursor signing.
     3. Fetches semantic IDs (`<= K_pool`, same compatible/finite-norm `pgvector` guards) inside an isolated semantic-failure catch block that rolls back cleanly and triggers fresh-snapshot `KEYWORD_FALLBACK` on `DataAccessException`/`TransactionException`.
     4. Fetches keyword IDs (`<= K_pool`) WITHOUT swallowing `DataAccessException` (keyword outage in `HYBRID` returns redacted retryable `503 SEARCH_UNAVAILABLE`, `Retry-After: 5` — NEVER downgrading to `SEMANTIC_ONLY`).
     5. Fuses via `ReciprocalRankFusion`, applies exact keyset continuation, and hydrates ONLY the `<= limit` visible page items inside the same `REPEATABLE_READ` snapshot (with allowlisted `ProfileProjectionPort.sanitizeProjection` for recruiters).
   - Healthy response envelope: `retrievalMode = "HYBRID"`, `degraded = false`, `degradedReason = null`, `scoringVersion = "hybrid-rrf-1"`, `modelVersion = activeModelSpace`.
3. **HMAC-Signed Hybrid Keyset Cursor (`SearchCursor`):**
   - `version = "hybrid-rrf-1"`, `sort = "rrf:desc,id:asc"`, scope hash binds `filtersHash`, `model.space`, `model.dimensions`, AND `poolSize`.
   - Encodes canonical reduced rational `num/den|uuid` and strictly validates syntax, `gcd(num, den) == 1`, `0 < num/den <= 2/61`, and canonical UUID under constant-time HMAC.
   - Rejects `HYBRID` ↔ `KEYWORD_FALLBACK` cursor transitions with `400 INVALID_CURSOR`.
4. **Governance Verifier (`docs/coordination/tasks/TG-033/verify.py`):**
   - 100% ASCII, typed, functions `< 30` lines, chains `TG-032/verify.py`, verifies `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives vs `4e9c4c97e47a6bbe50fe4e7531f14269d1dc353b`, enforces 7-module DAG, enforces keyword-only `CompanyAndJobService.java` (zero `EmbeddingProviderPort`/`embedding`/`<=>`/`ReciprocalRankFusion`), and verifies `TG-033` artifacts (`ReciprocalRankFusion.java`, `SearchProperties.java`).

---

## 4. Verification & Acceptance Criteria

- All existing and new tests pass with zero weakened assertions:
  - Unit tests: `ReciprocalRankFusionTest`, `SearchPropertiesTest`, `HybridSearchServiceTest`, plus full `mvn.cmd -o -B test` (`0` CI-regex warnings, NFR-08 PASS).
  - Live PostgreSQL 18 + `pgvector` ITs: `HybridSearchPostgresIT` plus full `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` (`0` CI-regex warnings, NFR-08 PASS).
  - Frontend `format:check`, `lint`, `typecheck`, `69/69` Vitest, `vite build`.
  - Governance & security: `TG-033/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks).
- Isolated read-only `research` subagent conducts independent `SEC-STD-001` (8-dimension) adversarial review to genuine `REVIEW_PASS` (`0` open findings, `8/8` PASS) before local commit (`33/58`, `M5.1 COMPLETE`).

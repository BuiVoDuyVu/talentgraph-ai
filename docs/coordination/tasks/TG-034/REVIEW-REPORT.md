# TG-034 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-034` — Matching Engine (`GET /api/v1/recommendations/jobs`)
- **Branch / Parent:** `feature/TG-034-matching-engine` vs `d378bd52094a5f1f6f1de468670d121ce511cc8d` (`TG-033 v0.1.0 ACCEPTED`)
- **Independent Reviewer:** Isolated read-only `research` subagent (`cf32865f-5770-4c64-9853-51fae970a351`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md), frozen Phase 1 specs (`API-CONTRACT.md` L113/L166/L355–L412, `AI-PIPELINE-DESIGN.md` L373, `ADRS.md` `ADR-010`, `TG3-BR-11`, `UC-11`, `AC-14a/b`), `V1`–`V8` immutability, `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-034 v0.1.0` — `2026-12-17`)

- **Audited Fingerprint (`16` non-Markdown files, `raw_digest` SHA-256):** `2f14192e04ee35c03140ba31aaeec4a1494607d402751212cf0d2e275e5f18e8` — **EXACT MATCH**.
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `0` HIGH, `1` MEDIUM, `2` LOW; **`6/8` `SEC-STD-001` dimensions PASS, `2/8` FAIL**).

### Round 1 Findings

1. **`TG34-R1-M1` (`MEDIUM`) — Filter-Layer DB Outage Mapping on `GET /api/v1/recommendations/jobs`:** `IdentitySecurity.isKeywordSearch(route)` (`IdentitySecurity.java:115-121`) did not include `"/api/v1/recommendations/jobs"`, so a real PostgreSQL outage during `identity.requireLive` / `identity.requireProfile` returned `503 TEMPORARILY_UNAVAILABLE` instead of contract-mandated `503 SEARCH_UNAVAILABLE` (`Retry-After: 5`).
2. **`TG34-R1-L1` (`LOW`) — False-Confidence Mixed-Dim Vector IT & Missing Live Overflow/Stale-Hash/Profile-Vector Tests:** `MatchingEnginePostgresIT.java:143` passed `DIMENSIONS` (`1536`) instead of a true mixed dimension (`2`) and did not exercise float32 overflow (`1e20f`), stale `content_hash`, or stale/mixed-dim `profile_vec` CTE guards live on PostgreSQL 18.
3. **`TG34-R1-L2` (`LOW`) — `RecommendationCursor.Scope` `dimensions` Parity & Negative Coverage Gaps:** `RecommendationCursor.Scope.hash()` omitted `modelDimensions` (parity gap vs `SearchCursor`), and unit/IT suites missed `activeModel == null`, cross-candidate cursor replay, revoked profile `409`, unknown param non-reflection, `transactions == null`, and `MatchingEngine` edge cases (empty requirements, all `CONFIRMED_MISSING`, blank redacted location, astral Unicode truncation, negative cosine clamping, blank model space).

---

## Round 2 Audit (`TG-034 v0.2.0` — `2026-12-17`)

- **Audited Fingerprint (`18` non-Markdown files, `raw_digest` SHA-256):** `9880f50af31679ef070d96b62b94c4515890273bbd7647a796909c3e03a2c6a6` — **EXACT MATCH** independently recomputed against `d378bd52094a5f1f6f1de468670d121ce511cc8d`.
- **Verdict:** **`REVIEW_PASS`** (`0` CRITICAL, `0` HIGH, `0` MEDIUM, `0` LOW; **`3/3` Round 1 findings CLOSED**, **`0` regressions**, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Existing Test Integrity (`5` modified existing test files):** `0` weakened assertions (`HybridSearchServiceTest`, `KeywordSearchServiceTest`, `SemanticSearchServiceTest` constructor arity updates only; `SearchPropertiesTest` and `IdentityWebTest` strictly strengthened).

### Round 1 Finding Disposition Table (`3/3 CLOSED`)

| Finding ID | Severity | Round 2 Status | Independent Verification Evidence |
| --- | --- | --- | --- |
| `TG34-R1-M1` | `MEDIUM` | **CLOSED** | `IdentitySecurity.isDiscoverySearchRoute` adds `"/api/v1/recommendations/jobs"`, ensuring DB outages during filter `requireLive` or `requireProfile` return `503 SEARCH_UNAVAILABLE` (`"Search temporarily unavailable."`, `Retry-After: 5`, single `Cache-Control: no-store`). Verified by `IdentityWebTest.recommendationsFailureDuringAuthorizationReturnsSearchUnavailableWithSingleNoStoreHeader`. |
| `TG34-R1-L1` | `LOW` | **CLOSED** | `MatchingEnginePostgresIT` exercises live PostgreSQL 18 + `pgvector` against true 2-dim mixed-dimension job vectors (`OTHER_MODEL` & `MODEL`), float32 underflow (`1e-23f`), float32 overflow (`1e20f`), stale `content_hash`, stale `source_revision` `profile_vec`, true 2-dim `profile_vec`, and live `activeModel == null` fallback; all degrade cleanly to `200` with `semantic: UNAVAILABLE` and zero SQL errors. |
| `TG34-R1-L2` | `LOW` | **CLOSED** | `RecommendationCursor.Scope.hash()` explicitly binds `modelDimensions` (`""` when null), and `JobRecommendationServiceTest`, `MatchingEngineTest`, and `MatchingEnginePostgresIT` cover cross-candidate cursor replay, `profileId`/`modelSpace`/`modelDimensions`/`poolSize` invalidation, revoked profile `409`, unknown param non-reflection (`"secretParam"` -> `"query"`), missing tx manager `503`, `activeModel == null`, empty requirements, blank-after-redaction location, negative cosine clamping, blank model space, all-`CONFIRMED_MISSING`, and astral Unicode >120-cp truncation. |

### `SEC-STD-001` 8-Dimension Scorecard (`8/8 PASS`)

| # | Dimension | Status | Evidence Summary |
| --- | --- | --- | --- |
| 1 | AuthN / AuthZ / A1 Ordering & A2 | **PASS** | Existing `RoutePolicy.java` `Guard.Self` untouched; A1 order `401 -> 403 -> 409 -> 422 -> 400` enforced; SQL strictly owner-scoped; single `Cache-Control: no-store`; zero raw CV exposure (`A2`). |
| 2 | Input / Parser / Injection Safety | **PASS** | 100% parameterized JDBC; `MATERIALIZED` CTEs + `CASE WHEN vector_dims(...) = vector_dims(...)` + `vector_norm > 0` + finite self-cosine `(vec <=> vec)` guards; strict `PageArgs` allowlist with zero param reflection; HMAC cursor bound to `subject`, `route`, `profileId`, `profileRevision`, `modelSpace`, `modelDimensions`, `poolSize`. |
| 3 | LLM / Pipeline Security | **PASS** | `0` external AI calls (`USD 0.00`); explicit non-probabilistic hypothesis weights `45/30/20/5`; exact `(canonicalSkillId, taxonomyVersion)` matching with deduplication and zero unknown-to-zero substitution; contact PII redaction & surrogate-safe 120-cp bound via `ProjectionText.searchable`; zero fabricated courses/credentials. |
| 4 | Concurrency & Data Integrity | **PASS** | Single read-only `ISOLATION_REPEATABLE_READ` snapshot; zero transactions across external I/O; strict live `JdbcSearchCorpus.JOB` parity; deterministic total order `(available DESC, score DESC, availableWeight DESC, unsigned jobId ASC)`; `V1`–`V8`, 6 frozen docs, and 4 archives untouched. |
| 5 | Budget & Fail-Closed Guards | **PASS** | `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, `OPENAI_API_KEY=""`, `SEARCH_RECOMMENDATION_POOL_SIZE:200`; DB outages fail closed with redacted `503 SEARCH_UNAVAILABLE` (`Retry-After: 5`) across both filter and service layers. |
| 6 | Frontend Security & Accessibility | **PASS** | `frontend/` byte-identical to `d378bd5`. |
| 7 | NFR-08 Telemetry & Secret Hygiene | **PASS** | Zero raw loggers, stack traces, or SQL/param leakage; PII redacted from evidence strings; `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `0` CI warnings. |
| 8 | Code Quality & Test Integrity | **PASS** | Acyclic 7-module DAG (`discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`); 100% ASCII typed `TG-034/verify.py`; `0` weakened assertions; complete unit + live PostgreSQL 18/`pgvector` edge-case coverage. |

### Final Verdict

**`REVIEW_PASS`** — Approved for delegated technical acceptance (`34/58`, Phase 5 `5/7`, `M5.2` `1/3`) and local commit on `feature/TG-034-matching-engine`.

# TG-034 v0.2.0 implementation report

- **Submission:** `feature/TG-034-matching-engine` at parent `d378bd52094a5f1f6f1de468670d121ce511cc8d`. [Task brief v1.0.0](TASK-BRIEF.md) · [Independent review](REVIEW-REPORT.md) · [Interview notes](INTERVIEW-NOTES.md)
- **Authority & Operating Mode:** Implemented under standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget and progress:** Incremental and cumulative spend are `USD 0.00` under the `USD 20.00` lifetime cap (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). **ACCEPTED** after isolated Round 2 `SEC-STD-001` `REVIEW_PASS` (`cf32865f`, `3/3` Round 1 findings closed, `0` open findings, `8/8` `SEC-STD-001` PASS). Accepted roadmap progress advances to **34/58**, Phase 5 **5/7**, and `M5.2` **1/3**.

## Implementation

| Area | Design and behavior |
| --- | --- |
| Evidence-backed fit engine (`MatchingEngine.java`, `MatchingModels.java`) | Implements `scoringVersion = "match-v1"` with hypothesis weights `45 / 30 / 20 / 5` (`skill` / `semantic` / `experience` / `other`) per `TG-007` L373 and `ADR-010`. `skill` deduplicates requirements by `(canonicalSkillId, taxonomyVersion)`, strictly separates taxonomies, counts only assessed skills (`SUPPORTED + CONFIRMED_MISSING`, never scoring `UNKNOWN` as `0`), and yields `UNKNOWN` (`null`) when `assessed == 0` or requirements are absent. `semantic` maps materialized compatible `pgvector` cosine distance `[0, 2]` to `[0, 1]` (`clamp(1 - d, 0, 1)`) or `UNAVAILABLE` (`null`) when either vector is absent/incompatible. `experience` scores ordinal distance `ENTRY/MID/SENIOR` (`1.0 / 0.5 / 0.0`) or `UNKNOWN` (`null`). `other` compares contact-redacted location (`1.0 / 0.5 / 0.0`) or `UNKNOWN` (`null`). Aggregate `fit` renormalizes strictly over `AVAILABLE` components (`sum(w_i * s_i) / W_avail`, `BigDecimal` scale `6` `HALF_UP`), returns `UNKNOWN` (`null`) when `W_avail == 0`, and explicitly states uncalibrated hypothesis status (not a hiring probability). |
| Safe `pgvector` read path (`JdbcMatchingRepository.java`) | Runs inside one read-only `REPEATABLE_READ` snapshot with zero external AI provider calls (`USD 0.00`). Loads live candidate profile (`id`, `revision`, `location`, `experience_band`) and owner `SKILL` assertions (`SUPPORTED` and `CONFIRMED_MISSING`), plus up to `app.search.recommendation-pool-size` (`SearchProperties.java`, default `200`, validated `[1, 1000]`) live eligible published jobs (`enabled` company, `PUBLISHED`, `cleared_content_revision = content_revision`, `v2` `search_document`). Protects `je.vec <=> pv.vec` via `MATERIALIZED` CTEs, `CASE WHEN vector_dims(je.vec) = vector_dims(pv.vec)`, `vector_norm > 0`, and finite self-cosine `(vec <=> vec)` guards so mixed-dimension, underflow, overflow, stale-hash, stale-revision, or private non-embedded profiles degrade `semantic` cleanly to `UNAVAILABLE`. |
| API, filter outage mapping & HMAC pagination (`DiscoveryController.java`, `JobRecommendationService.java`, `RecommendationCursor.java`, `IdentitySecurity.java`) | Exposes `GET /api/v1/recommendations/jobs` under existing `RoutePolicy.java` `Guard.Self` with single `Cache-Control: no-store`. `IdentitySecurity.isDiscoverySearchRoute` maps DB outages during filter auth (`requireLive` / `requireProfile`) to contract-mandated `503 SEARCH_UNAVAILABLE` (`Retry-After: 5`, `"Search temporarily unavailable."`). Enforces A1 order (`401 -> 403 -> 409 INVALID_STATE -> 422 INVALID_VALUE -> 400 INVALID_CURSOR`), rejects unknown/duplicate `PageArgs` without reflecting raw param names, orders deterministically by `(AVAILABLE before UNKNOWN, fit.score DESC, availableWeight DESC, unsigned jobId ASC)`, and signs HMAC cursors (`version = "match-v1"`, `sort = "fit:desc,weight:desc,id:asc"`) bound to `CANDIDATE:<accountId>`, route, `profileId`, `profileRevision`, `activeModelSpace`, `activeModelDimensions`, and `recommendationPoolSize`. |
| Unchanged boundaries | `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 Phase 1 archives are byte-identical to `d378bd5`. Acyclic 7-module DAG (`discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`) is preserved. |

## Round 1 Finding Dispositions (`v0.1.0 -> v0.2.0`)

| Finding ID | Severity | Status | Concrete Remediation (`file:line`) |
| --- | --- | --- | --- |
| `TG34-R1-M1` | MEDIUM | Fixed | Renamed `IdentitySecurity.isKeywordSearch` to `isDiscoverySearchRoute` (`IdentitySecurity.java:84,115-122`) adding `"/api/v1/recommendations/jobs"` so filter-layer DB outages during `requireLive` or `requireProfile` return `503 SEARCH_UNAVAILABLE` (`Retry-After: 5`, single `Cache-Control: no-store`). Added `IdentityWebTest.recommendationsFailureDuringAuthorizationReturnsSearchUnavailableWithSingleNoStoreHeader`. |
| `TG34-R1-L1` | LOW | Fixed | Expanded `MatchingEnginePostgresIT.java:141-215` to exercise true 2-dim mixed-dimension job vectors (both `OTHER_MODEL` and `MODEL`), float32 underflow (`1e-23f`), float32 overflow (`1e20f`), stale `content_hash`, stale-`source_revision` `profile_vec`, mixed-dim 2-dim `profile_vec`, and live `activeModel == null` fallback against PostgreSQL 18 + `pgvector`. |
| `TG34-R1-L2` | LOW | Fixed | Bound `modelDimensions` in `RecommendationCursor.Scope.hash()` (`RecommendationCursor.java:57-77`, `JobRecommendationService.java:75-86`) for full parity with `SearchCursor`, and added targeted unit/IT coverage in `JobRecommendationServiceTest`, `MatchingEngineTest`, and `MatchingEnginePostgresIT` (`activeModel == null`, cross-candidate cursor replay, `profileId`/`modelSpace`/`modelDimensions`/`poolSize` cursor invalidation, revoked profile `409`, unknown param non-reflection, missing tx manager `503`, empty requirements, all `CONFIRMED_MISSING`, blank redacted location, astral Unicode truncation, negative cosine clamping, and blank model space). |

## Verification (`TG-034 v0.2.0` — Live Gate Run `2026-12-17`)

| Gate | Observed result |
| --- | --- |
| Formatter and frontend | `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, and `npm.cmd run build` passed. Vitest passed **69/69** tests in 15 files. |
| Maven unit | `mvn.cmd -o -B test` on Java 21 passed **504/504** (`0` failures/errors/skips, including `MatchingEngineTest`, `JobRecommendationServiceTest`, `IdentityWebTest`, and `SearchPropertiesTest`). NFR-08 probe verified correlated request logs (`correlationId=<uuid>`) and `0` sensitive matches. CI warning regex matched `0` lines. |
| Live PostgreSQL 18 + `pgvector` IT | `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` on `V1`–`V8` passed **113/113** (`0` failures/errors/skips, including `MatchingEnginePostgresIT` `3/3` with `@DirtiesContext(AFTER_CLASS)`). NFR-08 probe matched `0` sensitive strings; CI warning regex matched `0` lines. |
| Governance | `TG-034/verify.py`, `verify_cr002.py`, and the CI dynamic latest-task verifier (`TG-034/verify.py`) all passed, confirming `V1`–`V8`, 6 frozen Phase 1 documents, 4 Phase 1 archives, `RoutePolicy.java`, `frontend/`, acyclic 7-module DAG, and default `recommendation-pool-size = 200`. |
| Scheduler and Compose | `python -I -B scripts/automation/test_scheduler.py` and `docker compose --env-file .env.docker.example config --quiet` passed. |
| Security scans | Gitleaks CI-parity scan (`513` files, `4.46 MB`) found **0 leaks**. Trivy config scans of `backend/Dockerfile` and `frontend/Dockerfile` found **0 HIGH/CRITICAL** findings. |

## Source fingerprint (`TG-034 v0.2.0`)

- **Canonical `raw_digest` SHA-256** (`utf8(path) + \0 + sha256(bytes)` across **18** sorted non-Markdown files vs `d378bd52094a5f1f6f1de468670d121ce511cc8d`):
  `9880f50af31679ef070d96b62b94c4515890273bbd7647a796909c3e03a2c6a6`
- **Included non-Markdown files (`18`):**
  1. `backend/src/main/java/com/talentgraph/ai/discovery/DiscoveryController.java`
  2. `backend/src/main/java/com/talentgraph/ai/discovery/JdbcMatchingRepository.java`
  3. `backend/src/main/java/com/talentgraph/ai/discovery/JobRecommendationService.java`
  4. `backend/src/main/java/com/talentgraph/ai/discovery/MatchingEngine.java`
  5. `backend/src/main/java/com/talentgraph/ai/discovery/MatchingModels.java`
  6. `backend/src/main/java/com/talentgraph/ai/discovery/RecommendationCursor.java`
  7. `backend/src/main/java/com/talentgraph/ai/discovery/SearchProperties.java`
  8. `backend/src/main/java/com/talentgraph/ai/identity/IdentitySecurity.java`
  9. `backend/src/main/resources/application.yml`
  10. `backend/src/test/java/com/talentgraph/ai/MatchingEnginePostgresIT.java`
  11. `backend/src/test/java/com/talentgraph/ai/discovery/HybridSearchServiceTest.java`
  12. `backend/src/test/java/com/talentgraph/ai/discovery/JobRecommendationServiceTest.java`
  13. `backend/src/test/java/com/talentgraph/ai/discovery/KeywordSearchServiceTest.java`
  14. `backend/src/test/java/com/talentgraph/ai/discovery/MatchingEngineTest.java`
  15. `backend/src/test/java/com/talentgraph/ai/discovery/SearchPropertiesTest.java`
  16. `backend/src/test/java/com/talentgraph/ai/discovery/SemanticSearchServiceTest.java`
  17. `backend/src/test/java/com/talentgraph/ai/identity/IdentityWebTest.java`
  18. `docs/coordination/tasks/TG-034/verify.py`

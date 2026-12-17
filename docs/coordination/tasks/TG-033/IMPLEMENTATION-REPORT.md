# TG-033 v0.1.0 implementation report

- **Submission:** `feature/TG-033-hybrid-search-rrf` at parent `4e9c4c97e47a6bbe50fe4e7531f14269d1dc353b`. [Task brief v1.0.0](TASK-BRIEF.md) · [Independent review](REVIEW-REPORT.md) · [Interview notes](INTERVIEW-NOTES.md)
- **Authority & Operating Mode:** Implemented under standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget and progress:** Incremental and cumulative spend are `USD 0.00` under the `USD 20.00` lifetime cap (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). Following isolated Round 1 `REVIEW_PASS` (`6a249f49`, `0` open findings, `8/8` `SEC-STD-001` PASS) on exact 17-file `raw_digest` `f9ce99b10acf5d99f942cbdc7563ac7d5009409af18eb7b6dc8d99f7812acedf`, delegated technical acceptance is recorded as **`ACCEPTED`** (`33/58`, Phase 5 `4/7`, **`M5.1` `4/4 COMPLETE`**).

## Implementation

| Area | Design and behavior |
| --- | --- |
| Deterministic RRF (`ReciprocalRankFusion.java`) | Implements `TG-007` L371 / `ADR-010` Reciprocal Rank Fusion with `RRF_K = 60` and configurable `app.search.hybrid-pool-size` (`SearchProperties.java`, default `100`, validated `[1, 1000]`, env `SEARCH_HYBRID_POOL_SIZE`). Deduplicates each input list keeping first non-null occurrence up to `K_pool`, renumbers distinct ranks starting at `1`, sums `1 / (60 + rank)` per available list using exact `gcd`-reduced rational `RrfScore(numerator, denominator)` with overflow-safe `BigInteger` comparison, and sorts descending by exact score then ascending by **unsigned** canonical `UUID` (`Long.compareUnsigned` matching PostgreSQL `ORDER BY id ASC`). At default `K_pool = 100`, pagination covers at most `200` distinct fused IDs. |
| Admission, snapshot & failure isolation (`KeywordSearchService.java`) | `KEYWORD_ONLY` remains single-snapshot with zero provider/router interaction. `HYBRID` runs preflight live session/scope/filter/cursor checks before calling `SemanticQueryEmbedding` outside any SQL transaction (queryless `HYBRID` makes `0` provider calls). The post-I/O serving snapshot (`REPEATABLE_READ`, read-only) rechecks live session/scope/active-model, fetches up to `K_pool` compatible semantic IDs (`JdbcSemanticSearchRepository.jobIds`/`profileIds`, preserving mixed-dimension `MATERIALIZED` CTE + `CASE` and finite `(e.vec <=> e.vec)` float32-norm guards) and up to `K_pool` keyword IDs (`JdbcKeywordSearchRepository.jobIds`/`profileIds`), fuses via `ReciprocalRankFusion`, applies exact keyset continuation, and hydrates ONLY the `<= limit` returned rows via `jobsByIds`/`profilesByIds` + allowlisted `ProfileProjectionPort.sanitizeProjection`. Semantic SQL failures raise internal `SemanticSqlUnavailable` so `TransactionTemplate` cleanly rolls back the aborted PostgreSQL transaction before opening a fresh `REPEATABLE_READ` snapshot for `200 KEYWORD_FALLBACK`. Keyword SQL or hydration failures propagate directly to `503 SEARCH_UNAVAILABLE` (`Retry-After: 5`, `retryable = true`) — never downgrading `HYBRID` to `SEMANTIC_ONLY`. |
| Hybrid keyset cursor (`SearchCursor.java`) | Adds `Mode.HYBRID` (`version = "hybrid-rrf-1"`, `sort = "rrf:desc,id:asc"` for both ranked and queryless requests), binds HMAC scope hash to `filtersHash`, `model.space`, `model.dimensions`, AND `poolSize`, encodes canonical reduced rational `num/den|uuid`, and strictly validates `gcd == 1`, `0 < num/den <= 2/61`, and canonical `UUID`. Rejects `HYBRID` ↔ `KEYWORD_FALLBACK` cursor transitions; fallback-cursor recovery runs lightweight `LIMIT 1` semantic and keyword probes before throwing `400 INVALID_CURSOR` without full-pool fetch, hydration, or HMAC signing. |
| Healthy envelope & unchanged boundaries (`KeywordSearchResponse.java`) | Healthy hybrid returns `retrievalMode = "HYBRID"`, `degraded = false`, `degradedReason = null`, `scoringVersion = "hybrid-rrf-1"`, `modelVersion = activeModelSpace`. Public browse `GET /api/v1/jobs` stays strictly keyword-only (`400 INVALID_REQUEST` on `mode=HYBRID`, `0` provider calls). `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives are untouched vs `4e9c4c9`. |

## Verification (`TG-033 v0.1.0` — Live Gate Run `2026-12-17`)

| Gate | Observed result |
| --- | --- |
| Formatter and frontend | `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, and `npm.cmd run build` passed. Vitest passed **69/69** tests in 15 files. |
| Maven unit | `mvn.cmd -o -B test` on Java 21 passed **488/488** (`0` failures/errors/skips, including `ReciprocalRankFusionTest`, `SearchPropertiesTest`, and `HybridSearchServiceTest`). NFR-08 probe verified correlated request logs (`correlationId=<uuid>`) and `0` sensitive matches. CI warning regex matched `0` lines. |
| Live PostgreSQL 18 + `pgvector` IT | `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` on `V1`–`V8` passed **110/110** (`0` failures/errors/skips, including `HybridSearchPostgresIT` `8/8` with `@DirtiesContext(AFTER_CLASS)`, `SemanticSearchPostgresIT` `13/13`, `KeywordSearchPostgresIT`, and `Stage1ParsingAndDuplicateIT` `1/1`). NFR-08 probe matched `0` sensitive strings; CI warning regex matched `0` lines. |
| Governance | `TG-033/verify.py`, `verify_cr002.py`, and the CI dynamic latest-task verifier (`TG-033/verify.py`) all passed, confirming `V1`–`V8`, 6 frozen Phase 1 documents, 4 Phase 1 archives, `RoutePolicy.java`, `frontend/`, acyclic 7-module DAG, keyword-only `CompanyAndJobService.java`, and default `hybrid-pool-size = 100`. |
| Scheduler and Compose | `python -I -B scripts/automation/test_scheduler.py` and `docker compose --env-file .env.docker.example config --quiet` passed. |
| Security scans | Gitleaks CI-parity scan (`498` files, `4.33 MB`) found **0 leaks**. Trivy config scans of `backend/Dockerfile` and `frontend/Dockerfile` found **0 HIGH/CRITICAL** findings. |

## Source fingerprint (`TG-033 v0.1.0`)

- **Canonical `raw_digest` SHA-256** (`utf8(path) + \0 + sha256(bytes)` across **17** sorted non-Markdown files vs `4e9c4c97e47a6bbe50fe4e7531f14269d1dc353b`):
  `f9ce99b10acf5d99f942cbdc7563ac7d5009409af18eb7b6dc8d99f7812acedf`
- **Included non-Markdown files (`17`):**
  1. `backend/src/main/java/com/talentgraph/ai/discovery/JdbcKeywordSearchRepository.java`
  2. `backend/src/main/java/com/talentgraph/ai/discovery/JdbcSemanticSearchRepository.java`
  3. `backend/src/main/java/com/talentgraph/ai/discovery/KeywordSearchResponse.java`
  4. `backend/src/main/java/com/talentgraph/ai/discovery/KeywordSearchService.java`
  5. `backend/src/main/java/com/talentgraph/ai/discovery/ReciprocalRankFusion.java`
  6. `backend/src/main/java/com/talentgraph/ai/discovery/SearchCursor.java`
  7. `backend/src/main/java/com/talentgraph/ai/discovery/SearchProperties.java`
  8. `backend/src/main/resources/application.yml`
  9. `backend/src/test/java/com/talentgraph/ai/HybridSearchPostgresIT.java`
  10. `backend/src/test/java/com/talentgraph/ai/KeywordSearchPostgresIT.java`
  11. `backend/src/test/java/com/talentgraph/ai/SemanticSearchPostgresIT.java`
  12. `backend/src/test/java/com/talentgraph/ai/discovery/HybridSearchServiceTest.java`
  13. `backend/src/test/java/com/talentgraph/ai/discovery/KeywordSearchServiceTest.java`
  14. `backend/src/test/java/com/talentgraph/ai/discovery/ReciprocalRankFusionTest.java`
  15. `backend/src/test/java/com/talentgraph/ai/discovery/SearchPropertiesTest.java`
  16. `backend/src/test/java/com/talentgraph/ai/discovery/SemanticSearchServiceTest.java`
  17. `docs/coordination/tasks/TG-033/verify.py`

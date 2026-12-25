# Local Load Benchmark Report (`TG-050`, Reduced Scope)

> **Scope notice:** All measurements below are **local workstation benchmarks** run against synthetic data (`10,000` profiles / `1,000` published jobs / `11,000` 1536-dim embeddings / `200` applicants) with `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, and actual AI spend **`USD 0.00`**. They are not production SLA claims.

## 1. Environment & Reproduction

| Setting | Verified Value |
| --- | --- |
| Date / Baseline | `2026-12-25`, branch `feature/TG-050-load-testing-benchmark` (parent `b3e242d`, built on `TG-047` `V10` indexes + `TG-048` Redis rate limiting) |
| Hardware | `11th Gen Intel(R) Core(TM) i7-1185G7 @ 3.00GHz` (`4` physical cores / `8` logical processors), `15.7 GiB` RAM, Windows + Docker Desktop (WSL2) |
| Runtime Stack | Temurin JDK `21` (`-Xms256m -Xmx768m`, Spring Boot `3.5.16`), `pgvector/pgvector:pg18` (PostgreSQL `18.0` + `pgvector 0.8.7` + `pg_trgm 1.6`), `redis:7.4.2-alpine` (`128 MB`, ephemeral), `k6 v2.4.0` |
| Dataset Seeded | `10,000` opted-in profiles, `1,000` published/cleared jobs, `11,000` `1536`-dim unit vectors (`mock:hash-1536:v1:1536`), `200` applicants with Stage 1 screening rows |
| DB Hygiene | Mandatory `VACUUM ANALYZE` executed on all `12` seeded tables before `EXPLAIN` and `k6` measurement |
| AI Mode & Cost | `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, `OPENAI_API_KEY=""`; verified `SUM(cost_entry.actual_settled) = 0` (`USD 0.00`) |
| Rate Limit Handling | Production defaults in [application.yml](../../backend/src/main/resources/application.yml) and [IdentitySecurity.java](../../backend/src/main/java/com/talentgraph/ai/identity/IdentitySecurity.java) (`120/min/account`, `10/min/auth`, `120/min/anonymous`, `3/min/upload`) kept **unchanged** and enforced live on Redis 7.4.2. The ephemeral benchmark JVM passes `-Dapp.security.trusted-proxies=127.0.0.1/32` so setup signs in `50` distinct synthetic accounts (`40` candidates + `10` recruiters) with distinct RFC 5737 `X-Forwarded-For` values (`198.51.100.1..60`), keeping per-account load strictly below `120 req/min`. |

Reproduction command from repository root (disposable loopback containers, auto-cleaned on exit):

```powershell
python -I -B scripts/benchmark/run_local_benchmark.py
```

Scripts:
- Orchestrator & seeder: [run_local_benchmark.py](../../scripts/benchmark/run_local_benchmark.py)
- k6 workload: [tg050_load_test.js](../../scripts/benchmark/tg050_load_test.js)

## 2. Post-`VACUUM ANALYZE` Query Plan Verification

Before launching `k6`, `EXPLAIN (ANALYZE, BUFFERS)` inside a `REPEATABLE READ READ ONLY` transaction with `SET LOCAL hnsw.iterative_scan = strict_order` confirmed HNSW index usage on the `11,000`-vector dataset:

```text
Limit  (cost=2040.30..2040.35 rows=20 width=48) (actual time=63.449..63.463 rows=20.00 loops=1)
  Buffers: shared hit=4396 read=980
  ->  Index Scan using embedding_vec_hnsw_1536 on embedding e  (actual time=3.070..37.737 rows=915.00 loops=1)
Planning Time: 7.762 ms
Execution Time: 63.986 ms
```

Because `10,000` profiles and `1,000` jobs share one `embedding` table (`10:1` ratio), the HNSW scan inspects `~915` graph entries to gather `84` eligible job candidates for page 1.

## 3. Staged Local Benchmark Results (5 Non-Overlapping Flows)

After a `10s` warmup (`99` requests, `0%` failed), `k6` ran `5` non-overlapping `30s` stages separated by `5s` cooldowns (`170s` total; `1,723` completed HTTP requests, `3,446/3,446` checks passed, `0` HTTP `429`, `0` HTTP `5xx`, `0.00%` error rate). Page-2 exact scan (`after != null`) is strictly isolated in Stage 5 so it cannot distort Page-1 HNSW latency.

| Stage | Flow | Target Rate | Completed | Dropped | p50 (ms) | p95 (ms) | p99 (ms) | Max (ms) | 429 | 5xx | Error % |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 1 (`0–30s`) | `hybrid_page1_cached` (warm Redis `srch`/`qemb` + live PG18 auth/revalidation) | `20 req/s` (`1,200/min`) | `597` | `0` | `87.72` | `300.00` | `532.50` | `701.81` | `0` | `0` | `0.00%` |
| 2 (`35–65s`) | `pipeline_screening_summary` (`COUNT(*) FILTER` over `200` applicants) | `20 req/s` (`1,200/min`) | `601` | `0` | `44.00` | `100.96` | `282.33` | `379.34` | `0` | `0` | `0.00%` |
| 3 (`70–100s`) | `semantic_page1_hnsw` (`after == null`, HNSW, distinct uncached queries) | `8 req/s` (`480/min`) | `241` | `0` | `72.08` | `91.50` | `114.93` | `227.72` | `0` | `0` | `0.00%` |
| 4 (`105–135s`) | `hybrid_page1_uncached` (FTS + HNSW `pool=100` + RRF, distinct matching queries) | `6 req/s` (`360/min`) | `181` | `0` | `122.35` | `298.81` | `459.94` | `565.85` | `0` | `0` | `0.00%` |
| 5 (`140–170s`) | `semantic_page2_exact` (`after != null` exact scan, isolated from Page-1 HNSW) | `4 req/s` (`240/min`) | `103` | `19` | `362.88` | `7,879.10` | `8,519.03` | `8,549.70` | `0` | `0` | `0.00%` |
| **Total** | **All 5 stages combined (`170s`)** | — | **`1,723`** | **`19`** | **`74.52`** | **`325.26`** | **`1,290.48`** | **`8,549.70`** | **`0`** | **`0`** | **`0.00%`** |

### Diagnostic Comparison: Why Separating `after != null` Was Necessary

An earlier exploratory run executed all `5` flows simultaneously at `32 req/s` (`104` max VUs) against the default `10`-connection HikariCP pool on this `4`-core laptop. Concurrent `semantic_page2_exact` scans saturated CPU and connection-pool queues (`770` dropped iterations, `0` errors), inflating `semantic_page1_hnsw` p95 from `91.50 ms` to `9,420.95 ms` and `pipeline_screening_summary` p95 from `100.96 ms` to `6,015.31 ms`. Isolating Stage 5 confirms that Page-1 HNSW (`p95 = 91.50 ms`) and `COUNT(*) FILTER` (`p95 = 100.96 ms`) remain fast while deterministic Page-2 exact scans (`p95 = 7,879.10 ms`) are CPU-bound at `11,000` vectors.

## 4. Honest Limitations & Architectural Observations

1. **Local workstation contention:** JVM, `k6`, PostgreSQL 18 (Docker/WSL2), and Redis 7.4.2 share one `4`-core laptop; network RTT is loopback (`127.0.0.1`) rather than cross-host production networking.
2. **Mock embeddings only:** Query embedding latency reflects deterministic local `mock:hash-1536:v1:1536` hashing (`USD 0.00`), excluding external LLM/embedding provider network RTT.
3. **Cached Hybrid p95 (`300.00 ms`) vs. `250 ms` NFR-10 target:** Even on warm Redis cache hits, `KeywordSearchService` executes two `REPEATABLE READ` PostgreSQL snapshots (`prepare()` + `restore()` revalidating live session, `revocation_cursor`, and live `jobsByIds` eligibility) alongside Redis Lua rate-limit accounting and AES-GCM decryption. On a `4`-core laptop at `20 req/s`, p50 is `87.72 ms` while p95 reaches `300.00 ms`.
4. **Shared `embedding` table ratio (`10:1`):** Because `profile` (`10k`) and `job` (`1k`) vectors share one HNSW index (`embedding_vec_hnsw_1536`), job-search HNSW traversal filters out ~90% non-job rows during graph walk. Splitting into separate `job`/`profile` partial HNSW indexes (or partitioned tables) is the clearest next optimization if job-corpus search concurrency scales further.
5. **Deterministic Page-2 exact scan (`after != null`):** Preserved deliberately from `TG-047` to avoid HNSW tie-skipping across deep pagination; saturates `4` cores above `~3 req/s` on `11k` vectors (`19` dropped iterations at `4 req/s`).

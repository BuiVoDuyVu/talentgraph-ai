# TG-033 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-033` — Hybrid Search & Reciprocal Rank Fusion (RRF) (`M5.1` Completion)
- **Branch / Parent:** `feature/TG-033-hybrid-search-rrf` vs `4e9c4c97e47a6bbe50fe4e7531f14269d1dc353b` (`TG-032 v0.2.0 ACCEPTED`)
- **Independent Reviewer:** Isolated read-only `research` subagent (`6a249f49-8793-406e-8731-6d52596368a7`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md), frozen Phase 1 specs (`API-CONTRACT.md` L164, `AI-PIPELINE-DESIGN.md` L369–L371, `ADRS.md` `ADR-010`), `V1`–`V8` immutability, `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-033 v0.1.0` — `2026-12-17`)

- **Independently Recomputed Canonical 17-File Non-Markdown `raw_digest` SHA-256:**
  `f9ce99b10acf5d99f942cbdc7563ac7d5009409af18eb7b6dc8d99f7812acedf` — **EXACT MATCH** with [IMPLEMENTATION-REPORT.md](IMPLEMENTATION-REPORT.md) and [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md).
- **Baseline Immutability & Read-Only Verifier Gate:** `git diff 4e9c4c9` confirmed `0` changes across Flyway `V1`–`V8`, `RoutePolicy.java`, `CompanyAndJobService.java`, `frontend/`, all `6/6` frozen Phase 1 docs, and all `4/4` Phase 1 archive files. `python -I -B docs/coordination/tasks/TG-033/verify.py` **PASS** (`936` local Markdown links/anchors, acyclic 7-module DAG `discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`, 100% ASCII, `12/12` typed functions max `11` lines, literal-preserving comment strip).
- **Live Verification Executed by Antigravity (`2026-12-17`, `USD 0.00 / USD 20.00`):** `488/488` Maven unit PASS (`0` CI warnings, NFR-08 PASS), `110/110` live PostgreSQL 18 + `pgvector` IT PASS (`0` CI warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build` PASS, `verify_cr002.py` + dynamic CI latest verifier + `test_scheduler.py` + `docker compose config --quiet` PASS, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `498` files / `4.33 MB`).
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`8/8` `SEC-STD-001` dimensions PASS**; `0` weakened assertions; `0` baseline/migration/route/frontend mutations).

### Round 1 `SEC-STD-001` Compliance Matrix (`8/8 PASS`)

| # | `SEC-STD-001` Dimension | Status | Independent Verification Evidence (`file:line`) |
|---|---|---|---|
| 1 | AuthN / AuthZ / A1 Ordering & A2 | **PASS** | `RoutePolicy.java` untouched; preflight `401 -> 403 -> 409/404 -> 422 -> 400` with `0` provider calls; post-I/O `REPEATABLE_READ` recheck (`KeywordSearchService.java:198,263`); HMAC-bound `hybrid-rrf-1` cursor (`SearchCursor.java:39-41,68-70,89-99,113-122,142-161`); SQL eligibility on both pool reads and `jobsByIds`/`profilesByIds`; sanitized `ProfileProjection` (`:310-325`); single `Cache-Control: no-store`. |
| 2 | Input / Parser / Injection Safety | **PASS** | 100% parameterized JDBC across keyword/semantic pool, probe, and hydration queries; preserves `WITH compatible AS MATERIALIZED`, `CASE WHEN vector_dims`, `vector_norm > 0`, and finite self-cosine `(e.vec <=> e.vec)` guards; exact `gcd`-reduced rational `RrfScore` (`ReciprocalRankFusion.java:21-96`) with `BigInteger` overflow safety; bounded `SearchProperties` `[1, 1000]` (`default 100`). |
| 3 | LLM / Pipeline Security | **PASS** | `ProjectionText.searchable` redaction, random opaque `<uuid>:1` keys, `EmbeddingVectorCodec` strict validation, zero cross-request query cache (`TG-046`), `0` provider calls on queryless `HYBRID`, post-I/O active-model fence (`:265`), untouched keyword-only `CompanyAndJobService.java`. |
| 4 | Concurrency & Data Integrity | **PASS** | Transaction-free query embedding; single `REPEATABLE_READ` snapshot across live auth, semantic/keyword pools, and page hydration; `SemanticSqlUnavailable` forces clean rollback of aborted PG transactions (`25P02`) prior to fresh-snapshot `KEYWORD_FALLBACK`; keyword/hydration outage fails closed with `503 SEARCH_UNAVAILABLE` (never downgrading `HYBRID` to `SEMANTIC_ONLY`); unsigned UUID tie-break (`Long.compareUnsigned`) matches PostgreSQL `ORDER BY id ASC`; `V1`–`V8` untouched. |
| 5 | Budget & Fail-Closed Guards | **PASS** | `application.yml` keeps `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, `OPENAI_API_KEY=""`, `SEARCH_HYBRID_POOL_SIZE:100`; fail-closed non-mock/paid query guard (`SemanticQueryEmbedding.java:53-55`); startup `BindException` on invalid pool size; `503 SEARCH_UNAVAILABLE` on missing tx manager or keyword outage. |
| 6 | Frontend Security & Accessibility | **PASS** | `frontend/` byte-identical to `4e9c4c9`. |
| 7 | NFR-08 Telemetry & Secret Hygiene | **PASS** | Fixed redacted `503 SEARCH_UNAVAILABLE` (`"Search temporarily unavailable."`, `Retry-After: 5`, `retryable: true`, `correlationId`), zero leaked SQL/query/provider diagnostics, `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `0` CI warnings. |
| 8 | Code Quality & Test Integrity | **PASS** | Clean modular separation, acyclic 7-module DAG, zero regressions to `KEYWORD_ONLY`/`SEMANTIC_ONLY`, `0` weakened assertions across all 4 modified existing tests (`KeywordSearchPostgresIT`, `SemanticSearchPostgresIT`, `KeywordSearchServiceTest`, `SemanticSearchServiceTest`), comprehensive unit + live PG 18/`pgvector` test coverage (`ReciprocalRankFusionTest`, `SearchPropertiesTest`, `HybridSearchServiceTest`, `HybridSearchPostgresIT`), and compliant `TG-033/verify.py`. |

### Findings & Informational Notes

- **Blocking Findings:** None (`0` CRITICAL, `0` HIGH, `0` MEDIUM, `0` LOW).
- **Non-Blocking Informational Notes:** Minor comment vector note at `HybridSearchPostgresIT.java:142` (runtime assertions and `seedHybridJobs()` are exact); all three recovery-probe branches are covered across `HybridSearchServiceTest.java:210-249` and `HybridSearchPostgresIT.java:286-288`.

Approved for delegated technical acceptance (`33/58`, Phase 5 `4/7`, **`M5.1` `4/4 COMPLETE`**) and local commit on `feature/TG-033-hybrid-search-rrf`.

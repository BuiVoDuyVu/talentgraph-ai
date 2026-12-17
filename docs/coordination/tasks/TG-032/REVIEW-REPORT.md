# TG-032 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-032` — Semantic Search (`pgvector` Exact Cosine Retrieval, Compatible Vector Enforcement & Transparent Fallback)
- **Branch / Parent:** `feature/TG-032-semantic-search` vs `3f921ed6cee305aee861ec81e6416990e5998db0` (`TG-031 v0.2.0 ACCEPTED`)
- **Independent Reviewer:** Isolated read-only `research` subagent (`1351a547-1d12-4f2e-af01-3acee3fed946`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), `TG-032/TASK-BRIEF.md` v1.0.0, frozen Phase 1 specs (`API-CONTRACT.md` L164, `DATABASE-DESIGN.md` L120/L153, `AI-PIPELINE-DESIGN.md` L369/L371/L377-381), `V1`–`V8` immutability, `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-032 v0.1.0` — `2026-12-17`)

- **Audited Fingerprint (`17` non-Markdown files, `raw_digest` SHA-256):** `102273efef8130072bd88dd21fe1851a03263a6c1e9a90ce13bff5568f38034c`
- **Live Verification Executed by Antigravity on v0.1.0 (PO Option 2 after Codex weekly limit):** `449/449` Maven unit PASS, `102/102` live PostgreSQL 18 + `pgvector` IT PASS, `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build` PASS, `TG-032/verify.py` (`903` links) + `verify_cr002.py` + dynamic CI selector + `test_scheduler.py` + `docker compose config --quiet` PASS, `0` CI-regex warnings, `0` NFR-08 hits, `0` Gitleaks leaks (`488` files), `0` Trivy HIGH/CRITICAL, `USD 0.00` spent.
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `0` HIGH, `1` MEDIUM, `3` LOW; **`7/8` `SEC-STD-001` dimensions PASS, `1/8` FAIL**).

### Round 1 `SEC-STD-001` Matrix

| # | Dimension | Round 1 Status | Summary |
|---|---|---|---|
| 1 | AuthN / AuthZ / A1 Ordering & A2 | **PASS** | `RoutePolicy.java` untouched; preflight live session + scope before filters/cursor (`0` provider calls); fresh `REPEATABLE_READ` recheck after I/O; post-I/O `ApiException`s propagate cleanly; single `Cache-Control: no-store`. |
| 2 | Input / Parser / Injection Safety | **PASS** | Parameterized JDBC everywhere; `WITH compatible AS MATERIALIZED` + `CASE WHEN vector_dims(e.vec) = vector_dims(q.vec)` protects `<=>` against planner reordering on mixed-dimension rows; strict `SearchCursor` distance/UUID validation. |
| 3 | LLM / Pipeline Security | **PASS** | `ProjectionText.searchable` redaction, fresh random opaque `<uuid>:1` key, `EmbeddingVectorCodec` strict validation, zero cross-request cache, keyword-only public browse `GET /api/v1/jobs`. |
| 4 | Concurrency & Data Integrity | **PASS** | Transaction-free query embedding; fresh read-only `REPEATABLE_READ` serving snapshot rechecking live scope and active model; `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives byte-identical to `3f921ed`. |
| 5 | Budget & Fail-Closed Guards | **PASS** | `KeysetCursor` enforces `allMatch` ephemeral profiles + placeholder rejection; fail-closed non-mock/paid embedding guard (`USD 0.00`); healthy empty semantic corpus; clean fallback and `503 SEARCH_UNAVAILABLE` dual outage. |
| 6 | Frontend Security & Accessibility | **PASS** | Zero frontend mutations vs `3f921ed`. |
| 7 | NFR-08 Telemetry & Secret Hygiene | **PASS** | Zero sensitive diagnostics, queries, vectors, SQL errors, or secrets logged or returned. |
| 8 | Code Quality & Test Integrity | **FAIL** | Acyclic 7-module DAG, clean `TG-032/verify.py`, zero weakened test assertions; failed due to `TG32-R1-M1` plus `TG32-R1-L1`..`TG32-R1-L3`. |

### Round 1 Findings

1. **`TG32-R1-M1` (`MEDIUM`) — Incomplete Handoff Report & `WORKFLOW-STATUS.md`:** `IMPLEMENTATION-REPORT.md` lacked the canonical non-Markdown `raw_digest` SHA-256 and post-`@DirtiesContext` passing full live PostgreSQL IT record, and `WORKFLOW-STATUS.md` had not yet recorded the submission handoff (Codex hit its weekly usage limit mid-handoff).
2. **`TG32-R1-L1` (`LOW`) — Wasted Fetch/Hydration/HMAC Work Before Rejecting Fallback Cursor on Semantic Recovery:** `KeywordSearchService.semanticPage` executed a full `LIMIT + 1` fetch, HMAC `nextCursor` signing, and `ProfileProjectionReader` hydration before throwing `400 INVALID_CURSOR` on `cursor.fallback() != null`, also exposing a corrupted-row JSON edge case.
3. **`TG32-R1-L2` (`LOW`) — Finite Cosine Distance Guard (`+/-Infinity`) & Live `NaN`/Underflow Exclusion IT:** `RANKED_HITS` used `raw_distance <> 'NaN'::float8` instead of finite bounds `raw_distance > '-Infinity'::float8 AND raw_distance < 'Infinity'::float8`, and `SemanticSearchPostgresIT` lacked live float32-underflow (`-Infinity` / `NaN`) exclusion vectors.
4. **`TG32-R1-L3` (`LOW`) — Regression Test Coverage Gaps:** Missing Spring default/empty profile cases in `KeysetCursorProfilesTest`, queryless `SEMANTIC_ONLY` cursor fallback/model-change cases in `SemanticSearchServiceTest`, and `containsExactly(TOP, A, B, LAST)` (keyword outage) plus `401`/`403` on `/companies/{id}/search/profiles?mode=SEMANTIC_ONLY` in `SemanticSearchPostgresIT`.

---

## Round 2 Audit (`TG-032 v0.2.0` — `2026-12-17`)

- **Audited Fingerprint (`17` non-Markdown files, `raw_digest` SHA-256):** `bd874c2f97b35414eee94b660ecf1fca3903ad21b781495f27ac49eaa5e07904` — **EXACT MATCH** with [IMPLEMENTATION-REPORT.md](IMPLEMENTATION-REPORT.md) and [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md).
- **Immutability & Read-Only Verifier Gate:** `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 Phase 1 archive files have `0` changes vs `3f921ed`. `python -I -B docs/coordination/tasks/TG-032/verify.py` **PASS** (`908` local Markdown links/anchors, acyclic 7-module DAG `discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`, keyword-only `CompanyAndJobService.java`).
- **Live Verification Executed by Antigravity (`2026-12-17`, `USD 0.00 / USD 20.00`):** `452/452` Maven unit PASS (`0` CI warnings, NFR-08 PASS), `102/102` live PostgreSQL 18 + `pgvector` IT PASS (`0` CI warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build` PASS, `verify_cr002.py` + dynamic CI latest verifier + `test_scheduler.py` + `docker compose config --quiet` PASS, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `489` files / `4.23 MB`).
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`4/4` Round 1 findings verified `CLOSED`**; `0` Round 2 regressions; **`8/8` `SEC-STD-001` dimensions PASS**; `0` weakened assertions; `0` baseline/migration/route/frontend mutations).

### Round 1 Finding Disposition Verification (`4/4 CLOSED`)

| Finding ID | Severity | Round 2 Status | Independent Evidence (`file:line`) |
|---|---|---|---|
| `TG32-R1-M1` | `MEDIUM` | **CLOSED** | `IMPLEMENTATION-REPORT.md` records the exact matched 17-file `raw_digest` SHA-256 (`bd874c2f...`), full live `v0.2.0` test/IT counts (`452/452` unit, `102/102` PG 18 IT, `69/69` Vitest), and Round 1 disposition table; `REVIEW-REPORT.md` and `WORKFLOW-STATUS.md` synchronized; `TG-032/verify.py` (`908` links) PASS. |
| `TG32-R1-L1` | `LOW` | **CLOSED** | `JdbcSemanticSearchRepository.java:62-75,139-142` (`probeJobs`/`probeProfiles`, `SELECT 1 FROM hits LIMIT 1`) + `KeywordSearchService.java:77,95,185-188` reject `cursor.fallback() != null` on semantic recovery with `400 INVALID_CURSOR` without full fetch, `requirements` JSON parsing, `ProfileProjectionReader` hydration, or HMAC cursor signing, while probe `DataAccessException` degrades cleanly to `KEYWORD_FALLBACK`. Verified in `SemanticSearchServiceTest.java:268-301` and live in `SemanticSearchPostgresIT.java:279-280`. |
| `TG32-R1-L2` | `LOW` | **CLOSED** | `JdbcSemanticSearchRepository.java:102,109` enforces finite `float8` bounds on both self-cosine `(e.vec <=> e.vec)` in `COMPATIBILITY` and `raw_distance` in `RANKED_HITS`, excluding float32 underflow (`[1e-23f, 0f]`, `[0f, 1e-23f]`), float32 overflow (`[1e20f, 0f]`), `NaN`, and `+/-Infinity` on both ranked and queryless semantic search without mixed-dimension failure risk. Verified live on PG 18 in `SemanticSearchPostgresIT.java:177-181`. |
| `TG32-R1-L3` | `LOW` | **CLOSED** | All four coverage gaps closed (`KeysetCursorProfilesTest.java:34-46`, `SemanticSearchServiceTest.java:303-352`, `SemanticSearchPostgresIT.java:228-229,320-322`) with `0` weakened existing assertions. |

### Round 2 `SEC-STD-001` Compliance Matrix (`8/8 PASS`)

| # | `SEC-STD-001` Dimension | Status |
|---|---|---|
| 1 | AuthN / AuthZ / A1 Ordering & A2 | **PASS** |
| 2 | Input / Parser / Injection Safety | **PASS** |
| 3 | LLM / Pipeline Security | **PASS** |
| 4 | Concurrency & Data Integrity | **PASS** |
| 5 | Budget & Fail-Closed Guards | **PASS** |
| 6 | Frontend Security & Accessibility | **PASS** |
| 7 | NFR-08 Telemetry & Secret Hygiene | **PASS** |
| 8 | Code Quality & Test Integrity | **PASS** |

### New Findings

None (`0` CRITICAL, `0` HIGH, `0` MEDIUM, `0` LOW). Approved for delegated technical acceptance (`32/58`, Phase 5 `3/7`, `M5.1` `3/4`) and local commit on `feature/TG-032-semantic-search`.

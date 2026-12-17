# TG-031 — Independent SEC-STD-001 Adversarial Review Report

- **Task ID:** `TG-031` (Milestone `M5.1` — Search Engine, Phase 5 `2/7`)
- **Branch / Parent:** `feature/TG-031-embedding-generation` at `465c127abce69ced654210a65d50e85a18aed892` (`TG-030 v0.2.0 ACCEPTED`)
- **Review Lead:** Antigravity (Technical Lead, Solution Architect & Independent Reviewer) with isolated read-only `research` reviewer (`9e17d193-0e51-46b8-b6f8-f63cf12501fe`)
- **Governing Standards:** [TG-031 Task Brief v1.0.0](TASK-BRIEF.md) · [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) · [TG-005 Database Design](../../../architecture/DATABASE-DESIGN.md) · [TG-007 AI Pipeline Design](../../../architecture/AI-PIPELINE-DESIGN.md) · [AGENTS.md](../../../../AGENTS.md)

---

## Round 2 (`TG-031 v0.2.0` — 2026-12-16) — `REVIEW_PASS`

- **Reviewed Submission:** [TG-031 v0.2.0 Implementation Report](IMPLEMENTATION-REPORT.md) (`21` non-Markdown files; independently verified SHA-256 `raw_digest` fingerprint **`4ac61f6663ca0c1c4b390f78f8d891030755b41ac71c259a7c9ef97e99cbeb3a`** — exact match)
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`3/3` Round 1 findings verified `CLOSED`**; **`0` Round 2 regressions**; **`8/8` `SEC-STD-001` dimensions PASS**; `0` weakened assertions; `0` baseline/migration/route/frontend mutations)
- **External AI Spend:** `USD 0.00` incremental / `USD 0.00` cumulative (`USD 20.00` hard lifetime ceiling; `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`)

### 1. Independent Antigravity Round 2 Live Gate Verification (`2026-12-16`)

| Gate | Observed Independent Result |
| --- | --- |
| Source fingerprint & immutability | **PASS** — Exact 21-file SHA-256 `raw_digest` match (`4ac61f6...`); `V1`–`V8`, `RoutePolicy.java`, and `frontend/` byte-identical to `465c127`. |
| Governance & CI dynamic | **PASS** — `TG-031/verify.py` (`875` links/anchors, `6/6` frozen Phase 1 SHA-256, `4/4` archives, `V1`–`V8`, acyclic 7-module DAG `discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`, scheduler defaults), `verify_cr002.py`, dynamic CI latest-task selector (`TG-031/verify.py`), `test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`. |
| Frontend & Formatting | **PASS** — `npm.cmd run format:check`, `lint`, `typecheck`, `15/15` Vitest (`69/69` tests), `vite build` (zero frontend source changes). |
| Maven Unit (`Java 21`) | **PASS** — **423/423** passed (`+11` regression cases vs Round 1; `0` failures/errors/skips, `0` CI-regex warnings, `0` NFR-08 sensitive-log hits). |
| Live PostgreSQL 18 + `pgvector` IT (`V1`–`V8`) | **PASS** — **89/89** passed (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, empty `OPENAI_API_KEY`; `0` failures/errors/skips, `0` CI-regex warnings, `0` NFR-08 sensitive-log hits). |
| Security Scans | **PASS** — CI-parity Gitleaks across `476` tracked + non-ignored files (`4.11 MB`): **0 leaks**; Trivy Dockerfile scans (`backend/Dockerfile`, `frontend/Dockerfile`): **0 HIGH/CRITICAL** misconfigurations. |

### 2. Round 1 Finding Closure Verification (`3/3 CLOSED`)

| ID | Severity | Status | Round 2 Evidence (`9e17d193-0e51-46b8-b6f8-f63cf12501fe`) |
| --- | --- | --- | --- |
| `TG31-R1-H1` | `HIGH` | **CLOSED** | `EmbeddingMaterializationService.java:90` returns `new Result(Outcome.INVALID_VECTOR, response.costUncertain() || paid)`, tripping `EmbeddingMaterializationScheduler.paidAutoRetryHalted` fail-closed on settled paid `success()` responses whose vectors fail validation while keeping `costUncertain = false` per-document isolation in mock mode. Verified by parameterized test `EmbeddingMaterializationServiceTest.requestsAPollHaltOnlyInPaidModeWhenSettledSuccessCannotBeEncoded` (`:194-202`). |
| `TG31-R1-H2` | `HIGH` | **CLOSED** | `EmbeddingVectorCodec.java:50-51` enforces `Float.isFinite(floatSquares) && floatSquares > 0.0f` alongside double-precision checks (`:46-49`), preventing float32 squared-norm overflow (`+Infinity`) and underflow (`0.0f`) from corrupting `pgvector` `<=>` cosine distance in `TG-032`. Verified by `EmbeddingVectorCodecTest.java:61-74` (`[1e20f, 0f]`, `[Float.MAX_VALUE, 0f]`, `[1.5e19f, 1.5e19f]`, `[1e-23f, 0f]`, `dimensions = 0 / 4097`). |
| `TG31-R1-L1` | `LOW` | **CLOSED** | `EmbeddingPropertiesTest.java:14-30,38-44` verifies Spring Boot `@ConfigurationProperties` default binding (`true`, `5000`, `10`) and rejects `-1`/`0`/`499`; `EmbeddingMaterializationServiceTest.java:77-88` verifies ambient transaction refusal across `materialize`, `pending`, and `purgeIncompatibleEmbeddings`; `EmbeddingMaterializationPostgresIT.java:217-269` adds a stale `source_revision = 0` job fixture excluded with zero provider calls or writes. |

### 3. Round 2 8-Dimension `SEC-STD-001` Compliance Matrix (`8/8 PASS`)

| # | `SEC-STD-001` Dimension | Status | Summary |
| --- | --- | --- | --- |
| 1 | **AuthN / AuthZ / A1 Ordering & A2** | **PASS** | `RoutePolicy.java` untouched (zero new HTTP routes); live eligibility predicates bound in SQL; zero raw CV exposure (`A2`). |
| 2 | **Input / Parser / Injection Safety** | **PASS** | Parameterized JDBC (`?::vector`, `?::uuid[]`), bounded text (`<= 32_768` code points), `AiBudgetProperties` (`[1, 4096]`), `EmbeddingProperties`, `ModelSpace` regex, and `EmbeddingVectorCodec` rejecting non-finite, zero, float32-underflow, float32-overflow (`Float.isFinite(floatSquares)`), wrong-dimension, and out-of-range-dimension vectors. |
| 3 | **LLM / Pipeline Security** | **PASS** | Dispatches strictly live-verified `v2` `sd.authorized_text` with fresh random opaque `<uuid>:1` keys and exact `modelSpace` match (zero silent substitution). |
| 4 | **Concurrency & Data Integrity** | **PASS** | Strict 3-phase flow (`REPEATABLE_READ` read -> transaction-free provider I/O -> `READ_COMMITTED` canonical `TG-005` locks `account -> profile -> search_document` / `company -> job -> search_document` + post-lock fence + prune-before-insert), deadlock-free `purgeIncompatibleEmbeddings()`, and `V1`–`V8` untouched. |
| 5 | **Budget & Fail-Closed Guards** | **PASS** | Mock defaults preserved (`USD 0.00` spent / `USD 20.00` cap); single-flight scheduler; immediate batch stop on `GATE_DENIED`; fail-closed paid polling halt across all uncertain, exception, DB-write-failure, AND settled `INVALID_VECTOR` outcomes. |
| 6 | **Frontend Security & Accessibility** | **PASS** | Zero frontend source modifications vs `465c127`. |
| 7 | **NFR-08 Telemetry & Secret Hygiene** | **PASS** | Correlated `MDC.putCloseable` low-cardinality worker logs; zero vectors, text, IDs, or throwables; `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `0` CI warnings. |
| 8 | **Code Quality & Test Integrity** | **PASS** | Pure acyclic 7-module DAG, 100% ASCII typed `< 30`-line `TG-031/verify.py`, zero weakened assertions across all existing and new test suites (`423/423` unit, `89/89` IT, `69/69` Vitest). |

### 4. Next Action (Execution, DB & Local Commit Slot Returned to Codex)

1. Synchronize official trackers for **`TG-031 v0.2.0 ACCEPTED`** (**`31/58`**, **Phase 5 `2/7`**, `M5.1` `2/4`, cumulative spend `USD 0.00` under `USD 20.00` ceiling).
2. Re-run `python -I -B docs/coordination/tasks/TG-031/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, verify staged 21-file non-Markdown `raw_digest` fingerprint `4ac61f6663ca0c1c4b390f78f8d891030755b41ac71c259a7c9ef97e99cbeb3a`, and run `gitleaks protect --staged --config .gitleaks.toml --redact --no-banner` (`0` leaks), then create the local acceptance commit on `feature/TG-031-embedding-generation` (zero remote push/merge).
3. Create and checkout **`feature/TG-032-semantic-search`** from the `TG-031` acceptance commit and hand back to Antigravity to publish `docs/coordination/tasks/TG-032/TASK-BRIEF.md`.

---

## Round 1 (`TG-031 v0.1.0` — 2026-12-15)

- **Reviewed Submission:** [TG-031 v0.1.0 Implementation Report](IMPLEMENTATION-REPORT.md) (`21` non-Markdown files; independently verified SHA-256 `raw_digest` fingerprint `81f348beba30ed4ccfc93a1f28745919dd97bc0110cbb25b354f8bae77ffa92e` — exact match)
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `2` HIGH, `0` MEDIUM, `1` LOW; `6/8` `SEC-STD-001` dimensions PASS, `2/8` FAIL)
- **External AI Spend:** `USD 0.00` incremental / `USD 0.00` cumulative (`USD 20.00` hard lifetime ceiling; `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`)

### 1. Independent Antigravity Live Gate Verification (`2026-12-15`)

All automated verification gates passed independently on the submitted working tree (`81f348beba30ed4ccfc93a1f28745919dd97bc0110cbb25b354f8bae77ffa92e`):

| Gate | Observed Independent Result |
| --- | --- |
| Source fingerprint & immutability | **PASS** — Exact 21-file SHA-256 `raw_digest` match (`81f348b...`); `V1`–`V8`, `RoutePolicy.java`, and `frontend/` byte-identical to `465c127`. |
| Governance & CI dynamic | **PASS** — `TG-031/verify.py` (`864` links/anchors, `6/6` frozen Phase 1 SHA-256, `4/4` archives, `V1`–`V8`, acyclic 7-module DAG `discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`, scheduler defaults), `verify_cr002.py`, dynamic CI latest-task selector (`TG-031/verify.py`), `test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`. |
| Frontend & Formatting | **PASS** — `npm.cmd run format:check`, `lint`, `typecheck`, `15/15` Vitest (`69/69` tests), `vite build` (zero frontend source changes). |
| Maven Unit (`Java 21`) | **PASS** — **412/412** passed (`0` failures/errors/skips, `0` CI-regex warnings, `0` NFR-08 sensitive-log hits). |
| Live PostgreSQL 18 + `pgvector` IT (`V1`–`V8`) | **PASS** — **89/89** passed (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, empty `OPENAI_API_KEY`; `0` failures/errors/skips, `0` CI-regex warnings, `0` NFR-08 sensitive-log hits). |
| Security Scans | **PASS** — CI-parity Gitleaks across `475` tracked + non-ignored files (`4.09 MB`): **0 leaks**; Trivy Dockerfile scans (`backend/Dockerfile`, `frontend/Dockerfile`): **0 HIGH/CRITICAL** misconfigurations. |

### 2. 8-Dimension `SEC-STD-001` Compliance Matrix

| # | `SEC-STD-001` Dimension | Status | Evidence Summary |
| --- | --- | --- | --- |
| 1 | **AuthN / AuthZ / A1 Ordering & A2** | **PASS** | `RoutePolicy.java` untouched (zero new HTTP endpoints); SQL eligibility joins enforce live publication/clearance/enabled company and live verified synthetic opted-in profile/enabled candidate account; zero raw CV exposure (`A2`). |
| 2 | **Input / Parser / Injection Safety** | **FAIL** | Parameterized JDBC (`?::vector`, `?::uuid[]`), bounded text (`<= 32_768` code points), `AiBudgetProperties` (`[1, 4096]`), `EmbeddingProperties`, and `ModelSpace` regex pass. **Fail (`TG31-R1-H2`):** `EmbeddingVectorCodec.java:41,50` omits `Float.isFinite(floatSquares)`, admitting large finite vectors whose `float32` squared norm overflows to `+Infinity` and corrupts `pgvector` `<=>` cosine distance into `1.0` or `NaN`. |
| 3 | **LLM / Pipeline Security** | **PASS** | Sends strictly live-verified `v2` `sd.authorized_text` with fresh random opaque `UUID.randomUUID() + ":1"` operation keys and enforces exact `modelSpace` match (zero silent model substitution). |
| 4 | **Concurrency & Data Integrity** | **PASS** | Strict 3-phase design: Phase A `REPEATABLE_READ` snapshot, Phase B outside any SQL transaction (`requireOutsideTransaction()`), Phase C `READ_COMMITTED` write tx acquiring canonical `TG-005` locks (`account FOR SHARE -> profile FOR SHARE -> search_document FOR UPDATE` or `company FOR SHARE -> job FOR SHARE -> search_document FOR UPDATE`), re-verifying all live predicates + `source_revision` + `content_hash` + `authorized_text` + `projection_version` + active model/dimensions before prune-then-insert (`ON CONFLICT DO NOTHING`). `purgeIncompatibleEmbeddings()` locks `search_document` in `sd.id ASC FOR UPDATE` (deadlock-free). `V1`–`V8` untouched. |
| 5 | **Budget & Fail-Closed Guards** | **FAIL** | Safe mock defaults, single-flight `AtomicBoolean` with `finally`, immediate stop on `GATE_DENIED`, and paid halt on transport/null/DB-write failures pass. **Fail (`TG31-R1-H1`):** `EmbeddingMaterializationService.java:90` returns `Result(Outcome.INVALID_VECTOR, response.costUncertain())` without `|| paid`, allowing an infinite paid billing loop on settled unencodable vectors. |
| 6 | **Frontend Security & Accessibility** | **PASS** | Zero frontend source modifications vs `465c127`. |
| 7 | **NFR-08 Telemetry & Secret Hygiene** | **PASS** | Zero secrets; scheduler logs run inside `MDC.putCloseable(CorrelationIdFilter.ATTRIBUTE, ...)` emitting only fixed low-cardinality tokens with zero vectors, text, IDs, or throwables; `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `0` CI warnings. |
| 8 | **Code Quality & Test Integrity** | **PASS** | Pure acyclic 7-module DAG (`discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`); 100% ASCII typed `< 30`-line `TG-031/verify.py`; zero weakened assertions across `ProfilesAndAdminIT.java` (`+88/-9` strictly strengthened), `AiBudgetPropertiesTest.java`, `AiProviderIntegrationTest.java`, and `KeywordSearchPostgresIT.java`. *(Minor polish in `TG31-R1-L1`.)* |

### 3. Actionable Round 1 Findings (Required Before `REVIEW_PASS`)

#### `TG31-R1-H1` [HIGH] — Paid `INVALID_VECTOR` After Settled Provider Success Bypasses Paid Auto-Retry Halt (Infinite Budget-Drain Loop)

- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/discovery/EmbeddingMaterializationService.java:89-90` (compare with `:131-132`)
  - `backend/src/main/java/com/talentgraph/ai/discovery/EmbeddingMaterializationScheduler.java:57-62, 76-83`
- **Defect & Concrete Failure Scenario:**
  - At line 90, `if (vector.isEmpty()) return new Result(Outcome.INVALID_VECTOR, response.costUncertain());` omits `|| paid` even though `response.success()` was `true` (so in paid mode `PaidLedgerDispatch` settled real USD spend) and zero `embedding` rows were persisted.
  - Because `OpenAiHttpProvider` validates norm in `double` precision without checking `float32` squared-norm underflow/overflow, a settled HTTP `200` response (`costUncertain = false`) whose vector fails `EmbeddingVectorCodec` (or fails model-space match) causes `EmbeddingMaterializationScheduler.shouldStop(...)` to leave `paidAutoRetryHalted = false`. On every wrap of `nextBatch()`, the scheduler re-selects the same document, generates a fresh `<uuid>:1` key, and dispatches another paid call indefinitely until the `USD 20.00` ceiling is exhausted.
- **Required Fix:**
  1. Change `EmbeddingMaterializationService.java:90` to:
     `if (vector.isEmpty()) return new Result(Outcome.INVALID_VECTOR, response.costUncertain() || paid);`
     (In mock mode `paid == false`, so per-document `INVALID_VECTOR` continues the batch; in paid mode `paid == true`, it immediately trips `paidAutoRetryHalted` fail-closed.)
  2. Add a regression unit test in `EmbeddingMaterializationServiceTest` proving that when `router.isPaidDispatchConfigured() == true` and `provider.embed(...)` returns a settled `success(..., costUncertain = false)` with an unencodable vector / mismatched model space, `materialize(...)` returns `new Result(Outcome.INVALID_VECTOR, true)` and writes zero rows.

#### `TG31-R1-H2` [HIGH] — `EmbeddingVectorCodec.validNorm` Missing `Float.isFinite(floatSquares)` Allows Float32 Squared-Norm Overflow, Corrupting `pgvector` Cosine Distance (`1.0` / `NaN`)

- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/discovery/EmbeddingVectorCodec.java:35-52` (specifically `:41, 50`)
  - `backend/src/test/java/com/talentgraph/ai/discovery/EmbeddingVectorCodecTest.java:46-61`
- **Defect & Concrete Failure Scenario:**
  - For any finite `float[]` of length `<= 4096`, `double sumSquares` never exceeds `~4.74e80 << Double.MAX_VALUE`, whereas `floatSquares` overflows IEEE-754 `float32` (`Float.MAX_VALUE ≈ 3.4028235e38f`) to `Float.POSITIVE_INFINITY` — and `Float.POSITIVE_INFINITY > 0.0f` evaluates to `true`.
  - Although PostgreSQL's `CHECK (vector_norm(vec) > 0)` uses `double`, `pgvector`'s `VectorCosineSimilarity` (`<=>`, used directly by `TG-032` Semantic Search) accumulates `float similarity`, `float norma`, and `float normb` in **32-bit `float`** for SIMD auto-vectorization. A vector such as `[1e20f, 0f]`, `[Float.MAX_VALUE, 0f]`, or cumulative `[1.5e19f, 1.5e19f]` produces `norma = +Infinity`, turning `<=>` cosine distance into bogus `1.0` (against a unit vector) or **`NaN`** (against another large vector), corrupting `ORDER BY distance ASC` and keyset cursor serialization in `TG-032`.
- **Required Fix:**
  1. Require `Float.isFinite(floatSquares) && floatSquares > 0.0f` in `EmbeddingVectorCodec.validNorm`.
  2. Add unit test cases in `EmbeddingVectorCodecTest` rejecting single-component float32 square overflow (`[1e20f, 0f]`, `[Float.MAX_VALUE, 0f]`), cumulative float32 sum-of-squares overflow (`[1.5e19f, 1.5e19f]`), normal-float square underflow (`[1e-23f, 0f]`), and out-of-range `dimensions` (`0`, `4097`).

#### `TG31-R1-L1` [LOW — Non-Blocking Polish] — Minor Test Boundary Coverage Gaps

- **Locations:**
  - `backend/src/test/java/com/talentgraph/ai/discovery/EmbeddingPropertiesTest.java:1-28`
  - `backend/src/test/java/com/talentgraph/ai/discovery/EmbeddingMaterializationServiceTest.java:77-86`
  - `backend/src/test/java/com/talentgraph/ai/EmbeddingMaterializationPostgresIT.java:217-255`
- **Suggested Polish (recommended in v0.2.0):**
  1. Verify Spring Boot `@ConfigurationProperties` default binding (`true`, `5000`, `10`) and negative/zero `pollIntervalMs` (`0`, `-1`) in `EmbeddingPropertiesTest`.
  2. Assert `requireOutsideTransaction()` also on `pending(...)` and `purgeIncompatibleEmbeddings()` in `EmbeddingMaterializationServiceTest`.
  3. Add a stale `source_revision` fixture row to `EmbeddingMaterializationPostgresIT.ineligibleDocuments()`.

### 4. Verified Strengths & Existing Test Integrity

- **`ProfilesAndAdminIT.java` (`+88/-9` vs `465c127`):** Strictly strengthened — zero weakened assertions. Replaced a raw 2-dim `'mock-v1'` SQL vector fixture with real `EmbeddingMaterializationService.materialize(...)` (`1536`-dim `mock:hash-1536:v1:1536`) across opt-out and CV-deletion tests and added `profileDeletionRevokesMaterializedEmbeddingInTheRequestTransaction`.
- **Concurrency & Anti-Starvation:** Strict `TG-005` lock ordering (`account -> profile -> search_document` and `company -> job -> search_document`), prune-before-insert handling wrong-dimension PK conflicts, two-thread live PostgreSQL race proofs (opt-out, skill edit, job close, company disable), deadlock-free `purgeIncompatibleEmbeddings()` (`sd.id ASC FOR UPDATE`), and rotating keyset cursor in `EmbeddingMaterializationScheduler`.
- **Governance:** 100% ASCII typed `< 30`-line `TG-031/verify.py` using `graphlib.TopologicalSorter`, Java literal/comment stripping, and `yaml.safe_load`.

### 5. Next Action (Execution & DB Slot Returned to Codex)

1. Remediate `TG31-R1-H1`, `TG31-R1-H2`, and `TG31-R1-L1` on `feature/TG-031-embedding-generation` (keeping `V1`–`V8`, `RoutePolicy.java`, `frontend/`, frozen Phase 1 docs/archives, 7-module DAG, and `USD 0.00` mock defaults intact).
2. Re-run the full verification gate suite (`format:check`, `lint`, `typecheck`, `69/69` Vitest, `vite build`, Maven unit + live PostgreSQL 18/`pgvector` IT `V1`–`V8` with `0` CI-regex warnings and NFR-08 PASS, `TG-031/verify.py`, `verify_cr002.py`, dynamic CI latest-task cmd, `test_scheduler.py`, Docker Compose config, Trivy, CI-parity Gitleaks `0` leaks).
3. Update `docs/coordination/tasks/TG-031/IMPLEMENTATION-REPORT.md` as **`TG-031 v0.2.0 READY_FOR_REVIEW`** (with disposition table & refreshed non-Markdown SHA-256 `raw_digest` fingerprint) and return the execution/DB slot via `docs/coordination/WORKFLOW-STATUS.md` for Antigravity Round 2 **`REVIEW_PASS`**.

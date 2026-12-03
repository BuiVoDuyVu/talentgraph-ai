# TG-026 Implementation Report — AI Provider Integration (Tiered Levels 0–3, Mock Default & Fail-Closed OpenAI Adapter)

## v0.2.2 tooling and warning remediation

The owner requested a warning-free gate and approved the next task plan. The repository now pins Prettier and its Java plugin and checks changed Java and frontend source in CI. The PostgreSQL driver integration uses Flyway 11.20.3, which explicitly recognizes PostgreSQL 18. Mockito uses subclass mocks, with Byte Buddy available at JVM startup. Invalid configuration cases exercise the real Spring property binder directly and still require binding failures. The offline HTTP contract test uses a separate short-deadline client for the stalled response, preserving the original timeout assertion.

Codex verified this revision on Windows on 2026-12-03. From the backend directory, offline Maven on Java 21 passed 105 unit tests and 34 live PostgreSQL 18 tests in two sequential runs. Both exited 0 with zero errors, failures or skips and zero warning records in combined stdout/stderr. The live run used only the dedicated local test database. The first remediation run still showed dynamic attachment warnings and a cold loopback request timeout; the successful runs include the startup agent and isolated timeout fixture.

From the frontend directory, `npm run format:check`, `npm run lint`, all 60 Vitest tests and `npm run build` passed. The production build includes TypeScript type checking. CR-001 verification and the isolated scheduler regression passed. Gitleaks found zero leaks in the CI-configured working-tree scan and the staged scan. The staged whitespace check passed. Recorded external spend USD 0.00. The prior independent verdict covers v0.2.1. The v0.2.2 delta is ready for independent review.

## v0.2.1 budget alert cleanup

Antigravity issued [Round 2 REVIEW_PASS](REVIEW-REPORT.md) for this revision. Codex reran 105 unit tests, 60 frontend tests, lint/type checking, the frontend production build and the CR-001 verifier successfully. Both provider database tests passed separately. The first full live suite encountered fixture authentication and journal errors. A fresh full Maven run on the dedicated PostgreSQL 18 database passed all 34 tests. The cause of the first failure remains unconfirmed. The repository has no configured formatter command. Test logs contain runtime warnings, so a zero-warning result is unverified.

The configured budget and the provider admission gate now use the same exact decimal comparison for the thresholds declared by `BudgetAlertLevel`. The gate still uses the lower of the configured cap and the database cap. Current exposure at the cap is denied. A projection exactly at the cap still returns the 100 percent alert. This revision supersedes v0.2.0 for independent review.

## v0.2.0 submitted for independent review on 2026-12-02

Antigravity authored the provider implementation. Codex audited the backend, corrected credential validation and regression fixtures, and added the brief's static verifier. The original v0.1.0 pre-review evidence follows below. See the [backend audit and finding dispositions](CODEX-AUDIT-NOTES.md).

| Verification | Result observed by Codex |
|---|---|
| Java 21, backend, `mvn.cmd -o -B test` | 105 passed, zero failures, errors or skips. Exit 0. |
| Dedicated local PostgreSQL 18, backend, `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` | 34 passed, zero failures, errors or skips. Exit 0. Database credentials mapped privately from the local environment file. |
| `npm.cmd --prefix frontend test` and `npm.cmd --prefix frontend run build` | 60 tests across 13 files passed. TypeScript and Vite production build passed. |
| `python -B docs/change-requests/verify_cr001.py` | Passed the TG-026 verifier, immutable baselines, V7 budget/config and V2 documentation checks. |
| Gitleaks directory scan | Repository CI configuration and redaction enabled on a temporary copy of tracked and non-ignored untracked files. Zero findings. A preliminary scan outside the repository configuration reported 20 matches; the configured scan is the CI comparison. |

External spend USD 0.00. Independent Round 2 verdict pending. The release commit follows independent review and staged secret scanning.

- **Task ID:** `TG-026` (Milestone `M4.2` — AI Extraction & Usage Governance, Phase 4 `4/7`)
- **Branch:** `feature/TG-026-ai-provider-integration` (off `TG-025` `f461038`)
- **Implementation Version:** `v0.1.0` (`2026-12-02`)
- **Implementer:** Antigravity (Product Owner Option 2 Temporary Implementation Delegation during Codex weekly cooldown until `2026-12-07T00:49:00+07:00`)
- **Recorded External Spend:** `USD 0.00` (mock provider default; OpenAI HTTP adapter verified offline against local loopback `HttpServer`)

---

## 1. Delivered Components

### 1.1 Acyclic Shared Port Contracts (`com.talentgraph.ai.shared.ports`)
- `AiExecutionTier.java`: Explicit four-level ADR-015 enum (`LEVEL_0_DETERMINISTIC_RULES`, `LEVEL_1_LOCAL_TEXT_ANALYSIS`, `LEVEL_2_COST_EFFICIENT_AI`, `LEVEL_3_STRONGER_FALLBACK_AI`).
- `ExtractionProviderPort.java`: Typed `ExtractionRequest` / `ExtractionResponse` carrying mandatory `stage1Eligible` and `syntheticProvenanceVerified` flags, bounded `maxOutputTokens` (`64..2048`), `gateDenied`/`retryEligible`/`safeErrorCode`, `costUncertain`, `estimatedCostUsd`/`actualCostUsd`, and `billingRef`.
- `EmbeddingProviderPort.java`: Immutable `EmbeddingRequest` / `EmbeddingResponse` (defensive array copy) enforcing explicit `requestedModelSpace` and `expectedDimensions`.
- `AiModelRouterPort.java`: Exposes deterministic tier routing, active provider ID, active extraction model version, and active embedding model space without coupling callers to `aiusage` internals.

### 1.2 AI Usage Provider Layer (`com.talentgraph.ai.aiusage.*`)
- `config/AiProviderProperties.java` (`@ConfigurationProperties("app.ai.provider")`): Validated `apiBaseUrl` (origin-only, no credentials/query/fragment/path), `requestTimeoutMs` (`1000..25000`, default `25000`), `maxResponseBytes` (`1024..32768`, default `32768`), `maxOutputTokens` (`64..2048`, default `2048`), `level3FallbackEnabled` (default `false`), `level3Model` (`gpt-4o`), `taxFeeBufferRatio` (`0.00..0.50`, default `0.10`), and nullable exact tariff rates (all default `null` so unverified pricing fails closed).
- `provider/AiCostEstimator.java`: Exact `BigDecimal` scale-6 `RoundingMode.CEILING` cost estimator matching the TG-007 worked example (`1001 * 0.000002 + 13 * 0.000003` + `10%` buffer -> `0.002246` USD) plus conservative byte-level BPE upper bound (`utf8Bytes + 128`).
- `provider/BudgetGateSnapshotReader.java` & `provider/JdbcBudgetGateSnapshotReader.java`: Live PostgreSQL query over `project_budget` and `cost_entry` exposure (`SETTLED` actuals + `HELD`/`DISPATCHING`/`UNCERTAIN` full holds; `RELEASED` excluded), using fail-closed `ObjectProvider<JdbcTemplate>` for DB-less test slices.
- `provider/AiDispatchGate.java`: Fail-closed admission gate checking Stage 1 eligibility, synthetic provenance, input code-point bounds, exact embedding model-space & dimension parity, mode routing before paid admission, `paidDispatchEnabled`, `OPENAI_API_KEY` presence, HTTPS-only transport policy (loopback HTTP allowed strictly in `test`/`postgres-it` profiles), verified tariff rates, reconciled & enabled `project_budget`, and `HARD_STOP_100` / remaining headroom checks.
- `provider/MockExtractionProvider.java`: Deterministic zero-cost local extractor matching checked-in literal skill aliases longest-first via index-safe `regionMatches` at Unicode code-point boundaries (keeping `Spring Framework`/`Spring Boot`, `Java`/`JavaScript`, `PostgreSQL`/`SQL` distinct and preserving `C++`/`C#`), skipping `U+2588` masked spans, disambiguating quotes so every quote occurs uniquely on its `lineIndex`, and emitting closed TG-007 Provider Model Output JSON Schema `<= 32 KiB` (`mock:extract-v1`, `USD 0.000000`).
- `provider/MockEmbeddingProvider.java`: Exact TG-007 SHA-256 unsigned 32-bit big-endian token hash modulo `1536`, double-precision L2 normalization, finite non-zero verification, empty-input rejection (`mock:hash-1536:v1:1536`, `USD 0.000000`).
- `provider/OpenAiHttpProvider.java`: Hardened Java 21 `HttpClient` (`connectTimeout` & request timeout `<= 25s`, `Redirect.NEVER`, zero automatic retries, bounded response stream reads, strict `extract-1` JSON Schema with `strict: true`, zero tools, fixed system prompt separated from `[lineIndex]`-prefixed delimited untrusted user text, safe error classification, zero secret/PII leakage).
- `provider/TieredAiProviderGateway.java`: Spring `@Service` implementing all three shared ports.
- `application.yml` & `application-postgres-it.yml`: Added `app.ai.provider.*` safe defaults; disabled background polling schedulers across cached `postgres-it` Spring contexts to prevent cross-context background job stealing.

---

## 2. Verification Results (Pre-Review)

- **Maven Unit Tests (`mvn.cmd -o -B test`):** **`96/96` PASS** (`0` failures, `0` errors, `0` skipped), including `AiProviderIntegrationTest` (cost worked example, both curated synthetic PDF & DOCX fixtures, technology distinction & Unicode case safety, exact SHA-256 mock embedding formula, 13 fail-closed gate denial cases, offline loopback OpenAI HTTP contract/429/503/400/302/oversize/refusal/timeout tests).
- **Live PostgreSQL 18 Integration Tests (`postgres-it` on `talentgraph_test`):** **`34/34` PASS** (`0` failures, `0` errors, `0` skipped), including `AiDispatchGatePostgresIT` verifying real `project_budget` & `cost_entry` headroom (`BUDGET_NOT_RECONCILED`, `BUDGET_EXECUTION_GATE_DISABLED`, `BUDGET_HARD_STOP_100`, `INSUFFICIENT_BUDGET_HEADROOM`, and `ALERT_25` loopback dispatch).
- **Module Boundary Purity:** `com.talentgraph.ai.aiusage` imports ONLY `com.talentgraph.ai.shared.*`, Spring, Jackson, and JDK (`aiusage -> []` in the 7-module DAG).

After independent REVIEW_PASS, Codex traced the intermittent frontend timer warning to the AppShell test returning a health response on the session-refresh route. The guest fixture now returns HTTP 401 for refresh. The full 60-test Vitest run with Node warning traces enabled emitted zero warning records.

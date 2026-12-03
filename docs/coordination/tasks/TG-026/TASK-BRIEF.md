# TG-026 — AI Provider Integration (Tiered Levels 0–3, Mock Default & Fail-Closed OpenAI Adapter)

- **Task ID:** `TG-026` (Milestone `M4.2` — AI Extraction & Usage Governance, Phase 4 `4/7`)
- **Brief Version:** `v1.0.0` (`2026-12-02`)
- **Authority:** Standing Product Owner Roadmap Authority (`Full Autonomous Development — Final Acceptance Only`) + `CR-001` Master Project Update V2.0 (`fcd081c`) + Option 2 Temporary Implementation Delegation (Codex weekly cooldown until `2026-12-07T00:49:00+07:00`)
- **Baseline:** `TG-025 v0.2.0 ACCEPTED` (`f461038`, `25/58`, Phase 4 `3/7`, **M4.1 COMPLETE**, Flyway `V1`–`V7`, `USD 0.00` / `USD 100.00` cap)
- **Budget Ceiling:** `USD 0.00` incremental spend for this task (mock provider default; zero live external API calls; OpenAI HTTP adapter verified offline against local loopback test server).

---

## 1. Objective

Implement the modular **AI Provider Integration** layer (`FR-09`, `FR-11`, `FR-30`, `FR-31`, `TG-007`, `ADR-013`, `ADR-015`) inside the `AI Usage` module behind clean `shared.ports` interfaces:
- Four-level cost-aware execution strategy (**Levels 0–3**, `ADR-015`) with deterministic **Mock Extraction** and **Mock Embedding** providers active by default at **`USD 0.00`**.
- **Fail-closed `AiDispatchGate`** enforcing mandatory Stage 1 eligibility (`stage1Eligible = true`), synthetic provenance verification, reconciled DB execution gate (`project_budget.reconciled = TRUE AND execution_gate_enabled = TRUE`), non-empty key, explicit verified tariff rates, and `USD 100.000000` headroom before any paid call.
- **Exact `TG-007` Ceiling Micro-USD Cost Estimator** (verified against the worked example `1001 * 0.000002 + 13 * 0.000003` + `10%` buffer -> `0.002246`).
- **Hardened Java 21 `HttpClient` OpenAI Adapter** (`25s` timeout, zero automatic retries, bounded `32 KiB` response read, `strict: true` JSON Schema, zero tool calling, delimited untrusted user-data field, zero secret/PII logging).

---

## 2. Requirements & Design Contracts

1. **Shared Port Interfaces (`com.talentgraph.ai.shared.ports`):**
   - `AiExecutionTier` (`LEVEL_0_DETERMINISTIC_RULES`, `LEVEL_1_LOCAL_TEXT_ANALYSIS`, `LEVEL_2_COST_EFFICIENT_AI`, `LEVEL_3_STRONGER_FALLBACK_AI`).
   - `ExtractionProviderPort`, `EmbeddingProviderPort`, `AiModelRouterPort` — zero circular dependencies between feature modules (`aiusage` imports only `shared.*`).
2. **Configuration & Cost Estimator (`com.talentgraph.ai.aiusage.config`, `com.talentgraph.ai.aiusage.provider`):**
   - `AiProviderProperties` (`app.ai.provider.*`): validated `apiBaseUrl`, `requestTimeoutMs` (`1000..25000`, default `25000`), `maxResponseBytes` (`1024..32768`, default `32768`), `maxOutputTokens` (`64..2048`, default `2048`), `level3FallbackEnabled` (default `false`), `level3Model` (`gpt-4o`), `taxFeeBufferRatio` (`0.00..0.50`, default `0.10`), nullable exact tariff rates (`extractionInputRateUsd`, `extractionOutputRateUsd`, `embeddingInputRateUsd` — `null` by default so unverified tariffs fail closed!).
   - `AiCostEstimator`: exact `BigDecimal` ceiling to 6 decimal places (`RoundingMode.CEILING`), refusing missing/negative rates or invalid token bounds.
3. **Fail-Closed `AiDispatchGate` & `AiModelRouter`:**
   - Rejects any extraction request where `!stage1Eligible` (`STAGE1_NOT_ELIGIBLE`) or `!syntheticProvenanceVerified` (`SYNTHETIC_PROVENANCE_UNVERIFIED`) BEFORE touching any provider (including mock!).
   - In `mock` mode: dispatches locally at `USD 0.000000` with zero network I/O and separate model space (`mock:extract-v1` / `mock:hash-1536:v1:1536`).
   - In `openai` mode: fails closed (`gateDenied = true`, `retryEligible = false`, `PAID_GATE_DENIED`) unless `paidDispatchEnabled == true`, `OPENAI_API_KEY` non-blank, `project_budget` reconciled & execution-gate enabled, positive remaining headroom (`alertLevel != HARD_STOP_100`), and verified tariff rates exist.
   - Level 3 escalation stays disabled by default (`level3FallbackEnabled = false`) and never silently replaces a requested embedding vector space.
4. **Deterministic Local Mock Providers (`TG-007` exact algorithms):**
   - `MockExtractionProvider`: scans LF-delimited redacted window lines (skipping lines containing `█` mask characters), extracts checked-in professional skill aliases at exact Unicode code-point boundaries (keeping `Spring Boot` vs `Spring Framework`, `Java` vs `JavaScript`, `PostgreSQL` vs `SQL` distinct) plus literal `Experience:` / `Projects:` / `Education:` / `Certificates:` / `Languages:` excerpts with exact `lineIndex`, emitting strict **Provider Model Output JSON Schema** (`suggestions`, `unknownFields`) `<= 32 KiB`, `USD 0.000000`.
   - `MockEmbeddingProvider`: exact `TG-007` SHA-256 unsigned 32-bit big-endian token hashing modulo `dimensions` (`1536`), double-precision L2 normalization, finite non-zero norm verification; empty/whitespace-only input fails cleanly with no vector.
5. **Hardened OpenAI HTTP Adapter (`OpenAiHttpProvider`):**
   - Java 21 `HttpClient`, `25s` request & connect timeout, zero automatic retries, HTTPS-only URL guard (loopback HTTP permitted strictly in `test` / `postgres-it` profiles for local stub server testing), bounded `32 KiB` stream reader, strict `extract-1` JSON Schema (`strict: true`), fixed system prompt separated from delimited untrusted user data, zero tool definitions, safe error classification (`429`/`5xx`/timeout -> `retryEligible = true`; `4xx`/oversized -> `retryEligible = false`), zero credential/content leakage in errors or logs.

---

## 3. Out of Scope (Deferred to Scheduled Tasks)

- Full Stage 2 server-side JSON validator, verbatim quote-to-code-point offset resolver, `GET /resumes/{resumeId}/extraction`, wiring `Stage2ExtractionHook`, and `C4` Evidence Inspector UI (`TG-027`).
- Versioned skill taxonomy asset & normalization (`TG-028`).
- Atomic `project_budget -> budget_envelope -> cost_entry` transactional holds/settlement ledger & `GET /admin/ai-usage*` / `A4` UI + Live Phase 4 Demo #3 (`TG-029`).

---

## 4. Verification & Acceptance Criteria

- Comprehensive unit tests (`AiProviderIntegrationTest`) covering:
  - `AiCostEstimator` exact `TG-007` worked example (`0.002246` USD) & missing/negative tariff rejection.
  - `MockExtractionProvider` on BOTH curated synthetic fixtures (`backend-intern.pdf` & `fullstack-intern.docx`), verifying strict schema structure, exact verbatim quotes on their `lineIndex`, masked-line skipping, zero `Spring Framework`->`Spring Boot` / `Java`->`JavaScript` confusion, and `unknownFields` completeness.
  - `MockEmbeddingProvider` exact `TG-007` SHA-256 bucket formula, determinism, finite L2 norm `≈ 1.0`, `1536` dimensions, and empty-input rejection.
  - `AiDispatchGate` fail-closed denials: `!stage1Eligible`, `!syntheticProvenanceVerified`, `paidDispatchEnabled=false`, missing `OPENAI_API_KEY`, unreconciled DB gate, `HARD_STOP_100` cap reached, missing tariff rates, and Level 3 disabled default.
  - `OpenAiHttpProvider` offline loopback `HttpServer` contract tests (`USD 0.00`): valid strict-schema extraction & embedding responses, `429`/`503` transient classification, `400` permanent classification, oversized `> 32 KiB` rejection, `timeout` classification, non-HTTPS remote URL rejection, and zero secret echo in errors.
- Live PostgreSQL 18 integration test (`AiDispatchGatePostgresIT`, `@Tag("postgres-it")`) verifying `AiDispatchGate` reads real `project_budget` & `cost_entry` headroom on PostgreSQL 18 (`reconciled=false` fails closed; `reconciled=true, execution_gate_enabled=true` with `100.000000` held/settled hits `HARD_STOP_100` fail-closed; valid headroom + local loopback stub succeeds without mutating production config).
- All Maven unit (`>= 78`), live PostgreSQL 18 IT (`>= 32`), Vitest (`60/60`), `TG-026/verify.py`, acyclic 7-module DAG, and Gitleaks (`0` leaks) PASS + independent adversarial `research` review `REVIEW_PASS`.

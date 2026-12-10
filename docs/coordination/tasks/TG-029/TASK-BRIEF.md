# TG-029 — Atomic USD 20.00 AI Usage Ledger, Budget Telemetry APIs, A4 Admin UI & Live Phase 4 Demo #3

- **Task ID:** `TG-029` (Milestone `M4.2` — AI Extraction & Usage Governance, **Phase 4 `7/7` Capstone**)
- **Brief Version:** `v1.0.0` (`2026-12-10`)
- **Author:** Antigravity (Technical Lead, Solution Architect & Independent Reviewer)
- **Execution Lead:** Codex (Senior Software Engineer — Backend Ledger, Admin APIs, Frontend `A4` UI, Unit & Live PostgreSQL 18 ITs, `TG-029/verify.py`, Official Records & Git) with Antigravity Independent `SEC-STD-001` Adversarial Review & Live Phase 4 Demo #3
- **Authority:** Standing Product Owner Roadmap Authority (`Full Autonomous Development — Final Acceptance Only`) + `CR-002` (`V2.1.0`, `e8c54f9`) + [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) + `AGENTS.md`
- **Predecessor:** `TG-028 v0.2.0 ACCEPTED` at `61b0f6037cc05f4f263b3e61119eef8ba4ed567d` (`28/58` accepted roadmap tasks; Phase 4 `6/7`, `M4.2` `3/4`; `V1`–`V8` applied; `USD 20.00` ceiling active)
- **Branch:** `feature/TG-029-ai-usage-tracking` (branched from `61b0f60`)
- **Budget Ceiling:** `USD 0.00` incremental external spend (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, zero live external API calls; paid-path ledger tests use local loopback stubs only under `test` / `postgres-it` profiles).

---

## 1. Objective

Complete **Phase 4 (Resume Processing & AI, `7/7`, Milestone `M4.2` COMPLETE)** by delivering the **Atomic Transactional `USD 20.00` AI Usage Ledger, Read-Only Admin Telemetry APIs, and Figma `v0.2.0` `A4` AI Usage & Budget Monitor UI** (`FR-17`, `FR-19`, `FR-30`, `FR-31`, `AC-19a`–`AC-19d`, `NFR-04`, `NFR-08`, `TG-005`, `TG-006`, `TG-007`, `TG-008`, `TG-010`, `ADR-013`, `ADR-017`, `CR-002`, `SEC-STD-001`):

1. Implement the transactional `cost_entry` hold, dispatch, settlement, release, uncertainty, non-AI import, and overage-freeze ledger inside **`aiusage`** under canonical `TG-005` lock ordering (`project_budget -> budget_envelope -> cost_entry`), enforcing the **`USD 20.000000`** lifetime ceiling and envelope ceilings without ever holding a DB transaction across network I/O.
2. Wire `TieredAiProviderGateway`'s gated OpenAI path through the transactional ledger while keeping default `mock` mode strictly zero-spend (`USD 0.000000`, zero paid holds).
3. Expose read-only **`GET /api/v1/admin/ai-usage`** and **`GET /api/v1/admin/ai-usage/entries`** (`Guard.Admin`, `Cache-Control: no-store`, zero budget-write/paid-execution HTTP endpoints) preserving the strict acyclic 7-module DAG (`aiusage -> [shared]` ONLY).
4. Build the Figma `v0.2.0` **`A4` AI Usage & `USD 20.00` Budget Monitor** panel (`frontend/src/features/admin/AdminAiUsagePanel.tsx`) inside `AdminModerationWorkspace.tsx`, displaying exact `JetBrains Mono` micro-USD telemetry, `25/50/75/90/100%` alert tier badge, envelopes, Stage 1 avoided AI calls, average cost per screened resume, and paginated redacted cost entries.
5. Prepare the full stack cleanly for **Live Phase 4 Intermediate Technical Demo #3** (executed independently by Antigravity on disposable Docker Compose `tg029demo` with real `browser` QA + `BROWSER_HOST_FACTS` before `TG-029` acceptance commit).

---

## 2. Backend Requirements & Architecture Contracts

### 2.1 Module Boundary & Shared Port (`TG-004` / `TG-026/verify.py`)
- **Strict DAG rule:** `aiusage` MUST depend **ONLY on `shared`** (`edges["aiusage"] - {"shared"} == set()`). It MUST NOT import `identity`, `administration`, `resumes`, `profiles`, `recruitment`, or `discovery`.
- Add a clean read-only SPI **`AiUsageAdminPort`** in `com.talentgraph.ai.shared.ports`:
  - Implemented inside `com.talentgraph.ai.aiusage` (owning all reads/writes of `project_budget`, `budget_envelope`, and `cost_entry`).
  - Consumed by `AdministrationService` / `AdministrationController` (`com.talentgraph.ai.administration`), which ALREADY holds `ScreeningAdminPort` and enforces `Guard.Admin` on `RoutePolicy.java:106-107` (`/admin/ai-usage` and `/admin/ai-usage/entries`).
  - `AdministrationService` composes `AiUsageAdminPort`'s authoritative `USD 20.00` budget snapshot with `ScreeningAdminPort.getScreeningSummary()` to populate `stage1AvoidedAiCalls` and `averageCostPerScreenedResumeUsd` without creating any circular dependency.

### 2.2 Atomic Transactional `USD 20.00` AI Usage Ledger (`com.talentgraph.ai.aiusage.ledger`)
Use existing immutable `V5` + `V8` schema (`project_budget`, `budget_envelope`, `cost_entry`, unique partial index `cost_confirmed_bill (provider, billing_ref)`). **ZERO Flyway migrations required (`V1`–`V8` remain untouched and byte-identical to `61b0f60`).**

1. **Canonical Lock Order (`TG-005`, `TG-007` L381, `CR-002` §2.3):**
   - Every ledger write transaction MUST lock in exact ascending order:
     1. `SELECT ... FROM project_budget WHERE id = 1 FOR UPDATE`
     2. `SELECT ... FROM budget_envelope WHERE project_id = 1 AND id = ? FOR UPDATE` (whenever `envelopeId != null`)
     3. `SELECT ... FROM cost_entry WHERE operation_key = ? FOR UPDATE` (when mutating or deduplicating an entry)
   - **Never hold a DB lock or transaction across outbound HTTP I/O!**
2. **Fail-Closed Pre-Dispatch Hold (`reserveHeld` → `markDispatching`):**
   - Validate inputs fail-closed:
     - `operationKey`: strict opaque non-blank format (`<uuid>:<positive_int>`, matching `TG-007` L381 — never raw job ID, document ID, hash, or model identifier).
     - `kind` ∈ `{"AI_EXTRACTION", "AI_EMBEDDING"}` for AI holds (`"NON_AI_IMPORT"` for non-AI import settlements).
     - `reservedMaxUsd`: positive `BigDecimal` (`> 0`, `scale <= 6`, `<= 20.000000`).
     - `provider`: bounded safe identifier (`"openai"` for paid path).
     - If `envelopeId != null`, require the matching `budget_envelope (project_id = 1, id = ?)` row to exist.
   - Check duplicate `operation_key` under lock FIRST: if ANY `cost_entry` already exists for `operation_key` (in ANY state: `HELD`, `DISPATCHING`, `UNCERTAIN`, `SETTLED`, `RELEASED`), **refuse duplicate admission** (`DUPLICATE_OPERATION_KEY`, returning existing state without inserting a duplicate row or authorizing a second outbound call — a lost/ambiguous hold NEVER funds a replacement retry automatically per `TG-007` L381!).
   - Verify under lock: `reconciled == true`, `execution_gate_enabled == true`, valid DB `cap_usd` (`> 0`, `scale <= 6`, `<= 20.000000`), and `effectiveCap = min(budgetProps.lifetimeCapUsd(), dbCapUsd)`.
   - Compute exact project exposure across ALL `cost_entry` rows (`project_id = 1`) via exact SQL `BigDecimal` aggregation:
     `COALESCE(SUM(CASE WHEN state = 'SETTLED' THEN COALESCE(actual_settled, reserved_max) WHEN state = 'RELEASED' THEN 0 ELSE reserved_max END), 0)`
     (so `HELD`, `DISPATCHING`, and `UNCERTAIN` count at full `reserved_max`; `NON_AI_IMPORT` rows count against the exact same `USD 20.00` ceiling!).
   - Compute `projectHeadroom = max(0, effectiveCap - projectExposure)`. If `envelopeId != null`, compute envelope exposure on `(project_id = 1, envelope_id = ?)` and `availableHeadroom = min(projectHeadroom, max(0, authorized_ceiling - envelopeExposure))`; else `availableHeadroom = projectHeadroom`.
   - Refuse fail-closed if `projectExposure >= effectiveCap` (`BUDGET_HARD_STOP_100`) or `reservedMaxUsd > availableHeadroom` (`INSUFFICIENT_BUDGET_HEADROOM`).
   - Persist `cost_entry` in state `HELD` (`reserved_max`, redacted `model_usage_json` with `modelVersion` only), then transition `HELD -> DISPATCHING` **committed before any provider HTTP call starts** (both methods exposed cleanly on the ledger service so unit/IT tests verify both `HELD` and `HELD -> DISPATCHING`, and `TieredAiProviderGateway` commits both before calling `OpenAiHttpProvider`).
   - Log redacted budget milestone (`ALERT_25`/`50`/`75`/`90`) via SLF4J with `operationKey` and `alertLevel` only (zero API keys, zero raw text).
3. **Post-HTTP Finalization & Reconciliation (`settle`, `release`, `markUncertain`, `reconcile*`, `recordNonAiImport`):**
   - **Verified settlement (`DISPATCHING` or `UNCERTAIN` → `SETTLED`):** Record real `actual_settled` (`>= 0`, `scale <= 6`), redacted `model_usage_json` (`modelVersion`, `inputTokens`, `outputTokens`), and optional `billing_ref` (handling duplicate `(provider, billing_ref)` cleanly without double-settling).
   - **Overage / Cap-Reached Automatic Gate Freeze (`TG-006` L170, `TG-007` L381):** Always record the real `actual_settled` even if it exceeds `reserved_max` or pushes total exposure `>= effectiveCap` (or exceeds envelope ceiling), AND if `actual_settled > reserved_max` OR post-settlement project exposure `>= effectiveCap` (or envelope exposure `> authorized_ceiling`), **atomically set `project_budget.execution_gate_enabled = FALSE`** in the same transaction and emit a redacted operational log!
   - **Confirmed zero-exposure release (`HELD` or `DISPATCHING` → `RELEASED`):** Allowed ONLY when the provider call is proven to carry zero future billing exposure (e.g., pre-send validation abort, HTTP `400`/`401`/`403`/`429`, or blocked `3xx` redirect where `costUncertain == false`). Keep `actual_settled = NULL`.
   - **Uncertain outcome retention (`DISPATCHING` → `UNCERTAIN`):** Mandatory on timeout, connection drop after send, HTTP `5xx`, malformed/truncated `2xx`, missing usage tokens, or unexpected runtime exception during HTTP I/O (`costUncertain == true`). Retains full `reserved_max` hold until explicit reconciliation (`reconcileSettled` or `reconcileReleased`)!
   - **Non-AI import (`recordNonAiImport`):** Under canonical lock order, inserts `kind = 'NON_AI_IMPORT'`, `state = 'SETTLED'`, `reserved_max = actualUsd`, `actual_settled = actualUsd` (deduplicated by `operation_key` and `(provider, billing_ref)`), counting toward the `USD 20.00` ceiling and auto-freezing `execution_gate_enabled = FALSE` if total exposure reaches or exceeds `effectiveCap`.
   - **Terminal immutability:** Once `SETTLED` or `RELEASED`, reject any further state transition (`IllegalStateException` / fail-closed).
4. **Gateway Integration (`TieredAiProviderGateway`):**
   - **Mock route (`DispatchRoute.MOCK`):** Zero DB holds, zero `cost_entry` writes, `USD 0.000000` spend.
   - **Paid route (`DispatchRoute.OPENAI`):** After `AiDispatchGate` passes pre-checks, call the transactional ledger (`reserveHeld` → `markDispatching` committed BEFORE HTTP) → invoke `OpenAiHttpProvider` outside any DB transaction → finalize in a separate short DB transaction (`settle` if `!costUncertain && actualCostUsd != null`, `release` if `!costUncertain && !success`, else `markUncertain` — including inside a `catch (RuntimeException)` fallback so a crash after dispatch NEVER leaks a stuck `DISPATCHING` row or drops a hold!). If ledger admission denies (`BUDGET_HARD_STOP_100`, `INSUFFICIENT_BUDGET_HEADROOM`, `DUPLICATE_OPERATION_KEY`, `BUDGET_GATE_UNAVAILABLE`), return `gateDenied` immediately with **ZERO outbound HTTP calls**!
   - Preserve `TieredAiProviderGateway.createIsolated(...)` cleanly (accepting optional/explicit ledger wiring) so zero existing `TG-026` tests are weakened.

### 2.3 Read-Only Admin Endpoints (`TG-006` L131–137, L170 + `API-CONTRACT-V2-ADDENDUM.md` §1.2)
Both routes are already registered under `Guard.Admin` in `RoutePolicy.java:106-107` (`401` unauthenticated, `403 ROLE_DENIED` for `CANDIDATE`/`RECRUITER`). **Expose ZERO budget-write or paid-execution HTTP endpoints!**

1. **`GET /api/v1/admin/ai-usage`:**
   - Reject any query parameters (`requireOnlyQueryParams(request, Set.of())` -> `422 INVALID_VALUE`).
   - Return `200 OK` with `Cache-Control: no-store` and exact JSON fields:
     - `projectCapUsd`: `Usd` (6-decimal string, e.g., `"20.000000"` — `effectiveCap = min(configCap, dbCap)` formatted with 6 decimal places)
     - `settledUsd`: `Usd` (6-decimal string)
     - `outstandingHoldsUsd`: `Usd` (6-decimal string: sum of `reserved_max` for `HELD`, `DISPATCHING`, `UNCERTAIN`)
     - `remainingAllowanceUsd`: `Usd` (6-decimal string: `max(0.000000, projectCapUsd - settledUsd - outstandingHoldsUsd)`)
     - `executionGateEnabled`: `boolean`
     - `reconciled`: `boolean`
     - `providerMode`: `"mock" | "openai"`
     - `paidDispatchEnabled`: `boolean`
     - `utilizationPercent`: string with 2 decimal places (`"0.00"`..`"100.00"`, `min(100.00, (settled + holds) * 100 / projectCapUsd)` rounded `HALF_UP`, `"0.00"` when zero exposure)
     - `alertLevel`: `"NONE" | "ALERT_25" | "ALERT_50" | "ALERT_75" | "ALERT_90" | "HARD_STOP_100"` (via `BudgetAlertLevel.forExposure(settled + holds, effectiveCap)`)
     - `hardStopActive`: `boolean` (`true` when `settled + holds >= effectiveCap` OR `!reconciled`)
     - `averageCostPerScreenedResumeUsd`: `Usd` (6-decimal string: `"0.000000"` when `screenedCount == 0`, else `settledUsd / screenedCount` rounded `HALF_UP` to 6 decimals, where `screenedCount` = sum of all non-`PENDING_SCREENING` counts in `ScreeningSummary.countsByStatus()`)
     - `stage1AvoidedAiCalls`: nonnegative `int` (`ScreeningSummary.stage1BlockedOrReusedCount()`)
     - `envelopes`: ordered by `purpose ASC, id ASC`, each:
       `{ envelopeId, purpose, ceilingUsd, settledUsd, outstandingHoldsUsd, remainingAllowanceUsd }` (`remainingAllowanceUsd = max(0.000000, ceilingUsd - settledUsd - outstandingHoldsUsd)`).
2. **`GET /api/v1/admin/ai-usage/entries`:**
   - Accept only `cursor` and `limit` (`1..100`, default `20`; reject unknown params or invalid cursor/limit with `422 INVALID_VALUE`).
   - Bind HMAC-signed `KeysetCursor` to `(principal.accountId(), "admin-ai-usage-entries")`!
   - Order deterministically by **`created_at DESC, operation_key ASC`** (`TG-006` L170).
   - Return `200 OK` with `Cache-Control: no-store` and `Page<CostEntry>` where each `CostEntry` contains ONLY:
     `{ kind, envelopeId, occurredAt, operationKey, state, provider, modelVersion, inputTokens, outputTokens, reservedMaxUsd, actualSettledUsd }`.
   - **Never expose** `billing_ref`, `approval_ref`, raw `model_usage_json`, API keys, candidate identifiers, or file paths!

---

## 3. Frontend Requirements — `A4` AI Usage & `USD 20.00` Budget Monitor

- Create `frontend/src/features/admin/AdminAiUsagePanel.tsx`, mount it inside `AdminModerationWorkspace.tsx`, and add strongly-typed API contracts in `frontend/src/lib/api/types.ts` (zero `any`):
  - **Mode & Alert Header Strip:** Clearly badge `MOCK MODE (USD 0.00)` when `providerMode === "mock"` / `!paidDispatchEnabled`, display `alertLevel` badge (`NONE`, `ALERT_25`, `ALERT_50`, `ALERT_75`, `ALERT_90`, `HARD_STOP_100`), `Execution gate` (`Disabled` / `Enabled`), `Reconciled` (`No` / `Yes`), and `Hard stop` warning banner whenever `hardStopActive` is `true` while paid mode is configured (or an informative mock-default note when in mock mode).
  - **KPI Summary Cards (exact micro-USD values rendered in `font-mono` / `JetBrains Mono`):**
    - `Lifetime Cap` (`USD 20.000000` + `utilizationPercent%`)
    - `Settled Spend` (`USD ...`)
    - `Outstanding Holds` (`USD ...`)
    - `Remaining Allowance` (`USD ...`)
    - `Avg Cost / Screened CV` (`USD ...`)
    - `Stage 1 Avoided AI Calls` (integer)
  - **Non-Binding Envelopes List:** Display `envelopes[]` returned by server (`purpose`, `ceilingUsd`, `settledUsd`, `outstandingHoldsUsd`, `remainingAllowanceUsd`) with clear empty-state copy explaining `CR-002` `USD 20.00` non-binding envelope discipline (`6 / 4 / 2 / 2 / 1 / 5 USD` reference; envelopes never grant spend authorization).
  - **Paginated Redacted Cost Entries Table (`GET /api/v1/admin/ai-usage/entries`):** Show `Occurred`, `Operation Key` (`font-mono`), `Kind`, `State` (`StatusBadge`), `Provider / Model`, `Tokens`, `Reserved Max` (`font-mono`), `Actual Settled` (`font-mono`), with `Refresh`, `Next page`, `Back to first page`, `seqRef` race guards, isolated loading/error/empty states, and `correlationId` callback to `TechnicalDetailsDrawer`.
  - **Strictly read-only:** ZERO budget-edit, envelope-edit, or paid-execution trigger buttons.
  - **Figma `v0.2.0` & WCAG 2.2 AA:** Solid contrast-tested surfaces, visible `:focus-visible`, responsive desktop `1440×960` and mobile `390×844` (`0` horizontal overflow), zero browser-storage token access.
- Add comprehensive Vitest tests (e.g., `frontend/src/features/admin/AdminAiUsagePanel.test.tsx`) covering mock `USD 0.00` rendering, populated envelopes + `ALERT_75` / `HARD_STOP_100` badges, paginated cost entries (`Next page` / `Back to first page`), error retry recovery + `correlationId`, and zero write controls.

---

## 4. Governance, Immutability & Out of Scope

- **Immutability:** Zero edits to `V1`–`V8` (`git diff --quiet 61b0f60 -- backend/src/main/resources/db/migration`), 6 frozen Phase 1 SHA-256 docs, or 4 Phase 1 archive artifacts.
- **Verifier (`docs/coordination/tasks/TG-029/verify.py`):**
  - Complete Python type hints, `< 30`-line functions, 100% ASCII source & output.
  - Chain `python -I -B docs/coordination/tasks/TG-028/verify.py` (which chains `verify_cr002.py` → `TG-027`..`TG-025` without recursion!).
  - Verify `V1`–`V8` byte-identical vs `61b0f60`, required `TG-029` backend (`AiUsageAdminPort`, transactional ledger classes) and frontend (`AdminAiUsagePanel.tsx`) files exist, `aiusage` depends ONLY on `shared`, and zero budget-write/paid-execution HTTP routes exist in `RoutePolicy.java` or `AdministrationController.java`.
- **Out of Scope:** Keyword/semantic/hybrid search & `pgvector` embeddings (`TG-030`–`TG-036`), synthetic 10k dataset & evaluation (`TG-037`–`TG-043`), RabbitMQ/Redis/Prometheus (`TG-044`–`TG-051`), live paid OpenAI calls (`USD 0.00` enforced).

---

## 5. Verification, Live Demo #3 & Acceptance Criteria

1. **Backend Unit Tests:**
   - Micro-USD ceiling math (`AC-19a`), exact alert boundaries (`5 / 10 / 15 / 18 / 20` USD), `utilizationPercent` formatting, `averageCostPerScreenedResumeUsd` (zero and nonzero), `operationKey` validation, terminal state transition guards, and gateway failure-classification mapping (`SETTLED` vs `RELEASED` vs `UNCERTAIN`).
2. **Live PostgreSQL 18 Integration Tests (`@Tag("postgres-it")`):**
   - **Atomic 2-thread concurrent hold race (`AC-19b`):** Two concurrent threads compete to reserve against `USD 20.00` project cap AND against a tighter `budget_envelope` ceiling (`project_budget -> budget_envelope -> cost_entry` lock order); exactly one succeeds (`HELD -> DISPATCHING`) and the second fails closed (`INSUFFICIENT_BUDGET_HEADROOM`), with total exposure never exceeding the tighter ceiling.
   - **Full paid loopback HTTP lifecycle (`AC-19b`, `AC-19c`, `AC-19d`):**
     - Success with usage tokens → `HELD -> DISPATCHING -> SETTLED` with exact `actual_settled`, redacted `model_usage_json`, and `billing_ref`.
     - Timeout / HTTP `500` / malformed `200` / missing usage → `HELD -> DISPATCHING -> UNCERTAIN` retaining full `reserved_max` hold; subsequent attempt with remaining headroom cannot spend the held funds; explicit `reconcileSettled` / `reconcileReleased` transitions cleanly once.
     - Confirmed zero-exposure HTTP `429` / `401` → `HELD -> DISPATCHING -> RELEASED` freeing headroom cleanly.
     - Duplicate `operation_key` replay → rejected (`DUPLICATE_OPERATION_KEY`) with `0` HTTP hits and `1` row in `cost_entry`.
     - Overage (`actual_settled > reserved_max` or exposure `>= 20.000000`) and `NON_AI_IMPORT` reaching `20.000000` → real cost recorded AND `project_budget.execution_gate_enabled` atomically set to `FALSE` (blocking subsequent dispatch with `0` HTTP hits).
   - **Admin API RBAC, Pagination & Privacy (`GET /api/v1/admin/ai-usage` & `/entries`):**
     - `401` unauthenticated, `403 ROLE_DENIED` for `CANDIDATE` and `RECRUITER`, `422 INVALID_VALUE` on unknown query params or foreign-account cursor.
     - `200 OK` with `Cache-Control: no-store`, exact 6-decimal `Usd` strings, `envelopes[]` ordered `purpose ASC, id ASC`, `entries` ordered `occurredAt DESC, operationKey ASC` across keyset pages, `stage1AvoidedAiCalls` & `averageCostPerScreenedResumeUsd` accurate, and zero leakage of `billing_ref`, `approval_ref`, API keys, or candidate PII.
3. **Frontend Gates:** `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test` (all Vitest suites incl. `AdminAiUsagePanel`), and `npm.cmd run build` PASS.
4. **Full Governance & Security Gates (`USD 0.00`):**
   - `mvn.cmd -o -B test` and `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` (`V1`–`V8`, explicit `AI_LIFETIME_CAP_USD=20.000000`, `0` CI-regex warnings, NFR-08 PASS).
   - `python -I -B docs/coordination/tasks/TG-029/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, dynamic CI latest-task command (auto-selecting `TG-029/verify.py`), `python -B scripts/automation/test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`, Trivy Dockerfile check (`0` HIGH/CRITICAL), and CI-parity Gitleaks (`0` leaks).
   - Hand off **`TG-029 v0.1.0 READY_FOR_REVIEW`** via `docs/coordination/tasks/TG-029/IMPLEMENTATION-REPORT.md` (with exact non-Markdown SHA-256 source fingerprint) and `docs/coordination/WORKFLOW-STATUS.md`.
5. **Independent Review + Live Phase 4 Intermediate Technical Demo #3 (Antigravity):**
   - After Codex submits `TG-029 READY_FOR_REVIEW`, Antigravity performs independent `SEC-STD-001` adversarial review AND runs **Live Phase 4 Demo #3** on disposable Docker Compose (`tg029demo`, mock AI `USD 0.00`) using a real browser (`BROWSER_HOST_FACTS` verified across Desktop `1440×960` & Mobile `390×844`: Candidate synthetic CV upload → Stage 1 `VALID` & Stage 2 `mvp-1` extraction → `C4` Evidence Inspector canonical acceptance → Admin `A2` Screening + `A4` AI Usage & `USD 20.000000` Budget Monitor → clean teardown), publishing `docs/coordination/tasks/TG-029/DEMO-3-EVIDENCE.md` and `REVIEW-REPORT.md` (`REVIEW_PASS`) before Codex commits **`TG-029 v0.2.0 ACCEPTED` (`29/58`, Phase 4 `7/7 COMPLETE`)**.

# TG-029 Independent SEC-STD-001 & Atomic Ledger Review Report (Round 2 — `REVIEW_PASS` + Demo #3 VERIFIED)

- **Task ID:** `TG-029` (Milestone `M4.2` — Atomic `USD 20.00` AI Usage Ledger, Budget Telemetry, `A4` Admin UI & Live Phase 4 Demo #3, **Phase 4 `7/7` Capstone**)
- **Branch / Parent:** `feature/TG-029-ai-usage-tracking` vs `61b0f6037cc05f4f263b3e61119eef8ba4ed567d` (`TG-028 v0.2.0 ACCEPTED`, `28/58`)
- **Latest Reviewed Submission:** **`v0.2.0`** ([IMPLEMENTATION-REPORT.md](IMPLEMENTATION-REPORT.md) 30-file non-Markdown SHA-256 fingerprint `aacabe4a6ee24c161bf44998f762f5e83c2189f82c3b942da8254f50e8c9348d` — exact match verified)
- **Reviewer:** Antigravity Independent Read-Only Adversarial Reviewer (`f20f65bb-04b3-432e-bfff-0323d89beb82`) + Antigravity Technical Lead Live Gate Verification & Live Demo #3 QA (`b528d279-bd3d-4939-85d5-da510a9dafbc`)
- **Round 2 Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`5/5` Round 1 findings verified `CLOSED`**; **`8/8` `SEC-STD-001` dimensions PASS**; `0` regressions; `0` weakened assertions; `0` baseline mutations) + **Live Phase 4 Demo #3 `EXECUTED_AND_VERIFIED`** ([DEMO-3-EVIDENCE.md](DEMO-3-EVIDENCE.md))
- **Date:** `2026-12-10` / `2026-12-11`
- **External Spend:** `USD 0.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`)

---

## 1. Round 2 Independent Verification Gates Observed on Submitted `v0.2.0` (`aacabe4a6ee2`)

| Gate | Observed Result |
|---|---|
| 30-file non-Markdown SHA-256 fingerprint reproduction + `V1`–`V8` immutability | **PASS** — exact match `aacabe4a6ee24c161bf44998f762f5e83c2189f82c3b942da8254f50e8c9348d`; `V1`–`V8` byte-identical to `61b0f60`; all 5 frontend `A4` files untouched vs Round 1 PASS. |
| `TG-029/verify.py`, `verify_cr002.py`, dynamic CI latest-task command, `test_scheduler.py` | **PASS** — dynamic CI auto-selected `TG-029/verify.py` (100% ASCII, full Python typing, max 21 lines/function); `6/6` frozen Phase 1 SHA-256 baselines, `4/4` archive SHA-256 digests, `778` local links/anchors, `0` credential hits, acyclic 7-module DAG (`aiusage -> [shared]` ONLY), scheduler clean. |
| `docker compose --env-file .env.docker.example config --quiet` | **PASS**. |
| Frontend `format:check`, `lint`, `typecheck`, `vitest`, `vite build` | **PASS** — `15/15` test files (`69/69` tests), Vite production build clean. |
| Backend unit tests (`mvn.cmd -o -B test`, `AI_LIFETIME_CAP_USD=20.000000`) | **PASS** — `315/315` tests (`+17` new tests), `0` failures/errors/skips, `0` CI-regex warnings, NFR-08 sensitive-log check PASS (`correlationId=` present, `0` secret tokens). |
| Live PostgreSQL 18 IT (`-Dgroups=postgres-it`, `V1`–`V8` validated) | **PASS** — `65/65` tests (`+7` new live ITs), `0` failures/errors/skips, `0` CI-regex warnings, NFR-08 sensitive-log check PASS. |
| CI-parity Gitleaks (`dir . --config .gitleaks.toml` on review package) | **PASS** — `0` leaks (`3.74 MB` scanned). |
| Test assertion integrity audit | **CLEAN** — `0` weakened assertions (`AiDispatchGatePostgresIT` `27 -> 76`; `AiProviderIntegrationTest` `162 -> 171`). |
| Live Phase 4 Intermediate Technical Demo #3 (`tg029demo`) | **EXECUTED_AND_VERIFIED** — disposable Compose `3/3` healthy, real browser verified via `BROWSER_HOST_FACTS` (`http://localhost:5173`, `blocked_origins: none`, Desktop `1440×960` & Mobile `390×844` screenshots inspected), clean teardown (`0` leftover containers/volumes/networks/temp env). See [DEMO-3-EVIDENCE.md](DEMO-3-EVIDENCE.md). |

---

## 2. Round 1 Finding Disposition Table (`5/5 CLOSED`)

| ID | Severity | Disposition | Round 2 Verification Evidence |
|---|---|---|---|
| `TG29-R1-H1` | `HIGH` | **CLOSED** | `AiUsageLedger.markUncertainAndFreeze(key)` (`:238-249`) locks in exact canonical order (`project_budget -> budget_envelope -> cost_entry`), transitions `DISPATCHING -> UNCERTAIN` when allowed, atomically sets `project_budget.execution_gate_enabled = FALSE`, and emits redacted `LOG.info`. `PaidLedgerDispatch` cleanly separates provider I/O from `complete(...)`/`finalizeHold(...)`: any settlement failure invokes `markUncertainAndFreeze` and returns non-retryable `Failure.SETTLEMENT_FAILED` (`retryEligible = false`, `costUncertain = true`, `actualCostUsd = null`, `billingRef = null` on both extraction and embedding). Double-failure fallback leaves committed `DISPATCHING` funded and emits redacted `WARN`. `OpenAiHttpProvider.readBillingRef` normalizes blank `"id"` to `null`. Verified by live PostgreSQL ITs (`billedOverageWithUnusableReferenceFreezesDispatchAndIsNotRetryable`, `emptyProviderBillingReferenceSettlesAsNull`) and unit tests (`PaidLedgerDispatchTest`, `AiProviderIntegrationTest`). |
| `TG29-R1-H2` | `HIGH` | **CLOSED** | `OpenAiHttpProvider.isConfirmedZeroExposureStatus(status)` (`:801-809`) restricts zero-exposure strictly to `3xx`, `400`, `401`, `403`, `429` across `classifyExtractionHttpFailure`, `classifyEmbeddingHttpFailure`, and `sendBounded` (`:831`). Oversized `408`/`409`/`422`/`499` retain `costUncertain = true` and full `reserved_max` in `UNCERTAIN`. Verified by `AiProviderIntegrationTest` and `AiDispatchGatePostgresIT.oversizedAmbiguousClientResponsesRetainTheFullHold`. |
| `TG29-R1-M1` | `MEDIUM` | **CLOSED** | `docs/coordination/tasks/TG-029/verify.py` implements literal-aware Java lexical scanning (`"""..."""`, `"..."`, `'...'`, `/*...*/`, `//...`), bans `@Controller`/`@RestController`/`@*Mapping` anywhere under `aiusage/`, verifies `aiusage -> [shared]` ONLY, rejects non-literal registrations, and enforces closed allowlists (`ADMIN_CONTROLLER_ROUTES`, `ADMIN_POLICY_ROUTES`) with expanded `USAGE_ROUTE` coverage. 100% ASCII, full Python typing, max 21 lines/function. |
| `TG29-R1-L1` | `LOW` | **CLOSED** | `AdministrationController.getAiUsage` and `listAiUsageEntries` explicitly return `ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(...)`. `IdentitySecurity` preserves eager `Cache-Control: no-store` before auth/role/rate-limit checks and deduplicates identical `"no-store"` on authorized Admin responses (`1` header verified in `AiUsageAdminPostgresIT`). `AiUsageAdminReader.readBudget()` is annotated `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`. |
| `TG29-R1-L2` | `LOW` | **CLOSED** | Added `AiUsageAdminReaderTest` (`utilization` `0.00`, `HALF_UP` `4.690999 -> 23.45` / `4.691000 -> 23.46`, `19.999999 -> 100.00`, overage clamp `21.000000 -> 100.00`, redaction) and expanded `PaidLedgerDispatchTest` (`RELEASED`, explicit `uncertain`, active-tx refusal, settlement-failure freeze, double-failure recovery redacted warning). |

---

## 3. `SEC-STD-001` Section 7 — 8-Point Adversarial Review Checklist (`8/8 PASS`)

| # | `SEC-STD-001` Dimension | Status | Round 2 Evidence |
|---|---|---|---|
| 1 | AuthN / AuthZ / A1 Ordering & A2 | **PASS** | `Guard.Admin` (`401`/`403`), `422` query/cursor guards, eager `no-store` on denied paths + controller-explicit single `Cache-Control: no-store`, zero raw CV or write routes. |
| 2 | Input / Parser / Injection Safety | **PASS** | Parameterized SQL, strict `<uuid>:<positive_int>` `operationKey`, JSONB allowlist redaction, `readBillingRef` blank-to-null normalization, HMAC-bound `KeysetCursor`. |
| 3 | LLM / Pipeline Security | **PASS** | Stage 1 eligibility, nonce delimiters, zero tools, opaque HMAC `operationKey`, strict `allMatch` test-only loopback guard. |
| 4 | Concurrency & Data Integrity | **PASS** | Canonical `project_budget -> budget_envelope -> cost_entry` lock ordering across all 9 ledger writes (incl. `markUncertainAndFreeze`), `REQUIRES_NEW` tx isolation, active-tx fail-closed guard, `REPEATABLE_READ` on `readBudget()`, immutable `V1`–`V8`. |
| 5 | Budget & Fail-Closed Guards | **PASS** | `USD 20.00` ceiling, mock `USD 0.00` default, full reserve retention for `HELD`/`DISPATCHING`/`UNCERTAIN`, atomic freeze on overage/cap/envelope breach AND settlement failure (`retryEligible = false`), fail-closed `isConfirmedZeroExposureStatus`, literal-aware closed-allowlist route gate. |
| 6 | Frontend Security & Accessibility | **PASS** | `A4` (`AdminAiUsagePanel.tsx`) zero `any`, zero XSS/storage sinks, Figma `v0.2.0` contrast & `:focus-visible`, `font-mono` micro-USD values, `seqRef` race guards, keyboard-scrollable tables, strictly read-only, verified live at `1440×960` & `390×844` in Demo #3. |
| 7 | NFR-08 Telemetry & Secret Hygiene | **PASS** | Redacted operational logs verified; `0` leaks (`3.74 MB` scanned), `0` CI-regex warnings, `correlationId=` verified end-to-end. |
| 8 | Code Quality & Test Integrity | **PASS** | Zero weakened assertions (`315` unit + `65` live IT + `69` Vitest), acyclic 7-module DAG (`aiusage -> [shared]` ONLY), 100% ASCII typed `TG-029/verify.py`. |

---

## 4. Historical Summary — Round 1 (`v0.1.0`, `2026-12-10`, `CHANGES_REQUESTED`)

Round 1 audited `v0.1.0` (`fa0245c2147da0ed21998c83a1222c23f659e8f9a38040ca421e2b507c843df9`, `27` files; `298/298` unit, `58/58` live PostgreSQL 18 IT, `69/69` Vitest, `0` CI warnings, `0` Gitleaks leaks) and raised `5` findings (`TG29-R1-H1`, `TG29-R1-H2`, `TG29-R1-M1`, `TG29-R1-L1`, `TG29-R1-L2`). All `5/5` findings were remediated in `v0.2.0` and independently verified `CLOSED` in Round 2 above, followed by Live Phase 4 Demo #3.

---

## 5. Next Step

Return execution and local commit slot to **Codex** via [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md) to record delegated technical acceptance for **`TG-029 v0.2.0 ACCEPTED` (`29/58`, Phase 4 `7/7 COMPLETE`, `M4.2` COMPLETE, cumulative spend `USD 0.00`)** across official trackers (`docs/TASK-BOARD.md`, `docs/PROJECT-CONTEXT.md`, `docs/product/ACCEPTANCE-LOG.md`, `docs/product/BUDGET-TRACKER.md`, `docs/BUDGET-TRACKER.md`, `docs/CHANGE-LOG.md`, `docs/coordination/WORKFLOW-STATUS.md`), re-verify `python -I -B docs/coordination/tasks/TG-029/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, and `gitleaks protect --staged` (`0` leaks), commit **`TG-029 v0.2.0`** locally on `feature/TG-029-ai-usage-tracking` (no remote push/merge), and branch **`feature/TG-030-keyword-search-baseline`** (opening **Phase 5 — Search & Recommendation**) for Antigravity to publish `docs/coordination/tasks/TG-030/TASK-BRIEF.md`.

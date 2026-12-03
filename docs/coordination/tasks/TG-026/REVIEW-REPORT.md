# TG-026 Independent Adversarial Review Report (v0.2.2)

- **Task ID:** `TG-026` (Milestone `M4.2` — AI Extraction & Usage Governance, Phase 4 `4/7`)
- **Branch:** `feature/TG-026-ai-provider-integration` (parent `f461038` — `TG-025 v0.2.0 ACCEPTED`)
- **Reviewed Submissions:** `v0.1.0` (Round 1) → `v0.2.0` (Round 2) → `v0.2.1` (Round 2 Delta) → `v0.2.2` (Tooling, Formatter, Flyway 11.20.3 & Zero-Warning Gate Delta)
- **Reviewer:** Antigravity Independent Read-Only Adversarial Reviewer (`73d0f2f9`)
- **Final Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; `10/10` Round 1 findings CLOSED; `3/3` Codex Backend Owner corrections verified; `v0.2.1` & `v0.2.2` deltas verified clean with `0` regressions)
- **Date:** `2026-12-03`
- **External Spend:** `USD 0.00` (mock default; OpenAI HTTP adapter tested offline on local loopback stub)

---

## 1. Round 1 Summary (`v0.1.0`) — `CHANGES_REQUESTED`

Independent adversarial audit (`73d0f2f9`) identified **10 findings (`0 CRITICAL`, `5 HIGH`, `4 MEDIUM`, `1 LOW`)**:
- **HIGH-1:** `BodyHandlers.ofInputStream()` bypassed Java 21 `HttpClient` 25s timeout after response headers arrived (JDK-8258397), risking unbounded mid-body stalls.
- **HIGH-2:** `conservativeInputTokenBound` omitted `formatDelimitedUserWindow` expansion (`[i] ` prefixes, header, delimiters, schema wrapper metadata), under-reserving multi-line payloads; `schemaVersion`/`promptVersion` lacked 200-code-point caps.
- **HIGH-3:** Zero paid tariff rates (`0`) were permitted on extraction/embedding-input properties and gate checks, allowing `$0.00` bypass of remaining headroom.
- **HIGH-4:** `OPENAI_API_KEY` trimming did not reject internal control chars, newlines, spaces, or UTF-8 BOMs, risking raw key leakage in `HttpRequest.Builder` `IllegalArgumentException`.
- **HIGH-5:** Oversized HTTP 5xx (or non-200 2xx) responses set `costUncertain = false` (`actualCostUsd = 0.000000`), contradicting fail-closed hold retention.
- **MEDIUM-1:** `OpenAiHttpProvider` accepted non-`"stop"` `finish_reason`, ignored unexpected `tool_calls`/`function_call`, accepted `prompt_tokens == 0`, lacked root object checks, and omitted `logSafeOutcome` on 3 embedding failure branches.
- **MEDIUM-2:** `OpenAiHttpProvider`/`Mock*` were public without defense-in-depth gate checks, used static delimiters, and did not reject raw `\r` line endings.
- **MEDIUM-3:** `isEndpointTransportAllowed` threw on malformed URIs and used `anyMatch` (allowing `prod,test`); `snapshot.capUsd()` missed `scale > 6` validation; `AiProviderProperties` did not reject invalid/empty ports.
- **MEDIUM-4:** `MockExtractionProvider` lacked symmetric `before == '.'` filename guard (`server.js`/`schema.sql`), matched lowercase `"go"` prose, and ignored `request.maxOutputTokens()`.
- **LOW-1:** Missing `@PreDestroy httpClient.close()`, SQL `ELSE 0` instead of fail-closed `WHEN 'RELEASED' THEN 0 ELSE reserved_max`, `transientFailure` `actualCostUsd` alignment, test `ExecutorService` shutdown, and negative regression tests.

---

## 2. Round 2 Closure Verification (`v0.2.0` + Codex Cross-Check + `v0.2.1` Delta) — `REVIEW_PASS`

| ID | Severity | Disposition | Verified Implementation & Evidence |
|---|---|---|---|
| **HIGH-1** | HIGH | **CLOSED** | `OpenAiHttpProvider.java`: `httpClient.sendAsync(...)` + `future.get(requestTimeoutMs, MILLISECONDS)` + `future.cancel(true)` + Reactive Streams `BoundedBodySubscriber` (Content-Length fast-fail + `long`-guarded incremental chunk cap + immediate `subscription.cancel()`). Verified by `STALL_MID_BODY` loopback test (`200 OK` headers followed by mid-body stall timing out at ~1004ms). |
| **HIGH-2** | HIGH | **CLOSED** | `ExtractionProviderPort.java`: 200-code-point caps on `schemaVersion`/`promptVersion`. `AiDispatchGate.java` & `TieredAiProviderGateway.java`: enforces `schemaVersion == "extract-1"`, LF-only input, and bounds `conservativeInputTokenBound(wireJson)` over the exact serialized wire JSON transmitted (including per-request nonce, `[i] ` prefixes, schema, and system prompt). Verified by 4,000-line multi-line bound test. |
| **HIGH-3** | HIGH | **CLOSED** | `AiProviderProperties.java` & `AiDispatchGate.java`: strictly positive (`> 0`) paid tariffs for extraction L2/L3 and embedding input; `0` permitted strictly for explicitly configured `embeddingOutputRateUsd`; `worstCaseUsd > 0` defense-in-depth check. |
| **HIGH-4** (+ Codex #1) | HIGH | **CLOSED** | `AiDispatchGate.java`: validates **raw untrimmed** `OPENAI_API_KEY` as printable non-whitespace ASCII (`0x21..0x7E`) in both `resolveApiKeyOrNull()` and `admitPaidDispatch()`, rejecting leading/trailing whitespace, `\r`/`\n`, spaces, control chars, and `\uFEFF` BOM before HTTP construction. `OpenAiHttpProvider.java` re-validates key format and catches `IllegalArgumentException` without leaking header values. |
| **HIGH-5** | HIGH | **CLOSED** | `OpenAiHttpProvider.java`: sets `costUncertain = (status >= 200 && status <= 299) || (status >= 500 && status <= 599)` with `actualCostUsd == null` on oversized 2xx/5xx responses. Verified by `OVERSIZED_200_CHUNKED` and `OVERSIZED_503` tests. |
| **MEDIUM-1** | MEDIUM | **CLOSED** | `OpenAiHttpProvider.java`: guards `root`/choice/message/data objects; rejects `tool_calls`/`function_call` (`UNEXPECTED_TOOL_CALL`); requires `"stop".equals(finishReason)`; requires `prompt_tokens > 0` for `usage.complete()`; logs `logSafeOutcome` on all embedding validation error branches. |
| **MEDIUM-2** | MEDIUM | **CLOSED** | `MockExtractionProvider`, `MockEmbeddingProvider`, `OpenAiHttpProvider` restricted to package-private visibility; defense-in-depth `gateDecision` & `apiKey` checks in `OpenAiHttpProvider`; 64-bit `SecureRandom` hex nonce delimiters per request; `\r` rejected as `UNNORMALIZED_LINE_ENDINGS`. |
| **MEDIUM-3** | MEDIUM | **CLOSED** | `AiDispatchGate.isEndpointTransportAllowed` fails closed on null/malformed/schemeless URIs and requires `activeProfiles.length > 0 && allMatch(TEST_PROFILES::contains)` (blocking `prod,test`); checks `snapshot.capUsd().scale() <= 6`; `AiProviderProperties.validateBaseUrl` validates port bounds (`1..65535`) and rejects trailing empty colon. |
| **MEDIUM-4** | MEDIUM | **CLOSED** | `MockExtractionProvider.java`: symmetric `before == '.'` filename guard; case-sensitive `"Go"` + case-insensitive `"Golang"`; bounds serialized output by `Math.min(maxResponseBytes, effectiveMaxOutputTokens * 4)` and `outTokens <= effectiveMaxOutputTokens`. |
| **LOW-1** | LOW | **CLOSED** | `@PreDestroy httpClient.close()` and `AutoCloseable` `TieredAiProviderGateway.close()`; fail-closed SQL `WHEN 'RELEASED' THEN 0 ELSE ce.reserved_max`; aligned `transientFailure` `actualCostUsd`; `serverPool.shutdownNow()` in tests; comprehensive negative regression tests added. |

### Codex Audit Corrections & `v0.2.1` Delta Verified
1. **Codex Correction #1:** Raw untrimmed API key validation verified in `AiDispatchGate.java` + regression tests.
2. **Codex Correction #2:** Non-credential-shaped test fixtures (`https://demo@example.invalid`, `loopback-auth-marker`, `loopback-error-marker`) pass workspace credential scan and CI-configured Gitleaks with `0` findings.
3. **Codex Correction #3:** `docs/coordination/tasks/TG-026/verify.py` (and `TG-025/verify.py --workspace-only`) verified clean against baseline `f461038`, 6 frozen Phase 1 SHA-256 files, 7 applied Flyway migrations (`V1`–`V7`), and acyclic 7-module DAG (`aiusage -> [shared]`, `shared -> []`).
4. **`v0.2.1` Delta (`AiBudgetProperties.BudgetAlertLevel.forExposure`):** Consolidated exact decimal alert threshold evaluation (`exposure * 100` vs `cap * thresholdPercent`) across `AiBudgetProperties` and `AiDispatchGate` with monotonic enum ordering and strict null/non-positive guards. Verified `0` regressions.

### `v0.2.2` Tooling, Formatter, Flyway `11.20.3` & Zero-Warning Delta Verified — **`REVIEW_PASS`**
1. **Formatter & Supply Chain (`frontend/package.json`, `frontend/package-lock.json`, `frontend/scripts/format.mjs`, `.github/workflows/ci.yml`, `CONTRIBUTING.md`):** Exact-pinned `prettier@3.6.2` and `prettier-plugin-java@2.7.5` with official npm registry SHA-512 integrity hashes; shell-free `execFileSync("git", ...)` with `-z` and `--diff-filter=ACMRT`; `fetch-depth: 0` + `npm run format:check` wired cleanly in CI; `0` production security invariants altered by Prettier reformatting.
2. **Flyway `11.20.3` & Mockito/Byte Buddy Runtime (`backend/pom.xml`, `org.mockito.plugins.MockMaker`):** Flyway `11.20.3` recognizes PostgreSQL 18 (local) and PostgreSQL 16 (CI) cleanly with zero warnings; Surefire `3.5.6` `<argLine>` startup `-javaagent:` quoting parses cross-platform via `CommandLineUtils.translateCommandline` (Windows + `ubuntu-latest`), paired with `mock-maker-subclass` (`0` mocked `final`/record types).
3. **Negative Property Binding & Isolated Timeout Fixture (`AiBudgetPropertiesTest.java`, `AiProviderIntegrationTest.java`):** Positive tests retain `ApplicationContextRunner` startup validation while negative tests exercise Spring Boot's real `Binder` (`ValueObjectBinder` + compact-constructor invariants) without emitting spurious context-failure `WARN` logs; dedicated `timeoutMs = 1_000` `AutoCloseable` client preserves all 6 `HIGH-1` `STALL_MID_BODY` assertions.
4. **Independent Gate Re-Execution by Antigravity (`2026-12-03`, `USD 0.00`):**
   - Backend unit (`mvn.cmd -o -B test`): **`105/105` PASS**, `0` CI warning regex matches (`\[WARNING\]|\bWARN\s|\bwarning:`).
   - Backend live PostgreSQL 18 IT (`postgres-it`): **`34/34` PASS**, `0` CI warning regex matches.
   - Frontend (`format:check`, `typecheck`, `vitest run`, `build`): **`60/60` PASS** (`13/13` files) + production Vite build clean (non-blocking factual note: Vitest jsdom logs one pre-existing Node `TimeoutNaNWarning` during `Dashboards.test.tsx`; backend Maven/JVM has strictly `0` warnings).
   - Static & governance (`verify_cr001.py`, `TG-026/verify.py`, `test_scheduler.py`): ALL PASS (`6/6` frozen Phase 1 SHA-256 docs, `7/7` applied migrations, `549` Markdown links/anchors, `0` credential matches, acyclic 7-module DAG).

---

## 3. Verification Boundary

- **Verified:** Deterministic mock extraction & SHA-256 mock embedding algorithms (`TG-007`), exact micro-USD ceiling rounding (`0.002246` worked example), fail-closed Stage 1 / synthetic / auth / HTTPS / tariff / budget-cap admission gates against live PostgreSQL 18 `project_budget` & `cost_entry`, hardened Java 21 OpenAI HTTP transport semantics offline against local loopback `HttpServer`, acyclic 7-module DAG, and zero secret leaks.
- **Deferred (Scheduled Tasks):** Live OpenAI API calls (disabled by default; require explicit PO per-experiment approval), Stage 2 server-side JSON validator / quote-to-offset resolver / `C4` UI (`TG-027`), versioned skill taxonomy (`TG-028`), and atomic transactional `project_budget -> budget_envelope -> cost_entry` hold/settlement ledger (`TG-029` — required before any live paid dispatch).

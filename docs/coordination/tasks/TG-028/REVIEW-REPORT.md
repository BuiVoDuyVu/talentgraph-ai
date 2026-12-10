# TG-028 Independent SEC-STD-001 & Taxonomy Review Report (Round 2 — `REVIEW_PASS`)

- **Task ID:** `TG-028` (Milestone `M4.2` — Versioned Skill Normalization, Phase 4 `6/7`)
- **Branch / Parent:** `feature/TG-028-skill-normalization` vs `e8c54f905eae3c27eaf191ac92a0847f737c28d2` (`CR-002 v0.2.0 ACCEPTED`, `27/58`)
- **Latest Reviewed Submission:** **`v0.2.0`** ([IMPLEMENTATION-REPORT.md](IMPLEMENTATION-REPORT.md) 17-file non-Markdown SHA-256 fingerprint `c98a2de3921daed0dc5c364ac11448a44970743ddcf4f7ae337e949036ac1eb5` + removed `DemoSkillTaxonomy.java` — exact match verified)
- **Reviewer:** Antigravity Independent Read-Only Adversarial Reviewer (`c71403c6-edc7-4de0-bc18-c22453a45cd4`) + Antigravity Technical Lead Live Gate Verification
- **Round 2 Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`5/5` Round 1 findings verified `CLOSED`**; **`8/8` `SEC-STD-001` dimensions PASS**; `0` regressions; `0` weakened assertions; `0` baseline mutations)
- **Date:** `2026-12-10`
- **External Spend:** `USD 0.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`)

---

## 1. Round 2 Independent Verification Gates Observed on Submitted `v0.2.0` (`c98a2de3921d`)

| Gate | Observed Result |
|---|---|
| 17-file non-Markdown SHA-256 fingerprint reproduction + `DemoSkillTaxonomy` removal | **PASS** — exact match `c98a2de3921daed0dc5c364ac11448a44970743ddcf4f7ae337e949036ac1eb5`; `V1`–`V8` untouched vs `e8c54f9`. |
| `TG-028/verify.py`, `verify_cr002.py`, dynamic CI latest-task command, `test_scheduler.py` | **PASS** — dynamic CI auto-selected `TG-028/verify.py`; portable ASCII `V1-V8` output; `6/6` frozen Phase 1 SHA-256 baselines, `4/4` archive SHA-256 digests, `740` local links/anchors, `0` credential hits, `V1`–`V8` intact, acyclic 7-module DAG (`aiusage -> [shared]`), scheduler clean. |
| `docker compose --env-file .env.docker.example config --quiet` | **PASS**. |
| Frontend `format:check`, `lint`, `typecheck`, `vitest`, `vite build` | **PASS** — `14/14` test files (`64/64` tests), Vite production build clean (`7.06s`). |
| Backend unit tests (`mvn.cmd -o -B test`, `AI_LIFETIME_CAP_USD=20.000000`) | **PASS** — `275/275` tests (`+29` new tests), `0` failures/errors/skips, `0` CI-regex warnings, NFR-08 sensitive-log check PASS (`correlationId=` present, `0` secret tokens). |
| Live PostgreSQL 18 IT (`-Dgroups=postgres-it`, `V1`–`V8` validated) | **PASS** — `44/44` tests (full-row `demo-1` non-mutation IT intact), `0` failures/errors/skips, `0` CI-regex warnings, NFR-08 sensitive-log check PASS. |
| CI-parity Gitleaks (`dir . --config .gitleaks.toml` on review package) | **PASS** — `0` leaks (`3.54 MB` scanned). |
| Test assertion integrity & scope stability audit | **CLEAN** — `0` weakened assertions; frontend `C4`, `demo-1.json`, `mvp-1.json`, `application.yml`, and live IT byte-identical to Round 1 PASS. |

---

## 2. Round 1 Finding Disposition Table (`5/5 CLOSED`)

| ID | Severity | Disposition | Round 2 Verification Evidence |
|---|---|---|---|
| `TG28-R1-M1` | `MEDIUM` | **CLOSED** | `SkillTaxonomyAssetLoader.java:23,34-38` validates `version != null && input != null`, caps reads with `input.readNBytes(MAX_ASSET_BYTES + 1)` (`4 MiB`), and rejects `raw.length > MAX_ASSET_BYTES` before `MAPPER.readTree(raw)` (preserving `STRICT_DUPLICATE_DETECTION` & `FAIL_ON_TRAILING_TOKENS`). Covered by `SkillTaxonomyAssetLoaderTest.java:104-119`. |
| `TG28-R1-M2` | `MEDIUM` | **CLOSED** | `SkillTaxonomyLookup.java:12,44-50` defines `OUTER_WHITESPACE = Pattern.compile("(?U)\\A\\s|\\s\\z")` and shared `isSafeTrimmedTerm(String)`, reused by `areCompatible` (`:45`) and `SkillTaxonomyAssetLoader.text` (`:83`), rejecting untrimmed/Unicode-boundary whitespace, ISO control, `FORMAT`, surrogates, `\u2588`, and `> 200` cp. Covered by `VersionedSkillTaxonomyRegistryTest.java:136-146`. |
| `TG28-R1-M3` | `MEDIUM` | **CLOSED** | `SkillTaxonomyLookup.java:14-38` enforces a fail-closed compact constructor on `Mapping` (`isSafeTrimmedTerm(taxonomyVersion)`, status ∈ `{"MAPPED","AMBIGUOUS","UNMAPPED"}`, `canonicalSkillId != null && isSafeTrimmedTerm(displayName)` iff `"MAPPED"` else both `null`). `ProviderOutputValidator.java:124,149,152-158` routes both `originalTerm` and `value` lookups through `checkedMapping`, failing closed as `InvalidExtraction` on `null` or mismatched `taxonomyVersion`. Covered by `VersionedSkillTaxonomyRegistryTest.java:148-168` and `ProviderOutputValidatorTest.java:251-269`. |
| `TG28-R1-L1` | `LOW` | **CLOSED** | `ProviderOutputValidatorTest.java:235-249` adds parameterized negative tests for `"Spring"` ↔ `"Spring Boot"` cross-coercion in both directions and `"Spring Boot"`/`"springboot"` on quote `"springboot"`. `SkillTaxonomyAssetLoaderTest.java:121-136` covers `[null]`/`[123]`/`[true]` aliases, `aliases: null`, and empty/whitespace-only JSON streams. |
| `TG28-R1-L2` | `LOW` | **CLOSED** | `docs/coordination/tasks/TG-028/verify.py:147-150` asserts `{key for key, ids in index.items() if len(ids) > 1} == {"spring"}` and that every canonical `displayName` resolves uniquely; lines `63` and `178` use portable ASCII `V1-V8` (`0` non-ASCII characters in `verify.py`). |

---

## 3. `SEC-STD-001` Section 7 — 8-Point Adversarial Review Checklist (`8/8 PASS`)

| # | `SEC-STD-001` Dimension | Status | Round 2 Evidence |
|---|---|---|---|
| 1 | AuthN / AuthZ / A1 Ordering & A2 | **PASS** | No new endpoints (`FR-23` deferred); `401 -> 403 -> 409 -> 404`, `Cache-Control: no-store`, zero raw CV download preserved. |
| 2 | Input / Parser / Injection Safety | **PASS** | Bounded `4 MiB` read before `readTree`, null guards, duplicate-key/trailing-token/closed-object/RFC UUID checks, shared `isSafeTrimmedTerm` across loader and `areCompatible`, allowlisted classpath assets only. |
| 3 | LLM / Pipeline Security | **PASS** | Fail-closed `Mapping` compact constructor + `ProviderOutputValidator.checkedMapping` on both `originalTerm` and `value`; all `TG-027` literal-support, code-point span, negation, PII, and coherence guards intact. |
| 4 | Concurrency & Data Integrity | **PASS** | `V1`–`V8` untouched; deeply immutable lookup maps; live `demo-1` full-row non-mutation IT & D2 cleanup verified. |
| 5 | Budget & Fail-Closed Guards | **PASS** | `application.yml` mock/`USD 20.00` defaults untouched; fail-closed startup config/asset loading; acyclic 7-module DAG verified. |
| 6 | Frontend Security & Accessibility | **PASS** | `C4` (`EvidenceInspectorPanel.tsx`) uses safe React text nodes, zero `any`/storage sinks, `seqRef` race guards, distinct `AMBIGUOUS`/`UNMAPPED` disabled reasons, WCAG 2.2 AA contrast & focus restore. |
| 7 | NFR-08 Telemetry & Secret Hygiene | **PASS** | Raw JSON stripped from startup diagnostics; `0` leaks (`3.54 MB` scanned), `0` CI-regex warnings, `correlationId=` verified. |
| 8 | Code Quality & Test Integrity | **PASS** | Zero weakened assertions (`275` unit + `44` live IT + `64` Vitest); `< 30`-line functions, `<= 2` nesting, 100% typed ASCII `verify.py`. |

---

## 4. Historical Summary — Round 1 (`v0.1.0`, `2026-12-10`, `CHANGES_REQUESTED`)

Round 1 audited `v0.1.0` (`4af9d1b307b0c73a944f9df78a4809daa3acf4f5562e752c5da94d9952ea3453`, `17` files; `246/246` unit, `44/44` live PostgreSQL 18 IT, `64/64` Vitest, `0` CI warnings, `0` Gitleaks leaks) and raised `5` findings (`TG28-R1-M1`..`TG28-R1-M3`, `TG28-R1-L1`..`TG28-R1-L2`). All `5/5` findings were remediated in `v0.2.0` and independently verified `CLOSED` in Round 2 above.

---

## 5. Next Step

Return database and local commit slot to **Codex** via [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md) to record delegated technical acceptance for **`TG-028 v0.2.0 ACCEPTED` (`28/58`, Phase 4 `6/7`, `M4.2` `3/4`, cumulative spend `USD 0.00`)** across official trackers (`docs/TASK-BOARD.md`, `docs/PROJECT-CONTEXT.md`, `docs/product/ACCEPTANCE-LOG.md`, `docs/product/BUDGET-TRACKER.md`, `docs/BUDGET-TRACKER.md`, `docs/CHANGE-LOG.md`, `docs/coordination/WORKFLOW-STATUS.md`), re-verify `python -I -B docs/coordination/tasks/TG-028/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, and `gitleaks protect --staged` (`0` leaks), commit **`TG-028 v0.2.0`** locally on `feature/TG-028-skill-normalization` (no remote push/merge), and branch **`feature/TG-029-ai-usage-tracking`** for Antigravity to publish `docs/coordination/tasks/TG-029/TASK-BRIEF.md` (Atomic `USD 20.00` AI Usage Ledger + `A4` Admin UI + Live Phase 4 Demo #3).

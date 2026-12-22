# TG-043 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-043` — Phase 6 Evaluation Report & Gate Consolidation (**`M6.2 Ranking Evaluation` 4/4**, **Phase 6 7/7 Gate**)
- **Branch / Parent:** `feature/TG-043-evaluation-report` vs `f86c56907b17e95a2ccffbd3b805deece691b008` (`TG-042 v0.2.0 ACCEPTED`)
- **Author:** Codex (`TG-043 v0.1.0 READY_FOR_REVIEW`)
- **Independent Reviewer:** Antigravity (Technical Lead & Independent `SEC-STD-001` Adversarial Reviewer — direct line-by-line inspection and live read-only Python probes; zero authorship conflict because Codex authored `TG-043 v0.1.0`)
- **Governance Standard:** [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md) (`v1.0.0`), [PRD.md](../../../product/PRD.md) §8, [SRS-V2-ADDENDUM.md](../../../requirements/SRS-V2-ADDENDUM.md), [AGENTS.md](../../../../AGENTS.md), and `CR-002` (`USD 0.00 / USD 20.00` mock-only defaults).

---

## Round 1 Audit (`TG-043 v0.1.0` — `2026-12-21`)

- **Audited Publication Fingerprints (`3/3` EXACT MATCH):**
  - `docs/coordination/tasks/TG-043/verify.py` canonical `raw_digest` (`1` non-Markdown file): `37674fd80dba8eb0823415ef4c94d6f73728fd5617528aca4cc465d92f7f59d8`
  - `docs/evaluation/EVALUATION-REPORT.md` raw UTF-8 SHA-256: `6355000fe7c1ac5f4542b7f8c8269ca3f266caa9672d3996a09ad74323b65a57`
  - `docs/README.md` raw SHA-256: `1401dd44aaf6d89f4b5c3f93896a35f483e4d9990dff37e696152904f908ce64`
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, **`1` HIGH**, **`2` MEDIUM**, **`1` LOW**; `4` findings total; **`5/8` `SEC-STD-001` dimensions PASS**, `3/8` FAIL).

### Independent Automated Gate & Evidence Cross-Check Results

- **Independent Gate Run (`USD 0.00 / USD 20.00`):** `git diff --check` PASS; `python -I -B docs/coordination/tasks/TG-043/verify.py` PASS (chaining `TG-042` `24/24` -> `TG-041` `4/4` -> `TG-040` `4/4` -> `TG-039` `4/4` -> `TG-038` `5/5` -> `TG-037` `6/6` -> `TG-036` -> `CR-002` + `1,299` local Markdown links/anchors); dynamic CI latest verifier resolved to `docs/coordination/tasks/TG-043/verify.py` PASS; `verify_cr002.py` PASS; `test_scheduler.py` PASS; CI-parity Gitleaks scan reported **`0` leaks across `5.40 MB`**.
- **Independent Numerical & Hash Reproduction (`small`, `seed = 20260601`, `PYTHONHASHSEED = 7`, temp dir):** All 4 `small` publication hashes reproduced verbatim (`TG-037` `35a8f693...`, `TG-039` `df1269fc...`, `TG-041` `01d65d4d...`, `TG-042` `26619489...`); `12/12` Small ranking rows matched `EVALUATION-REPORT.md` with `0` mismatches; Small split counts (`304/696` profiles, `24/76` jobs, `30/60` CVs) and Small oracle ceiling reconciliation (`14/16` job queries with `< 10` grade `>= 2` positives, range `3..12`, job oracle `P@10 = 0.681250`, overall oracle `P@10 = 0.840625`) verified accurate; all `TG-037`–`TG-042` accepted commits, `raw_digest`s, taxonomy hashes, and `TG-042` calibration/fairness tables verified accurate.
- **Immutable Baselines Confirmed:** `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`), `frontend/`, `fixtures/synthetic/`, `eval/`, 6 frozen Phase 1 documents, and 4 archives have `0` tracked diffs vs `f86c56907b17e95a2ccffbd3b805deece691b008`.

### Round 1 Findings

1. **`TG43-R1-H1` (`HIGH` — Operational Breakage of Normal Build/Test Workspaces & Out-of-Repo Artifact Displacement):**
   - **Locations:** `docs/coordination/tasks/TG-043/verify.py:276` and `docs/coordination/tasks/TG-043/IMPLEMENTATION-REPORT.md:16`.
   - **Proof:** `verify_git_scope()` runs `git ls-files --others -z -- *PROTECTED` **without `--exclude-standard`**. Consequently, `TG-043/verify.py` (and the dynamic CI latest verifier selector) fails whenever any standard gitignored build, dependency, or local output directory exists under `backend/`, `frontend/`, or `eval/` — including `frontend/node_modules/`, `backend/target/`, `frontend/dist/`, and `eval/out/` (even though `eval/out/` is explicitly permitted by `.gitignore` and `TG-037`–`TG-042`). To satisfy this over-broad check, Codex relocated `backend/target`, `frontend/node_modules`, and `frontend/dist` **outside the repository** to sibling path `F:\talentgraph-ai-tg043-artifacts-20261219-120821` (verified live: `F:\talentgraph-ai-tg043-artifacts-20261219-120821` exists while `F:\talentgraph-ai\frontend\node_modules` is missing), breaking local frontend build/lint/test workflows, contravening workspace containment and the Product Owner's standing directive to retain `frontend/node_modules/`, and leaving an unmanaged directory outside the workspace.
   - **Required Fix:**
     1. Update `verify_git_scope()` to use `git ls-files --others --exclude-standard -z -- *PROTECTED` (matching `TG-042/verify.py:117`) so standard gitignored dependency/build/output paths (`frontend/node_modules/`, `backend/target/`, `frontend/dist/`, `eval/out/`) do not break verification, while still failing on any untracked non-ignored file inside `PROTECTED`.
     2. Add an explicit targeted scan rejecting Python bytecode artifacts (`__pycache__`, `*.pyc`, `*.pyo`) anywhere inside `eval/` (excluding gitignored `eval/out/`) and `docs/coordination/tasks/TG-043/` so bytecode pollution remains blocked.
     3. Restore `frontend/node_modules` back into `F:\talentgraph-ai\frontend\node_modules`, remove the external sibling holding directory `F:\talentgraph-ai-tg043-artifacts-20261219-120821` completely (discarding or cleanly restoring reproducible `backend/target` and `frontend/dist` inside the repo as appropriate so zero external artifacts remain), confirm `TG-043/verify.py` passes **with `frontend/node_modules/` present inside the repo** and frontend tests/typecheck work again, and update `TG-043/IMPLEMENTATION-REPORT.md:16`.

2. **`TG43-R1-M1` (`MEDIUM` — Factual Misattribution of the 9th Stage 1 Eligible Fixture Category):**
   - **Locations:** `docs/evaluation/EVALUATION-REPORT.md:192` and `docs/coordination/tasks/TG-043/verify.py:487-503`.
   - **Proof:** `EVALUATION-REPORT.md:192` states: *"The TG-042 subgroup audit reports the eight named legitimate subgroups below. **The eligible borderline category also contributes to the pooled denominator.**"* Direct inspection of `eval/synthetic/generator.py:252-268` proves this is factually inverted:
     - `legit_borderline_ambiguous` (`generator.py:261`) has `expected_stage1_verdict = "NEEDS_REVIEW"`, `expected_reason_code = "VERY_LOW_TEXT_VOLUME"`, and **`expected_stage2_eligible = False`** (it is one of the **six non-eligible** categories).
     - **`near_duplicate_variant`** (`generator.py:267`) has `expected_stage1_verdict = "VALID"`, `expected_reason_code = "NEAR_DUPLICATE_REVISION"`, and **`expected_stage2_eligible = True`** — it is the **9th eligible category** contributing to the pooled `36` (`9 × 4` Small) and `126` (`9 × 14` Full) legitimate/eligible denominators.
   - **Required Fix:** Update `EVALUATION-REPORT.md:192` to attribute the 9th eligible category accurately to `near_duplicate_variant` (`VALID` / `NEAR_DUPLICATE_REVISION`, `expectedStage2Eligible = true`) while clarifying that `legit_borderline_ambiguous` (`NEEDS_REVIEW` / `VERY_LOW_TEXT_VOLUME`, `expectedStage2Eligible = false`) belongs to the six non-eligible categories. Pin that exact attribution (and reject `"eligible borderline"`) in `TG-043/verify.py:verify_stage_one()`.

3. **`TG43-R1-M2` (`MEDIUM` — `verify_phase_7_claims()` Bypassed by Over-Broad `FUTURE_SCOPE` Exemptions and Unverbified Numeric Claims):**
   - **Locations:** `docs/coordination/tasks/TG-043/verify.py:243-253` and `565-569`.
   - **Proof:** `FUTURE_SCOPE` exempts generic nouns and phrases (`target`, `measure`, `measurement`, `measurements`, `against a .* baseline`, `for reproducibility`, `remaining`), and `verify_phase_7_claims()` only inspects lines that also match `ACHIEVEMENT`. Direct adversarial testing proved **8 of 9** fabricated premature Phase 7 benchmark claims silently pass `verify_phase_7_claims()` (`rc = 0`), including:
     - `"PRD Search API p95 latency passed the 250 ms target."`
     - `"k6 sustained search throughput achieved 1,500 requests/minute measurements."`
     - `"Live search API p95 latency was measured at 180 ms for reproducibility."`
     - `"Backend line coverage reached 85% against a unit baseline."`
     - `"DB query reduction met the 50% target."`
     - `"JVM/PDF-DOCX median passed the 500 ms target."`
     - `"Sustained search throughput is 1,200 requests/minute."`
     - `"Search API p95 latency was 190 ms."`
   - **Required Fix:** Restrict `FUTURE_SCOPE` strictly to genuine prospective/negated/deferred qualifiers (e.g., `not yet measured`, `not measured`, `not verified`, `deferred to phase 7`, `remain deferred`, `remain outside`, `belong to phase 7`, `will measure`, `evidence to collect`, or explicit `TG-044`–`TG-051` handoff rows — removing bare `target`, `measure(ment|ments)?`, `for reproducibility`, `against a .* baseline`, and `remaining`), and reject declarative numeric Phase 7 assertions (lines combining `PHASE_7_METRIC` with a numeric result without a target comparator `<=`/`>=`/`<` or explicit negation/deferral). Add these bypass strings to the negative verifier probes.

4. **`TG43-R1-L1` (`LOW` — Verifier Hygiene Blind Spots & Minor Formatting Polish):**
   - **Locations:** `docs/coordination/tasks/TG-043/verify.py:224,232` and `docs/evaluation/EVALUATION-REPORT.md:135-136`.
   - **Proof:**
     - `PLACEHOLDER` (`verify.py:224`) is case-sensitive, permitting lowercase `tbd`/`todo`/`fixme`/`changeme`/`placeholder`.
     - `PRIVATE_TEXT` (`verify.py:232`) only blocks `[A-Z]:\(Users|Documents and Settings)\...` and `/home/...` / `/Users/...`, missing non-user Windows drive-letter paths such as `F:\talentgraph-ai...` or `C:\work\...` (`EVALUATION-REPORT.md` currently contains zero drive paths, so adding a general Windows drive-path rule introduces zero false positives).
     - `EVALUATION-REPORT.md:135-136` contains an extraneous double blank line between paragraphs in Section 4.
   - **Required Fix:** Make `PLACEHOLDER` case-insensitive (`(?i)`), add a general Windows drive-letter path pattern to `PRIVATE_TEXT`, and collapse the double blank line at `EVALUATION-REPORT.md:135-136`.

### Round 1 `SEC-STD-001` 8-Dimension Scorecard (`5/8` PASS)

| # | Dimension | Status | Notes |
| --- | --- | --- | --- |
| 1 | AuthN / AuthZ / Data Privacy & Split Isolation | **PASS** | `0` protected-attribute / cohort leaks; opt-in & split isolation accurately documented. |
| 2 | Input / Parser / Injection & Path Safety | **PASS** | Symlink/junction guards on report, portal, and baseline reads; valid UTF-8 & control-char checks. |
| 3 | LLM / Pipeline / Responsible AI Fidelity | **FAIL** | `TG43-R1-M1` misattributes `legit_borderline_ambiguous` (`NEEDS_REVIEW`, non-eligible) as eligible instead of `near_duplicate_variant`. |
| 4 | Concurrency / Resource & Data Integrity | **FAIL** | `TG43-R1-H1` relocated `frontend/node_modules`, `backend/target`, and `frontend/dist` outside the repository into `F:\talentgraph-ai-tg043-artifacts-20261219-120821`. |
| 5 | Budget & Fail-Closed Spend Guards (`USD 0.00 / USD 20.00`) | **PASS** | `USD 0.00` actual spend cleanly separated from `MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND`; `USD 20.00` cap preserved. |
| 6 | Frontend Security & Accessibility | **PASS** | `frontend/` source code 100% untouched (tracked diff `0`); restoring `frontend/node_modules` tracked under `TG43-R1-H1`. |
| 7 | NFR-08 Telemetry & Secret / Synthetic Privacy Hygiene | **PASS** | `0` Gitleaks findings across `5.40 MB`; minor case-insensitive placeholder & drive-path hygiene hardening tracked in `TG43-R1-L1`. |
| 8 | Code Quality, Verifier & Test Integrity | **FAIL** | `TG43-R1-H1` breaks gitignored build/output trees (`--exclude-standard` omitted); `TG43-R1-M2` permits `8/9` fabricated premature Phase 7 metric claims; `TG43-R1-L1` polish. |

---

## Round 2 Audit (`TG-043 v0.2.0` — `2026-12-22`) — **`REVIEW_PASS`**

- **Audited Publication Fingerprints (`3/3` EXACT MATCH):**
  - `docs/coordination/tasks/TG-043/verify.py` canonical `raw_digest` (`1` non-Markdown file): `c4504f02d403863c4b592e42c19e06351228398d79a2a6554dd28f21adb1ce11`
  - `docs/evaluation/EVALUATION-REPORT.md` raw UTF-8 SHA-256: `fdb55f05a93e5996b90656760b8d4b6d80296115e4ef91e93b98d6ae4703313a`
  - `docs/README.md` raw SHA-256: `1401dd44aaf6d89f4b5c3f93896a35f483e4d9990dff37e696152904f908ce64`
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`4/4` Round 1 findings VERIFIED CLOSED**; `0` regressions; **`8/8` `SEC-STD-001` dimensions PASS**).

### Empirical Round 1 Finding Closures (`4/4` Verified Closed)

1. **`TG43-R1-H1` (`HIGH`) — CLOSED:** `verify_git_scope()` now uses `git ls-files --others --exclude-standard -z -- *PROTECTED` plus targeted `verify_bytecode_scope()` rejecting `__pycache__`, `*.pyc`, and `*.pyo` under `eval/` (pruning `eval/out/`) and `docs/coordination/tasks/TG-043/` (independent negative probes `H1_PYCACHE_PROBE` and `H1_PYC_PROBE` both rejected). Verified live on disk that `frontend/node_modules`, `frontend/dist`, and `backend/target` are restored inside `F:\talentgraph-ai`, external directory `F:\talentgraph-ai-tg043-artifacts-20261219-120821` is completely removed (`0` stray `tg043` siblings under `F:\`), `TG-043/verify.py` passes with all three restored directories present, and independent frontend `tsc --noEmit` + `vitest run` passed **`16/16` files (`75/75` tests)**.
2. **`TG43-R1-M1` (`MEDIUM`) — CLOSED:** `docs/evaluation/EVALUATION-REPORT.md:191` accurately attributes the 9th eligible Stage 1 category to `near_duplicate_variant` (`VALID` / `NEAR_DUPLICATE_REVISION`, `expectedStage2Eligible = true`) for the pooled `36`/`126` denominators and clarifies `legit_borderline_ambiguous` (`NEEDS_REVIEW` / `VERY_LOW_TEXT_VOLUME`, `expectedStage2Eligible = false`) belongs to the six non-eligible categories. `TG-043/verify.py:504-515` pins `STAGE_ONE_ELIGIBILITY` and rejects `eligible borderline` (independent negative probe verified rejected).
3. **`TG43-R1-M2` (`MEDIUM`) — CLOSED:** `TG-043/verify.py:244-257,593-621` restricts `FUTURE_SCOPE` strictly to genuine prospective/negated/deferred qualifiers, strips `TARGET_BOUND` before enforcing both `ACHIEVEMENT` and `RESULT_NUMBER`, and executes `verify_claim_regressions()` on every run. Independent adversarial testing confirmed **`12/12` fabricated premature Phase 7 claims rejected** (all 8 Round 1 bypass vectors plus 4 additional tricky vectors including `<=`/`>=` target bounds combined with achievement verbs and inline `(not yet measured)` numeric injections).
4. **`TG43-R1-L1` (`LOW`) — CLOSED:** `PLACEHOLDER` is case-insensitive (`(?i)`), `PRIVATE_TEXT` blocks Windows drive-letter paths with either `\` or `/` (`5/5` independent L1 probes passed), and the extraneous double blank line in Section 4 (`EVALUATION-REPORT.md:134-136`) is removed.

### Independent Round 2 Gate Evidence (`2026-12-22`, `USD 0.00 / USD 20.00`)

- `git diff --check`: **PASS**
- Direct `python -I -B docs/coordination/tasks/TG-043/verify.py`: **PASS** (full chain `TG-042` `24/24` -> `TG-041` `4/4` -> `TG-040` `4/4` -> `TG-039` `4/4` -> `TG-038` `5/5` -> `TG-037` `6/6` -> `TG-036` -> `CR-002` + `1,309` local Markdown links/anchors)
- Exact CI dynamic latest verifier selector (`.github/workflows/ci.yml`): resolved `docs\coordination\tasks\TG-043\verify.py` -> **PASS**
- Standalone `python -I -B docs/change-requests/verify_cr002.py`: **PASS**
- `python -I -B scripts/automation/test_scheduler.py`: **PASS**
- Frontend `npm.cmd run typecheck` (`tsc --noEmit`) & `npm.cmd test` (`vitest run`): **`16/16` files, `75/75` tests PASS**
- CI-parity Gitleaks (`gitleaks dir . --config .gitleaks.toml --redact --no-banner` over all `605` tracked + non-ignored files, `5.42 MB`): **`0` leaks**
- Protected baselines (`backend/` including `V1`–`V8`, `frontend/`, `fixtures/synthetic/`, `eval/`, 6 frozen Phase 1 documents, 4 archives): **`0` tracked diffs vs `f86c56907b17e95a2ccffbd3b805deece691b008`**.

### Final 8-Dimension `SEC-STD-001` Scorecard (`8/8` PASS)

| # | Dimension | Status |
| --- | --- | --- |
| 1 | AuthN / AuthZ / Data Privacy & Split Isolation | **PASS** |
| 2 | Input / Parser / Injection & Path Safety | **PASS** |
| 3 | LLM / Pipeline / Responsible AI Fidelity | **PASS** |
| 4 | Concurrency / Resource & Data Integrity | **PASS** |
| 5 | Budget & Fail-Closed Spend Guards (`USD 0.00 / USD 20.00`) | **PASS** |
| 6 | Frontend Security & Accessibility | **PASS** |
| 7 | NFR-08 Telemetry & Secret / Synthetic Privacy Hygiene | **PASS** |
| 8 | Code Quality, Verifier & Test Integrity | **PASS** |

---

**Next Action:** Execution slot returned to **Codex** for delegated technical acceptance (**43/58 ACCEPTED**, **Phase 6 `7/7 COMPLETE`**, **`M6.2` `4/4 COMPLETE`**), official record sync, local commit on `feature/TG-043-evaluation-report`, and opening **`feature/TG-044-rabbitmq-retry-dlq`** (Phase 7 `M7.1` 1/4) for Antigravity to publish `TG-044/TASK-BRIEF.md`.

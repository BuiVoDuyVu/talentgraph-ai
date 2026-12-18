# TG-042 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-042` — Weight Calibration & Synthetic Fairness Audit (Phase 6 `M6.2` 3/4)
- **Branch / Parent:** `feature/TG-042-weight-calibration-fairness` vs `803833a25dc6d3c834662ac96141a4a9356d8d96` (`TG-041 v0.2.0 ACCEPTED`)
- **Independent Reviewer:** Antigravity + Isolated Read-Only `research` Subagent (`f8876329-bdfc-4cdd-8b47-3b639bd0371b`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md), `PRODUCT-ROADMAP.md` L93, `PRD.md` L143/L162, `FR-26`/`FR-32`/`FR-33`, `NFR-12`, `MatchingEngine.java` (`match-v1`), `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-042 v0.1.0` — `2026-12-18`) — **`CHANGES_REQUESTED`**

- **Audited Fingerprint (`6` non-Markdown files, canonical `raw_digest` SHA-256):**
  `2abdee070843518092457057a5c859455d563cd3bf5b5fdf191f7ed78f77fe2a` — **EXACT MATCH** with [IMPLEMENTATION-REPORT.md](IMPLEMENTATION-REPORT.md) and [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md).
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, **`1` HIGH**, **`3` MEDIUM**, **`1` LOW**; **`5/8` `SEC-STD-001` dimensions PASS**, `3/8` FAIL).
- **Verified Positive Evidence:**
  - Immutable baselines (`backend/`, `frontend/`, `fixtures/synthetic/`, `V1`–`V8`, 6 frozen Phase 1 docs, 4 archives) verified `0` diff bytes and `0` untracked files vs `803833a`.
  - Independent gate execution passed `15/15` `test_calibration.py`, `TG-042/verify.py` (chaining `TG-041` -> `TG-036` + `CR-002`), dynamic CI latest verifier (`TG-042/verify.py`), `verify_cr002.py` (`1,194` Markdown links & anchors), `test_scheduler.py`, and `git diff --check`.
  - Independent CLI reproduction (`PYTHONHASHSEED=1,2,7`) matched Codex's reported byte counts and SHA-256 hashes identically: `small` (`70,058` B, `7dba8785...`), `full` (`70,355` B, `0c7a7161...`), with `actualRuntimeSpendUsd = 0.0`.
  - `skill_component`, `semantic_component`, and `aggregate` scale-6 HALF_UP integer math matched `Decimal(..., ROUND_HALF_UP)` with `0` drift across 37 boundary floats and 324 `supported/assessed` ratios; `TfidfIndex` verified `0.0` max IDF diff vs `TG-041` with zero cross-split leakage; `32/32` CLI path/junction/device/preflight probes exited cleanly with `rc = 2` ASCII stderr.

### Round 1 `SEC-STD-001` 8-Dimension Scorecard (`5/8` PASS)

| # | Dimension | Status | Linked Findings |
|---|---|---|---|
| 1 | AuthN / AuthZ / Data Privacy & Split Isolation | **PASS** | — |
| 2 | Input / Parser / Injection & Path Safety | **FAIL** | `TG42-R1-H1`, `TG42-R1-M2` |
| 3 | LLM / Pipeline, Matching Parity & Responsible AI | **FAIL** | `TG42-R1-H1`, `TG42-R1-M1`, `TG42-R1-M3` |
| 4 | Concurrency / Resource & Data Integrity | **PASS** | — |
| 5 | Budget & Fail-Closed Spend Guards (`USD 0.00 / USD 20.00`) | **PASS** | — |
| 6 | Frontend Security & Accessibility | **PASS** | `N/A` (`frontend/` untouched) |
| 7 | NFR-08 Telemetry & Secret / Synthetic Privacy Hygiene | **PASS** | — |
| 8 | Code Quality, Verifier & Test Integrity | **FAIL** | `TG42-R1-L1` + missing regression tests for `H1`/`M1`/`M2`/`M3` |

### Round 1 Structured Findings (`5` Open)

1. **`TG42-R1-H1` (`HIGH`) — `Cc`/`Cf` (ZWSP/BiDi) Smuggling, Bare-`str` Bypass & Unaccented Vietnamese Blind Spots in Zero-Sensitive-Attribute Audit (`eval/calibration/fairness.py:43-73`, `eval/calibration/calibrator.py:348-363`):**
   - **Proof:** On re-signed valid-manifest bundles, `eval.calibration.cli` accepted with **`rc = 0`** (`cohortTokenCount = 0, protectedAttributeMarkerCount = 0`): `job.description + " g\u200bender: x"`, `job.title + " cohort_\u200ben_standard"`, `profile.location = "Ha\u200b Noi"`, `job.description + "\x07"`, `job.location = "Ha \u202eNoi"`, and `job.description + " gioi tinh: nam"`. `audit_authorized_texts("age: 29")` and `audit_authorized_texts("cohort_en_standard")` silently iterated char-by-char and returned `0` hits; `_COHORT_TOKEN` missed `_cohort_unlisted` and `xcohort_unlisted`.
   - **Required Fix:** Reject bare `str`/`bytes` and non-iterables in `audit_authorized_texts()` with `ValueError`; reject any `Cc`/`Cf`/`Cs` character (permitting only `\n` as a multi-line delimiter in `authorized_text`, forbidding `\r`/`\t`/all other `Cc`/`Cf`/`Cs`, and forbidding `\n` in single-line fields in `_documents()`); fold Vietnamese diacritics (`đ`/`Đ` -> `d`, `NFD` strip `Mn`) and scan both NFKC-casefolded and diacritic-folded text for protected attributes (`gioi tinh`, `dan toc`, `ton giao`, `quoc tich`, `ngay sinh`, `tuoi`, `hon nhan`, `suc khoe`); match `re.compile(r"cohort_[\w-]+")` without `(?<!\w)`; add unit + re-signed corpus CLI regression tests.

2. **`TG42-R1-M1` (`MEDIUM`) — `location_component` / `_clean_location` Parity Divergence vs `MatchingEngine.java` (`eval/calibration/calibrator.py:65-67,164-185`):**
   - **Proof:** `_clean_location()` omits `ProjectionText.normalize()`'s NFC composition, `Cc`/`Cf`/`Cs` stripping, and newline preservation: `location_component(NFD("Hà Nội"), "Hà Nội")` returned `0` (Java: `1_000_000`); `location_component("\u200b", "Ha Noi")` returned `0` (Java: `None` / `UNKNOWN` — silently substituting `0.0` for `UNKNOWN`); `location_component("Ha Noi\nRemote", "Ha Noi Remote")` returned `1_000_000` (Java: `500_000`). Public `location_component(123, ...)` raised `AttributeError` and `experience_component([], ...)` raised `TypeError`. `Ranked.sort_key()` includes `-self.available_weight` even when `score is None`.
   - **Required Fix:** Mirror `ProjectionText.normalize()` faithfully in `_clean_location()` (CRLF/CR -> LF, `\t`/`Zs` -> `' '`, preserve `\n`, drop `Cc`/`Cf`/`Cs`, NFC, per-line space collapse/strip, outer strip, truncate to 120 code points & strip, lowercase); raise `ValueError` on non-`str` (except `None`) in `location_component()` and `experience_component()`; set effective tie-break weight to `0` when `score is None` in `Ranked.sort_key()`; add unit parity tests.

3. **`TG42-R1-M2` (`MEDIUM`) — Public API Fail-Open Validation Gaps & Unhandled Exceptions (`eval/calibration/fairness.py:91-110,182-201,265-323`, `eval/calibration/calibrator.py:187-195,243-245,310-346,366-382`):**
   - **Proof:** `audit_fairness()` and public `rank_document()` skip `validate_weights()` (silently accepting `(-1, 51, 40, 10)`, `(True, 49, 40, 10)`, `(0, 0, 50, 50)`, `(50, 50, 50, 50)`). `validate_weights({45: "a", 30: "b", 20: "c", 5: "d"})` silently accepted a `dict`. Missing `PROFILE_SEARCH` `query_id` in `held_result.*.rankings` raised raw `KeyError`; `audit_stage1(123)` and non-Mapping `qrels` raised raw `TypeError`. `_job_document()` and `_profile_document()` accepted arbitrary `experienceBand = "MEGA"` (`rc = 0` end-to-end).
   - **Required Fix:** Enforce `isinstance(weights, Sequence) and not isinstance(weights, (str, bytes))` in `validate_weights()`, call `validate_weights()` in `audit_fairness()`, validate via `aggregate()` in public `rank_document()` (keeping an internal pre-validated helper for hot loops), raise `ValueError` on missing ranking `query_id`, non-Sequence `cv_samples`, and non-Mapping `qrels`, and enforce `experienceBand in _BANDS` in `_job_document()`, `_profile_document()`, and `headline_styles()`.

4. **`TG42-R1-M3` (`MEDIUM`) — Counterfactual `headline_styles()` `#00001` IDF Collision With Real Corpus Profile `i = 0` (`eval/calibration/fairness.py:54-57,204-212`):**
   - **Proof:** `TG-037` numbers profiles starting at `#00001`. Hardcoding `#00001` collides with corpus profile `0` in `held.profile_index._idf` (`idf = 6.687` on `seed=20260601`) whenever profile `0` lands in `held_out` with `discoveryOptIn=True` (~60% of seeds), inflating `small` baseline `maxAbsoluteFitScoreDifference` from `0.011626` (collision-free) to `0.022873` (`+96.7%`).
   - **Required Fix:** Replace `#00001` in `headline_styles()` with guaranteed collision-free `#00000` (never emitted by `TG-037`), re-run `small` and `full` (`10k/1k`) determinism checks, and update the measured counterfactual table & JSON SHA-256 hashes in `IMPLEMENTATION-REPORT.md`.

5. **`TG42-R1-L1` (`LOW`) — Missing `eval/calibration/tests/__init__.py` Breaks Repo-Wide `unittest discover -s eval` (`eval/calibration/tests/`, `docs/coordination/tasks/TG-042/verify.py:32-38`):**
   - **Proof:** `python -B -m unittest discover -s eval -p test_*.py` discovers `23` tests across `dataset`/`experiments`/`metrics`/`synthetic`/`taxonomy` and `0` tests from `eval/calibration/tests/test_calibration.py`.
   - **Required Fix:** Add `eval/calibration/tests/__init__.py`, include it in `TG-042/verify.py:REQUIRED_ARTIFACTS`, and verify `python -B -m unittest discover -s eval -p test_*.py` runs all `eval/` suites including `TG-042`.

---

## Round 2 Audit (`TG-042 v0.2.0` — `2026-12-18`) — **`REVIEW_PASS`**

- **Audited Fingerprint (`7` non-Markdown files, canonical `raw_digest` SHA-256):**
  `c1fbfe25e143713564ae4450c60eb6ca2a98c73c32f2179da60218ddaee5c28a` — **EXACT MATCH** with [IMPLEMENTATION-REPORT.md](IMPLEMENTATION-REPORT.md) and [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md).
- **Verdict:** **`REVIEW_PASS`** (**`0` open CRITICAL/HIGH/MEDIUM/LOW findings**; **`5/5` Round 1 findings VERIFIED CLOSED**; `0` regressions; **`8/8` `SEC-STD-001` dimensions PASS**).
- **Empirical Round 1 Closures Verified (`5/5` CLOSED):**
  - **`TG42-R1-H1` (`CLOSED`):** Bare `str`/`bytes`/`bytearray`/`None`/`int`/empty iterables rejected; ZWSP `\u200b`, BiDi `\u202e`, soft-hyphen `\u00ad`, BEL `\x07`, NUL `\x00`, CRLF/TAB, lone surrogate `\ud800`, LF in single-line fields, fullwidth `"ｇｅｎｄｅｒ"`, combining-mark evasion (`"ge\u0301nder"`, `"co\u0301hort_evil"`), prefixed `_cohort_unlisted`/`xcohort_unlisted`, and all 8 accented/unaccented Vietnamese markers blocked across `11/11` end-to-end re-signed corpus probes on both splits (`rc = 2` ASCII stderr); `0` false positives across `demo-1` (`12`), `mvp-1` (`76`), `eval-1` (`258`) taxonomy labels/aliases and legitimate Vietnamese resumes.
  - **`TG42-R1-M1` (`CLOSED`):** `_clean_location()` mirrors `ProjectionText.normalize()` (`NFD("Hà Nội")` vs `NFC("Hà Nội")` -> `1_000_000`, `"\u200b"`/`"\u200b\u202e\x07\u00ad\ud800"` -> `None`/`UNKNOWN`, `"Ha Noi\nRemote"` vs `"Ha Noi Remote"` -> `500_000`, 120-cp truncation exact); non-`str` types raise `ValueError`; `Ranked.sort_key()` ignores `available_weight` when `score is None`.
  - **`TG42-R1-M2` (`CLOSED`):** `validate_weights()` rejects `dict`/`set`/`str`/`bytes`/`None`/`int`/bool/negative/sum!=100/`w_skill+w_sem==0`; both `audit_fairness()` and public `rank_document()` validate weights/components; missing ranking `query_id`, non-Sequence `cv_samples`, and non-Mapping `qrels` raise `ValueError`; arbitrary `experienceBand = "MEGA"` fails closed (`rc = 2`) on jobs, profiles, and `headline_styles()`.
  - **`TG42-R1-M3` (`CLOSED`):** Counterfactual tag switched from `#00001` to `#00000` (strictly OOV across both `calibration` and `held_out` TF-IDF vocabularies); counterfactual baseline max score delta verified seed-independent at `0.011626` (`small`) and `0.015571` (`full`), with non-counterfactual metrics 100% invariant vs `v0.1.0`.
  - **`TG42-R1-L1` (`CLOSED`):** `eval/calibration/tests/__init__.py` added and pinned in `TG-042/verify.py:REQUIRED_ARTIFACTS`; `python -B -m unittest discover -s eval -p test_*.py` discovers and passes **`47/47`** tests (`24` TG-042 + `23` prior).
- **Independent Gates Confirmed (`USD 0.00 / USD 20.00`):**
  - `unittest discover -s eval -p test_*.py` (`47/47` PASS), `TG-042/verify.py` (chaining `TG-041` -> `TG-036` + `CR-002`, exact `TG-041` AST allowlist), dynamic CI `TG-*/verify.py` selector, `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, and CI-parity Gitleaks (`0` leaks).
  - Independent `small` (`70,058` B, SHA-256 `2661948900c00cb7de397890dbc60bfed519a3bf4748247a6286dcc22cd65b88`) and `full` (`70,355` B, SHA-256 `0aae7b47249f81a6676830d2a23c7fcd6c137e9ed752a52bb4b1592a77d6e194`) CLI runs (`PYTHONHASHSEED=7`) matched Codex's report byte-for-byte.
  - `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`, `MatchingEngine.java`), `frontend/`, `fixtures/synthetic/`, 6 frozen Phase 1 docs, and 4 archives verified `0` diff bytes and `0` untracked files vs `803833a`.

### Final 8-Dimension `SEC-STD-001` Scorecard (`8/8` PASS)

| # | Dimension | Status |
|---|---|---|
| 1 | AuthN / AuthZ / Data Privacy & Split Isolation | **PASS** |
| 2 | Input / Parser / Injection & Path Safety | **PASS** |
| 3 | LLM / Pipeline, Matching Parity & Responsible AI | **PASS** |
| 4 | Concurrency / Resource & Data Integrity | **PASS** |
| 5 | Budget & Fail-Closed Spend Guards (`USD 0.00 / USD 20.00`) | **PASS** |
| 6 | Frontend Security & Accessibility | **PASS** |
| 7 | NFR-08 Telemetry & Secret / Synthetic Privacy Hygiene | **PASS** |
| 8 | Code Quality, Verifier & Test Integrity | **PASS** |

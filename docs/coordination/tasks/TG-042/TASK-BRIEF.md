# Task Brief — TG-042: Weight Calibration & Synthetic Fairness Audit

- **Task ID:** `TG-042` (**`M6.2 Ranking Evaluation` `3/4`**, **Phase 6 `6/7`**, overall `42/58` upon acceptance)
- **Brief Version:** `v1.0.0` (`2026-12-18`)
- **Author:** Antigravity (Technical Lead, Solution Architect & Independent `SEC-STD-001` Reviewer)
- **Execution Lead:** **Codex** (Senior Software Engineer — Calibration Engine, Counterfactual Synthetic Fairness Auditor, Hardened Offline CLI, Unit/Adversarial Tests, `TG-042/verify.py`, Implementation Report, Official Records & Local Git upon `REVIEW_PASS`)
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), restored standard Codex = Execution / Antigravity = Brief & Independent `SEC-STD-001` Reviewer delegation per Product Owner directive (`2026-12-18`), [CR-002](../../../change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md), [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md), and [AGENTS.md](../../../../AGENTS.md).
- **Predecessor & Branch:** `feature/TG-042-weight-calibration-fairness` branched from `TG-041 v0.2.0 ACCEPTED` commit `803833a25dc6d3c834662ac96141a4a9356d8d96` (`41/58` accepted; Phase 6 `5/7`, `M6.2` `2/4`; `V1`–`V8` applied; `USD 20.00` ceiling active).
- **Budget Guardrail:** Incremental spend **`USD 0.00`**; cumulative spend **`USD 0.00 / USD 20.00`** (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`, zero network or paid API calls).

---

## 1. Objective & Specification Traceability

Deliver a reproducible, pure-Python-stdlib offline **Matching Weight Calibration & Counterfactual Synthetic Fairness Audit** package (`eval/calibration/`) that calibrates `match-v1` component weights strictly on the **`calibration` split (`16` queries)**, evaluates baseline `45/30/20/5` vs calibrated weights in a single one-shot test on the untouched **`held_out` split (`32` queries)**, and audits counterfactual style-cohort fairness and Stage 1 legitimate-CV fairness across synthetic cohorts without leaking protected attributes or tuning on `held_out`:

- **Specification Traceability:**
  - [PRODUCT-ROADMAP.md](../../../product/PRODUCT-ROADMAP.md) L93 (`M6.2 Ranking Evaluation` · `TG-042`: *"Calibration on development set; held-out and synthetic fairness review"*).
  - [PRD.md](../../../product/PRD.md) L143, L162 (strictly separate development/calibration from held-out evaluation; document measured outcomes honestly including missed targets or zero lift; matching unknown handling and fairness review; no real hiring deployment).
  - [SRS-V2-ADDENDUM.md](../../../requirements/SRS-V2-ADDENDUM.md) L24–L25, L46 (`FR-32`, `FR-33`, `NFR-12`: zero sensitive attributes in ranking/features; keep `UNKNOWN` distinct from `CONFIRMED_MISSING`; Stage 1 legitimate-resume FPR `<= 1%` target with binomial confidence intervals; zero automatic candidate rejection).
  - Production reference parity: `backend/src/main/java/com/talentgraph/ai/discovery/MatchingEngine.java` (`match-v1`: baseline weights `45 / 30 / 20 / 5` across `skill` / `semantic` / `experience` / `other`, renormalized strictly over `AVAILABLE` components with zero unknown-to-zero substitution).

---

## 2. Scope, Architecture & Hard Invariants

### Allowed Modifications (`eval/calibration/`, `docs/coordination/tasks/TG-042/`)
1. **`eval/calibration/__init__.py`**: Package boundary and `CALIBRATION_VERSION = "tg-calibration-v1"`.
2. **`eval/calibration/calibrator.py`**:
   - **Exact `MatchingEngine.java` (`match-v1`) Offline Mirror:**
     - Implements the four evidence-backed components identically to `MatchingEngine.java`:
       1. `skill`: exact `(canonicalSkillId, taxonomyVersion)` intersection over deduplicated requirements (`SUPPORTED` vs `CONFIRMED_MISSING` vs `UNKNOWN`); `UNKNOWN` when `assessed == 0` (never scored as `0.0`); `score = supported / assessed` rounded half-up to scale `6`.
       2. `semantic`: `1.0 - cosine_distance` clamped to `[0.0, 1.0]` rounded to scale `6` (using offline `eval-1` TF-IDF cosine from `eval/experiments/retrievers.py`, with optional diagnostic comparison against `mock:hash-1536`); `UNAVAILABLE` when vector missing.
       3. `experience`: `abs(profileOrdinal - jobOrdinal)` over `ENTRY=0, MID=1, SENIOR=2` (`0 -> 1.0`, `1 -> 0.5`, `>=2 -> 0.0`); `UNKNOWN` when either band absent.
       4. `other`: trimmed lowercase location alignment (`exact` or substring match -> `1.0`, either contains `"remote"` -> `0.5`, else `0.0`); `UNKNOWN` when either location absent.
     - **Aggregation & Renormalization:** Aggregates strictly over `AVAILABLE` components with non-negative integer weights `(w_skill, w_semantic, w_experience, w_other)` summing to `100` (if `availableWeight == 0`, overall fit is `UNKNOWN`).
     - **Deterministic Ordering:** `(AVAILABLE DESC, score DESC, availableWeight DESC, unsigned docId ASC)` using canonical lowercase 36-char hyphenated UUIDs (`_parse_canonical_uuid`).
   - **Strict Calibration-Split-Only Grid Search (`calibration` split ONLY):**
     - Generates a deterministic integer simplex grid summing to `100` (e.g., step `10` with each weight `>= 0` and at least `skill + semantic > 0`, explicitly including the baseline `(45, 30, 20, 5)`).
     - Evaluates every candidate weight tuple strictly on **`calibration` split queries (`16` queries) and `calibration` split authorized corpus documents** via `TG-040` `evaluate_ranking_run()` (`min_relevant_grade=2`, `ks=(5, 10)`).
     - Selects the best tuple deterministically: maximize macro `nDCG@10`, tie-break by macro `Precision@10`, then `MRR`, then smallest L1 distance to baseline `(45, 30, 20, 5)`, then tuple lexicographic order.
     - **Zero Held-Out Leakage Invariant:** The calibration function MUST NEVER receive `held_out` queries, `held_out` qrels, or `held_out` documents as inputs.
   - **One-Shot Held-Out Evaluation (`held_out` split ONLY):**
     - Evaluates exactly two configurations on the untouched **`held_out` split (`32` queries)** and **`held_out` authorized corpus**: (a) baseline `(45, 30, 20, 5)` and (b) the single `calibration`-selected tuple.
     - Reports full `TG-040` metrics (`Precision@5/10`, `Recall@10`, `MRR`, `nDCG@5/10`, `byTaskType`) and exact signed deltas (`calibrated - baseline`), transparently flagging whether calibrated weights improved, matched, or regressed vs `(45, 30, 20, 5)` (`offlineEvaluationOnly = true`; production `MatchingEngine.java` stays unchanged in `TG-042`).
3. **`eval/calibration/fairness.py`**:
   - **Audit-Time-Only Sidecar Isolation:** Reads `fairnessCohort` (`cohort_en_standard`, `cohort_vi_diacritics`, `cohort_bilingual_vi_en`, `cohort_concise_style`) strictly from `eval_sidecar.jsonl` at audit time — NEVER injects cohort labels into ranking or matching inputs.
   - **Programmatic Zero-Sensitive-Attribute & Counterfactual Style-Invariance Audit (`FR-32`, `NFR-12`):**
     - Verifies that zero `cohort_*` tokens or protected demographic attributes appear in any authorized matching/retrieval text.
     - Constructs deterministic synthetic counterfactual profile quadruplets sharing identical `(skills, experienceBand, location)` while varying ONLY the 4 `TG-037` headline formatting styles (`cohort_en_standard`, `cohort_vi_diacritics`, `cohort_bilingual_vi_en`, `cohort_concise_style`), and measures max absolute fit-score difference and rank shift across styles under both baseline `(45, 30, 20, 5)` and calibrated weights (explicitly explaining any residual semantic-component headline sensitivity honestly!).
   - **Held-Out Cohort Exposure Parity (`PROFILE_SEARCH`):**
     - Compares each cohort's share of eligible `held_out` profiles (`discoveryOptIn is True`) vs its Top-10 exposure share across `held_out` `PROFILE_SEARCH` queries, computing `min/max` exposure ratio, max absolute share gap, and per-cohort mean score for both baseline and calibrated weights.
   - **Stage 1 Legitimate-CV Subgroup Fairness Parity (`FR-26`, `FR-33`, `NFR-12`):**
     - Reuses `TG-041` `run_stage1_ablation()` on `held_out` CV samples to report per-category pass rate, `FPR`, `FR-26` `spamFalsePositiveCount`, and exact Clopper–Pearson / Wilson 95% CIs across all 8 legitimate categories (`legit_en_standard`, `legit_vi_diacritics`, `legit_bilingual_vi_en`, `legit_junior_fresher`, `legit_short_minimal`, `legit_incomplete_sections`, `legit_divider_table_layout`, `legit_career_changer`), preserving honest small-n upper-bound disclosure.
4. **`eval/calibration/cli.py`**:
   - Offline deterministic CLI (`python -B -m eval.calibration.cli`) supporting `--preset {small,full}`, `--seed`, optional verified `--corpus-dir` / `--dataset-dir` (paired only), `--step` (bounded grid step in `{5, 10, 20}`, default `10`), and `--output-json`.
   - Enforces full `SEC-STD-001` & `TG-040`/`TG-041` fail-closed parity: preflight `--output-json` validation BEFORE running (blocking root, directory, existing non-directory ancestors, symlinks/junctions, repo paths outside `eval/out/`, leading/trailing whitespace, control/wildcard/colon/drive-relative paths), TOCTOU-free manifest + raw-byte SHA-256 verification of corpus & dataset (`queries.jsonl`, `qrels.jsonl`, `manifest.json`), opted-out & cross-split qrel rejection across BOTH `calibration` and `held_out` splits, strict `allow_nan=False` atomic JSON write producing **100% byte-identical** deterministic artifacts (wall-clock telemetry emitted separately on ASCII stdout), and clean ASCII stderr (`rc=2`) with zero unhandled tracebacks.
5. **`eval/calibration/tests/test_calibration.py`**:
   - Comprehensive `unittest` suite covering:
     - Exact `MatchingEngine.java` (`match-v1`) formula parity (`45/30/20/5`, `UNKNOWN` exclusion/renormalization, `CONFIRMED_MISSING` vs `UNKNOWN`, experience/location/semantic edge cases, unsigned UUID tie-break).
     - Strict `calibration` vs `held_out` zero-leakage proof (mutating `held_out` qrels MUST NOT change the selected calibrated weight tuple!).
     - Counterfactual style-invariance and cohort exposure audit checks + zero-sensitive-attribute proof.
     - Adversarial security probes: invalid weights (negative, bool, sum != 100), tampered valid-manifest bundles (opted-out profile qrel, missing `queryText`, cross-split leakage, corrupt JSONL), unsafe `--output-json` paths (repo outside `eval/out`, file-as-parent, drive-relative), invalid `--step`/`--seed`, and byte-identical CLI determinism.
6. **`docs/coordination/tasks/TG-042/verify.py`**:
   - ASCII-only verifier chaining `TG-041/verify.py`, verifying immutable baselines untouched vs `803833a25dc6d3c834662ac96141a4a9356d8d96`, enforcing alias-independent AST stdlib allowlist (`ALLOWED_TOP_IMPORTS` identical to `TG-041/verify.py`) across all `eval/**/*.py`, running `eval/calibration/tests/test_calibration.py`, and verifying two live `--preset small` CLI runs write byte-identical deterministic JSON artifacts with non-bool numeric `actualRuntimeSpendUsd == 0.0` and zero held-out tuning leakage.
7. **Task Documentation (`docs/coordination/tasks/TG-042/`):**
   - `IMPLEMENTATION-REPORT.md` (measured `small` & `full` `10k/1k` calibration vs held-out tables, counterfactual & cohort exposure fairness tables, Stage 1 subgroup fairness table, verified gates, exact non-Markdown `raw_digest` SHA-256).
   - `INTERVIEW-NOTES.md` (Vietnamese with English technical terms: calibration vs held-out anti-overfitting discipline, counterfactual synthetic fairness vs real demographic fairness limitations, `UNKNOWN` renormalization).

### Strictly Out of Scope / Immutable Baselines (`0` Changes)
- **`backend/` (100% untouched — `0` diff bytes, `0` untracked files)**, including `V1`–`V8`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`, and `MatchingEngine.java`.
- **`frontend/` (100% untouched)**, **`fixtures/synthetic/` (100% untouched)**, 6 frozen Phase 1 docs, and 4 Phase 1 archives.
- Zero external Python dependencies (strict `TG-041/verify.py` `ALLOWED_TOP_IMPORTS` compliance), zero network/AI calls (`USD 0.00`), no remote push, no merge to `main`.

---

## 3. Acceptance Criteria & Handover Protocol

1. **Architecture Plan First (`AGENTS.md` L10):** Codex presents a concise architecture plan and file inventory on `feature/TG-042-weight-calibration-fairness` (or proceeds directly once approved) before writing code.
2. **Calibration Discipline:** Weight selection uses strictly `calibration` (`16` queries) with programmatic test proof that `held_out` mutations never influence weight selection; one-shot `held_out` (`32` queries) evaluation reports baseline `45/30/20/5` vs calibrated weights honestly on both `small` and `full` (`10k/1k`).
3. **Fairness & Responsible AI Audit:** Counterfactual 4-cohort style invariance, `held_out` `PROFILE_SEARCH` cohort exposure ratios, zero-sensitive-attribute proof, and Stage 1 8-legitimate-category FPR parity with exact Wilson & Clopper–Pearson 95% CIs are computed deterministically and reported transparently without fabricating or hiding residual deltas.
4. **All Automated Gates Pass (`USD 0.00 / USD 20.00`):** `test_calibration.py`, `TG-042/verify.py` (chaining `TG-041` -> `CR-002`), `verify_cr002.py`, dynamic CI latest verifier (`TG-042/verify.py`), `test_scheduler.py`, byte-identical `small` & `full` (`10k/1k`) CLI double runs, CI-parity Gitleaks (`0` leaks), and untouched `backend/` / `frontend/` / `fixtures/synthetic/`.
5. **Independent Review Handoff:** Codex updates `docs/coordination/tasks/TG-042/IMPLEMENTATION-REPORT.md` (with exact non-Markdown `raw_digest` SHA-256) and `docs/coordination/WORKFLOW-STATUS.md` (`READY_FOR_REVIEW`), leaving the workspace uncommitted for Antigravity's independent `SEC-STD-001` (8-dimension) adversarial review. Local commit (`42/58`) follows Antigravity's `REVIEW_PASS`.

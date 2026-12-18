# Task Brief — TG-040: Search Quality Metrics & Stage 1 Screening Evaluator

- **Task ID:** `TG-040` (**`M6.2 Ranking Evaluation` `1/4`**, **Phase 6 `4/7`**, overall `40/58` upon acceptance)
- **Version:** `v1.0.0` (`2026-12-18`)
- **Branch / Parent:** `feature/TG-040-search-quality-metrics` from `TG-039 v0.2.1 ACCEPTED` commit `fd506d58aa9b34c740c1707c6e64d3eaffd73459`
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget Guardrail:** Incremental spend `USD 0.00`; cumulative spend `USD 0.00 / USD 20.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`).

---

## 1. Objective & Specification Traceability

Open **Milestone `M6.2 Ranking Evaluation`** by delivering an independently verified, pure-stdlib IR ranking & Stage 1 CV-screening metrics engine (`eval/metrics/`) ready for `TG-041` ranking experiments, `TG-042` calibration/fairness audits, and `TG-043` evaluation reporting:

- **Specification Traceability:**
  - [PRODUCT-ROADMAP.md](../../../product/PRODUCT-ROADMAP.md) L91 (`M6.2 Ranking Evaluation` · `TG-040`: *"Verified Precision/Recall/MRR/nDCG calculations"*).
  - [PRD.md](../../../product/PRD.md) L132–L134 (`Precision@10`, `Recall@10`, `MRR`, `nDCG@10` on independently labeled held-out split).
  - [SRS-V2-ADDENDUM.md](../../../requirements/SRS-V2-ADDENDUM.md) L25, L46 (`FR-33` & `NFR-12`: Stage 1 CV Quality Gate Precision/Recall/F1/Confusion Matrix and legitimate-resume FPR `<= 1%` target reported with binomial confidence intervals; `FR-26` legitimate-CV `SUSPECTED_SPAM` false-positive tracking).

---

## 2. Scope & Invariants

### Allowed Modifications (`eval/metrics/`, `docs/coordination/tasks/TG-040/`, and AST `"math"` allowlist alignment)
1. **Shared `eval/` AST Allowlist Alignment (`docs/coordination/tasks/TG-037..039/verify.py`):** Authorize adding Python stdlib `"math"` (pure IEEE-754 floating-point arithmetic, zero I/O/network/dynamic execution) to `ALLOWED_TOP_IMPORTS` so `eval/metrics/` and `TG-041`–`TG-043` use exact stdlib `math.log2`/`math.lgamma`/`math.sqrt`/`math.isfinite` while keeping the entire chained verifier suite (`TG-040 -> TG-039 -> TG-038 -> TG-037 -> TG-036 -> CR-002`) executable standalone and chained.
2. **`eval/metrics/__init__.py`**: Package boundary and `METRICS_ENGINE_VERSION = "tg-metrics-v1"`.
3. **`eval/metrics/ranking.py`**:
   - Exact verified `precision_at_k`, `recall_at_k`, `reciprocal_rank`, `dcg_at_k`, `idcg_at_k`, `ndcg_at_k` (standard TREC exponential gain `(2^rel - 1) / log2(rank + 1)`), and macro-aggregated `evaluate_ranking_run` (with per-query, per-task, and per-split breakdowns).
   - Fail-closed guards: reject duplicate doc IDs in ranked lists (anti-gaming), reject `bool`/non-`int`/out-of-range grades or `k`, reject extra unknown query IDs, treat omitted query IDs as empty rankings (`0.0`), and enforce finite IEEE-754 outputs (`math.isfinite`).
4. **`eval/metrics/screening.py`**:
   - Exact Stage 1 CV Quality Gate multi-class 8x8 `V7_SCREENING_STATUSES` confusion matrix, per-category 15-category breakdown, binary Stage 1 gate `TP/TN/FP/FN`, `Precision/Recall/F1`, legitimate-resume `FPR`, leak-through `FNR`, and `FR-26` legitimate-to-`SUSPECTED_SPAM` false-positive counter.
   - Pure-stdlib exact **Wilson score** and **exact Clopper-Pearson** 95% binomial confidence intervals (using log-space `math.lgamma` binomial tails + monotonic bisection accurate to `<= 1e-12`, bounded `trials <= 100,000`), reporting both `pointEstimateMeetsTarget` and `clopperPearsonUpperBoundMeetsTarget` against `NFR-12` (`<= 0.01`).
5. **`eval/metrics/cli.py`**: Offline deterministic CLI (`python -B -m eval.metrics.cli`) supporting `--mode self-check` and `--mode evaluate-run` (verifying `TG-039` dataset manifest SHA-256/`bundleSha256` parity fail-closed, rejecting cross-split query leakage, enforcing safe paths, strict duplicate-key/`NaN`-rejecting JSON parsing, `allow_nan=False` atomic JSON output restricted to `eval/out/`, ASCII-safe stdout/stderr, and clean `rc=2` errors).
6. **`eval/metrics/tests/test_metrics.py`**: Comprehensive `unittest` suite covering golden hand-computed analytical values for all IR & screening metrics, exact Clopper-Pearson/Wilson CI reference proofs, end-to-end `TG-039` `held_out` integration (oracle/reverse/cross-split/tampered-manifest), adversarial path/JSON/unhashable/DoS security tests, and CLI double-run determinism.
7. **`docs/coordination/tasks/TG-040/verify.py`**: Chains `TG-039/verify.py`, verifies immutable baselines (`backend/`, `frontend/`, `fixtures/synthetic/`, `V1`–`V8`, 6 frozen Phase 1 docs, 4 archives) untouched vs `fd506d58aa9b34c740c1707c6e64d3eaffd73459`, enforces alias-independent AST allowlist across all `eval/**/*.py`, runs `test_metrics.py`, and verifies two live `--mode self-check` CLI runs produce byte-identical ASCII JSON output with `allAnalyticalChecksPassed == True`.

### Strictly Out of Scope / Immutable Baselines (`0` Changes)
- **`backend/` (100% untouched)**, **`frontend/` (100% untouched)**, **`fixtures/synthetic/` (100% untouched)**, `V1`–`V8`, 6 frozen Phase 1 docs, and 4 Phase 1 archives.
- Zero external Python dependencies, zero network/AI calls (`USD 0.00`), no remote push, no merge to `main`.

---

## 3. Acceptance Criteria

1. Golden analytical unit tests match hand-computed exact formulas for `Precision@K`, `Recall@K`, `MRR`, `DCG@K`, `IDCG@K`, `nDCG@K`, Stage 1 confusion matrix, Wilson 95% CI, and exact Clopper-Pearson 95% CI to `<= 1e-12` tolerance.
2. End-to-end evaluation against a verified `TG-039` `held_out` split passes with oracle `nDCG@10 == 1.0`, rejects cross-split query injection and tampered manifests fail-closed, and rejects duplicate/invalid inputs cleanly.
3. All automated gates pass (`test_metrics.py`, `TG-040/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, Gitleaks `0` leaks, untouched `backend/` & `frontend/`).
4. Isolated read-only `research` subagent issues **`REVIEW_PASS`** (`0` open findings, **`8/8` `SEC-STD-001` PASS**).

# Task Brief — TG-039: Labeled Evaluation Dataset (Independent Qrels & Held-Out Splits)

- **Task ID:** `TG-039` (**`M6.1 Dataset Engineering` `3/3 COMPLETE`**, **Phase 6 `3/7`**, overall `39/58` upon acceptance)
- **Version:** `v1.0.0` (`2026-12-17`)
- **Branch / Parent:** `feature/TG-039-labeled-evaluation-dataset` from `TG-038 v0.2.0 ACCEPTED` commit `8afd35a6dc00fb2067a46538418ad1e62c5dee7c`
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget Guardrail:** Incremental spend `USD 0.00`; cumulative spend `USD 0.00 / USD 20.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`).

---

## 1. Objective & Specification Traceability

Complete **Milestone `M6.1 Dataset Engineering` (`3/3`)** by delivering a deterministic, independently labeled search & CV-screening evaluation dataset builder (`eval/dataset/`) with strict `calibration` vs `held_out` separation (`0` query overlap, `0` document overlap, `0` cross-split duplicate leakage) ready for `TG-040`–`TG-043` metrics, ranking experiments, and fairness calibration:

- **Specification Traceability:**
  - [PRODUCT-ROADMAP.md](../../../product/PRODUCT-ROADMAP.md) L90 (`M6.1 Dataset Engineering` · `TG-039`: *"Independent relevance labels and held-out split"*).
  - [PRD.md](../../../product/PRD.md) L132–L134 (independent labels for Keyword/Semantic/Hybrid `Precision@10`, `Recall@10`, `MRR`, `nDCG@10` on held-out split).
  - [SRS-V2-ADDENDUM.md](../../../requirements/SRS-V2-ADDENDUM.md) L25 (`FR-33`: separated `calibration` and `held_out` 15-category synthetic CV screening evaluation splits).

---

## 2. Scope & Invariants

### Allowed Modifications (`eval/dataset/`, `docs/coordination/tasks/TG-039/`)
1. **`eval/dataset/__init__.py`**: Package boundary and `DATASET_BUILDER_VERSION = "tg-eval-dataset-v1"`.
2. **`eval/dataset/queries.py`**: Curated immutable set of **48 synthetic evaluation queries** (`24` `JOB_SEARCH` + `24` `PROFILE_SEARCH` across all 8 archetypes, split `16` `calibration` / `32` `held_out`, mixing natural-language & `eval-1` synonym phrasing without literal copy-paste of corpus titles/headlines, strictly hygiene-validated).
3. **`eval/dataset/builder.py`**:
   - Builds independent graded relevance judgments (`0` = Not Relevant, `1` = Marginal, `2` = Relevant, `3` = Highly Relevant) strictly from hidden ground-truth `eval_sidecar.jsonl` archetype + structured skill overlap + experience band + location criteria (completely independent of FTS/embedding/RRF retrieval scores).
   - Enforces **strict split isolation**: `calibration` queries judge ONLY `calibration` documents; `held_out` queries judge ONLY `held_out` documents (`0` document overlap across splits).
   - Enforces **privacy opt-in invariant**: profiles with `discoveryOptIn == False` are NEVER assigned positive relevance (`grade > 0`) in Recruiter profile search qrels.
   - Extracts & verifies the 15-category `FR-33` CV screening labeled split (`cv_eval_labels.jsonl`) preserving `0` cross-split duplicate leakage.
   - Streams outputs atomically (`queries.jsonl`, `qrels.jsonl`, `cv_eval_labels.jsonl`, `manifest.json`) via `ExitStack` + same-FS temp staging + `os.replace()` (`manifest.json` last), enforcing extended/device/UNC path rejection, symlink/Windows-junction rejection across uncollapsed and collapsed paths, and repository containment strictly to gitignored `eval/out/`.
   - Includes `audit_labeled_dataset()` verifying `0` leakage, non-degenerate positives/negatives per query, opt-in privacy compliance, and manifest SHA-256 parity.
4. **`eval/dataset/cli.py`**: Offline CLI (`python -B -m eval.dataset.cli`) emitting ASCII-safe JSON summaries (`ensure_ascii=True`) with clean `rc=2` error handling.
5. **`eval/dataset/tests/test_dataset.py`**: Thorough `unittest` suite covering determinism, zero query/document/duplicate leakage, opt-in privacy enforcement, graded relevance rubric coverage (`0/1/2/3`), corpus-manifest tamper detection, path/symlink/extended-prefix security rejections, zero FD leaks, and CLI determinism.
6. **`docs/coordination/tasks/TG-039/verify.py`**: Chains `TG-038/verify.py` (`TG-037` -> `TG-036` -> `CR-002`), verifies `backend/`, `frontend/`, `fixtures/synthetic/`, `V1`–`V8`, 6 frozen docs, and 4 archives untouched, enforces alias-independent AST stdlib allowlist across all `eval/**/*.py`, runs `test_dataset.py`, and verifies two live deterministic CLI runs (`--preset small`) produce byte-identical manifests with `audit.allPassed == True`.

### Strictly Out of Scope / Immutable Baselines (`0` Changes)
- **`backend/` (100% untouched)**, **`frontend/` (100% untouched)**, **`fixtures/synthetic/` (100% untouched)**, `V1`–`V8`, 6 frozen Phase 1 docs, and 4 Phase 1 archives.
- Zero external Python dependencies, zero network/AI calls (`USD 0.00`), zero large generated `.jsonl` files committed to Git, no remote push, no merge to `main`.

---

## 3. Acceptance Criteria

1. Independent qrels (`48` queries across `JOB_SEARCH` and `PROFILE_SEARCH`) and `15`-category CV screening evaluation labels build deterministically on both `--preset small` (`1,000` profiles / `100` jobs) and `--preset full` (`10,000` profiles / `1,000` jobs) with 100% byte-identical `bundleSha256` across independent runs.
2. Automated leakage audit passes `100%`: `0` query ID overlap, `0` judged document ID overlap between `calibration` and `held_out`, `0` opted-out private profiles in positive recruiter qrels, `0` cross-split CV duplicates, `0` leaked fairness cohort tokens, and every query has both positive (`>= 2`) and hard-negative (`0`) judgments.
3. All automated gates pass (`test_dataset.py`, `TG-039/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, Gitleaks `0` leaks, untouched `backend/` & `frontend/`).
4. Isolated read-only `research` subagent issues **`REVIEW_PASS`** (`0` open findings, **`8/8` `SEC-STD-001` PASS**).

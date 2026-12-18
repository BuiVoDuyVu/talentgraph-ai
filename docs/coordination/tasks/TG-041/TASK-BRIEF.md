# Task Brief — TG-041: Ranking & Model Experiments + Stage 1 Quality-Gate Ablation

- **Task ID:** `TG-041` (**`M6.2 Ranking Evaluation` `2/4`**, **Phase 6 `5/7`**, overall `41/58` upon acceptance)
- **Version:** `v1.0.1` (`2026-12-18`) — added zero-semantics-change internal validation deduplication in `eval/metrics/ranking.py` so `evaluate_ranking_run()` validates each qrel map once rather than 15× per system at `10,000`-profile scale.
- **Branch / Parent:** `feature/TG-041-ranking-experiments` from `TG-040 v0.2.0 ACCEPTED` commit `0467ee79a63885bb28e2771b16bd9cfd6f0d3a92`
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget Guardrail:** Incremental spend `USD 0.00`; cumulative spend `USD 0.00 / USD 20.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`).

---

## 1. Objective & Specification Traceability

Execute comparable, deterministic offline **Keyword vs Semantic vs Hybrid RRF ranking experiments** and **Stage 1 Without-vs-With Quality Gate ablation** on the verified `TG-039` held-out split (`small` and `full` `10,000` profiles / `1,000` jobs / `300` CVs), measured exclusively by the `TG-040` verified metrics engine:

- **Specification Traceability:**
  - [PRODUCT-ROADMAP.md](../../../product/PRODUCT-ROADMAP.md) L92 (`M6.2 Ranking Evaluation` · `TG-041`: *"Comparable baseline/semantic/hybrid experiments"*).
  - [PRD.md](../../../product/PRD.md) L132–L134, L143 (measure Keyword baseline, Semantic, and Hybrid `Precision@10`, `Recall@10`, `MRR`, `nDCG@10` on identical eligibility filters and independent held-out labels; evaluate `Hybrid Precision@10 >= 0.80` honestly as a hypothesis — report missed targets transparently without fabrication).
  - [SRS-V2-ADDENDUM.md](../../../requirements/SRS-V2-ADDENDUM.md) L25 (`FR-33`: Without-vs-With Stage 1 Quality Gate ablation measuring noise blocked, prompt injections blocked, local latency, and modeled Stage 2 cost avoided).

---

## 2. Scope & Invariants

### Allowed Modifications (`eval/experiments/`, `eval/metrics/ranking.py`, `docs/coordination/tasks/TG-041/`)
1. **`eval/experiments/__init__.py`**: Package boundary and `EXPERIMENTS_VERSION = "tg-experiments-v1"`.
2. **`eval/experiments/retrievers.py`**:
   - Builds strictly authorized split-isolated retrieval documents matching `CanonicalProjectionSerializer.java` & `JdbcSearchCorpus.java` (`JOB` published docs; `PROFILE` strictly `discoveryOptIn is True` with `SUPPORTED` skills only, excluding `CONFIRMED_MISSING`; ZERO access to `eval_sidecar.jsonl` `archetype`/`fairnessCohort` or `qrels`).
   - Implements comparable deterministic offline retrievers with exact unsigned UUID tie-breaking (`uuid.UUID(id).int`):
     - `keyword_pg_fts`: exact mirror of `JdbcKeywordSearchRepository.java` (`plainto_tsquery('simple', q)` strict AND-conjunction TF density).
     - `keyword_bm25`: Okapi BM25 (`k1 = 1.2, b = 0.75`) OR-lexical baseline preserving technical tokens (`c++`, `c#`, `.net`, `node.js`, `ci/cd`).
     - `semantic_mock_hash1536`: exact mirror of `MockEmbeddingProvider.java` (`mock:hash-1536:v1:1536`: Unicode whitespace tokens -> SHA-256 uint32 `% 1536` -> L2-normalized cosine similarity).
     - `semantic_tfidf_eval1`: offline `eval-1` taxonomy-normalized TF-IDF cosine retriever (`eval/taxonomy/assets/eval-1.json`) mapping unambiguous synonyms (`k8s`, `psql`, `ts`, `spring-boot`, `py`, `golang`, etc.) to canonical skill concepts at `USD 0.00`.
     - Exact rational `rrf_fuse` (`ReciprocalRankFusion.java` `1/(k + rank)` with `math.gcd` exact ordering + unsigned UUID tie-break) evaluating `hybrid_rrf_pg_fts_mock_k60`, `hybrid_rrf_bm25_mock_k60`, `hybrid_rrf_pg_fts_eval1_k60`, and RRF constant ablation `hybrid_rrf_bm25_eval1_k{20,40,60,80,100}`.
   - Evaluates all systems identically via `TG-040` `evaluate_ranking_run()` on `held_out` (`K = 5, 10`) and produces an explicit honest `prdHypothesisCheck` (`Hybrid Precision@10 >= 0.80`).
3. **`eval/experiments/stage1_ablation.py`**:
   - Runs a faithful Python mirror of `Stage1CvQualityGate.java` (`stage1-v2.0.0`), `TextNormalizer.java`, and `SimHash64.java` (`hamming <= 6` owner-scoped duplicate/near-duplicate check) on the `held_out` CV screening samples (`FR-33`).
   - Evaluates via `TG-040` `evaluate_stage1_screening()` (8×8 `V7` confusion matrix, 15 categories, `FPR`, Wilson & exact Clopper–Pearson 95% CIs, `FR-26` `spamFalsePositiveCount`).
   - Reports Without-vs-With Stage 1 Quality Gate ablation (calls avoided, prompt injections blocked, spam/noise blocked, and clearly labeled `MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND` `AiCostEstimator.java`-formula cost avoidance with `actualRuntimeSpendUsd = 0.0`).
4. **`eval/experiments/cli.py`**: Offline deterministic CLI (`python -B -m eval.experiments.cli`) supporting `--preset {small,full}`, `--seed`, `--split`, optional verified `--corpus-dir` / `--dataset-dir` (enforcing cryptographic `corpusBundleSha256` + `seed` + `preset` + `taxonomy` linkage), and atomic `--output-json` (`write_metrics_report_atomic`, `allow_nan=False`, byte-identical deterministic JSON artifact; wall-clock telemetry emitted separately in stdout).
5. **`eval/experiments/tests/test_experiments.py`**: Comprehensive `unittest` suite verifying `mock:hash-1536` dense vs sparse parity, exact rational RRF tie-break parity, strict `discoveryOptIn` & split isolation (zero leakage), Stage 1 ablation accuracy & `0` prompt-injection leak-through, corpus-dataset mismatch & path security rejections, and byte-identical CLI determinism.
6. **`docs/coordination/tasks/TG-041/verify.py`**: Chains `TG-040/verify.py`, verifies immutable baselines untouched vs `0467ee79a63885bb28e2771b16bd9cfd6f0d3a92`, enforces alias-independent AST stdlib allowlist across all `eval/**/*.py`, runs `test_experiments.py`, and verifies two live `--preset small` CLI runs write byte-identical deterministic JSON artifacts.

### Strictly Out of Scope / Immutable Baselines (`0` Changes)
- **`backend/` (100% untouched)**, **`frontend/` (100% untouched)**, **`fixtures/synthetic/` (100% untouched)**, `V1`–`V8`, 6 frozen Phase 1 docs, and 4 Phase 1 archives.
- Zero external Python dependencies, zero network/AI calls (`USD 0.00`), no remote push, no merge to `main`.

---

## 3. Acceptance Criteria

1. Comparable Keyword (`pg_fts`, `bm25`), Semantic (`mock:hash-1536`, `eval-1` TF-IDF), and Hybrid RRF (`k = 20, 40, 60, 80, 100`) experiments run deterministically on both `small` and `full` (`10,000` profiles / `1,000` jobs) `held_out` splits with byte-identical output JSON across runs and honest `PRD.md` hypothesis reporting.
2. Stage 1 Without-vs-With Quality Gate ablation runs on `held_out` CV samples across all 15 `FR-33` categories, reporting exact `TG-040` confusion matrix, Wilson & Clopper–Pearson 95% FPR CIs, `0` prompt-injection leak-through, and explicitly labeled model-projected cost avoidance (`USD 0.00` actual spend).
3. All automated gates pass (`test_experiments.py`, `TG-041/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, Gitleaks `0` leaks, untouched `backend/` & `frontend/`).
4. Isolated read-only `research` subagent issues **`REVIEW_PASS`** (`0` open findings, **`8/8` `SEC-STD-001` PASS**).

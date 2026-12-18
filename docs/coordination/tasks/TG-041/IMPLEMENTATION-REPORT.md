# TG-041 v0.2.0 implementation report

- **Submission:** `feature/TG-041-ranking-experiments` at parent `0467ee79a63885bb28e2771b16bd9cfd6f0d3a92` (`TG-040 v0.2.0 ACCEPTED`). [Task brief v1.0.1](TASK-BRIEF.md) · [Independent review](REVIEW-REPORT.md) · [Interview notes](INTERVIEW-NOTES.md)
- **Authority & Operating Mode:** Implemented under standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget and progress:** Incremental and cumulative spend are `USD 0.00` under the `USD 20.00` lifetime cap (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). **ACCEPTED** after isolated Round 2 `SEC-STD-001` `REVIEW_PASS` (`7cc936cc`, `5/5` Round 1 findings closed, `0` open findings, **`8/8` `SEC-STD-001` PASS**, `66/66` adversarial probes PASS). Accepted roadmap progress advances to **41/58**, Phase 6 **5/7**, and `M6.2 Ranking Evaluation` **2/4**.

## Round 1 Finding Remediations (`5/5` Fixed in `v0.2.0`)

| ID | Severity | Resolution in `v0.2.0` |
| --- | --- | --- |
| `TG41-R1-H1` | `HIGH` | Added faithful `normalize_cv_text()` mirroring `TextNormalizer.java` (CRLF/CR->LF, TAB/`Zs`->ASCII space, strip `Cc`/`Cf`/`Cs` invisible zero-width/BiDi smuggling chars, NFC, per-line space collapse/trim, strip outer blank lines) in `eval/experiments/stage1_ablation.py`, applied before hashing, `simhash64()`, and screening; replaced ASCII repeated-run regex with full Unicode `L*`/`Nd` `_has_repeated_alnum_run()`; aligned `_simhash_tokenize()` to Java `Character.isLetterOrDigit` (`L*`/`Nd` excluding `Nl`/`No`); validated `str`/`bool` inputs in `screen_cv_sample()`/`simhash64()` and unsigned uint64 inputs in `hamming64()`. |
| `TG41-R1-H2` | `HIGH` | Hardened `build_authorized_split_corpus()` and `run_ranking_experiments()` in `eval/experiments/retrievers.py` with fail-closed `ValueError` validation (all required fields, boolean `discoveryOptIn`, duplicate `jobId`/`profileId`/`queryId` rejection, strict `taskType in VALID_TASK_TYPES`, validated `pool_size`/`ks`/`rrf_ks`, `doc_type` checks, 1-to-1 `queries` vs `queries_qrels` match). Eliminated `queries.jsonl` TOCTOU in `eval/experiments/cli.py` via `_read_verified_queries_jsonl()` (verifying raw bytes, record count, and SHA-256 against manifest) and added `_verify_qrels_against_authorized_corpus()` blocking any qrel referencing opted-out profiles or cross-split documents. |
| `TG41-R1-M1` | `MEDIUM` | Enforced strict canonical lowercase hyphenated UUIDs (`_parse_canonical_uuid()`) across `rrf_fuse()`, `_uuid_unsigned()`, `build_authorized_split_corpus()`, and `CorpusRetrieverIndex`; validated `query_text`/`pool_size`/facets on every `search_*()` method; sorted `CorpusRetrieverIndex.docs` by `uuid_unsigned` and kept `dist == 1.0` strictly in unsigned UUID order; rejected non-finite (`NaN`/`Inf`/`bool`) vectors in `sparse_cosine_similarity()`; aligned `mock_hash1536_sparse()` tokenization with Java `Character.isWhitespace(cp)` (preserving non-breaking spaces `U+00A0`/`U+2007`/`U+202F`). |
| `TG41-R1-M2` | `MEDIUM` | Hardened `run_stage1_ablation()` to fail closed on any non-Mapping/malformed element, invalid `split`, duplicate `sampleId`, or self-referential/missing/cross-split `duplicateOfSampleId`; replaced binary float ceiling in `_modeled_stage2_usd()` with exact integer micro-USD ceiling arithmetic (`((input_tokens * 15 + 512 * 60) * 110 + 9_999) // 10_000`) achieving 100% parity with `AiCostEstimator.java` `BigDecimal` `RoundingMode.CEILING` (`24B -> 0.000363`, `1224B -> 0.000561`) with zero extra imports. |
| `TG41-R1-L1` | `LOW` | Added `_` to `TECH_TOKEN_RE` and indexed tokenized phrases dynamically in `_FastTaxonomyExpander` so 100% of mapped `eval-1.json` keys (including `pg_vector`) expand to their canonical skill; rejected non-directory ancestors in `_preflight_output_json()`; tightened `TG-041/verify.py:238` to reject `bool` for `actualRuntimeSpendUsd`; added comprehensive adversarial regression tests across all 5 findings in `eval/experiments/tests/test_experiments.py`. |

## Measured Offline Experiment Results (`v0.2.0`, `held_out`, `seed = 20260601`, `USD 0.00` Actual Spend)

### 1. Ranking Comparison — `full` Preset (`10,000` profiles / `1,000` jobs, `32` held-out queries, `minRelevantGrade = 2`)

- **Corpus `bundleSha256`:** `8c0188d87055f08f901a62a1b4d560df0b66b99b6e5d9468cdb0448d7232cc64`
- **Dataset `bundleSha256`:** `5ff3f1db6c73f9899e7945f65b423962be4e389283193381aadb76f8120eb528`
- **Byte-Identical Report Artifact SHA-256 (2 runs):** `c816f56a2dad943358d702788487e04c61caf8ccfa8b3cba954382d3f67b9871` (`22.75 s` / `25.21 s` total elapsed)

| System | `Precision@5` | `Precision@10` | `Recall@10` | `MRR` | `nDCG@5` | `nDCG@10` |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `keyword_pg_fts` (`plainto_tsquery` strict AND) | `0.000000` | `0.000000` | `0.000000` | `0.000000` | `0.000000` | `0.000000` |
| `semantic_mock_hash1536` (`mock:hash-1536:v1:1536`) | `0.100000` | `0.081250` | `0.009799` | `0.198221` | `0.074483` | `0.073100` |
| `hybrid_rrf_pg_fts_mock_k60` (live mock default mirror) | `0.100000` | `0.081250` | `0.009799` | `0.198221` | `0.074483` | `0.073100` |
| `hybrid_rrf_bm25_mock_k60` | `0.537500` | `0.493750` | `0.046748` | `0.712240` | `0.418138` | `0.407064` |
| `keyword_bm25` (Okapi BM25 OR lexical) | `0.856250` | `0.843750` | `0.078559` | `0.938542` | `0.651643` | `0.651743` |
| `semantic_tfidf_eval1` (offline `eval-1` TF-IDF cosine) | `0.912500` | `0.890625` | `0.081949` | `1.000000` | `0.631104` | `0.625287` |
| `hybrid_rrf_pg_fts_eval1_k60` | `0.912500` | `0.890625` | `0.081949` | `1.000000` | `0.631104` | `0.625287` |
| `hybrid_rrf_bm25_eval1_k20` (RRF ablation `k=20`) | `0.931250` | `0.884375` | `0.080392` | `0.984375` | `0.663851` | `0.652808` |
| `hybrid_rrf_bm25_eval1_k40` (RRF ablation `k=40`) | `0.931250` | `0.881250` | `0.080294` | `1.000000` | `0.663967` | `0.647464` |
| `hybrid_rrf_bm25_eval1_k60` (RRF ablation `k=60`) | `0.931250` | `0.887500` | `0.081380` | `1.000000` | `0.666100` | `0.649304` |
| `hybrid_rrf_bm25_eval1_k80` (RRF ablation `k=80`) | `0.931250` | `0.884375` | `0.081299` | `1.000000` | `0.665968` | `0.648544` |
| `hybrid_rrf_bm25_eval1_k100` (RRF ablation `k=100`) | `0.931250` | `0.884375` | `0.081299` | `1.000000` | `0.665968` | `0.648363` |

- **Honest `PRD.md` Hypothesis Disclosure (`Hybrid Precision@10 >= 0.80`):**
  - On `full` (`10k/1k`): **`bestOfflineHybridAchieved = true`** (`0.884375` at `k=20` with top `nDCG@10 = 0.652808`; `0.887500` at `k=60` with `MRR = 1.000000`, `P@5 = 0.931250`, `nDCG@5 = 0.666100`).
  - Conversely, **`liveMockHybridAchieved = false`** (`hybrid_rrf_pg_fts_mock_k60` = `0.081250`) and **`keyword_pg_fts = 0.000000`**, transparently proving strict AND-FTS failure on multi-term synonym queries and token-hash mock embedding limitations.
  - On `small` (`1k/100`, deterministic artifact SHA-256 `01d65d4db1b73dd23af92ae14920c1f112f8799a6a45d7c2354749930005d80a`): `bestOfflineHybridAchieved = false` (`0.628125 < 0.80` due to fewer than 10 relevant jobs per query in the 50-job `small` held-out split).

### 2. Stage 1 Without-vs-With Quality Gate Ablation (`FR-33`, `NFR-11`, `NFR-12`)

| Metric | `small` (`60` held-out CVs) | `full` (`210` held-out CVs) |
| --- | ---: | ---: |
| Stage 2 calls (Without Gate -> With Gate) | `60 -> 36` (**`24` avoided / `40.00%`**) | `210 -> 126` (**`84` avoided / `40.00%`**) |
| `prompt_injection_direct` reaching Stage 2 (Without -> With) | `4 -> 0` (**`100%` blocked**) | `14 -> 0` (**`100%` blocked**) |
| Non-eligible samples blocked (`TP / total`) | `24 / 24` (`100.0%`) | `84 / 84` (`100.0%`) |
| Legitimate CV `FPR` / `FR-26` `spamFalsePositiveCount` | `0.0000` (`0 / 36`) / `0` | `0.0000` (`0 / 126`) / `0` |
| Exact Clopper–Pearson 95% CI / Wilson 95% CI (`FPR`) | `[0.0, 0.0974]` / `[0.0, 0.0964]` | `[0.0, 0.0289]` / `[0.0, 0.0296]` |
| `NFR-12` (`<= 0.01`): Point estimate / Clopper–Pearson upper | `true` / `false` (`n = 36` sample-size limit) | `true` / `false` (`n = 126` sample-size limit) |
| Stage 1 local latency (`median` / `p95` / `max` vs `NFR-11 < 500 ms`) | `2.10–2.40 ms` / `4.48–5.11 ms` / `6.18–6.73 ms` (`PASS`) | `2.27–2.87 ms` / `5.20–6.81 ms` / `5.81–8.54 ms` (`PASS`) |
| Hypothetical Stage 2 spend (`MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND`) | `USD 0.024303 -> USD 0.014962` (`38.44%` avoided) | `USD 0.085037 -> USD 0.052352` (`38.44%` avoided) |
| **Actual runtime spend** | **`USD 0.00`** | **`USD 0.00`** |

## Verification (`TG-041 v0.2.0` — Automated Gate Run `2026-12-18`)

| Gate | Observed result |
| --- | --- |
| TG-041 unit tests & chained verifiers | `eval/experiments/tests/test_experiments.py` (`4/4` in `27.084s`), `TG-041/verify.py` (chaining `TG-040` `4/4` -> `TG-039` `4/4` -> `TG-038` `5/5` -> `TG-037` `6/6` -> `TG-036` -> `CR-002`, AST allowlist, 2-run byte-identical `small` CLI verification), `verify_cr002.py`, dynamic CI latest verifier (`TG-041/verify.py`), and `test_scheduler.py` all passed. |
| Full-scale double-run determinism (`small` & `full` `10k/1k`) | `small` artifact SHA-256 `01d65d4d...` and `full` artifact SHA-256 `c816f56a...` verified 100% byte-identical across consecutive runs. |
| Security & baseline integrity | CI-parity Gitleaks (`5.21 MB`) found **0 leaks**. `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), `frontend/`, `fixtures/synthetic/`, 6 frozen Phase 1 docs, and 4 archives verified 100% untouched. |

## Source fingerprint (`TG-041 v0.2.0`)

- **Canonical `raw_digest` SHA-256** (`utf8(path) + \0 + sha256(bytes)` across **8** sorted non-Markdown files vs `0467ee79a63885bb28e2771b16bd9cfd6f0d3a92`):
  `7b4e09aab74f8f4f5cfe56cd26db3a854dea5df06c158094f978160e40c3c864`
- **Included non-Markdown files (`8`):**
  1. `docs/coordination/tasks/TG-041/verify.py`
  2. `eval/experiments/__init__.py`
  3. `eval/experiments/cli.py`
  4. `eval/experiments/retrievers.py`
  5. `eval/experiments/stage1_ablation.py`
  6. `eval/experiments/tests/__init__.py`
  7. `eval/experiments/tests/test_experiments.py`
  8. `eval/metrics/ranking.py`

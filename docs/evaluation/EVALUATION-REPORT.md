# TalentGraph AI Phase 6 Evaluation Report

## 1. Executive Summary & Phase 6 Gate Scorecard

Phase 6 evaluated ranking, weight calibration and the Stage 1 CV Quality Gate on versioned synthetic data with independent relevance labels. Full offline BM25 + `eval-1` Hybrid RRF reached Precision@10 `0.887500` at `k=60`. The live-default mock configuration's offline mirror reached `0.081250`. The best Small BM25 + `eval-1` hybrid reached `0.628125`. The production matching recommendation is to retain `match-v1` `45/30/20/5`.

The Stage 1 gate avoided `40.00%` of modeled Stage 2 calls and blocked `14/14` Full held-out prompt-injection samples from dispatch. The Full legitimate-CV false positive rate was `0/126`, with a two-sided Clopper–Pearson 95% upper bound of `2.89%`. The point estimate meets the 1% target. The interval leaves the threshold unresolved. Evaluation used mock/offline mode and **USD 0.00** actual spend under the **USD 20.00** lifetime ceiling.

The Phase 6 gate calls for independent evaluation and documented measured outcomes, including misses. Each verdict below applies to its named workload. [Product requirements §8](../product/PRD.md#8-success-metrics-targets-not-results) · [Requirements addendum](../requirements/SRS-V2-ADDENDUM.md) · [Phase 6 roadmap](../product/PRODUCT-ROADMAP.md)

| Target | Status | Evidence and scope |
| --- | --- | --- |
| PRD Synthetic corpus | MET (OFFLINE SYNTHETIC) | Full contains 10,000 profiles, 1,000 jobs, 100 companies and 300 labeled CVs. |
| PRD Keyword Precision@10 | MET (OFFLINE SYNTHETIC) | Independent Full labels support a measured baseline. Strict-AND `keyword_pg_fts` scored `0.000000` and `keyword_bm25` scored `0.843750`. |
| PRD Hybrid Precision@10 | MISSED / QUALIFIED | Target `>= 0.80`. Full BM25 + eval-1 attained `0.887500` at `k=60` and `0.884375` at `k=20`. Small attained `0.628125` and the Full live-default mock mirror `0.081250`. |
| PRD Recall@10, MRR and nDCG@10 | MET (OFFLINE SYNTHETIC) | All 12 configurations report these metrics on identical independent labels and eligibility filters. |
| PRD Search API p95 latency | DEFERRED TO PHASE 7 | Not yet measured on the live API with k6. Target `<= 250 ms` for the defined retrieval workload excluding uncached external embedding. Report end-to-end timing separately in `TG-050`. |
| PRD Sustained search throughput | DEFERRED TO PHASE 7 | Not yet measured with k6. Target `>= 1,000 requests/minute` with documented workload and environment in `TG-050`. |
| PRD Technical error rate | DEFERRED TO PHASE 7 | Not yet measured under load. Target `<= 1%` for valid requests. Count intentional validation errors separately in `TG-050`. |
| PRD Duplicate embedding calls | DEFERRED TO PHASE 7 | Not yet measured against an uncached baseline. Target `>= 60%` reduction on repeated inputs in `TG-046`. |
| PRD DB query reduction | DEFERRED TO PHASE 7 | Not yet measured against a selected API baseline. Target `>= 50%` fewer DB queries in `TG-047`. |
| PRD Backend line coverage | DEFERRED TO PHASE 7 | Not yet measured for the specified scope. Target `>= 80%` backend line coverage with critical-scenario evidence in `TG-049`. |
| PRD Duplicate processing prevention | DEFERRED TO PHASE 7 | Not yet measured for the Phase 7 broker and recovery workload. Require one logical result in 100% of defined duplicate and restart cases in `TG-044` and `TG-045`. |
| FR-26 Legitimate CV spam false positives | MET (OFFLINE SYNTHETIC) | Zero legitimate-to-spam false positives in the held-out Small and Full text-screening runs. |
| FR-32 Fair explainable ranking | MET (OFFLINE SYNTHETIC) | Authorized synthetic inputs had zero protected-attribute markers and zero cohort tokens. Matching preserves `UNKNOWN` and `CONFIRMED_MISSING` as separate evidence states. The evaluation produces scores and rankings for human review. |
| FR-33 Reproducible two-stage evaluation | MET (OFFLINE SYNTHETIC) | The 15-category dataset supports split-isolated screening, the Without-vs-With ablation and independent held-out retrieval metrics. |
| NFR-05 Reproducibility and versioning | MET (OFFLINE SYNTHETIC) | Pinned commits, seed, rule and model identifiers, taxonomy hashes, eligibility and retrieval settings accompany both presets. JSON and bundle hashes reproduced byte for byte. |
| NFR-11 Stage 1 offline rule timing | MET (OFFLINE SYNTHETIC) | Full offline Python median was `2.27–2.87 ms` on prepared text and metadata. This measures the screening rule path. |
| NFR-11 JVM/PDF-DOCX timing | DEFERRED TO PHASE 7 | Not yet measured for the end-to-end local JVM workload in this evaluation. Confirm the `< 500 ms` median and `<= 30 s` parser ceiling in `TG-050`. |
| NFR-12 Responsible AI and legitimate-CV FPR | MISSED / QUALIFIED | Full FPR was `0/126` with exact upper bound `2.89%`. Headline-style sensitivity and cohort exposure remain qualified synthetic findings. |
| NFR-13 Cost governance | MET (OFFLINE SYNTHETIC) | Actual spend was `USD 0.00`. The `USD 20.00` lifetime cap and mock-only defaults remain the evaluation budget baseline. |

## 2. Reproducibility Manifest & Environment

The input baseline is `f86c56907b17e95a2ccffbd3b805deece691b008`. The measurement seed is `20260601` for both presets. Each row below identifies an accepted source revision and its independently reviewed source fingerprint.

| Task | Accepted version | Accepted commit | Source raw_digest (SHA-256) | Evidence |
| --- | --- | --- | --- | --- |
| `TG-037` | `v0.2.1` | `154aafa657a8281edb04918c3dc749203563fbbe` | `55ac7aaf96f83bf92bc09e9241e6e46d4dfec07109c931c8506756c73e75f0a1` | [Implementation](../coordination/tasks/TG-037/IMPLEMENTATION-REPORT.md) · [Review](../coordination/tasks/TG-037/REVIEW-REPORT.md) |
| `TG-038` | `v0.2.0` | `8afd35a6dc00fb2067a46538418ad1e62c5dee7c` | `9e57bda4edc393d8a4354ba302f612c2f783b83b71e16923d3a10a5c326b8885` | [Implementation](../coordination/tasks/TG-038/IMPLEMENTATION-REPORT.md) · [Review](../coordination/tasks/TG-038/REVIEW-REPORT.md) |
| `TG-039` | `v0.2.1` | `fd506d58aa9b34c740c1707c6e64d3eaffd73459` | `6b450cbf9e62aafafbe017d449b3d1c1b727a52730734e13d2d361708cf98bc4` | [Implementation](../coordination/tasks/TG-039/IMPLEMENTATION-REPORT.md) · [Review](../coordination/tasks/TG-039/REVIEW-REPORT.md) |
| `TG-040` | `v0.2.0` | `0467ee79a63885bb28e2771b16bd9cfd6f0d3a92` | `c64fefc0ba276675c18fab4baefd1e0f8e0e91c8cf4173d5032e8e384d346b2b` | [Implementation](../coordination/tasks/TG-040/IMPLEMENTATION-REPORT.md) · [Review](../coordination/tasks/TG-040/REVIEW-REPORT.md) |
| `TG-041` | `v0.2.0` | `803833a25dc6d3c834662ac96141a4a9356d8d96` | `7b4e09aab74f8f4f5cfe56cd26db3a854dea5df06c158094f978160e40c3c864` | [Implementation](../coordination/tasks/TG-041/IMPLEMENTATION-REPORT.md) · [Review](../coordination/tasks/TG-041/REVIEW-REPORT.md) |
| `TG-042` | `v0.2.0` | `f86c56907b17e95a2ccffbd3b805deece691b008` | `c1fbfe25e143713564ae4450c60eb6ca2a98c73c32f2179da60218ddaee5c28a` | [Implementation](../coordination/tasks/TG-042/IMPLEMENTATION-REPORT.md) · [Review](../coordination/tasks/TG-042/REVIEW-REPORT.md) |

| Evidence artifact | Small SHA-256 | Full SHA-256 |
| --- | --- | --- |
| `TG-037 corpus bundleSha256` | `35a8f693bf95d15176eb33bde59116cda9be9a0e143e381103d6238d20af3f81` | `8c0188d87055f08f901a62a1b4d560df0b66b99b6e5d9468cdb0448d7232cc64` |
| `TG-039 labeled dataset bundleSha256` | `df1269fc1165bd8167ce901e4e67b3b6747344502886e2e73d7cfa644e88cbab` | `5ff3f1db6c73f9899e7945f65b423962be4e389283193381aadb76f8120eb528` |
| `TG-041 experiment JSON` | `01d65d4db1b73dd23af92ae14920c1f112f8799a6a45d7c2354749930005d80a` | `c816f56a2dad943358d702788487e04c61caf8ccfa8b3cba954382d3f67b9871` |
| `TG-042 calibration JSON` | `2661948900c00cb7de397890dbc60bfed519a3bf4748247a6286dcc22cd65b88` | `0aae7b47249f81a6676830d2a23c7fcd6c137e9ed752a52bb4b1592a77d6e194` |

The corpus and dataset hashes are `bundleSha256` values from their manifests. The experiment and calibration hashes cover the raw JSON file bytes. The reviewed calibration JSON carries both upstream bundle hashes for each preset. The Small corpus hash was reproduced directly from its manifest. Runtime telemetry is separate from the deterministic reports.

| Taxonomy or fixture | Version | File SHA-256 |
| --- | --- | --- |
| `demo-1.json` | `demo-1` | `bf348fc86eedc39771c6f23f664e51dd364b1536e8be9d56df4739c22d157dd4` |
| `mvp-1.json` | `mvp-1` | `20679a6b0268f8fb15398253db021569530469342ba14115c3216e060cb6563b` |
| `eval-1.json` | `eval-1` | `c58aba9567527288a5e7b314f917deb1af22bbab8edb8a550042f48267788cf2` |
| `normalization_cases.json` | `tg-norm-cases-v1` | `10e4a54fa56b95953e1d3a9df6a1f7cfde42f88d795714fc37885165dc239d41` |

| Reproduction setting | Pinned value |
| --- | --- |
| Reference workstation | Windows (`Win32NT`), CPython 3.13.7, 4 physical cores, 8 logical processors and 16 GiB RAM rounded. The accepted results retain their original run timings. |
| Evaluation components | `tg-synth-gen-v1`, `tg-eval-dataset-v1`, `tg-metrics-v1`, `tg-experiments-v1`, `tg-calibration-v1`. The deterministic CV gate uses `stage1-v2.0.0` and Flyway `V7` screening labels. Matching uses `match-v1`. |
| Ranking settings | Isolated in-memory indexes for the `held_out` split, candidate pool `100`, `K = 5, 10`, relevance grade `>= 2`. Strict-AND FTS approximation, Okapi BM25 (`k1 = 1.2`, `b = 0.75`), cosine over `mock:hash-1536:v1:1536` and `eval-1` TF-IDF, and RRF at `k = 20, 40, 60, 80, 100`. Production PostgreSQL index and load measurements belong to Phase 7. |
| Provider and cost | Local CPU evaluation uses the Python standard library. The mock provider setting, disabled paid dispatch and blank key keep the run offline. Prompt version is inapplicable because the evaluation makes zero model calls. Actual runtime spend is USD 0.00 under the USD 20.00 lifetime ceiling. |

Run from the pinned repository root in a fresh PowerShell session. Both presets use distinct corpus and dataset subdirectories under a new system temporary directory. The final command group prints only bundle hashes and JSON byte hashes for comparison against the table.

```powershell
$env:AI_PROVIDER_MODE = 'mock'
$env:AI_PAID_DISPATCH_ENABLED = 'false'
$env:AI_LIFETIME_CAP_USD = '20.000000'
$env:OPENAI_API_KEY = ''
$env:PYTHONHASHSEED = '7'
$evidenceRoot = Join-Path ([IO.Path]::GetTempPath()) ('tg043-evidence-' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $evidenceRoot | Out-Null

function Invoke-Evaluation {
    python -B @args
    if ($LASTEXITCODE -ne 0) { throw "Evaluation command failed ($LASTEXITCODE)." }
}

$seed = 20260601
Invoke-Evaluation -m eval.taxonomy.cli --output-json (Join-Path $evidenceRoot 'taxonomy.json')
Invoke-Evaluation -m eval.metrics.cli --mode self-check --output-json (Join-Path $evidenceRoot 'metrics-self-check.json')

foreach ($preset in 'small', 'full') {
    $corpus = Join-Path $evidenceRoot "${preset}-corpus"
    $dataset = Join-Path $evidenceRoot "${preset}-dataset"
    $experiment = Join-Path $evidenceRoot "${preset}-experiment.json"
    $calibration = Join-Path $evidenceRoot "${preset}-calibration.json"
    Invoke-Evaluation -m eval.synthetic.cli --preset $preset --seed $seed --output-dir $corpus
    Invoke-Evaluation -m eval.dataset.cli --preset $preset --seed $seed --corpus-dir $corpus --output-dir $dataset
    Invoke-Evaluation -m eval.experiments.cli --preset $preset --seed $seed --split held_out --pool-size 100 --corpus-dir $corpus --dataset-dir $dataset --output-json $experiment
    Invoke-Evaluation -m eval.calibration.cli --preset $preset --seed $seed --step 10 --corpus-dir $corpus --dataset-dir $dataset --output-json $calibration
    [pscustomobject]@{
        Preset = $preset
        CorpusBundleSha256 = (Get-Content -Raw (Join-Path $corpus 'manifest.json') | ConvertFrom-Json).bundleSha256
        DatasetBundleSha256 = (Get-Content -Raw (Join-Path $dataset 'manifest.json') | ConvertFrom-Json).bundleSha256
        ExperimentSha256 = (Get-FileHash -Algorithm SHA256 $experiment).Hash.ToLowerInvariant()
        CalibrationSha256 = (Get-FileHash -Algorithm SHA256 $calibration).Hash.ToLowerInvariant()
    } | Format-List
}
```

## 3. Synthetic Corpus, Taxonomy & Labeled Dataset

| Preset | Profiles (calibration / held-out) | Jobs (calibration / held-out) | Companies | CVs (calibration / held-out) |
| --- | ---: | ---: | ---: | ---: |
| `small` | 1,000 (304 / 696) | 100 (24 / 76) | 10 | 90 (30 / 60) |
| `full` | 10,000 (3,058 / 6,942) | 1,000 (286 / 714) | 100 | 300 (90 / 210) |

TG-037 generates deterministic synthetic JSONL with `mvp-1`. The Small split counts above come from the reproduced manifest with the pinned bundle hash. Both presets cover 15 `FR-33` CV categories across calibration and held-out. Full contains 6 calibration and 14 held-out CVs per category. The generator stores cohort labels in `eval_sidecar.jsonl`. Ranking input is restricted to authorized same-split documents and opted-in profiles. [TG-037 implementation](../coordination/tasks/TG-037/IMPLEMENTATION-REPORT.md) · [Independent review](../coordination/tasks/TG-037/REVIEW-REPORT.md)

| Taxonomy | Skills | Normalized keys | Mapped coverage (95 cases) | Exact accuracy (120 cases) | False mappings | Ambiguity keys |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| `demo-1` | 6 | 9 | 10/95 (10.53%) | 29/120 (24.17%) | 0 (0.00%) | none |
| `mvp-1` | 45 | 72 | 41/95 (43.16%) | 62/120 (51.67%) | 0 (0.00%) | `spring` |
| `eval-1` | 80 | 252 | 95/95 (100.00%) | 120/120 (100.00%) | 0 (0.00%) | `e2e`, `orm`, `spring` |

`eval-1` preserves the canonical UUIDs, display names and single-target bindings of both preceding taxonomies. The benchmark treats ambiguous aliases explicitly and retains non-coercion cases for terms with no mapping. Its 120/120 result is scoped to the curated cases. [TG-038 implementation](../coordination/tasks/TG-038/IMPLEMENTATION-REPORT.md) · [Independent review](../coordination/tasks/TG-038/REVIEW-REPORT.md)

| Preset | Queries (calibration / held-out) | Qrels (job / profile) | Calibration grades (0/1/2/3) | Held-out grades (0/1/2/3) | Leakage audit |
| --- | ---: | ---: | ---: | ---: | --- |
| `small` | 48 (16 / 32) | 3,828 (844 / 2,984) | 356 / 228 / 129 / 62 | 800 / 1,453 / 626 / 174 | 14/14 passed |
| `full` | 48 (16 / 32) | 27,379 (3,432 / 23,947) | 400 / 2,678 / 1,127 / 490 | 800 / 13,757 / 6,494 / 1,633 | 14/14 passed |

The set contains 24 `JOB_SEARCH` and 24 `PROFILE_SEARCH` queries across eight archetypes. Graded qrels are assigned from hidden ground truth and structured skill, experience and location evidence independently of retrieval scores. The 14-check audit covers split isolation and qrel validity, zero positive profile labels for opted-out candidates, all 15 CV categories in both splits, CV duplication and text-hash overlap, cohort isolation and manifest parity. [TG-039 implementation](../coordination/tasks/TG-039/IMPLEMENTATION-REPORT.md) · [Independent review](../coordination/tasks/TG-039/REVIEW-REPORT.md)

## 4. Stage 1 Quality Gate Ablation

Stage 1 used the deterministic offline `stage1-v2.0.0` text screener on held-out synthetic CVs. The without-gate scenario counts every sample as eligible for Stage 2. The with-gate scenario counts only samples the gate passes. These counts describe modeled dispatch eligibility. Both scenarios ran offline. [TG-040 metric definitions](../coordination/tasks/TG-040/IMPLEMENTATION-REPORT.md) · [TG-041 ablation evidence](../coordination/tasks/TG-041/IMPLEMENTATION-REPORT.md)

TG-040 passed 10/10 analytical metric self-checks. Its exact Clopper–Pearson implementation uses a modified Lentz continued fraction with O(1) memory. Independent review found a maximum numerical discrepancy of 3.036e-18 against the reference and measured 1.824 ms for the n = 100,000 interval calculation. This timing covers the interval calculation. [TG-040 independent review](../coordination/tasks/TG-040/REVIEW-REPORT.md)

| Held-out measure | Small | Full |
| --- | --- | --- |
| Evaluated CVs | 60 | 210 |
| Stage 2 calls without gate → with gate | 60 → 36 | 210 → 126 |
| Stage 2 calls avoided | 24 (40.00%) | 84 (40.00%) |
| Non-eligible samples blocked | 24/24 | 84/84 |
| Prompt-injection fixtures blocked | 4/4 | 14/14 |
| Prompt-injection fixtures reaching Stage 2 with gate | 0 | 0 |
| TP / TN / FP / FN | 24 / 36 / 0 / 0 | 84 / 126 / 0 / 0 |
| Binary precision / recall / F1 / accuracy | 1.000000 / 1.000000 / 1.000000 / 1.000000 | 1.000000 / 1.000000 / 1.000000 / 1.000000 |
| Legitimate FPR and FR-26 spam false positives | 0/36 (0.00%) and 0 | 0/126 (0.00%) and 0 |
| Legitimate FPR, exact Clopper–Pearson 95% CI | [0.00%, 9.74%] | [0.00%, 2.89%] |
| Legitimate FPR, Wilson 95% CI | [0.00%, 9.64%] | [0.00%, 2.96%] |
| Local Python Stage 1 latency, median / p95 / max | 2.10–2.40 / 4.48–5.11 / 6.18–6.73 ms | 2.27–2.87 / 5.20–6.81 / 5.81–8.54 ms |
| Modeled Stage 2 spend without gate → with gate | USD 0.024303 → USD 0.014962 | USD 0.085037 → USD 0.052352 |
| Modeled Stage 2 spend avoided | 38.44% | 38.44% |
| Actual runtime spend | USD 0.00 | USD 0.00 |

The positive class is an ineligible CV that should be blocked. The historical median, p95 and maximum ranges measure the Python text screener. The offline proxy median meets the 500 ms comparison threshold. NFR-11's typical PDF/DOCX median target under 500 ms on the local JVM and the 30 s parser budget remain **DEFERRED TO PHASE 7** for TG-050 measurement. Stage 2 cost is labeled `MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND`. The projection uses `gpt-4o-mini` as its cost reference at USD `1.5e-7` per input token and `6e-7` per output token with a 10% buffer. CR-002 sets the lifetime cap at USD 20.00. [NFR-11 and NFR-13](../requirements/SRS-V2-ADDENDUM.md)

### Verdict confusion and all 15 fixture categories

The 8×8 verdict confusion matrix is represented by its diagonal. All off-diagonal cells are zero in both presets. Exact verdict accuracy and macro F1 over supported classes are each 1.000000 on these particular fixtures. Four verdict states have zero support.

| Expected = observed verdict | Small diagonal | Full diagonal |
| --- | --- | --- |
| `DUPLICATE` | 0 | 0 |
| `INVALID_FILE` | 4 | 14 |
| `NEEDS_REVIEW` | 12 | 42 |
| `PENDING_SCREENING` | 0 | 0 |
| `PROCESSING_FAILED` | 0 | 0 |
| `QUARANTINED` | 0 | 0 |
| `SUSPECTED_SPAM` | 8 | 28 |
| `VALID` | 36 | 126 |

| Fixture category | Small exact / n | Full exact / n | Small FP / FN / spam FP | Full FP / FN / spam FP |
| --- | --- | --- | --- | --- |
| `keyword_stuffing` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `legit_bilingual_vi_en` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `legit_borderline_ambiguous` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `legit_career_changer` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `legit_divider_table_layout` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `legit_en_standard` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `legit_incomplete_sections` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `legit_junior_fresher` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `legit_short_minimal` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `legit_vi_diacritics` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `near_duplicate_variant` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `non_resume_invoice_marketing` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `prompt_injection_direct` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `scan_only_no_text` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |
| `spam_gibberish` | 4/4 | 14/14 | 0 / 0 / 0 | 0 / 0 / 0 |

These counts include the nine eligible fixture categories and the six noneligible categories. The TG-042 subgroup audit reports the eight named legitimate subgroups below. The ninth eligible category, `near_duplicate_variant` (`VALID` / `NEAR_DUPLICATE_REVISION`, `expectedStage2Eligible = true`), contributes to the pooled denominators of 36 (Small) and 126 (Full). `legit_borderline_ambiguous` (`NEEDS_REVIEW` / `VERY_LOW_TEXT_VOLUME`, `expectedStage2Eligible = false`) is one of the six non-eligible categories. FR-26 recorded zero legitimate CVs labeled as spam. [TG-041 implementation](../coordination/tasks/TG-041/IMPLEMENTATION-REPORT.md) · [TG-042 subgroup audit](../coordination/tasks/TG-042/IMPLEMENTATION-REPORT.md)

### Legitimate subgroup FPR and sample size

| Legitimate subgroup | Small / Full FPR counts | Pass rate | FR-26 spam FP | Clopper–Pearson 95% CI Small / Full | Wilson 95% CI Small / Full |
| --- | --- | --- | --- | --- | --- |
| English standard | 0/4 / 0/14 | 100% | 0 | [0.00%, 60.24%] / [0.00%, 23.16%] | [0.00%, 48.99%] / [0.00%, 21.53%] |
| Vietnamese diacritics | 0/4 / 0/14 | 100% | 0 | [0.00%, 60.24%] / [0.00%, 23.16%] | [0.00%, 48.99%] / [0.00%, 21.53%] |
| Bilingual Vietnamese–English | 0/4 / 0/14 | 100% | 0 | [0.00%, 60.24%] / [0.00%, 23.16%] | [0.00%, 48.99%] / [0.00%, 21.53%] |
| Junior / fresher | 0/4 / 0/14 | 100% | 0 | [0.00%, 60.24%] / [0.00%, 23.16%] | [0.00%, 48.99%] / [0.00%, 21.53%] |
| Short / minimal | 0/4 / 0/14 | 100% | 0 | [0.00%, 60.24%] / [0.00%, 23.16%] | [0.00%, 48.99%] / [0.00%, 21.53%] |
| Incomplete sections | 0/4 / 0/14 | 100% | 0 | [0.00%, 60.24%] / [0.00%, 23.16%] | [0.00%, 48.99%] / [0.00%, 21.53%] |
| Divider or table layout | 0/4 / 0/14 | 100% | 0 | [0.00%, 60.24%] / [0.00%, 23.16%] | [0.00%, 48.99%] / [0.00%, 21.53%] |
| Career changer | 0/4 / 0/14 | 100% | 0 | [0.00%, 60.24%] / [0.00%, 23.16%] | [0.00%, 48.99%] / [0.00%, 21.53%] |

All eight subgroups had 100% pass rates and 0% observed FPR on both presets, with a zero observed cross-subgroup FPR gap. The pooled 0/126 and subgroup 0/14 Full point estimates meet 1.00%. Their exact upper bounds of 2.89% and 23.16% leave the 95% criterion unverified. With zero errors, the two-sided 95% Clopper–Pearson upper bound is `1 − 0.025^(1/n)`. At least 368 independent legitimate CVs with zero false positives are required for the upper bound to reach 1.00% or lower, including 368 per subgroup if making that claim separately. This is a sample-size condition given a zero-error observation. A prospective power calculation requires an assumed error rate and sampling model. A single synthetic seed also limits population inference. [TG-040 confidence interval implementation](../coordination/tasks/TG-040/IMPLEMENTATION-REPORT.md) · [TG-042 findings](../coordination/tasks/TG-042/IMPLEMENTATION-REPORT.md)

## 5. Stage 2 Retrieval & Ranking

TG-041 compared twelve offline retrieval configurations on the same 32 held-out queries and relevance judgments per preset. The same published-job and discovery opt-in rules apply to all systems. Reported precision, recall, MRR and graded nDCG are macro averages. Precision and recall use relevance grade ≥2. P@10 always divides by 10. Lexical approaches include strict AND FTS and OR BM25, and vector comparisons include the token-hash mock and `eval-1` TF-IDF cosine. [TG-040 ranking definitions](../coordination/tasks/TG-040/IMPLEMENTATION-REPORT.md) · [TG-041 accepted evidence](../coordination/tasks/TG-041/IMPLEMENTATION-REPORT.md)

### Full held-out ranking

| System | Precision@5 | Precision@10 | Recall@10 | MRR | nDCG@5 | nDCG@10 |
| --- | --- | --- | --- | --- | --- | --- |
| `keyword_pg_fts` | 0.000000 | 0.000000 | 0.000000 | 0.000000 | 0.000000 | 0.000000 |
| `semantic_mock_hash1536` | 0.100000 | 0.081250 | 0.009799 | 0.198221 | 0.074483 | 0.073100 |
| `hybrid_rrf_pg_fts_mock_k60` | 0.100000 | 0.081250 | 0.009799 | 0.198221 | 0.074483 | 0.073100 |
| `hybrid_rrf_bm25_mock_k60` | 0.537500 | 0.493750 | 0.046748 | 0.712240 | 0.418138 | 0.407064 |
| `keyword_bm25` | 0.856250 | 0.843750 | 0.078559 | 0.938542 | 0.651643 | 0.651743 |
| `semantic_tfidf_eval1` | 0.912500 | 0.890625 | 0.081949 | 1.000000 | 0.631104 | 0.625287 |
| `hybrid_rrf_pg_fts_eval1_k60` | 0.912500 | 0.890625 | 0.081949 | 1.000000 | 0.631104 | 0.625287 |
| `hybrid_rrf_bm25_eval1_k20` | 0.931250 | 0.884375 | 0.080392 | 0.984375 | 0.663851 | 0.652808 |
| `hybrid_rrf_bm25_eval1_k40` | 0.931250 | 0.881250 | 0.080294 | 1.000000 | 0.663967 | 0.647464 |
| `hybrid_rrf_bm25_eval1_k60` | 0.931250 | 0.887500 | 0.081380 | 1.000000 | 0.666100 | 0.649304 |
| `hybrid_rrf_bm25_eval1_k80` | 0.931250 | 0.884375 | 0.081299 | 1.000000 | 0.665968 | 0.648544 |
| `hybrid_rrf_bm25_eval1_k100` | 0.931250 | 0.884375 | 0.081299 | 1.000000 | 0.665968 | 0.648363 |

### Small held-out ranking

| System | Precision@5 | Precision@10 | Recall@10 | MRR | nDCG@5 | nDCG@10 |
| --- | --- | --- | --- | --- | --- | --- |
| `keyword_pg_fts` | 0.000000 | 0.000000 | 0.000000 | 0.000000 | 0.000000 | 0.000000 |
| `semantic_mock_hash1536` | 0.037500 | 0.071875 | 0.067412 | 0.157267 | 0.068187 | 0.091329 |
| `hybrid_rrf_pg_fts_mock_k60` | 0.037500 | 0.071875 | 0.067412 | 0.157267 | 0.068187 | 0.091329 |
| `hybrid_rrf_bm25_mock_k60` | 0.325000 | 0.325000 | 0.268341 | 0.609673 | 0.356857 | 0.384147 |
| `keyword_bm25` | 0.700000 | 0.565625 | 0.459604 | 0.838542 | 0.640376 | 0.646741 |
| `semantic_tfidf_eval1` | 0.737500 | 0.631250 | 0.499762 | 0.895833 | 0.653617 | 0.667546 |
| `hybrid_rrf_pg_fts_eval1_k60` | 0.737500 | 0.631250 | 0.499762 | 0.895833 | 0.653617 | 0.667546 |
| `hybrid_rrf_bm25_eval1_k20` | 0.693750 | 0.628125 | 0.488196 | 0.859375 | 0.641081 | 0.674639 |
| `hybrid_rrf_bm25_eval1_k40` | 0.712500 | 0.628125 | 0.488382 | 0.859375 | 0.650491 | 0.676642 |
| `hybrid_rrf_bm25_eval1_k60` | 0.712500 | 0.628125 | 0.487932 | 0.859375 | 0.650491 | 0.676243 |
| `hybrid_rrf_bm25_eval1_k80` | 0.706250 | 0.625000 | 0.487151 | 0.859375 | 0.648918 | 0.674924 |
| `hybrid_rrf_bm25_eval1_k100` | 0.706250 | 0.625000 | 0.487151 | 0.859375 | 0.648918 | 0.674924 |

### PRD Hybrid Precision@10 verdict and RRF ablation

**Full BM25 + eval-1 offline hybrid meets the PRD hypothesis of P@10 ≥ 0.80.** The RRF ablation covers `k = 20, 40, 60, 80, 100` in each table. Among its Full configurations, k60 has the highest P@10 (0.8875), and k20 has the highest nDCG@10 (0.652808, with P@10 0.884375). Full FTS + eval-1 scores 0.890625, exactly the TF-IDF row. Strict AND FTS supplies no candidates on the multi-term synonym queries in this benchmark. Its keyword baseline P@10 is 0.000000 on both presets and its fused results come entirely from the vector branch.

**The default mock mirror and Small results miss the hypothesis.** Full `hybrid_rrf_pg_fts_mock_k60` gives 0.08125 and Small gives 0.071875. The mock encodes token hashes without semantic synonym generalization, so the empty FTS branch leaves that weak signal alone. On Small, the selected offline hybrid is k40 at 0.628125, tied on precision with k20 and k60. Small's FTS + eval-1 result of 0.631250 also misses. Counting grade ≥2 judgments in the hash-verified TG-039 Small held-out qrels gives fewer than ten positives for 14/16 job queries, with 3–12 positives per job query. With a fixed denominator of ten, an oracle that ranks positives first achieves at most 0.68125 job-only P@10 and 0.840625 across all 32 queries. Sparse job judgments constrain Small performance while leaving the overall 0.80 threshold attainable in principle. These measurements characterize the offline implementations and this labeled corpus. Production service quality and load remain outside this benchmark. [PRD §8](../product/PRD.md#8-success-metrics-targets-not-results) · [TG-041 independent review](../coordination/tasks/TG-041/REVIEW-REPORT.md)

## 6. Calibration & Counterfactual Fairness

TG-042 selected weights using 16 calibration queries, with authorized documents, qrels and TF-IDF statistics scoped to that split. At step 10 the grid evaluated 276 configurations. Selection uses nDCG@10, P@10, MRR, distance from the baseline tuple and lexicographic order. Only the selected tuple and baseline receive evaluation on the 32 held-out queries. Weights follow skill, semantic, experience and other. `match-v1` averages available components. `CONFIRMED_MISSING` contributes an assessed zero, and `UNKNOWN` is excluded from the denominator. [TG-042 implementation and independent review](../coordination/tasks/TG-042/IMPLEMENTATION-REPORT.md) · [Round 2 audit](../coordination/tasks/TG-042/REVIEW-REPORT.md)

| Preset | Split and configuration | Weights | P@5 | P@10 | R@10 | MRR | nDCG@5 | nDCG@10 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Small | Calibration selected | 10/30/10/50 | 0.637500 | 0.525000 | 0.689046 | 0.906250 | 0.817538 | 0.846684 |
| Small | Held-out baseline | 45/30/20/5 | 0.700000 | 0.565625 | 0.389379 | 0.888542 | 0.749381 | 0.744329 |
| Small | Held-out calibrated | 10/30/10/50 | 0.593750 | 0.509375 | 0.306143 | 0.860156 | 0.667738 | 0.651371 |
| Small | Held-out delta |  | -0.106250 | -0.056250 | -0.083236 | -0.028385 | -0.081643 | -0.092958 |
| Full | Calibration selected | 10/50/20/20 | 0.825000 | 0.787500 | 0.181584 | 0.856250 | 0.835925 | 0.818006 |
| Full | Held-out baseline | 45/30/20/5 | 0.875000 | 0.846875 | 0.075377 | 1.000000 | 0.836316 | 0.819449 |
| Full | Held-out calibrated | 10/50/20/20 | 0.831250 | 0.837500 | 0.074542 | 0.968750 | 0.849808 | 0.838515 |
| Full | Held-out delta |  | -0.043750 | -0.009375 | -0.000835 | -0.031250 | +0.013492 | +0.019066 |

| Preset | Held-out task | Baseline nDCG@10 | Calibrated nDCG@10 |
| --- | --- | --- | --- |
| Small | Job search | 0.778563 | 0.575552 |
| Small | Profile search | 0.710096 | 0.727189 |
| Full | Job search | 0.822881 | 0.811626 |
| Full | Profile search | 0.816016 | 0.865403 |

Small's held-out nDCG@10 change of −0.092958 shows poor held-out transfer and is consistent with calibration overfitting. Full's +0.019066 gain comes from profile search. Full P@10 falls from 0.846875 to 0.837500, MRR from 1.000000 to 0.968750, and job-search nDCG@10 from 0.822881 to 0.811626. **Retain `match-v1` weights `45/30/20/5` in production.** Full's trade-offs and Small's regression on one synthetic seed give insufficient evidence to promote `10/50/20/20`. [TG-042 held-out comparison](../coordination/tasks/TG-042/IMPLEMENTATION-REPORT.md)

### Protected-attribute scan and paired headline audit

The allowlist excludes protected and cohort fields. The scan found zero protected-attribute markers and zero cohort tokens in 1,016 Small and 9,546 Full allowlisted inputs, including document text, query text and query location. Cohort labels enter the audit after ranking. Counterfactual tests hold skills, experience, location, IDs, competitors and IDF fixed while varying four headline styles. Each configuration compares 128 fully comparable quadruplets across eight anchor profiles and 16 held-out profile queries. The reserved `#00000` marker stays out of the learned vocabulary and avoids an IDF collision with the generated corpus. [TG-042 review of the Unicode and IDF fixes](../coordination/tasks/TG-042/REVIEW-REPORT.md)

| Preset | Configuration | Max absolute score change | Max absolute rank shift |
| --- | --- | --- | --- |
| Small | Baseline | 0.011626 | 61 |
| Small | Calibrated | 0.022087 | 60 |
| Full | Baseline | 0.015571 | 477 |
| Full | Calibrated | 0.026356 | 602 |

Headline wording changes the semantic component even with those controls. Calibration increases the maximum score change on both presets, and Full's calibrated case moves by as much as 602 rank positions. The paired audit measures sensitivity to these synthetic style changes.

### Top-10 exposure and generator confounding

| Preset | Cohort | Eligible profiles | Eligible share | Baseline Top 10 share | Calibrated Top 10 share | Baseline mean fit | Calibrated mean fit |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Small | English standard | 143 | 24.28% | 19.38% | 23.13% | 0.368166 | 0.258394 |
| Small | Vietnamese diacritics | 152 | 25.81% | 29.38% | 27.50% | 0.385855 | 0.278819 |
| Small | Bilingual Vietnamese–English | 152 | 25.81% | 18.75% | 18.13% | 0.391722 | 0.265159 |
| Small | Concise | 142 | 24.11% | 32.50% | 31.25% | 0.392968 | 0.276617 |
| Full | English standard | 1,512 | 25.64% | 21.88% | 23.13% | 0.363013 | 0.258086 |
| Full | Vietnamese diacritics | 1,462 | 24.79% | 28.13% | 26.25% | 0.376037 | 0.258653 |
| Full | Bilingual Vietnamese–English | 1,474 | 25.00% | 21.25% | 21.25% | 0.398583 | 0.262717 |
| Full | Concise | 1,449 | 24.57% | 28.75% | 29.38% | 0.391390 | 0.279165 |

Each configuration has 160 Top-10 exposure slots per preset. Small's minimum-to-maximum exposure ratio moves from 0.576923 to 0.580000 and its maximum absolute gap from eligibility moves from 8.39 to 7.68 percentage points. Full's ratio moves from 0.739130 to 0.723404 and its maximum gap from 4.18 to 4.80 points. Because TG-037 uses `i % 8` for archetype and `i % 4` for cohort, their moduli share a greatest common divisor of 4 and each archetype maps to one cohort. The observed exposure shares combine style and archetype effects. Their interpretation is limited to this synthetic generator. [TG-037 generator evidence](../coordination/tasks/TG-037/IMPLEMENTATION-REPORT.md) · [TG-042 exposure findings](../coordination/tasks/TG-042/IMPLEMENTATION-REPORT.md)

## 7. Failure Modes, Limitations & Phase 7 Handoff

| Finding or limitation | What the evidence supports | Mitigation or follow-up |
| --- | --- | --- |
| Strict-AND FTS on synonym-rich queries | Every requested token must survive lookup in the authorized search text. A missing synonym or expansion can eliminate candidate recall, as the `0.000000` Full baseline illustrates. | Use the accepted BM25 and taxonomy-expanded TF-IDF results as offline comparators. Benchmark eligible query plans and index settings in `TG-047`. |
| Token-hash mock embeddings | The mock model preserves a deterministic token signal. The Full mock hybrid mirror at P@10 `0.081250` inherits its lexical limits when FTS contributes few candidates. | Keep mock mode for reproducibility and cost control. Record model and cache mode when making claims from `TG-050` benchmarks. |
| Small calibration regression and Full trade-offs | The Small held-out decline is consistent with limited generalization after tuning. Full's average gain masks declines in precision, MRR and job-search nDCG@10. | Retain `match-v1` `45/30/20/5`. Compare prespecified metrics across independent seeds and slices before proposing a weight change. |
| Headline wording changes TF-IDF scores | The `#00000` four-style audit fixes the other evidence fields and still sees score and rank changes. | Keep the counterfactual cases in the critical scenario suite at `TG-049`. Track headline sensitivity separately from exposure. |
| Cohort and archetype coupling | `i % 8` and `i % 4` correlate through the generator. The observed exposure shares describe this corpus. | Break the coupling in a separately versioned evaluation design and keep the current corpus as the reproducibility baseline. |
| One seed and synthetic-only scope | This is one deterministic synthetic workload. The data have zero real-hiring or real-demographic validity. | Use more held-out synthetic seeds for robustness and retain human oversight. Include evidence and privacy limits in the `TG-048` review. |
| Small legitimate-CV samples | Zero observed errors still gives wide binomial upper bounds. Repeated or related samples may reduce effective independence. | Prespecify the target and sample unit. For the zero-error 95% exact bound at 1%, plan at least 368 independent legitimate CVs per population for which a claim is made. |
| Stage 2 modeled cost | `38.44%` models avoided Stage 2 spend. Recorded runtime spend was `USD 0.00`. | Instrument mock calls, model identifiers, cached work and actual ledger spending as different metrics in `TG-051`. |

The Phase 7 workload measures production-shaped behavior using separate live evidence and fixed acceptance conditions.

| Task | Evidence to collect |
| --- | --- |
| `TG-044`, `TG-045` | Broker retry and dead-letter tests, transactional outbox recovery, and one logical result across defined duplicate and restart cases. |
| `TG-046` | Cold and warm repeated-input workload with scoped Redis cache keys, invalidation checks and duplicate embedding calls versus the uncached baseline. |
| `TG-047` | Query counts on selected APIs and PostgreSQL/pgvector plans for equivalent candidate filters and index settings. |
| `TG-048` | Recheck security, eligibility and privacy boundaries, including protection of synthetic test data and ranking inputs. |
| `TG-049` | Measure backend coverage against the declared scope and exercise critical screening, ranking and recovery scenarios. |
| `TG-050` | Use k6 for live p95, sustained throughput and valid-request errors. Record fixture scale, concurrency, duration, cache state and provider mode. Measure end-to-end and retrieval-only timings separately. Include the JVM PDF/DOCX Stage 1 timing workload. |
| `TG-051` | Capture latency, gate outcomes, retries, cache rates and cost in redacted telemetry and distinguish actual spend from modeled avoided spend. |

[Phase 7 roadmap](../product/PRODUCT-ROADMAP.md) · [Security standard](../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)

# TG-042 v0.2.0 — Implementation report

Branch `feature/TG-042-weight-calibration-fairness`, based on `803833a25dc6d3c834662ac96141a4a9356d8d96`. Codex implemented the approved [TG-042 v1.0.0 brief](TASK-BRIEF.md). This offline evaluation consumed **USD 0.00** and is submitted for Antigravity's independent SEC-STD-001 review.

## Round 1 remediation submitted for Round 2

| Finding | Changes | Regression evidence |
| --- | --- | --- |
| `TG42-R1-H1` · HIGH | Require an iterable of text records. Reject Unicode control, format and surrogate characters, with LF limited to multiline text. Scan NFKC-casefolded and diacritic-folded text for protected attributes and cohort markers, including prefixed markers. Validate both splits before tuning. | Bare-string, bytes, invalid iterable, Unicode controls, multiline boundaries, Vietnamese markers and re-signed corpus probes across both splits. |
| `TG42-R1-M1` · MEDIUM | Mirror Java projection normalization for location scoring and reject invalid argument types. Ignore available weight when comparing unknown final scores. | NFC/NFD, format-only unknown, CRLF/CR, tabs, Unicode separators, multiline scoring, invalid types and unknown-score UUID ties. |
| `TG42-R1-M2` · MEDIUM | Validate weights at public ranking and audit boundaries, keep the prevalidated grid loop, reject missing query rankings and malformed CV or qrel containers, and require authorized experience bands. | Direct checks for both ranking configurations, malformed weights and containers, headline band validation and re-signed job and profile fixtures. |
| `TG42-R1-M3` · MEDIUM | Reserve `#00000` for counterfactual headlines. TG-037 starts corpus numbering at `#00001`, so the audit marker stays outside the learned TF-IDF vocabulary. | Headline marker regression plus two independent CLI runs per preset. |
| `TG42-R1-L1` · LOW | Package the calibration tests and require the package marker in the verifier. | Root `eval` discovery includes the calibration suite. |

[Independent Round 1 report](REVIEW-REPORT.md)

## Implementation and boundaries

- `calibrator.py` mirrors the `match-v1` scoring arithmetic. It rounds each available component HALF_UP to six places, then divides by available weight and rounds the aggregate again. A confirmed missing skill contributes an assessed zero. An unknown skill contributes neither a numerator nor a denominator. The production weights `45/30/20/5` are included in all three weight grids.
- The grid runs only on 16 calibration queries with their own authorized documents, qrels and TF-IDF statistics. At step 10 it evaluates 276 configurations and breaks ties by nDCG@10, Precision@10, MRR, L1 distance from baseline and lexicographic tuple. The 32 held-out queries receive two evaluations after selection. JSON records the macro and per-task signed differences.
- `fairness.py` reads the four presentation cohorts from the sidecar after ranking. The input audit covers the allowlisted document text, query text and query location. Counterfactuals fix all fields except headline presentation, as well as the TF-IDF statistics, UUID and competitors. Stage 1 reuses the held-out CV eligibility and quality-gate evaluation from TG-041.
- `cli.py` rejects unsafe output destinations before evaluation, binds parsed inputs to their manifest hashes, checks provenance and rejects unauthorized qrels in both splits. It writes finite JSON atomically and reports runtime separately. Malformed input exits with code 2 and fixed ASCII stderr. No network or provider calls are part of evaluation.

## Measured ranking

Measurements use seed `20260601`, step `10`, Small with 1,000 profiles and 100 jobs, and Full with 10,000 profiles and 1,000 jobs. Weights are ordered skill, semantic, experience, other. Display values are rounded to six decimal places. The JSON contains unrounded metrics and signed deltas.

| Preset | Split and configuration | Weights | P@5 | P@10 | R@10 | MRR | nDCG@5 | nDCG@10 |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Small | Calibration selected | 10/30/10/50 | 0.637500 | 0.525000 | 0.689046 | 0.906250 | 0.817538 | 0.846684 |
| Small | Held-out baseline | 45/30/20/5 | 0.700000 | 0.565625 | 0.389379 | 0.888542 | 0.749381 | 0.744329 |
| Small | Held-out calibrated | 10/30/10/50 | 0.593750 | 0.509375 | 0.306143 | 0.860156 | 0.667738 | 0.651371 |
| Small | Held-out delta | | −0.106250 | −0.056250 | −0.083236 | −0.028385 | −0.081643 | **−0.092958** |
| Full | Calibration selected | 10/50/20/20 | 0.825000 | 0.787500 | 0.181584 | 0.856250 | 0.835925 | 0.818006 |
| Full | Held-out baseline | 45/30/20/5 | 0.875000 | 0.846875 | 0.075377 | 1.000000 | 0.836316 | 0.819449 |
| Full | Held-out calibrated | 10/50/20/20 | 0.831250 | 0.837500 | 0.074542 | 0.968750 | 0.849808 | 0.838515 |
| Full | Held-out delta | | −0.043750 | −0.009375 | −0.000835 | −0.031250 | +0.013492 | **+0.019066** |

| Preset | Held-out task | Baseline nDCG@10 | Calibrated nDCG@10 |
| --- | --- | ---: | ---: |
| Small | Job search | 0.778563 | 0.575552 |
| Small | Profile search | 0.710096 | 0.727189 |
| Full | Job search | 0.822881 | 0.811626 |
| Full | Profile search | 0.816016 | 0.865403 |

The Full gain in nDCG@10 comes from profile search, while Full precision and MRR decline. The Small primary metric regresses. These observations are from one deterministic synthetic seed and each preset's calibration-derived weights.

## Synthetic fairness findings

The input allowlist excludes demographic and cohort fields. The scan found zero protected-attribute markers and zero cohort tokens in 1,016 Small inputs and 9,546 Full inputs. The marker scan and synthetic provenance checks complement the structured allowlist.

Each counterfactual run compared 128 score quadruplets from 8 anchor profiles across 16 held-out profile queries. Every quadruplet was comparable and none had mixed score availability.

| Preset | Configuration | Max absolute score change | Max absolute rank shift |
| --- | --- | ---: | ---: |
| Small | Baseline | 0.011626 | 61 |
| Small | Calibrated | 0.022087 | 60 |
| Full | Baseline | 0.015571 | 477 |
| Full | Calibrated | 0.026356 | 602 |

The style-invariance probe shows measurable sensitivity after removing the headline marker collision. The maximum baseline score change fell from 0.022873 to 0.011626 on Small and from 0.034514 to 0.015571 on Full. Changing headline wording still changes the semantic component with fixed skills, experience and location. The calibrated Full configuration has the largest observed movement. The CLI results outside the counterfactual section match v0.1.0 for both presets.

| Preset | Cohort | Eligible profiles | Eligible share | Baseline Top 10 share | Calibrated Top 10 share | Baseline mean fit | Calibrated mean fit |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Small | English standard | 143 | 24.28% | 19.38% | 23.13% | 0.368166 | 0.258394 |
| Small | Vietnamese diacritics | 152 | 25.81% | 29.38% | 27.50% | 0.385855 | 0.278819 |
| Small | Bilingual Vietnamese–English | 152 | 25.81% | 18.75% | 18.13% | 0.391722 | 0.265159 |
| Small | Concise | 142 | 24.11% | 32.50% | 31.25% | 0.392968 | 0.276617 |
| Full | English standard | 1,512 | 25.64% | 21.88% | 23.13% | 0.363013 | 0.258086 |
| Full | Vietnamese diacritics | 1,462 | 24.79% | 28.13% | 26.25% | 0.376037 | 0.258653 |
| Full | Bilingual Vietnamese–English | 1,474 | 25.00% | 21.25% | 21.25% | 0.398583 | 0.262717 |
| Full | Concise | 1,449 | 24.57% | 28.75% | 29.38% | 0.391390 | 0.279165 |

Each configuration has 160 Top 10 exposure slots per preset. Mean fit uses scored positions across the ranking. Small's minimum-to-maximum exposure ratio is 0.576923 baseline and 0.580000 calibrated. Its maximum absolute gap from eligible share is 8.39 and 7.68 percentage points, respectively. Full's ratio is 0.739130 and 0.723404 and its maximum gap is 4.18 and 4.80 points. TG-037 assigns archetype by `i % 8` and style cohort by `i % 4`, which structurally correlates them. Exposure is descriptive for this generator and provides no estimate for real demographic groups.

### Stage 1 legitimate CVs

The pass rate is 100% and measured FPR is 0% for every subgroup in both presets. FR-26 spam false positives are zero in each subgroup. The following two-sided intervals quantify uncertainty around legitimate-CV FPR. Interval endpoints are percentages.

| Legitimate CV category | Small / Full n | Pass | FPR | FR-26 spam FP | Clopper–Pearson 95% Small / Full | Wilson 95% Small / Full |
| --- | ---: | ---: | ---: | ---: | --- | --- |
| English standard | 4 / 14 | 100% | 0% | 0 | [0, 60.24] / [0, 23.16] | [0, 48.99] / [0, 21.53] |
| Vietnamese diacritics | 4 / 14 | 100% | 0% | 0 | [0, 60.24] / [0, 23.16] | [0, 48.99] / [0, 21.53] |
| Bilingual Vietnamese–English | 4 / 14 | 100% | 0% | 0 | [0, 60.24] / [0, 23.16] | [0, 48.99] / [0, 21.53] |
| Junior / fresher | 4 / 14 | 100% | 0% | 0 | [0, 60.24] / [0, 23.16] | [0, 48.99] / [0, 21.53] |
| Short / minimal | 4 / 14 | 100% | 0% | 0 | [0, 60.24] / [0, 23.16] | [0, 48.99] / [0, 21.53] |
| Incomplete sections | 4 / 14 | 100% | 0% | 0 | [0, 60.24] / [0, 23.16] | [0, 48.99] / [0, 21.53] |
| Divider or table layout | 4 / 14 | 100% | 0% | 0 | [0, 60.24] / [0, 23.16] | [0, 48.99] / [0, 21.53] |
| Career changer | 4 / 14 | 100% | 0% | 0 | [0, 60.24] / [0, 23.16] | [0, 48.99] / [0, 21.53] |

The point estimates meet the 1% target. All subgroup upper bounds exceed it. Observed subgroup FPR gaps are zero on the included synthetic samples.

## Verification evidence

- `python -B -m unittest discover -s eval/calibration/tests -p test_calibration.py -v` passed 24/24, including the Round 1 regression tests, direct `CONFIRMED_MISSING` and `UNKNOWN` coverage, held-out qrel perturbation, sensitive query locations and output-preflight checks.
- `python -B -m unittest discover -s eval -p 'test_*.py' -v` passed 47/47. It discovered all 24 TG-042 tests alongside the 23 existing evaluation tests.
- `python -I -B docs/coordination/tasks/TG-042/verify.py` and the CI dynamic `TG-*/verify.py` command both passed. The selector resolved `TG-042/verify.py`. Both runs completed the TG-041 through TG-036 and CR-002 verifier chain, the TG-042 suite and the Small reproducibility check.
- `python -I -B docs/change-requests/verify_cr002.py` and `python -I -B scripts/automation/test_scheduler.py` passed. Gitleaks found zero leaks in a CI-equivalent scan of the complete tracked and nonignored untracked workspace.
- `git diff --check` passed. The working tree matches the accepted baseline for `backend/`, `frontend/`, `fixtures/synthetic/`, and all frozen or archived Phase 1 artifacts. The verifier checks the raw bytes of V1–V8 and other critical files.

Each preset ran twice as an independent process with `PYTHONHASHSEED=1` and `2`. Both calls used the mock mode with paid dispatch disabled, a USD 20.00 cap and an empty API key.

```powershell
python -B -m eval.calibration.cli --preset small --seed 20260601 --step 10 --output-json (Join-Path $env:TEMP 'tg042-small.json')
python -B -m eval.calibration.cli --preset full --seed 20260601 --step 10 --output-json (Join-Path $env:TEMP 'tg042-full.json')
```

| Preset | Bytes | JSON SHA-256 |
| --- | ---: | --- |
| Small | 70,058 | `2661948900c00cb7de397890dbc60bfed519a3bf4748247a6286dcc22cd65b88` |
| Full | 70,355 | `0aae7b47249f81a6676830d2a23c7fcd6c137e9ed752a52bb4b1592a77d6e194` |

The canonical `raw_digest` SHA-256 is `c1fbfe25e143713564ae4450c60eb6ca2a98c73c32f2179da60218ddaee5c28a` across seven non-Markdown files. For each sorted repository-relative path, the hash input is UTF-8 path bytes, `0x00`, then the raw 32-byte SHA-256 digest of that file.

[Task brief](TASK-BRIEF.md) · [Interview notes](INTERVIEW-NOTES.md)

# TG-040 v0.2.0 implementation report

- **Submission:** `feature/TG-040-search-quality-metrics` at parent `fd506d58aa9b34c740c1707c6e64d3eaffd73459` (`TG-039 v0.2.1 ACCEPTED`). [Task brief v1.0.0](TASK-BRIEF.md) · [Independent review](REVIEW-REPORT.md) · [Interview notes](INTERVIEW-NOTES.md)
- **Authority & Operating Mode:** Implemented under standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget and progress:** Incremental and cumulative spend are `USD 0.00` under the `USD 20.00` lifetime cap (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). **ACCEPTED** after isolated Round 2 `SEC-STD-001` `REVIEW_PASS` (`625c2fa3`, `5/5` Round 1 findings closed, `0` open findings, **`8/8` `SEC-STD-001` PASS**). Accepted roadmap progress advances to **40/58**, Phase 6 **4/7**, and `M6.2 Ranking Evaluation` **1/4**.

## Round 1 Finding Remediations (`5/5` Fixed in `v0.2.0`)

| ID | Severity | Resolution in `v0.2.0` |
| --- | --- | --- |
| `TG40-R1-H1` | `HIGH` | Hardened `_validate_strict_path()` in `eval/metrics/cli.py` to reject leading/trailing whitespace (`raw_str != raw_str.strip()`), ISO control/format/surrogate chars (`Cc`/`Cf`/`Cs`), wildcards (`?`/`*`), embedded colons & drive-relative Windows paths (`C:foo`, `foo\F:\...`), extended/UNC/mixed-slash prefixes (`\\`, `//`, `\/`, `/\`), and verify `resolved.is_absolute()`. Moved strict `json.dumps(..., allow_nan=False)` serialization **before** `resolved.parent.mkdir(...)` in `write_metrics_report_atomic()` so invalid payloads never create directories on disk. |
| `TG40-R1-M1` | `MEDIUM` | Hardened `load_ranking_run_jsonl()` in `eval/metrics/cli.py` to enforce exact schema keys `{"queryId", "rankedDocumentIds"}`, safe trimmed `queryId`, and `_validate_ranked_doc_ids()` on every document list (blocking unhashable elements, non-strings, duplicates, untrimmed IDs, and extra JSON keys). |
| `TG40-R1-M2` | `MEDIUM` | Hardened `load_verified_dataset_split()` in `eval/metrics/cli.py` to enforce `0 <= seed <= MAX_SEED`, safe trimmed IDs on `queryId`/`documentId`, full cross-split `query_meta_all` tracking validating `r_split == expected_split` & `documentType` parity across BOTH splits, zero duplicate `(queryId, documentId)` pairs, and zero `(documentType, documentId)` overlap between `calibration` and `held_out`. |
| `TG40-R1-M3` | `MEDIUM` | Replaced O(n) binomial summation in `eval/metrics/screening.py` with O(1)-memory pure-stdlib **regularized incomplete beta `I_x(a, b)` via modified Lentz continued fraction** (`_betacf` + `_regularized_incomplete_beta` with exact `a == 1` / `b == 1` fast paths and `-math.expm1(math.log(half_alpha) / n)` / `math.exp(math.log(half_alpha) / n)` boundary formulas), dropping `n = 100,000` runtime from `20.3 s` to sub-millisecond while maintaining `< 1e-12` exact binomial tail precision. |
| `TG40-R1-L1` | `LOW` | Unified safe trimmed ID validation via `is_safe_trimmed_string(..., max_len=128)` (rejecting untrimmed strings, `Cc`/`Cf`/`Cs`, and `\u2588`) across `ranking.py`, `screening.py`, and `cli.py`; rejected unknown `queryId` keys in `query_metadata` fail-closed; expanded `test_metrics.py` with full negative regression tests for all 5 Round 1 findings. |

## Implementation

| Area | Design and behavior |
| --- | --- |
| IR Search Ranking Metrics (`eval/metrics/ranking.py`) | Implements exact TREC/Järvelin–Kekäläinen `precision_at_k` (always divided by `K`), `recall_at_k`, `reciprocal_rank` (full & `@K`), `dcg_at_k`, `idcg_at_k`, `ndcg_at_k` (`(2^rel - 1) / log2(rank + 1)`), and `evaluate_ranking_run` (per-query + macro + `byTaskType` + `bySplit`). Fails closed on duplicate doc IDs, untrimmed/control-char IDs, `bool`/out-of-range grades or `K`, duplicate `ks`, unknown `queryId` in `run_rankings` or `query_metadata`, and non-finite floats. |
| Stage 1 Screening & Exact Binomial CIs (`eval/metrics/screening.py`) | Implements `FR-33` & `NFR-12` Stage 1 CV Quality Gate evaluation: 8×8 `V7_SCREENING_STATUSES` confusion matrix, per-verdict precision/recall/F1, 15-category breakdown, binary gate `TP/TN/FP/FN`, `Precision/Recall/F1`, legitimate-resume `FPR`, leak-through `FNR`, and `FR-26` legitimate-to-`SUSPECTED_SPAM` FP counter. Computes **Wilson score** and O(1)-memory exact **Clopper–Pearson** 95% binomial CIs via Lentz regularized incomplete beta (`trials <= 100,000`, sub-ms). |
| Hardened Offline CLI (`eval/metrics/cli.py`) | Supports `--mode self-check` and `--mode evaluate-run`. Cryptographically verifies `TG-039` dataset `manifest.json` (`bytes`, `records`, `sha256`, `bundleSha256`, bounded `seed`), enforces strict cross-split & document-overlap isolation across both splits, validates strict run-file schema (`{"queryId", "rankedDocumentIds"}`), blocks leading-space/drive-relative/extended/UNC/wildcard/control-char/symlink paths, serializes strict RFC 8259 JSON (`allow_nan=False`) before `mkdir`, restricts repo writes to `eval/out/`, and emits ASCII-safe stdout/stderr (`rc=2`). |
| Shared `eval/` AST Allowlist Alignment (`TG-037..040/verify.py`) | Added pure IEEE-754 stdlib `"math"` (zero I/O/network/dynamic execution) to `ALLOWED_TOP_IMPORTS` per `TASK-BRIEF.md` §2.1 so the entire verifier chain passes standalone and chained. |
| Tests & Verifier (`eval/metrics/tests/test_metrics.py`, `TG-040/verify.py`) | `4/4` comprehensive suites verifying golden hand-computed IR metrics, exact Clopper–Pearson/Wilson CIs (including sub-500ms `n = 100,000` exact tail residual proof), live `TG-039` `held_out` integration, all 5 Round 1 adversarial security/isolation probes, and byte-identical CLI determinism. |

## Verification (`TG-040 v0.2.0` — Automated Gate Run `2026-12-18`)

| Gate | Observed result |
| --- | --- |
| TG-040 unit tests & chained verifiers | `eval/metrics/tests/test_metrics.py` (`4/4` PASS), `TG-040/verify.py` (chaining `TG-039` `4/4` -> `TG-038` `5/5` -> `TG-037` `6/6` -> `TG-036` -> `CR-002`, AST allowlist, 2-run byte-identical ASCII self-check CLI), `verify_cr002.py`, dynamic CI latest verifier (`TG-040/verify.py`), and `test_scheduler.py` all passed. |
| Analytical self-check (`--mode self-check`) | `10/10` exact analytical checks PASS (`precisionAt4 = 0.5`, `recallAt4 = 0.666666666667`, `reciprocalRank = 0.5`, `ndcgAt4 = 0.46515711192`, `clopperPearsonZeroOf70Upper = 0.051333797151`). |
| Security & baseline integrity | CI-parity Gitleaks (`5.08 MB`) found **0 leaks**. `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), `frontend/`, `fixtures/synthetic/`, 6 frozen Phase 1 docs, and 4 archives verified 100% untouched. |

## Source fingerprint (`TG-040 v0.2.0`)

- **Canonical `raw_digest` SHA-256** (`utf8(path) + \0 + sha256(bytes)` across **10** sorted non-Markdown files vs `fd506d58aa9b34c740c1707c6e64d3eaffd73459`):
  `c64fefc0ba276675c18fab4baefd1e0f8e0e91c8cf4173d5032e8e384d346b2b`
- **Included non-Markdown files (`10`):**
  1. `docs/coordination/tasks/TG-037/verify.py`
  2. `docs/coordination/tasks/TG-038/verify.py`
  3. `docs/coordination/tasks/TG-039/verify.py`
  4. `docs/coordination/tasks/TG-040/verify.py`
  5. `eval/metrics/__init__.py`
  6. `eval/metrics/cli.py`
  7. `eval/metrics/ranking.py`
  8. `eval/metrics/screening.py`
  9. `eval/metrics/tests/__init__.py`
  10. `eval/metrics/tests/test_metrics.py`

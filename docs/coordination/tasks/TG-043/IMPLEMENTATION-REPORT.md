# TG-043 v0.2.0 — Implementation report

Codex implemented the approved Evaluation Report plan on `feature/TG-043-evaluation-report` from `f86c56907b17e95a2ccffbd3b805deece691b008`. The task consolidates Phase 6 evidence under SEC-STD-001 and the CR-002 budget baseline. Actual and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. [Task brief](TASK-BRIEF.md)

## Deliverables

- The seven-part English report consolidates accepted TG-037 through TG-042 evidence, pins provenance and reproduction commands, and separates measured offline outcomes from missed or qualified targets and deferred Phase 7 checks. The Documentation Portal links directly to the report. [Evaluation report](../../../evaluation/EVALUATION-REPORT.md) · [Documentation Portal](../../../README.md)
- The verifier checks the Git index and working tree against the accepted baseline, rejects non-ignored untracked files and separately scans for bytecode, checks raw bytes and audits the publication's sections, keyed evidence tables, links and text hygiene. It chains TG-042 and the earlier accepted checks. [Verifier](verify.py)
- The Vietnamese interview notes cover the actual results, calibration transfer, cohort confounding, binomial bounds and reproduction. [Interview notes](INTERVIEW-NOTES.md)

## Evidence reconciliation

- The approved Small corpus hash yields 24 calibration jobs and 76 held-out jobs, all published. An aside in the accepted TG-041 prose described a 50-job held-out split. The report uses counts from the reproduced corpus manifest and identifies the grade-based Small precision limits as derived from the hash-verified TG-039 qrels. Fourteen of 16 job-search queries have fewer than ten positive judgments, which gives a job-only oracle P@10 ceiling of 0.68125 and an overall ceiling of 0.840625. The report preserves TG-041's measured ranking scores and artifact hashes. [TG-039 evidence](../TG-039/IMPLEMENTATION-REPORT.md) · [TG-041 evidence](../TG-041/IMPLEMENTATION-REPORT.md)
- The Full BM25 + eval-1 k60 result reaches P@10 0.887500 in the offline experiment. The default mock mirror scores 0.081250 and the selected Small BM25 + eval-1 result scores 0.628125. The report distinguishes software proxies from live Phase 7 evidence, modeled Stage 2 cost from actual spend, and finite synthetic audit scope from production fairness claims.
- Both TG-041 presets were reproduced and verified against their accepted JSON SHA-256s before extracting the detailed Small rankings, per-category screening counts and confusion diagonals. The TG-042 Small and Full JSON hashes were independently recomputed from their accepted artifacts before cross-checking calibration and fairness.
- A pre-edit raw-byte snapshot and post-cleanup comparison covered 364 tracked files in the protected trees and frozen documents. Two existing Windows CRLF manifest copies have byte-equivalent LF Git blobs and retain their original on-disk bytes. The verifier permits only the pinned checkout representations for these two paths. Round 1 displaced three ignored directories. On 2026-12-22 Codex restored `frontend/node_modules`, `frontend/dist` and `backend/target` intact and removed the empty external holding directory. All three were present during verification.

## Round 2 remediation (2026-12-22)

- **TG43-R1-H1** Git now applies `--exclude-standard` to untracked files. A separate traversal rejects `__pycache__`, `*.pyc` and `*.pyo` under `eval/` and the task directory, pruning only `eval/out/`. Frontend `npm.cmd test` passed 75/75 tests in 16 files. `npm.cmd run typecheck` and `npm.cmd run lint` both ran `tsc --noEmit` successfully. `npm.cmd run format:check` passed.
- **TG43-R1-M1** Section 4 and the verifier pin the ninth eligible category `near_duplicate_variant` and the non-eligible `legit_borderline_ambiguous` to their verdicts, reason codes and flags in `eval/synthetic/generator.py`. The pooled denominators remain 36 and 126.
- **TG43-R1-M2** The verifier removes specific deferral and negation phrases and target bounds before checking for affirmative verbs or numeric results. Generic nouns no longer excuse a claim. The eight Round 1 examples run on every verification.
- **TG43-R1-L1** The report has one paragraph break before the metric self-checks. Hygiene checks reject mixed-case placeholders and Windows drive paths with either separator.
- All 26 negative probes passed. Eight tested Phase 7 claims, three tested eligibility, one used a real untracked file in a temporary directory added to the protected path list in memory, six tested bytecode in isolated directory trees and eight tested text hygiene. Positive controls included ignored output under `eval/out/`, a deferred measurement and a target bound. Temporary fixtures were removed.
- Standalone `python -I -B docs/change-requests/verify_cr002.py` and `python -I -B scripts/automation/test_scheduler.py` passed. A separate whole-directory Gitleaks scan raised seven generic-key warnings confined to the ignored local `.env`. Its contents were left untouched.
- `python -B -m unittest discover -s eval -p 'test_*.py'` passed all 47 tests. The direct `python -I -B docs/coordination/tasks/TG-043/verify.py` run and the dynamic selector from `.github/workflows/ci.yml` both passed the full chain with `frontend/node_modules` present. CI selected TG-043.
- `git diff --check` passed. Gitleaks 8.30.1 (`gitleaks dir . --config .gitleaks.toml --redact --no-banner`) found zero leaks in a temporary snapshot of all 605 tracked and non-ignored new files, including the pending TG-043 changes. Git excludes the local `.env` via `.gitignore` line 1.

**READY_FOR_REVIEW (Round 2)** on 2026-12-22. Antigravity owns independent verification of all four [Round 1 findings](REVIEW-REPORT.md). Accepted progress remains 42/58, Phase 6 6/7 and M6.2 3/4. [Shared handoff](../../WORKFLOW-STATUS.md)

## Publication fingerprints

| File | Method | SHA-256 |
| --- | --- | --- |
| `docs/coordination/tasks/TG-043/verify.py` | Canonical `raw_digest` over the single non-Markdown file | `c4504f02d403863c4b592e42c19e06351228398d79a2a6554dd28f21adb1ce11` |
| `docs/evaluation/EVALUATION-REPORT.md` | Raw UTF-8 file bytes | `fdb55f05a93e5996b90656760b8d4b6d80296115e4ef91e93b98d6ae4703313a` |
| `docs/README.md` | Raw file bytes | `1401dd44aaf6d89f4b5c3f93896a35f483e4d9990dff37e696152904f908ce64` |

The canonical `raw_digest` is SHA-256 over the UTF-8 repository-relative path, one `0x00` byte and the 32-byte SHA-256 digest of the raw verifier bytes.

## Original v0.1.0 verification (historical)

- Ran the published PowerShell quickstart. All six CLI entry points completed, the ten metric self-checks passed, and all eight corpus, dataset, experiment and calibration hashes for Small and Full matched the manifest. JSON outputs were created in fresh temporary directories outside the repository using `python -B`.
- The verifier's fast checks validated the seven ordered report sections, keyed scorecard, accepted commit ancestry, corpus and artifact hashes, Stage 1 tables, both 12-system ranking tables and the calibration and fairness evidence. Its protected inventory check found no untracked or ignored files in the locked trees.
- Twenty negative probes passed for malformed UTF-8, control characters, private-text patterns, placeholders, changed metrics and digests, premature Phase 7 claims, untracked bytecode and staged drift. The probes used in-memory copies or files outside the repository.
- Standalone `python -I -B docs/change-requests/verify_cr002.py` and `python -I -B scripts/automation/test_scheduler.py` passed. `git diff --check` passed. The CI-equivalent Gitleaks workspace scan found zero leaks.
- `python -I -B docs/coordination/tasks/TG-043/verify.py` and the dynamic CI latest-task verifier passed. The selector resolved `TG-043/verify.py`. Both runs passed the upstream TG-042 chain and the TG-043 report, portal, inventory and fingerprint checks.

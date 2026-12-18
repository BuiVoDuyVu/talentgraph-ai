# TG-039 v0.2.1 implementation report

- **Submission:** `feature/TG-039-labeled-evaluation-dataset` at parent `8afd35a6dc00fb2067a46538418ad1e62c5dee7c` (`TG-038 v0.2.0 ACCEPTED`). [Task brief v1.0.0](TASK-BRIEF.md) · [Independent review](REVIEW-REPORT.md) · [Interview notes](INTERVIEW-NOTES.md)
- **Authority & Operating Mode:** Implemented under standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget and progress:** Incremental and cumulative spend are `USD 0.00` under the `USD 20.00` lifetime cap (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). **ACCEPTED** after isolated Round 3 `SEC-STD-001` `REVIEW_PASS` (`dfe1393c`, `8/8` cumulative findings closed, `0` open findings, **`8/8` `SEC-STD-001` PASS**). Accepted roadmap progress advances to **39/58**, Phase 6 **3/7**, and **`M6.1 Dataset Engineering` 3/3 COMPLETE**.

## Round 2 Residual Remediation (`1/1` Fixed in `v0.2.1`)

| ID | Severity | Resolution in `v0.2.1` |
| --- | --- | --- |
| `TG39-R2-L1` | `LOW` | Guarded all set/dict/frozenset lookups in `audit_labeled_dataset_files()` (`queryId`, `documentType`, `documentId`, `expectedStage1Verdict`, `duplicateOfSampleId`, `manifest.files[].path`) and `DatasetBuildConfig.preset` (`builder.py:76`) with `isinstance(..., str)` checks so tampered unhashable JSON fields (`[]`/`{}`) fail closed cleanly (`allPassed: False` or `ValueError`) without raising `TypeError`. Added negative regression tests in `test_standalone_auditor_fail_closed_checks()`. |

## Round 1 Finding Remediations (`7/7` Fixed in `v0.2.0`)

| ID | Severity | Resolution in `v0.2.0` |
| --- | --- | --- |
| `TG39-R1-H1` | `HIGH` | Hardened `_read_verified_corpus()` & record parsing in `eval/dataset/builder.py`: strict `_strict_json_loads()` (`_reject_duplicate_keys`, `_reject_json_constant` rejecting `NaN`/`Infinity`), cryptographic verification of all 5 TG-037 files (including `companies.jsonl`), recomputed `bundleSha256` & `counts` parity, strict `_require_bool(profile, "discoveryOptIn")` blocking truthy `"false"` string bypasses, unique ID / valid enum / complete sidecar schema checks raising `ValueError` cleanly (no raw `AttributeError`/`KeyError` tracebacks in `cli.py`). |
| `TG39-R1-H2` | `HIGH` | Validated `corpus_dir` directly via `_validate_safe_path()` in `DatasetBuildConfig.validate()`, rejected overlapping `corpus_dir`/`output_dir` paths (blocking in-place corpus self-overwrite), and enforced strict `corpus_manifest` agreement against requested `seed`, `preset` counts, `taxonomy.version`, and `taxonomy.sha256_hex`. |
| `TG39-R1-H3` | `HIGH` | Updated `DatasetBuildConfig.taxonomy_path` (`Path | str`, passed raw from `cli.py`) to pass through `_validate_safe_path(self.taxonomy_path, label="taxonomy_path")` inside `DatasetBuildConfig.validate()`, blocking Windows extended/device/UNC prefixes (`\\?\`, `\\.\`, `//`, `\/`, `/\`) and uncollapsed/collapsed symlink/junction traversal. |
| `TG39-R1-H4` | `HIGH` | Rebuilt `audit_labeled_dataset_files()` fail-closed: `_validate_safe_path()`, single bounded reads (`<= 64 MiB`), strict JSON parsing, `nonEmptySplits` check, strict qrel domain/type/grade (`int` not `bool` in `{0,1,2,3}`) checks without `KeyError`, fail-closed `zeroOptedOutPositiveProfiles` when `opted_out_profile_ids is None`, non-empty CV `textSha256` cross-split overlap check, cohort-token scan across all 3 JSONL files, and `manifestSha256Parity` verifying `manifest.json` bytes/records/SHA-256/`bundleSha256` (strict non-`bool` integer checks + safe handling of corrupt/non-UTF-8 `manifest.json`), invoked post-manifest before atomic promotion. |
| `TG39-R1-M1` | `MEDIUM` | Defined `DATASET_PRESETS = {"small": (1_000, 100, 6), "full": (10_000, 1_000, 20)}` in `eval/dataset/builder.py` and `cli.py`, removing the broken `smoke` preset so every advertised preset deterministically satisfies all leakage and non-degeneracy audit checks. |
| `TG39-R1-M2` | `MEDIUM` | Aligned `Q-PRO-024` (`experience_band = "ENTRY"`) and all 48 curated queries in `eval/dataset/queries.py` so every `required_skill` and seniority level is faithfully represented in `query_text` (via canonical names or `eval-1` synonyms); implemented complete `validate_eval_queries()` checks (ID/text/skill `is_safe_trimmed_string`, archetype/band/location enums, unique non-empty skills, `16`/`32` split balance, `24`/`24` task balance, all 8 archetypes). |
| `TG39-R1-L1` | `LOW` | Added ASCII-safe `_safe_stderr()` (`backslashreplace`) in `eval/dataset/cli.py`, expanded `test_dataset.py` to `4` suites covering every Round 1 attack vector (including real mid-stream FD-leak verification after all 3 writers open and corrupt/non-UTF-8 `manifest.json`), and hardened `TG-039/verify.py` with `out_a == out_b` per-file byte parity and `bundleSha256` recomputation. |

## Implementation

| Area | Design and behavior |
| --- | --- |
| Curated natural-language queries (`eval/dataset/queries.py`) | `48` curated synthetic queries (`24` `JOB_SEARCH` + `24` `PROFILE_SEARCH`, `6` per archetype across all `8` engineering archetypes, strictly split `16` `calibration` / `32` `held_out`). Uses natural-language & `eval-1` synonym phrasing aligned with `required_skills` and seniority, validated by `validate_eval_queries()` and `eval.synthetic.hygiene.validate_synthetic_text`. |
| Independent qrels & CV split builder (`eval/dataset/builder.py`) | Computes graded relevance (`0/1/2/3`) strictly from hidden ground-truth `eval_sidecar.jsonl` archetype + structured skill overlap + experience band + location (zero dependence on FTS/cosine/RRF retrieval scores). Enforces strict split isolation (`calibration` queries judge ONLY `calibration` docs; `held_out` queries judge ONLY `held_out` docs), enforces boolean `discoveryOptIn == True` privacy for recruiter positive qrels, samples bounded hard negatives (`<= 20` facet-only + `<= 25` total negatives per query), and extracts `V7`-aligned `FR-33` 15-category CV evaluation labels (`cv_eval_labels.jsonl`). Cryptographically verifies all 5 pre-generated `--corpus-dir` files, counts, provenance (`seed`/`preset`/`taxonomy`), and `bundleSha256` with bounded reads (`<= 64 MiB`). Writes all outputs atomically via `ExitStack` + same-FS temp staging + post-manifest parity audit + `os.replace()` (`manifest.json` last), enforcing `_validate_safe_path()` on `taxonomy_path`, `corpus_dir`, `output_dir`, and `dataset_dir`. |
| Fail-closed leakage & manifest auditor (`audit_labeled_dataset_files`) | Runs 13 pre-manifest + 14 post-manifest hard invariants (`manifestSha256Parity` included): non-empty splits, zero query/document split overlap, qrel domain/type/grade/split validity, zero duplicate `(queryId, documentId)` pairs, fail-closed `zeroOptedOutPositiveProfiles`, zero leaked fairness cohort tokens across all 3 JSONL files, every query has positive (`>= 2`) and hard-negative (`0`) judgments, `V7` CV compliance, `15/15` CV categories in both splits, zero cross-split CV duplicates, and zero non-empty cross-split CV `textSha256` overlap. |
| Offline CLI, tests & AST verifier (`eval/dataset/cli.py`, `test_dataset.py`, `TG-039/verify.py`) | Offline CLI (`python -B -m eval.dataset.cli`) exposes `small` & `full`, outputs ASCII-safe JSON (`ensure_ascii=True`) and ASCII-escaped `_safe_stderr()` (`rc=2`) without tracebacks. `test_dataset.py` (`4/4` PASS) verifies determinism, on-disk hashes, `0/1/2/3` grades, zero leakage, opt-in privacy, corpus tamper & provenance rejections, standalone auditor fail-closed checks, path/extended-prefix/symlink/mid-stream-FD-cleanup safety, and CLI parity. `TG-039/verify.py` chains `TG-038/verify.py` (`TG-037` -> `TG-036` -> `CR-002`), confirms immutable baselines untouched, enforces alias-independent AST stdlib allowlist across all `eval/**/*.py`, and verifies two live deterministic CLI runs (`--preset small`) with byte-for-byte file & `bundleSha256` parity. |

## Measured Dataset Builds (`2026-12-17`, `TG-039 v0.2.0`, `USD 0.00`, Seed `20260601`, `mvp-1`)

| Preset | Corpus Scale | Queries (`cal`/`held`) | Qrels (`JOB`/`PRO`) | Grade Dist `cal` (`0/1/2/3`) | Grade Dist `held_out` (`0/1/2/3`) | CV Labels (`cal`/`held`) | Double-Run Runtime | Byte-Identical `bundleSha256` | Audit (`14/14`) |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `small` | `1,000` profiles / `100` jobs / `90` CVs | `48` (`16` / `32`) | `3,828` (`844` / `2,984`) | `356 / 228 / 129 / 62` | `800 / 1,453 / 626 / 174` | `90` (`30` / `60`) | `2,324.74 ms` / `1,966.17 ms` | `df1269fc1165bd8167ce901e4e67b3b6747344502886e2e73d7cfa644e88cbab` | **PASS** |
| `full` | `10,000` profiles / `1,000` jobs / `300` CVs | `48` (`16` / `32`) | `27,379` (`3,432` / `23,947`) | `400 / 2,678 / 1,127 / 490` | `800 / 13,757 / 6,494 / 1,633` | `300` (`90` / `210`) | `11,544.22 ms` / `15,186.04 ms` | `5ff3f1db6c73f9899e7945f65b423962be4e389283193381aadb76f8120eb528` | **PASS** |

## Verification (`TG-039 v0.2.0` — Automated Gate Run `2026-12-17`)

| Gate | Observed result |
| --- | --- |
| TG-039 unit tests & verifiers | `eval/dataset/tests/test_dataset.py` (`4/4` PASS in `18.354s`), `TG-039/verify.py` (chaining `TG-038` `5/5` -> `TG-037` `6/6` -> `TG-036` -> `CR-002`, AST allowlist, live 2-run deterministic CLI with per-file & `bundleSha256` parity), `verify_cr002.py`, dynamic CI latest verifier (`TG-039/verify.py`), and `test_scheduler.py` all passed. |
| Security & baseline integrity | CI-parity Gitleaks (`4.98 MB`) found **0 leaks**. `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), `frontend/`, `fixtures/synthetic/`, 6 frozen Phase 1 docs, and 4 archives verified 100% untouched. |

## Source fingerprint (`TG-039 v0.2.1`)

- **Canonical `raw_digest` SHA-256** (`utf8(path) + \0 + sha256(bytes)` across **7** sorted non-Markdown files vs `8afd35a6dc00fb2067a46538418ad1e62c5dee7c`):
  `6b450cbf9e62aafafbe017d449b3d1c1b727a52730734e13d2d361708cf98bc4`
- **Included non-Markdown files (`7`):**
  1. `docs/coordination/tasks/TG-039/verify.py`
  2. `eval/dataset/__init__.py`
  3. `eval/dataset/builder.py`
  4. `eval/dataset/cli.py`
  5. `eval/dataset/queries.py`
  6. `eval/dataset/tests/__init__.py`
  7. `eval/dataset/tests/test_dataset.py`

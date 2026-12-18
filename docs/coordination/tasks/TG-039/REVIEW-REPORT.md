# TG-039 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-039` — Labeled Evaluation Dataset: Independent Qrels & Held-Out Splits (Phase 6 `M6.1` 3/3 COMPLETE)
- **Branch / Parent:** `feature/TG-039-labeled-evaluation-dataset` vs `8afd35a6dc00fb2067a46538418ad1e62c5dee7c` (`TG-038 v0.2.0 ACCEPTED`)
- **Independent Reviewer:** Isolated read-only `research` subagent (`dfe1393c-3913-44c7-8add-607d720cb4db`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md), `FR-33`, `NFR-05`, `NFR-12`, `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-039 v0.1.0` — `2026-12-17`)

- **Audited Fingerprint (`7` non-Markdown files, `raw_digest` SHA-256):** `fcc0f5cc877d59a2b4d28628a6b07b3006181af2f559aa7481199a0b9ea39ec5` — **EXACT MATCH**.
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `4` HIGH, `2` MEDIUM, `1` LOW; `3/8` `SEC-STD-001` dimensions PASS, `5/8` FAIL).

### Round 1 Findings

1. **`TG39-R1-H1` (`HIGH`):** Unhardened `--corpus-dir` ingestion — skipped `bundleSha256` recomputation, `companies.jsonl`, and `counts`; accepted duplicate JSON keys/`NaN`; accepted truthy string `"false"` for `discoveryOptIn` (bypassing opt-in privacy); raised raw `AttributeError`/`KeyError` tracebacks on malformed corpus inputs instead of `ValueError` (`rc=2`).
2. **`TG39-R1-H2` (`HIGH`):** `--corpus-dir` failed to validate provenance agreement (`seed`, `preset` counts, `taxonomyVersion`, `taxonomySha256`), allowed `corpus_dir == output_dir` self-overwrite under `--force`, and wrapped `Path(config.corpus_dir)` before `_validate_safe_path()`.
3. **`TG39-R1-H3` (`HIGH`):** `taxonomy_path` bypassed `_validate_safe_path()`, allowing Windows extended/device/UNC prefixes (`\\?\`, `//?/`, `\\server\share`) and uncollapsed traversal.
4. **`TG39-R1-H4` (`HIGH`):** `audit_labeled_dataset_files()` failed open on empty splits, tampered `manifest.json`, omitted `opted_out_profile_ids=None`, invalid qrel grades/docTypes/unknown queryIds (`KeyError`), unvalidated paths, and unbounded double `.read_text()`, and lacked non-empty CV `textSha256` cross-split & CV cohort scans.
5. **`TG39-R1-M1` (`MEDIUM`):** Advertised `--preset smoke` (`20` jobs) always failed `allQueriesHavePositiveAndNegative` audit.
6. **`TG39-R1-M2` (`MEDIUM`):** `Q-PRO-024` contradicted its own `"entry developer"` query text with `experience_band="MID"`, multiple queries had `required_skills` unmentioned in `query_text`, and `validate_eval_queries()` omitted documented split/task/archetype/enum/clean-string assertions.
7. **`TG39-R1-L1` (`LOW`):** `cli.py` printed raw non-ASCII errors to `sys.stderr`, `test_dataset.py` lacked regression coverage for Round 1 attack vectors & post-writer-open FD cleanup, and `TG-039/verify.py` did not recompute `bundleSha256` or compare `out_a`/`out_b` file bytes.

---

## Round 2 Audit (`TG-039 v0.2.0` — `2026-12-17`)

- **Audited Fingerprint (`7` non-Markdown files, `raw_digest` SHA-256):** `26937fa14ff613d4ab8d7b296f3a65c93a8620211a0b3fa49fd2f71e39052644` — **EXACT MATCH**.
- **Verdict:** **`CHANGES_REQUESTED`** (`7/7` Round 1 findings CLOSED; `1` residual `LOW` finding `TG39-R2-L1` in `Dim 2`; `7/8` `SEC-STD-001` dimensions PASS).
  - **`TG39-R2-L1` (`LOW`):** Unguarded set/dict/frozenset lookups in `audit_labeled_dataset_files()` (`queryId`, `documentType`, `documentId`, `expectedStage1Verdict`, `duplicateOfSampleId`, `manifest.files[].path`) and `DatasetBuildConfig.preset` raised `TypeError: unhashable type` on tampered JSON list/object values.

---

## Round 3 Audit (`TG-039 v0.2.1` — `2026-12-18`) — **`REVIEW_PASS`**

- **Audited Fingerprint (`7` non-Markdown files, `raw_digest` SHA-256):** `6b450cbf9e62aafafbe017d449b3d1c1b727a52730734e13d2d361708cf98bc4` — **EXACT MATCH**.
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`7/7` Round 1 + `1/1` Round 2 = `8/8` cumulative findings CLOSED**; `0` regressions; **`8/8` `SEC-STD-001` dimensions PASS**).
- **Empirical Closures Verified:** `TG39-R2-L1` (`24/24` unhashable-JSON `[]`/`{}` & non-string preset probes handled fail-closed with `0` `TypeError`s), all `7/7` Round 1 findings (`TG39-R1-H1`..`L1`) verified closed, isolated `small` build reproduced exact `bundleSha256 = df1269fc1165bd8167ce901e4e67b3b6747344502886e2e73d7cfa644e88cbab`.
- **Live Gates Confirmed:** `TG-039/verify.py` exited `0` (`4/4` TG-039 tests + `5/5` TG-038 tests + `6/6` TG-037 tests + `TG-036` + `CR-002`, `1,114` Markdown links/anchors, `0` credential hits, AST stdlib allowlist, 2-run deterministic CLI with per-file & `bundleSha256` parity); `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), `frontend/`, `fixtures/synthetic/`, 6 frozen docs, and 4 archives 100% untouched.

### Final 8-Dimension `SEC-STD-001` Scorecard (`8/8` PASS)

| # | Dimension | Status |
|---|---|---|
| 1 | AuthN / AuthZ / Data Privacy & A1/A2 | **PASS** |
| 2 | Input / Parser / Injection & Path Safety | **PASS** |
| 3 | LLM / Pipeline / Responsible AI Fidelity | **PASS** |
| 4 | Concurrency / Resource & Data Integrity | **PASS** |
| 5 | Budget & Fail-Closed Spend Guards (`USD 0.00 / USD 20.00`) | **PASS** |
| 6 | Frontend Security & Accessibility | **PASS** |
| 7 | NFR-08 Telemetry & Secret / Synthetic Privacy Hygiene | **PASS** |
| 8 | Code Quality, Verifier & Test Integrity | **PASS** |

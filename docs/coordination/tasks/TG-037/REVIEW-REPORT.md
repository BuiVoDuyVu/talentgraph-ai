# TG-037 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-037` — Reproducible Synthetic Data Generator (`10,000` Profiles / `1,000` Jobs + `FR-33` 15-Category CV Corpus, Phase 6 `M6.1` 1/3)
- **Branch / Parent:** `feature/TG-037-synthetic-data-generator` vs `a689cc15eead751bc1eb74ccfaeb2828a9fcecb2` (`TG-036 v0.2.1 ACCEPTED`)
- **Independent Reviewer:** Isolated read-only `research` subagent (`c25b2559-5bf9-4a3c-aa3b-6a44ecd6312c`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md), `V2`–`V8` schema invariants, `Stage1CvQualityGate.java` & `SimHash64.java` parity, `PiiRedactor.java` hygiene parity, `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-037 v0.1.0` — `2026-12-17`)

- **Audited Fingerprint (`10` non-Markdown files, `raw_digest` SHA-256):** `6d34f397c23cad3090a6734f041eb9cd34afc8caf08eea1e84fee42f5bc24ef1` — **EXACT MATCH**.
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `2` HIGH, `3` MEDIUM, `1` LOW; `3/8` `SEC-STD-001` dimensions PASS, `5/8` FAIL).

### Round 1 Findings

1. **`TG37-R1-H1` (`HIGH`):** Symlinked target overwrite under `force=True`, Windows junction bypass (`os.path.isjunction`), tracked-repo write bypass (`eval/` and untracked repo subdirs), empty `--output-dir ""` writing to CWD, unprotected `_JsonlWriter` FD leaks, and non-atomic `manifest.json` write.
2. **`TG37-R1-H2` (`HIGH`):** 4 non-`V7` `expectedStage1Verdict` strings across 6/15 categories and Stage 1 / `SimHash64` template misalignments (`legit_borderline_ambiguous`, `spam_gibberish`, `keyword_stuffing`, `near_duplicate_variant`).
3. **`TG37-R1-M1` (`MEDIUM`):** `taxonomy.py` read entire file before 4 MiB check, accepted uppercase UUIDs (`raw_id.lower()` bug), lacked duplicate-key/unknown-field/control-char/entry-count guards, and exposed mutable dicts.
4. **`TG37-R1-M2` (`MEDIUM`):** `hygiene.py` had trailing-newline/bad-label login bypasses, missed VN/SG/international phones, SSN/IDs, `ASIA`/`github_pat_`/`Bearer`/lowercase PEM secrets, email trailing-word-char bypass, and `generator.py` skipped checking `taxonomy.version`.
5. **`TG37-R1-M3` (`MEDIUM`):** `TG-037/verify.py` skipped `TG-036/verify.py`, omitted `fixtures/synthetic/` and `eval/__init__.py`, used a bypassable regex denylist, and didn't verify full manifest equality or on-disk file hashes.
6. **`TG37-R1-L1` (`LOW`):** Broken `-I` CLI `prog` + raw tracebacks, `cohort_concise_junior` experience-band mismatch, unused `OUTPUT_FILENAMES`, and test coverage gaps.

---

## Round 2 Audit (`TG-037 v0.2.0` — `2026-12-17`)

- **Audited Fingerprint (`10` non-Markdown files, `raw_digest` SHA-256):** `2f9a366c0fb5fe9595621fa0c357159d5bc8489fffe9a8b26864465e97a9b27a` — **EXACT MATCH**.
- **Round 1 Closure:** **`6/6` Round 1 findings CLOSED** (`TG37-R1-H1`, `TG37-R1-H2` with `0/1,500` verbatim Stage 1 mismatches & `SimHash64 <= 6`, `TG37-R1-M1`, `TG37-R1-M2`, `TG37-R1-M3`, `TG37-R1-L1`).
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `0` HIGH, `0` MEDIUM, `2` LOW; `6/8` `SEC-STD-001` dimensions PASS).
- **Round 2 Residual Findings:**
  1. **`TG37-R2-L1` (`LOW`):** `Path("   ")` bypassed empty check on Windows, and `generate_dataset` called `config.output_dir.resolve()` without `Path(...)` when passed a `str`.
  2. **`TG37-R2-L2` (`LOW`):** `TG-037/verify.py` AST check only checked `os.<attr>` on literal `os` receiver (missing `import os as o` / `from os import system`), and excluded any path containing `"out"` instead of top-level `eval/out/`.

---

## Round 3 Audit (`TG-037 v0.2.1` — `2026-12-17`) — **`REVIEW_PASS`**

- **Audited Fingerprint (`10` non-Markdown files, `raw_digest` SHA-256):** `55ac7aaf96f83bf92bc09e9241e6e46d4dfec07109c931c8506756c73e75f0a1` — **EXACT MATCH**.
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`8/8` cumulative findings CLOSED**; `0` regressions; **`8/8` `SEC-STD-001` dimensions PASS**).
- **Round 2 Closure Verified:** `TG37-R2-L1` CLOSED (`Path("   ")` empirically rejected with `ValueError` & `0` CWD writes, `Path(config.output_dir).resolve()` handles `str` cleanly, `"linux"` verbatim Stage 1 buzzword parity); `TG37-R2-L2` CLOSED (`parts[0] != "out"` top-level exclusion, `from os import *`/process-call & alias-independent `FORBIDDEN_OS_ATTRS` AST blocking verified empirically).
- **Live Gates Confirmed:** `TG-037/verify.py` exited `0` (`6/6` tests, `1,065` Markdown links/anchors, `0` credential hits); full-scale `--preset full --seed 20260601` matched `bundleSha256` `8c0188d87055f08f901a62a1b4d560df0b66b99b6e5d9468cdb0448d7232cc64` across all 5 JSONL files; `backend/`, `frontend/`, `fixtures/synthetic/`, `V1`–`V8`, 6 frozen Phase 1 docs, and 4 archives 100% untouched.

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

# TG-040 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-040` — Search Quality Metrics & Stage 1 Screening Evaluator (Phase 6 `M6.2` 1/4)
- **Branch / Parent:** `feature/TG-040-search-quality-metrics` vs `fd506d58aa9b34c740c1707c6e64d3eaffd73459` (`TG-039 v0.2.1 ACCEPTED`)
- **Independent Reviewer:** Isolated read-only `research` subagent (`625c2fa3-a5d5-417e-bac6-3d5a3a4705ba`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md), `PRD.md` L132–L134, `FR-26`, `FR-33`, `NFR-12`, `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-040 v0.1.0` — `2026-12-18`)

- **Audited Fingerprint (`10` non-Markdown files, `raw_digest` SHA-256):** `4340e2896eaccb192d841ebf5d8c761e13cd963284f352140d4f3f15c18e4539` — **EXACT MATCH**.
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `1` HIGH, `3` MEDIUM, `1` LOW; `4/8` `SEC-STD-001` dimensions PASS, `4/8` FAIL).

### Round 1 Findings

1. **`TG40-R1-H1` (`HIGH`):** `_validate_strict_path()` allowed leading whitespace before extended/mixed-slash prefixes (`"  \\?\..."`), drive-relative paths (`C:foo`), embedded colons, and control characters; `write_metrics_report_atomic()` called `mkdir()` before `json.dumps(..., allow_nan=False)`.
2. **`TG40-R1-M1` (`MEDIUM`):** `load_ranking_run_jsonl()` did not validate `rankedDocumentIds` elements, untrimmed `queryId`, or unknown extra JSON properties.
3. **`TG40-R1-M2` (`MEDIUM`):** `load_verified_dataset_split()` accepted unbounded `seed`, whitespace/untrimmed IDs, sibling-split qrel contamination, missing `documentType` coherence, and cross-split document overlap.
4. **`TG40-R1-M3` (`MEDIUM`):** `clopper_pearson_interval()` used O(80·n) tail summation (`20.3 s` at `n = 100,000`) instead of O(1)-memory regularized incomplete beta.
5. **`TG40-R1-L1` (`LOW`):** Inconsistent untrimmed & `Cc`/`Cf`/`Cs` ID validation across `ranking.py`/`screening.py`, silently ignored unknown `query_metadata` entries, and missing regression tests for Round 1 attack vectors.

---

## Round 2 Audit (`TG-040 v0.2.0` — `2026-12-18`) — **`REVIEW_PASS`**

- **Audited Fingerprint (`10` non-Markdown files, `raw_digest` SHA-256):** `c64fefc0ba276675c18fab4baefd1e0f8e0e91c8cf4173d5032e8e384d346b2b` — **EXACT MATCH**.
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`5/5` Round 1 findings CLOSED**; `0` regressions; **`8/8` `SEC-STD-001` dimensions PASS**).
- **Empirical Closures Verified:** `TG40-R1-H1` (30+ adversarial path vectors rejected, `allow_nan=False` verified before `mkdir`), `TG40-R1-M1` (`13/13` direct `load_ranking_run_jsonl()` schema/element/trimming probes rejected), `TG40-R1-M2` (`8/8` re-signed dataset tamper/seed/sibling-split/cross-split-overlap probes rejected), `TG40-R1-M3` (O(1)-memory Lentz regularized incomplete beta verified to `3.036e-18` max error vs `MAXIT=5000` reference across `n = 1..100,000`, `1.824 ms` at `1/100k` — `11,138×` speedup), `TG40-R1-L1` (`11/11` uniform `is_safe_trimmed_string` & unknown `query_metadata` probes rejected).
- **Live Gates Confirmed:** `TG-040/verify.py` exited `0` (`4/4` TG-040 + `4/4` TG-039 + `5/5` TG-038 + `6/6` TG-037 + `TG-036` + `CR-002`, `1,139` Markdown links/anchors, `0` credential hits, AST allowlist with authorized `"math"` only, 2-run byte-identical ASCII `--mode self-check`); `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), `frontend/`, `fixtures/synthetic/`, 6 frozen docs, and 4 archives 100% untouched.

### Final 8-Dimension `SEC-STD-001` Scorecard (`8/8` PASS)

| # | Dimension | Status |
|---|---|---|
| 1 | AuthN / AuthZ / Data Privacy & Split Isolation | **PASS** |
| 2 | Input / Parser / Injection & Path Safety | **PASS** |
| 3 | LLM / Pipeline / Responsible AI Fidelity | **PASS** |
| 4 | Concurrency / Resource & Data Integrity | **PASS** |
| 5 | Budget & Fail-Closed Spend Guards (`USD 0.00 / USD 20.00`) | **PASS** |
| 6 | Frontend Security & Accessibility | **PASS** |
| 7 | NFR-08 Telemetry & Secret / Synthetic Privacy Hygiene | **PASS** |
| 8 | Code Quality, Verifier & Test Integrity | **PASS** |

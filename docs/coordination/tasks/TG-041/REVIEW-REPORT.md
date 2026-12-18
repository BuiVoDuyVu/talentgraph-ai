# TG-041 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-041` — Ranking & Model Experiments + Stage 1 Quality-Gate Ablation (Phase 6 `M6.2` 2/4)
- **Branch / Parent:** `feature/TG-041-ranking-experiments` vs `0467ee79a63885bb28e2771b16bd9cfd6f0d3a92` (`TG-040 v0.2.0 ACCEPTED`)
- **Independent Reviewer:** Isolated read-only `research` subagent (`7cc936cc-a51e-4b6c-9497-434b3403b88d`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md), `PRD.md` L132–L134, `FR-26`, `FR-33`, `NFR-11`, `NFR-12`, `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-041 v0.1.0` — `2026-12-18`)

- **Audited Fingerprint (`8` non-Markdown files, `raw_digest` SHA-256):** `2cceb93ed1a24ce0be169fcfb8a5f26555e03018441ba52c826861d4fdda9978` — **EXACT MATCH**.
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `2` HIGH, `2` MEDIUM, `1` LOW; `4/8` `SEC-STD-001` dimensions PASS, `4/8` FAIL).

### Round 1 Findings

1. **`TG41-R1-H1` (`HIGH`):** `stage1_ablation.py` omitted `TextNormalizer.normalize()` (allowing zero-width `\u200b` / BiDi `\u202e` prompt-injection smuggling, whitespace-only misclassification, and CRLF duplicate miss), used ASCII-only repeated-run regex (missing Unicode `\p{L}` runs like `"ệ" * 30`), included Unicode `Nl`/`No` in `_simhash_tokenize()`, and lacked `hamming64` uint64 bounds.
2. **`TG41-R1-H2` (`HIGH`):** Missing fail-closed schema/type/duplicate validation in `build_authorized_split_corpus()` and `run_ranking_experiments()` (unhandled `KeyError`/`TypeError` on malformed valid-manifest bundles, fail-open `taskType` routing to `profile_index`, duplicate `jobId`/`profileId`), unverified TOCTOU re-read of `queries.jsonl`, and missing opted-out `qrels` cross-audit in `cli.py`.
3. **`TG41-R1-M1` (`MEDIUM`):** Non-canonical UUID variants bypassed deduplication/fusion in `rrf_fuse()`, unvalidated `pool_size` and unsorted padding order in `CorpusRetrieverIndex`, `NaN -> 1.0` clamp in `sparse_cosine_similarity()`, and NBSP (`U+00A0`) tokenization drift in `mock_hash1536_sparse()`.
4. **`TG41-R1-M2` (`MEDIUM`):** `run_stage1_ablation()` silently dropped non-Mapping items and accepted invalid/cross-split/self-referential `duplicateOfSampleId`; `_modeled_stage2_usd()` used binary float ceiling with 8/5000 rounding drifts vs `AiCostEstimator.java`.
5. **`TG41-R1-L1` (`LOW`):** `_FastTaxonomyExpander` missed `eval-1` key `pg_vector` due to `_` exclusion in `TECH_TOKEN_RE`; `_preflight_output_json()` missed non-directory ancestors; `TG-041/verify.py:238` allowed `bool` `False == 0.0`.

---

## Round 2 Audit (`TG-041 v0.2.0` — `2026-12-18`) — **`REVIEW_PASS`**

- **Audited Fingerprint (`8` non-Markdown files, `raw_digest` SHA-256):** `7b4e09aab74f8f4f5cfe56cd26db3a854dea5df06c158094f978160e40c3c864` — **EXACT MATCH**.
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`5/5` Round 1 findings CLOSED**; `0` regressions; **`8/8` `SEC-STD-001` dimensions PASS**; **`66/66` adversarial probes PASS**).
- **Empirical Closures Verified:** `TG41-R1-H1` (zero-width `\u200b`, BiDi `\u202e`, soft-hyphen `\u00ad`, lone-surrogate `\ud800` smuggling blocked; Unicode `L*`/`Nd` repeated runs caught while dividers stay `VALID`; whitespace-only `INVALID_FILE`; `SimHash64` `L*`/`Nd` parity; uint64 `hamming64`; CRLF duplicate parity `1.0`), `TG41-R1-H2` (strict `ValueError` schema/duplicate/boolean/taskType/ks/rrf_ks validation, TOCTOU-free `_read_verified_queries_jsonl()`, `_verify_qrels_against_authorized_corpus()` blocking opted-out/cross-split qrels with `rc=2`), `TG41-R1-M1` (canonical lowercase UUIDs in `rrf_fuse()`, Java `Character.isWhitespace` parity in `mock_hash1536_sparse()`, `NaN`/`Inf` rejection in `sparse_cosine_similarity()`, validated `search_*()` & sorted `dist==1.0` unsigned UUID order), `TG41-R1-M2` (exact integer micro-USD ceiling with **`0/5,000` drift** vs `AiCostEstimator.java` `BigDecimal` `CEILING`, fail-closed `run_stage1_ablation()` & same-split `duplicateOfSampleId`), `TG41-R1-L1` (**100% of mapped `eval-1.json` keys** including `pg_vector` expand cleanly, non-directory ancestor preflight rejection, non-`bool` spend guard in `TG-041/verify.py`).
- **Live Gates Confirmed:** `TG-041/verify.py` exited `0` (`4/4` TG-041 + `4/4` TG-040 + `4/4` TG-039 + `5/5` TG-038 + `6/6` TG-037 + `TG-036` + `CR-002`, `1,164` Markdown links, AST stdlib allowlist, 2-run byte-identical `small` CLI); `eval/metrics/ranking.py` verified 35/35 IDENTICAL; `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), `frontend/`, `fixtures/synthetic/`, 6 frozen docs, and 4 archives 100% untouched.

### Final 8-Dimension `SEC-STD-001` Scorecard (`8/8` PASS)

| # | Dimension | Status |
|---|---|---|
| 1 | AuthN / AuthZ / Data Privacy & Split Isolation | **PASS** |
| 2 | Input / Parser / Injection & Path Safety | **PASS** |
| 3 | LLM / Pipeline / Responsible AI & IR Fidelity | **PASS** |
| 4 | Concurrency / Resource & Data Integrity | **PASS** |
| 5 | Budget & Fail-Closed Spend Guards (`USD 0.00 / USD 20.00`) | **PASS** |
| 6 | Frontend Security & Accessibility | **PASS** |
| 7 | NFR-08 Telemetry & Secret / Synthetic Privacy Hygiene | **PASS** |
| 8 | Code Quality, Verifier & Test Integrity | **PASS** |

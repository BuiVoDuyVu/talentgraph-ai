# TG-038 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-038` — Versioned Skill Taxonomy (`eval-1`) & Normalization Evidence (Phase 6 `M6.1` 2/3)
- **Branch / Parent:** `feature/TG-038-skill-taxonomy` vs `154aafa657a8281edb04918c3dc749203563fbbe` (`TG-037 v0.2.1 ACCEPTED`)
- **Independent Reviewer:** Isolated read-only `research` subagent (`cd79b275-b4ac-4b92-b525-6f74f7643a6f`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md), `TG-007` L349 (`FR-10` non-coercion), `SkillTaxonomyAssetLoader.java` / `CompiledSkillTaxonomy.java` / `SkillTaxonomyLookup.java` parity, `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-038 v0.1.0` — `2026-12-17`)

- **Audited Fingerprint (`9` non-Markdown files, `raw_digest` SHA-256):** `1117449ac9837963cc2b57b9d74d5873b3a4ecedfa252b86a46a3d891099a0ae` — **EXACT MATCH**.
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `2` HIGH, `2` MEDIUM, `1` LOW; `5/8` `SEC-STD-001` dimensions PASS, `3/8` FAIL).

### Round 1 Findings

1. **`TG38-R1-H1` (`HIGH`):** Windows extended-length prefix (`\\?\`) bypassed `write_json_report_atomic()` repository containment, and uncollapsed `..` paths (`nonexistent/../<symlink>`) could skip ancestor symlink checks.
2. **`TG38-R1-H2` (`HIGH`):** `eval-1.json` contained false-equivalence/contradictory aliases (`"modular monolith"` -> Microservices, `"oidc"` -> OAuth 2.0, `"protobuf"`/`"protocol buffers"` -> gRPC, `"opensearch"` -> Elasticsearch, `"bash"` -> Linux, plus overly broad aliases) violating `TG-007` L349 non-coercion.
3. **`TG38-R1-M1` (`MEDIUM`):** `are_compatible()` lacked `is_safe_trimmed_string()` bounds/control/format/surrogate/mask checks enforced by Java `SkillTaxonomyLookup.areCompatible()`.
4. **`TG38-R1-M2` (`MEDIUM`):** `load_normalization_cases()` did not enforce clean trimmed metadata strings or canonical lowercase UUIDs on `MAPPED` `expectedSkillId`.
5. **`TG38-R1-L1` (`LOW`):** `cli.py` used `ensure_ascii=False` (risking `cp1252` `UnicodeEncodeError`), `run_versioned_benchmark()` allowed duplicate `taxonomyVersion` overwrites, `evaluate_taxonomy()` allocated an unused `mismatches` list, `compare_versions()` ignored ambiguity narrowing, and `punctuation_unicode` lacked NBSP/Unicode cases.

---

## Round 2 Audit (`TG-038 v0.2.0` — `2026-12-17`) — **`REVIEW_PASS`**

- **Audited Fingerprint (`9` non-Markdown files, `raw_digest` SHA-256):** `9e57bda4edc393d8a4354ba302f612c2f783b83b71e16923d3a10a5c326b8885` — **EXACT MATCH**.
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`5/5` Round 1 findings CLOSED**; `0` regressions; **`8/8` `SEC-STD-001` dimensions PASS**).
- **Empirical Closures Verified:** `TG38-R1-H1` (`15/15` extended/device/UNC/NUL/traversal/sibling-dir probes blocked, `eval/out/<file>.json` allowed), `TG38-R1-H2` (`13/13` removed contradictory/broad aliases return `UNMAPPED`, `demo-1 ⊂ mvp-1 ⊂ eval-1` verbatim, exact `{"spring", "orm", "e2e"}`), `TG38-R1-M1` (full Java `SkillTaxonomyLookup.areCompatible()` parity), `TG38-R1-M2` (strict fixture metadata & lowercase UUID validation), `TG38-R1-L1` (`ensure_ascii=True` verified under `cp1252`, duplicate-version rejection, integer `mismatch_count`, `narrowedAmbiguousTerms` check, Unicode NBSP `\u00a0` cases).
- **Live Gates Confirmed:** `TG-038/verify.py` exited `0` (`5/5` TG-038 tests + `6/6` TG-037 tests + `TG-036` + `CR-002`, `1,087` Markdown links/anchors, `0` credential hits, `120/120` `eval-1` accuracy, `0` false mappings); `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), `frontend/`, `fixtures/synthetic/`, 6 frozen docs, and 4 archives 100% untouched.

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

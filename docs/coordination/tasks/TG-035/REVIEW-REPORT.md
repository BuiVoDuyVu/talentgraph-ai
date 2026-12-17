# TG-035 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-035` — Explainable Score (`GET /api/v1/recommendations/jobs/{jobId}/explanation`)
- **Branch / Parent:** `feature/TG-035-explainable-score` vs `b1370928d603d3ebb113db11688364256762cb67` (`TG-034 v0.2.0 ACCEPTED`)
- **Independent Reviewer:** Isolated read-only `research` subagent (`11c94f07-5e42-4f62-95c4-f58fd33e59e9`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md), frozen Phase 1 specs (`API-CONTRACT.md` L114/L166/L355–L412, `BUSINESS-RULES.md` `TG3-BR-11`, `USE-CASES.md` `UC-11`, `ACCEPTANCE-SCENARIOS.md` `AC-14a/b`, `AC-15a/b`), `V1`–`V8` immutability, `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-035 v0.1.0` — `2026-12-17`)

- **Independently Recomputed Canonical 8-File Non-Markdown `raw_digest` SHA-256:**
  `34e0f9d426705f38b6c7fd0b0bd35b778d79c31be95a6ef00f85b83b02ad68d3` — **EXACT MATCH**.
- **Verdict:** **`REVIEW_PASS`** (`0` CRITICAL, `0` HIGH, `0` MEDIUM, `0` LOW; **`8/8` `SEC-STD-001` dimensions PASS**; `0` weakened assertions; `0` baseline/migration/route/frontend mutations).
- **Read-Only Verifier Confirmation:** `python -I -B docs/coordination/tasks/TG-035/verify.py` exited **`0`** (`996` Markdown links/anchors, `6/6` frozen Phase 1 SHA-256 docs, `4/4` archives, `0` credential matches).

### `SEC-STD-001` 8-Dimension Scorecard (`8/8 PASS`)

| # | Dimension | Status | Independent Verification Evidence |
| --- | --- | --- | --- |
| 1 | AuthN / AuthZ / A1 Ordering & A2 | **PASS** | `RoutePolicy.java:43` (`Guard.Self`) and `IdentitySecurity.java` untouched. Strict A1 order `401 -> 403 -> 409 INVALID_STATE -> 400 INVALID_REQUEST -> 404 NOT_FOUND`; uniform `404` across `DRAFT`, `CLOSED`, admin-suppressed, disabled-company, and missing jobs; single `Cache-Control: no-store`; zero raw CV (`A2`) exposure. |
| 2 | Input / Parser / Injection Safety | **PASS** | 100% parameterized JDBC (`11` `?` placeholders / `11` args; `1` `?` in null-model branch). `MATERIALIZED` CTEs (`profile_vec`, `target_job`) with `CASE WHEN vector_dims(je.vec) = vector_dims(pv.vec)`, `vector_norm > 0`, finite self-cosine `(vec <=> vec)`, and finite outer `raw_distance` guard. Strict `requireOnlyQueryParams(request, Set.of())` and 36-char canonical UUID parsing returning `400 INVALID_REQUEST` with zero value/param reflection. |
| 3 | LLM / Pipeline Security | **PASS** | `0` external AI calls (`USD 0.00`); exact 4-key `Explanation` wire contract (`jobId`, `scoringVersion: "match-v1"`, `components`, `gaps`) matching `API-CONTRACT.md:166, 358-412`; exact mathematical parity with `GET /recommendations/jobs`; `SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN` distinction with taxonomy isolation (`demo-1` vs `mvp-1`), zero unknown-to-zero substitution, and grounded non-fabricated `learningDirection` only on `CONFIRMED_MISSING`. |
| 4 | Concurrency & Data Integrity | **PASS** | Single read-only `ISOLATION_REPEATABLE_READ` snapshot with zero external I/O inside transaction; zero join fan-out guaranteed by schema PK/unique constraints (`search_job`, `search_profile`, `embedding` PK, `profile_vec LIMIT 1`); `LEFT JOIN search_document` predicates in `ON` degrade missing/stale job projections cleanly to `semantic: UNAVAILABLE`. `V1`–`V8`, 6 frozen docs, and 4 archives untouched. |
| 5 | Budget & Fail-Closed Guards | **PASS** | `application.yml` untouched (`mock`, `paidDispatch=false`, `USD 20.00` cap, empty key). Contract-aligned `503 TEMPORARILY_UNAVAILABLE` (`Retry-After: 5`) enforced on DB/tx outages in both `IdentitySecurity` and `JobRecommendationService` per `API-CONTRACT.md:114`. |
| 6 | Frontend Security & Accessibility | **PASS** | `frontend/` byte-identical to accepted baseline `b1370928d603d3ebb113db11688364256762cb67`. |
| 7 | NFR-08 Telemetry & Secret Hygiene | **PASS** | Zero raw loggers, stack traces, SQL/param reflection, or PII leakage; `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `0` CI warnings. |
| 8 | Code Quality & Test Integrity | **PASS** | Acyclic 7-module DAG (`discovery -> {identity, shared}`, `aiusage -> {shared}`, `shared -> {}`); 100% ASCII typed `TG-035/verify.py`; `0` weakened assertions; complete unit (`506/506`) and live PostgreSQL 18/`pgvector` IT (`116/116`) coverage including mathematical parity, fact deletion, private candidate, adversarial vectors, admin suppression, A1 matrix, and `503`. |

### Findings

None (`0` CRITICAL, `0` HIGH, `0` MEDIUM, `0` LOW). Two minor non-blocking wording notes in `TASK-BRIEF.md` (`'v2'` string literal and visible-job-outside-recommendations coverage) were aligned in documentation without touching any reviewed non-Markdown source file.

### Final Verdict

**`REVIEW_PASS`** — Approved for delegated technical acceptance (`35/58`, Phase 5 `6/7`, `M5.2` `2/3`) and local commit on `feature/TG-035-explainable-score`.

# TG-034 Task Brief — Matching Engine (`GET /api/v1/recommendations/jobs`)

- **Task ID:** `TG-034` (Phase 5 `5/7`, Milestone `M5.2` `1/3` — opens `M5.2 Matching`)
- **Version:** `v1.0.0` | **Date:** `2026-12-17`
- **Branch / Parent:** `feature/TG-034-matching-engine` from `TG-033 v0.1.0 ACCEPTED` commit `d378bd52094a5f1f6f1de468670d121ce511cc8d`
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`) + PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (`USD 0.00 / USD 20.00` ceiling, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`).
- **Governing Specifications:**
  - [SRS](../../../requirements/SRS.md), [Business Rules](../../../requirements/BUSINESS-RULES.md) (`TG3-BR-11`), [Use Cases](../../../requirements/USE-CASES.md) (`UC-11`), [Acceptance Scenarios](../../../requirements/ACCEPTANCE-SCENARIOS.md) (`FR-14`, `AC-14a`, `AC-14b`)
  - [API Contract](../../../api/API-CONTRACT.md) (L113, L166, L355–L412), [AI Pipeline Design](../../../architecture/AI-PIPELINE-DESIGN.md) (L373), [ADRs](../../../architecture/ADRS.md) (`ADR-010`)
  - [Enterprise InfoSec Coding Standard (`SEC-STD-001`)](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)

---

## 1. Objective

Implement the deterministic, evidence-backed candidate-facing **Matching Engine** (`scoringVersion = "match-v1"`) and expose **`GET /api/v1/recommendations/jobs`** (`Guard.Self`, already registered in `RoutePolicy.java`) returning `200 Page<Recommendation>` with candidate-facing advisory fit components (`skill` 45 / `semantic` 30 / `experience` 20 / `other` 5), strict `AVAILABLE`/`UNKNOWN`/`UNAVAILABLE` semantics (zero arbitrary unknown-to-zero substitution), HMAC keyset pagination, and zero external AI calls (`USD 0.00`).

---

## 2. Hard Invariants & Out-of-Scope Boundaries

1. **Zero New Migrations & Zero Frozen Mutations:** Flyway `V1`–`V8`, all `6/6` frozen Phase 1 docs, all `4/4` Phase 1 archives, `RoutePolicy.java`, and `frontend/` MUST remain byte-identical to `d378bd52094a5f1f6f1de468670d121ce511cc8d`.
2. **Acyclic 7-Module DAG:** `discovery` depends ONLY on `identity` and `shared`; `aiusage` depends ONLY on `shared`; `shared` has `0` business-module dependencies.
3. **Zero External AI Calls & Zero Automated Hiring Decisions:** Recommendations read committed `profile`, `profile_fact`, eligible published `job`, `search_document`, and materialized `embedding` rows inside a single read-only `REPEATABLE_READ` snapshot (`0` `EmbeddingProviderPort` calls, `0` writes to applications or recruitment stages).
4. **Out of Scope:** Detailed explanation & skill-gap route `GET /api/v1/recommendations/jobs/{jobId}/explanation` (`TG-035`), frontend UI `C5`/`C6` & Live MVP Demo #4 (`TG-036`), and held-out weight calibration (`TG-042`).

---

## 3. Functional & Security Contracts

1. **Evidence-Backed Fit Components (`MatchingEngine`, `scoringVersion = "match-v1"`):**
   - Hypothesis weights (`TG-007` L373, `ADR-010`): `skill = 45`, `semantic = 30`, `experience = 20`, `other = 5` (explicitly labeled as uncalibrated hypothesis weights, never hiring probability).
   - **`skill` (45):** Deduplicates job requirements by `(canonicalSkillId, taxonomyVersion)`. Matches against candidate's own `profile_fact` (`fact_type = 'SKILL'`) on the **exact** `(canonical_skill_id, taxonomy_version)` pair. Partitions into `SUPPORTED`, `CONFIRMED_MISSING`, and `UNKNOWN`. Assessed count = `SUPPORTED + CONFIRMED_MISSING` (excluding `UNKNOWN`!). If `assessed == 0` (or job has no structured requirements): `UNKNOWN`, `score = null`. Otherwise: `AVAILABLE`, `score = supported / assessed` (`BigDecimal` scale `6`, `HALF_UP`, `[0, 1]`), grounded redacted evidence list.
   - **`semantic` (30):** Uses materialized compatible `pgvector` embeddings for BOTH the candidate's live `profile` `search_document` and the eligible `job` `search_document` in the active model space (`model_version`, `dimensions`, `content_hash`, `projection_version = 'v2'`, `source_revision`, `vector_dims`, `vector_norm > 0`, finite self-cosine `(vec <=> vec)` and `CASE WHEN vector_dims(je.vec) = vector_dims(pv.vec)` guard). If either vector is missing/private/incompatible/stale: `UNAVAILABLE`, `score = null`, `reason = "Compatible vector unavailable."`. Otherwise: `AVAILABLE`, `score = clamp(1 - cosine_distance, 0, 1)` (scale `6`, `HALF_UP`).
   - **`experience` (20):** If `profile.experience_band == null`: `UNKNOWN`, `score = null`, `reason = "Experience evidence absent."`. Otherwise ordinal distance between `ENTRY(0)/MID(1)/SENIOR(2)`: exact `1.000000`, adjacent `0.500000`, two bands apart `0.000000`.
   - **`other` (5):** Compares contact-redacted `profile.location` vs `job.location`. If `profile.location` (or `job.location`) is blank/null: `UNKNOWN`, `score = null`, `reason = "No other evidence."`. Exact/substring alignment `1.000000`, remote partial alignment `0.500000`, otherwise `0.000000`.
   - **Aggregate `fit: Component` (Zero Unknown-to-Zero Substitution):** Sums `w_i * score_i` and `W_avail = sum(w_i)` strictly over `AVAILABLE` components only. If `W_avail == 0`: `status = UNKNOWN`, `score = null`. If `W_avail > 0`: `status = AVAILABLE`, `score = sum(w_i * score_i) / W_avail` (scale `6`, `HALF_UP`), reason explicitly noting available coverage and non-probabilistic advisory status.
2. **Endpoint & Pagination (`GET /api/v1/recommendations/jobs`):**
   - `Guard.Self`, single `Cache-Control: no-store`, A1 order `401 -> 403 -> 409 INVALID_STATE (missing live profile) -> 422 INVALID_VALUE (strict PageArgs allowlist: limit, cursor) -> 400 INVALID_CURSOR`.
   - Evaluates up to `app.search.recommendation-pool-size` (`SearchProperties`, default `200`, validated `[1, 1000]`) live eligible published jobs (enabled company, `PUBLISHED`, `cleared_content_revision = content_revision`, `v2` `search_document` with matching `source_revision`).
   - Deterministic order: `AVAILABLE` before `UNKNOWN/UNAVAILABLE`, then `fit.score DESC`, then `availableWeight DESC`, then unsigned canonical `jobId ASC`.
   - HMAC keyset cursor (`RecommendationCursor`, `version = "match-v1"`, `sort = "fit:desc,weight:desc,id:asc"`) binds `CANDIDATE:<accountId>`, route, `profileId`, `profileRevision`, `activeModelSpace`, and `recommendationPoolSize`.
   - DB outage returns redacted retryable `503 SEARCH_UNAVAILABLE` (`Retry-After: 5`).
3. **Governance Verifier (`docs/coordination/tasks/TG-034/verify.py`):**
   - 100% ASCII, typed, functions `< 30` lines, chains `TG-033/verify.py`, checks `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives vs `d378bd52094a5f1f6f1de468670d121ce511cc8d`, enforces 7-module DAG, checks `TG-034` artifacts and default `recommendation-pool-size: 200` in `application.yml`.

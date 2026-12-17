# Task Brief — TG-035: Explainable Score (`GET /api/v1/recommendations/jobs/{jobId}/explanation`)

- **Task ID:** `TG-035` (`M5.2 Matching`, Phase 5 — `6/7`, overall `35/58` upon acceptance)
- **Version:** `v1.0.0` (`2026-12-17`)
- **Branch / Parent:** `feature/TG-035-explainable-score` from `TG-034 v0.2.0 ACCEPTED` commit `b1370928d603d3ebb113db11688364256762cb67`
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation during Codex weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget Guardrail:** Incremental spend `USD 0.00`; cumulative spend `USD 0.00 / USD 20.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). Zero external AI calls.

---

## 1. Objective & Frozen Specification Traceability

Deliver the candidate-facing explainable fit breakdown and skill gap analysis endpoint **`GET /api/v1/recommendations/jobs/{jobId}/explanation`**, reusing the accepted `TG-034` `MatchingEngine` (`match-v1`, hypothesis weights `45/30/20/5`) so candidates can inspect component-level evidence, explicit `UNKNOWN`/`UNAVAILABLE` limitations, and grounded skill gap directions for any visible published job without automated hiring decisions or fabricated credentials.

- **Frozen Contracts:**
  - [API-CONTRACT.md](../../../api/API-CONTRACT.md) L114 (`GET /recommendations/jobs/{jobId}/explanation`, `Guard.Self`, Input `—`, `200 Explanation`, Additional error codes `INVALID_STATE`), L166 (`Explanation`, `Component`, `Gap` schemas), L355–L412 (synthetic wire example).
  - [BUSINESS-RULES.md](../../../requirements/BUSINESS-RULES.md) (`TG3-BR-11`) & [USE-CASES.md](../../../requirements/USE-CASES.md) (`UC-11`) & [ACCEPTANCE-SCENARIOS.md](../../../requirements/ACCEPTANCE-SCENARIOS.md) (`AC-14a`, `AC-14b`, `AC-15a`, `AC-15b`).
  - [AI-PIPELINE-DESIGN.md](../../../architecture/AI-PIPELINE-DESIGN.md) L373 & [ADRS.md](../../../architecture/ADRS.md) (`ADR-010`).

---

## 2. Scope & Invariants

### Allowed Modifications (`backend/` + `docs/coordination/tasks/TG-035/`)
1. **`MatchingModels.java`**: Add `Explanation(UUID jobId, String scoringVersion, Components components, List<SkillGap> gaps)` matching `API-CONTRACT.md:166, 358-412` (exact 4 top-level keys, defensive `List.copyOf` on `gaps`).
2. **`JdbcMatchingRepository.java`**: Add `findEligibleJobCandidateById(CandidateEvidence candidate, UUID jobId, Model activeModel)` querying a single visible published job (`j.id = ? AND c.enabled AND j.state = 'PUBLISHED' AND j.cleared_content_revision = j.content_revision`) regardless of `recommendationPoolSize`, `LEFT JOIN`ing fresh `'v2'` `search_document` (`sd.source_revision = j.content_revision AND sd.projection_version = 'v2'`) and compatible `embedding` with `MATERIALIZED` CTEs, `CASE WHEN vector_dims(je.vec) = vector_dims(pv.vec)`, `vector_norm > 0`, and finite self-cosine `(vec <=> vec)` guards so stale/missing/incompatible vectors degrade `semantic` cleanly to `UNAVAILABLE`.
3. **`JobRecommendationService.java`**: Add `explainJob(AuthenticatedPrincipal principal, UUID jobId)` executing in one read-only `ISOLATION_REPEATABLE_READ` snapshot:
   - Rechecks live session (`sessions.requireLive(principal)`), loads live candidate profile & `SKILL` facts (`409 INVALID_STATE` if absent/revoked), loads target visible job (`404 NOT_FOUND` if missing/draft/closed/suppressed/disabled-company), evaluates via `MatchingEngine.evaluate(candidate, jobCandidate, activeModelSpace)`, and returns `Explanation(jobId, "match-v1", evaluation.components(), evaluation.gaps())`.
   - Zero external AI calls (`0` calls to `EmbeddingProviderPort` or `AiModelRouterPort`).
   - DB/transaction outages fail closed as `503 TEMPORARILY_UNAVAILABLE` (`Retry-After: 5`) per `API-CONTRACT.md:114` (via `GlobalExceptionHandler.unavailable` and `transactions.getIfAvailable() == null` guard).
4. **`DiscoveryController.java`**: Add `@GetMapping("/recommendations/jobs/{jobId}/explanation")`:
   - Enforces `requireOnlyQueryParams(request, Set.of())` (`400 INVALID_REQUEST`, zero raw parameter reflection).
   - Validates canonical 36-character UUID path parameter (`400 INVALID_REQUEST` on malformed or short non-canonical UUID strings, zero value reflection).
   - Emits single `Cache-Control: no-store` header.
5. **Tests & Verifier**:
   - Unit tests in `JobRecommendationServiceTest.java` and `IdentityWebTest.java` (covering A1 order `401 -> 403 -> 409 -> 400 -> 404`, filter DB outage -> `503 TEMPORARILY_UNAVAILABLE` with `Retry-After: 5` and single `Cache-Control: no-store`, unknown query param non-reflection, malformed/non-canonical UUID rejection, missing `PlatformTransactionManager` -> `503 TEMPORARILY_UNAVAILABLE`, `activeModel == null`, and exact wire fields).
   - Live PostgreSQL 18 + `pgvector` integration tests in `ExplainableScorePostgresIT.java` (`@Tag("postgres-it")`, `@DirtiesContext(classMode = AFTER_CLASS)`) covering full 4-component breakdown & mathematical parity with `GET /recommendations/jobs`, `SUPPORTED` / `CONFIRMED_MISSING` / `UNKNOWN` gap semantics & taxonomy separation, live fact deletion reverting to `UNKNOWN`, private (non-opted-in) candidate explanation, visible job absent from `/recommendations/jobs` (no `recommendationPoolSize` limit), stale/mixed-dim/underflow/overflow `pgvector` degradation, uniform `404` across `DRAFT`/`CLOSED`/suppressed/disabled-company/missing jobs, and A1 error matrix.
   - `docs/coordination/tasks/TG-035/verify.py` (100% ASCII, typed, chaining `TG-034/verify.py` and asserting `V1`–`V8`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`, `frontend/`, 6 frozen Phase 1 docs, 4 archives, acyclic 7-module DAG, and `TG-035` artifacts).

### Strictly Out of Scope / Immutable Baselines (`0` Changes)
- Flyway `V1`–`V8`, `RoutePolicy.java` (`Guard.Self` already registered at L43), `IdentitySecurity.java`, `application.yml`, `frontend/` (reserved for `TG-036`), 6 frozen Phase 1 documents, and 4 Phase 1 archive files.
- No remote push, no merge to `main`, no paid AI dispatch (`USD 0.00`).

---

## 3. Acceptance Criteria

1. `GET /api/v1/recommendations/jobs/{jobId}/explanation` returns exact `API-CONTRACT.md:166, 358-412` `Explanation` JSON with `scoringVersion = "match-v1"`, 4 explicit components (`skill`, `semantic`, `experience`, `other`), and `gaps[]` distinguishing `SUPPORTED`, `CONFIRMED_MISSING` (grounded non-fabricated `learningDirection`), and `UNKNOWN` (`learningDirection = null`).
2. Mathematical parity: recomputing the weighted mean (`45/30/20/5`) over `AVAILABLE` components from `/explanation` equals `Recommendation.fit.score` from `/recommendations/jobs` on the same snapshot.
3. Missing/unknown evidence never collapses to `0`; incompatible/missing/stale/mixed-dim/underflow/overflow vectors degrade `semantic` cleanly to `UNAVAILABLE` (`score: null`) with zero SQL errors.
4. Strict A1 authorization ordering (`401 -> 403 -> 409 INVALID_STATE -> 400 INVALID_REQUEST -> 404 NOT_FOUND`), `503 TEMPORARILY_UNAVAILABLE` (`Retry-After: 5`) on DB outages, single `Cache-Control: no-store`, and zero external AI calls (`USD 0.00`).
5. All automated gates pass (`mvn test`, live PostgreSQL 18/`pgvector` `postgres-it`, frontend `format:check`/`lint`/`typecheck`/Vitest/`build`, `TG-035/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, Compose config, Trivy `0` HIGH/CRITICAL, Gitleaks `0` leaks, `0` CI warnings, NFR-08 PASS) and isolated read-only `research` subagent issues **`REVIEW_PASS`** (`0` open findings, **`8/8` `SEC-STD-001` PASS**).

# TG-035 v0.1.0 implementation report

- **Submission:** `feature/TG-035-explainable-score` at parent `b1370928d603d3ebb113db11688364256762cb67`. [Task brief v1.0.0](TASK-BRIEF.md) · [Independent review](REVIEW-REPORT.md) · [Interview notes](INTERVIEW-NOTES.md)
- **Authority & Operating Mode:** Implemented under standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget and progress:** Incremental and cumulative spend are `USD 0.00` under the `USD 20.00` lifetime cap (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). **ACCEPTED** after isolated Round 1 `SEC-STD-001` `REVIEW_PASS` (`11c94f07`, `0` open findings, `8/8` `SEC-STD-001` PASS). Accepted roadmap progress advances to **35/58**, Phase 5 **6/7**, and `M5.2` **2/3**.

## Implementation

| Area | Design and behavior |
| --- | --- |
| Wire model (`MatchingModels.java`) | Added `Explanation(UUID jobId, String scoringVersion, Components components, List<SkillGap> gaps)` matching the exact four top-level keys of `API-CONTRACT.md:166, 358-412` (`gaps` defensively copied via `List.copyOf`). |
| Direct single-job `pgvector` read path (`JdbcMatchingRepository.java`) | Added `findEligibleJobCandidateById(CandidateEvidence candidate, UUID jobId, Model activeModel)` querying the specific visible published job (`j.id = ? AND c.enabled AND j.state = 'PUBLISHED' AND j.cleared_content_revision = j.content_revision`) regardless of `recommendationPoolSize`. Uses `LEFT JOIN search_document sd ON sd.job_id = j.id AND sd.source_revision = j.content_revision AND sd.projection_version = 'v2'` and `MATERIALIZED` CTEs (`profile_vec`, `target_job`) with `CASE WHEN vector_dims(je.vec) = vector_dims(pv.vec)`, `vector_norm > 0`, and finite self-cosine `(vec <=> vec)` guards so missing/stale/mixed-dimension/underflow/overflow vectors degrade `semantic` cleanly to `UNAVAILABLE` without SQL errors. |
| Service & contract-aligned `503` handling (`JobRecommendationService.java`) | Added `explainJob(AuthenticatedPrincipal principal, UUID jobId)` executing in one read-only `REPEATABLE_READ` snapshot with zero external AI calls (`USD 0.00`). Enforces live session check, live owned profile (`409 INVALID_STATE`), null `jobId` guard (`400 INVALID_REQUEST`), visible job lookup (`404 NOT_FOUND`), and `MatchingEngine.evaluate(...)` parity (`scoringVersion = "match-v1"`). Maps missing `PlatformTransactionManager` and `DataAccessException | TransactionException` to `503 TEMPORARILY_UNAVAILABLE` (`Retry-After: 5`) per `API-CONTRACT.md:114`. |
| HTTP route & strict input validation (`DiscoveryController.java`) | Added `GET /api/v1/recommendations/jobs/{jobId}/explanation` under existing `RoutePolicy.java:43` `Guard.Self` with single `Cache-Control: no-store`. Rejects any unexpected query parameter via `requireOnlyQueryParams(request, Set.of())` and validates canonical 36-character UUID path parameters via `parseCanonicalPathUuid`, returning `400 INVALID_REQUEST` with zero value/parameter reflection. |
| Unchanged boundaries | `V1`–`V8`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`, `frontend/`, 6 frozen Phase 1 docs, and 4 Phase 1 archives are byte-identical to `b137092`. Acyclic 7-module DAG (`discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`) is preserved. |

## Verification (`TG-035 v0.1.0` — Live Gate Run `2026-12-17`)

| Gate | Observed result |
| --- | --- |
| Formatter and frontend | `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, and `npm.cmd run build` passed. Vitest passed **69/69** tests in 15 files. |
| Maven unit | `mvn.cmd -o -B test` on Java 21 passed **506/506** (`0` failures/errors/skips, including new `JobRecommendationServiceTest` explanation & outage tests and `IdentityWebTest` filter `503 TEMPORARILY_UNAVAILABLE` verification). NFR-08 probe verified correlated request logs (`correlationId=<uuid>`) and `0` sensitive matches. CI warning regex matched `0` lines. |
| Live PostgreSQL 18 + `pgvector` IT | `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` on `V1`–`V8` passed **116/116** (`0` failures/errors/skips, including `ExplainableScorePostgresIT` `3/3` with `@DirtiesContext(AFTER_CLASS)` verifying mathematical parity with `/recommendations/jobs`, `SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN` + taxonomy separation + fact deletion, private candidate, missing projection, adversarial vectors, admin suppression, A1 matrix, and `503 TEMPORARILY_UNAVAILABLE`). NFR-08 probe matched `0` sensitive strings; CI warning regex matched `0` lines. |
| Governance | `TG-035/verify.py`, `verify_cr002.py`, and the CI dynamic latest-task verifier (`TG-035/verify.py`) all passed, confirming `V1`–`V8`, 6 frozen Phase 1 documents, 4 Phase 1 archives, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`, `frontend/`, and acyclic 7-module DAG. |
| Scheduler and Compose | `python -I -B scripts/automation/test_scheduler.py` and `docker compose --env-file .env.docker.example config --quiet` passed. |
| Security scans | Gitleaks CI-parity scan (`517` files, `4.53 MB`) found **0 leaks**. Trivy config scans of `backend/Dockerfile` and `frontend/Dockerfile` found **0 HIGH/CRITICAL** findings. |

## Source fingerprint (`TG-035 v0.1.0`)

- **Canonical `raw_digest` SHA-256** (`utf8(path) + \0 + sha256(bytes)` across **8** sorted non-Markdown files vs `b1370928d603d3ebb113db11688364256762cb67`):
  `34e0f9d426705f38b6c7fd0b0bd35b778d79c31be95a6ef00f85b83b02ad68d3`
- **Included non-Markdown files (`8`):**
  1. `backend/src/main/java/com/talentgraph/ai/discovery/DiscoveryController.java`
  2. `backend/src/main/java/com/talentgraph/ai/discovery/JdbcMatchingRepository.java`
  3. `backend/src/main/java/com/talentgraph/ai/discovery/JobRecommendationService.java`
  4. `backend/src/main/java/com/talentgraph/ai/discovery/MatchingModels.java`
  5. `backend/src/test/java/com/talentgraph/ai/ExplainableScorePostgresIT.java`
  6. `backend/src/test/java/com/talentgraph/ai/discovery/JobRecommendationServiceTest.java`
  7. `backend/src/test/java/com/talentgraph/ai/identity/IdentityWebTest.java`
  8. `docs/coordination/tasks/TG-035/verify.py`

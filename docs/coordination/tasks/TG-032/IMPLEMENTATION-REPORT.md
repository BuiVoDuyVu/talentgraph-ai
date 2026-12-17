# TG-032 v0.2.0 implementation report

- **Submission:** `feature/TG-032-semantic-search` at parent `3f921ed6cee305aee861ec81e6416990e5998db0`. [Task brief v1.0.0](TASK-BRIEF.md) · [Independent review](REVIEW-REPORT.md)
- **Authority & Operating Mode:** The Product Owner approved the search plan, cursor transition rules, and narrow live-session port under standing roadmap authority and `SEC-STD-001`. Codex completed v0.1.0 implementation and the `@DirtiesContext` Hikari pool fix before hitting its weekly usage limit; Antigravity assumed temporary execution under PO's standing **Option 2** delegation (no paid API key switch) to run the live verification suite, remediate all four Round 1 findings (`v0.2.0`), and submit for isolated Round 2 independent `SEC-STD-001` audit (`1351a547-1d12-4f2e-af01-3acee3fed946`). [Security standard](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)
- **Budget and progress:** Incremental and cumulative spend are `USD 0.00` under the `USD 20.00` lifetime cap (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). Following isolated Round 2 `REVIEW_PASS` (`4/4` Round 1 findings `CLOSED`, `8/8` `SEC-STD-001` PASS, `0` open findings) on exact 17-file `raw_digest` `bd874c2f97b35414eee94b660ecf1fca3903ad21b781495f27ac49eaa5e07904`, delegated technical acceptance is recorded as **`ACCEPTED`** (`32/58`, Phase 5 `3/7`, `M5.1` `3/4`).

## Implementation

| Area | Design and behavior |
| --- | --- |
| Admission and privacy | The existing route guards and a short read-only snapshot check live session, role scope, and filters. `SearchCursor` authenticates the requested continuation before dispatch. The mock provider receives only the contact-redacted query and a fresh opaque `<uuid>:1` operation key. Query embedding runs outside a SQL transaction and uses the `TG-031` codec. Each request is evaluated independently (no cross-request query cache). |
| Semantic retrieval | A fresh `REPEATABLE_READ` snapshot rechecks the caller's session and live scope, then reads the shared eligible, filtered `v2` corpus. The SQL restricts vectors by model, dimensions, content hash, positive double norm, and finite `pgvector` float32 self-cosine (`(e.vec <=> e.vec) > '-Infinity'::float8 AND (e.vec <=> e.vec) < 'Infinity'::float8`), excluding float32 underflow (`[1e-23, 0]`, `[0, 1e-23]`) and overflow (`[1e20, 0]`) rows before ranking. An explicit `CASE WHEN vector_dims(e.vec) = vector_dims(q.vec)` guard inside `WITH compatible AS MATERIALIZED` protects `<=>`. The ranked query enforces finite bounds `raw_distance > '-Infinity'::float8 AND raw_distance < 'Infinity'::float8` before clamping distance to `[0, 2]` and rounding to six decimal places. It orders by distance then UUID and fetches the payload for the selected page. An omitted query uses UUID order over compatible embeddings with zero provider calls. |
| Cursor integrity | The semantic HMAC binds route, subject, filters, model space, dimensions, sort, and ranking version. Keyword cursors retain the existing format. Semantic and fallback cursors retain their own ordering even when the request omits the query. An authenticated fallback cursor continues during an outage. Upon semantic recovery, `KeywordSearchService.semanticPage` executes a lightweight `LIMIT 1` probe (`probeJobs`/`probeProfiles`) without full-row hydration, JSON `requirements` parsing, or cursor signing, and immediately rejects `cursor.fallback() != null` with `400 INVALID_CURSOR`. `KeysetCursor` enforces `allMatch` over effective profiles (`local`, `test`, `postgres-it`) and rejects `CHANGE_ME_LOCAL_*` placeholders. |
| Degradation | A healthy semantic result returns `SEMANTIC_ONLY`, including an empty compatible corpus. An unavailable semantic path runs the authorized keyword fallback in a fresh snapshot. A dual outage returns a fixed retryable `503 SEARCH_UNAVAILABLE` (`Retry-After: 5`). `HYBRID` continues to use keyword fallback until `TG-033`. Public job browse (`GET /api/v1/jobs`) remains strictly keyword-only. |

## Round 1 Finding Dispositions (`v0.1.0 -> v0.2.0`)

| Finding ID | Severity | Status | Concrete Remediation (`file:line`) |
| --- | --- | --- | --- |
| `TG32-R1-M1` | MEDIUM | Fixed | Recorded full passing `v0.2.0` live PostgreSQL 18/`pgvector` IT results (`102/102`), refreshed 17-file non-Markdown `raw_digest` SHA-256 fingerprint below, created [REVIEW-REPORT.md](REVIEW-REPORT.md), and updated [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md). |
| `TG32-R1-L1` | LOW | Fixed | Added lightweight `LIMIT 1` ID-free `probeJobs`/`probeProfiles` in `JdbcSemanticSearchRepository.java:62-75,141-144` and invoked `target.semanticProbe().probe(...)` in `KeywordSearchService.java:185-188` before throwing `SearchCursor.invalid()` on `cursor.fallback() != null`, eliminating full fetch, `requirements` JSON parsing, `ProfileProjectionReader` hydration, and HMAC cursor signing. Verified in `SemanticSearchServiceTest.fallbackCursorRejectionOnSemanticRecoverySkipsFullFetchHydrationAndCursorSigning`. |
| `TG32-R1-L2` | LOW | Fixed | Tightened `RANKED_HITS` to finite bounds `raw_distance > '-Infinity'::float8 AND raw_distance < 'Infinity'::float8` (`JdbcSemanticSearchRepository.java:108`) AND added `(e.vec <=> e.vec) > '-Infinity'::float8 AND (e.vec <=> e.vec) < 'Infinity'::float8` to `COMPATIBILITY` (`:102`) after live PostgreSQL 18 testing proved `pgvector` internally clamps `dot > 0` float32 underflow (`[1e-23, 0]`) to `0.0` and float32 overflow (`[1e20, 0]`) to `1.0` while `(e.vec <=> e.vec)` evaluates to `NaN` for all three. Added live PG 18 exclusion vectors (`[1e-23, 0]`, `[0, 1e-23]`, `[1e20, 0]`) in `SemanticSearchPostgresIT.excludesIncompatibleAndStaleRowsBeforeRanking`. |
| `TG32-R1-L3` | LOW | Fixed | Added `KeysetCursorProfilesTest.deniesMissingKeyForSpringDefaultAndEmptyProfiles`, `SemanticSearchServiceTest.querylessSemanticCursorRejectsFallbackAndModelChanges` (plus `TG32-R1-L1` probe/skip test), `ids(semanticOnly, "jobId").containsExactly(TOP, A, B, LAST)` during keyword outage, and `401`/`403` preflight assertions on `/companies/{id}/search/profiles?mode=SEMANTIC_ONLY` in `SemanticSearchPostgresIT`. |

## Verification (`TG-032 v0.2.0` — Live Gate Run `2026-12-17`)

| Gate | Observed result |
| --- | --- |
| Formatter and frontend | `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, and `npm.cmd run build` passed. Vitest passed **69/69** tests in 15 files. |
| Maven unit | `mvn.cmd -o -B test` on Java 21 passed **452/452** (`0` failures/errors/skips). NFR-08 probe verified correlated request logs (`correlationId=<uuid>`) and `0` sensitive matches. CI warning regex matched `0` lines. |
| Live PostgreSQL 18 + `pgvector` IT | `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` on `V1`–`V8` passed **102/102** (`0` failures/errors/skips, including `SemanticSearchPostgresIT` `13/13` with `@DirtiesContext(AFTER_CLASS)` and `Stage1ParsingAndDuplicateIT` `1/1`). NFR-08 probe matched `0` sensitive strings; CI warning regex matched `0` lines. |
| Governance | `TG-032/verify.py`, `verify_cr002.py`, and the CI dynamic latest-task verifier (`TG-032/verify.py`) all passed, confirming `V1`–`V8`, 6 frozen Phase 1 documents, 4 Phase 1 archive artifacts, `RoutePolicy.java`, `frontend/`, acyclic 7-module DAG, and keyword-only `CompanyAndJobService.java`. |
| Scheduler and Compose | `python -I -B scripts/automation/test_scheduler.py` and `docker compose --env-file .env.docker.example config --quiet` passed. |
| Security scans | Gitleaks CI-parity scan (`489` files, `4.23 MB`) found **0 leaks**. Trivy config scans of `backend/Dockerfile` and `frontend/Dockerfile` found **0 HIGH/CRITICAL** findings. |

## Source fingerprint (`TG-032 v0.2.0`)

- **Canonical `raw_digest` SHA-256** (`utf8(path) + \0 + sha256(bytes)` across **17** sorted non-Markdown files vs `3f921ed6cee305aee861ec81e6416990e5998db0`):
  `bd874c2f97b35414eee94b660ecf1fca3903ad21b781495f27ac49eaa5e07904`
- **Included non-Markdown files (`17`):**
  1. `backend/src/main/java/com/talentgraph/ai/discovery/JdbcKeywordSearchRepository.java`
  2. `backend/src/main/java/com/talentgraph/ai/discovery/JdbcSearchCorpus.java`
  3. `backend/src/main/java/com/talentgraph/ai/discovery/JdbcSemanticSearchRepository.java`
  4. `backend/src/main/java/com/talentgraph/ai/discovery/KeywordSearchResponse.java`
  5. `backend/src/main/java/com/talentgraph/ai/discovery/KeywordSearchService.java`
  6. `backend/src/main/java/com/talentgraph/ai/discovery/SearchCursor.java`
  7. `backend/src/main/java/com/talentgraph/ai/discovery/SemanticQueryEmbedding.java`
  8. `backend/src/main/java/com/talentgraph/ai/identity/IdentityService.java`
  9. `backend/src/main/java/com/talentgraph/ai/identity/LiveSessionReader.java`
  10. `backend/src/main/java/com/talentgraph/ai/shared/api/KeysetCursor.java`
  11. `backend/src/test/java/com/talentgraph/ai/KeywordSearchPostgresIT.java`
  12. `backend/src/test/java/com/talentgraph/ai/ProfilesAndAdminIT.java`
  13. `backend/src/test/java/com/talentgraph/ai/SemanticSearchPostgresIT.java`
  14. `backend/src/test/java/com/talentgraph/ai/discovery/KeywordSearchServiceTest.java`
  15. `backend/src/test/java/com/talentgraph/ai/discovery/SemanticSearchServiceTest.java`
  16. `backend/src/test/java/com/talentgraph/ai/shared/api/KeysetCursorProfilesTest.java`
  17. `docs/coordination/tasks/TG-032/verify.py`

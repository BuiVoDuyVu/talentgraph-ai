# TG-030 — Keyword Search Baseline, Synchronous Eligible Projections & Deterministic Corpus

- **Task ID:** `TG-030` (Milestone `M5.1` — Search Engine, **Phase 5 `1/7`**)
- **Brief Version:** `v1.0.0` (`2026-12-13`)
- **Author:** Antigravity (Technical Lead, Solution Architect & Independent Reviewer)
- **Execution Lead:** Codex (Senior Software Engineer — Discovery FTS Backend, Synchronous Profile/Job Projection Sync, Deterministic Fixtures, Unit & Live PostgreSQL 18 ITs, `TG-030/verify.py`, Official Records & Git) with Antigravity Independent `SEC-STD-001` Adversarial Review
- **Authority:** Standing Product Owner Roadmap Authority (`Full Autonomous Development — Final Acceptance Only`) + `CR-002` (`V2.1.0`, `e8c54f9`) + [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) + `AGENTS.md`
- **Predecessor:** `TG-029 v0.2.0 ACCEPTED` at `c49fda044e6d915d58dd8ac9db04eb59f46794a8` (`29/58` accepted roadmap tasks; Phase 4 `7/7 COMPLETE`, `M4.2` COMPLETE, Live Demo #3 DONE; `V1`–`V8` applied; `USD 20.00` ceiling active)
- **Branch:** `feature/TG-030-keyword-search-baseline` (branched from `c49fda0`)
- **Budget Ceiling:** `USD 0.00` incremental external spend (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, zero live external API calls).

---

## 1. Objective

Deliver the **PostgreSQL Full-Text Search (FTS) Keyword Baseline** (`FR-12`, `FR-16`, `FR-20`, `AC-12a`, `AC-12b`, `AC-20a`, `AC-20b`, `TG-004`, `TG-005`, `TG-006`, `TG-007`, `ADR-010`, `SEC-STD-001`) opening **Phase 5 (`M5.1 Search Engine`)**:

1. Complete synchronous, privacy-filtered **`search_document` FTS projection maintenance** for **eligible verified synthetic opted-in candidate profiles** (alongside existing job projections) inside owning `Profiles` and `Recruitment` transactions, preparing `TG-007` canonical `authorized_text` + `content_hash` cleanly for `TG-031` embeddings.
2. Expose authenticated **`GET /api/v1/search/jobs`** (`Guard.Self`) and **`GET /api/v1/companies/{companyId}/search/profiles`** (`Guard.Company`) backed by PostgreSQL GIN `fts_vector` (`V6` `search_job_fts` & `search_profile_fts`), enforcing identical live authorization, eligibility joins, metadata/skills filters, deterministic ranking (`fts_rank DESC, id ASC`), and HMAC-signed keyset pagination.
3. Implement transparent **`KEYWORD_ONLY`** and degraded **`KEYWORD_FALLBACK`** (`degraded = true`, `degradedReason = "SEMANTIC_UNAVAILABLE"`) responses for `HYBRID` / `SEMANTIC_ONLY` requests until `TG-031`–`TG-033` activate semantic vector retrieval, plus fail-closed `503 SEARCH_UNAVAILABLE` on keyword backend outage.
4. Provide reproducible **deterministic synthetic search fixtures** proving exact ranking order, tie-break stability, filter parity, and zero leakage of private/ineligible profiles, non-skill profile facts, `CONFIRMED_MISSING` assertions, or non-published/disabled jobs.

---

## 2. Backend Requirements & Architecture Contracts

### 2.1 Module Boundary Discipline (`TG-004` / `TG-026/verify.py`)
- **ZERO circular module dependencies!** `profiles` and `recruitment` already depend on `discovery.DiscoveryProjectionPort`. Therefore:
  - **`discovery` MUST NOT import `profiles`, `recruitment`, `resumes`, `administration`, or `aiusage`!**
  - `discovery` may import ONLY `identity` (`AuthenticatedPrincipal`) and `shared` (`ApiException`, `ContractValidation`, `KeysetCursor`, `PageResponse`, `CompanyScopeAuthorizer`, `ProfileProjectionReader`).
  - Define `discovery`'s own read DTO matching frozen `TG-006` `JobPublic` field-for-field (`jobId`, `companyId`, `title`, `description`, `requirementsText`, `requirements`, `location`, `employmentType`, `experienceBand`, `publishedAt`, `contentRevision`) instead of importing `RecruitmentModels.JobPublic`.
  - `aiusage` remains dependent ONLY on `shared`.
- **ZERO Flyway migrations required:** `V4` (`search_document`, `embedding`, `search_profile`, `search_job`) and `V6` (`search_job_fts`, `search_profile_fts` GIN indexes) already provide the full schema. **`V1`–`V8` remain untouched and byte-identical to `c49fda0`.**

### 2.2 Synchronous, Privacy-Filtered `search_document` Projections (`TG-005` L120, `TG-007` L369)
Extend `DiscoveryProjectionPort` (`com.talentgraph.ai.discovery`) while keeping `Propagation.MANDATORY` so projection updates commit atomically in the owning transaction:

1. **Canonical Serialization & Content Hash (`TG-007` L369 — ready for `TG-031`):**
   - Normalize strings deterministically (CRLF/CR → LF, tabs → spaces, strip control chars, NFC compose, collapse ASCII spaces, trim).
   - **Profile canonical JSON (`authorized_text`):** Compact UTF-8 JSON array `[headline, location, experienceBand, sortedSkillTriples]` where each triple is `[taxonomyVersion, canonicalSkillId, value]` sorted lexicographically by `(taxonomyVersion, canonicalSkillId, value)` over **STRICTLY owner-confirmed `SUPPORTED` `SKILL` facts** (`fact_type = 'SKILL' AND assertion_status = 'SUPPORTED' AND canonical_skill_id IS NOT NULL AND taxonomy_version IS NOT NULL`). Encode nulls explicitly (`null`); reject duplicate `(taxonomyVersion, canonicalSkillId)` identities.
     - **CRITICAL PRIVACY RULE (`TG-007` L369):** **NEVER** index `EXPERIENCE`, `EDUCATION`, `PROJECT`, `CERTIFICATE`, `LANGUAGE`, `CONFIRMED_MISSING` assertions, raw resumes, contacts, email/login, or extraction evidence into `search_document.authorized_text` or `fts_vector`! Keyword hits or rank shifts MUST NEVER disclose private non-skill profile facts.
   - **Profile `fts_vector`:** `to_tsvector('simple', ftsText)` built ONLY from allowlisted human-readable fields (`headline`, `location`, `experienceBand`, and supported `SKILL` `value`s).
   - **Job canonical JSON (`authorized_text`):** Compact UTF-8 JSON array `[title, description, requirementsText, sortedRequirementTriples, location, employmentType, experienceBand]` where each triple is `[taxonomyVersion, canonicalSkillId, priority]` sorted lexicographically, and `fts_vector = to_tsvector('simple', ftsText)` built from allowlisted job fields (`title`, `location`, `description`, `requirementsText`, `employmentType`, `experienceBand`).
   - **Content hash (`TG-007` L369):** `SHA-256` over UTF-8 bytes of `projectionVersion`, a single zero byte (`0x00`), and the UTF-8 canonical `authorized_text`. Delete stale `embedding` rows whenever `content_hash` changes (`WHERE document_id = ? AND content_hash <> ?`).
2. **Synchronous Ownership Wiring (Every Mutation Path):**
   - **`ProfileService.patchProfile`:** When `nextOptIn == true` (verified synthetic opted-in profile), synchronously call `discovery.upsertProfileProjection(...)` with `nextRevision`, `nextHeadline`, `nextLocation`, `nextBand`, and current `SUPPORTED` `SKILL` facts. When `nextOptIn == false`, retain `discovery.invalidateProfileProjection(current.id())`.
   - **`ProfileService.createFact`, `updateFact`, `deleteFact`:** Whenever `profile.discoveryOptIn() && profile.syntheticFixture() && profile.provenanceHash() != null`, synchronously call `discovery.upsertProfileProjection(...)` with `nextRevision` and current `SUPPORTED` `SKILL` facts so `search_document.source_revision` always equals `profile.revision` (for non-`SKILL` edits, `content_hash` and `fts_vector` remain identical while `source_revision` stays current!).
   - **`CleanupService.requestResumeDeletion` & `CleanupProcessor` (`RESUME` scope):** After deleting `EXTRACTION_ACCEPTED` facts for the revoked resume and bumping `profile.revision`, if the profile is still live (`revoked_at IS NULL`) and verified opted-in (`discovery_opt_in = TRUE && synthetic_fixture = TRUE && fixture_provenance_hash IS NOT NULL`), synchronously re-upsert `search_document` from the remaining live `SUPPORTED` `SKILL` facts (preserving `OWNER_AUTHORED` skills while immediately purging revoked CV skills and clearing any stale `embedding` rows for that document); otherwise call `discovery.invalidateProfileProjection(profileId)`. On `PROFILE` deletion, continue calling `discovery.invalidateProfileProjection(targetProfileId)`.
   - **`CompanyAndJobService.publishJob` & `RecruitmentModerationPort.toggleCompanyEnabled(true)`:** Pass full `JobRequirement` triples (`canonicalSkillId`, `taxonomyVersion`, `priority`) into `DiscoveryProjectionPort.upsertJobProjection(...)` so job `authorized_text` and `content_hash` conform to `TG-007` L369 while keeping `GET /api/v1/jobs` public browse 100% intact.
   - **Existing `ProfilesAndAdminIT` sync note:** In `ProfilesAndAdminIT.java:247-252`, `patchProfile(..., discoveryOptIn: true)` will now synchronously create the `search_document` row! Update that test strictly to assert the auto-created `search_document` row exists and attach the synthetic `embedding` row to its `id` before asserting opt-out deletes both `search_document` and `embedding` (strengthening the test; zero weakened assertions).

### 2.3 Authenticated Keyword Search Endpoints (`TG-006` L110–111, L164, L309–338)
Both routes are already registered in `RoutePolicy.java` (`:41` `/search/jobs` under `Guard.Self`, `:81` `/companies/{companyId}/search/profiles` under `Guard.Company`). Return `ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(...)` on both.

1. **`GET /api/v1/search/jobs` (`Guard.Self`):**
   - **Authorization & Guard Order (`A1`):** `401` unauthenticated → `403 ROLE_DENIED` for `RECRUITER`/`ADMIN` → verify live unrevoked candidate profile (`SELECT 1 FROM profile WHERE account_id = ? AND revoked_at IS NULL`; if absent → `409 INVALID_STATE`).
   - **Allowed Query Params (`422 INVALID_VALUE` on any unknown param):** `limit`, `cursor`, `query`, `skills`, `experienceBand`, `location`, `employmentType`, `mode`.
   - **Eligible Corpus (`REPEATABLE_READ` read-only tx):**
     `job j JOIN company c ON c.id = j.company_id JOIN search_document sd ON sd.job_id = j.id`
     WHERE `c.enabled = TRUE AND j.state = 'PUBLISHED' AND j.cleared_content_revision = j.content_revision AND sd.job_id IS NOT NULL AND sd.source_revision = j.content_revision`.
2. **`GET /api/v1/companies/{companyId}/search/profiles` (`Guard.Company`):**
   - **Authorization & Guard Order (`A1`):** `401` unauthenticated → `403 ROLE_DENIED` for `CANDIDATE`/`ADMIN` → `CompanyScopeAuthorizer.requireActiveCompanyMember(companyId, recruiter.accountId())` (`404 NOT_FOUND` on foreign, non-existent, or disabled company / inactive membership).
   - **Allowed Query Params (`422 INVALID_VALUE` on any unknown param — MUST reject `employmentType`!):** `limit`, `cursor`, `query`, `skills`, `experienceBand`, `location`, `mode`.
   - **Eligible Corpus (`REPEATABLE_READ` read-only tx):**
     `profile p JOIN account a ON a.id = p.account_id JOIN search_document sd ON sd.profile_id = p.id`
     WHERE `p.revoked_at IS NULL AND p.synthetic_fixture = TRUE AND p.fixture_provenance_hash IS NOT NULL AND p.discovery_opt_in = TRUE AND a.enabled = TRUE AND a.role = 'CANDIDATE' AND sd.profile_id IS NOT NULL AND sd.source_revision = p.revision`.
   - **Privacy-Filtered Payload (`Projection`):** Hydrate `skills` strictly from `ProfileProjectionReader` (`fact_type = 'SKILL' AND assertion_status = 'SUPPORTED' AND canonical_skill_id IS NOT NULL AND taxonomy_version IS NOT NULL`) inside the same `REPEATABLE_READ` transaction. Never expose `accountId`, `login`, `CONFIRMED_MISSING`, non-skill facts, resumes, or evidence.
3. **Filter Validation & Predicates (Identical Semantics Across Jobs & Profiles):**
   - `limit`: `1..100` (default `20`; invalid → `422 INVALID_VALUE`).
   - `query`: optional text `1..200` code points (reject blank-only, ISO control, Unicode `FORMAT`, or surrogate chars → `422 INVALID_VALUE`). Uses parameterized `plainto_tsquery('simple', ?)` against `sd.fts_vector` (safe against punctuation/injection; empty tsquery returns `0` matches cleanly).
   - `skills`: optional repeated UUID parameter (`1..20` items; `> 20` or malformed UUID → `422 INVALID_VALUE`). Deduplicate & sort; require ALL requested canonical skill UUIDs (`sd.canonical_skill_ids @> ?::uuid[]`).
   - `experienceBand`: optional `ENTRY | MID | SENIOR` (`sd.experience_band = ?`).
   - `location`: optional text `1..200` code points (safe chars; case-insensitive substring match `lower(sd.location) LIKE ? ESCAPE '\'` with `\`, `%`, `_` escaped).
   - `employmentType` (jobs only): optional `INTERN | FULL_TIME | PART_TIME | CONTRACT` (`sd.employment_type = ?`).
   - `mode`: optional `HYBRID | SEMANTIC_ONLY | KEYWORD_ONLY` (default `HYBRID`; unknown → `422 INVALID_VALUE`).
4. **Deterministic Ranking, Keyset Pagination & Transparent Fallback (`TG-006` L164, `TG-007` L371):**
   - When `query != null`: compute exact quantized rank `ROUND(ts_rank_cd(sd.fts_vector, plainto_tsquery('simple', ?))::numeric, 6)` (avoids float keyset rounding drift!), order by **`fts_rank DESC, id ASC`**, and paginate via exact tuple predicate `(fts_rank < ?) OR (fts_rank = ? AND id > ?)`.
   - When `query == null`: order by **`id ASC`** and paginate via `id > ?`.
   - Bind HMAC-signed `KeysetCursor` to `(scope, route, filtersHash, sortKey, "v1")` where `scope` is `"CANDIDATE:" + accountId` (jobs) or `"COMPANY:" + companyId + ":" + accountId` (profiles) and `filtersHash` covers ALL normalized filters including `mode`, `query`, sorted `skills`, `experienceBand`, `location`, and `employmentType`. Invalid/tampered/cross-scope/changed-filter cursor → `400 INVALID_CURSOR`.
   - **Wire Envelope `Search<T>`:**
     ```json
     {
       "retrievalMode": "KEYWORD_ONLY | KEYWORD_FALLBACK",
       "degraded": false,
       "degradedReason": null,
       "scoringVersion": "keyword-fts-1",
       "modelVersion": null,
       "items": [],
       "page": { "limit": 20, "hasMore": false, "nextCursor": null }
     }
     ```
     - `mode = KEYWORD_ONLY` → `retrievalMode = "KEYWORD_ONLY"`, `degraded = false`, `degradedReason = null`, `scoringVersion = "keyword-fts-1"`, `modelVersion = null`.
     - `mode = HYBRID` or `mode = SEMANTIC_ONLY` (before `TG-031`–`TG-033`) → `200 OK`, `retrievalMode = "KEYWORD_FALLBACK"`, `degraded = true`, `degradedReason = "SEMANTIC_UNAVAILABLE"`, `scoringVersion = "keyword-fts-1"`, `modelVersion = null`.
     - Keyword retrieval / DB failure (`DataAccessException`) → **`503 SEARCH_UNAVAILABLE`** (`retryable = true`, message `"Search temporarily unavailable."`, zero SQL leakage).
     - Empty eligible corpus with healthy DB → `200 OK` with `items: []`, `page: {limit, hasMore: false, nextCursor: null}`.

---

## 3. Governance, Immutability & Out of Scope

- **Immutability:** Zero edits to `V1`–`V8` (`git diff --quiet c49fda0 -- backend/src/main/resources/db/migration`), 6 frozen Phase 1 SHA-256 docs, or 4 Phase 1 archive artifacts.
- **Verifier (`docs/coordination/tasks/TG-030/verify.py`):**
  - 100% ASCII source & output, complete Python type hints, `< 30`-line helper functions.
  - Chain `python -I -B docs/coordination/tasks/TG-029/verify.py`.
  - Verify `V1`–`V8` byte-identical to `c49fda0`, verify `discovery` does NOT import `profiles`, `recruitment`, `resumes`, `administration`, or `aiusage`, verify `aiusage -> [shared]` ONLY, and verify required `TG-030` search/projection files exist.
- **Out of Scope:** Embedding generation worker (`TG-031`), `pgvector` semantic cosine retrieval (`TG-032`), Hybrid RRF fusion (`TG-033`), Matching Engine & Explainable Score (`TG-034`/`TG-035`), Candidate/Recruiter Search UI `C5`/`C6`/`R5` & Live MVP Demo #4 (`TG-036`), and any paid API calls (`USD 0.00`).

---

## 4. Verification & Acceptance Criteria

1. **Backend Unit Tests:**
   - Canonical projection serializer & `content_hash` (`TG-007` L369): deterministic triple sorting, explicit `null` encoding, `projectionVersion + \0 + canonicalJson` SHA-256, duplicate `(taxonomyVersion, canonicalSkillId)` rejection, and zero non-skill / `CONFIRMED_MISSING` leakage into profile `authorized_text` or `ftsText`.
   - Search filter validation: `> 20` skills rejected (`422`), malformed UUID (`422`), `employmentType` rejected on profile search (`422`), unknown params (`422`), invalid `mode`/`experienceBand`/`limit` (`422`), control/`FORMAT` chars in `query`/`location` (`422`), LIKE wildcard escaping (`%`, `_`, `\`), and `KEYWORD_ONLY` vs `KEYWORD_FALLBACK` response metadata.
   - Keyword retrieval failure mapping to `503 SEARCH_UNAVAILABLE` (`retryable = true`) with redacted message.
2. **Live PostgreSQL 18 Integration Tests (`@Tag("postgres-it")`) with Deterministic Synthetic Fixtures:**
   - **Jobs keyword search (`GET /api/v1/search/jobs`, `AC-12a`, `AC-20a`):**
     - Deterministic fixture corpus of published jobs (varying term frequency + equal-rank tie-break), draft jobs, closed jobs, suppressed jobs, and disabled-company jobs.
     - Proves FTS rank descending + UUID ascending deterministic order across multi-page keyset pagination (`limit=1`, `limit=2`), skills AND filter (`@>`), `experienceBand`, `location` (with `%`/`_` escaping), `employmentType`, `mode=KEYWORD_ONLY` (`degraded=false`) vs default `HYBRID` & `SEMANTIC_ONLY` (`KEYWORD_FALLBACK`, `degraded=true`, `degradedReason="SEMANTIC_UNAVAILABLE"`), empty corpus `200`, and immediate exclusion on job edit/close/suppression/company-disable/stale `source_revision`.
     - Proves `401` unauthenticated, `403 ROLE_DENIED` for Recruiter/Admin, `409 INVALID_STATE` for Candidate without profile, `400 INVALID_CURSOR` on tampered/foreign-candidate/changed-filter/changed-mode cursor.
   - **Profiles keyword search (`GET /api/v1/companies/{companyId}/search/profiles`, `AC-12a`, `AC-12b`, `AC-20a`):**
     - Deterministic fixture corpus of verified synthetic opted-in profiles (varying skill/headline matches + equal-rank tie-break), private opted-out profiles, unverified profiles, disabled-account profiles, and revoked profiles.
     - **Privacy exclusion proof (`AC-12b`):** Non-skill facts (`PROJECT`, `EXPERIENCE`, `EDUCATION`) and `CONFIRMED_MISSING` skill assertions on an opted-in profile MUST NEVER match a keyword search or affect ranking!
     - **Synchronous mutation & resume-delete proof:** Adding/updating/deleting a `SUPPORTED` `SKILL` fact updates searchability on commit; deleting a resume removes its `EXTRACTION_ACCEPTED` skill from search immediately while preserving `OWNER_AUTHORED` skills for an opted-in profile; opting out or deleting profile removes the profile immediately.
     - Proves `422 INVALID_VALUE` for `employmentType` on profile search, `401`/`403` for Candidate/Admin, `404` for foreign/disabled company, and `400 INVALID_CURSOR` on cross-company/cross-recruiter/changed-filter cursor.
   - **Outage & Public Browse parity (`AC-20b`):** Proves `503 SEARCH_UNAVAILABLE` (`retryable = true`) when keyword query fails, and confirms `GET /api/v1/jobs` public browse continues passing all existing assertions (`publishedAt DESC, id DESC`, rejects `mode`).
3. **Full Governance, Frontend & Security Gates (`USD 0.00`):**
   - `npm.cmd run format:check`, `lint`, `typecheck`, `npm.cmd test`, `npm.cmd run build` PASS.
   - `mvn.cmd -o -B test` and `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` (`V1`–`V8`, explicit `AI_LIFETIME_CAP_USD=20.000000`, `0` CI-regex warnings, NFR-08 PASS).
   - `python -I -B docs/coordination/tasks/TG-030/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, dynamic CI latest-task command (auto-selecting `TG-030/verify.py`), `python -B scripts/automation/test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`, Trivy Dockerfile check (`0` HIGH/CRITICAL), and CI-parity Gitleaks (`0` leaks).
   - Hand off **`TG-030 v0.1.0 READY_FOR_REVIEW`** via `docs/coordination/tasks/TG-030/IMPLEMENTATION-REPORT.md` (with exact non-Markdown SHA-256 fingerprint) and `docs/coordination/WORKFLOW-STATUS.md` for Antigravity independent `SEC-STD-001` review before local commit.

# TG-030 — Independent SEC-STD-001 Adversarial Review Report

- **Task ID:** `TG-030` (Milestone `M5.1` — Search Engine, Phase 5 `1/7`)
- **Branch / Parent:** `feature/TG-030-keyword-search-baseline` at `c49fda044e6d915d58dd8ac9db04eb59f46794a8` (`TG-029 v0.2.0 ACCEPTED`)
- **Review Lead:** Antigravity (Technical Lead, Solution Architect & Independent Reviewer) with isolated read-only `research` reviewer (`efd736e7-0354-44be-a54c-19b6572cfe95`)
- **Governing Standards:** [TG-030 Task Brief v1.0.0](TASK-BRIEF.md) · [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) · [TG-005 Database Design](../../../architecture/DATABASE-DESIGN.md) · [TG-006 API Contract](../../../api/API-CONTRACT.md) · [TG-007 AI Pipeline Design](../../../architecture/AI-PIPELINE-DESIGN.md) · [AGENTS.md](../../../../AGENTS.md)

---

## Round 2 (`TG-030 v0.2.0` — 2026-12-14) — `REVIEW_PASS`

- **Reviewed Submission:** [TG-030 v0.2.0 Implementation Report](IMPLEMENTATION-REPORT.md) (`34` non-Markdown files; independently verified SHA-256 `raw_digest` fingerprint **`6ef68a4f8be0ce8e85f6dd93882981f63c5bff367e70842052a5b6bdca7d934b`** — exact match)
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`5/5` Round 1 findings verified `CLOSED`**; **`0` Round 2 regressions**; **`8/8` `SEC-STD-001` dimensions PASS**; `0` weakened assertions; `0` baseline/migration mutations)
- **External AI Spend:** `USD 0.00` incremental / `USD 0.00` cumulative (`USD 20.00` hard lifetime ceiling; `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`)

### 1. Independent Antigravity Round 2 Live Gate Verification (`2026-12-14`)

| Gate | Observed Independent Result |
| --- | --- |
| Source fingerprint & `V1`–`V8` | **PASS** — Exact 34-file SHA-256 match (`6ef68a4...`); `git diff --quiet c49fda0 -- backend/src/main/resources/db/migration` clean (`0` bytes changed). |
| Governance & CI dynamic | **PASS** — `TG-030/verify.py` (`829` links/anchors, `6/6` frozen Phase 1 SHA-256, `4/4` archives, `V1`–`V8`, `discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`), `verify_cr002.py`, dynamic CI latest-task selector (`TG-030/verify.py`), `test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`. |
| Frontend & Formatting | **PASS** — `npm.cmd run format:check`, `lint`, `typecheck`, `15/15` Vitest (`69/69` tests), `vite build` (zero frontend source changes). |
| Maven Unit (`Java 21`) | **PASS** — **358/358** passed (`0` failures/errors/skips, `0` CI-regex warnings, `0` NFR-08 sensitive-log hits). |
| Live PostgreSQL 18 IT (`V1`–`V8`) | **PASS** — **78/78** passed (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, empty `OPENAI_API_KEY`; `0` failures/errors/skips, `0` CI-regex warnings, `0` NFR-08 sensitive-log hits). |
| Security Scans | **PASS** — CI-parity Gitleaks across `461` tracked + non-ignored files (`3.96 MB`): **0 leaks**; Trivy Dockerfile scans (`backend/Dockerfile`, `frontend/Dockerfile`): **0 HIGH/CRITICAL** misconfigurations. |

### 2. Round 1 Finding Closure Verification (`5/5 CLOSED`)

| ID | Severity | Status | Round 2 Evidence (`efd736e7-0354-44be-a54c-19b6572cfe95`) |
| --- | --- | --- | --- |
| `TG30-R1-H1` | `HIGH` | **CLOSED** | `CompanyAndJobService.java:589-592, 615-620` restores sargable `AND sd.fts_vector @@ plainto_tsquery('simple', ?)` (paired with `sd.job_id IS NOT NULL`, preserving partial GIN index `search_job_fts`) and `AND lower(sd.location) LIKE lower(?) ESCAPE '\'`. `KeywordSearchPostgresIT.java:154-175` verifies live HTTP vocabulary, location, and contact-redaction parity between `GET /api/v1/jobs` and `GET /api/v1/search/jobs`. |
| `TG30-R1-H2` | `HIGH` | **CLOSED** | `ProjectionText.java:10-38` preserves `@angular/core`, `@nestjs/common`, `@types/node`, `@tanstack/react-query`, `@Transactional`, `@SpringBootApplication`, `Node.js`, `ASP.NET`, `C#`, `C++`, `CI/CD`, `HTTP/2`, `+10 000 000 VND`, `+500.000` while stripping emails, URLs, social profile links, labeled handles, international phones, US phones, and Vietnamese local phones (ReDoS-safe <= 2 ms on 4,000-char adversarial inputs). Empty redacted fields return `null` (never `""`); `CanonicalProjectionSerializer.profileTriples` (`:59-75`) drops empty skill triples consistently across `authorized_text`, `ftsText`, and `canonical_skill_ids`; `ProfileProjectionPort.sanitizeProjection` (`:76-106`) is shared identically across search (`KeywordSearchService.java:92`), detail (`ProfileProjectionPort.java:67`), and shortlist (`PipelineService.java:594`). Verified by `CanonicalProjectionSerializerTest.java:136-207` and `KeywordSearchPostgresIT.java:337-351`. |
| `TG30-R1-M1` | `MEDIUM` | **CLOSED** | `ContractValidation.java:16, 121-135` enforces `[A-Za-z0-9._-]{1,64}` (`requireTaxonomyVersion`, `optionalTaxonomyVersion`, `isCanonicalTaxonomyVersion`) wired into `ProfileController.java:195` and `RecruitmentController.java:303` (`422 INVALID_VALUE`), eliminating post-normalization collisions. Pre-existing malformed legacy tokens are filtered cleanly in `CanonicalProjectionSerializer.ordered` (`:121-137`) and `ProfileProjectionPort.sanitizeSkill` (`:98-106`) without mutating owner rows or crashing opt-in/publish. Covered by `TaxonomyVersionValidationTest`, `CompanyAndJobIT`, `ProfilesAndAdminIT`, and `CanonicalProjectionSerializerTest`. |
| `TG30-R1-M2` | `MEDIUM` | **CLOSED** | `IdentitySecurity.java:59-90` wraps `res` once with `deduplicateNoStore(res)` before `try { authorize(...); } catch (...)` and passes the wrapped response to `authorize`, both `errors.resolveException` handlers, and `chain.doFilter`. Every protected read and error (including `getEligibleProfile`, `401`/`403`/`404`/`409`/`422`/`429`, controller & filter `503`) emits a single `Cache-Control: no-store` header, asserted via `containsExactly("no-store")` in `KeywordSearchPostgresIT` and `IdentityWebTest`. |
| `TG30-R1-L1` | `LOW` | **CLOSED** | `SearchFilters.java:102-105, 117-134` folds all `Character.SPACE_SEPARATOR` code points (`\u00A0`, `\u202F`) to `' '` before `.strip()` and NFC normalization and rejects blank `cursor` (`400 INVALID_CURSOR`). `KeywordSearchPostgresIT.java:256-279` verifies immediate exclusion after governed recruiter `PUT` job edits; `SearchFiltersTest.java:62-114` covers all 7 single-value HPP parameters, blank `skills`/`cursor`, and Unicode space-folding cursor parity. |

### 3. Round 2 8-Dimension `SEC-STD-001` Compliance Matrix (`8/8 PASS`)

| # | `SEC-STD-001` Dimension | Status | Summary |
| --- | --- | --- | --- |
| 1 | **AuthN / AuthZ / A1 Ordering & A2** | **PASS** | Exact A1 guard order (`401 -> 403 -> 409/404`), live SQL eligibility joins, `REPEATABLE_READ` snapshots, single `Cache-Control: no-store` on all reads and errors, zero raw CV exposure. |
| 2 | **Input / Parser / Injection Safety** | **PASS** | Parameterized SQL, sargable GIN FTS on both public browse and authenticated search, escaped LIKE, `[A-Za-z0-9._-]{1,64}` write-boundary `taxonomyVersion`, full 7-param HPP checks, `<= 20` skills bound, Unicode `SPACE_SEPARATOR` folding + code-point checks, ReDoS-safe contact redaction, HMAC `KeysetCursor`. |
| 3 | **LLM / Pipeline Security** | **PASS** | Zero LLM dispatch, exact `TG-007` L369 canonical JSON arrays & `SHA-256(projectionVersion + "\0" + canonicalJson)`, structural exclusion of non-skill facts, `CONFIRMED_MISSING`, raw resumes, and evidence. |
| 4 | **Concurrency & Data Integrity** | **PASS** | `Propagation.MANDATORY`, strict `TG-005` canonical lock order across all write & cleanup/journal-replay paths, stale embedding pruning, `V1`–`V8` byte-identical to `c49fda0`. |
| 5 | **Budget & Fail-Closed Guards** | **PASS** | `USD 0.00` spend, `aiusage -> [shared]`, `discovery -> [identity, shared]`, `shared -> []`, fail-closed redacted `503 SEARCH_UNAVAILABLE` (`retryable = true`, `Retry-After: 5`), transparent `KEYWORD_ONLY` vs `KEYWORD_FALLBACK`. |
| 6 | **Frontend Security & Accessibility** | **PASS (N/A)** | Zero frontend source modifications in `TG-030`. |
| 7 | **NFR-08 Telemetry & Secret Hygiene** | **PASS** | Zero SQL/stack leakage, masked unknown query param names, `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `0` CI warnings, NFR-08 PASS. |
| 8 | **Code Quality & Test Integrity** | **PASS** | Modular classes, acyclic 7-module DAG, 100% ASCII typed `< 30`-line `TG-030/verify.py`, zero weakened assertions across `CompanyAndJobIT`, `ProfilesAndAdminIT`, and `IdentityWebTest`. |

### 4. Next Action (Execution, DB & Local Commit Slot Returned to Codex)

1. Synchronize official trackers for **`TG-030 v0.2.0 ACCEPTED`** (**`30/58`**, **Phase 5 `1/7`**, `M5.1` `1/4`, cumulative spend `USD 0.00` under `USD 20.00` ceiling).
2. Re-run `python -I -B docs/coordination/tasks/TG-030/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, verify staged 34-file non-Markdown fingerprint `6ef68a4f8be0ce8e85f6dd93882981f63c5bff367e70842052a5b6bdca7d934b`, and run `gitleaks protect --staged --config .gitleaks.toml --redact --no-banner` (`0` leaks), then create the local acceptance commit on `feature/TG-030-keyword-search-baseline` (zero remote push/merge).
3. Create and checkout **`feature/TG-031-embedding-generation`** from the `TG-030` acceptance commit and hand back to Antigravity to publish `docs/coordination/tasks/TG-031/TASK-BRIEF.md`.

---

## Round 1 (`TG-030 v0.1.0` — 2026-12-14)

- **Reviewed Submission:** [TG-030 v0.1.0 Implementation Report](IMPLEMENTATION-REPORT.md) (`26` non-Markdown files; independently verified SHA-256 `raw_digest` fingerprint `f5062c2ef2d690934d14602eb4be3efa060e13f2bad0052170fedf52be350cac` — exact match)
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `2` HIGH, `2` MEDIUM, `1` LOW; `5/8` `SEC-STD-001` dimensions PASS, `3/8` FAIL)
- **External AI Spend:** `USD 0.00` incremental / `USD 0.00` cumulative (`USD 20.00` hard lifetime ceiling; `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`)

### 1. Independent Antigravity Live Gate Verification (`2026-12-14`)

All automated verification gates passed independently on the submitted working tree (`f5062c2ef2d690934d14602eb4be3efa060e13f2bad0052170fedf52be350cac`):

| Gate | Observed Independent Result |
| --- | --- |
| Source fingerprint & `V1`–`V8` | **PASS** — Exact 26-file SHA-256 match (`f5062c2...`); `git diff --quiet c49fda0 -- backend/src/main/resources/db/migration` clean (`0` bytes changed). |
| Governance & CI dynamic | **PASS** — `TG-030/verify.py` (`817` links/anchors, `6/6` frozen Phase 1 SHA-256, `4/4` archives, `V1`–`V8`, `discovery -> [identity, shared]`, `aiusage -> [shared]`), `verify_cr002.py`, dynamic CI latest-task selector (`TG-030/verify.py`), `test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`. |
| Frontend & Formatting | **PASS** — `npm.cmd run format:check`, `lint`, `typecheck`, `15/15` Vitest (`69/69` tests), `vite build` (`4.15s`, zero frontend source changes). |
| Maven Unit (`Java 21`) | **PASS** — **334/334** passed (`0` failures/errors/skips, `0` CI-regex warnings, `0` NFR-08 sensitive-log hits). |
| Live PostgreSQL 18 IT (`V1`–`V8`) | **PASS** — **75/75** passed (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, empty `OPENAI_API_KEY`; `0` failures/errors/skips, `0` CI-regex warnings, `0` NFR-08 sensitive-log hits). |
| Security Scans | **PASS** — CI-parity Gitleaks across `459` tracked + non-ignored files (`3.90 MB`): **0 leaks**; Trivy Dockerfile scans (`backend/Dockerfile`, `frontend/Dockerfile`): **0 HIGH/CRITICAL** misconfigurations. |

### 2. 8-Dimension `SEC-STD-001` Compliance Matrix

| # | `SEC-STD-001` Dimension | Status | Evidence Summary |
| --- | --- | --- | --- |
| 1 | **AuthN / AuthZ / A1 Ordering & A2** | **FAIL** | Guard order (`401 -> 403 -> 409/404`), live SQL eligibility joins, `REPEATABLE_READ` read-only snapshots, and `A2` raw-CV isolation pass. **Fail (`TG30-R1-M2`):** `IdentitySecurity.java:79-91,157` sends unwrapped `res` to `errors.resolveException(...)`, emitting duplicate `Cache-Control: no-store` headers on filter-thrown errors (`401`/`403`/`409`/`429`/filter-`503`) and excluding `GET /api/v1/companies/{companyId}/profiles/{profileId}` from `explicitNoStore`. |
| 2 | **Input / Parser / Injection Safety** | **FAIL** | Parameterized SQL, `plainto_tsquery('simple', ?)`, `ESCAPE '\'` LIKE escaping, HPP scalar checks, `<= 20` skills cap, code-point validation, and HMAC `KeysetCursor` pass. **Fail (`TG30-R1-H1`, `TG30-R1-H2`, `TG30-R1-M1`, `TG30-R1-L1`):** public browse `CASE WHEN` disables `search_job_fts` GIN index (anonymous CPU DoS); `ProjectionText.DIRECT_CONTACT` corrupts core tech terms and emits empty `""` wire fields; `taxonomyVersion` write-vs-projection normalization mismatch causes HTTP `500`; `SearchFilters.text()` leaves `\u00A0`/`\u202F` unnormalized. |
| 3 | **LLM / Pipeline Security** | **PASS** | Zero LLM dispatch, zero protected attributes, exact `TG-007` L369 compact JSON canonical array + `SHA-256(projectionVersion + "\0" + canonicalJson)`, and structural exclusion of non-skill facts (`EXPERIENCE`, `EDUCATION`, `PROJECT`, `CERTIFICATE`, `LANGUAGE`), `CONFIRMED_MISSING`, raw resumes, and evidence. |
| 4 | **Concurrency & Data Integrity** | **PASS** | `Propagation.MANDATORY` across `DiscoveryProjectionPort`; strict `TG-005` canonical lock ordering across `ProfileService`, `CleanupService`, `CleanupProcessor` (including `status.setRollbackOnly()` on lost lease fence and safe eligibility-checked journal replay), `CompanyAndJobService`, and `RecruitmentModerationPort`; stale `embedding` pruning without invalidating embeddings on non-skill profile edits; `V1`–`V8` byte-identical to `c49fda0`. |
| 5 | **Budget & Fail-Closed Guards** | **PASS** | `USD 0.00` spend; `aiusage -> [shared]` ONLY; `discovery -> [identity, shared]` ONLY; fail-closed `503 SEARCH_UNAVAILABLE` (`retryable = true`, `Retry-After: 5`, fixed message) on `DataAccessException`, `TransactionException`, or missing transaction manager; transparent `KEYWORD_ONLY` vs `KEYWORD_FALLBACK` (`SEMANTIC_UNAVAILABLE`, `modelVersion = null`). |
| 6 | **Frontend Security & Accessibility** | **PASS (N/A)** | Zero frontend source modifications in `TG-030`. |
| 7 | **NFR-08 Telemetry & Secret Hygiene** | **PASS** | Redacted error envelopes with zero SQL/stack leakage; unknown arbitrary query parameter names masked to `"query"`; zero secrets, `System.out`, `printStackTrace`, or unsafe logging added. |
| 8 | **Code Quality & Test Integrity** | **FAIL** | Clean modular sizing, 100% ASCII typed `< 30`-line `TG-030/verify.py`, acyclic 7-module DAG, and zero weakened assertions in `ProfilesAndAdminIT.java`. **Fail (`TG30-R1-H1`, `TG30-R1-M2`, `TG30-R1-L1`):** `KeywordSearchPostgresIT.java:147-152` tests public-browse divergence instead of parity; `:809-819` uses `getHeader()` instead of single-header `getHeaders()` and omits error `Cache-Control` assertions; missing governed `PUT` job-edit exclusion IT on `/api/v1/search/jobs`. |

### 3. Actionable Round 1 Findings (Required Before `REVIEW_PASS`)

#### `TG30-R1-H1` [HIGH] — Public Browse `GET /api/v1/jobs` Disables `search_job_fts` GIN Index (Anonymous CPU DoS) & Breaks `TG-005`/`TG-007` Projection Parity

- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/recruitment/CompanyAndJobService.java:589-599, 622-624`
  - `backend/src/test/java/com/talentgraph/ai/KeywordSearchPostgresIT.java:147-152`
- **Defect & Exploit/Regression:**
  1. Wrapping `sd.fts_vector` in `CASE WHEN sd.projection_version = 'v1' THEN sd.fts_vector ELSE to_tsvector('simple', concat_ws(chr(10), j.title, j.location, j.description, j.requirements_text)) END @@ plainto_tsquery('simple', ?)` makes the predicate **non-sargable** for PostgreSQL's partial GIN index `search_job_fts` (`V6__indexes.sql:7`). Because every `TG-030+` published job writes `projection_version = 'v2'`, every unauthenticated `GET /api/v1/jobs?query=...` request (`Guard.Public`, `120 req/min/IP`) forces a sequential scan and runtime `to_tsvector()` recomputation over up to ~8.4 KiB of raw `job` text per row — a direct CPU amplification DoS and a regression of `TG19-H-1` (contradicting the comment at `CompanyAndJobService.java:573`).
  2. Matching raw `j.title/location/description/requirements_text` and `lower(j.location)` (`:623`) bypasses `CanonicalProjectionSerializer`'s contact redaction and breaks `TG-005` L120 (*filter location on projection*) and `TG-007` L371 (*rank identical authorized, filtered corpus*).
- **Required Fix:**
  - Restore `AND sd.fts_vector @@ plainto_tsquery('simple', ?)` and `AND lower(sd.location) LIKE lower(?) ESCAPE '\'` in `CompanyAndJobService.browsePublicJobs` (serving both `v1` and `v2` via the `search_job_fts` GIN index with zero migrations or startup rewrites).
  - Replace `KeywordSearchPostgresIT.java:147-152` with a test asserting vocabulary and redaction **parity** between `GET /api/v1/jobs` and `GET /api/v1/search/jobs`.

#### `TG30-R1-H2` [HIGH] — Overbroad `ProjectionText.DIRECT_CONTACT` Regex Corrupts Real Tech Terms, Emits Empty `""` Wire Strings Violating `TG-006`, & Causes Cross-Endpoint `ProfileProjection` Drift

- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/discovery/ProjectionText.java:10-23`
  - `backend/src/main/java/com/talentgraph/ai/discovery/CanonicalProjectionSerializer.java:52-71, 83-131`
  - `backend/src/main/java/com/talentgraph/ai/discovery/KeywordSearchService.java:92-115`
- **Defect & Impact:**
  1. **Tech-vocabulary corruption:**
     - Branch 3 (`(?<![\p{L}\p{N}._%+-])@[\p{L}\p{N}_]{3,32}\b`) corrupts scoped npm packages (`"@angular/core"` → `"/core"`, `"@nestjs/common"` → `"/common"`, `"@types/node"` → `"/node"`, `"@tanstack/react-query"` → `"/react-query"`, `"@aws-sdk/client-s3"` → `"-sdk/client-s3"`) and erases Java/Spring annotations (`"@Transactional"`, `"@SpringBootApplication"`, `"@RestController"` → `""`).
     - Branch 5 (`(?<![\p{L}\p{N}])(?:\+\d[\d .()/-]{5,21}\d...)`) strips numeric quantities in job descriptions (`"Salary +10 000 000 VND"` → `"Salary VND"`, `"Bonus +500.000"` → `"Bonus"`).
  2. **Empty-string wire contract violation (`TG-006` L15 requires non-null `text` to be `1..200` chars):**
     - When `ProjectionText.searchable(...)` strips an entire value (e.g., contact-only `location` or `skill.value`), it returns `""` instead of `null`/omitted. That stores `""` into `authorized_text` and `search_document.location`, retains the skill UUID in `canonical_skill_ids` despite an empty value, and emits `"location": ""` or `{"value": ""}` over HTTP.
  3. **Cross-endpoint drift:**
     - `KeywordSearchService.hydrate` sanitizes `headline`/`location`/`skill.value` and filters `!containsContact(taxonomyVersion)`, whereas `ProfileProjectionPort.requireEligibleProjection` (`GET /api/v1/companies/{companyId}/profiles/{profileId}`) and recruiter shortlist reads return raw DB fields.
- **Required Fix:**
  - Tighten `ProjectionText.DIRECT_CONTACT`: prevent Branch 3 from matching scoped packages (`(?![/-])`) and avoid stripping Java/framework annotations (only strip explicit social handle contexts or well-formed social profile URLs/emails/phones); tighten Branch 5 phone matching to realistic telephone groupings (aligned with `PiiRedactor.PHONE_PATTERN`) so numeric quantities like `+10 000 000` / `+500.000` are preserved.
  - Normalize empty-after-redaction optional `location` to `null` (never `""`); drop any `SkillTriple` whose redacted `value` is empty consistently across `authorized_text`, `ftsText`, `canonical_skill_ids`, and `ProfileProjection` hydration.
  - Apply identical projection sanitization/filtering in `ProfileProjectionPort` so `GET /api/v1/companies/{companyId}/search/profiles`, `GET /api/v1/companies/{companyId}/profiles/{profileId}`, and shortlist reads return consistent `ProfileProjection` payloads.
  - Add unit tests in `CanonicalProjectionSerializerTest` proving `@angular/core`, `@nestjs/common`, `@types/node`, `@Transactional`, `Node.js`, `ASP.NET`, `C#`, `CI/CD`, `HTTP/2`, and `+10 000 000 VND` remain intact while real emails, URLs, social links, and phone numbers are redacted without emitting `""`.

#### `TG30-R1-M1` [MEDIUM] — Write-Boundary vs. Projection Normalization Mismatch on `taxonomyVersion` Triggers Unhandled HTTP `500` & Permanently Bricks Opt-In / Job Publish

- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/discovery/CanonicalProjectionSerializer.java:39-42, 122-125`
  - `backend/src/main/java/com/talentgraph/ai/profiles/ProfileController.java:144`
  - `backend/src/main/java/com/talentgraph/ai/recruitment/RecruitmentController.java:246-250`
  - `backend/src/main/java/com/talentgraph/ai/shared/api/ContractValidation.java:122-132`
- **Defect & Reproducible Scenario:**
  - Write endpoints accept `taxonomyVersion` values differing only by Unicode `FORMAT` characters (`"demo-1"` vs `"demo\u200B-1"`) or internal whitespace (`"demo 1"` vs `"demo  1"`), bypassing PostgreSQL `fact_current_skill` uniqueness and `RecruitmentController`'s `seenSkillKeys`.
  - When `CanonicalProjectionSerializer.Triple` subsequently normalizes `taxonomyVersion`, `ordered()` throws unhandled `IllegalArgumentException("Duplicate canonical skill identity")` → **HTTP `500 TEMPORARILY_UNAVAILABLE`**, permanently bricking `PATCH /api/v1/profile` (`discoveryOptIn: true`) or `POST /api/v1/companies/{companyId}/jobs/{jobId}/publish`.
- **Required Fix:**
  - Enforce strict canonical validation on `taxonomyVersion` at the write boundary (`ContractValidation` / `ProfileController` / `RecruitmentController` — e.g., strict version token grammar `[A-Za-z0-9._-]{1,64}` or rejecting `Character.FORMAT`, surrogates, and unnormalized whitespace), which also prevents contact strings inside `taxonomyVersion` by construction.
  - Add negative unit/IT tests proving duplicate or `FORMAT`-character `taxonomyVersion` inputs fail cleanly with `422 INVALID_VALUE` / `409 INTENT_CONFLICT` at write time rather than `500` during projection sync.

#### `TG30-R1-M2` [MEDIUM] — Duplicate `Cache-Control: no-store` Headers on Filter-Thrown Auth/Guard/Outage Errors & `getEligibleProfile`

- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/identity/IdentitySecurity.java:79-91, 123-136, 157`
  - `backend/src/test/java/com/talentgraph/ai/KeywordSearchPostgresIT.java:809-819`
- **Defect:**
  - `IdentitySecurity.authorize` calls `res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store")` on the raw `res`, then passes the unwrapped `res` to `errors.resolveException(...)` at `:80,86`. `GlobalExceptionHandler.response` (`:188`) emits `.cacheControl(CacheControl.noStore())`, producing duplicate `Cache-Control` headers (`["no-store", "no-store"]`) on `401`/`403`/`409`/`429`/filter-`503` responses (violating `SEC-STD-001` §2 single-header requirement). `explicitNoStore` (`:89`) also omits `DiscoveryController.getEligibleProfile` (`:56`).
- **Required Fix:**
  - Wrap `res` in `deduplicateNoStore(res)` once before `try { authorize(...); } catch (...) { errors.resolveException(...); }` and pass the wrapped response to both `errors.resolveException` and `chain.doFilter` so all protected reads and errors emit a single `Cache-Control: no-store` header.
  - Tighten `KeywordSearchPostgresIT` `result()` and `assertError()` to assert `assertThat(response.getHeaders(HttpHeaders.CACHE_CONTROL)).containsExactly("no-store")`.

#### `TG30-R1-L1` [LOW] — Unnormalized Unicode `SPACE_SEPARATOR` (`\u00A0`, `\u202F`) in `SearchFilters.text()` & Minor IT/Unit Coverage Gaps

- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/discovery/SearchFilters.java:111-122`
  - `backend/src/test/java/com/talentgraph/ai/KeywordSearchPostgresIT.java:194-232`
  - `backend/src/test/java/com/talentgraph/ai/discovery/SearchFiltersTest.java:54-61`
- **Defect & Fix:**
  1. `SearchFilters.text()` uses `raw.strip()`, which does not trim or normalize `Character.SPACE_SEPARATOR` (`\u00A0`, `\u202F`) adjacent to text, causing `?location=%C2%A0Da%20Nang%C2%A0` to miss `sd.location = "Da Nang"`. Map `Character.SPACE_SEPARATOR` to `' '` before `.strip()` (matching `ProjectionText.normalize`).
  2. Add a governed `PUT /api/v1/companies/{companyId}/jobs/{jobId}` edit-exclusion assertion against `GET /api/v1/search/jobs` in `KeywordSearchPostgresIT` (covering `TASK-BRIEF.md` §4.2).
  3. Expand `SearchFiltersTest` HPP coverage across all single-value params (`query`, `limit`, `cursor`, `location`, `experienceBand`, `employmentType`, `mode`) plus blank `?skills=` and `?cursor=`.

### 4. Verified Strengths & Test Integrity

- **Synchronous `TG-005` Ownership:** `ProfileService`, `ProfileDiscoverySync`, `CleanupService`, `CleanupProcessor` (including `status.setRollbackOnly()` on lost lease fence and live-eligibility-checked journal replay), `CompanyAndJobService`, and `RecruitmentModerationPort` all uphold canonical lock ordering and `Propagation.MANDATORY`.
- **Privacy Isolation (`AC-12b`):** Non-skill profile facts and `CONFIRMED_MISSING` assertions never enter `search_document.authorized_text` or `fts_vector`, preserving `content_hash` (and embeddings) while advancing `source_revision`.
- **SQL Ranking & Keyset Pagination:** Exact quantized `ROUND(ts_rank_cd(...)::numeric, 6)` + `(fts_rank < ?) OR (fts_rank = ? AND id > ?)`, empty-lexeme safety, injective HMAC `KeysetCursor`, and exact `JobPublic` DTO parity.
- **Module Boundaries, `V1`–`V8`, Verifier & Existing Tests:** `discovery -> [identity, shared]`, `aiusage -> [shared]`, `V1`–`V8` untouched vs `c49fda0`, 100% ASCII typed `< 30`-line `TG-030/verify.py`, and zero weakened assertions in `ProfilesAndAdminIT.java`.

### 5. Next Action (Execution & DB Slot Returned to Codex)

1. Remediate all **5 Round 1 findings** (`TG30-R1-H1`, `TG30-R1-H2`, `TG30-R1-M1`, `TG30-R1-M2`, `TG30-R1-L1`) on `feature/TG-030-keyword-search-baseline` (keeping `V1`–`V8`, frozen Phase 1 docs/archives, 7-module DAG, and `USD 0.00` mock defaults intact).
2. Re-run the full verification gate suite (`format:check`, `lint`, `typecheck`, `69/69` Vitest, `vite build`, Maven unit + live PostgreSQL 18 IT `V1`–`V8` with `0` CI-regex warnings and NFR-08 PASS, `TG-030/verify.py`, `verify_cr002.py`, dynamic CI latest-task cmd, `test_scheduler.py`, Docker Compose config, Trivy, CI-parity Gitleaks `0` leaks).
3. Update `docs/coordination/tasks/TG-030/IMPLEMENTATION-REPORT.md` as **`TG-030 v0.2.0 READY_FOR_REVIEW`** (with disposition table & refreshed non-Markdown SHA-256 fingerprint) and return the execution/DB slot via `docs/coordination/WORKFLOW-STATUS.md` for Antigravity Round 2 **`REVIEW_PASS`**.

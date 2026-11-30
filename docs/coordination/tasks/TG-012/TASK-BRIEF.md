# TASK-BRIEF — TG-012: Spring Boot Setup (Java 21 Modular Monolith Foundation)

## 1. Task ID
`TG-012` — Spring Boot Setup (Phase 2, Milestone `M2.1 Repository & Environment`)

## 2. Brief Version
`v1.0.0` (2026-11-30)

> **Standing Authorization & Branching (`Full Autonomous Development — Final Acceptance Only`):**
> 1. **Close `TG-011 v0.1.0` (`11/58`, Phase 2 `1/7`):** Antigravity issued **`REVIEW_PASS`** in `docs/coordination/tasks/TG-011/REVIEW-REPORT.md` after verifying Commits `8938af642510782c97ad156827e6d4288ac38e00` and `cca91219a27d64b1d49255391589972d56db4209` on local `main` and full `exit 0` from `docs/coordination/tasks/TG-011/verify.py`. Codex must first close `TG-011` as delegated **`ACCEPTED`** (`11/58`, Phase 2 `1/7`) across `ACCEPTANCE-LOG.md`, `TASK-BOARD.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md` (summary line only).
> 2. **Active Task Branch:** Antigravity (Release Manager) has already checked out **`feature/TG-012-spring-boot-setup`** off `main` (local `main` remains untouched at the 2 `TG-011` commits — zero unauthorized merges to `main`). Codex writes/tests workspace files; Antigravity executes sanctioned local Git commits after verification.

## 3. Objective
Build a clean, reproducible, test-verified **Java 21 + Spring Boot 3.5.16 Maven backend** under `backend/` implementing the approved seven-module modular monolith skeleton (`ADR-001`, `TG-004`), normative `TG-006` wire conventions (`/api/v1/health`, `/api/v1/ready`, global sanitized `Error` envelope, strict unknown-property rejection, UUID `correlationId`, `Cache-Control: no-store`, exact `TG-008` CORS/security headers), and fail-closed mock-AI budget configuration (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=10.000000`).

## 4. Business Context
`TG-012` establishes the production backend foundation upon which `TG-014` (PostgreSQL/`pgvector`/Flyway), `TG-016` (Authentication & RBAC), `TG-017` (CI Pipeline), and Phases 3–7 domain modules build. Getting the wire error contract, correlation IDs, CORS headers, strict JSON deserialization, and 7-module package boundaries right from the first backend commit prevents cascading rewrites later.

## 5. Prerequisites
- Phase 1 (`TG-001`–`TG-010`) complete (`10/10`) and `TG-011` (`Repository & AGENTS.md`) passed Round 1 `REVIEW_PASS` (closing to `11/58` as Step 1 of this run).
- Verified host toolchain:
  - Java 21 via `JAVA_HOME=C:\Users\Hi\.jdk\jdk-21.0.13+9` (`Java 21.0.13`, Eclipse Adoptium)
  - Maven `3.9.16` via `C:\Users\Hi\.maven\apache-maven-3.9.16\bin\mvn.cmd`
  - Local Maven cache `~/.m2/repository` already contains `org.springframework.boot:spring-boot-starter-parent:3.5.16` and `spring-boot-starter-{web,validation,test,json,logging,tomcat}` (so `mvn.cmd -o test` works cleanly even offline!).

## 6. Scope
Create the Maven project under `backend/` with:
1. **`backend/pom.xml`:**
   - `groupId`: `com.talentgraph`, `artifactId`: `talentgraph-backend`, `version`: `0.1.0-SNAPSHOT`
   - Parent: `org.springframework.boot:spring-boot-starter-parent:3.5.16`
   - `<java.version>21</java.version>`
   - Dependencies: `spring-boot-starter-web`, `spring-boot-starter-validation`, `spring-boot-starter-test` (`test` scope). Keep dependencies strictly lean for `TG-012` (do NOT add unconfigured database/Flyway/JPA drivers before `TG-014` or unconfigured Spring Security before `TG-016`).
2. **Application Entrypoint & Seven Accepted Module Packages (`com.talentgraph.ai`):**
   - `com.talentgraph.ai.TalentGraphApplication`
   - Seven module packages with `package-info.java` documenting exact write-ownership boundaries from `TG-004`/`TG-005`:
     1. `com.talentgraph.ai.identity` — owns `HealthController` (`GET /api/v1/health`, `GET /api/v1/ready`) at `TG-012`; auth/sessions at `TG-016`.
     2. `com.talentgraph.ai.profiles` — owner profile, facts, cleanup receipts (`TG-018`/`TG-023`).
     3. `com.talentgraph.ai.recruitment` — companies, jobs, applications, shortlist (`TG-019`–`TG-021`).
     4. `com.talentgraph.ai.resumes` — private CV storage, parsing, processing jobs (`TG-023`–`TG-028`).
     5. `com.talentgraph.ai.discovery` — search projections, FTS, vectors, recommendations (`TG-030`–`TG-036`).
     6. `com.talentgraph.ai.administration` — moderation & append-only audit (`TG-018`/`TG-019`/`TG-029`).
     7. `com.talentgraph.ai.aiusage` — centralized USD 10 budget config & ledger (`TG-026`/`TG-029`), delivering fail-closed `AiBudgetProperties` at `TG-012`.
3. **Shared Kernel (`com.talentgraph.ai.shared`):**
   - **`api.ApiErrorCode`:** Enum covering all 18 normative `TG-006` error codes (`INVALID_REQUEST`, `INVALID_CURSOR`, `UNAUTHENTICATED`, `ROLE_DENIED`, `NOT_FOUND`, `REVISION_CONFLICT`, `INTENT_CONFLICT`, `INVALID_STATE`, `APPLICATION_HISTORY_FROZEN`, `EXTRACTION_PENDING`, `OVERSIZED`, `UNSUPPORTED_MEDIA`, `INVALID_VALUE`, `INVALID_EDGE`, `INVALID_EVIDENCE`, `RATE_LIMITED`, `SEARCH_UNAVAILABLE`, `TEMPORARILY_UNAVAILABLE`).
   - **`api.ApiErrorResponse` & `api.FieldErrorDetail`:** Exact `TG-006` JSON shape `{status, errorCode, message, correlationId, timestamp, path, retryable, fieldErrors?}` where `timestamp` is UTC ISO-8601 `Instant` (`Z`), `path` is the route template (or safe sanitized fallback when unmapped, never reflecting arbitrary raw query secrets), `fieldErrors` is omitted when empty/null and contains only `{field, code}` (never offending user values!).
   - **`api.ApiException` & `api.GlobalExceptionHandler` (`@RestControllerAdvice`):**
     - Handles `ApiException`, `HttpMessageNotReadableException` (including `UnrecognizedPropertyException` for unknown JSON fields → `400 INVALID_REQUEST`), `MethodArgumentTypeMismatchException` / `MissingServletRequestParameterException` → `400 INVALID_REQUEST`, `MethodArgumentNotValidException` / `ConstraintViolationException` → `422 INVALID_VALUE` with safe `fieldErrors`, `NoResourceFoundException` / `NoHandlerFoundException` → `404 NOT_FOUND`, `HttpMediaTypeNotSupportedException` → `415 UNSUPPORTED_MEDIA`, `MaxUploadSizeExceededException` → `413 OVERSIZED`, `HttpRequestMethodNotSupportedException` → `405` with `INVALID_REQUEST`, and catch-all `Exception` → sanitized `503 TEMPORARILY_UNAVAILABLE` or `500` (wait: use `500` `TEMPORARILY_UNAVAILABLE` or safe `503` — let's keep unexpected internal failures sanitized `500` with `errorCode="TEMPORARILY_UNAVAILABLE"`, `retryable=false`, generic message `"Unexpected server error"`, NEVER exposing exception messages, class names, or stack traces!).
     - Every error response sets `Cache-Control: no-store`, `Content-Type: application/json`, and `Retry-After` (integer seconds) whenever `retryAfterSeconds != null`.
   - **`web.CorrelationIdFilter`:** Runs first in filter chain; generates a fresh server UUID `correlationId` per request, binds `correlationId` to SLF4J MDC and request attribute, writes `X-Correlation-Id` response header, and clears MDC in `finally`.
   - **`web.SecurityHeadersFilter`:** Sets `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer` on all responses.
   - **`web.CorsConfig` & `config.AppProperties`:** Configures CORS on `/api/v1/**` using configured `app.cors.allowed-origins` (bound to `CORS_ALLOWED_ORIGIN`, default `http://localhost:5173`), allowing methods `GET, POST, PUT, PATCH, DELETE, OPTIONS`, headers `Authorization, Content-Type, Idempotency-Key, If-Match, X-Profile-Id`, exposing `ETag, Retry-After, X-Correlation-Id`, `allowCredentials = true`, and failing startup if any allowed origin contains `*`!
   - **`config.JacksonConfig` & `config.TimeConfig`:** Enforces `FAIL_ON_UNKNOWN_PROPERTIES = true`, `WRITE_DATES_AS_TIMESTAMPS = false`, and UTC `Clock.systemUTC()`.
   - **`health.ReadinessIndicator` SPI & `health.ReadinessService`:** Clean pluggable readiness interface (`String name(); boolean isReady();`) so `TG-014` can register PostgreSQL + revocation-journal checks cleanly without changing `HealthController`.
4. **Identity Health Endpoints (`com.talentgraph.ai.identity.web.HealthController`):**
   - `GET /api/v1/health` → `200 OK`, `{"status":"UP"}` (liveness; exposes zero topology!).
   - `GET /api/v1/ready` → `200 OK`, `{"status":"READY"}` when all registered `ReadinessIndicator` beans return `true`; otherwise throws `ApiException` yielding `503 Service Unavailable` with `errorCode="TEMPORARILY_UNAVAILABLE"`, `retryable=true`, `Retry-After: 5`, `Cache-Control: no-store`, `path="/api/v1/ready"`, and generic message exposing ZERO internal dependency names or topology!
5. **AI Usage Fail-Closed Startup Properties (`com.talentgraph.ai.aiusage.config.AiBudgetProperties`):**
   - Binds `app.ai.provider-mode` (default `mock`), `app.ai.paid-dispatch-enabled` (default `false`), `app.ai.lifetime-cap-usd` (default `10.000000`, `BigDecimal`), `app.ai.extraction-model` (`gpt-4o-mini`), `app.ai.embedding-model` (`text-embedding-3-small`), `app.ai.embedding-dimensions` (`1536`).
   - Enforces startup invariant (fail-closed validation): `lifetimeCapUsd` must be `> 0` and `<= 10.000000` (hard project cap), `providerMode` must be `mock` or `openai`, and `paidDispatchEnabled=true` is rejected when `providerMode=mock`! Zero network/provider calls exist in `TG-012`.
6. **Configuration Profiles (`backend/src/main/resources/`):**
   - `application.yml` (safe env-var defaults matching `.env.example`; `spring.web.resources.add-mappings: false` so unknown URLs return JSON `404 NOT_FOUND` instead of Whitelabel HTML; `server.error.include-stacktrace: never`; `server.error.include-message: never`; structured log pattern including `%X{correlationId}`).
   - `application-local.yml` and `application-test.yml` (zero secrets).
7. **Automated Tests (`backend/src/test/java/com/talentgraph/ai/`):**
   - Context startup test (`TalentGraphApplicationTests`).
   - Web/MockMvc tests (`HealthAndErrorContractWebTest`):
     - `GET /api/v1/health` → `200 {"status":"UP"}`, `X-Correlation-Id` UUID, security headers, no extra topology keys.
     - `GET /api/v1/ready` healthy → `200 {"status":"READY"}`, no extra topology keys.
     - `GET /api/v1/ready` unhealthy (mocked/overridden `ReadinessIndicator` returning `false`) → `503`, `Cache-Control: no-store`, `Retry-After: 5`, exact `TG-006` error JSON (`TEMPORARILY_UNAVAILABLE`, `retryable=true`, `path="/api/v1/ready"`, UUID `correlationId`, UTC `Z` `timestamp`, no internal indicator name leaked).
     - Unknown route `GET /api/v1/unknown-resource` → `404 NOT_FOUND` JSON envelope, `Cache-Control: no-store`, no HTML.
     - Test-only probe controller (`src/test/java`) verifying:
       - Unknown JSON property → `400 INVALID_REQUEST`, `Cache-Control: no-store`
       - Bean validation error → `422 INVALID_VALUE` with `fieldErrors[{field, code}]` and zero reflection of offending raw value!
       - Route template returned in `path` (e.g. `/api/v1/test-probe/{id}` rather than leaking raw path parameter values!)
     - CORS preflight (`OPTIONS /api/v1/health`): allowed origin `http://localhost:5173` gets exact allowed/exposed headers (`Authorization, Content-Type, Idempotency-Key, If-Match, X-Profile-Id` / `ETag, Retry-After, X-Correlation-Id`) and credentials; foreign origin `https://evil.example` is rejected (`403`).
   - Unit tests (`AiBudgetPropertiesTest`, `ModularMonolithStructureTest`): verify default fail-closed mock/budget settings, rejection of cap > `10.000000` or invalid `paidDispatchEnabled=true` in `mock` mode, wildcard CORS rejection, and presence of all 7 module packages.

## 7. Out of Scope
- PostgreSQL driver, JPA entities, Flyway migrations (`TG-014`), Dockerfiles/Compose (`TG-015`), Spring Security/JWT/Argon2id (`TG-016`), GitHub Actions CI (`TG-017`), React frontend (`TG-013`), or any domain CRUD endpoints (`TG-018`+).
- Enabling paid AI dispatch or spending > `USD 0`.
- Touching `main` branch, adding Git remotes, or executing `git push`.

## 8. Technical Requirements
1. Must compile and pass all tests cleanly using Java 21 (`JAVA_HOME=C:\Users\Hi\.jdk\jdk-21.0.13+9`) and Maven `3.9.16` (`mvn.cmd -o test` offline AND `mvn.cmd test`!).
2. Zero compiler warnings on project sources, zero skipped/disabled tests, zero secrets/personal emails anywhere in `backend/` or docs.
3. All 10 Phase 1 immutable baseline & historical hashes remain byte-for-byte unchanged!

## 9. Implementation Strategy
1. Verify `TG-011/REVIEW-REPORT.md` (`REVIEW_PASS`) and close `TG-011` as delegated `ACCEPTED` (`11/58`, Phase 2 `1/7`) across `ACCEPTANCE-LOG.md`, `TASK-BOARD.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md` (summary line only).
2. Scaffold `backend/pom.xml`, 7-module modular monolith packages, shared kernel (`ApiErrorCode`, `ApiErrorResponse`, `GlobalExceptionHandler`, `CorrelationIdFilter`, `SecurityHeadersFilter`, `CorsConfig`, `JacksonConfig`, `ReadinessIndicator`/`ReadinessService`), `identity` `HealthController`, `aiusage` `AiBudgetProperties`, and `application*.yml`.
3. Write comprehensive unit + MockMvc tests covering every wire, CORS, readiness-failure, unknown-field, validation, and budget-guard scenario.
4. Run Maven tests (`mvn.cmd -o test` with `JAVA_HOME=C:\Users\Hi\.jdk\jdk-21.0.13+9`) plus static hygiene/baseline verification script (checking 6/6 Phase 1 SHA-256 digests, local Markdown links, zero secrets/personal emails, and `11/58` distinct accepted tasks).
5. Write `docs/coordination/tasks/TG-012/IMPLEMENTATION-REPORT.md` with exact reproduction command, observed Maven test output, file inventory, and `NOT_VERIFIED` boundaries (live PostgreSQL `TG-014`, JWT/RBAC `TG-016`, Docker `TG-015`, CI `TG-017`, load/latency `TG-050`).
6. Synchronize `WORKFLOW-STATUS.md` (`READY_FOR_REVIEW` for `TG-012 v0.1.0`), `TASK-BOARD.md` (`TG-012 IN_REVIEW`), `ACCEPTANCE-LOG.md` (`TG-012 v0.1.0 AUTHORIZED`, `IMPLEMENTATION_COMPLETE`, `IN_REVIEW`; keep accepted count `11/58`), `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md` (`USD 0`), `KNOWLEDGE-BASE.md`, and `INTERVIEW-HANDBOOK.md` (`>= 4` Vietnamese Spring Boot modular monolith / error envelope / readiness / CORS interview Q&As with English technical terms). Do NOT attempt `.git` writes; stop at `READY_FOR_REVIEW` so Antigravity can independently run `mvn.cmd clean test`, verify live boot, review code, and commit on `feature/TG-012-spring-boot-setup`.

## 10. Expected Deliverables
1. Closure of `TG-011 v0.1.0` to delegated `ACCEPTED` (`11/58`, Phase 2 `1/7`).
2. Working Java 21 / Spring Boot 3.5.16 backend under `backend/` with 7 module packages, `/api/v1/health`, `/api/v1/ready`, global `TG-006` error envelope, CORS/security/correlation filters, and fail-closed `AiBudgetProperties`.
3. Passing automated JUnit 5 + MockMvc test suite (`mvn.cmd -o test` exit `0`).
4. `docs/coordination/tasks/TG-012/IMPLEMENTATION-REPORT.md` + synchronized tracking & knowledge docs.

## 11. File Ownership
- **Antigravity (Technical Lead / Reviewer / Release Manager):** Owns `docs/coordination/tasks/TG-012/TASK-BRIEF.md`, `docs/coordination/tasks/TG-012/REVIEW-REPORT.md`, independent `mvn.cmd` & runtime verification, and local-only `.git` operations on `feature/TG-012-spring-boot-setup`.
- **Codex (Implementation Engineer):** Owns all files under `backend/`, `docs/coordination/tasks/TG-012/IMPLEMENTATION-REPORT.md`, and synchronized tracking/knowledge files.
- **Prohibited Changes:** Must NOT modify accepted `TG-001`–`TG-010` baselines, historical archive files, or prior `TASK-BRIEF.md`/`REVIEW-REPORT.md` files. Must NOT write to `.git/` or scaffold `frontend/`.

## 12. Acceptance Criteria
1. **Clean Reproducible Build & Tests:** `mvn.cmd -o test` (Java 21) compiles cleanly and passes 100% of unit and MockMvc tests with zero failures or skipped tests.
2. **Exact `TG-006` Health & Error Contract:** `/api/v1/health` returns `200 {"status":"UP"}`; `/api/v1/ready` returns `200 {"status":"READY"}` or `503 TEMPORARILY_UNAVAILABLE` with `Retry-After` and `Cache-Control: no-store`; unknown JSON fields return `400 INVALID_REQUEST`; validation failures return `422 INVALID_VALUE` without echoing raw values; unknown URLs return `404 NOT_FOUND` JSON (no HTML); `path` uses route templates.
3. **Exact 7-Module Modular Monolith & Security Defaults:** All 7 module packages exist with ownership contracts; CORS enforces explicit origin + exact `TG-008` headers (rejecting wildcard `*`); security headers & UUID `X-Correlation-Id` applied consistently; `AiBudgetProperties` fails closed on invalid cap or mock paid dispatch.
4. **Hygiene & Governance:** `TG-011` accurately closed at `11/58`; all Phase 1 hashes immutable; zero secrets/personal emails; `USD 0` spend; honest `NOT_VERIFIED` runtime labels; `>= 4` Vietnamese interview Q&As added.

## 13. Testing Requirements
- **Required Automated Tests (`mvn.cmd -o test`):** Context load, `/health` 200, `/ready` 200 & unhealthy 503, unknown route 404 JSON, unknown JSON property 400, bean validation 422 without raw-value echo, route template in `path`, CORS allowed vs blocked origin, security headers + `X-Correlation-Id`, `AiBudgetProperties` defaults & fail-closed boundaries, 7-module structure check.
- **Independent Runtime Check (Antigravity during review):** Antigravity will independently run `mvn.cmd clean test` and inspect live Spring Boot startup + HTTP responses on localhost.
- **Deferred Checks (`NOT_VERIFIED`):** Database connectivity (`TG-014`), Docker Compose (`TG-015`), JWT/Argon2id/RBAC (`TG-016`), GitHub Actions CI (`TG-017`), load benchmarks (`TG-050`).

## 14. Security Considerations
- Zero stack traces, exception messages, internal dependency names, or offending raw input values in HTTP error responses.
- `Cache-Control: no-store` on all error responses; strict origin allowlist on CORS with `allowCredentials=true` (fail startup on `*`).
- Fail-closed AI budget config (`mock` default, `paidDispatchEnabled=false`, cap `<= 10.000000`).

## 15. Budget Constraints
- **Hard Total Project Cap:** `USD 10.00` lifetime across all 58 tasks.
- **Approved & Actual Spend for `TG-012`:** `USD 0.00`.

## 16. Risks and Trade-offs
1. **Deferring Spring Security & JPA until `TG-016` and `TG-014`:** Keeps `TG-012` bootable without PostgreSQL (important while Docker Desktop installation awaits separate PO approval!) and avoids stubbed half-auth code; `ReadinessIndicator` SPI lets `TG-014` plug in DB/journal checks cleanly.
2. **Offline Maven Cache (`3.5.16`):** Using Spring Boot `3.5.16` (already cached in `~/.m2/repository`) lets Codex execute real `mvn.cmd -o test` verification inside its network-restricted sandbox.

## 17. Knowledge Transfer Requirements
In `docs/coordination/tasks/TG-012/IMPLEMENTATION-REPORT.md` and `docs/INTERVIEW-HANDBOOK.md` (Vietnamese with English technical terms), explain:
1. Why `/api/v1/health` (liveness) and `/api/v1/ready` (readiness) are separated and why neither leaks internal topology.
2. Why `FAIL_ON_UNKNOWN_PROPERTIES=true`, route-template `path`, sanitized `fieldErrors`, and `Cache-Control: no-store` harden REST APIs from day one.
3. Why `CorrelationIdFilter` cleans up SLF4J MDC in a `finally` block (preventing thread-pool correlation bleed across Tomcat requests).
4. At least 4 concrete Vietnamese Spring Boot engineering interview Q&As with English technical terms.

## 18. Definition of Done
`TG-012` transitions to delegated **`ACCEPTED`** (`12/58`, Phase 2 `2/7`) ONLY when:
1. `TG-011` is closed as delegated `ACCEPTED` (`11/58`).
2. `backend/` builds and passes all unit + MockMvc tests cleanly under Java 21 (`mvn.cmd -o test` and Antigravity's independent `mvn.cmd clean test`).
3. Antigravity independently reviews source code, verifies live HTTP responses and baseline integrity, records local commit(s) on `feature/TG-012-spring-boot-setup`, and issues **`REVIEW_PASS`** in `docs/coordination/tasks/TG-012/REVIEW-REPORT.md`.

## 19. Authorization (`Full Autonomous Development — Final Acceptance Only`)
Authorized under Product Owner **Bùi Võ Duy Vũ**'s **`Full Autonomous Development — Final Acceptance Only`** authorization (`2026-11-30 08:41 AM`) at `USD 0` incremental cost with zero exception triggers (no Docker installation, no paid spend, no remotes/pushes/merges to `main`).

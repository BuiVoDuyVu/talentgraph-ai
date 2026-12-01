# TASK-BRIEF — TG-016: Authentication & RBAC

## 1. Task ID & Version
- **Task ID:** `TG-016` — Authentication & RBAC (Phase 2, Milestone `M2.2 Security & CI`)
- **Brief Version:** `v1.0.0` (`2026-12-01`)
- **Authorization:** Standing roadmap authorization under **`Full Autonomous Development — Final Acceptance Only`** (incremental cost `USD 0.00`).
- **Active Branch:** `feature/TG-016-auth-rbac` (branched off accepted `TG-015` head `4eec188c4688c21ecee56d91ea175983aab7b648`).

## 2. Objective
Implement the complete, production-hardened **Identity, Session Lifecycle, and RBAC foundation** across the Spring Boot 3.5 modular monolith (`com.talentgraph.ai.identity` + `com.talentgraph.ai.shared`) and the React 18 TypeScript SPA (`P3` `/auth` + in-memory session context + role-aware shell) strictly conforming to [API-CONTRACT.md](../../../api/API-CONTRACT.md) (`TG-006 v0.2.0`), [SECURITY-PRIVACY-DESIGN.md](../../../security/SECURITY-PRIVACY-DESIGN.md) (`TG-008 v0.2.0`), [DATABASE-DESIGN.md](../../../architecture/DATABASE-DESIGN.md) (`TG-005 v0.2.0`), [PERMISSION-MATRIX.md](../../../requirements/PERMISSION-MATRIX.md) (`TG-003 v0.1.1`), and [UI-UX-SPEC.md](../../../design/UI-UX-SPEC.md) (`TG-010 v0.1.0`), verified by both unit/MockMvc tests and live PostgreSQL 18 integration tests including concurrency races.

## 3. Prerequisites
- Phase 1 (`10/10`) and Phase 2 M2.1 (`TG-011`–`TG-015`, `15/58` total) accepted.
- Local PostgreSQL `18.0` (`talentgraph_local` and `talentgraph_test` with `pgvector 0.8.7` and Flyway `V1`–`V6`) and Docker Compose stack (`TG-015`) verified.
- Note on Maven dependencies: `spring-boot-starter-security`, `spring-security-test`, and `org.bouncycastle:bcprov-jdk18on` are not yet in the offline `~/.m2` cache; online Maven resolution is authorized at `USD 0.00` during `TG-016` build/verification.

## 4. Exact Scope & Technical Requirements

### 4.1 Backend Identity & Security (`backend/`)
1. **Dependencies (`backend/pom.xml`):**
   - Add `org.springframework.boot:spring-boot-starter-security`, `org.bouncycastle:bcprov-jdk18on` (for Argon2id v19), and `org.springframework.security:spring-security-test` (`test` scope).
   - Implement compact JWS `EdDSA` (`Ed25519`) signing and verification using **standard JDK 21 JCA (`KeyPairGenerator`/`KeyFactory`/`Signature` with `"Ed25519"`)** + Jackson `ObjectMapper` (minimizing external crypto dependency surface and avoiding unpinned JWT libraries).
2. **Password Policy & Bounded Argon2id Pool (`TG-008`):**
   - Registration accepts strictly `Credentials = {login: string(3..128), password: string(1..256)}` with unknown fields rejected (`400 INVALID_REQUEST`, e.g., supplying `role`, `enabled`, or `accountId`).
   - Canonicalize `login` (`lower(btrim(login))`), require 3–128 characters, reject control characters and disallow real personal email patterns unless ending in `.invalid` (or synthetic handle pattern `^[a-z0-9][a-z0-9._@-]{2,127}$` rejecting non-`.invalid` `@` domains).
   - Enforce `12..256` Unicode code points (`password.codePointCount(0, password.length())`) on registration; preserve exact UTF-8 bytes without trimming, normalization, truncation, or echoing in logs/errors.
   - Hash with **Argon2id v19**, `64 MiB` (`65536 KiB`), `3` iterations, parallelism `1`, `16`-byte random salt, `32`-byte output (PHC string format storing parameters; upgrade digest on successful sign-in if parameters differ).
   - Guard all Argon2id operations with a **non-blocking 2-slot semaphore** (`tryAcquire()`): when both slots are occupied, immediately fail fast with `503 TEMPORARILY_UNAVAILABLE` + `Retry-After` header BEFORE allocating hash memory or queuing servlet threads.
   - Missing login on sign-in executes a real dummy Argon2id hash at identical cost (`64 MiB / 3 / 1`) to neutralize account-existence timing leaks.
   - Include a live measurement test/benchmark recording Argon2id `64 MiB / 3 / 1` execution latency and peak memory impact in `IMPLEMENTATION-REPORT.md`.
3. **Ed25519 JWT Access Token & Live DB Session Recheck (`TG-008`):**
   - Mint signed `Ed25519` JWTs with `15`-minute TTL (capped at the session's original `expires_at`).
   - Require pinned header `alg = "EdDSA"`, known local `kid` (reject `none`, `HS*`, `RS*`, unknown `kid`, `jwk`, `jku`, `x5u`, `crit`), exact `iss`, `aud`, valid signature, `exp` (bounded `<= 30s` clock skew), `sub` (`accountId`), `sid` (`sessionId`), `epoch` (`session_epoch`), and `role`.
   - Load signing/verification keys from env/properties (`app.auth.jwt.*`) with support for multiple verification `kid`s (for key rotation); allow auto-generated ephemeral in-memory Ed25519 keypair ONLY in `local`/`test`/`postgres-it` profiles when env is unset, and NEVER commit private keys to Git or `.env*.example`.
   - On every protected request, perform an indexed live PostgreSQL check joining `session(id = sid, account_id = sub)` to `account(id = sub)` verifying:
     - `session.revoked_at IS NULL`
     - `session.expires_at > clock_timestamp()`
     - `account.enabled = TRUE`
     - `session.epoch_at_issue = account.session_epoch`
     - `jwt.epoch = account.session_epoch`
     - `jwt.role = account.role`
   - Any DB exception/uncertainty during auth verification MUST fail closed with `503 TEMPORARILY_UNAVAILABLE` + `Retry-After` (never fall back to trusting JWT claims alone).
4. **Single-Use Rotating Refresh Cookie & CSRF / Origin Defense (`TG-008`):**
   - Generate `32` cryptorandom bytes per session; store strictly lowercase hex `SHA-256` in `session.verifier_digest`.
   - Cookie attributes: `HttpOnly`, `SameSite=Strict`, `Path=/api/v1/auth/sessions/refresh`, no `Domain`, `Max-Age` capped at remaining seconds until original 7-day absolute session deadline.
   - Production/default mode requires `Secure` with scoped cookie name `tg_refresh`. Explicit `local-http` dev mode (only when `CORS_ALLOWED_ORIGIN` is loopback `http://localhost:*` or `http://127.0.0.1:*` — fail startup if misconfigured with non-loopback origin!) uses separate dev cookie name `tg_dev_refresh` without `Secure`.
   - **Origin / Referer Check:** On BOTH `POST /api/v1/auth/sessions` and `POST /api/v1/auth/sessions/refresh`, verify exact configured `Origin` (or exact parsed `Referer` scheme+host+port when `Origin` is absent) BEFORE touching credentials, hashing, or rotating; reject missing, `"null"`, or mismatched origins with `403 ROLE_DENIED`.
   - **Refresh Body / Media-Type Defense:** `POST /api/v1/auth/sessions/refresh` MUST reject any request with non-empty body bytes (`400 INVALID_REQUEST`) AND reject `Content-Type` matching `application/x-www-form-urlencoded`, `multipart/form-data`, or `text/plain` (case-insensitive, ignoring parameters) even on empty requests (`415 UNSUPPORTED_MEDIA`).
   - **Atomic Rotation & Replay Detection (`TG-005` lock order):**
     - Resolve session by `SHA-256(presentedVerifier)`. Unknown digest returns generic `401 UNAUTHENTICATED` without bumping any epoch.
     - Lock **`account` (`FOR UPDATE`)** then **`session` (`FOR UPDATE`)** in canonical `TG-005` order.
     - Recheck `account.enabled`, `session.epoch_at_issue == account.session_epoch`, and `session.expires_at > clock_timestamp()`.
     - If `!account.enabled`, old epoch, or expired → return generic `401 UNAUTHENTICATED` without bumping epoch.
     - If `session.revoked_at IS NOT NULL` (recognized revoked credential in the **current live epoch** before its deadline → **proven replay**): increment `account.session_epoch = account.session_epoch + 1`, `updated_at = clock_timestamp()`, **COMMIT** invalidation before returning generic `401 UNAUTHENTICATED` (and expire cookie).
     - Otherwise revoke consumed session (`revoked_at = clock_timestamp()`), insert fresh session row with same `account_id`, `epoch_at_issue = account.session_epoch`, original `expires_at`, and fresh `verifier_digest`, **COMMIT FIRST**, then mint access token and set rotated cookie.
5. **Catalogued Identity Endpoints (`TG-006 v0.2.0`):**
   - `POST /api/v1/auth/registrations` (`Public`) → `201 Created` `Actor = {accountId, role}` (`CANDIDATE` only; duplicate login → generic `422 INVALID_VALUE`; `Cache-Control: no-store`).
   - `POST /api/v1/auth/sessions` (`Public` + Origin check) → `200 OK` `SessionGrant = {actor, accessToken, expiresAt}` + refresh `Set-Cookie` + `Cache-Control: no-store`.
   - `POST /api/v1/auth/sessions/refresh` (`Refresh` + Origin + empty-body + forbidden-Content-Type checks) → `200 OK` `SessionGrant` + rotated `Set-Cookie` + `Cache-Control: no-store`.
   - `DELETE /api/v1/auth/sessions/current` (`Session`) → locks `account` (`FOR SHARE`) → `session` (`FOR UPDATE`), revokes current `sid`, commits, expires refresh cookie (`Max-Age=0` at `Path=/api/v1/auth/sessions/refresh`), returns `204 No Content` + `Cache-Control: no-store`.
   - `GET /api/v1/me` (`Session`) → `200 OK` `Actor = {accountId, role}` + `Cache-Control: no-store`.
6. **Spring Security Chain, `A1` Ordering (`401→403→409→404`), Rate Limiting & Last-Admin Guard:**
   - Default-deny stateless `SecurityFilterChain`; public allowlist strictly `GET /api/v1/health`, `GET /api/v1/ready`, `POST /api/v1/auth/registrations`, `POST /api/v1/auth/sessions`, `POST /api/v1/auth/sessions/refresh`, and CORS `OPTIONS /api/v1/**` (preserve `CorsConfig` explicit origins & headers).
   - Map `TG-006` route role guards (`A1`: `401` before `403` before lookup):
     - `/api/v1/admin/**` → `ADMIN`
     - `/api/v1/me/companies`, `/api/v1/companies` (`POST`), `/api/v1/companies/{companyId}` (`PATCH`), `/api/v1/companies/{companyId}/**` → `RECRUITER` (keeping public `GET /api/v1/companies/{companyId}` open per `TG-006`)
     - `/api/v1/profile`, `/api/v1/profile/**`, `/api/v1/cleanups`, `/api/v1/cleanups/**`, `/api/v1/saved-jobs`, `/api/v1/saved-jobs/**`, `/api/v1/resumes`, `/api/v1/resumes/**`, `/api/v1/processing-jobs/**`, `/api/v1/search/jobs`, `/api/v1/recommendations/**`, `/api/v1/me/applications`, `/api/v1/me/applications/**`, `/api/v1/me/dashboard`, `POST /api/v1/jobs/*/applications` → `CANDIDATE`
     - Public browse (`GET /api/v1/jobs`, `GET /api/v1/jobs/{jobId}`, `GET /api/v1/companies/{companyId}`) → `Public`
   - All security errors (`401`, `403`, `429`, `503`) emit canonical `ApiErrorResponse` JSON (`Cache-Control: no-store`, `X-Correlation-Id`, route template path, zero sensitive values or stack traces).
   - Per-instance bounded token-bucket rate limiter (`TG-008` line 115): Auth `10/min` per source + `5/min` per pseudonymized login on sign-in, general API `120/min` per account or anonymous source; `429 RATE_LIMITED` + rounded-up `Retry-After`; bounded map with 10-minute idle expiry and fail-closed capacity guard; loopback `/api/v1/health` & `/api/v1/ready` excluded without trusting caller-supplied headers.
   - **Offline Privileged Provisioning & Last-Enabled-Admin Lock (`TG-008`):** Implement `AdminPopulationGuard` / `IdentityProvisioningService` acquiring the single shared PostgreSQL transaction advisory lock (`pg_advisory_xact_lock`) BEFORE any account row lock on every path that creates, disables, or demotes an `ADMIN` account (including offline synthetic bootstrap/seed); reject disabling/demoting the final enabled `ADMIN` with `409 INVALID_STATE`. Never expose any HTTP privilege-provisioning or impersonation endpoint.
   - Update `docker-compose.yml` & `.env.example` / `.env.docker.example` if any new optional `AUTH_*` env vars are introduced (keeping all defaults safe for local dev/Compose and zero real secrets!).

### 4.2 Frontend Auth Experience (`frontend/`)
1. **In-Memory Auth State & Single-Flight Refresh (`frontend/src/features/auth/`):**
   - Store `accessToken` and `actor` (`{accountId, role}`) strictly in React/JS memory — NEVER in `localStorage`, `sessionStorage`, or non-HttpOnly cookies.
   - Implement single-flight `refreshSession()` deduplicating concurrent `POST /api/v1/auth/sessions/refresh` calls (sending empty body, no `Content-Type` header, `credentials: 'include'`); clear private auth state and redirect to `/auth` on `401`.
2. **`P3` Account Access Page (`/auth`) & Shell Integration (`AppShell.tsx`, `WorkspaceRoutes.tsx`):**
   - Implement accessible Sign In (`POST /api/v1/auth/sessions`) and Candidate Registration (`POST /api/v1/auth/registrations`) views using the approved `TG-010` design tokens and UI primitives (`Card`, `Button`, `AlertBanner`, `StatusBadge`, `TechnicalDetailsDrawer`).
   - Display prominent **"Synthetic data only"** notice; enforce client-side password length guidance (`12–256` code points) without trimming password bytes; surface `aria-invalid`, linked field errors (`422`), `role="alert"` on failures, `aria-busy` submit locking, and server-resolved redirect (`/candidate`, `/recruiter`, `/admin`) after sign-in.
   - Show authenticated actor role indicator and **Sign out** (`DELETE /api/v1/auth/sessions/current`) button in `AppShell`; gate `/candidate`, `/recruiter`, `/admin` views with clean guest/wrong-role UX without disclosing private data.
3. **Frontend Tests:** Add Vitest + React Testing Library tests covering registration, sign-in, error/field-error handling, single-flight refresh, sign-out, wrong-role route boundary, and asserting zero `localStorage`/`sessionStorage` token persistence.

### 4.3 Verification Suite & Documentation
- **Unit & MockMvc Tests (`mvn.cmd test`):** Cover Argon2id 2-slot saturation `503` + `Retry-After`, Argon2id `64 MiB / 3 / 1` latency/memory benchmark, Ed25519 JWT pinning (`none`/`HS256`/unknown `kid`/expired/bad `iss`/`aud`), Origin/Referer & refresh body/Content-Type checks, rate-limit `429` + `Retry-After`, unknown field `400`, and existing `TG-012`/`TG-014` tests (`HealthAndErrorContractWebTest` & `ModularMonolithStructureTest` remain `PASS`).
- **Live PostgreSQL 18 Integration Tests (`@Tag("postgres-it")`, `AuthAndRbacIT.java`):**
  1. Candidate registration (`201`, duplicate generic `422`, privileged field `role` → `400`, short password `<12` → `422`, exact UTF-8 leading/trailing spaces preserved).
  2. Sign-in (`200`, `Set-Cookie` attributes, unknown login dummy hash `401`, disabled account `401`, missing/foreign `Origin` → `403`).
  3. Live DB recheck (`GET /api/v1/me` `200`, immediate `401` after `DELETE /api/v1/auth/sessions/current`, immediate `401` after account disable or `session_epoch` bump).
  4. Refresh rotation (`200`, 7-day absolute expiry cap preserved, **replay of revoked cookie** commits `session_epoch + 1` & returns `401` invalidating rotated session too, unknown cookie bytes return `401` without bumping epoch).
  5. **Concurrent refresh race (`TG-008` STRIDE Spoofing):** two simultaneous refresh requests using the same live cookie → serialized consumption, loser triggers replay invalidation, zero `500` errors.
  6. **Concurrent last-admin disable race (`TG-008` STRIDE Elevation of Privilege):** two concurrent disables against 2 enabled admins → transaction advisory lock serializes them, exactly 1 succeeds, final enabled admin protected with `409 INVALID_STATE`.
  7. **`A1` & RBAC negative matrix (`AC-01b`, `NFR-01`):** anonymous → `401`; wrong role (`CANDIDATE`→admin/company, `RECRUITER`→admin/profile, `ADMIN`→profile/company) → `403 ROLE_DENIED`.
- **Static Verifier & Docs:**
  - `docs/coordination/tasks/TG-016/verify.py`: verifies frozen SHA-256 (`6/6`), archive digests (`4/4`), Markdown links/anchors, zero secrets/unexpected emails, board (`58/58` single-token) & acceptance log (`15/58` before acceptance), zero `localStorage`/`sessionStorage` token storage in `frontend/src`, and `TG-016` artifacts.
  - `docs/coordination/tasks/TG-016/IMPLEMENTATION-REPORT.md` (`v0.1.0`, `READY_FOR_REVIEW`, including Argon2id latency/memory measurement and negative-test coverage map), `docs/TASK-BOARD.md` (`TG-016` = `IN_REVIEW`), `docs/coordination/WORKFLOW-STATUS.md`, `docs/product/ACCEPTANCE-LOG.md` (`TG-016 v0.1.0 AUTHORIZED`, `IMPLEMENTATION_COMPLETE`, `IN_REVIEW`; keep accepted count `15/58`), `docs/CHANGE-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/BUDGET-TRACKER.md` (`USD 0.00`), `docs/KNOWLEDGE-BASE.md`, and `docs/INTERVIEW-HANDBOOK.md` (`>= 4` Vietnamese Q&As on Argon2id saturation, Ed25519 pinning, refresh cookie rotation/replay/CSRF, live DB session recheck & advisory-lock last-admin protection).

## 5. Out of Scope
- Profile CRUD / fact provenance / admin account HTTP endpoints (`TG-018`), company/job endpoints (`TG-019`), GitHub Actions CI (`TG-017`), RabbitMQ/Redis (`TG-044`/`TG-046`), OAuth/social login, or any paid API calls (`USD 0.00`).
- Modifying frozen Phase 1 baselines (`TG-001`–`TG-010`) or pushing to remotes.

## 6. Mandatory Acceptance & Quality Gates (Before `REVIEW_PASS`)
1. `python -I -B docs/coordination/tasks/TG-016/verify.py` exits `0`.
2. Backend compile + unit/MockMvc suite (`mvn.cmd test`) passes `100%` (`0` failures, `0` skipped).
3. Live PostgreSQL 18 integration suite (`mvn.cmd test '-Dgroups=postgres-it' '-Dtest.excludedGroups='`) passes `100%` (both `PostgresSchemaAndFlywayIT` and `AuthAndRbacIT`, including concurrent refresh race and last-admin advisory-lock race).
4. Frontend `npm.cmd run typecheck`, `npm.cmd test`, and `npm.cmd run build` pass `100%`.
5. `docker compose --env-file .env.docker.example config --quiet` exits `0` (Compose stack compatibility preserved).
6. Zero secrets/private keys committed, `USD 0.00` incremental spend, and zero open `CRITICAL`/`HIGH`/`MEDIUM` review findings.

## 7. File Ownership
- **Antigravity:** Owns `TG-016/TASK-BRIEF.md`, `TG-016/REVIEW-REPORT.md`, independent Maven/PostgreSQL 18/Vitest/Compose verification, and local `.git` commits on `feature/TG-016-auth-rbac`.
- **Codex:** Owns `backend/`, `frontend/`, optional Compose/env template updates, `TG-016/verify.py`, `TG-016/IMPLEMENTATION-REPORT.md`, and synchronized tracking/knowledge docs.

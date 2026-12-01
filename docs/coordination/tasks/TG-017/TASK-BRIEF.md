# TASK-BRIEF — TG-017: CI Pipeline & Phase 2 Intermediate Technical Demo #1

## 1. Task ID & Version
- **Task ID:** `TG-017` — CI Pipeline (Phase 2, Milestone `M2.2 Security & CI`, Phase 2 Exit Gate & Intermediate Technical Demo #1)
- **Brief Version:** `v1.0.0` (`2026-12-01`)
- **Authorization:** Standing roadmap authorization under **`Full Autonomous Development — Final Acceptance Only`** (incremental cost `USD 0.00`).
- **Active Branch:** `feature/TG-017-ci-pipeline` (branched off accepted `TG-016` head on `feature/TG-016-auth-rbac`).

## 2. Objective
Deliver a reproducible, least-privilege, zero-cost **GitHub Actions CI pipeline** (`.github/workflows/ci.yml`), a strict `.gitleaks.toml` configuration, PostgreSQL 16+ CI compatibility alignment for `AuthAndRbacIT`, NFR-08 redacted-telemetry / mock-AI enforcement verification, and the **Phase 2 Intermediate Technical Demo #1** walkthrough/evidence scaffold demonstrating the complete local foundation (PostgreSQL + Flyway + Spring Boot Auth/RBAC + React SPA + Nginx Compose proxy) with `AI_PROVIDER_MODE=mock` and `USD 0.00` spend.

## 3. Prerequisites
- Phase 1 (`10/10`) and Phase 2 `TG-011`–`TG-016` (`16/58` total, Phase 2 `6/7`) accepted.
- Local tools available for independent CI-parity validation on Windows: Java 21, Maven 3.9.16, Node 24.20.0, PostgreSQL 18.0 + `pgvector 0.8.7`, Docker Desktop 4.100.1 (`Docker 29.10.1`, `Compose v5.8.1`), `Gitleaks 8.30.1`, `Trivy 0.76.2`, Python 3.

## 4. Exact Scope & Technical Requirements

### 4.1 GitHub Actions CI Workflow (`.github/workflows/ci.yml`)
1. **Triggers, Permissions & Zero-Paid-AI Invariants:**
   - Trigger on `push` (`main`, `feature/**`) and `pull_request` (`main`).
   - Top-level least-privilege `permissions: contents: read` and `concurrency` group cancelling stale runs per ref.
   - Workflow-level `env`: `AI_PROVIDER_MODE: mock`, `AI_PAID_DISPATCH_ENABLED: "false"`, `AI_LIFETIME_CAP_USD: "10.000000"`, `OPENAI_API_KEY: ""`.
   - Include an explicit fail-closed guard step verifying `AI_PROVIDER_MODE == "mock"`, `AI_PAID_DISPATCH_ENABLED == "false"`, and `OPENAI_API_KEY` is empty (never reading any GitHub secret for OpenAI in CI).
2. **Job `governance-and-secrets`:**
   - `actions/checkout` (`fetch-depth: 0`), Python 3.12.
   - Run `python -I -B docs/coordination/tasks/TG-017/verify.py` (frozen Phase 1 SHA-256 `6/6`, historical archive `4/4`, Markdown links/anchors, credential-pattern scan, board/log consistency, CI policy checks).
   - Run `python -I -B scripts/automation/test_scheduler.py` (isolated scheduler regression).
   - Run Gitleaks (`gitleaks detect --source . --config .gitleaks.toml --no-banner` or official pinned Gitleaks action/binary) confirming `0` leaks.
3. **Job `backend-verify` (Unit, MockMvc, Live PostgreSQL 16 + `pgvector` Integration & NFR-08 Redaction):**
   - Service container: `pgvector/pgvector:pg16` with `POSTGRES_DB=talentgraph_test`, ephemeral CI-only credentials (never real/production secrets), healthcheck via `pg_isready`, bound strictly on loopback runner service port `5432`.
   - Bootstrap `talentgraph_migrator` & `talentgraph_app` roles + `CREATE EXTENSION IF NOT EXISTS vector;` in `talentgraph_test` using `infra/postgres/init-docker-postgres.sh` (or parameterized `psql` using CI-only env vars).
   - Setup Java 21 (`temurin`, Maven cache).
   - Execute `mvn -B test` (unit + MockMvc suite) and `mvn -B test -Dgroups=postgres-it -Dtest.excludedGroups=` (live `PostgresSchemaAndFlywayIT` + `AuthAndRbacIT`) capturing test logs, followed by an explicit **NFR-08 telemetry redaction check** asserting the captured backend logs contain structured `correlationId=` lines and ZERO leaked test passwords, Bearer JWT signatures, or refresh cookie secrets!
4. **Job `frontend-verify`:**
   - Setup Node 22 (npm cache), working directory `frontend/`.
   - Run `npm ci`, `npm run typecheck`, `npm test`, and `npm run build`.
5. **Job `compose-and-security-config`:**
   - Validate `docker compose --env-file .env.docker.example config --quiet`.
   - Run Trivy config scan (`trivy config --severity HIGH,CRITICAL --exit-code 1 backend/Dockerfile frontend/Dockerfile`) and build check (`COMPOSE_BAKE=false docker compose --env-file .env.docker.example build`) verifying both multi-stage images compile cleanly with zero secrets.
   - Pin all GitHub Actions references explicitly (major/minor version tags or SHAs — no `@main` or `@master`).

### 4.2 Strict `.gitleaks.toml` & `AuthAndRbacIT` PostgreSQL 16+ Alignment
1. **`.gitleaks.toml`:**
   - Extend default Gitleaks ruleset (`[extend] useDefault = true`).
   - Add strictly scoped allowlist rules ONLY for:
     - The exact 6 frozen Phase 1 SHA-256 document baseline hashes and 4 historical archive SHA-256 hashes inside `docs/coordination/tasks/TG-*/verify.py` (narrowly scoped by path regex `docs/coordination/tasks/TG-[0-9]{3}/verify\.py` and exact SHA-256 hex allowlist, NEVER allowlisting arbitrary secrets!).
     - Placeholder tokens `CHANGE_ME_LOCAL_[A-Z0-9_]+` and synthetic email `demo@example\.invalid`.
   - Verify locally: `gitleaks dir . --config .gitleaks.toml --no-banner` exits `0` (`0` leaks) across the entire workspace!
2. **`backend/src/test/java/com/talentgraph/ai/AuthAndRbacIT.java`:**
   - Align the PostgreSQL server version assertion (`SHOW server_version_num`) with `PostgresSchemaAndFlywayIT.java` (`isGreaterThanOrEqualTo(160000)` instead of `isBetween(180000, 189999)`) per [DATABASE-DESIGN.md](../../../architecture/DATABASE-DESIGN.md) (`Target PostgreSQL 16+ with FTS and pgvector`), so the exact same `postgres-it` suite executes identically on both local Windows PostgreSQL 18 (`TG-014`) and CI/Compose `pgvector/pgvector:pg16` (`TG-015`/`TG-017`)!
   - Also add a dedicated **NFR-08 redacted log marker test** (e.g., inside `IdentityWebTest` or a new `TelemetryRedactionTest` under `backend/src/test/java/com/talentgraph/ai/`) using a marker synthetic password/Bearer token/refresh cookie across success, `401`, `403`, and `422` flows and asserting via Logback `ListAppender` that ZERO marker secrets appear in emitted log events while `correlationId` MDC cleanup holds!

### 4.3 Phase 2 Intermediate Technical Demo #1 (`docs/coordination/tasks/TG-017/DEMO-1-EVIDENCE.md`)
- Author a crisp, reproducible **Phase 2 Foundation & Access Flows Demo #1** checklist/evidence template (`docs/coordination/tasks/TG-017/DEMO-1-EVIDENCE.md`) covering:
  1. Starting the local Docker Compose foundation with `AUTH_COOKIE_MODE=local-http` and `AI_PROVIDER_MODE=mock` (`USD 0.00`).
  2. Verifying Public Job Directory (`/`), live `/api/v1/health` (`UP`) and `/api/v1/ready` (`READY`) status widget, and `Synthetic data only` badge.
  3. Registering a synthetic candidate on `/auth`, signing in, landing on `/candidate` with server-resolved `Candidate` badge, and verifying zero tokens in `localStorage`/`sessionStorage`/`document.cookie`.
  4. Navigating to `/admin` as a candidate and verifying `Access restricted` non-disclosure UX.
  5. Signing out (`DELETE /api/v1/auth/sessions/current`) and confirming immediate session revocation.
- Mark runtime browser/Compose walkthrough rows as `NOT_RUN` / `PENDING_INDEPENDENT_EXECUTION` in Codex's draft; Antigravity will execute the live Docker Compose + real browser walkthrough and record verified screenshots/results in `TG-017/REVIEW-REPORT.md`.

### 4.4 Verifier & Documentation Sync
- `docs/coordination/tasks/TG-017/verify.py`: verifies frozen Phase 1 SHA-256 (`6/6`), historical archive (`4/4`), Markdown links/anchors, workspace credential-pattern scan, `16/58` accepted tasks + `58/58` single-token board rows (`TG-017` = `IN_REVIEW`), `.github/workflows/ci.yml` structure (YAML parseable, `permissions: contents: read`, mock AI env vars, empty `OPENAI_API_KEY`, all 4 jobs, `pgvector/pgvector:pg16` service, no unpinned `@main`/`@master` actions), `.gitleaks.toml` presence and narrow allowlist, `AuthAndRbacIT` `160000` check, `DEMO-1-EVIDENCE.md`, and `TG-017` versioned events.
- Update `README.md` (document CI pipeline & Phase 2 foundation gate), `docs/coordination/tasks/TG-017/IMPLEMENTATION-REPORT.md` (`v0.1.0`, `READY_FOR_REVIEW`), `docs/TASK-BOARD.md` (`TG-017` = `IN_REVIEW`), `docs/coordination/WORKFLOW-STATUS.md`, `docs/product/ACCEPTANCE-LOG.md` (`TG-017 v0.1.0 AUTHORIZED`, `IMPLEMENTATION_COMPLETE`, `IN_REVIEW`; keep accepted count `16/58`), `docs/CHANGE-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/BUDGET-TRACKER.md` & `docs/product/BUDGET-TRACKER.md` (`USD 0.00`), `docs/KNOWLEDGE-BASE.md`, and `docs/INTERVIEW-HANDBOOK.md` (`>= 4` Vietnamese Q&As on GitHub Actions CI, service containers, Gitleaks/Trivy shift-left, NFR-08 log redaction, and mock-AI CI invariants).

## 5. Out of Scope
- Deploying to GitHub remotes (`git push`), configuring cloud secrets, RabbitMQ/Redis CI services (`TG-044`/`TG-046`), full k6 load benchmarks (`TG-050`), OWASP ZAP DAST (`TG-048`), or backup/rollback CD pipelines (`TG-054`).
- Modifying frozen Phase 1 baselines (`TG-001`–`TG-010`) or spending `> USD 0`.

## 6. Mandatory Acceptance & Quality Gates (Before `REVIEW_PASS`)
1. `python -I -B docs/coordination/tasks/TG-017/verify.py` exits `0`.
2. `python -I -B scripts/automation/test_scheduler.py` exits `0`.
3. `gitleaks dir . --config .gitleaks.toml --no-banner` exits `0` (`0` leaks across workspace).
4. `trivy config --severity HIGH,CRITICAL --exit-code 1 backend/Dockerfile frontend/Dockerfile` exits `0` (`0` misconfigurations).
5. Backend Java 21 `mvn.cmd test` (including new NFR-08 `TelemetryRedactionTest`) and live PostgreSQL 18 `mvn.cmd -o test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` pass `100%`.
6. Frontend `npm.cmd run typecheck`, `npm.cmd test`, and `npm.cmd run build` pass `100%`.
7. **Live Phase 2 Intermediate Technical Demo #1 (Antigravity Independent Execution):**
   - Disposable Docker Compose stack (`postgres` + `backend` + `frontend`, `AUTH_COOKIE_MODE=local-http`, `AI_PROVIDER_MODE=mock`) boots `3/3 Healthy`.
   - Real browser walkthrough exercises `/` → `/auth` registration & sign-in → `/candidate` verified actor badge & zero browser storage tokens → `/admin` `Access restricted` → Sign Out revocation, with screenshots & evidence recorded in `TG-017/REVIEW-REPORT.md`, followed by clean `down -v` teardown (`LeftoverContainers=0`, `LeftoverVolumes=0`).
8. Zero secrets committed, `USD 0.00` spend, `0` open `CRITICAL`/`HIGH`/`MEDIUM` findings.

## 7. File Ownership
- **Antigravity:** Owns `TG-017/TASK-BRIEF.md`, `TG-017/REVIEW-REPORT.md`, live Docker Compose + browser Demo #1 execution, independent Maven/PostgreSQL 18/Vitest/Gitleaks/Trivy execution, and local `.git` commits on `feature/TG-017-ci-pipeline`.
- **Codex:** Owns `.github/workflows/ci.yml`, `.gitleaks.toml`, `backend/src/test/...`, `README.md`, `TG-017/DEMO-1-EVIDENCE.md`, `TG-017/verify.py`, `TG-017/IMPLEMENTATION-REPORT.md`, and synchronized tracking/knowledge docs.

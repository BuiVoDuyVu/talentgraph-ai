# TASK-BRIEF — TG-015: Local Docker Compose Environment

## 1. Task ID & Version
- **Task ID:** `TG-015` — Docker Compose (Phase 2, Milestone `M2.1 Repository & Environment`)
- **Brief Version:** `v1.0.1` (2026-12-01 — Refined per Round 1 review: run non-root Nginx on unprivileged port `8080` mapped `127.0.0.1:${FRONTEND_PORT:-5173}:8080` without custom kernel `sysctls`, and hide duplicate upstream security headers on `/api/`)
- **Authorization:** Standing roadmap authorization under **`Full Autonomous Development — Final Acceptance Only`** (incremental cost `USD 0.00`).
- **Active Branch:** `feature/TG-015-docker-compose` (branched off accepted `TG-014` head on `feature/TG-014-postgres-pgvector-flyway`).

## 2. Objective
Deliver a reproducible, secure, local-only **Docker Compose** stack (`docker-compose.yml`, multi-stage `backend/Dockerfile`, multi-stage `frontend/Dockerfile`, `infra/nginx/default.conf`, `infra/postgres/init-docker-postgres.sh`, `.dockerignore`, and placeholder-only `.env.docker.example`) that starts PostgreSQL 16 + `pgvector`, runs Flyway `V1`–`V6` via `talentgraph_migrator`, runs the Java 21 Spring Boot modular monolith via least-privilege `talentgraph_app` in `mock` AI mode, and serves the React TypeScript SPA + same-origin `/api/` reverse proxy via Nginx on loopback (`127.0.0.1`) — with zero hardcoded secrets and zero conflict with the host Windows PostgreSQL 18 service.

## 3. Prerequisites
- Phase 1 complete (`10/10` accepted, frozen SHA-256 baselines preserved).
- `TG-011` (`11/58`), `TG-012` (`12/58`), `TG-013` (`13/58`), and `TG-014` (`14/58`, Flyway `V1`–`V6` + live PostgreSQL 18 + `pgvector 0.8.7` verified) accepted.
- Host prerequisites installed: Docker Desktop `4.100.1` (`Docker 29.10.1`, `Docker Compose v5.8.1`), WSL2 `2.6.1.0`, `Gitleaks 8.30.1`, `Trivy 0.76.2`, `k6 2.4.0`.

## 4. Exact Scope & Technical Requirements
1. **Compose Topology (`docker-compose.yml`):**
   - Define internal bridge network `talentgraph-internal` and named volumes `postgres_data`, `private_storage`, `revocation_journal`.
   - **`postgres` service:**
     - Image: `pgvector/pgvector:pg16`.
     - **Internal network ONLY (ZERO published host ports)** per [SYSTEM-ARCHITECTURE.md](../../../architecture/SYSTEM-ARCHITECTURE.md) and [SECURITY-PRIVACY-DESIGN.md](../../../security/SECURITY-PRIVACY-DESIGN.md) — prevents both direct host DB exposure and port `5432` conflicts with local Windows PostgreSQL 18.
     - Mounts `infra/postgres/init-docker-postgres.sh` (read-only) into `/docker-entrypoint-initdb.d/01-init-talentgraph.sh` to create least-privilege roles `talentgraph_migrator` and `talentgraph_app` (reading credentials strictly from env vars, zero hardcoded passwords), grant schema privileges cleanly, and run `CREATE EXTENSION IF NOT EXISTS vector;` in `${POSTGRES_DB:-talentgraph_local}`.
     - Healthcheck: `pg_isready -U $${POSTGRES_SUPERUSER:-postgres} -d $${POSTGRES_DB:-talentgraph_local}` (Compose `$$` escaping).
   - **`backend` service:**
     - Multi-stage `backend/Dockerfile`: Maven/JDK 21 build stage (`maven:3.9-eclipse-temurin-21` compiling with `-DskipTests`) → slim JRE 21 runtime stage (`eclipse-temurin:21-jre-jammy` or `eclipse-temurin:21-jre-alpine` with `curl` or `wget` for healthcheck) running as **non-root `USER`** (`talentgraph`), with writable `/var/lib/talentgraph/storage` and `/var/lib/talentgraph/journal` volume mount points.
     - Port binding strictly loopback: `127.0.0.1:${SERVER_PORT:-8080}:8080`.
     - `depends_on: postgres: condition: service_healthy`.
     - Env vars: `SPRING_PROFILES_ACTIVE=local`, `POSTGRES_HOST=postgres`, `POSTGRES_PORT=5432`, `POSTGRES_DB=${POSTGRES_DB:-talentgraph_local}`, `POSTGRES_USER=${POSTGRES_USER:-talentgraph_app}`, `POSTGRES_PASSWORD=${POSTGRES_PASSWORD:?Set POSTGRES_PASSWORD}`, `POSTGRES_ADMIN_USER=${POSTGRES_ADMIN_USER:-talentgraph_migrator}`, `POSTGRES_ADMIN_PASSWORD=${POSTGRES_ADMIN_PASSWORD:?Set POSTGRES_ADMIN_PASSWORD}`, `CORS_ALLOWED_ORIGIN=http://localhost:${FRONTEND_PORT:-5173}`, `STORAGE_PROVIDER=local`, `STORAGE_LOCAL_ROOT=/var/lib/talentgraph/storage`, `REVOCATION_JOURNAL_PATH=/var/lib/talentgraph/journal/revocations.log`, `REVOCATION_JOURNAL_CHECKPOINT_PATH=/var/lib/talentgraph/journal/checkpoint.json`, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=10.000000`, `OPENAI_API_KEY=` (empty).
     - Healthcheck: probes `http://127.0.0.1:8080/api/v1/ready` returning HTTP `200`.
   - **`frontend` service:**
     - Multi-stage `frontend/Dockerfile`: `node:22-alpine` (`npm ci && npm run build`) → `nginx:1.27-alpine` serving `/usr/share/nginx/html` with `infra/nginx/default.conf` as non-root `USER nginx` on unprivileged port `8080` (no custom kernel `sysctls` required).
     - Port binding strictly loopback: `127.0.0.1:${FRONTEND_PORT:-5173}:8080`.
     - `depends_on: backend: condition: service_healthy`.
     - Healthcheck: probes `http://127.0.0.1:8080/` returning HTTP `200`.
2. **Nginx Reverse Proxy & Security Headers (`infra/nginx/default.conf`):**
   - SPA fallback (`try_files $uri $uri/ /index.html;`) for React Router paths (`/`, `/candidate`, `/recruiter`, `/admin`, `/jobs/:id`).
   - Same-origin `/api/` proxy to `http://backend:8080/api/` preserving `Host`, `X-Real-IP`, `X-Forwarded-For`, `X-Forwarded-Proto`, with request/response body dumps disabled and `client_max_body_size 11m` (aligning with 10 MiB CV cap).
   - Security headers per `TG-008 v0.2.0`: `X-Content-Type-Options: nosniff`, `Referrer-Policy: no-referrer`, `X-Frame-Options: DENY`, `Content-Security-Policy` restricting `default-src 'self'`, `script-src 'self'`, `object-src 'none'`, `base-uri 'none'`, `frame-ancestors 'none'`, `connect-src 'self'`, and `Cache-Control: no-store` on `/api/`.
3. **Configuration Hygiene (`.dockerignore`, `.env.docker.example`, `README.md`):**
   - Add `.dockerignore` excluding `.git`, `.env`, `.env.*`, `docs/`, `target/`, `node_modules/`, `dist/`, `.local-data/`, `scripts/setup/`.
   - Add `.env.docker.example` with `CHANGE_ME_LOCAL_*` placeholders only (including `POSTGRES_SUPERUSER=postgres` and `POSTGRES_SUPERUSER_PASSWORD=CHANGE_ME_LOCAL_SUPERUSER_PASSWORD`) and empty `OPENAI_API_KEY=`. Do NOT overwrite `.env` or put real credentials in `.env.example` / `.env.docker.example`.
   - Update `README.md` with clear Docker Compose startup commands and notes distinguishing local PostgreSQL 18 mode (`TG-014`) from Docker Compose mode (`TG-015`).
4. **Static Verifier & Documentation:**
   - `docs/coordination/tasks/TG-015/verify.py`: verifies `6/6` frozen Phase 1 SHA-256 + `4/4` archive digests, local Markdown links/anchors, zero secrets/personal emails across tracked workspace files (explicitly excluding gitignored `.env`, `.local-data`, `target`, `node_modules`, `dist`, `.git`), `14/58` accepted tasks + `58/58` single-token board rows, `docker-compose.yml` topology (3 services, `pgvector/pgvector:pg16`, zero host port on `postgres`, `127.0.0.1` bindings on `backend`/`frontend`, mock AI defaults, healthchecks), non-root `USER` in `backend/Dockerfile`, and `infra/nginx/default.conf` `/api/` proxy + security headers.
   - `docs/coordination/tasks/TG-015/IMPLEMENTATION-REPORT.md` (`v0.1.0`, `READY_FOR_REVIEW`), sync `TASK-BOARD.md` (`TG-015` = `IN_REVIEW`), `WORKFLOW-STATUS.md`, `ACCEPTANCE-LOG.md` (`TG-015 v0.1.0 AUTHORIZED`, `IMPLEMENTATION_COMPLETE`, `IN_REVIEW`; keep accepted count `14/58`), `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md` (`USD 0`), `KNOWLEDGE-BASE.md`, and `INTERVIEW-HANDBOOK.md` (`>= 4` Vietnamese Docker Compose / multi-stage / non-root / Nginx same-origin Q&As).

## 5. Out of Scope
- RabbitMQ (`TG-044`), Redis (`TG-046`), Prometheus/Grafana (`TG-051`), production TLS Nginx hardening (`TG-052`), Supabase Cloud deployment (`TG-053`), or authentication endpoints (`TG-016`).
- Modifying accepted Phase 1 baselines (`TG-001`–`TG-010`), spending `> USD 0`, or pushing to any remote/registry.

## 6. Mandatory Acceptance & Quality Gates (Before `REVIEW_PASS`)
1. `python -I -B docs/coordination/tasks/TG-015/verify.py` exits `0`.
2. Existing backend unit tests (`mvn.cmd -o test`, `21/21`) and frontend tests (`npm.cmd test`, `28/28`) remain `PASS`.
3. **Live Docker Compose Runtime Gate (Antigravity Independent Execution):**
   - `docker compose --env-file .env.docker.local config` (or `.env`) exits `0`.
   - `docker compose up -d --build` starts `postgres`, `backend`, and `frontend`, all 3 reaching `healthy` state.
   - Live HTTP verification via `http://127.0.0.1:5173`: `/` returns `200` SPA HTML with security headers, `/api/v1/health` returns `200 {"status":"UP"}`, `/api/v1/ready` returns `200 {"status":"READY"}` (proving `pgvector/pgvector:pg16` + Flyway `V1`–`V6` + `talentgraph_app` inside Compose), and `docker compose down -v` cleans up cleanly.
   - Zero secrets committed, `USD 0.00` incremental spend.

## 7. File Ownership
- **Antigravity:** Owns `TG-015/TASK-BRIEF.md`, `TG-015/REVIEW-REPORT.md`, independent Docker Compose/Maven/Vitest execution, and local `.git` commits on `feature/TG-015-docker-compose`.
- **Codex:** Owns `docker-compose.yml`, `.dockerignore`, `.env.docker.example`, `backend/Dockerfile`, `frontend/Dockerfile`, `infra/`, `README.md`, `TG-015/verify.py`, `TG-015/IMPLEMENTATION-REPORT.md`, and synchronized tracking/knowledge docs.

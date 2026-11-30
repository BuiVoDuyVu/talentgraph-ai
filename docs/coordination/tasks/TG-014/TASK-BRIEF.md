# TASK-BRIEF — TG-014: PostgreSQL, pgvector & Flyway Schema Foundation

## 1. Task ID
`TG-014` — PostgreSQL, `pgvector` & Flyway (Phase 2, Milestone `M2.1 Repository & Environment`)

## 2. Brief Version
`v1.0.0` (2026-11-30 — Pre-authored by Antigravity; **PAUSED AT SYSTEM-INSTALL EXCEPTION GATE until Product Owner approves/installs Docker Desktop or an approved `pgvector` PostgreSQL runtime**)

> **Exception Gate — Do NOT Execute Runtime DB Setup Before Owner Approval:**
> - Independent host checks (`2026-11-30`) verified: `docker` is **not installed**, WSL has **no Linux distro**, and local Windows `PostgreSQL 18.0` (`C:\Program Files\PostgreSQL\18`) does **not** have the `pgvector` extension (`vector.control`/`vector.dll` absent).
> - Per `AGENTS.md`, installing Docker Desktop or host PostgreSQL extensions is a **system-impacting installation** requiring explicit Product Owner approval.
> - **Once Product Owner approves/installs Docker Desktop (Free Personal, `USD 0`, providing `pgvector/pgvector:pg16` + Testcontainers):** Antigravity checks out `feature/TG-014-postgres-pgvector-flyway` off `feature/TG-013-react-setup` and activates Codex under this brief!

## 3. Objective
Implement deterministic, versioned **Flyway SQL migrations** and **Spring Boot PostgreSQL + `pgvector` integration** under `backend/` faithfully realizing all **21 logical entities**, **26 foreign-key edges**, unique/check constraints, dual revisions (`row_revision`/`content_revision`), `D1`/`D2` provenance invariants, `INSERT`-only `audit_event` role boundary + redacted view (`security_invoker = false`), `NUMERIC(14,6)` USD 10 budget ledger tables, `tsvector` FTS + `vector(1536)` embedding columns, and live PostgreSQL + revocation-journal `ReadinessIndicator` implementations — verified against a real PostgreSQL + `pgvector` instance via Testcontainers / local Docker `pgvector/pgvector:pg16`.

## 4. Business Context
`TG-014` transforms our PO-accepted `TG-005` (`DATABASE-DESIGN.md` `v0.2.0`) and `TG-008` (`SECURITY-PRIVACY-DESIGN.md` `v0.2.0`) data and security invariants into real enforced PostgreSQL constraints, migrations, least-privilege roles (`talentgraph_migrator` vs runtime `talentgraph_app`), and automated integration tests so Phase 2–7 modules build on rock-solid relational integrity.

## 5. Prerequisites
- `TG-005 v0.2.0` (`docs/architecture/DATABASE-DESIGN.md`, SHA-256 `915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378`) accepted.
- `TG-008 v0.2.0` (`docs/security/SECURITY-PRIVACY-DESIGN.md`, SHA-256 `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`) accepted.
- `TG-012` (`Spring Boot Setup`, `12/58`) and `TG-013` (`React Setup`, `13/58`) accepted.
- **Pending Exception Gate Prerequisite:** Verified working PostgreSQL 16+ with `pgvector` extension (recommended: **Docker Desktop Free Personal** running `pgvector/pgvector:pg16` + Testcontainers).

## 6. Scope
1. **Backend Dependencies (`backend/pom.xml`):**
   - Add `spring-boot-starter-jdbc` / `spring-boot-starter-data-jpa`, `org.postgresql:postgresql`, `org.flywaydb:flyway-core`, `org.flywaydb:flyway-database-postgresql`, and Testcontainers (`org.testcontainers:postgresql`, `org.testcontainers:junit-jupiter`) in `test` scope.
2. **Versioned Flyway Migrations (`backend/src/main/resources/db/migration/`):**
   - `V1__extensions_and_roles.sql`: Enable `pgcrypto` (if needed) and `vector` (`CREATE EXTENSION IF NOT EXISTS vector;`), and document/configure runtime least-privilege grants (`talentgraph_app` separation compatible with both Testcontainers and local Docker init).
   - `V2__identity_and_profiles.sql`: `account` (`session_epoch`, `enabled`, `role`), `auth_session` (refresh digest, revocation/absolute expiry), `candidate_profile` (`revision`, `synthetic_fixture`, `synthetic_verified_hash`, `discovery_opt_in`, `revoked_at`), `profile_fact` (`provenance_kind` `EXTRACTION_ACCEPTED|OWNER_AUTHORED`, `assertion_status` `SUPPORTED|CONFIRMED_MISSING`, `D2` check constraints rejecting `CONFIRMED_MISSING` for non-manual or evidence columns on independent facts), `cleanup_receipt` (immutable `target_scope`/`target_id`/`owner_account_id` surviving target FK nullification).
   - `V3__recruitment_and_pipeline.sql`: `company`, `company_membership`, `job_posting` (`row_revision`, `content_revision`, `cleared_content_revision`, `state` `DRAFT|PUBLISHED|CLOSED`), `saved_job`, `job_requirement`, `application` (unique `(profile_id, job_id)`, `submission_intent_digest`, `subject_revoked`, `D1` freeze fields), `stage_event` (unique `(application_id, command_id)`), `shortlist_entry`.
   - `V4__resumes_processing_and_discovery.sql`: `resume_document`, `processing_job` (`generation`, `lease_until`, `attempt_count`, `state` `PENDING|PROCESSING|COMPLETED|FAILED|CANCELLED`, `failure_code`), `resume_extraction`, `search_document` (`tsvector` + `content_hash`), `embedding_record` (`vector(1536)` + `model_version` + `dimensions` + `content_hash` + non-zero vector guard).
   - `V5__administration_audit_and_budget.sql`: `audit_event` (application-generated UUID PK, append-only `INSERT`-only policy for runtime role, NO `UPDATE`/`DELETE`, owner-backed redacted view `audit_event_redacted` with `security_invoker = false`), `project_budget` (singleton row guard enforcing lifetime cap `<= 10.000000`), `budget_envelope` (`NUMERIC(14,6)` ceilings), `cost_entry` (`NUMERIC(14,6)`, unique `operation_key`, `state` `HELD|DISPATCHING|UNCERTAIN|SETTLED|RELEASED`), plus `revocation_cursor` table tracking last replayed external journal sequence.
   - `V6__indexes.sql`: Keyset pagination indexes (`published_at DESC, id DESC`; `submitted_at DESC, id DESC`), GIN index on `search_document.fts_vector`, partial indexes for eligible discovery projections and `SKIP LOCKED` job claim scans (deferring HNSW/IVFFlat ANN vector indexes to `TG-047` per `ADR-002`!).
3. **Live Readiness Integration (`com.talentgraph.ai.shared.health`):**
   - Implement `DatabaseReadinessIndicator` (executes `SELECT 1` + verifies `pgvector` extension availability; returns `false` cleanly on outage without leaking JDBC URLs/credentials into `/api/v1/ready` `503` response!).
4. **Automated Real-PostgreSQL Integration Tests (`backend/src/test/java/...`):**
   - Flyway clean migration test against real `pgvector/pgvector:pg16` confirming all 21 tables, 26 FK edges, `vector(1536)` cosine operator `<=>`, `tsvector` GIN search, `D2` check constraint enforcement, `NUMERIC(14,6)` budget precision, `INSERT`-only `audit_event` + redacted view access, and live `/api/v1/ready` returning `200 {"status":"READY"}` (and `503` when DB probe fails!).
   - Keep existing 18 unit/MockMvc tests passing cleanly (zero regressions!).

## 7. Out of Scope
- Docker Compose orchestration files (`TG-015`), Spring Security/JWT/Argon2id (`TG-016`), GitHub Actions CI (`TG-017`), ANN vector indexes (`TG-047`), or domain HTTP CRUD endpoints (`TG-018`+).
- Installing Docker Desktop or modifying system software without explicit Product Owner approval.

## 8. Acceptance Criteria
1. All Flyway migrations `V1`–`V6` apply cleanly from scratch on PostgreSQL 16+ with `pgvector` and verify all 21 entities & 26 FK edges from `TG-005` plus `TG-008` `audit_event` least-privilege view.
2. Real PostgreSQL + `pgvector` integration tests pass (`mvn.cmd test` exit `0`, zero skipped tests).
3. `/api/v1/ready` checks real DB + `pgvector` health without leaking topology/credentials on `503`.
4. `USD 0` spend, zero secrets/personal emails, immutable Phase 1 hashes, `>= 4` Vietnamese PostgreSQL/Flyway/`pgvector` interview Q&As added.

## 9. Budget & Authorization
- **Approved Spend:** `USD 0.00` (Docker Desktop Free Personal + open-source `pgvector/pgvector:pg16`).
- **Status:** **`AWAITING_OWNER_DOCKER_EXCEPTION_APPROVAL`** — Execution begins immediately upon Product Owner approval/installation of Docker Desktop (or approved host `pgvector` runtime).

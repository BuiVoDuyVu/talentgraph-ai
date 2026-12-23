# Task Brief — TG-045: Transactional Outbox & Recovery

- **Task ID:** `TG-045` (**`M7.1 Optimization` `2/4`**, **Phase 7 `2/8`**, overall `45/58` upon acceptance)
- **Brief Version:** `v1.0.0` (`2026-12-23`)
- **Author:** Antigravity (Technical Lead, Solution Architect & Independent `SEC-STD-001` Reviewer)
- **Execution Lead:** **Codex** (Senior Software Engineer — Forward-Only Flyway `V9`, Atomic Outbox Persistence, Leased Outbox Relay & Crash Recovery, Unit + Host PG18 + Live Docker Broker/Restart/Duplicate ITs, `TG-045/verify.py`, Implementation Report, Interview Notes, Official Records & Local Git upon `REVIEW_PASS`)
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), standard Codex = Execution / Antigravity = Brief & Independent `SEC-STD-001` Reviewer workflow, [CR-002](../../../change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md), [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md), and [AGENTS.md](../../../../AGENTS.md).
- **Predecessor & Branch:** `feature/TG-045-transactional-outbox-recovery` branched from `TG-044 v0.2.0 ACCEPTED` commit `2aa6e7242a1499e205abdf87840792b35051ab0d` (`44/58` accepted; Phase 7 `1/8`, `M7.1` `1/4`; `V1`–`V8` applied; `USD 20.00` ceiling active).
- **Budget Guardrail:** Incremental spend **`USD 0.00`**; cumulative spend **`USD 0.00 / USD 20.00`** (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`, zero paid API calls).

---

## 1. Objective & Traceability

Close the dual-write crash window explicitly deferred from `TG-044` (commit-before-publish gap) by introducing an **atomic PostgreSQL Transactional Outbox (`V9`)**, a **leased, retry-bounded Outbox Relay** with zero SQL locks across broker I/O, and **live duplicate, broker-outage, and crash/restart recovery proofs** demonstrating **100% duplicate processing prevention (`one logical result`)**:

- **Specification Traceability:**
  - [PRODUCT-ROADMAP.md](../../../product/PRODUCT-ROADMAP.md) L103 (`M7.1 Optimization` · `TG-045`: *"Atomic event persistence, duplicate/restart tests"*).
  - [PRD.md](../../../product/PRD.md) §8 (`PRD Duplicate processing prevention`: one logical result in `100%` of defined duplicate and restart cases).
  - [ADRS.md](../../../architecture/ADRS.md) (`ADR-003`, `ADR-005`, `NFR-03` durable processing, controlled retry, restart recovery and idempotent logical outputs), [ARCHITECTURE-V2-DIAGRAMS.md](../../../architecture/ARCHITECTURE-V2-DIAGRAMS.md) (§2, §3 Transactional Outbox), and [EVALUATION-REPORT.md](../../../evaluation/EVALUATION-REPORT.md) §7 (`TG-044`, `TG-045` handoff).
  - [ENTERPRISE-INFOSEC-CODING-STANDARD.md](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) (`SEC-STD-001`: minimal opaque payloads, zero PII/CV text/`objectKey` in outbox rows or broker frames, closed safe error codes, least-privilege `talentgraph_app` DML grants, D1/D2 physical deletion hygiene, `NFR-08` zero-warning redacted telemetry).

---

## 2. Architecture, Forward-Only `V9` Schema & Hard Security Invariants

### 2.1 Forward-Only Migration `V9__transactional_outbox.sql` (`V1`–`V8` Untouched Byte-for-Byte)
Add exactly one new forward-only migration `backend/src/main/resources/db/migration/V9__transactional_outbox.sql` owned by `Resumes` (never modify `V1`–`V8`, never touch budget tables/grants):
- Create table `public.outbox_event`:
  - `id UUID PRIMARY KEY` — serves directly as the deterministic `messageId` across relay retries and crash restarts.
  - `processing_job_id UUID NOT NULL REFERENCES processing_job(id) ON DELETE CASCADE`
  - `processing_version INTEGER NOT NULL CHECK (processing_version >= 1)`
  - `event_type TEXT NOT NULL CHECK (event_type IN ('RESUME_PROCESSING_REQUESTED'))`
  - `schema_version TEXT NOT NULL CHECK (schema_version = 'resume-job-v1')`
  - `correlation_id UUID NOT NULL`
  - `payload_json JSONB NOT NULL CHECK (jsonb_typeof(payload_json) = 'object' AND octet_length(payload_json::text) <= 4096)` — stores ONLY the minimal opaque `resume-job-v1` JSON envelope (`schemaVersion`, `messageId`, `jobId`, `processingVersion`, `correlationId`, `enqueuedAt`; **ZERO PII, ZERO CV text, ZERO `objectKey`, ZERO secrets**).
  - `state TEXT NOT NULL CHECK (state IN ('PENDING', 'PUBLISHING', 'PUBLISHED', 'FAILED', 'CANCELLED'))`
  - `attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0)`
  - `generation BIGINT NOT NULL DEFAULT 0 CHECK (generation >= 0)`
  - `lease_until TIMESTAMPTZ`
  - `next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `published_at TIMESTAMPTZ`
  - `last_error_code TEXT CHECK (last_error_code IS NULL OR last_error_code IN ('BROKER_UNAVAILABLE', 'BROKER_UNCONFIRMED', 'BROKER_UNROUTED', 'ATTEMPTS_EXHAUSTED', 'JOB_NOT_PENDING'))` (closed allowlist — NEVER persist raw exception messages, stack traces, hostnames, or credentials!).
  - `created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
  - `updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP`
- **Hard Uniqueness & Fencing Constraints:**
  - `UNIQUE (processing_job_id, event_type)` — guarantees at most one outbox event per `(processing_job_id, event_type)`.
  - `CHECK (state <> 'PUBLISHING' OR (lease_until IS NOT NULL AND generation > 0))`
  - `CHECK (state <> 'PUBLISHED' OR (published_at IS NOT NULL AND lease_until IS NULL))`
  - `CHECK (state <> 'PENDING' OR lease_until IS NULL)`
- **Targeted Partial Indexes:**
  - `outbox_event_due` on `(next_attempt_at, id) WHERE state = 'PENDING'`
  - `outbox_event_expiry` on `(lease_until, id) WHERE state = 'PUBLISHING'`
  - `outbox_event_job` on `(processing_job_id)`
- **Least-Privilege Grants (matching `V7`):**
  - `DO $$ BEGIN IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'talentgraph_app') THEN GRANT SELECT, INSERT, UPDATE, DELETE ON outbox_event TO talentgraph_app; END IF; END $$;`

### 2.2 Atomic Outbox Persistence & D1/D2 Physical Purge (`ResumeService`, `ScreeningService`)
- **Single-Transaction Atomicity:**
  - Inside `ResumeService.attachUnderLock(...)` (ONLY when creating a brand-new `processing_job` v1 — NEVER on idempotent upload replay!), persist the `outbox_event` row (`state = 'PENDING'`, `payload_json` serialized via `ResumeMessageCodec` with `id = messageId`) in the **exact same PostgreSQL transaction** as `resume`, `processing_job`, and `cv_screening_result`.
  - Inside `ScreeningService.reviewScreening(...)` (`APPROVE_FOR_STAGE2` creating `nextJobId` / `nextVersion`), persist the `outbox_event` row in the **exact same PostgreSQL transaction** as the new `processing_job` and approved `cv_screening_result`.
  - If either transaction rolls back, **zero `outbox_event` row exists and zero broker publish occurs**.
- **Single Publish Authority (No Uncoordinated Dual Publish):**
  - Replace `TG-044`'s direct unpersisted `ResumeJobPublisher.dispatch()` publish path with `OutboxRelayService` so **every broker publish is claimed, confirmed, and finalized through `outbox_event`**.
  - On `AFTER_COMMIT` (when RabbitMQ is enabled), trigger a fail-safe fast-path wake-up (`OutboxRelayService.relayEventById(outboxEventId)`) catching all runtime exceptions and logging only a redacted `INFO` status (`outbox_relay status=DEFERRED_TO_SCHEDULER`) so upload/approval HTTP responses and committed object-store files are NEVER rolled back or failed if RabbitMQ is temporarily unreachable.
- **D1/D2 Physical Deletion Hygiene (`FR-18`):**
  - In `ResumeService`'s profile-purge and resume-purge deletion paths, explicitly execute `DELETE FROM outbox_event WHERE processing_job_id IN (...)` BEFORE `DELETE FROM processing_job` (with `ON DELETE CASCADE` as database-level defense-in-depth).

### 2.3 Leased Outbox Relay & Crash/Restart Recovery (`com.talentgraph.ai.resumes.messaging`)
Keep all new messaging/outbox classes strictly inside **`com.talentgraph.ai.resumes.messaging`** (exact 7 business modules + `shared`, acyclic DAG preserved!):
- **`OutboxProperties`** (`@ConfigurationProperties(prefix = "app.messaging.outbox")`):
  - `relayEnabled` (default `true` in `application.yml`, explicitly `false` in `application-test.yml` and `application-postgres-it.yml` for deterministic test attribution), `pollIntervalMs` (default `1000`, bounds `50..60000`), `leaseSeconds` (default `30`, bounds `5..600`), `batchSize` (default `20`, bounds `1..100`), `maxAttempts` (default `5`, bounds `1..20`), `baseBackoffMs` (default `1000`, bounds `50..60000`), `maxBackoffMs` (default `30000`, bounds `baseBackoffMs..300000`).
- **Three-Phase Lock-Free I/O Relay Protocol (`OutboxRelayService`):**
  1. **Phase 0 — Reclaim Expired Leases & Cancel Revoked/Terminal Events (short SQL tx, deterministic `id ASC` order):**
     - Reclaim `PUBLISHING` rows with `lease_until <= clock_timestamp()`: if `attempts >= maxAttempts`, transition to `FAILED` (`last_error_code = 'ATTEMPTS_EXHAUSTED'`, `lease_until = NULL`, `generation = generation + 1`); otherwise reset to `PENDING` (`lease_until = NULL`, `generation = generation + 1`, bounded backoff `next_attempt_at = clock_timestamp() + backoffMs`, `last_error_code = 'BROKER_UNCONFIRMED'`).
     - Cancel `PENDING` rows whose `processing_job` is no longer `PENDING` (`COMPLETED`/`FAILED`/`CANCELLED`) or whose `resume`/`profile` has `revoked_at IS NOT NULL` (`state = 'CANCELLED'`, `last_error_code = 'JOB_NOT_PENDING'`).
  2. **Phase 1 — Claim Due `PENDING` Outbox Row (short SQL tx, `FOR UPDATE OF oe SKIP LOCKED`):**
     - Supports both `claimNextDueEvent()` (for scheduled `relayOnce()`) and `claimEventById(UUID outboxId)` (for fast-path `AFTER_COMMIT` wake-up) sharing the exact same eligibility SQL (`oe.state = 'PENDING'`, `oe.attempts < maxAttempts`, `oe.next_attempt_at <= clock_timestamp()`, `pj.state = 'PENDING'`, `r.revoked_at IS NULL`, `p.revoked_at IS NULL`).
     - Updates `state = 'PUBLISHING'`, `generation = generation + 1`, `attempts = attempts + 1`, `lease_until = clock_timestamp() + make_interval(secs => leaseSeconds)`, `updated_at = clock_timestamp()` and **commits BEFORE broker I/O**.
  3. **Phase 2 — Broker Publish Strictly Outside SQL Locks:**
     - Validates `payload_json` via `ResumeMessageCodec.decode(...)` (reusing strict `resume-job-v1` codec!), sets `correlationId` in SLF4J `MDC` (cleared in `finally`), and calls `ResumeJobPublisher.publishOutbox(message)` (persistent, mandatory routing, correlated publisher confirms, `x-tg-attempt = 1`, `x-tg-defer-count = 0`).
  4. **Phase 3 — Fenced Completion / Retry Commit (short SQL tx):**
     - Update strictly fenced by `WHERE id = ? AND state = 'PUBLISHING' AND generation = ? AND lease_until > clock_timestamp()`.
     - On broker confirm ACK -> `state = 'PUBLISHED'`, `published_at = clock_timestamp()`, `lease_until = NULL`, `last_error_code = NULL`.
     - On broker failure -> classify safely (`BROKER_UNROUTED`, `BROKER_UNCONFIRMED`, `BROKER_UNAVAILABLE`); if `attempts >= maxAttempts`, set `state = 'FAILED'`, `last_error_code = 'ATTEMPTS_EXHAUSTED'`, `lease_until = NULL` (durable PostgreSQL `ProcessingJobScheduler` remains active as ultimate fallback!); otherwise reset `state = 'PENDING'`, `lease_until = NULL`, bounded exponential backoff `min(maxBackoffMs, baseBackoffMs * 2^(attempts-1))`, and safe `last_error_code`.
     - If fenced (`0` rows updated because lease expired and another worker reclaimed it) -> log redacted `INFO` (`outbox_relay status=FENCED_ABORTED`) without overwriting the newer generation!
- **Scheduler (`OutboxRelayScheduler`):**
  - Single-flight guarded (`AtomicBoolean`) `@Scheduled(fixedDelayString = "${app.messaging.outbox.poll-interval-ms:1000}")`, conditional on `app.messaging.rabbitmq.enabled=true` AND `app.messaging.outbox.relay-enabled=true`. Uses `LOG.info(...)` only (ZERO `WARN` under `NFR-08`!).
- **Retained Durable PostgreSQL Fallback & Readiness:**
  - `ProcessingJobScheduler` and `/api/v1/ready` (`DatabaseReadinessIndicator`) remain unchanged so PostgreSQL stays the authoritative recovery floor even during prolonged broker downtime.

---

## 3. Required Deliverables, Tests & Governance Verifier

### Allowed Modifications
- `backend/src/main/resources/db/migration/V9__transactional_outbox.sql` (new forward-only migration ONLY)
- `backend/src/main/resources/application.yml`, `application-test.yml`, `application-postgres-it.yml`
- `backend/src/main/java/com/talentgraph/ai/resumes/` (`ResumeService.java`, `ScreeningService.java`, and `com.talentgraph.ai.resumes.messaging.*`)
- `backend/src/test/java/com/talentgraph/ai/` (unit tests, `PostgresSchemaAndFlywayIT.java`, `ResumeRabbitMqIT.java`, and any new outbox IT class)
- `.github/workflows/ci.yml` (point `--rabbitmq-it` step to `docs/coordination/tasks/TG-045/verify.py --rabbitmq-it` while preserving all `verify_cr002.py` invariants!)
- `docs/coordination/tasks/TG-045/` (`verify.py`, `IMPLEMENTATION-REPORT.md`, `INTERVIEW-NOTES.md`), plus handoff updates in `docs/TASK-BOARD.md` and `docs/coordination/WORKFLOW-STATUS.md`

### Strictly Immutable Baselines (`0` Changes vs `2aa6e7242a1499e205abdf87840792b35051ab0d`)
- **Flyway `V1`–`V8` (100% byte-identical)**
- **6 frozen Phase 1 docs**, **4 Phase 1 archives**, **`TG-044/verify.py`** (historical verifier untouched)
- **`eval/`**, **`fixtures/synthetic/`**, **`docs/evaluation/EVALUATION-REPORT.md`**, **`frontend/`**, **`demo-1.json`**, **`mvp-1.json`**, **`RoutePolicy.java`**, **`IdentitySecurity.java`**, **`MatchingEngine.java`**
- **`docker-compose.yml`**, **`.env.example`**, **`.env.docker.example`** (keep internal-only zero-port RabbitMQ and `USD 20.00` / mock defaults unchanged unless an explicit non-sensitive outbox env tuning is strictly justified in the plan)

### Required Tests & Live Proofs (`USD 0.00 / USD 20.00`)
1. **Unit Tests (`mvn.cmd -B test` — no live broker required):**
   - `OutboxPropertiesTest`: boundary validation (rejects invalid `pollIntervalMs`, `leaseSeconds`, `batchSize`, `maxAttempts`, `baseBackoffMs`, `maxBackoffMs < baseBackoffMs`).
   - `OutboxRelayServiceTest`: claim -> publish -> `PUBLISHED`, broker failure -> bounded backoff & safe `last_error_code` (`BROKER_UNAVAILABLE` / `BROKER_UNCONFIRMED` / `BROKER_UNROUTED`), `maxAttempts` exhaustion -> `FAILED` (`ATTEMPTS_EXHAUSTED`), stale-generation fencing abort, expired `PUBLISHING` lease reclaim, revoked/terminal job cancellation (`JOB_NOT_PENDING`), MDC set/clear, zero raw exception messages stored.
2. **Host PostgreSQL 18 ITs (`-Dgroups=postgres-it`):**
   - Updated `PostgresSchemaAndFlywayIT`: Flyway `1..9`, `outbox_event` table, FK, `UNIQUE (processing_job_id, event_type)`, CHECK constraints (oversized payload `> 4096`, `PUBLISHING` without lease/generation, `PUBLISHED` without timestamp, invalid `last_error_code`), partial indexes, and `talentgraph_app` grants.
   - Atomic outbox persistence & cleanup ITs: upload and Admin `APPROVE_FOR_STAGE2` persist `outbox_event` atomically with `processing_job`; transaction rollback leaves `0` outbox rows; idempotent upload replay creates `0` duplicate outbox rows; D1/D2 physical deletion purges `outbox_event` cleanly.
3. **Live Disposable Docker Stack ITs (`@Tag("rabbitmq-it")` via `TG-045/verify.py --rabbitmq-it`, `pgvector/pgvector:pg18` + `rabbitmq:4.4.2-alpine` + `maven:3.9-eclipse-temurin-21`, `0` host ports, clean teardown):**
   - All 7 `TG-044` scenarios passing through the transactional outbox path.
   - **Outage & Restart Recovery (crash between DB commit and broker publish):** Upload while broker is unreachable -> HTTP `202` commits durable `outbox_event = PENDING` + `processing_job = PENDING` -> simulated restart/recovery via `OutboxRelayService.relayOnce()` against live RabbitMQ -> `outbox_event = PUBLISHED`, consumer completes job with `1` extraction and `USD 0.00` spend.
   - **Crash After Broker Confirm Before Mark-Published (duplicate redelivery -> 100% duplicate prevention / one logical result):** Claim `outbox_event` (`PUBLISHING`), publish to RabbitMQ, simulate crash before Phase 3 by expiring `lease_until` in DB -> restart `relayOnce()` reclaims expired `PUBLISHING` lease and republishes the same `messageId`/`jobId` -> consumer deduplicates cleanly -> `outbox_event = PUBLISHED`, `processing_job = COMPLETED`, **exactly `1` Stage 2 execution and `1` `extraction` row**.
   - **Concurrent Multi-Relay Contention:** Two concurrent threads calling `relayOnce()` on the same due `outbox_event` -> `FOR UPDATE SKIP LOCKED` prevents double claim, resulting in `1` `PUBLISHED` outbox event, `1` Stage 2 execution, `1` `extraction` row.
   - **Revocation Before Relay:** Upload -> revoke resume/profile before relay runs -> `relayOnce()` cancels `outbox_event` (`CANCELLED` / `JOB_NOT_PENDING`), publishing **0 messages** to RabbitMQ and executing **0 Stage 2 calls**.
   - **Stale-Generation Fencing on Phase 3:** Lease expires and is reclaimed (`generation` incremented) before slow worker attempts Phase 3 mark-published -> slow worker is fenced (`0` rows overwritten).
4. **Governance Verifier (`docs/coordination/tasks/TG-045/verify.py` — ASCII-only):**
   - Chains **`docs/change-requests/verify_cr002.py`** directly.
   - Verifies exact 9-migration inventory (`V1`–`V8` byte-identical vs `2aa6e7242a1499e205abdf87840792b35051ab0d`, plus `V9__transactional_outbox.sql` enforcing `outbox_event`, `UNIQUE (processing_job_id, event_type)`, payload `<= 4096`, closed `state`/`last_error_code`, partial indexes, and `talentgraph_app` grant without modifying budget tables).
   - Preserves all `TG-044` immutable baseline, Docker Compose isolation, YAML profile, DTO privacy, codec ban, and `--rabbitmq-it` disposable-stack guards (updating live IT count assertion and verifying CI invokes `TG-045/verify.py --rabbitmq-it`).
5. **All Required Gates (`USD 0.00 / USD 20.00`):**
   - `mvn.cmd -B test` (`0` warnings, `NFR-08` PASS)
   - `mvn.cmd -B test -Dgroups=postgres-it -Dtest.excludedGroups=` (`0` warnings, `0` leaks, `V1`–`V9` verified)
   - `python -I -B docs/coordination/tasks/TG-045/verify.py --rabbitmq-it` (`0` host ports, `0` warnings, `0` leaks, `0` leftover containers/networks)
   - Frontend `npm.cmd run format:check`, `lint`, `typecheck`, `test` (`75/75`), `build` + Java formatting check
   - `docker compose --env-file .env.docker.example config --quiet` + Trivy Dockerfile & TG044 Compose isolation checks (`0` HIGH/CRITICAL)
   - `TG-045/verify.py`, dynamic CI latest verifier selector (resolves `TG-045/verify.py`), `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, and CI-parity Gitleaks (`0` leaks).

---

## 4. Acceptance Protocol & Handoff

1. **Plan First (`AGENTS.md` L10):** Codex reads this brief, inspects target files, and presents a concise `TG-045` implementation plan (listing exact files, `V9` DDL highlights, relay state machine, and live recovery ITs) for Antigravity approval before editing code.
2. **Deliver & Verify (`v0.1.0 READY_FOR_REVIEW`):** Codex implements the approved plan, passes all gates above, records canonical non-Markdown `raw_digest` SHA-256 across all changed/added non-Markdown files in `docs/coordination/tasks/TG-045/IMPLEMENTATION-REPORT.md`, writes Vietnamese `INTERVIEW-NOTES.md`, updates `TASK-BOARD.md` (`READY_FOR_REVIEW`) and `WORKFLOW-STATUS.md` (returning execution & DB slots to Antigravity), and leaves changes uncommitted for Antigravity's independent `SEC-STD-001` audit.
3. **Commit & Next Task:** Local commit (`45/58` ACCEPTED, Phase 7 `2/8`, `M7.1` `2/4`) follows Antigravity `REVIEW_PASS`, then checkout `feature/TG-046-redis-embedding-dedup`.

# Task Brief — TG-044: RabbitMQ, Retry & DLQ

- **Task ID:** `TG-044` (**`M7.1 Optimization` `1/4`**, **Phase 7 `1/8`**, overall `44/58` upon acceptance)
- **Brief Version:** `v1.0.0` (`2026-12-22`)
- **Author:** Antigravity (Technical Lead, Solution Architect & Independent `SEC-STD-001` Reviewer)
- **Execution Lead:** **Codex** (Senior Software Engineer — Backend Messaging, Retry/DLQ Topology, Docker Compose/CI Integration, Unit + Live Broker/PostgreSQL ITs, `TG-044/verify.py`, Implementation Report, Interview Notes, Official Records & Local Git upon `REVIEW_PASS`)
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), standard Codex = Execution / Antigravity = Brief & Independent `SEC-STD-001` Reviewer workflow, [CR-002](../../../change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md), [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md), and [AGENTS.md](../../../../AGENTS.md).
- **Predecessor & Branch:** `feature/TG-044-rabbitmq-retry-dlq` branched from `TG-043 v0.2.0 ACCEPTED` commit `b8940ab1777d9b38f7574057cde1cdf512359eb7` (`43/58` accepted; **Phase 6 `7/7 COMPLETE` — Phase 6 Gate PASSED**; `V1`–`V8` applied; `USD 20.00` ceiling active).
- **Budget Guardrail:** Incremental spend **`USD 0.00`**; cumulative spend **`USD 0.00 / USD 20.00`** (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`, zero paid API calls).

---

## 1. Objective, Traceability & Boundary with `TG-045`

Introduce **RabbitMQ broker-backed asynchronous dispatch, bounded delayed retries, and Dead-Letter Queue (DLQ) handling** for the resume processing pipeline (`Stage 1 CV Quality Gate` + `Stage 2 Extraction`) while **strictly retaining durable PostgreSQL `processing_job` state, generation/lease fencing, and idempotent one-logical-result guarantees**:

- **Specification Traceability:**
  - [PRODUCT-ROADMAP.md](../../../product/PRODUCT-ROADMAP.md) L102 (`M7.1 Optimization` · `TG-044`: *"Broker integration, failure/retry tests; retain durable job state"*).
  - [ADRS.md](../../../architecture/ADRS.md) (`ADR-003` bounded worker & durable PostgreSQL claims, `NFR-03` durable processing & controlled retry), [SYSTEM-ARCHITECTURE.md](../../../architecture/SYSTEM-ARCHITECTURE.md) L53 (internal network isolation, graceful degradation), [ARCHITECTURE-V2-DIAGRAMS.md](../../../architecture/ARCHITECTURE-V2-DIAGRAMS.md) (§2, §5 RabbitMQ Container on `talentgraph-internal`), and [EVALUATION-REPORT.md](../../../evaluation/EVALUATION-REPORT.md) §7 (`TG-044`, `TG-045` handoff).
  - [ENTERPRISE-INFOSEC-CODING-STANDARD.md](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) (`SEC-STD-001`: OWASP ASVS 5.0 L2, strict JSON deserialization, zero default credentials, internal-only broker networking, zero PII/CV text in broker payloads, `NFR-08` redacted correlation logging).
- **Strict Separation Between `TG-044` and `TG-045`:**
  - **`TG-044` (This Task — Zero New Flyway Migrations, `V1`–`V8` Untouched):** Adds RabbitMQ broker integration, durable exchanges/queues/retry-TTL queues/DLQ topology, minimal privacy-safe JSON envelope, post-commit event publishing (`AFTER_COMMIT`) with graceful fallback to the existing PostgreSQL sweeper (`ProcessingJobScheduler`), idempotent `ProcessingJobWorker.claimJobById(UUID)` execution, bounded retry/DLQ routing, Docker Compose + CI RabbitMQ service integration, and unit + live broker/PostgreSQL failure/retry/poison/duplicate ITs.
  - **`TG-045` (Next Task — Out of Scope Here):** Adds the `V9` transactional outbox table, atomic DB-event persistence inside the write transaction, outbox relay sweeper, and broker-crash/restart outbox recovery proofs. Do **NOT** create `V9` or outbox tables in `TG-044`.

---

## 2. Architecture, Package Placement & Hard Security Invariants

### 2.1 Module Boundary & 7-Module Acyclic DAG (`TG-026/verify.py`)
- `backend/src/main/java/com/talentgraph/ai/` MUST keep the exact 7 business modules (`identity`, `profiles`, `recruitment`, `resumes`, `discovery`, `administration`, `aiusage`) + `shared` (zero new top-level packages).
- Place all RabbitMQ messaging configuration, properties, topology declarations, envelope DTOs, post-commit publisher, consumer, and DLQ router under **`com.talentgraph.ai.resumes.messaging`** (inside `resumes`).
- Keep `shared` strictly free of imports from any business module, and keep `aiusage` dependent only on `shared`.
- **Dependency Management (`backend/pom.xml`):** Add `org.springframework.boot:spring-boot-starter-amqp` (managed by Spring Boot `3.5.16` parent BOM; no unmanaged version override). Exclude `org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration` in `application-test.yml` (and gate custom messaging beans on `@ConditionalOnProperty(name = "app.messaging.rabbitmq.enabled", havingValue = "true")`) so all existing unit/MockMvc tests (`506+`) and PostgreSQL-only ITs (`116+`) remain 100% green with zero broker running!

### 2.2 Durable RabbitMQ Exchange, Bounded Retry & DLQ Topology
When `app.messaging.rabbitmq.enabled=true`, declare durable, non-auto-delete AMQP resources (names configurable via validated `@ConfigurationProperties(prefix = "app.messaging.rabbitmq")`):
1. **Main Work Exchange & Queue:**
   - Direct exchange: `tg.resume.processing.exchange` (`durable = true`, `autoDelete = false`).
   - Main work queue: `tg.resume.processing.queue` (`durable = true`, bound with routing key `resume.processing.run`, `x-dead-letter-exchange = tg.resume.dlx`, `x-dead-letter-routing-key = resume.processing.dlq`, bounded `x-max-length` e.g. `10_000` with `x-overflow = reject-publish-dlx` or `drop-head` — prefer `reject-publish` / bounded publisher confirm failure so durable PostgreSQL sweeper never loses work!).
2. **Bounded Delayed Retry Exchange & Tier Queues (Aligned with `TG-007` Backoff Tiers):**
   - Direct retry exchange: `tg.resume.retry.exchange` (`durable = true`, `autoDelete = false`).
   - Retry Tier 1 queue: `tg.resume.processing.retry.1.queue` (`durable = true`, `x-message-ttl` default `5000` ms, `x-dead-letter-exchange = tg.resume.processing.exchange`, `x-dead-letter-routing-key = resume.processing.run`, bounded `x-max-length`).
   - Retry Tier 2 queue: `tg.resume.processing.retry.2.queue` (`durable = true`, `x-message-ttl` default `10000` ms, `x-dead-letter-exchange = tg.resume.processing.exchange`, `x-dead-letter-routing-key = resume.processing.run`, bounded `x-max-length`).
   - Both retry TTLs MUST be validated configuration properties (`min >= 50 ms`, `max <= 300_000 ms`) so live ITs can exercise real TTL-driven retry redelivery in milliseconds without sleeping 15 seconds while production/local defaults remain `5_000 ms` and `10_000 ms`!
   - **Never allow unbounded retry loops:** Retry routing MUST be strictly bounded by `ProcessingJobProperties.maxAttempts()` (default `3`, matching `TG-007`) AND a hard header/envelope retry cap (`attempt <= maxAttempts`).
3. **Dead-Letter Exchange & Queue:**
   - Direct DLX: `tg.resume.dlx` (`durable = true`, `autoDelete = false`).
   - DLQ: `tg.resume.processing.dlq` (`durable = true`, bound with routing key `resume.processing.dlq`, bounded `x-max-length`).

### 2.3 Privacy-Safe Message Envelope & Fail-Closed JSON Deserialization (`SEC-STD-001`)
- **Minimal Envelope (`ResumeProcessingMessage`, `schemaVersion = "resume-job-v1"`):**
  - Strictly opaque identifiers only: `schemaVersion` (`"resume-job-v1"`), `messageId` (`UUID`), `jobId` (`UUID`), `processingVersion` (`int >= 1`), `correlationId` (`UUID`), `enqueuedAt` (`Instant`).
  - **HARD PRIVACY INVARIANT (`TG-008` / `NFR-08`):** Broker payloads and AMQP headers MUST NEVER contain raw CV text, extracted text, candidate PII (name, email, phone, login), `objectKey`, local storage paths, `profileId` PII, JWTs, or secrets.
- **Strict Deserialization & Poison-Pill Protection (`SEC-STD-001`):**
  - Use explicit JSON serialization/deserialization against a dedicated `ObjectMapper` configured with `DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES = true`, `FAIL_ON_TRAILING_TOKENS = true`, NO default typing (`activateDefaultTyping` / `enableDefaultTyping` FORBIDDEN), and NO Java native serialization (`SimpleMessageConverter` / `ObjectInputStream` FORBIDDEN).
  - Do NOT trust AMQP `__TypeId__` headers for arbitrary class loading; parse raw UTF-8 message bytes explicitly into `ResumeProcessingMessage` (or configure strict single-target type mapping ignoring untrusted type headers).
  - Enforce a hard maximum inbound message size (`app.messaging.rabbitmq.max-message-bytes`, default `4096`, validated `256..65536`).
  - Any malformed JSON, invalid UTF-8, oversized message (`> maxMessageBytes`), unknown JSON field, missing/invalid UUID, invalid `processingVersion < 1`, or unsupported `schemaVersion` MUST immediately fail closed to the DLQ (`requeue = false` / `AmqpRejectAndDontRequeueException`, ZERO retries, ZERO infinite requeue storms, redacted log with safe reason code only!).

### 2.4 Retained Durable PostgreSQL State, Idempotency & Graceful Degradation (`ADR-003`)
- **Authoritative Source of Truth:** PostgreSQL `processing_job` (`V4`) and `cv_screening_result` (`V7`) remain the **sole source of truth** for job state, attempts, generation fencing, DB-clock leases, and extraction persistence (`V1`–`V8` untouched byte-for-byte).
- **Targeted Claim (`ProcessingJobWorker.claimJobById(UUID jobId)`):**
  - Add a short-transaction claim method on `ProcessingJobWorker` that claims a specific `jobId` using the exact same `FOR UPDATE OF pj SKIP LOCKED`, `state = 'PENDING'`, `attempts < maxAttempts`, `(next_attempt_at IS NULL OR next_attempt_at <= clock_timestamp())`, `r.revoked_at IS NULL AND p.revoked_at IS NULL`, `generation = generation + 1`, `attempts = attempts + 1`, and DB-clock `lease_until` semantics as `claimNextDueJob()`.
  - Also expose a lightweight, read-only status inspection helper (or return a structured `ClaimOutcome`: `CLAIMED`, `NOT_DUE_YET(remainingDelayMs, attempts)`, `IN_FLIGHT_OR_LOCKED`, `ALREADY_TERMINAL`, `REVOKED_OR_MISSING`) so the consumer can distinguish **not-yet-due backoff** from **already-completed/cancelled/revoked duplicates** without guessing or burning attempts!
- **Consumer Execution & Manual-Safe Delivery Semantics:**
  - Listener container MUST use bounded concurrency (`1..maxConcurrentConsumers`, default `1..2` aligned with `ParserProperties.maxConcurrentParses`), `prefetch = 1`, `defaultRequeueRejected = false`, and NO open DB transaction around parsing or Stage 2 execution.
  - Propagate `message.correlationId()` into SLF4J `MDC` (`CorrelationIdFilter.ATTRIBUTE`) for the duration of delivery handling and clear in `finally`.
  - Outcome handling matrix (**100% duplicate prevention -> one logical result**):
    1. `CLAIMED`: Run `worker.executeClaimedJob(claimed)` outside SQL locks:
       - `PUBLISHED` (terminal `COMPLETED` or terminal Stage 1/Stage 2 domain `FAILED` other than `ATTEMPTS_EXHAUSTED`): ACK cleanly.
       - `PUBLISHED` with `processing_job.state = 'FAILED'` and `safe_reason = 'ATTEMPTS_EXHAUSTED'`: publish a redacted dead-letter notification (`DeadLetterEvent`: `schemaVersion`, `messageId`, `jobId`, `processingVersion`, `correlationId`, `reason = "ATTEMPTS_EXHAUSTED"`, `attempts`, `deadLetteredAt`) to `tg.resume.dlx` / `resume.processing.dlq` and ACK the main delivery.
       - `RETRY_SCHEDULED`: route the `resume-job-v1` message to the bounded retry queue matching the job's current `attempts` (tier 1 for `attempts <= 1`, tier 2 for `attempts >= 2`, strictly capped by `maxAttempts`; if `attempts >= maxAttempts`, dead-letter instead) and ACK the main delivery.
       - `FENCED_ABORTED`: ACK cleanly (job was concurrently cancelled/revoked/reclaimed).
       - Unexpected unchecked exception thrown during execution: NEVER requeue infinitely; inspect DB state / dead-letter with redacted reason (`UNEXPECTED_CONSUMER_ERROR`) and allow DB lease reclaim if still `PROCESSING`.
    2. `NOT_DUE_YET`: Route to bounded retry tier (capped by max deferrals header e.g. `x-tg-defer-count <= 3`, otherwise ACK and let PostgreSQL `ProcessingJobScheduler` pick it up at `next_attempt_at` — NEVER hot-loop!).
    3. `ALREADY_TERMINAL` / `REVOKED_OR_MISSING` / `IN_FLIGHT_OR_LOCKED`: Log redacted debug/info status (`DUPLICATE_OR_TERMINAL_SKIPPED`, `REVOKED_OR_MISSING_SKIPPED`, `IN_FLIGHT_SKIPPED`), perform ZERO parsing/Stage 2 calls, and ACK cleanly!
- **Post-Commit Dispatch Hook (`ResumeService` + `ScreeningService`):**
  - Both `processing_job` creation paths (`ResumeService` upload and `ScreeningService` `APPROVE_FOR_STAGE2`) emit an internal Spring event (`ResumeProcessingJobCreatedEvent(UUID jobId, int processingVersion, String correlationId)`) handled by an `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` publisher when RabbitMQ is enabled.
  - **Graceful Degradation (Pre-`TG-045` Outbox):** Wrap broker publishing in fail-safe error handling with bounded publisher confirms/timeout; if RabbitMQ is unreachable during upload/approval, log a redacted warning (`resume_broker_publish status=UNAVAILABLE_FALLBACK_DB`) and do **NOT** fail or roll back the already-committed PostgreSQL upload/approval transaction — `ProcessingJobScheduler` remains active as the durable PostgreSQL fallback sweeper!
  - **Readiness (`/api/v1/ready`):** Keep `ReadinessService` governed by PostgreSQL (`DatabaseReadinessIndicator`) per `SYSTEM-ARCHITECTURE.md` L53 so transient broker unavailability degrades gracefully to durable DB polling instead of taking down synchronous recruitment APIs; enforce broker startup health in `docker-compose.yml` via `depends_on: rabbitmq: condition: service_healthy`.

### 2.5 Hardened Docker Compose, `.env*.example`, `application.yml`, and CI (`.github/workflows/ci.yml`)
- **`docker-compose.yml`:**
  - Add `rabbitmq` service using a pinned minimal non-management image (e.g., `rabbitmq:3.13-alpine` or `rabbitmq:4.0-alpine` — NO management HTTP plugin/port exposed!), attached **strictly to `talentgraph-internal` network only** (ZERO `ports:` mapping to host or `0.0.0.0`!), with persistent named volume `rabbitmq_data`, healthcheck `["CMD", "rabbitmq-diagnostics", "-q", "ping"]`, and required credentials `RABBITMQ_DEFAULT_USER: ${RABBITMQ_USER:?Set RABBITMQ_USER}` / `RABBITMQ_DEFAULT_PASS: ${RABBITMQ_PASSWORD:?Set RABBITMQ_PASSWORD}` (NEVER `guest`/`guest`!).
  - Configure `backend` service `depends_on` `rabbitmq: condition: service_healthy` and pass `RABBITMQ_ENABLED: "true"`, `RABBITMQ_HOST: rabbitmq`, `RABBITMQ_PORT: "5672"`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD` while keeping all existing `AI_PROVIDER_MODE: mock`, `AI_PAID_DISPATCH_ENABLED: "false"`, `AI_LIFETIME_CAP_USD: "20.000000"`, `OPENAI_API_KEY: ""` intact (`verify_cr002.py` checks these verbatim!).
- **`.env.example` & `.env.docker.example`:**
  - Add `RABBITMQ_ENABLED=false` (in `.env.example` for bare local runs without Docker broker) / `RABBITMQ_ENABLED=true` (in `.env.docker.example`), `RABBITMQ_HOST=localhost` / `rabbitmq`, `RABBITMQ_PORT=5672`, `RABBITMQ_USER=talentgraph_broker`, `RABBITMQ_PASSWORD=CHANGE_ME_LOCAL_RABBITMQ_PASSWORD`.
  - **CRITICAL `TG-025/verify.py` YAML Secret Compliance:** In `application.yml` and `docker-compose.yml`, NEVER write a literal default password (e.g., NO `${RABBITMQ_PASSWORD:guest}`). Use `${RABBITMQ_PASSWORD:}` in `application.yml` and `${RABBITMQ_PASSWORD:?Set RABBITMQ_PASSWORD}` in `docker-compose.yml`. When `app.messaging.rabbitmq.enabled=true`, validate at startup (`RabbitMqProperties` / config validator) that `username` and `password` are non-blank and NOT `"guest"`!
- **`.github/workflows/ci.yml`:**
  - Preserve every `verify_cr002.py` invariant verbatim (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, `OPENAI_API_KEY=""`, both `Run latest task governance verifier` and `Verify CR-002 governance`, and `Assert mock-only AI before verification`).
  - Add a `rabbitmq` service container (`rabbitmq:3.13-alpine` or `rabbitmq:4.0-alpine`, loopback port `127.0.0.1:5672:5672`, ephemeral runtime password generated or passed safely without hardcoding literals, healthcheck `rabbitmq-diagnostics -q ping`) in `backend-verify` and execute `-Dgroups=rabbitmq-it -Dtest.excludedGroups=` (included in the `NFR-08` log verification step!).

---

## 3. Required Deliverables, Verification Gates & Immutability Rules

### Allowed Modifications
- `backend/pom.xml`, `backend/src/main/resources/application*.yml`
- `backend/src/main/java/com/talentgraph/ai/resumes/` (specifically `ProcessingJobWorker.java`, `ResumeService.java`, `ScreeningService.java`, and new `com.talentgraph.ai.resumes.messaging.*` classes)
- `backend/src/test/java/com/talentgraph/ai/` (unit tests + live `@Tag("rabbitmq-it")` PostgreSQL + RabbitMQ integration tests)
- `docker-compose.yml`, `.env.example`, `.env.docker.example`, `.github/workflows/ci.yml`
- `docs/coordination/tasks/TG-044/` (`verify.py`, `IMPLEMENTATION-REPORT.md`, `INTERVIEW-NOTES.md`), plus handoff updates in `docs/TASK-BOARD.md` and `docs/coordination/WORKFLOW-STATUS.md`

### Strictly Immutable Baselines (`0` Changes vs `b8940ab1777d9b38f7574057cde1cdf512359eb7`)
- **Flyway `V1`–`V8` (`0` new migrations, `0` byte changes)**
- **6 frozen Phase 1 docs** & **4 Phase 1 archives** (`archive/phase1-baseline/`)
- **`eval/`**, **`fixtures/synthetic/`**, **`docs/evaluation/EVALUATION-REPORT.md`**, **`frontend/`**, **`backend/src/main/resources/taxonomy/demo-1.json`**, **`mvp-1.json`**
- **`RoutePolicy.java`**, **`IdentitySecurity.java`**, **`MatchingEngine.java`**, and `AI_PROVIDER_MODE=mock` / `AI_PAID_DISPATCH_ENABLED=false` / `USD 20.00` defaults

### Required Automated Tests & Verifier (`TG-044/verify.py`)
1. **Unit Tests (no live broker needed, `mvn.cmd -B test`):**
   - `RabbitMqProperties` validation (rejects missing/blank/`guest` credentials when enabled, invalid TTL/prefetch/concurrency/max-bytes bounds).
   - Strict JSON codec & poison-pill rejection (`> maxMessageBytes`, malformed JSON, unknown JSON properties, `__TypeId__` ignored/rejected, invalid UUID, bad `schemaVersion`, zero PII/objectKey/CV text fields).
   - Consumer dispatch/idempotency/retry/DLQ state machine (mocked `ProcessingJobWorker` + `RabbitTemplate`): `CLAIMED -> COMPLETED`, `CLAIMED -> RETRY_SCHEDULED` (tier 1 & tier 2 + cap), `CLAIMED -> FAILED/ATTEMPTS_EXHAUSTED -> DLQ`, `CLAIMED -> FENCED_ABORTED`, `NOT_DUE_YET` bounded deferral, `ALREADY_TERMINAL` / `REVOKED_OR_MISSING` / `IN_FLIGHT_OR_LOCKED` no-op ACK, unexpected exception safe DLQ (no infinite requeue), and post-commit publish failure graceful fallback.
2. **Live RabbitMQ + PostgreSQL 18 Integration Tests (`@Tag("rabbitmq-it")` against local PostgreSQL 18 + disposable local RabbitMQ Docker container; tear down container after run!):**
   - **End-to-end happy path:** Upload synthetic CV -> post-commit publish -> RabbitMQ consumer claims DB job -> Stage 1 + Stage 2 mock extraction -> `COMPLETED` with 1 `extraction` row, `USD 0.00` spend, and `correlationId` propagated in logs (`NFR-08`).
   - **Transient failure + bounded TTL retry recovery:** Simulated transient failure on attempt 1 -> message routed to retry tier 1 -> TTL expires -> redelivered to main queue -> succeeds on attempt 2 -> single `COMPLETED` result, zero DLQ messages.
   - **Retry exhaustion -> DLQ:** Repeated transient failures across `maxAttempts` -> PostgreSQL `processing_job` transitions to `FAILED` (`ATTEMPTS_EXHAUSTED`) + redacted dead-letter message lands in `tg.resume.processing.dlq` with zero PII/CV text/`objectKey` and zero infinite requeue.
   - **Poison message -> immediate DLQ:** Publish invalid JSON, oversized payload, and unknown-field JSON directly to `tg.resume.processing.queue` -> immediately dead-lettered to `tg.resume.processing.dlq` while a subsequent valid job still processes cleanly to `COMPLETED`.
   - **Duplicate redelivery -> 100% duplicate prevention (one logical result):** Publish the exact same `resume-job-v1` message 3 times (including concurrent/back-to-back delivery) -> exactly 1 `COMPLETED` execution, 1 `extraction` row, zero duplicate Stage 2 executions.
   - **Broker-unavailable graceful fallback:** With broker unreachable at upload time, upload succeeds durably in PostgreSQL `PENDING` and `ProcessingJobWorker.pollOnce()` completes it cleanly (`COMPLETED`).
   - **Admin `APPROVE_FOR_STAGE2` dispatch:** Approving a `NEEDS_REVIEW` resume enqueues the new `processing_version = 2` job onto RabbitMQ and completes Stage 2 extraction.
3. **Governance Verifier (`docs/coordination/tasks/TG-044/verify.py` — ASCII-only):**
   - Chains **`docs/change-requests/verify_cr002.py`** (which runs `TG-027` -> `TG-026` -> `TG-025 --workspace-only`, V1–V8, 6 frozen docs, 4 archives, Markdown links, credential scan, 7-module acyclic DAG, and `USD 20.00` / mock guards across app, env templates, Compose, and CI).
   - Verifies `eval/`, `fixtures/synthetic/`, `docs/evaluation/EVALUATION-REPORT.md`, `frontend/`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, and `MatchingEngine.java` have `0` diff vs `b8940ab1777d9b38f7574057cde1cdf512359eb7` (using `--exclude-standard` so gitignored `node_modules`/`target`/`dist`/`eval/out` remain intact!).
   - Statically verifies `TG-044` broker security invariants: `docker-compose.yml` `rabbitmq` service on `talentgraph-internal` only with zero published host ports, non-literal `${RABBITMQ_USER:?...}`/`${RABBITMQ_PASSWORD:?...}`, healthcheck; `.env*.example` placeholders; zero `SimpleMessageConverter`/`ObjectInputStream`/`enableDefaultTyping`/`activateDefaultTyping` in `backend/src/main/java/com/talentgraph/ai/resumes/messaging/`; and zero `V9+` migrations.
4. **All Required Gates (`USD 0.00 / USD 20.00`):**
   - `mvn.cmd -B test` (0 CI warnings, 0 failures)
   - `mvn.cmd -B test -Dgroups=postgres-it -Dtest.excludedGroups=` (PostgreSQL 18 live ITs — 0 regressions)
   - `mvn.cmd -B test -Dgroups=rabbitmq-it -Dtest.excludedGroups=` (live RabbitMQ container + PostgreSQL 18 ITs — all scenarios PASS, container torn down afterward!)
   - `NFR-08` log check across captured Maven logs (zero secrets/PII, `correlationId` present)
   - Frontend `npm.cmd run format:check`, `lint`, `typecheck`, `test` (`75/75`), `build` (confirm untouched baseline green)
   - Java formatting check (`prettier-plugin-java` / repo formatter)
   - `docker compose --env-file .env.docker.example config --quiet` PASS + Trivy scan (`0` HIGH/CRITICAL on Dockerfiles / Compose config)
   - `python -I -B docs/coordination/tasks/TG-044/verify.py`, dynamic CI latest verifier selector (resolves `TG-044/verify.py`), `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, and CI-parity Gitleaks (`0` leaks).

---

## 4. Acceptance Protocol & Handoff

1. **Plan First (`AGENTS.md` L10):** Codex reads this brief, inspects the target files, and presents a concise `TG-044` implementation plan (listing exact files, topology names, retry TTLs, and live RabbitMQ IT container plan) for Antigravity approval before editing code.
2. **Deliver & Verify (`v0.1.0 READY_FOR_REVIEW`):** Codex implements the approved plan, runs all gates above, records exact canonical non-Markdown `raw_digest` SHA-256 across all changed/added non-Markdown files in `docs/coordination/tasks/TG-044/IMPLEMENTATION-REPORT.md`, writes Vietnamese `INTERVIEW-NOTES.md`, updates `TASK-BOARD.md` (`READY_FOR_REVIEW`) and `WORKFLOW-STATUS.md` (returning execution & DB slots to Antigravity), and leaves changes uncommitted for Antigravity's independent `SEC-STD-001` adversarial audit.
3. **Commit & Next Task:** Local commit (`44/58` ACCEPTED, Phase 7 `1/8`, `M7.1` `1/4`) follows Antigravity `REVIEW_PASS`, then checkout `feature/TG-045-transactional-outbox-recovery`.

# TG-044 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-044` — RabbitMQ, Retry & DLQ (**`M7.1 Optimization` 1/4**, **Phase 7 1/8**)
- **Branch / Parent:** `feature/TG-044-rabbitmq-retry-dlq` vs `b8940ab1777d9b38f7574057cde1cdf512359eb7` (`TG-043 v0.2.0 ACCEPTED`)
- **Author:** Codex (`TG-044 v0.1.0 READY_FOR_REVIEW`)
- **Independent Reviewer:** Antigravity (Technical Lead & Independent `SEC-STD-001` Adversarial Reviewer — direct line-by-line code/bytecode inspection plus full independent execution of unit, PostgreSQL 18, live RabbitMQ 4.4.2 Docker ITs, governance verifiers, and Gitleaks; zero authorship conflict because Codex authored `TG-044 v0.1.0`)
- **Governance Standard:** [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) (8 dimensions), [TASK-BRIEF.md](TASK-BRIEF.md) (`v1.0.0`), approved plan adjustments in [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md), `ADR-003`, `TG-005`, `TG-007`, `TG-008`, `NFR-08`, and `CR-002` (`USD 0.00 / USD 20.00` mock-only defaults).

---

## Round 1 Audit (`TG-044 v0.1.0` — `2026-12-22`)

- **Audited Fingerprint (`27` non-Markdown files, canonical `raw_digest` SHA-256):** **`fee6475498f6da807d35bb779a103e65c5087ed77ab1b06e927c7d95952dfede`** — **EXACT MATCH**.
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, **`1` HIGH**, **`2` MEDIUM**, **`1` LOW**; `4` findings total; **`5/8` `SEC-STD-001` dimensions PASS**, `3/8` FAIL).

### Independent Automated Gate Evidence (`2026-12-22`, `USD 0.00 / USD 20.00`)

- **Maven Unit & MockMvc (`mvn.cmd -o -B test`):** **`543/543` PASS** (`0` failures/errors/skipped), `NFR-08`: **`0` warnings**, `correlationId` present, `0` sensitive patterns.
- **Live Host PostgreSQL 18 (`-Dgroups=postgres-it`):** **`116/116` PASS** (`0` failures/errors/skipped), `NFR-08`: **`0` warnings**, `0` sensitive/credential leaks.
- **Live Disposable Docker Stack (`python -I -B docs/coordination/tasks/TG-044/verify.py --rabbitmq-it`):** **`7/7` PASS** on `pgvector/pgvector:pg18` + `rabbitmq:4.4.2-alpine` + `maven:3.9-eclipse-temurin-21` (`0` published host ports, `0` warnings, `0` leaks, stack `tg044-e8d88f19b289` cleanly removed with zero residual containers or networks verified via `docker ps -a` / `docker network ls`).
- **Governance, Compose & Secrets:** `git diff --check` PASS; `TG-044/verify.py` PASS (`1,350` local Markdown links/anchors); dynamic CI latest verifier selector resolved `TG-044/verify.py` PASS; `verify_cr002.py` PASS; `test_scheduler.py` PASS; `docker compose --env-file .env.docker.example config --quiet` PASS; CI-parity Gitleaks (`gitleaks dir . --config .gitleaks.toml --redact --no-banner` across all `624` tracked + non-ignored files, `5.54 MB`): **`0` leaks**.
- **Immutable Baselines Confirmed:** `V1`–`V8` (`0` new migrations, zero `V9`), 6 frozen Phase 1 docs, 4 archives, `eval/`, `fixtures/synthetic/`, `docs/evaluation/EVALUATION-REPORT.md`, `frontend/`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, and `MatchingEngine.java` untouched.

### Round 1 Findings

1. **`TG44-R1-H1` (`HIGH` — Header `x-tg-attempt` Retry Cap Dropped in `ResumeDeliveryRouter.execute()` & Downgraded on `defer()`):**
   - **Locations:** `backend/src/main/java/com/talentgraph/ai/resumes/messaging/ResumeDeliveryRouter.java:45-96` and `backend/src/main/java/com/talentgraph/ai/resumes/messaging/ResumeJobPublisher.java:43-45`.
   - **Proof:** `ResumeDeliveryRouter.route(message, counters)` validates `counters.attempt()` (`1..maxAttempts`), then calls `execute(message, result.job())` without passing `counters`. On `PublishStatus.RETRY_SCHEDULED` (`line 66`), `execute()` calls `retry(message, job.attempts(), 0)` which checks ONLY `job.attempts() >= maxAttempts` (`line 87`) and republishes with `x-tg-attempt = job.attempts() + 1`. Consequently:
     1. Whenever `ProcessingJobWorker` returns `RETRY_SCHEDULED` without net `attempts` advancement (for example the duplicate-target revocation flip at `ProcessingJobWorker.java:618-629` where `attempts = GREATEST(0, attempts - 1)`), or if a message arrives already at `x-tg-attempt == maxAttempts` (`3`) while DB `attempts` is `1`, `execute()` ignores `counters.attempt()` and re-enqueues it with a lower `x-tg-attempt` (`2`), enabling unbounded retry cycles in violation of [TASK-BRIEF.md](TASK-BRIEF.md) §2.2 and the approved plan (*"enforce `maxAttempts` (default 3) on DB and header"*).
     2. On `NOT_DUE_YET`, `defer()` (`line 83`) calls `retry(message, result.attempts(), counters.deferred() + 1)`, downgrading `x-tg-attempt` to `result.attempts() + 1` whenever `counters.attempt() > result.attempts() + 1`.
   - **Required Fix:** Pass `counters` into `execute(message, result.job(), counters)`. On `RETRY_SCHEDULED`, compute `int effectiveAttempts = Math.max(job.attempts(), counters.attempt());` — if `effectiveAttempts >= maxAttempts`, dead-letter `ATTEMPTS_EXHAUSTED` instead of retrying; otherwise publish to tier `job.attempts() <= 1 ? FIRST : SECOND` with strictly monotonic `x-tg-attempt = effectiveAttempts + 1`. On `NOT_DUE_YET` (`defer`), preserve `int nextHeaderAttempt = Math.max(result.attempts() + 1, counters.attempt());` (never downgrade `x-tg-attempt`, keeping `MAX_DEFERRALS = 3` fallback to DB polling). Add regression unit tests in `ResumeDeliveryRouterTest` covering both vectors.

2. **`TG44-R1-M1` (`MEDIUM` — Credential Template/Unicode Bypass, Null NPEs at Codec/Properties/Router Boundaries, and `classifyMiss()` Exhausted `PENDING` Classification):**
   - **Locations:** `backend/src/main/java/com/talentgraph/ai/resumes/messaging/RabbitMqProperties.java:34,53-65`, `ResumeMessageCodec.java:43-46,66-72`, `ResumeDeliveryRouter.java:29-31`, and `ProcessingJobWorker.java:383-394`.
   - **Proof:**
     - `RabbitMqProperties.credential()` uses case-sensitive `value.startsWith("CHANGE_ME_LOCAL_")` (`line 59`), allowing lowercase/mixed-case placeholders (`change_me_local_...`, `Change_Me_...`) and invisible Unicode format/surrogate code points (`Cf`/`Cs`, e.g., ZWSP `\u200b`, since `Character.isISOControl('\u200b')` returns `false`). Passing `null` for any topology name in `RabbitMqProperties` (`line 34`) throws `NullPointerException` inside `List.of(...)` instead of `IllegalArgumentException`.
     - `ResumeMessageCodec.decode(null)` (`line 44`) throws raw `NullPointerException` instead of `IllegalArgumentException`; `checkFields()` calls `asText("")` without enforcing `isTextual()` on `enqueuedAt`/`messageId`/`jobId`/`correlationId`; `ResumeDeliveryRouter.counters(null)` (`line 30`) throws `NullPointerException` instead of fail-closed `IllegalArgumentException`.
     - `ProcessingJobWorker.classifyMiss()` (`line 387`) returns `IN_FLIGHT_OR_LOCKED` for a `PENDING` row whose `attempts >= props.maxAttempts()` instead of `ALREADY_TERMINAL`.
   - **Required Fix:** Harden `RabbitMqProperties.credential()` to reject case-insensitive `change_me_` (`Locale.ROOT`) and Unicode `Cc`/`Cf`/`Cs` code points, and guard null names in `RabbitMqProperties` with `IllegalArgumentException`. Guard `bytes == null` in `ResumeMessageCodec.decode()`, enforce `isTextual()` on string fields in `checkFields()`, guard `headers == null` in `ResumeDeliveryRouter.counters()`, and tighten `ProcessingJobWorker.classifyMiss()` so `busy` is `"PROCESSING".equals(state) || ("PENDING".equals(state) && attempts < props.maxAttempts())`. Add unit regression coverage for each check.

3. **`TG44-R1-M2` (`MEDIUM` — `TG-044/verify.py` `cleanup()` Race Can Leak Disposable Containers/Network + Missing Static Checks on `application*.yml` & Privacy DTOs):**
   - **Locations:** `docs/coordination/tasks/TG-044/verify.py:119-127, 198-216`.
   - **Proof:**
     - `cleanup()` (`lines 120–125`) checks `docker ps -aq` for the `--rm` runner container and then calls `docker("rm", "-fv", runner)` with `check=True`. If Docker's `--rm` finishes auto-removing the runner container between `ps` and `rm`, `docker rm -fv` exits non-zero and aborts `cleanup()` **before** removing PostgreSQL, RabbitMQ, and the isolated Docker network — leaking disposable infrastructure!
     - `verify_settings()` (`lines 198–216`) omits static validation of `application.yml` / `application-test.yml` (`RabbitAutoConfiguration` exclusion, `app.messaging.rabbitmq.enabled` safe default, zero `guest`/literal password) and omits forbidden PII / raw-CV field checks (`objectKey`, `rawText`, `extractedText`, `email`, `phone`, `profileId`) on `ResumeProcessingMessage.java` and `DeadLetterEvent.java`.
   - **Required Fix:** Execute every `docker rm -fv` and `docker network rm` in `cleanup()` best-effort (`check=False`), then assert both zero remaining containers (`docker ps -aq --filter name=<net>`) and zero remaining network (`docker network ls -q --filter name=^<net>$`). Extend `verify_settings()` to parse `application.yml` / `application-test.yml` and assert zero forbidden PII/CV fields in `ResumeProcessingMessage.java` and `DeadLetterEvent.java`.

4. **`TG44-R1-L1` (`LOW` — Unset `ReturnsCallback` Emits Spring AMQP `WARN` on Mandatory Return + Unpinned `HOME=/tmp` in Containerized Maven Runner):**
   - **Locations:** `backend/src/main/java/com/talentgraph/ai/resumes/messaging/RabbitMqConfiguration.java:49-54` and `docs/coordination/tasks/TG-044/verify.py:69-75`.
   - **Proof:**
     - Bytecode inspection of `spring-rabbit-3.2.12.jar` (`RabbitTemplate.handleReturn`, offsets 94–118) confirmed that when `template.setMandatory(true)` is set without `template.setReturnsCallback(...)`, mandatory unroutable returns populate `CorrelationData.getReturned()`, **but `RabbitTemplate.handleReturn` also logs `WARN Returned message but no callback available`**, violating the `NFR-08` zero-warning gate if triggered.
     - In `TG-044/verify.py:70-75`, the Maven container runs as `--user 1000:1000 --workdir /tmp` without pinning `HOME=/tmp` in `env`, which can cause Maven/Java home-directory warnings on Linux runners where UID 1000 has no writable home.
   - **Required Fix:** Register a redacted `ReturnsCallback` on `RabbitTemplate` (logging only fixed safe status / reply code at `INFO` without payload or headers) and verify mandatory-return behavior with zero `WARN` in `ResumeJobPublisherTest` or `RabbitMqPropertiesTest`; set `HOME="/tmp"` in `TG-044/verify.py` `live_gate()` container `env`.

### Round 1 `SEC-STD-001` 8-Dimension Scorecard (`5/8` PASS)

| # | Dimension | Status | Notes |
| --- | --- | --- | --- |
| 1 | AuthN / AuthZ / Data Privacy & Split Isolation | **PASS** | Minimal opaque `resume-job-v1` envelope; sanitized poison DLQ (`DeadLetterEvent`); zero PII/CV text/`objectKey` in broker payloads or logs; internal-only RabbitMQ with zero published ports. |
| 2 | Input / Parser / Injection & Path Safety | **FAIL** | `TG44-R1-M1` case-sensitive `CHANGE_ME_LOCAL_` & Unicode `Cf`/`Cs` bypass in `credential()`, plus null NPEs in `decode()`/`counters()`/`RabbitMqProperties`. |
| 3 | LLM / Pipeline / Responsible AI Fidelity | **PASS** | Stage 1 + Stage 2 mock extraction, `V1`–`V8` durable job state, source-revision/generation fencing, and one-logical-result idempotency verified across 7/7 live ITs. |
| 4 | Concurrency / Resource & Data Integrity | **FAIL** | `TG44-R1-H1` drops `counters.attempt()` in `execute()` and downgrades `x-tg-attempt` in `defer()`; `TG44-R1-M2` `cleanup()` race can leak disposable IT containers/networks. |
| 5 | Budget & Fail-Closed Spend Guards (`USD 0.00 / USD 20.00`) | **PASS** | `USD 0.00` actual spend verified across all unit, PostgreSQL 18, and live RabbitMQ ITs; `USD 20.00` cap and mock defaults intact. |
| 6 | Frontend Security & Accessibility | **PASS** | `frontend/` untouched (`0` diffs vs `b8940ab`). |
| 7 | NFR-08 Telemetry & Secret / Synthetic Privacy Hygiene | **PASS** | `0` Gitleaks leaks across `624` files (`5.54 MB`), `0` warnings across all 3 Maven logs, `correlationId` propagated and cleared in `finally`; minor mandatory-return `WARN` suppression tracked in `TG44-R1-L1`. |
| 8 | Code Quality, Verifier & Test Integrity | **FAIL** | `TG44-R1-H1` header cap gap; `TG44-R1-M1` `classifyMiss()` exhausted `PENDING` edge case; `TG44-R1-M2` `verify_settings()` missing `application*.yml` & DTO privacy checks; `TG44-R1-L1` container `HOME=/tmp`. |

---

## Round 2 Audit (`TG-044 v0.2.0` — `2026-12-23`) — **`REVIEW_PASS`**

- **Audited Fingerprint (`28` non-Markdown files, canonical `raw_digest` SHA-256):** **`9927c451e24fcc273441cad8cb2eebe49bdc15fd247e79e5c8ca6006e18548f5`** — **EXACT MATCH**.
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`4/4` Round 1 findings VERIFIED CLOSED**; `0` regressions; **`8/8` `SEC-STD-001` dimensions PASS**).

### Empirical Round 1 Finding Closures (`4/4` Verified Closed)

1. **`TG44-R1-H1` (`HIGH`) — CLOSED:** `ResumeDeliveryRouter.execute(message, result.job(), counters)` computes `effectiveAttempts = Math.max(job.attempts(), counters.attempt())`, dead-lettering `ATTEMPTS_EXHAUSTED` when `>= maxAttempts` and publishing monotonic `x-tg-attempt = effectiveAttempts + 1` on tier `job.attempts() <= 1 ? FIRST : SECOND`; `defer()` preserves `Math.max(result.attempts() + 1, counters.attempt())` while retaining the `MAX_DEFERRALS = 3` handoff to DB polling. Verified via `ResumeDeliveryRouterTest` (`refundedAttemptAdvancesDeliveryBudgetWithoutChangingTier`, `refundedAttemptCannotRestartExhaustedDeliveryBudget`, `earlyDeliveryPreservesHigherHeaderAndStopsAtDeferralLimit`).
2. **`TG44-R1-M1` (`MEDIUM`) — CLOSED:** `RabbitMqProperties.credential()` rejects case-insensitive `change_me_` (`Locale.ROOT`) and Unicode `CONTROL`/`FORMAT`/`SURROGATE` (`Cc`/`Cf`/`Cs`) code points, and constructor validates null topology names with `IllegalArgumentException`; `ResumeMessageCodec` rejects `bytes == null` and requires `isTextual()` on all five string fields; `ResumeDeliveryRouter.counters(null)` throws `IllegalArgumentException`; `ProcessingJobWorker.classifyMiss()` classifies exhausted `PENDING` (`attempts >= maxAttempts`) as `ALREADY_TERMINAL`. Verified via `RabbitMqPropertiesTest`, `ResumeMessageCodecTest`, `ResumeDeliveryRouterTest`, and `ProcessingJobWorkerUnitTest` (`559/559` PASS).
3. **`TG44-R1-M2` (`MEDIUM`) — CLOSED:** `TG-044/verify.py:cleanup()` executes all container and network removals best-effort (`check=False`) before verifying zero leftover containers and zero leftover network (independent simulated `--rm` race probe `CLEANUP_RACE_TOLERATED: True`); `verify_settings()` validates `application.yml` & `application-test.yml` (`RabbitAutoConfiguration` exclusion, safe `enabled` default, zero `guest`/password/dotted overrides; `4/4` independent adversarial profile probes rejected) and prohibits PII/CV fields in `ResumeProcessingMessage.java` & `DeadLetterEvent.java`.
4. **`TG44-R1-L1` (`LOW`) — CLOSED:** `RabbitMqConfiguration.resumeTemplate()` registers a redacted `ReturnsCallback` logging `"resume_broker_publish status=RETURNED replyCode={}"` at `INFO` with zero `WARN` and zero untrusted body/headers (verified via real Logback `ListAppender` in `ResumeJobPublisherTest.mandatoryReturnLogsOnlySafeStatusAndCodeAtInfo()`); `TG-044/verify.py:live_gate()` sets `HOME="/tmp"` in the containerized Maven runner `env`.

### Independent Round 2 Gate Evidence (`2026-12-23`, `USD 0.00 / USD 20.00`)

- **Maven Unit & MockMvc (`mvn.cmd -o -B test`):** **`559/559` PASS** (`0` failures/errors/skipped), `NFR-08`: **`0` warnings**, `correlationId` present, `0` sensitive patterns.
- **Live Host PostgreSQL 18 (`-Dgroups=postgres-it`):** **`116/116` PASS** (`0` failures/errors/skipped), `NFR-08`: **`0` warnings**, `0` sensitive/credential leaks.
- **Live Disposable Docker Stack (`python -I -B docs/coordination/tasks/TG-044/verify.py --rabbitmq-it`):** **`7/7` PASS** on `pgvector/pgvector:pg18` + `rabbitmq:4.4.2-alpine` + `maven:3.9-eclipse-temurin-21` (`0` published host ports, `0` warnings, `0` leaks, stack `tg044-352f623b3470` removed cleanly with zero residual containers or networks verified via `docker ps -a` / `docker network ls`).
- **Governance, Compose & Secrets:** `git diff --check` PASS; `TG-044/verify.py` PASS (`1,360` local Markdown links/anchors); dynamic CI latest verifier selector resolved `TG-044/verify.py` PASS; `verify_cr002.py` PASS; `test_scheduler.py` PASS; `docker compose --env-file .env.docker.example config --quiet` PASS; CI-parity Gitleaks (`gitleaks dir . --config .gitleaks.toml --redact --no-banner` across `625` tracked + non-ignored files, `5.57 MB`): **`0` leaks**.
- **Immutable Baselines Confirmed:** `V1`–`V8` (`0` new migrations, zero `V9`), 6 frozen Phase 1 docs, 4 archives, `eval/`, `fixtures/synthetic/`, `docs/evaluation/EVALUATION-REPORT.md`, `frontend/`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, and `MatchingEngine.java` untouched.

### Final 8-Dimension `SEC-STD-001` Scorecard (`8/8` PASS)

| # | Dimension | Status |
| --- | --- | --- |
| 1 | AuthN / AuthZ / Data Privacy & Split Isolation | **PASS** |
| 2 | Input / Parser / Injection & Path Safety | **PASS** |
| 3 | LLM / Pipeline / Responsible AI Fidelity | **PASS** |
| 4 | Concurrency / Resource & Data Integrity | **PASS** |
| 5 | Budget & Fail-Closed Spend Guards (`USD 0.00 / USD 20.00`) | **PASS** |
| 6 | Frontend Security & Accessibility | **PASS** |
| 7 | NFR-08 Telemetry & Secret / Synthetic Privacy Hygiene | **PASS** |
| 8 | Code Quality, Verifier & Test Integrity | **PASS** |

---

**Next Action:** Execution & DB slots returned to **Codex** for delegated technical acceptance (**44/58 ACCEPTED**, **Phase 7 `1/8`**, **`M7.1` `1/4`**), official record sync, local commit on `feature/TG-044-rabbitmq-retry-dlq`, and opening **`feature/TG-045-transactional-outbox-recovery`** (Phase 7 `M7.1` `2/4`) for Antigravity to publish `TG-045/TASK-BRIEF.md`.

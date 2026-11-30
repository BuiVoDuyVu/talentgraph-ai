# TG-012 Spring Boot Setup

TG-012 v0.1.0 READY_FOR_REVIEW · brief v1.0.0 · M2.1 · 2026-11-30

Standing authorization covers this roadmap task. TG-011 passed independent review and received technical acceptance. The current branch is feature/TG-012-spring-boot-setup, based on local main at cca91219a27d64b1d49255391589972d56db4209 per the brief. Recorded incremental cost is USD 0. Progress is 11/58.

## Implementation and findings

Java 21 and Spring Boot 3.5.16 host seven module packages in one deployable application. Identity serves liveness and readiness. Shared filters generate a server UUID and clear MDC in finally. Controller advice rejects invalid requests with safe route templates and sanitized field errors. Readiness aggregates indicator beans behind a generic 503 and Retry-After 5. The aiusage configuration validates mock defaults and the lifetime cap at startup.

- TG12-F-001. A foreign preflight previously escaped controller advice. CorsConfig now sets HTTP 403, JSON and no-store on the response. Its injected mapper serializes ROLE_DENIED, Forbidden, the request UUID (fresh UUID fallback), clock instant, safe /api/v1 path, retryable false and an empty field-error list omitted on the wire. The preflight regression now checks the response fields and compares the body UUID with the filter header.
- AUTO-F-001. The process probe matches the standalone exec token and excludes idle exec-server. Probe failures still prevent overlapping dispatch.
- AUTO-F-002. The parser preserves ISO reset timestamps and resolves the observed CLI time against the local calendar, advancing one day when the time has passed or equals the observation. Eligibility includes the existing five-minute buffer.
- AUTO-F-003. Unknown resets wait 30, 60, 120, 240 and 360 minutes. The sixth consecutive failure clears the retry deadline and fences dispatch with MAX_RETRIES_EXCEEDED. Success clears the counter.
- TG12-F-002. Synchronized the board, event log, handoff, change log, project context, budget, knowledge base and interview handbook. Authorization, implementation and review submission are distinct events.

## Backend source inventory

Generated Maven target output is excluded.

- `backend/pom.xml`
- `backend/src/main/java/com/talentgraph/ai/administration/package-info.java`
- `backend/src/main/java/com/talentgraph/ai/aiusage/config/AiBudgetProperties.java`
- `backend/src/main/java/com/talentgraph/ai/aiusage/package-info.java`
- `backend/src/main/java/com/talentgraph/ai/discovery/package-info.java`
- `backend/src/main/java/com/talentgraph/ai/identity/package-info.java`
- `backend/src/main/java/com/talentgraph/ai/identity/web/HealthController.java`
- `backend/src/main/java/com/talentgraph/ai/profiles/package-info.java`
- `backend/src/main/java/com/talentgraph/ai/recruitment/package-info.java`
- `backend/src/main/java/com/talentgraph/ai/resumes/package-info.java`
- `backend/src/main/java/com/talentgraph/ai/shared/api/ApiErrorCode.java`
- `backend/src/main/java/com/talentgraph/ai/shared/api/ApiErrorResponse.java`
- `backend/src/main/java/com/talentgraph/ai/shared/api/ApiException.java`
- `backend/src/main/java/com/talentgraph/ai/shared/api/FieldErrorDetail.java`
- `backend/src/main/java/com/talentgraph/ai/shared/api/GlobalExceptionHandler.java`
- `backend/src/main/java/com/talentgraph/ai/shared/config/AppProperties.java`
- `backend/src/main/java/com/talentgraph/ai/shared/config/JacksonConfig.java`
- `backend/src/main/java/com/talentgraph/ai/shared/config/TimeConfig.java`
- `backend/src/main/java/com/talentgraph/ai/shared/health/ReadinessIndicator.java`
- `backend/src/main/java/com/talentgraph/ai/shared/health/ReadinessService.java`
- `backend/src/main/java/com/talentgraph/ai/shared/web/CorrelationIdFilter.java`
- `backend/src/main/java/com/talentgraph/ai/shared/web/CorsConfig.java`
- `backend/src/main/java/com/talentgraph/ai/shared/web/SecurityHeadersFilter.java`
- `backend/src/main/java/com/talentgraph/ai/TalentGraphApplication.java`
- `backend/src/main/resources/application-local.yml`
- `backend/src/main/resources/application-test.yml`
- `backend/src/main/resources/application.yml`
- `backend/src/test/java/com/talentgraph/ai/AiBudgetPropertiesTest.java`
- `backend/src/test/java/com/talentgraph/ai/CorrelationIdFilterTest.java`
- `backend/src/test/java/com/talentgraph/ai/HealthAndErrorContractWebTest.java`
- `backend/src/test/java/com/talentgraph/ai/ModularMonolithStructureTest.java`
- `backend/src/test/java/com/talentgraph/ai/TalentGraphApplicationTests.java`

## Verification

Run from the workspace root using Windows Python. The scheduler suite uses temporary checkpoints and simulated worker outcomes.

```text
python -I -B scripts/automation/test_scheduler.py
PASS isolated checkpoint recovery, mutex exclusion, external writer, pause/resume, stop, quota reset+5, standalone exec, local AM/PM rollover, 30-360 minute backoff and six-failure fence, agent failure, overdue dispatch, crash fence, successful-key dedup and TG-058 stop
```

Scheduler exit 0.

```text
python -I -B docs/coordination/tasks/TG-012/verify.py
PASS upstream SHA-256 6/6
PASS local Markdown links and anchors 348
PASS historical ZIP and three extracted documents
PASS workspace credential-pattern scan, zero matches
PASS distinct accepted tasks 11/58
PASS mock defaults, empty provider key and placeholder credentials
```

Static verifier exit 0. Credential and personal-email patterns cover workspace source, documents and archived contents, excluding Git internals, generated Maven target output and Python bytecode caches.

## Independent verification and boundaries

Round 0 compiled 23 main and five test sources. Antigravity observed 18 tests, 17 passed, one error in foreignPreflightDenied and zero skipped before the fix. Codex did not rerun Maven because of the sandbox JDK ct.sym ACL. Antigravity owns post-fix `mvn.cmd -o test` from backend/ with Java 21 and the live Spring Boot startup and localhost HTTP check. Verify health, readiness and foreign OPTIONS on the running service. Round 1 verdict and technical acceptance are pending.

NOT_VERIFIED: PostgreSQL and journal readiness (TG-014), Docker Compose (TG-015), authentication and RBAC (TG-016), CI (TG-017), load and latency (TG-050). The readiness interface supports future dependencies without changing the public API. Capacity claims require TG-050 measurements.

[Task brief](TASK-BRIEF.md) · [Independent audit](REVIEW-REPORT.md)

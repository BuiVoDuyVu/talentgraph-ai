# TG-045 v0.2.1 — Transactional Outbox & Recovery

Antigravity authored [brief v1.0.0](TASK-BRIEF.md) and approved the plan in the [shared handoff](../../WORKFLOW-STATUS.md). Codex implemented the change on `feature/TG-045-transactional-outbox-recovery` from TG-044 acceptance commit `2aa6e7242a1499e205abdf87840792b35051ab0d`. The accepted baseline remains 44/58, Phase 7 1/8 and M7.1 1/4 pending independent SEC-STD-001 review. All exercises use synthetic data, mock AI, disabled paid dispatch and an empty provider key. Incremental and cumulative spend are USD 0.00 under the USD 20.00 cap.

## Round 2 remediation

Antigravity's [Round 2 review](REVIEW-REPORT.md) verified all three Round 1 fixes, including 14/14 rejected verifier mutations. The independent PostgreSQL run then exposed **TG45-R2-M1 (MEDIUM)**. The D1 profile deletion test received HTTP 429 during sign-in and the run finished at 121/122. The earlier local 122/122 result depended on timing. Both test classes could issue 13 login requests from the same peer within one minute. The production limit remains 10 per minute.

| Test harness | Change for TG45-R2-M1 | Isolation and coverage |
| --- | --- | --- |
| `ResumeUploadAndCleanupIT` | Three outbox regressions seed a synthetic account, profile, resume and pending job directly in PostgreSQL. The same transaction calls the real `OutboxWriter.enqueue`. Those tests make zero session requests. The four HTTP scenarios retain their ten logins. | No screening row is needed in the minimal fixture. The null-profile prelock and purge, JDBC check before the parent delete, version mismatch and lowered attempt limit assertions remain in place. |
| `ResumeRabbitMqIT` | `@BeforeAll` signs in one candidate and one admin and creates one candidate profile. Each upload copies the shared headers before adding its own idempotency key. | `@BeforeEach` deletes screening results, extractions, outbox events, jobs and resumes in one transaction so the same DOCX can be used independently. `@AfterAll` checks the fresh disposable database for exactly two sessions and one profile. |

Only these two test sources changed among the 26 non-Markdown files. No production setting, rate limiter, migration, verifier or CI workflow changed in v0.2.1. There is no login retry or delay to wait out the limiter.

## Round 1 remediation

Antigravity requested changes to v0.1.0 in the [Round 1 review](REVIEW-REPORT.md). Codex checked the findings against the reviewed 26-file candidate and reproduced the verifier bypasses in memory. The following evidence describes v0.2.0.

| Finding | Change in v0.2.0 | Regression evidence |
| --- | --- | --- |
| TG45-R1-M1 · MEDIUM | The TG-045 verifier walks every mapping, sequence and scalar in all three profiles. It rejects dotted messaging overrides, unsafe broker values, duplicate keys, YAML aliases and password settings outside the two exact PostgreSQL paths and placeholders. The PostgreSQL profile must inherit RabbitMQ and Spring auto-configuration. The verifier checks the scheduled method, atomic guard and release, bean condition and absence of warning or error calls in the relay, scheduler and wake-up. | Seven review bypasses rejected. Nested sequence entries, swapped or missing placeholders, altered flags and logging calls were also rejected. The TG-044 helper remains pinned and unchanged. |
| TG45-R1-M2 · MEDIUM | D1 and D2 lock outbox rows by ascending event ID after jobs, screening and extraction. D2 selects job IDs solely by resume ID for the explicit outbox delete. | The PostgreSQL test removes the profile-scoped screening fixture, prelocks with a null profile ID and observes one event. A JDBC spy verifies zero events immediately before executing the real parent delete, so cascading deletion cannot mask a missed purge. |
| TG45-R1-L1 · LOW | Phase 0 reclaims expired leases, fails pending events at or over the configured limit and cancels obsolete work including mismatched processing versions. Each statement has its own bounded, ordered selection with locked rows skipped. All three share one short transaction. | Unit assertions cover SQL predicates, parameter order and transaction boundaries. Two additional PostgreSQL cases exercise the relay without publisher calls. A version change yields CANCELLED with JOB_NOT_PENDING and zero attempts. A two-attempt row with an hour of backoff at the new limit of two becomes FAILED with ATTEMPTS_EXHAUSTED and generation advances from 3 to 4. |

The exhausted-row update runs before cancellation. A pending row selected by that update receives the exhaustion code even if it also qualifies for cancellation. Neither transition modifies the processing job.

## Implementation

- **Single transaction.** A new upload or Admin approval inserts the job, screening and outbox event together. The actual approval entry point is `ScreeningService.decideScreeningUnderLock`. The writer requires an existing transaction. A replay returns the existing upload before enqueue. Unconditional codec and writer beans with lazy JDBC support broker-disabled operation and DB-free test contexts.
- **V9.** The Resumes module owns `public.outbox_event`. A unique job and event-type pair prevents duplicate creation. The event UUID is also the message UUID. The JSONB check fixes the six fields, ties their identifiers to columns and limits serialized size to 4096 bytes. The relay decodes the stored envelope and checks message ID, job ID, processing version and correlation ID again. Closed status and error sets exclude exception text. The app role receives DML only. Two partial indexes cover pending and expired work. The job index supports deletion.
- **Privacy.** Claims join the job, resume and profile. A revoked source prevents claiming. D1 and D2 explicitly remove related outbox events before processing jobs. A cascading FK covers direct job deletion. A frame already in RabbitMQ can outlive revocation, so consumer-side checks remain necessary. No CV content, contact details, storage key or credentials belong to the event.
- **Wake-up and recovery.** Only the persisted ID triggers the after-commit fast path. Errors leave the committed response and object intact. A scheduled sweep requires both broker and relay enablement, with a single-flight guard per process. Test profiles disable scheduled sweeps. The PostgreSQL processing scheduler and DB readiness check are unchanged. Outbox failure does not mark a processing job failed.

## Transaction boundaries

| Step | Behavior |
| --- | --- |
| Maintenance | In bounded ID order, reclaim expired publishing leases, bump generation and back off or exhaust. Fail pending rows at the attempt ceiling even during backoff. Cancel pending events for revoked sources, terminal jobs and version mismatches. A matching PROCESSING job alone leaves its pending event available for recovery. |
| Claim | The targeted and polling paths share the eligibility query. Lock only the outbox row using `SKIP LOCKED`, increment generation and attempts, assign a DB-clock lease and commit. |
| Publish | Suspend the caller's transaction context. Validate the envelope, set the event correlation in MDC, issue a persistent mandatory publish and await correlated confirmation. Restore the caller's MDC in a finally block. |
| Finalize | A short write requires matching ID, PUBLISHING state, generation and unexpired lease. An ACK without a return marks PUBLISHED. A return, unavailable broker or unconfirmed delivery gets a safe code. A stale update affects zero rows. |

Each short SQL phase uses `PROPAGATION_REQUIRES_NEW`. Broker I/O runs with `PROPAGATION_NOT_SUPPORTED`. An invalid or inconsistent envelope is withheld from the broker and follows the bounded unconfirmed path. Defaults are a one-second sweep, 20 events per batch, a 30-second lease and five attempts. Backoff doubles from one second to the configured 30-second ceiling. Final exhaustion records `ATTEMPTS_EXHAUSTED`. Consumer retry and sanitized dead letters keep their own TG-044 limits.

The delivery guarantee allows repeated sends. When an ACK arrives before a crash, a later lease holder can resend the same immutable identity. Versioned job claims, publication fencing and the extraction primary key protect one logical result. An external call interrupted mid-flight may run again. The acceptance metric covers the defined duplicate and restart scenarios. No production throughput or latency claims are made.

## Reproduction

Use Java 21, Maven and the dedicated loopback PostgreSQL 18 test database. Run Maven groups sequentially in `backend/`. Use the repository root for Python and Docker commands and `frontend/` for npm commands.

~~~text
mvn.cmd -o -B test
mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=
python -I -B docs/coordination/tasks/TG-045/verify.py --rabbitmq-it
python -I -B docs/coordination/tasks/TG-045/verify.py
python -I -B docs/change-requests/verify_cr002.py
python -I -B scripts/automation/test_scheduler.py
docker compose --env-file .env.docker.example config --quiet
npm.cmd run format:check
npm.cmd run lint
npm.cmd run typecheck
npm.cmd test
npm.cmd run build
git diff --check
~~~

The live harness uses a warm read-only Maven cache, disposable source copy, internal Docker network, pgvector PostgreSQL 18, RabbitMQ 4.4.2 Alpine and Java 21 Maven sharing the PostgreSQL network namespace. The runner uses UID 1000, HOME=/tmp and a read-only Maven cache. The test harness generates private credentials and verifies logs before teardown. The CI step selects the TG-045 live verifier. The historical TG-044 file stays unchanged. Its pinned helper functions provide broker configuration checks, bootstrap and cleanup. TG-045 owns the nine-migration inventory, SQL and relay guards, twelve-case assertion and direct CR-002 chain.

## v0.2.1 verification on 2026-12-23

All results below are local. The hosted GitHub Actions workflow was not dispatched. This revision reran the requested test, format, governance and secret checks. The broader frontend and infrastructure results below belong to the previous revision.

| Gate | Observed result |
| --- | --- |
| Java 21, offline Maven | **585/585** unit and MockMvc tests passed with no failures, errors or skips. |
| PostgreSQL 18.0 | **122/122** passed in one continuous `postgres-it` run with no class or method filter. Flyway validated V1 through V9. Surefire recorded **7/7** in `ResumeUploadAndCleanupIT` in 33.978 seconds. All three SQL-seeded cases passed. The D1 profile deletion scenario ran last in the class and completed without a 429. |
| Disposable RabbitMQ | **12/12** passed in 38.57 seconds with a single candidate profile and two sessions confirmed at class teardown. The disposable stack exposed no host ports. Cleanup and a separate inventory check confirmed zero TG-045 containers and networks. |
| NFR-08 | The CI log check examined `unit.log`, `postgres.log` and `rabbitmq.log` using the runtime test credentials. Zero warnings and zero detected sensitive matches. |
| Formatting and governance | `npm.cmd run format:check`, direct TG-045 verification, the CI selector resolving TG-045, standalone CR-002, scheduler tests and `git diff --check` passed. |
| Secrets and scope | CI-parity Gitleaks found zero leaks across 641 tracked and non-ignored files. Comparison against the Round 2 candidate found exactly two changed test sources and 24 byte-identical non-Markdown files. |

For the secret check, the CI candidate contains the paths returned by `git ls-files --cached --others --exclude-standard`. The command in the isolated copy was `gitleaks dir . --config .gitleaks.toml --redact --no-banner`. The live class assumes a fresh disposable database. Its teardown assertions count sessions and profiles across that database.

## v0.2.0 verification on 2026-12-23

These results cover the revised working tree on the local host and an isolated Docker stack. No hosted workflow was dispatched.

| Gate | Result |
| --- | --- |
| Java 21 and Maven | **585/585** unit and MockMvc tests passed with zero skips. The 13 cases in `OutboxRelayServiceTest` include lowered retry limits, version mismatch and the Phase 0 transaction sequence. |
| Host PostgreSQL 18.0 | **122/122** passed on the dedicated loopback test database. Flyway validated all nine migrations with schema version 9 already current. The three new regression cases in `ResumeUploadAndCleanupIT` passed in isolation and again inside the full count. |
| Live Docker | **12/12** passed with zero skips on PostgreSQL 18, RabbitMQ 4.4.2 Alpine and Maven with Java 21. Docker inspection confirmed an internal network, no host bindings, Maven UID 1000 and HOME=/tmp. The live log recorded 11 outbox transitions to PUBLISHED, two pending retries and one FENCED_ABORTED completion. Independent post-run inventories found zero TG-045 containers and zero networks. |
| NFR-08 | The CI log checker examined unit, host PostgreSQL and live broker logs with the runtime credentials. The targeted PostgreSQL log passed the same warning and sensitive-data checks. Zero warnings and zero detected leaks. |
| Format and frontend | Java and frontend format check, lint, typecheck, **75/75** Vitest tests in 16 files and production build passed. |
| Infrastructure | Compose configuration passed. Trivy 0.76.2 with cached checks found zero HIGH or CRITICAL misconfigurations on either Dockerfile. The workflow TG044 policy passed the real Compose file and rejected the exposed-port control as HIGH. This covers configuration only. |
| Governance | The TG-045 verifier passed directly and via the CI latest selector. Standalone CR-002, scheduler tests and `git diff --check` passed. The CI Gitleaks command found zero leaks across 641 tracked and non-ignored candidate files, including the Round 1 review. |

### Verifier regression controls

The probes supplied altered content through the broker helper's read function in memory. They left the actual profiles and the TG-044 verifier untouched. All seven changes below passed the reconstructed v0.1.0 verifier and were rejected by v0.2.0.

| Input | Mutation |
| --- | --- |
| Test profile | Place `messaging.outbox.relay-enabled` under `app` and enable it. |
| PostgreSQL profile | Place `outbox.relay-enabled` under `app.messaging` and enable it. |
| PostgreSQL profile | Enable a dotted `messaging.rabbitmq.enabled` key under `app`. |
| PostgreSQL profile | Add `spring.rabbitmq` with a guest username and a broker URI. |
| PostgreSQL profile | Override `spring.autoconfigure.exclude` with an empty list. |
| OutboxRelayScheduler | Reverse the arguments to `compareAndSet`. |
| RabbitMqConfiguration | Remove the condition from the scheduler bean. |

A further **56/56** mutations were rejected across nested mappings, lists and scalars (30), PostgreSQL restrictions (12), scheduling and logging (10), and cleanup and Phase 0 predicates (4). All **64/64** earlier mutations were rejected again. Three cleanup controls and five negative plus one positive NFR-08 control passed.

## v0.1.0 baseline results on 2026-12-23

All runs were local. Codex used Java 21 and the loopback `talentgraph_test` database, then an independent disposable Docker stack. The GitHub-hosted workflow was not dispatched.

| Gate | Evidence |
| --- | --- |
| Maven unit and MockMvc | **584/584 passed** after adding two reclaim and cancellation checks to the initial 582-test run. Includes all four row-to-envelope mismatches, transaction propagation, malformed payloads, bounded backoff, exhausted delivery, redacted return handling, safe wake-up, MDC cleanup and single-flight recovery. |
| Host PostgreSQL 18 | **119/119 passed**. Flyway applied one migration, V9. Verified exact versions 1 through 9, table and FK sets, outbox checks, uniqueness, indexes, DML privileges, cascade, replay, rollback, approval and D1/D2 deletion. |
| Additional host run | **20/20 passed** with `-Dtest=PostgresSchemaAndFlywayIT,PersistentProcessingAndScreeningIT` and the same PostgreSQL group after extracting schema helpers and adding the Admin rollback assertion. These overlap the full suite. Inside the approval transaction the new job, eligible screening and outbox joined exactly once. After rollback neither job nor event remained and the API approval succeeded. |
| Live broker | **12/12 passed** in `ResumeRabbitMqIT` on `pgvector/pgvector:pg18`, `rabbitmq:4.4.2-alpine` and `maven:3.9-eclipse-temurin-21`. No tests failed, errored or skipped in any group. Docker inspection confirmed the internal network, no host bindings, Maven UID 1000 and `HOME=/tmp`. After cleanup, independent inventory queries found zero TG-045 containers and zero networks. |
| NFR-08 | The CI log check ran on the captured unit, PostgreSQL and RabbitMQ logs with the runtime test credentials. The additional host log passed the same sensitive-pattern and warning checks. Correlated request, consumer, published and fenced events were present. Zero detected leaks and zero warnings. |
| Java and frontend | Repository format check including Java, lint, typecheck, **75/75 Vitest tests in 16 files** and production build passed. The formatter also reformatted pre-existing lines in the touched upload and cleanup test. The tracked frontend remained unchanged. |
| Infrastructure | Compose config passed. Trivy 0.76.2 with cached checks found zero HIGH/CRITICAL findings on both Dockerfiles. The workflow's TG044 Rego check passed Compose and rejected a synthetic broker port mapping as HIGH. This scan covers configuration. Image packages were outside its scope. |
| Governance | Direct TG-045 verifier, dynamic CI selector resolving TG-045, standalone CR-002, scheduler tests and Git whitespace check passed. CI-parity `gitleaks dir . --config .gitleaks.toml --redact --no-banner` found zero leaks across 640 tracked and non-ignored candidate files. |
| Negative controls | 64 in-memory mutations rejected (13 DDL, 14 broker/codec/CI, 11 profile, 12 DTO, 14 relay/fence/purge). Three simulated cleanup cases verified runner auto-removal and rejection of either residual resource. The CI log checker rejected five warning or leak controls and accepted its clean control. |

## Live scenarios and test limits

The original seven scenarios covered upload and rollback, transient retry, exhaustion, poison isolation, duplicate delivery, offline publication with DB polling, and Admin approval. The original duplicate test delivered three copies and asserted one Stage 2 execution and one extraction. The rollback test now inserts a real job and event inside a transaction and verifies no event or wake-up survives rollback. The DB polling case also verifies cancellation after the job completes.

| Additional scenario | Observation |
| --- | --- |
| Outage and recovery | A closed publisher endpoint left HTTP 202, job and event PENDING, one recorded attempt, a safe BROKER_UNAVAILABLE code and no Stage 2 call. After restoring RabbitMQ, the relay waited for the real due time, published the persisted ID and completed one extraction. |
| Crash after confirm | With consumers paused, the real publisher received its ACK. A test spy dropped only the first finalization. The test expired that row's lease, observed generation 2 and a one-second backoff, then waited for eligibility. Two copies of the same event reached the queue. After restart of the listener, one Stage 2 call and one extraction completed. |
| Concurrent relays | Two barrier-synchronized sweeps claimed one event in total. One published message, one Stage 2 execution and one extraction resulted. |
| Revocation | An active PROCESSING job kept its pending event. Once the isolated resume was revoked before relay, the event became CANCELLED with JOB_NOT_PENDING, zero attempts, zero publishes and zero Stage 2 calls. |
| Stale completion | The test delayed a confirmed worker while another sweep reclaimed its expired lease. The stale finalization logged FENCED_ABORTED, with every column of the reclaimed row unchanged. A subsequent due delivery completed one extraction. |

All defined duplicate and recovery cases requiring completion produced one logical result. The v0.1.0 live log included 11 published outbox transitions, two pending retries and one fenced completion. The crash boundaries were simulated by suppressing or delaying a write and expiring one isolated lease. Recovery invoked the actual relay with scheduled sweeps disabled. The tests did not kill a JVM or restart the physical broker.

## v0.2.1 fingerprint and handoff

Canonical non-Markdown `raw_digest` SHA-256 across **26 files** is `c9a7c0d949bc1c6921e899c3fd47a82363d8b5df8c06819d3d57d6afa6f2b90d`. Sort the union of changed paths from the accepted parent and new non-ignored files, excluding Markdown. For each repository-relative path, hash its UTF-8 bytes, a NUL byte and the raw 32-byte SHA-256 of its file content. The set contains 11 production Java files, nine Java test files, three application YAML files, V9, CI and the task verifier.

V9 SHA-256 is `912335cfe6636c63e57e043312a92ec8b88174fe68bafcc544fd9fc3983d5c22`. V1 through V8, the frozen Phase 1 documents and archives, TG-044 verifier, Compose, environment examples, protected Java files and taxonomies, frontend, eval, synthetic fixtures and evaluation report match the approved baseline. The verifier retains the existing checkout allowance for the synthetic manifest's line endings.

The changes remain unstaged and uncommitted for independent SEC-STD-001 Round 3 review by Antigravity. No push or merge occurred.

See [Vietnamese interview notes](INTERVIEW-NOTES.md).

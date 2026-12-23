# TG-044 v0.2.0 — RabbitMQ, Retry & DLQ

Codex delivered the first M7.1 task on `feature/TG-044-rabbitmq-retry-dlq`, based on TG-043 acceptance commit `b8940ab1777d9b38f7574057cde1cdf512359eb7`. Antigravity authored the [brief v1.0.0](TASK-BRIEF.md) and approved the plan and four adjustments in the [shared handoff](../../WORKFLOW-STATUS.md). Accepted progress remains 43/58. The runtime uses synthetic fixtures, mock AI, disabled paid dispatch and an empty provider key. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap.

## Round 2 submission

Antigravity requested changes in the [independent Round 1 review](REVIEW-REPORT.md) of v0.1.0. Codex addressed the four findings in v0.2.0 and ran the implementation gates on 2026-12-22. The 2026-12-23 handoff preserves the tested fingerprint. Antigravity owns the independent Round 2 verdict.

| Finding | Implementation and regression evidence |
| --- | --- |
| TG44-R1-H1 | The router passes validated counters into execution. The publisher takes the DB attempt and outgoing header separately. With DB attempt 1, header 2 retries on the first tier with header 3. Header 3 at the same DB attempt produces only an `ATTEMPTS_EXHAUSTED` event. Early delivery preserves 3 and the three-deferral cap hands off to polling. |
| TG44-R1-M1 | Credentials reject any case of the `change_me_` prefix using `Locale.ROOT` and Unicode Cc, Cf and Cs. Tests cover null topology names, null bodies and headers, numeric substitutions for all five string fields, and exhausted PENDING rows at or above the limit. PROCESSING remains busy on its final attempt. |
| TG44-R1-M2 | Cleanup tolerates nonzero removal exits, then queries both container and network inventories. Three simulated Docker cases verified the auto-removal race and rejection of either leftover. Twelve profile mutations tested missing exclusions, unsafe defaults, literal passwords, guest users, dotted overrides and malformed sections across both YAML files. Twelve further probes inserted each prohibited field into each DTO. All 24 mutations were rejected. |
| TG44-R1-L1 | A mandatory return emits only a fixed status and numeric reply code at INFO. The test calls Spring's `RabbitTemplate.handleReturn` and captures the single redacted event for code 312. The Maven runner receives `HOME=/tmp`. |

The first Round 2 unit run exposed an outbound builder's read-only header map in the return fixture. Spring removes an internal header on receipt. The corrected fixture supplies mutable inbound headers to the real return handler. Application logging levels and warning checks stayed unchanged.

## Implementation and boundaries

- **Durable work.** `ResumeService` emits only on creation, after inserting both job and screening rows. `ScreeningService` emits on an approved next version under the existing transaction. `ResumeJobPublisher` sends persistent messages after commit with mandatory routing, correlated confirms and bounded connection, handshake, channel RPC and confirm waits. Publication failure preserves the committed response and uploaded file. The existing DB scheduler remains enabled in production and readiness stays database-based.
- **Concurrency.** `ProcessingJobWorker` shares the claim query, mapping and lease update across polling and targeted claims. Delivery binds the expected processing version before modifying the job. Only due, unrevoked PENDING rows below the attempt limit can be claimed. A read-only inspection classifies misses without consuming an attempt. Parsing, screening and extraction run outside the claim transaction. The existing publication checks enforce source revision, generation, live lease and revocation. The unique extraction key guards one logical result.
- **Topology.** Three durable direct exchanges serve work, retry and dead letters. Work uses `tg.resume.processing.exchange` and `resume.processing.run`. Two queues on `tg.resume.retry.exchange` expire after 5,000 or 10,000 ms and dead-letter back to work. The main DLX is `tg.resume.dlx` with key `resume.processing.dlq`. All four queues use a 10,000-message bound and reject new publishes on overflow. Prefetch is one. Default listener concurrency is one to two, capped by parser slots. No automatic requeue.
- **Data minimization.** Only schema version, message ID, job ID, processing version, correlation UUID and enqueue timestamp cross the work exchange. The codec validates size, UTF-8, types, duplicate keys, unknown fields, trailing tokens, UUIDs and versions. It never loads a header-selected class. Fresh retry headers contain bounded attempt and deferral counters. MDC is cleared in a finally block. Logs use fixed outcomes at INFO. Connection metadata at INFO is omitted to avoid printing the broker user and address.
- **Infrastructure.** Spring Boot manages the AMQP dependency. Only explicitly enabled messaging beans create connections. Compose requires runtime credentials and a healthy, private, non-management RabbitMQ service with a named volume. Enabled mode rejects missing, blank, guest and template values. The password is read from the environment to preserve TG-025 YAML checks. No broker ports are published. Both live test tags are excluded by default. The existing frontend formatter also formats whole touched Java files, including pre-existing lines in both services.

## Delivery outcomes and limitations

| Condition | Action |
| --- | --- |
| Successful or terminal domain result, fenced claim, stale version, missing, revoked, locked or duplicate job | ACK. Misses perform no parser or Stage 2 work. |
| Transient failure | Use the greater of DB attempts and the incoming header. At the limit (default three), send a sanitized exhaustion event. Otherwise increment that maximum for the header, route to tier 1 for DB attempts up to one or tier 2 thereafter, and check confirms. |
| Early delivery | Preserve the greater of the incoming header and DB attempts plus one. Defer at most three times, then ACK and let DB polling handle the due time. |
| Exhaustion or unexpected execution failure | Send a safe dead-letter notification. A live PROCESSING lease can be reclaimed after expiry. |
| Malformed or oversized delivery | Publish a new notification with a generated correlation UUID and no original body or headers. ACK after confirmation or record a safe failure and discard unsafe bytes if unavailable. |

A broker outage, queue rejection or crash between commit and send can leave a job for polling. The system does not promise exactly-once execution of external calls or guaranteed DLQ notifications during outages. Unfinished jobs stay in PostgreSQL. Work picked up by polling can finish without broker notification. Transactional outbox and restart recovery are TG-045. No V9 migration, new business module, paid API or live performance claim is included.

## Reproduction

Use Java 21 and the dedicated loopback `talentgraph_test` database for the existing PostgreSQL suite. Run Maven groups consecutively. Warm the Maven repository with the unit suite before the opt-in live gate. On Windows use `mvn.cmd` in `backend/`, then run the Python commands from the repository root.

~~~text
mvn.cmd -B test
mvn.cmd -B test -Dgroups=postgres-it -Dtest.excludedGroups=
python -I -B docs/coordination/tasks/TG-044/verify.py --rabbitmq-it
python -I -B docs/coordination/tasks/TG-044/verify.py
python -I -B docs/change-requests/verify_cr002.py
python -I -B scripts/automation/test_scheduler.py
~~~

The live gate creates a private bridge, disposable pgvector PostgreSQL 18 and RabbitMQ 4.4.2 Alpine services. The Java 21 Maven runner shares PostgreSQL's network namespace and uses the broker's private DNS alias. The Maven cache and sources are mounted read-only. The runner copies sources to disposable storage and invokes offline Maven with `-Dgroups=rabbitmq-it -Dtest.excludedGroups= -DfailIfNoTests=true`. The gate checks secrets and warning markers in the private log and removes run-owned containers, anonymous volumes and network in a finally block. CI masks a fresh credential, scans all three logs and deletes them. No credential is included in this report.

## Observed test design and corrections

In v0.2.0, Docker inspection confirmed an internal network, zero host bindings for all three containers, and UID 1000 with `HOME=/tmp` in Maven. The log recorded three `NOT_DUE_YET` deferrals, two in-flight skips, three invalid-envelope notifications, one exhaustion notification and one publisher fallback. Separate container and network queries after teardown both returned zero TG-044 resources.

During v0.1.0 testing, Docker Desktop reported its engine stopped after the first successful run. The next attempt failed before network creation. Codex restarted Docker Desktop, verified no residual TG-044 network and ran all seven cases again with zero warnings.

The first live run failed one of seven cases. An immediate queue count saw two of three publishes. Consumer logs subsequently showed two in-flight skips and one publication. The test now waits for exactly three queued deliveries before starting the consumers. The initial container also emitted a PDF fallback-font warning and a duplicate extension NOTICE. The live test now uses the approved synthetic DOCX, and the disposable migrator requests PostgreSQL WARNING and higher after vector bootstrap. No Maven warning patterns were relaxed.

| Live case | Evidence |
| --- | --- |
| Upload and rollback | Rollback produced no publish. HTTP upload completed with one extraction, zero spend and matching request/worker correlation. |
| Transient retry | Attempt one failed in the test hook. Attempt two completed through the real mock extraction delegate. No DLQ entry. |
| Exhaustion | Three failed attempts, one FAILED job with ATTEMPTS_EXHAUSTED and a sanitized DLQ event. |
| Poison | Invalid JSON, excess bytes and an unknown field each produced an isolated notification. A subsequent valid job succeeded. |
| Duplicate | Three copies delivered to two consumers produced one Stage 2 execution and one extraction. Wrong-version, locked and terminal claim checks preserved attempt counts. |
| Offline publisher | A closed loopback endpoint caused connection refusal. The upload remained PENDING and a manual DB sweep completed the job. |
| Admin approval | A synthetic NEEDS_REVIEW row with a real parsed digest was approved through the Admin API. The new version 2 job completed with matching correlation. |

The live profile disables scheduled polling to attribute completion to the broker. Retry tests use 500/750 ms TTLs. They observe a real early deferral and verify the stored 5/10-second backoff plus deterministic jitter before moving only that PENDING row's due time. The next retry still traverses RabbitMQ. These tests exercise routing and fencing, not full production wait times.

## Local verification for v0.2.0

| Gate | Observed result |
| --- | --- |
| Java 21 Maven unit and MockMvc | 559 passed, zero failed, errored or skipped. Round 1 had 543 tests. |
| Dedicated PostgreSQL 18, `postgres-it` | 116 passed, zero failed, errored or skipped. Eight Flyway versions verified. |
| Disposable PostgreSQL 18, RabbitMQ 4.4.2 and Java 21, `rabbitmq-it` | 7 passed, zero failed, errored or skipped. No broker host ports. All run-owned containers and networks removed. |
| NFR-08 | Captured unit, PostgreSQL and broker logs passed the CI regexes. The live harness also checked the generated broker and database credentials before discarding them. No Maven or runtime warnings. Five synthetic leak and warning probes were rejected. |
| Frontend and Java formatting | `npm.cmd run format:check` passed for changed source including Java. `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test` (75/75 in 16 files) and `npm.cmd run build` passed. Tracked frontend content is unchanged. |
| Infrastructure | `docker compose --env-file .env.docker.example config --quiet` passed. Trivy 0.76.2 with cached checks found zero HIGH/CRITICAL issues on each Dockerfile. The explicit YAML scanner with the project TG044 Rego check passed the actual Compose file and rejected a synthetic port mapping as HIGH. This policy covers Compose isolation. Image vulnerability scanning is outside this check. |
| Governance | Direct TG-044 verifier, the exact CI latest-task command selecting TG-044, standalone CR-002, scheduler suite and `git diff --check` passed. All 37 in-memory governance mutations were rejected, including the 24 added for Round 2. |
| Secret scan | Gitleaks 8.30.1 with the repository configuration and redaction found zero leaks in the 625-file CI candidate snapshot (tracked files and all non-ignored new files). |

The verifier checks protected Git paths against the accepted parent, including the index and untracked non-ignored additions. It compares raw bytes and allows the existing CRLF checkout of the synthetic manifest. It checks V1–V8 only, both taxonomies, the six frozen Phase 1 documents, four archives, three protected Java files, frontend, fixtures, eval and the evaluation report. It chains CR-002 directly because TG-043 froze the backend for the report milestone. No historical verifier was edited.

## Publication fingerprint

Canonical non-Markdown `raw_digest` SHA-256 across **28 files** is `9927c451e24fcc273441cad8cb2eebe49bdc15fd247e79e5c8ca6006e18548f5`. For each sorted repository-relative path in the union of differences from the parent and new non-ignored files, excluding Markdown, hash the UTF-8 path, one NUL byte and the raw 32-byte SHA-256 of the file. The set comprises two environment examples, CI, Compose, the POM, two application YAML files, 12 main Java files, eight test Java files and this task's Python verifier. Python and PowerShell produced the same result.

All results are local. The GitHub-hosted workflow was not dispatched. The work remains uncommitted for Antigravity's independent SEC-STD-001 review. [Interview notes](INTERVIEW-NOTES.md)

# REVIEW-REPORT — TG-014: PostgreSQL, pgvector & Flyway Schema Foundation

## 1. Review Metadata
- **Task ID:** `TG-014` — PostgreSQL, `pgvector` & Flyway (Phase 2, Milestone `M2.1 Repository & Environment`)
- **Task Brief Verified:** `docs/coordination/tasks/TG-014/TASK-BRIEF.md` (`v1.2.0`, 2026-12-01)
- **Implementation Report Reviewed:** `docs/coordination/tasks/TG-014/IMPLEMENTATION-REPORT.md` (`v0.1.0`)
- **Active Branch:** `feature/TG-014-postgres-pgvector-flyway`
- **Review Round:** Round 1 (Independent Compilation, Unit Test & SQL/Schema Audit)
- **Reviewer:** Antigravity (Gemini 4 Hydrogen Extra — Technical Lead, Independent Reviewer & Release Manager)
- **Review Date:** `2026-12-01 03:39 +07:00`
- **Round 1 Verdict:** **`CHANGES_REQUESTED`** *(All 3 Round 1 findings verified CLOSED in Round 2 below; preserved as historical audit trail.)*

---

## 2. Independent Verification Executed (`2026-12-01 03:38–03:39 +07:00`)

| Check | Command | Observed Result |
|---|---|---|
| Static Verifier | `python -I -B docs/coordination/tasks/TG-014/verify.py` | **PASS (`exit 0`)** — `6/6` Phase 1 SHA-256 digests, `366` links/anchors, `4/4` archive digests, `0` credential/email hits, `13/58` accepted tasks, `58/58` single-token board statuses, `V1`–`V6` + 21 entities + `revocation_cursor` + `audit_event_redacted` verified. |
| Scheduler Status Check | `python -I -B scripts/automation/orchestrator.py status` | **PASS (`exit 0`)** — `taskId: TG-014`, `workflowState: IN_REVIEW`, `progress: 13/58`, `windowsTask.lastTaskResult: 0`, `codexExecDetected: false`. |
| Offline Maven Compile & Unit Suite | `$env:JAVA_HOME='C:\Users\Hi\.jdk\jdk-21.0.13+9'; mvn.cmd -o test` in `F:\talentgraph-ai\backend` | **FAIL (`exit 1`)** — Compiled `25` main sources + `7` test sources cleanly on Java `21.0.13`; all `21` unit/MockMvc tests passed (`18` prior + `3` `DatabaseReadinessIndicatorTest`), but `4` `PostgresSchemaAndFlywayIT` tests ran unexpectedly and errored (`25` run, `4` errors) due to `TG14-F-001`. |
| Live PostgreSQL 18 + `pgvector` IT Gate | `mvn.cmd -o test -Dgroups=postgres-it -Dtest.excludedGroups=` | **NOT_RUN (Blocked on host `pgvector`)** — Confirmed `C:\Program Files\PostgreSQL\18\lib\vector.dll` and `share\extension\vector.control` absent (`IsAdmin=False` requires owner UAC installation). |

---

## 3. Findings Log (Round 1)

| Finding ID | Severity | Location | Finding & Root Cause | Required Fix (Codex-Owned) | Disposition |
|---|---|---|---|---|---|
| `TG14-F-001` | **HIGH** | `backend/pom.xml#L55` | `<excludedGroups>undefined</excludedGroups>` was written instead of `<excludedGroups>${test.excludedGroups}</excludedGroups>` (unintended JS template interpolation during authoring). As a result, default `mvn.cmd -o test` failed to exclude `@Tag("postgres-it")` and attempted to execute `PostgresSchemaAndFlywayIT` without a configured DB (`4` errors out of `25`). | Replace `<excludedGroups>undefined</excludedGroups>` with literal Maven property `<excludedGroups>${test.excludedGroups}</excludedGroups>` so default `mvn.cmd -o test` runs `21/21` unit/MockMvc tests cleanly (`exit 0`) and `-Dgroups=postgres-it -Dtest.excludedGroups=` runs `PostgresSchemaAndFlywayIT`. | **OPEN** |
| `TG14-F-002` | **MEDIUM** | `backend/src/main/resources/db/migration/V2__identity_and_profiles.sql#L26-L27` | `profile.location TEXT NOT NULL` and `profile.experience_band TEXT NOT NULL` contradict accepted `TG-006` (`docs/api/API-CONTRACT.md#L142`: `location?:text, experienceBand?:Band` — optional/nullable!). This would break `POST /api/v1/profile` in `TG-018` whenever optional fields are omitted. | Make `profile.location` and `profile.experience_band` nullable (`location TEXT`, `experience_band TEXT CHECK (experience_band IN ('ENTRY', 'MID', 'SENIOR'))`) and verify null optional fields succeed in `PostgresSchemaAndFlywayIT`. | **OPEN** |
| `TG14-F-003` | **MEDIUM** | `backend/src/test/java/com/talentgraph/ai/PostgresSchemaAndFlywayIT.java#L53` & `#L162-L169` | Line 53 asserts `SHOW server_version_num` `isBetween(180000, 189999)`, unnecessarily rejecting `PostgreSQL 16` (`160000`) which is the target for `TG-015` Docker (`pgvector/pgvector:pg16`), `TG-017` CI, and `TG-005` (`PostgreSQL 16+`). Also `enforcesPrivacyBudgetAndSearchContracts` does not yet assert the `D2` rule rejecting `EXTRACTION_ACCEPTED` with `CONFIRMED_MISSING`. | Change line 53 to `.isGreaterThanOrEqualTo(160000)` so tests pass across PostgreSQL 16, 17, and 18; add a `D2` negative assertion for `EXTRACTION_ACCEPTED` + `CONFIRMED_MISSING` (`23514`) and optional null `profile.location`/`experience_band` insert check. | **OPEN** |

- **Open `CRITICAL` Findings:** `0`
- **Open `HIGH` Findings:** `1` (`TG14-F-001`)
- **Open `MEDIUM` Findings:** `2` (`TG14-F-002`, `TG14-F-003`)
- **Open `LOW` Findings:** `0`

---

## 4. Strengths Already Verified in Round 1
- Exact `TG-005 v0.2.0` schema alignment across `V1`–`V6`: all `21` exact entity names, all `26` ERD edges (`27` PostgreSQL FK constraints including composite `cleanup(profile_id, resume_id)` and `cost_entry(project_id, envelope_id)`), `D1` `CHECK ((profile_id IS NULL) = (submission_intent_digest IS NULL))`, `embedding` `vector_dims(vec) = dimensions` + `vector_norm(vec) > 0`, `NUMERIC(14,6)` USD 10 singleton seed, `audit_event_redacted` (`security_invoker = false`) + strict `INSERT`-only `talentgraph_app` grants, zero premature ANN vector indexes.
- Clean Spring Boot 3 auto-configuration design: `DatabaseReadinessAutoConfiguration` (`@AutoConfiguration(after = JdbcTemplateAutoConfiguration.class)`) registered via `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`.
- Safe `scripts/db/init-local-postgres.sql` reading passwords strictly from environment variables (`\getenv`) with placeholder comments only.
- Clean `PostgresSchemaAndFlywayIT.TestDatabaseOnly` safety guard refusing execution against any non-local or non-`talentgraph_test` JDBC URL.

---

## 5. Next Action
Codex fixes `TG14-F-001`, `TG14-F-002`, and `TG14-F-003`, reruns `docs/coordination/tasks/TG-014/verify.py`, and submits `TG-014 v0.2.0` (`READY_FOR_REVIEW`). Antigravity will immediately verify `21/21` unit/MockMvc tests (`mvn.cmd -o test` `exit 0`) and hold `TG-014` cleanly at the live PostgreSQL 18 + `pgvector` integration test gate until the owner runs Admin setup for `pgvector`.


---

# Round 2 — Independent Verification & Live Gate Checkpoint (`2026-12-01 03:42 +07:00`)

## 1. Round 2 Review Metadata
- **Task ID:** `TG-014` — PostgreSQL, `pgvector` & Flyway (`v0.2.0`)
- **Task Brief Verified:** `docs/coordination/tasks/TG-014/TASK-BRIEF.md` (`v1.2.0`, 2026-12-01)
- **Implementation Report Reviewed:** `docs/coordination/tasks/TG-014/IMPLEMENTATION-REPORT.md` (`v0.2.0`)
- **Active Branch:** `feature/TG-014-postgres-pgvector-flyway`
- **Reviewer:** Antigravity (Gemini 4 Hydrogen Extra — Technical Lead, Independent Reviewer & Release Manager)
- **Round 2 Verdict:** **`AWAITING_LIVE_POSTGRES_PGVECTOR_GATE`** *(Code, `V1`–`V6` SQL, static verification, and `21/21` unit/MockMvc tests all **PASS** with `0` open code defects; final `REVIEW_PASS` is strictly held until live `PostgresSchemaAndFlywayIT` executes on PostgreSQL 18 + `pgvector` after owner runs UAC setup `scripts/setup/Run-Admin-Setup.cmd`.)*

---

## 2. Independent Verification Executed (`2026-12-01 03:41–03:42 +07:00`)

| Check | Command | Observed Result |
|---|---|---|
| Static Verifier | `python -I -B docs/coordination/tasks/TG-014/verify.py` | **PASS (`exit 0`)** — `6/6` Phase 1 SHA-256 digests, `366` local Markdown links/anchors, `4/4` archive hashes, `0` credential/personal-email matches, `13/58` accepted tasks, `58/58` clean board tokens, `TG-014` versioned events & literal `${test.excludedGroups}` Surefire property, `V1`–`V6` + 21 entities + `revocation_cursor` + `audit_event_redacted` (`security_invoker = false`) + `NUMERIC(14,6)` + `vector_dims` + `27` FKs + zero ANN indexes verified. |
| Offline Maven Compile & Unit/MockMvc Suite | `$env:JAVA_HOME='C:\Users\Hi\.jdk\jdk-21.0.13+9'; mvn.cmd -o test` in `F:\talentgraph-ai\backend` | **PASS (`exit 0`, `BUILD SUCCESS`, `10.382s`)** — **`Tests run: 21, Failures: 0, Errors: 0, Skipped: 0`**: `AiBudgetPropertiesTest` (`7/7`), `CorrelationIdFilterTest` (`1/1`), `DatabaseReadinessIndicatorTest` (`3/3`), `HealthAndErrorContractWebTest` (`8/8`), `ModularMonolithStructureTest` (`1/1`), `TalentGraphApplicationTests` (`1/1`). |
| Live PostgreSQL 18 + `pgvector` Integration Gate | `mvn.cmd -o test -Dgroups=postgres-it -Dtest.excludedGroups=` | **NOT_RUN (Awaiting Owner UAC Admin Setup)** — Host check confirmed `C:\Program Files\PostgreSQL\18\lib\vector.dll`, `share\extension\vector.control`, and gitignored `.env` are not yet present (`IsAdmin = False`; owner runs `scripts/setup/Run-Admin-Setup.cmd`). |

---

## 3. Finding Dispositions (Round 1 → Round 2)

| Finding ID | Severity | Verification of Fix | Disposition |
|---|---|---|---|
| `TG14-F-001` | **HIGH** | Inspected `backend/pom.xml#L62`: literal `<excludedGroups>${test.excludedGroups}</excludedGroups>` verified on disk and by `verify.py`. Independent `mvn.cmd -o test` exited `0` (`21/21` PASS, `0` errors). | **CLOSED** |
| `TG14-F-002` | **MEDIUM** | Inspected `V2__identity_and_profiles.sql#L26-L27`: `profile.location TEXT` and `profile.experience_band TEXT CHECK (...)` are now nullable per `TG-006`; `PostgresSchemaAndFlywayIT#L158-L161` explicitly verifies inserting `NULL, NULL`. | **CLOSED** |
| `TG14-F-003` | **MEDIUM** | Inspected `PostgresSchemaAndFlywayIT.java`: asserts PostgreSQL `>= 160000` (PG 16+ compatibility for local PG 18, `TG-015` Docker PG 16, and `TG-017` CI) and adds explicit `D2` negative assertion (`#L186`) rejecting `EXTRACTION_ACCEPTED` + `CONFIRMED_MISSING` (`SQLSTATE 23514`). | **CLOSED** |

- **Open Code / Unit Findings:** `0` (`CRITICAL`: `0`, `HIGH`: `0`, `MEDIUM`: `0`, `LOW`: `0`)
- **Remaining Mandatory Gate Before `REVIEW_PASS`:** Live execution of `PostgresSchemaAndFlywayIT` (`-Dgroups=postgres-it -Dtest.excludedGroups=`) against PostgreSQL 18 + `pgvector` (`talentgraph_test`) exiting `0` (`4/4` PASS).

---

## 4. Next Action
1. Product Owner **Bùi Võ Duy Vũ** executes **`scripts\setup\Run-Admin-Setup.cmd`** (approving one standard Windows UAC prompt — backs up existing PostgreSQL 18 cluster, builds official `pgvector v0.8.7` into PostgreSQL 18, creates isolated `talentgraph_local` / `talentgraph_test` + `talentgraph_migrator` / `talentgraph_app`, writes gitignored `.env`, and optionally installs free Docker Desktop Personal + `k6` at `USD 0`), then confirms in chat.
2. Antigravity immediately runs `mvn.cmd -o test -Dgroups=postgres-it -Dtest.excludedGroups=` live against `talentgraph_test`, records **Round 3 `REVIEW_PASS`**, commits `TG-014` on `feature/TG-014-postgres-pgvector-flyway`, closes `TG-014` (`14/58`), and autonomously continues straight into **`TG-015` → `TG-016` → `TG-017` → ... → `TG-058`**!


---

# Round 3 — Live PostgreSQL 18 + `pgvector 0.8.7` Gate Verification & Final Verdict (`2026-12-01 13:30 +07:00`)

## 1. Round 3 Review Metadata
- **Task ID:** `TG-014` — PostgreSQL, `pgvector` & Flyway (`v0.2.0`)
- **Task Brief Verified:** `docs/coordination/tasks/TG-014/TASK-BRIEF.md` (`v1.2.0`, 2026-12-01)
- **Implementation Report Reviewed:** `docs/coordination/tasks/TG-014/IMPLEMENTATION-REPORT.md` (`v0.2.0`)
- **Active Branch:** `feature/TG-014-postgres-pgvector-flyway`
- **Reviewer:** Antigravity (Technical Lead, Independent Reviewer & Release Manager)
- **Final Verdict:** **`REVIEW_PASS`** *(All static, unit/MockMvc, Flyway `V1`–`V6` migration, idempotent re-validation, PostgreSQL 18.0 + `pgvector 0.8.7` catalog/constraint/privilege/FTS/vector/readiness gates passed with `0` open findings and `USD 0.00` incremental spend.)*

---

## 2. Independent Verification Executed (`2026-12-01 13:27–13:30 +07:00`)

| Check | Command | Observed Result |
|---|---|---|
| Host Prerequisite Audit | Read `%LOCALAPPDATA%\TalentGraphAI\logs\setup-20261201-121311.log` + filesystem/extension checks | **PASS** — Existing PostgreSQL 18.0 databases (`db_session07`, `ddl-demo`, `postgres`, `session3`) preserved and backed up (`pg_dumpall`, `20,820` bytes, SHA-256 `3EE8652A354599350F069134C756F85B673907CFE389047C5559F06D58764A2A`). Official `pgvector v0.8.7` (commit `f37c13f68b57d2c3472b2214fbcff699d6d34876`) compiled via MSVC and installed (`vector.dll` SHA-256 `86C3C4DCEC166F5C41545D2D9D3682CB785E544F463F009FDB8C54A110B3D7CB`, `vector.control`, `vector--0.8.7.sql`). Isolated DBs `talentgraph_local` & `talentgraph_test` live smoke-tested (`0.8.7|1`). Gitignored `.env` confirmed (`git check-ignore -q .env` exit `0`). |
| Static Verifier | `python -I -B docs/coordination/tasks/TG-014/verify.py` | **PASS (`exit 0`)** — `6/6` upstream SHA-256, `367` local Markdown links/anchors, `4/4` archive digests, `0` credential/email matches, `13/58` accepted tasks, `58/58` board rows, `TG-014` events & literal `${test.excludedGroups}`, `V1`–`V6` + 21 entities + `revocation_cursor` + `audit_event_redacted` (`security_invoker = false`) + `27` FKs + zero ANN indexes. |
| Offline Unit/MockMvc Suite | `$env:JAVA_HOME='C:\Users\Hi\.jdk\jdk-21.0.13+9'; mvn.cmd -o test` | **PASS (`exit 0`, `BUILD SUCCESS`)** — **`Tests run: 21, Failures: 0, Errors: 0, Skipped: 0`** (`AiBudgetPropertiesTest` 7/7, `CorrelationIdFilterTest` 1/1, `DatabaseReadinessIndicatorTest` 3/3, `HealthAndErrorContractWebTest` 8/8, `ModularMonolithStructureTest` 1/1, `TalentGraphApplicationTests` 1/1). |
| Live PostgreSQL 18 + `pgvector` Integration Gate (Pass 1 — Fresh Flyway `V1`–`V6`) | `mvn.cmd -o test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` against `jdbc:postgresql://localhost:5432/talentgraph_test` | **PASS (`exit 0`, `BUILD SUCCESS`)** — Flyway applied `V1`–`V6` cleanly to PostgreSQL `18.0` in `0.282s`. **`Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`**: verified exact 22 tables (`21` `TG-005` entities + `revocation_cursor`), 27 SQL FKs, `project_budget` USD 10 singleton seed, `revocation_cursor` seed, `talentgraph_app` `INSERT`-only on `audit_event` + `SELECT` on `audit_event_redacted` + `SQLSTATE 42501` denial on direct `SELECT`/`UPDATE`/`DELETE`, nullable `profile.location`/`experience_band`, `D1`/`D2`/synthetic-opt-in/budget-cap `SQLSTATE 23514` checks, partial GIN `tsvector` FTS search, `pgvector` `vector_dims` check & cosine `<=>` distance (`1.0`), and live `GET /api/v1/ready` returning `200 {"status":"READY"}`. |
| Live PostgreSQL 18 + `pgvector` Integration Gate (Pass 2 — Idempotent Re-Validation) | Re-run `mvn.cmd -o test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` | **PASS (`exit 0`, `BUILD SUCCESS`, `14.165s`)** — Flyway validated all `6` applied migrations in `0.016s` (`Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`). |

---

## 3. Open Findings Summary
- **Open `CRITICAL`:** `0`
- **Open `HIGH`:** `0`
- **Open `MEDIUM`:** `0`
- **Open `LOW`:** `0`
- **Final Review Verdict:** **`REVIEW_PASS`** for `TG-014 v0.2.0`.

## 4. Next Action
1. Codex records delegated technical acceptance for `TG-014 v0.2.0` (`14/58`, Phase 2 `4/7`) across `ACCEPTANCE-LOG.md`, `TASK-BOARD.md`, `WORKFLOW-STATUS.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, and `PRODUCT-ROADMAP.md` (`USD 0.00`).
2. Antigravity creates the local Release Manager commits on `feature/TG-014-postgres-pgvector-flyway`, verifies clean Git tree + zero secrets, and advances autonomously to **`TG-015` (Docker Compose)** (or `TG-016` if Docker Engine requires a pending Windows sign-out/restart for `docker-users` token activation).

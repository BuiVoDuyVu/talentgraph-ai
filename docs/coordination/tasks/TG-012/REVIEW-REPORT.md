# REVIEW-REPORT — TG-012: Spring Boot Setup (Preliminary Audit During Codex Quota Pause)

## 1. Review Metadata
- **Task ID:** `TG-012` — Spring Boot Setup (Phase 2, Milestone `M2.1 Repository & Environment`)
- **Task Brief Verified:** `docs/coordination/tasks/TG-012/TASK-BRIEF.md` (`v1.0.0`, 2026-11-30)
- **Active Branch:** `feature/TG-012-spring-boot-setup` (branched off local `main` at `cca91219a27d64b1d49255391589972d56db4209`)
- **Review Stage:** **Preliminary Independent Audit (Round 0 — Pre-Submission)** executed while Codex CLI awaits ChatGPT quota reset (`2026-11-30T22:19:00+07:00`; scheduled auto-resume `22:24:00+07:00`)
- **Reviewer:** Antigravity (Gemini 4 Hydrogen Extra — Technical Lead, Independent Reviewer & Release Manager)
- **Review Date:** `2026-11-30 17:41 +07:00`
- **Current Verdict (Round 0):** **`NOT_YET_SUBMITTED / FIXES_REQUIRED_BEFORE_READY_FOR_REVIEW`** *(Superseded by Round 1 `REVIEW_PASS` below; preserved as historical audit trail.)*

---

## 2. Independent Verification Executed (`2026-11-30 17:39 +07:00`)

While Codex CLI (`session 01a22bfe-df3f-7dc1-9985-d17e1f46d4f2`) hit its usage limit during `TG-012` local Maven sandbox troubleshooting, Antigravity independently compiled and ran the submitted `backend/` test suite using Java `21.0.13` (`JAVA_HOME=C:\Users\Hi\.jdk\jdk-21.0.13+9`) and Maven `3.9.16` (`mvn.cmd -o test`), audited the Spring Boot source files, and independently audited Codex's local scheduler scripts (`scripts/automation/orchestrator.py` and `test_scheduler.py`).

### Independent Checks Observed
| Check | Command | Observed Outcome |
|---|---|---|
| Backend Compilation & Tests | `$env:JAVA_HOME='C:\Users\Hi\.jdk\jdk-21.0.13+9'; mvn.cmd -o test` in `F:\talentgraph-ai\backend` | **FAIL (`exit 1`)** — Compiled `23` main files + `5` test files cleanly on Java 21; **18 tests run, 17 passed, 0 failures, 1 error (`HealthAndErrorContractWebTest.foreignPreflightDenied:159`)**, `0` skipped. |
| Backend Clean Check | `mvn.cmd -o clean test` | **BLOCKED BY SANDBOX LEFTOVER** — `maven-clean-plugin` failed deleting `backend\target\tmp\hsperfdata_CodexSandboxOffline` left by Codex's sandbox run (resolved once Codex/workspace avoids writing sandbox `hsperfdata` into `backend\target` or cleans outside sandbox ACL). |
| Scheduler Regression Suite | `python -I -B scripts/automation/test_scheduler.py` | **PASS (`exit 0`)** — Isolated unit/lock/backoff/TG-058 tests passed. |
| Scheduler Live Process Probe | `python -I -B scripts/automation/orchestrator.py status` | **FINDING (`AUTO-F-001`)** — Reported `"codexExecDetected": true` when zero `codex exec` jobs were running because `\bexec\b` falsely matched idle Codex Desktop `codex.exe ... exec-server` (PID `28324`). |

---

## 3. Preliminary Findings for Codex Upon Quota Recovery (`22:24 +07:00`)

### A. `TG-012` Backend Findings (Must Resolve Before `READY_FOR_REVIEW`)
| Finding ID | Severity | Location | Finding & Root Cause | Required Fix (Codex-Owned) |
|---|---|---|---|---|
| `TG12-F-001` | **HIGH** | `backend/src/main/java/com/talentgraph/ai/shared/web/CorsConfig.java#L25-L30` | `CorsConfig` overrides `DefaultCorsProcessor.rejectRequest(ServerHttpResponse)` to `throw new ApiException(ApiErrorCode.ROLE_DENIED, null)`. For CORS preflight `OPTIONS` requests, `CorsInterceptor.preHandle()` runs on Spring's internal `PreFlightHandler` (not a `@RestController` method), so `@RestControllerAdvice` (`GlobalExceptionHandler`) does NOT intercept the exception; `DispatcherServlet` wraps it in a `ServletException` (`500`), failing `HealthAndErrorContractWebTest.foreignPreflightDenied`. | Write the `403` `TG-006` JSON error response directly to `ServerHttpResponse` inside `rejectRequest()` (setting `HttpStatus.FORBIDDEN`, `Content-Type: application/json`, `Cache-Control: no-store`, and serializing `ApiErrorResponse` via `ObjectMapper`, `Clock`, and `CorrelationIdFilter.ATTRIBUTE` from `RequestContextHolder` / fallback UUID). Re-verify all 18 tests pass (`0` errors, `0` failures). |
| `TG12-F-002` | **MEDIUM** | `docs/coordination/tasks/TG-012/IMPLEMENTATION-REPORT.md` & `docs/coordination/WORKFLOW-STATUS.md` | Not yet created/updated for `TG-012 v0.1.0 READY_FOR_REVIEW` because Codex exhausted quota before final verification & handoff; `TG-011` was closed on `TASK-BOARD.md`/`ACCEPTANCE-LOG.md` (`11/58`) while `WORKFLOW-STATUS.md` still reflects `TG-011 READY_FOR_REVIEW`. | Complete `TG-012/IMPLEMENTATION-REPORT.md`, synchronize `WORKFLOW-STATUS.md`, `TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md`, `KNOWLEDGE-BASE.md`, and `INTERVIEW-HANDBOOK.md` (`>= 4` Spring Boot Q&As), and note honestly if Maven execution inside sandbox hit `ct.sym` ACL so Antigravity runs final `mvn.cmd clean test` independently. |

### B. Automation / Quota-Recovery Script Findings (For Codex Single-Writer Cleanup)
| Finding ID | Severity | Location | Finding & Root Cause | Required Fix (Codex-Owned) |
|---|---|---|---|---|
| `AUTO-F-001` | **HIGH** | `scripts/automation/orchestrator.py#L87` | `busy()` matches `($_.Name -eq 'codex.exe' -or $_.Name -eq 'node.exe') -and $_.CommandLine -match '\bexec\b'`. Because `-` is a regex word boundary, `\bexec\b` matches idle Codex Desktop `codex.exe ... exec-server`, permanently flagging `codexExecDetected: true` whenever Codex Desktop is open and blocking scheduled recovery! | Narrow pattern to match standalone `exec` subcommand (e.g., `(?<!-)\bexec\b(?!-)` or `(?:^|\s)exec(?:\s|$)`) excluding `exec-server`, and add a regression test in `test_scheduler.py`. |
| `AUTO-F-002` | **MEDIUM** | `scripts/automation/orchestrator.py#L107-L109` | `detect()` parses ISO-8601 `resets_at` timestamps only, missing Codex CLI's real observed error text: `"You've hit your usage limit... or try again at 10:19 PM."` | Extend `detect()` to also parse local 12-hour `try again at HH:MM AM/PM` (converting to local TZ ISO-8601, rolling forward 1 day if `<= now`), plus unit test in `test_scheduler.py`. |
| `AUTO-F-003` | **MEDIUM** | `scripts/automation/orchestrator.py#L90-L95` | Product Owner's Quota Recovery spec requires unknown-reset backoff starting at `30–60 minutes` and an explicit retry cap with escalation reporting. Currently `retry()` starts at `15` minutes and has no `maxRetries` ceiling. | Start unknown-reset backoff at `30` minutes (`30, 60, 120, 240, 360` capped) and enforce a bounded `maxRetries` (e.g., `6`) that pauses dispatch (`MAX_RETRIES_EXCEEDED`) and surfaces a clear blocker status, plus unit tests in `test_scheduler.py`. |

---

## 4. What Is Already Verified Strong in `TG-012` (`17/18` Passing Tests)
- Clean `backend/pom.xml` (`Spring Boot 3.5.16`, Java 21, zero premature DB/security coupling).
- All 7 accepted modular monolith packages (`identity`, `profiles`, `recruitment`, `resumes`, `discovery`, `administration`, `aiusage`) with `package-info.java` ownership boundaries verified by `ModularMonolithStructureTest`.
- Exact `TG-006` wire contract verified by passing tests: `/api/v1/health` (`200 {"status":"UP"}`), `/api/v1/ready` (`200 {"status":"READY"}` and unhealthy `503 TEMPORARILY_UNAVAILABLE` + `Retry-After: 5` + `Cache-Control: no-store` without leaking indicator name), `404 NOT_FOUND` JSON for missing routes even with `Accept: text/html`, `400 INVALID_REQUEST` on unknown JSON properties, `422 INVALID_VALUE` with sanitized `fieldErrors` omitting offending values, route template in `path`, `500` unexpected error hiding diagnostics, `CorrelationIdFilter` generating fresh server UUID + cleaning SLF4J MDC in `finally`, `SecurityHeadersFilter`, and `AiBudgetProperties` fail-closed defaults (`mock`, `paidDispatchEnabled=false`, `<= 10.000000`).

---

## 5. Next Action After Quota Recovery (`2026-11-30 22:24 +07:00`)
1. Antigravity wakes automatically via native `schedule` timer at `22:24 +07:00` (`reset 22:19 + 5 min`).
2. Antigravity invokes Codex CLI (sole writer; `\TalentGraph-Workflow` remains in `launcher: external` mode to prevent duplicate launches) to fix `TG12-F-001`, `TG12-F-002`, and `AUTO-F-001`–`AUTO-F-003` (without wasting quota running `mvn.cmd` inside sandbox if JDK ACL blocks it — Antigravity immediately runs independent `mvn.cmd test` + live boot verification!).
3. Once `18/18` backend tests + live boot + `test_scheduler.py` pass cleanly, Antigravity records Round 1 **`REVIEW_PASS`** in this file (preserving Round 0 above!), commits cleanly on `feature/TG-012-spring-boot-setup`, and advances straight to **`TG-013`** (`docs/coordination/tasks/TG-013/TASK-BRIEF.md` already pre-authored!).


---

# Round 1 — Independent Verification & Final Verdict (`2026-11-30 22:32 +07:00`)

## 1. Round 1 Review Metadata
- **Task ID:** `TG-012` — Spring Boot Setup (`v0.1.0`)
- **Task Brief Verified:** `docs/coordination/tasks/TG-012/TASK-BRIEF.md` (`v1.0.0`, 2026-11-30)
- **Implementation Report Reviewed:** `docs/coordination/tasks/TG-012/IMPLEMENTATION-REPORT.md`
- **Active Branch:** `feature/TG-012-spring-boot-setup`
- **Reviewer:** Antigravity (Gemini 4 Hydrogen Extra — Technical Lead, Independent Reviewer & Release Manager)
- **Round 1 Verdict:** **`REVIEW_PASS`**

---

## 2. Independent Verification Executed (`2026-11-30 22:29–22:32 +07:00`)

| Check | Command / Target | Observed Result |
|---|---|---|
| Maven Compile, Unit & MockMvc Tests, Repackage | `$env:JAVA_HOME='C:\Users\Hi\.jdk\jdk-21.0.13+9'; mvn.cmd -o test package` in `F:\talentgraph-ai\backend` | **PASS (`exit 0`, `BUILD SUCCESS`)** — Compiled `23` main sources + `5` test sources on Java `21.0.13` / Spring Boot `3.5.16`; **`Tests run: 18, Failures: 0, Errors: 0, Skipped: 0`**; packaged `backend/target/talentgraph-backend-0.1.0-SNAPSHOT.jar`. |
| Live Packaged JAR HTTP Verification | `java -jar backend/target/talentgraph-backend-0.1.0-SNAPSHOT.jar --server.port=18080` + 5 live HTTP probes | **PASS (`exit 0`)** — (1) `GET /api/v1/health` → `200 {"status":"UP"}` + UUID `X-Correlation-Id` + `X-Frame-Options: DENY`; (2) `GET /api/v1/ready` → `200 {"status":"READY"}`; (3) `GET /api/v1/nonexistent` (`Accept: text/html`) → `404 NOT_FOUND` JSON + `Cache-Control: no-store` + matching `correlationId` (zero HTML/path leak); (4) `OPTIONS /api/v1/health` (`Origin: https://evil.example`) → `403 ROLE_DENIED` JSON + `Cache-Control: no-store` + matching `correlationId` + zero `Access-Control-Allow-Origin`; (5) `OPTIONS /api/v1/health` (`Origin: http://localhost:5173`) → `200` with `Access-Control-Allow-Origin: http://localhost:5173`. Process cleanly stopped. |
| Scheduler Regression Suite | `python -I -B scripts/automation/test_scheduler.py` | **PASS (`exit 0`)** — Verified standalone `exec` exclusion of `exec-server`, local AM/PM reset rollover, `30–360` min backoff, `6`-failure `MAX_RETRIES_EXCEEDED` fence, mutex locking, and `TG-058` final stop. |
| Live Scheduler Status Probe | `python -I -B scripts/automation/orchestrator.py status` | **PASS (`exit 0`)** — Confirmed `"codexExecDetected": false` while idle Codex Desktop `exec-server` was running, `"mode": "RUNNING"`, `"launcher": "external"`, `windowsTask.lastTaskResult: 0`. |
| Static Baselines, Links, Acceptance Count & Secret Scan | `python -I -B docs/coordination/tasks/TG-012/verify.py` | **PASS (`exit 0`)** — `6/6` Phase 1 SHA-256 digests unchanged, `348` local Markdown links/anchors resolved, `4/4` historical archive hashes unchanged, `0` credential/personal-email matches, `11/58` distinct accepted tasks, `.env.example` mock/placeholder defaults verified. |

---

## 3. Finding Dispositions (Round 0 → Round 1)

| Finding ID | Severity | Verification of Fix | Disposition |
|---|---|---|---|
| `TG12-F-001` | **HIGH** | Inspected `CorsConfig.java#L33-L50`; verified both `HealthAndErrorContractWebTest.foreignPreflightDenied` (`18/18` PASS) and live packaged JAR `OPTIONS` probe return `HTTP 403`, `application/json`, `Cache-Control: no-store`, `errorCode=ROLE_DENIED`, matching `correlationId`, zero `Access-Control-Allow-Origin`. | **CLOSED** |
| `TG12-F-002` | **MEDIUM** | Verified `TG-012/IMPLEMENTATION-REPORT.md`, `WORKFLOW-STATUS.md`, `TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md` (`USD 0`), `KNOWLEDGE-BASE.md`, and `INTERVIEW-HANDBOOK.md` (`5` Vietnamese Spring Boot Q&As). | **CLOSED** |
| `AUTO-F-001` | **HIGH** | Inspected `orchestrator.py#L87-L92`; live `orchestrator.py status` now returns `"codexExecDetected": false` with Codex Desktop open; covered by `test_scheduler.py`. | **CLOSED** |
| `AUTO-F-002` | **MEDIUM** | Inspected `orchestrator.py#L110-L124`; parses both ISO-8601 `resets_at` and local 12-hour `try again at HH:MM AM/PM` with rollover; covered by `test_scheduler.py`. | **CLOSED** |
| `AUTO-F-003` | **MEDIUM** | Inspected `orchestrator.py#L86,L93-L104`; unknown-reset backoff starts at `30` minutes (`30–360` capped) and enforces `MAX_RETRIES = 6` (`MAX_RETRIES_EXCEEDED`); covered by `test_scheduler.py`. | **CLOSED** |

- **Open `CRITICAL` Findings:** `0`
- **Open `HIGH` Findings:** `0`
- **Open `MEDIUM` Findings:** `0`
- **Open `LOW` Findings:** `0`

---

## 4. Verdict & Next Authorized Handoff

- **Independent Review Verdict:** **`REVIEW_PASS`** for **`TG-012 v0.1.0`** (`backend/` Java 21 + Spring Boot `3.5.16` modular monolith foundation + hardened scheduler scripts).
- **Deferred Runtime Checks (`NOT_VERIFIED`):** PostgreSQL/`pgvector`/Flyway (`TG-014`), Docker Compose (`TG-015`), Spring Security/Ed25519 JWT/Argon2id/RBAC (`TG-016`), GitHub Actions CI (`TG-017`), load benchmarks (`TG-050`).
- **Next Authorized Handoff (under `Full Autonomous Development — Final Acceptance Only`):**
  1. Antigravity (Release Manager) commits `TG-012` cleanly on **`feature/TG-012-spring-boot-setup`** (keeping local `main` untouched, zero remotes/pushes, repo-local `TalentGraph AI Local <demo@example.invalid>`) and creates **`feature/TG-013-react-setup`** off `feature/TG-012-spring-boot-setup`.
  2. Codex verifies this `REVIEW_PASS`, closes `TG-012` as delegated **`ACCEPTED`** (`12/58`, Phase 2 `2/7`), and executes **`TG-013` (`React Setup`)** per `docs/coordination/tasks/TG-013/TASK-BRIEF.md` (`v1.0.0`).

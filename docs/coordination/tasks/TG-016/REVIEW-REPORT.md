# REVIEW-REPORT — TG-016: Authentication & RBAC

## 1. Round 1 Review Metadata
- **Task ID:** `TG-016` — Authentication & RBAC (Phase 2, Milestone `M2.2 Security & CI`)
- **Task Brief Verified:** `docs/coordination/tasks/TG-016/TASK-BRIEF.md` (`v1.0.0`)
- **Implementation Report Reviewed:** `docs/coordination/tasks/TG-016/IMPLEMENTATION-REPORT.md` (`v0.1.0`)
- **Active Branch:** `feature/TG-016-auth-rbac` (branched off accepted `TG-015` commit `4eec188c4688c21ecee56d91ea175983aab7b648`)
- **Reviewer:** Antigravity (Technical Lead, Independent Reviewer & Release Manager)
- **Review Date:** `2026-12-01 15:11 +07:00`
- **Round 1 Verdict:** **`CHANGES_REQUESTED`** *(Core Identity, Argon2id 2-slot pool, Ed25519 JWT pinning, rotating refresh cookie, Origin/CSRF defense, `A1` ordering, concurrent refresh race, concurrent last-admin advisory-lock race, and React P3 UI all passed independent execution on Java 21 + live PostgreSQL 18 + Vitest + Vite; `1 HIGH`, `2 MEDIUM`, and `1 LOW` findings require remediation in `TG-016 v0.2.0` after Codex quota resets at `19:27 +07:00`.)*

---

## 2. Independent Verification Executed (`2026-12-01 15:06–15:10 +07:00`)

| Gate | Command | Observed Result |
|---|---|---|
| Static Verifier | `python -I -B docs/coordination/tasks/TG-016/verify.py` | **PASS (`exit 0`)** — `6/6` frozen Phase 1 SHA-256, `397` local Markdown links/anchors, `4/4` archive digests, `0` credential/email hits, `15/58` accepted tasks, `58/58` single-token board rows, zero `localStorage`/`sessionStorage`/`document.cookie` token storage in `frontend/src`. |
| Compose Config Compatibility | `docker compose --env-file .env.docker.example config --quiet` | **PASS (`exit 0`)**. |
| Backend Compile & Unit/MockMvc (Java 21) | `$env:JAVA_HOME='C:\Users\Hi\.jdk\jdk-21.0.13+9'; mvn.cmd test` | **PASS (`exit 0`, `BUILD SUCCESS`)** — `Tests run: 31, Failures: 0, Errors: 0, Skipped: 0` (including `IdentityPrimitivesTest` `3/3`, `IdentityWebTest` `7/7`, `HealthAndErrorContractWebTest`, `ModularMonolithStructureTest`, `TalentGraphApplicationTests`). Live Argon2id (`64 MiB / 3 / 1`) cost measured on JDK 21: **`951.5 ms`, sum of heap pool peaks `158.0 MiB`**. |
| Live PostgreSQL 18 Integration Suite | `mvn.cmd -o test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` against `talentgraph_test` | **PASS (`exit 0`, `BUILD SUCCESS`)** — `Tests run: 10, Failures: 0, Errors: 0, Skipped: 0` (`AuthAndRbacIT` `6/6` including `simultaneousRefreshInvalidatesTheWinner` and `concurrentDisablesPreserveOneEnabledAdministrator`, plus `PostgresSchemaAndFlywayIT` `4/4`). |
| Frontend Typecheck, Vitest & Build | `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` | **PASS (`exit 0`)** — `tsc --noEmit` `0` errors; Vitest `6` files, **`33/33` passed**; Vite production bundle built (`index.js` `202.80 kB`, `session.worker.js` `3.55 kB`). |
| Gitleaks Secret Scan | `gitleaks dir backend`, `gitleaks dir frontend/src`, `gitleaks dir docs/coordination/tasks/TG-016` | **PASS (`0` real leaks)** — `backend` `0` leaks, `frontend/src` `0` leaks; `TG-016/verify.py#L22` had `1` known benign SHA-256 baseline hash false positive (`api/API-CONTRACT.md` digest). |
| Trivy Dependency Scan | `trivy fs --scanners vuln,misconfig --severity HIGH,CRITICAL --exit-code 1 backend/pom.xml` | **FAIL (`TG16-F-001`)** — Newly added `org.bouncycastle:bcprov-jdk18on:1.80` has `4` `HIGH`/`CRITICAL` CVEs fixed in `1.85+` (latest Maven Central release verified: `1.87`). *(Inherited Spring Boot 3.5.16 parent CVEs from `TG-012`/`TG-014` remain tracked for `TG-048` Security Hardening.)* |

---

## 3. Findings Log (Round 1)

| Finding ID | Severity | Location | Finding & Root Cause | Required Fix (Codex-Owned) | Disposition |
|---|---|---|---|---|---|
| `TG16-F-001` | **HIGH** | `backend/pom.xml` (`bcprov-jdk18on:1.80`) | Newly introduced `org.bouncycastle:bcprov-jdk18on:1.80` carries `4` `HIGH`/`CRITICAL` Trivy CVEs (`CVE-2025-14813` CRITICAL, `CVE-2026-8763` CRITICAL, `CVE-2026-13506` HIGH, `CVE-2026-5598` HIGH), all fixed in `1.85+` (Maven Central latest verified release: `1.87`). | Upgrade `org.bouncycastle:bcprov-jdk18on` from `1.80` to `1.87` in `backend/pom.xml` so `TG-016` introduces `0` `HIGH`/`CRITICAL` vulnerabilities. | **OPEN** |
| `TG16-F-002` | **MEDIUM** | `frontend/src/features/auth/sessionClient.ts#L10-L18`, `frontend/src/features/auth/Auth.test.tsx` | In the non-`SharedWorker` fallback path (`BroadcastChannel` + `navigator.locks`), Tab A releases the Web Lock immediately after `channel.postMessage(grant)`. A waiting Tab B can acquire the lock and invoke `local(command)` before Tab B's macrotask queue delivers `channel.onmessage` (`local.adopt(data)`), causing Tab B to send a duplicate `POST /api/v1/auth/sessions/refresh` with the consumed cookie and trip server replay invalidation (`session_epoch + 1`). Also, neither the `SharedWorker` multi-port coordinator nor the fallback cross-tab path has automated multi-client Vitest coverage in `Auth.test.tsx`. | Synchronize the non-`SharedWorker` fallback state deterministically before releasing/acting under the lock (e.g., request/await current grant from peers or keep the shared lock window synchronized cleanly without using persistent browser storage), and add automated Vitest tests in `Auth.test.tsx` exercising two simulated clients/tabs racing `refresh` simultaneously on both the coordinator (`SharedWorker` / `createSessionCoordinator`) and fallback paths, verifying strictly `1` refresh request and both clients receiving the rotated grant. | **OPEN** |
| `TG16-F-003` | **MEDIUM** | `docs/coordination/tasks/TG-016/IMPLEMENTATION-REPORT.md`, `docs/coordination/tasks/TG-016/verify.py` | Codex added cross-tab coordination (`session.ts`, `session.worker.ts`, `sessionClient.ts`) and a 5th `Auth.test.tsx` test (`33` passed) after writing `IMPLEMENTATION-REPORT.md` (`v0.1.0`, which still lists `32` passed and omits the cross-tab worker files), then hit ChatGPT Plus quota before syncing documentation. | Update `IMPLEMENTATION-REPORT.md` to `v0.2.0` (`READY_FOR_REVIEW`) documenting the cross-tab coordinator architecture, Round 1 finding dispositions (`TG16-F-001`–`TG16-F-004`), updated Vitest test count, and Antigravity's verified Java 21 Argon2id (`951.5 ms`, `158.0 MiB` sum of heap peaks), Maven (`31/31`), and live PostgreSQL 18 (`10/10`) measurements. Update `TG-016/verify.py` to also check `session.ts`, `session.worker.ts`, `sessionClient.ts`, and versioned `TG-016` events (`v0.1.0 CHANGES_REQUESTED` → `v0.2.0 IN_REVIEW`), and sync `ACCEPTANCE-LOG.md`, `WORKFLOW-STATUS.md`, and `CHANGE-LOG.md`. | **OPEN** |
| `TG16-F-004` | **LOW** | `backend/src/main/java/com/talentgraph/ai/identity/AdminPopulationGuard.java#L36-L37` | `AdminPopulationGuard.change(...)` permits `reason = "POLICY_VIOLATION"` even when transitioning a disabled account from `enabled=false` to `enabled=true`. Per `TG-006`, re-enabling an account requires `ACCESS_RESTORED`, while `POLICY_VIOLATION` applies to disabling or active-account role demotion. | Check `old.get("enabled")` under the lock: require `"ACCESS_RESTORED".equals(reason)` whenever `!oldEnabled && enabled`, while keeping `POLICY_VIOLATION` valid for role demotion of an already-enabled account and `POLICY_VIOLATION`/`SYNTHETIC_CHECK_FAILED` for disabling. Add a unit/IT assertion covering this guard. | **OPEN** |

- **Open `CRITICAL` Findings:** `0`
- **Open `HIGH` Findings:** `1` (`TG16-F-001`)
- **Open `MEDIUM` Findings:** `2` (`TG16-F-002`, `TG16-F-003`)
- **Open `LOW` Findings:** `1` (`TG16-F-004`)

---

## 4. Next Action & Quota Recovery Plan
- Codex exhausted its ChatGPT Plus usage window at `2026-12-01 15:05 +07:00` (`resetTime = 2026-12-01T19:27:00+07:00`, recorded via `scripts/automation/orchestrator.py quota --agent codex`).
- Antigravity armed a single automatic resume timer for **`2026-12-01 19:32 +07:00`** (`reset + 5m`). Upon wakeup, Antigravity will immediately dispatch Codex to close `TG16-F-001`–`TG16-F-004` (`TG-016 v0.2.0`), re-run all verification gates (`verify.py`, Trivy `0` CVEs on `bcprov-jdk18on`, `mvn.cmd test`, live PostgreSQL 18 `postgres-it`, `npm.cmd run typecheck` + `test` + `build`, `docker compose config --quiet`), issue Round 2 **`REVIEW_PASS`**, record **`TG-016 ACCEPTED` (`16/58`)**, and continue autonomously into **`TG-017` → `TG-058`**.

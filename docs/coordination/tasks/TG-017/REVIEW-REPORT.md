# REVIEW-REPORT — TG-017: CI Pipeline & Phase 2 Intermediate Technical Demo #1

## 1. Round 1 Review Metadata
- **Task ID:** `TG-017` — CI Pipeline & Phase 2 Exit Gate (Phase 2, Milestone `M2.2 Security & CI`)
- **Task Brief Verified:** `docs/coordination/tasks/TG-017/TASK-BRIEF.md` (`v1.0.0`)
- **Implementation Report Reviewed:** `docs/coordination/tasks/TG-017/IMPLEMENTATION-REPORT.md` (`v0.1.0`)
- **Active Branch:** `feature/TG-017-ci-pipeline` (branched off accepted `TG-016` commit `8faf2eb88697875753ed493dfd0feefd25a8f8f0`)
- **Reviewer:** Antigravity (Technical Lead, Independent Reviewer & Release Manager)
- **Review Date:** `2026-12-01 21:10 +07:00`
- **Round 1 Verdict:** **`CHANGES_REQUESTED`** *(All unit/MockMvc `32/32`, live PostgreSQL 18 `11/11`, Frontend `35/35` & Vite build, Trivy Dockerfile `0`, Docker Hub `aquasec/trivy:0.76.2` manifest check, scheduler regression, NFR-08 telemetry redaction, and **Live Phase 2 Intermediate Technical Demo #1** on Docker Compose `3/3 Healthy` + real browser **PASS**; caught `1 HIGH` native Gitleaks CI failure `TG17-F-001` and `1 MEDIUM` CI failure-path bug `TG17-F-002`.)*

---

## 2. Independent Verification Matrix (`2026-12-01 21:00–21:09 +07:00`)

| Gate | Command / Probe | Observed Result |
|---|---|---|
| Static Verifier | `python -I -B docs/coordination/tasks/TG-017/verify.py` | **PASS (`exit 0`)** — `6/6` frozen Phase 1 SHA-256, `412` local Markdown links/anchors, `4/4` historical digests, `0` workspace credential hits, `16/58` accepted, `58/58` board rows, 4 CI jobs + AI policy + `.gitleaks.toml` + `AuthAndRbacIT` + `TelemetryRedactionTest` + `DEMO-1-EVIDENCE.md`. |
| Scheduler Regression | `python -I -B scripts/automation/test_scheduler.py` | **PASS (`exit 0`)**. |
| Gitleaks Native Scan (Working Tree & Git History) | `gitleaks dir . --config .gitleaks.toml --redact --no-banner` & `gitleaks git . --config .gitleaks.toml --redact --no-banner` | **FAIL (`TG17-F-001`)** — `gitleaks git` (`13` commits) exited `1` with `5` benign hits on the frozen `api/API-CONTRACT.md` SHA-256 hash inside tracked `docs/coordination/tasks/TG-007`–`TG-010/IMPLEMENTATION-REPORT.md` (`.gitleaks.toml#L7` only allowed `verify\.py$`). *(Local `gitleaks dir .` additionally sees `7` hits in untracked/gitignored `.env`, which is absent in CI.)* |
| Trivy Dockerfile & Image Tag | `trivy config --severity HIGH,CRITICAL --exit-code 1 backend/Dockerfile` & `frontend/Dockerfile`; `docker manifest inspect aquasec/trivy:0.76.2` | **PASS (`exit 0`, `0` HIGH/CRITICAL misconfigurations on both Dockerfiles; `aquasec/trivy:0.76.2` OCI manifest verified on Docker Hub)**. |
| Compose Config | `docker compose --env-file .env.docker.example config --quiet` | **PASS (`exit 0`)**. |
| Backend Unit, MockMvc & NFR-08 Redaction (Java 21) | `mvn.cmd -o -B test` | **PASS (`exit 0`, `BUILD SUCCESS`)** — `Tests run: 32, Failures: 0, Errors: 0, Skipped: 0` (including `TelemetryRedactionTest`). Verified CI log regex directly against captured output: **`CorrelationIdMatches=7`**, **`SensitiveMatches=0`**. |
| Live PostgreSQL 18 Integration Suite | `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` | **PASS (`exit 0`, `BUILD SUCCESS`)** — `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0` (`AuthAndRbacIT` `7/7` aligned to `>= 160000`, `PostgresSchemaAndFlywayIT` `4/4`). |
| Frontend Typecheck, Vitest & Build | `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` | **PASS (`exit 0`)** — `tsc --noEmit` clean, Vitest `6` files **`35/35` passed**, Vite built (`index.js` `204.12 kB`, `session.worker.js` `3.55 kB`). |

---

## 3. Live Phase 2 Intermediate Technical Demo #1 Evidence (`2026-12-01 21:03–21:09 +07:00`)

Executed independently on disposable Compose project `tg017review` (`AUTH_COOKIE_MODE=local-http`, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `OPENAI_API_KEY=`, `FRONTEND_PORT=5173`, `SERVER_PORT=18080`, `USD 0.00` spend) using a real browser against `http://localhost:5173` (host-verified origin `http://localhost:5173`, zero blocked origins, host-verified screenshot `browser_evidence/cdde6a18-dc78-4373-a119-d6e0f0334f7e/final_step_20.png`) plus same-origin HTTP probes:

| Demo #1 Step | Observed Result | Status |
|---|---|---|
| Stack Startup (`tg017review`) | `docker compose -p tg017review --env-file <tmpEnv> up -d --build --wait` exited `0`; `postgres`, `backend`, `frontend` all `running` & `healthy` (`3/3`). | **PASS** |
| Public Directory (`/`) & Proxied Probes | Browser rendered `"Job directory"`, `"Synthetic data only"` badge, `"Backend health"` `"Healthy (UP)"`, `GET /api/v1/health` `200`; proxied HTTP probes confirmed `GET /api/v1/health` `200 UP` and `GET /api/v1/ready` `200 READY`. *(Note: `HealthStatusWidget` polls `/api/v1/health` only, per `TG-013`; `/api/v1/ready` verified via direct proxied probe.)* | **PASS** |
| Candidate Registration (`/auth`) | Switched to `"Candidate registration"`, registered synthetic handle `demo17-ui-001` (`POST /api/v1/auth/registrations` → `201`), displayed `"Candidate account created. Sign in to continue."` and returned to `"Sign in"` mode. | **PASS** |
| Sign-In & Candidate Workspace (`/candidate`) | Signed in (`POST /api/v1/auth/sessions` → `200`), automatically redirected to `/candidate`, top header rendered `"Candidate area"`, `"Synthetic data only"`, `"Candidate"` status badge, and `"Sign out"` button; zero browser console errors. | **PASS** |
| Cookie Security & In-Memory Boundary | Proxied `POST /api/v1/auth/sessions` verified `Set-Cookie` contains `tg_dev_refresh=...; HttpOnly; SameSite=Strict; Path=/api/v1/auth/sessions/refresh` with zero `Domain=`. *(Static `TG-016/verify.py` + Vitest `Auth.test.tsx` enforce `localStorage.length + sessionStorage.length === 0` and zero `document.cookie` usage; webview sandbox blocks `page.evaluate` directly.)* | **PASS** |
| Role Boundary (`/admin`) | Navigating to `/admin` as a signed-in Candidate rendered `"Admin workspace"`, `"Access restricted"`, `"Return to your workspace"` (`href="/candidate"`), and zero admin data or controls. | **PASS** |
| Sign-Out, Live Revocation Replay & Guest Redirect | Browser Sign Out redirected to `/auth` and cleared `"Candidate"` badge & `"Sign out"` button; revisiting `/candidate` redirected guest directly to `/auth` (consistent with `TG-010` P3 expired-refresh redirect). Same-origin API probe confirmed `GET /api/v1/me` `200` → `DELETE /api/v1/auth/sessions/current` `204` (`Max-Age=0`) → immediate Bearer replay `GET /api/v1/me` returned **`401 UNAUTHENTICATED`**; form-encoded empty `POST /api/v1/auth/sessions/refresh` rejected with **`415 UNSUPPORTED_MEDIA`** before credential lookup. | **PASS** |
| Disposable Teardown | `docker compose -p tg017review down -v --remove-orphans` + temporary env & review image removal confirmed `LeftoverContainers=0`, `LeftoverVolumes=0`, `TmpEnvExists=False`. | **PASS** |

---

## 4. Findings Log (Round 1)

| Finding ID | Severity | Location | Finding & Root Cause | Required Fix | Disposition |
|---|---|---|---|---|---|
| `TG17-F-001` | **HIGH** | `.gitleaks.toml#L7`, `docs/coordination/tasks/TG-017/verify.py#L189` | Native `gitleaks git . --config .gitleaks.toml --redact --no-banner` and `gitleaks dir .` fail (`exit 1`) on `5` benign occurrences of the frozen `api/API-CONTRACT.md` SHA-256 digest in tracked `docs/coordination/tasks/TG-007`–`TG-010/IMPLEMENTATION-REPORT.md` because `.gitleaks.toml#L7` only allows `verify\.py$`. This will break the GitHub Actions `governance-and-secrets` job on every push/PR. | Update `.gitleaks.toml#L7` (retaining `condition = "AND"` intersected strictly with the 10 exact reviewed SHA-256 digests) to `^docs/coordination/tasks/TG-[0-9]{3}/(?:verify\.py\|IMPLEMENTATION-REPORT\.md)$` and update the matching assertion in `TG-017/verify.py#L189`. Verify `gitleaks git . --config .gitleaks.toml --redact --no-banner` exits `0` (`0` leaks). | **OPEN** |
| `TG17-F-002` | **MEDIUM** | `.github/workflows/ci.yml#L105-L116` | Step `Check NFR-08 captured logs` runs under `if: ${{ !cancelled() }}` and unconditionally reads both `unit.log` and `postgres.log`. If the earlier `Run unit and MockMvc tests` step fails, `postgres.log` does not exist and this step crashes with `FileNotFoundError` instead of cleanly checking the generated log(s). | Guard log reading in Python so existing files are scanned cleanly (`unit.log` checked for `correlationId=<UUID>` whenever present, all existing logs scanned for zero sensitive markers/passwords, failing if neither log exists). | **OPEN** |

- **Open `CRITICAL` Findings:** `0`
- **Open `HIGH` Findings:** `1` (`TG17-F-001`)
- **Open `MEDIUM` Findings:** `1` (`TG17-F-002`)
- **Open `LOW` Findings:** `0`

---

## 5. Next Action & Quota Governance Note
- Codex exhausted its **weekly ChatGPT Plus usage limit** at `2026-12-01 20:59 +07:00` (`resetTime = 2026-12-07T00:49:00+07:00`, recorded via `scripts/automation/orchestrator.py quota --agent codex`).
- Antigravity commits this clean `TG-017 v0.1.0` + Round 1 `REVIEW-REPORT.md` checkpoint on `feature/TG-017-ci-pipeline` and requests Product Owner direction on whether to:
  1. Wait for Codex's weekly ChatGPT Plus reset on `2026-12-07 00:49 +07:00` (maintaining strict `PROTOCOL.md` file ownership at `USD 0.00`), **OR**
  2. Temporarily authorize Antigravity to execute fixes and implementation tasks while Codex is on weekly cooldown (maintaining all quality gates, tests, security scans, and `USD 0.00` spend) so `TG-017` (`17/58`, Phase 2 COMPLETE) → `TG-058` proceeds immediately without a 5-day pause.


---

# Round 2 — Independent Verification & Final Verdict (`2026-12-01 21:16 +07:00`)

## 1. Round 2 Review Metadata
- **Task ID:** `TG-017` — CI Pipeline & Phase 2 Exit Gate (`v0.2.0`)
- **Task Brief Verified:** `docs/coordination/tasks/TG-017/TASK-BRIEF.md` (`v1.0.0`)
- **Implementation Report Reviewed:** `docs/coordination/tasks/TG-017/IMPLEMENTATION-REPORT.md` (`v0.2.0`)
- **Active Branch:** `feature/TG-017-ci-pipeline`
- **Reviewer:** Antigravity (Technical Lead, Independent Reviewer & Release Manager; Option 2 temporary implementation delegation recorded in `docs/DECISION-LOG.md` at `2026-12-01 21:12 +07:00`)
- **Round 2 Verdict:** **`REVIEW_PASS`** *(Both Round 1 findings (`TG17-F-001`, `TG17-F-002`) verified **CLOSED** via live native Gitleaks Git-history & clean CI-parity directory scans (`0` leaks), NFR-08 failure-path simulation, Trivy Dockerfile scans (`0`), Compose config (`exit 0`), scheduler regression (`exit 0`), `verify.py` (`exit 0`), and Round 1 verified Maven `32/32`, live PostgreSQL 18 `11/11`, Frontend `35/35`/Vite build, and Live Phase 2 Demo #1 (`3/3 Healthy` + browser walkthrough). Zero open findings; `USD 0.00` spend. Authorized for delegated technical acceptance **`17/58` — Phase 2 `7/7` COMPLETE**.)*

---

## 2. Finding Dispositions (Round 1 → Round 2)

| Finding ID | Severity | Verification of Fix | Disposition |
|---|---|---|---|
| `TG17-F-001` | **HIGH** | Verified `.gitleaks.toml#L7` narrows allowlist with `condition = "AND"` to `^docs/coordination/tasks/TG-[0-9]{3}/(?:verify\.py\|IMPLEMENTATION-REPORT\.md)$` intersected strictly with the 10 reviewed SHA-256 baseline digests (checked by `TG-017/verify.py`). Live `gitleaks git . --config .gitleaks.toml --redact --no-banner` (`14` commits) exited `0` (`no leaks found`) and clean tracked-file `gitleaks dir . --config .gitleaks.toml --redact --no-banner` exited `0` (`no leaks found`). | **CLOSED** |
| `TG17-F-002` | **MEDIUM** | Verified `.github/workflows/ci.yml#L105-L120` checks `if p.is_file()` across `unit.log` and `postgres.log`, fails if no logs exist, checks `correlationId=<UUID>` whenever `unit.log` exists, and scans all existing logs for zero sensitive markers/passwords. Executed extracted Python step against a simulated unit-only failure (absent `postgres.log`): exited `0` cleanly without `FileNotFoundError`. | **CLOSED** |

- **Open Findings:** `0` (`CRITICAL`: `0`, `HIGH`: `0`, `MEDIUM`: `0`, `LOW`: `0`)

---

## 3. Acceptance Authorization
`TG-017 v0.2.0` satisfies all requirements in `TASK-BRIEF.md` (`v1.0.0`) and the Phase 2 Exit Gate / Intermediate Technical Demo #1 with `0` open findings and `USD 0.00` spend. Authorized to record delegated technical acceptance **`TG-017 v0.2.0 ACCEPTED` (`17/58`, Phase 2 `7/7 COMPLETE`)** and advance immediately to **Phase 3 (`TG-018` Candidate & Recruiter Profiles)** on `feature/TG-018-profiles-admin-controls`.

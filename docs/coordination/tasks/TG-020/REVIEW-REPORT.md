# Independent Review Report — TG-020 (Rounds 1, 2 & 3)

**Task:** `TG-020` — Job Applications, Saved Jobs & Candidate Application Tracking  
**Brief:** [TASK-BRIEF.md](TASK-BRIEF.md) (`v1.0.0`)  
**Independent Reviewer:** Isolated read-only `research` subagent (`eb8b7bbe-68e7-4df7-a36e-c1c9de04c172`) + Antigravity live verification gates  
**Final Verdict:** **`REVIEW_PASS`** (`v0.3.0`, `2026-12-02`) — `0` open `CRITICAL`, `0` open `HIGH`, `0` open `MEDIUM`, `0` open `LOW`, `0` regressions.

---

## 1. Round 1 Findings (`CHANGES_REQUESTED`) & Round 2 Closure Verification

| ID | Severity | Round 1 Finding Summary | Round 2 Closure |
|---|---|---|---|
| `TG20-HIGH-1` | HIGH | A1 authorization error-ordering leak under concurrent profile revocation (`saveJob` checked `companyEnabled` before `lockLiveProfileIdShared`, and empty `companyIds` returned `404` without re-verifying live profile under lock). | **CLOSED:** Both `saveJob` and `submitApplication` acquire `lockLiveProfileIdShared` before throwing `404` on missing job and before checking `companyEnabled` in `saveJob`, preserving `TG-005` canonical lock order. |
| `TG20-HIGH-2` | HIGH | `PublicJobDetail` leaked stale `saved`/`applied`/banner state across `jobId` navigation, had unprotected async mutation races, left Apply enabled on `REVISION_CONFLICT`, and left stale error banner after Reload. | **CLOSED:** Reset state on navigation/reload, fenced mutations with `seqRef`/`candidateSeqRef`, validated `ApplicationView` shape, disabled Apply on `revisionStale` until Reload, and disabled Reload during in-flight actions. |
| `TG20-HIGH-3` | HIGH | `CandidateApplicationsPanel` had unhandled promise rejections on pagination/filter calls, stage `<select>` desync on failure, and unprotected out-of-order races / missing busy states. | **CLOSED:** Added `allSeqRef`/`savedSeqRef`/`appsSeqRef`/`mountedRef`, `savedLoading`/`appsLoading` (`aria-busy` + disabled controls), `try/catch/finally` with `stageFilter` revert and cursor reset on `400 INVALID_CURSOR`. |
| `TG20-MED-1` | MEDIUM | Pagination cursor scope on `GET /saved-jobs` and `GET /me/applications` omitted `profileId` incarnation. | **CLOSED:** Bound scope to `"CANDIDATE:" + accountId + ":" + profileId`; verified post-purge cursor rejection (`400 INVALID_CURSOR`) in `JobApplicationsIT`. |
| `TG20-MED-2` | MEDIUM | Bodyless `PUT`/`DELETE /saved-jobs/{jobId}` silently accepted unexpected JSON request bodies. | **CLOSED:** Added `ContractValidation.requireEmptyBody(request)` wired on both routes; verified `400 INVALID_REQUEST` in `JobApplicationsIT`. |
| `TG20-MED-3` | MEDIUM | `PublicJobDetail` never hydrated initial `saved`/`applied` state for signed-in candidates and omitted `/candidate` link on `INTENT_CONFLICT`. | **CLOSED:** Added cancellation-guarded hydration (`saved-jobs?limit=100` & `me/applications?limit=100`, ignoring `409 INVALID_STATE`) and `/candidate` workspace link on both `INVALID_STATE` and `INTENT_CONFLICT`. |
| `TG20-MED-4` | MEDIUM | `CandidateApplicationsPanel` swallowed `409 INVALID_STATE`, dropped `correlationId`, lacked page-2 empty copy, and assumed `app.history` was always an array. | **CLOSED:** Surfaces `409 INVALID_STATE` reload guidance, uses `authedFetchWithMeta` + ref-stabilized `onCorrelationId` forwarding, shows `"No saved jobs on this page."` when `savedHasPrior`, and guards `Array.isArray(app.history)`. |
| `TG20-LOW-1` | LOW | `listMyApplications` and `getMyApplication` read queries unnecessarily selected `submission_intent_digest`. | **CLOSED:** Split `AppReadRow` (omits digest column) from `AppReplayRow` (used only by `submitApplication`). |
| `TG20-LOW-2` | LOW | Shared `actionBusy` spinner coupled Apply/Save buttons and mutation routes omitted `encodeURIComponent`. | **CLOSED:** Split `saving`/`applying` flags and wrapped `jobId` in `encodeURIComponent(...)`. |
| `TG20-LOW-3` | LOW | Missing IT and UI tests for moderation visibility filtering, pagination/recreation cursors, different-key concurrency race, draft stale revision `404`, `REVISION_CONFLICT`, and cross-job reset. | **CLOSED:** Added full coverage in `JobApplicationsIT` (`3/3`) and `JobApplications.test.tsx` (`5/5`), plus `testTimeout: 15000` in `vite.config.ts`. |

---

## 2. Round 2 Regression Findings (`CHANGES_REQUESTED`) & Round 3 Final Closure (`REVIEW_PASS`)

| ID | Severity | Round 2 Finding Summary | Round 3 Closure |
|---|---|---|---|
| `TG20-R2-HIGH-1` | HIGH | `PublicJobDetail` cleared `job`/`company` inside `[jobId, actor?.accountId]` effect even though `load()` depended only on `[jobId]`, blanking the page if `actor` arrived or changed cross-tab after `load()` completed. | **CLOSED:** Isolated `setJob(null); setCompany(null)` strictly to `useEffect(..., [jobId])`, added `jobId` to hydration deps, and verified with a cross-tab `BroadcastChannel('tg-identity')` `null -> CANDIDATE -> null` test in `JobApplications.test.tsx`. |
| `TG20-R2-LOW-1` | LOW | `Retry activity` and `Refresh activity` buttons were not disabled while `removeSaved` (`busyJobId !== null`) was in flight. | **CLOSED:** Added `|| busyJobId !== null` to both buttons' `disabled` condition. |

---

## 3. Independent Live Gate Results (`v0.3.0`)
- **Backend Unit & MockMvc:** `36/36` PASS (`ApplicationDigestTest` + existing suites).
- **Backend Live PostgreSQL 18 (`postgres-it`):** `19/19` PASS (`JobApplicationsIT` `3/3`, `CompanyAndJobIT` `2/2`, `ProfilesAndAdminIT` `3/3`, `AuthAndRbacIT` `7/7`, `PostgresSchemaAndFlywayIT` `4/4`).
- **Frontend:** `tsc --noEmit` PASS, `48/48` Vitest PASS (`9/9` files), `vite build` PASS.
- **Static & Security Gates:** `TG-020/verify.py` PASS (`20/58`), `gitleaks git` PASS (`0` leaks), `docker compose config --quiet` PASS.
- **Spend:** `USD 0.00`.

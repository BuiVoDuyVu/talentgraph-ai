# Independent Review Report — TG-021 (Rounds 1 & 2)

**Task:** `TG-021` — Recruitment Pipeline, Manual Shortlist & Eligible Profile Projection  
**Brief:** [TASK-BRIEF.md](TASK-BRIEF.md) (`v1.0.0`)  
**Independent Reviewer:** Isolated read-only `research` subagent (`412154e7-b276-4d67-97db-659bb48ff152`) + Antigravity live verification gates  
**Final Verdict:** **`REVIEW_PASS`** (`v0.2.0`, `2026-12-02`) — `0` open `CRITICAL`, `0` open `HIGH`, `0` open `MEDIUM`, `0` open `LOW`, `0` regressions.

---

## 1. Round 1 Findings (`CHANGES_REQUESTED`) & Round 2 Closure Verification (`REVIEW_PASS`)

| ID | Severity | Round 1 Finding Summary | Round 2 Closure |
|---|---|---|---|
| `TG21-H-1` | HIGH | Unkeyed panels left `appsLoading`/`inspecting` permanently stuck `true` when switching companies during in-flight standalone requests. | **CLOSED:** Keyed panels by `selectedCompanyId` in `RecruiterWorkspace`, reset `appsLoading` in `useEffect`/`loadAll` and `inspecting` in `useEffect`; verified in `RecruitmentPipeline.test.tsx`. |
| `TG21-H-2` | HIGH | Stale cross-company `finally` cleared active busy lock in both panels; `addShortlist`/`removeShortlist` lacked early re-entrancy guards. | **CLOSED:** Added dedicated `mutationSeqRef` guarding `try`/`catch`/`finally` and early re-entrancy guards in both panels. |
| `TG21-H-3` | HIGH | Cached `commandId` was never invalidated on non-retryable 4xx conflicts (`409 INTENT_CONFLICT`, `REVISION_CONFLICT`, `FROZEN`, `422`, `404`) or reload. | **CLOSED:** Deletes `intentKey` on `!isRetryable` failures (`status === 4xx` except `429`) and clears `commandKeysRef` on `loadAll()`; verified in `RecruitmentPipeline.test.tsx`. |
| `TG21-M-1` | MEDIUM | `APPLICATION_STAGE_TRANSITION` (`reason_code = NULL`) leaked through `GET /api/v1/admin/audit-events` with `"reasonCode": null`. | **CLOSED:** `AuditTrailService.listRedacted` filters `WHERE reason_code IS NOT NULL`, preserving non-null `ReasonCode` contract while keeping atomic stage transition audit records in `audit_event`; verified in `RecruitmentPipelineIT`. |
| `TG21-M-2` | MEDIUM | `Card` silently dropped `aria-busy` passed by `RecruiterPipelinePanel` and `RecruiterShortlistPanel`. | **CLOSED:** `Card.tsx` accepts and forwards `ComponentPropsWithoutRef<'section'>` merging `className`; verified in `RecruitmentPipeline.test.tsx`. |
| `TG21-M-3` | MEDIUM | Dual-button shared spinner in pipeline & shortlist; `"Add to shortlist"` clickable while `inspecting`; stale inspected card remained after shortlist `404`. | **CLOSED:** Replaced scalar busy IDs with scoped `busyAction` state in both panels, disabled Add while `inspecting`, and cleared `inspected` on `404`; verified in `RecruitmentPipeline.test.tsx`. |
| `TG21-M-4` | MEDIUM | Introduced two module dependency cycles (`recruitment <-> discovery` and `recruitment <-> administration`). | **CLOSED:** Extracted `shared/ports/{AuditEventRecorder,CompanyScopeAuthorizer,ProfileProjectionReader}.java` and removed obsolete `discovery/ProfileProjectionModels.java`, restoring a strict acyclic module DAG. |
| `TG21-M-5` | MEDIUM | Cross-company stale `jobs` dropdown leak during `RecruiterWorkspace.loadCompanies` pagination. | **CLOSED:** Synchronously clears `jobs`/`jobCursor`/`jobHasPrior` when `chosen?.companyId !== selectedCompanyRef.current` before awaiting `loadJobs`. |
| `TG21-M-6` | MEDIUM | Missing IT & UI coverage for non-terminal D1 freeze before/after physical purge, replay zero-duplicate audit/event check, audit rollback, shortlist pagination/eligibility, conflict/company-switch UI races. | **CLOSED:** Expanded `RecruitmentPipelineIT` (`3/3`) and `RecruitmentPipeline.test.tsx` (`3/3`) covering every gap. |
| `TG21-L-1` | LOW | `removeFromShortlist` lacked non-locking membership pre-check before locking `company FOR SHARE`. | **CLOSED:** Calls `companyScope.requireActiveCompanyMember` after `requireLiveUnderLock` and before `lockActiveCompanyMembership`. |
| `TG21-L-2` | LOW | Signed `UUID.compareTo` in `AccountModerationPort` diverged from PostgreSQL unsigned UUID order. | **CLOSED:** Uses `Long.compareUnsigned` (MSB then LSB) in both `toggleEnabled` and `requireLiveAndCheckCandidateEnabled`. |
| `TG21-L-3` | LOW | Eligibility queries omitted `a.role = 'CANDIDATE'` defense-in-depth. | **CLOSED:** Enforced `role = 'CANDIDATE'` in `ProfileProjectionPort`, `PipelineService.listShortlist`, and `AccountModerationPort.requireLiveAndCheckCandidateEnabled`. |
| `TG21-L-4` | LOW | Stale success `notice` lingered across manual reload/filter/paging; duplicate shortlist headlines shared `aria-label`. | **CLOSED:** Cleared `notice` on manual reload/filter/paging and added short profile ID disambiguation to shortlist row `aria-label`s. |

---

## 2. Independent Live Gate Results (`v0.2.0`)
- **Backend Unit & MockMvc:** `37/37` PASS (`PipelineTransitionTest` + existing suites).
- **Backend Live PostgreSQL 18 (`postgres-it`):** `22/22` PASS (`RecruitmentPipelineIT` `3/3`, `JobApplicationsIT` `3/3`, `CompanyAndJobIT` `2/2`, `ProfilesAndAdminIT` `3/3`, `AuthAndRbacIT` `7/7`, `PostgresSchemaAndFlywayIT` `4/4`).
- **Frontend:** `tsc --noEmit` PASS, `51/51` Vitest PASS (`10/10` files), `vite build` PASS.
- **Static & Security Gates:** `TG-021/verify.py` PASS (`21/58`, acyclic module DAG), `gitleaks git` PASS (`0` leaks), `docker compose config --quiet` PASS.
- **Spend:** `USD 0.00`.

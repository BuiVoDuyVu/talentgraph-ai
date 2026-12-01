# Independent Review Report — TG-019 (Round 1 & Round 2)

**Task:** `TG-019` — Company & Job Management, Moderation & Public Job Directory  
**Brief:** [TASK-BRIEF.md](TASK-BRIEF.md) (`v1.0.0`)  
**Independent Reviewer:** Isolated read-only `research` subagent (`ed044e1e-4771-4c2d-9a18-0cfba0f37efd`) + Antigravity live verification gates  
**Final Verdict:** **`REVIEW_PASS`** (`v0.2.0`, `2026-12-01`) — `0` open `CRITICAL`, `0` open `HIGH`, `0` open `MEDIUM`, `0` open `LOW`, `0` regressions.

---

## 1. Round 1 Findings (`CHANGES_REQUESTED`) & Round 2 Verification (`REVIEW_PASS`)

| ID | Severity | Round 1 Finding Summary | Round 2 Closure |
|---|---|---|---|
| `TG19-C-1` | CRITICAL | `RecruiterWorkspace` `loadCompanies` `selectedCompanyId` dependency loop caused duplicate fetches & unmounted newly created companies. | **CLOSED:** Tracked via `selectedCompanyRef`, cleared `jobs` on company switch, fenced with `jobsSeqRef`. |
| `TG19-C-2` | CRITICAL | `RecruiterWorkspace` omitted Company Edit (`PATCH`), Job Edit (`PUT`), multi-row skill requirements with `minimumLevel`, and `409` reload recovery. | **CLOSED:** Added full Company Edit, Job Edit with clearance-reset warning, multi-row requirements, and `409` reload CTAs. |
| `TG19-H-1` | HIGH | `GET /api/v1/jobs` omitted `sd.source_revision = j.content_revision` and `sd.job_id IS NOT NULL`, defeating partial GIN `search_job_fts`. | **CLOSED:** Strict `INNER JOIN search_document sd` with `sd.job_id IS NOT NULL AND sd.source_revision = j.content_revision`; verified in `CompanyAndJobIT`. |
| `TG19-H-2` | HIGH | `toggleCompanyEnabled(false)` deleted `search_document` in arbitrary order and queried `job` inside `discovery`. | **CLOSED:** Locks `job` `ORDER BY id ASC FOR SHARE` in `recruitment`, passes sorted IDs to `DiscoveryProjectionPort.invalidateJobProjections` locking `search_document` `ORDER BY id ASC FOR UPDATE`. |
| `TG19-H-3` | HIGH | `getCompanyJob` and `listCompanyJobs` had TOCTOU gap between membership check and job query. | **CLOSED:** Single atomic join on `getCompanyJob`; `REPEATABLE_READ` + SQL `company`/`membership` join on `listCompanyJobs`. |
| `TG19-H-4` | HIGH | Missing pagination, Reload/Retry controls, distinct `INVALID_STATE`/`REVISION_CONFLICT` messages, and filter race guard on Admin & Recruiter workspaces. | **CLOSED:** Full cursor pagination, Reload/Retry controls, distinct 409 messages, and `jobsSeqRef` guard added. |
| `TG19-M-1` | MEDIUM | Duplicate `(canonicalSkillId, taxonomyVersion)` requirements accepted in `parseJobInput`. | **CLOSED:** Rejected with `422 INVALID_VALUE` on `requirements`; verified in IT. |
| `TG19-M-2` | MEDIUM | `normalizeText` rejected `\n`/`\r` on 4000-char `<textarea>` descriptions. | **CLOSED:** Added `requireMultilineText` + `whitespace-pre-line` rendering; verified in IT. |
| `TG19-M-3` | MEDIUM | `OR` keyset predicate weakened `job_published_page` scan and used JVM-timezone `Timestamp`. | **CLOSED:** Row-value tuple `(j.published_at, j.id) < (?, ?)` with UTC `OffsetDateTime`. |
| `TG19-M-4` | MEDIUM | `PublicJobDirectory`/`PublicJobDetail` async races, `400`/`422` handling, disabled-company `404` fallback. | **CLOSED:** Added `seqRef`, mapped `400`/`404` (including `companies/{id}`) to unavailable, preserved cursor on Retry, `<nav>` pagination. |
| `TG19-M-5` | MEDIUM | Duplicate `"Description"` labels, missing `aria-invalid`/`aria-describedby`, `flex` on `<td>`, inline raw revisions. | **CLOSED:** Distinct labels, form-scoped linked field errors, `<td><div>` wrapper + `"Terminal (closed)"`, revisions in `TechnicalDetailsDrawer`. |
| `TG19-M-6` | MEDIUM | Missing concurrency, `503 SEARCH_UNAVAILABLE`, A1 matrix, invalid cursor, embedding cascade, and UI tests. | **CLOSED:** Added full coverage across `IdentityWebTest`, `CompanyAndJobIT`, and `CompanyAndJob.test.tsx`. |
| `TG19-L-1` | LOW | Unjoined recruiter took `FOR UPDATE` on foreign company before membership check. | **CLOSED:** Non-locking membership pre-check before locking `company -> membership`. |
| `TG19-L-2` | LOW | `contentHash` omitted structured attributes; `queryForObject` null checks were dead code. | **CLOSED:** Hashed all projected attributes; switched to `db.query` + `isEmpty()`. |
| `TG19-L-3` | LOW | Write routes ignored unknown query params; workspaces omitted `correlationId` on success. | **CLOSED:** Added `requireOnlyQueryParams(request, Set.of())` on write routes and `authedFetchWithMeta`; Round 2 polish notes (form-scoped error keys + clearing alert on manual Reload jobs) also closed. |

---

## 2. Independent Live Gate Results (`v0.2.0`)
- **Backend Unit & MockMvc:** `35/35` PASS.
- **Backend Live PostgreSQL 18 (`postgres-it`):** `16/16` PASS (`CompanyAndJobIT` `2/2`, `ProfilesAndAdminIT` `3/3`, `AuthAndRbacIT` `7/7`, `PostgresSchemaAndFlywayIT` `4/4`).
- **Frontend:** `tsc --noEmit` PASS, `43/43` Vitest PASS, `vite build` PASS.
- **Static & Security Gates:** `TG-019/verify.py` PASS (`19/58`), `gitleaks git` PASS (`0` leaks), `docker compose config --quiet` PASS.
- **Spend:** `USD 0.00`.

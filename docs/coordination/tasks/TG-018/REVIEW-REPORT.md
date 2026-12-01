# Independent Review Report — TG-018 (Round 1 & Round 2)

**Task:** `TG-018` — Candidate & Recruiter Profiles, Fact Provenance (`D2`), Privacy & Minimal Admin Account Controls  
**Brief:** [TASK-BRIEF.md](TASK-BRIEF.md) (`v1.0.0`)  
**Independent Reviewer:** Isolated read-only `research` subagent (`1f3cf828-a107-4a57-a63d-e51381f2e119`) + Antigravity live verification gates  
**Final Verdict:** **`REVIEW_PASS`** (`v0.2.0`, `2026-12-01`) — `0` open `CRITICAL`, `0` open `HIGH`, `0` open `MEDIUM`, `0` open `LOW`.

---

## 1. Round 1 Adversarial Findings (`CHANGES_REQUESTED`) & Round 2 Closure (`REVIEW_PASS`)

| ID | Severity | Summary of Round 1 Finding | Round 2 Closure Verification |
|---|---|---|---|
| `TG18-C-1` | CRITICAL | `ProfileService.evidencePathPresent` matched `ev.path("path")` instead of `TG-006`/`TG-007` JSON Pointer `/suggestions/{i}/evidence/{j}`. | **CLOSED:** Strict regex `^/suggestions/(0|[1-9][0-9]*)/evidence/(0|[1-9][0-9]*)$` + bounds + non-blank `path` + `0 <= start < end`; raw untrimmed pointer parsing; verified by `ProfileEvidencePointerTest` & `ProfilesAndAdminIT`. |
| `TG18-C-2` | CRITICAL | Write transactions in `AccountModerationPort` and `ProfileService` did not recheck caller account/session authority under `TG-005` `account -> session` locks at commit. | **CLOSED:** Added `AccountModerationPort.requireLiveUnderLock` and deterministic UUID-ordered dual-account locking + actor session verification before target lookup in `toggleEnabled`; wired on all 5 `ProfileService` writes and `AdministrationService.moderateAccount`; verified in `ProfilesAndAdminIT`. |
| `TG18-H-1` | HIGH | `ACCEPT_FROM_CV` did not verify `extraction.source_revision = resume.source_revision`. | **CLOSED:** Reads `resume.source_revision` under `FOR SHARE` and predicates `extraction.source_revision = ?`; verified with negative IT fixture. |
| `TG18-H-2` | HIGH | `PUT /api/v1/profile/facts/{factId}` ran `resolveProvenanceKind` (`422`) before verifying target fact ownership (`404`). | **CLOSED:** Checks `profile_fact` existence (`404`) and revision (`409`) under `profile FOR UPDATE` before `resolveProvenanceKind`, then locks `profile_fact FOR UPDATE`; verified in `ProfilesAndAdminIT`. |
| `TG18-H-3` | HIGH | Frontend `apiFetch` discarded `ETag` on `204` deletes and fabricated `revision + 1` instead of forwarding server `ETag` as `If-Match`. | **CLOSED:** Added `apiFetchWithMeta` / `authedFetchWithMeta` capturing `ETag` & `X-Correlation-Id` before `204` return; verified forwarding non-sequential server `ETag: "\"7\""` in `ProfilesAndAdmin.test.tsx`. |
| `TG18-H-4` | HIGH | Extreme `from`/`to` timestamps on `GET /admin/audit-events` caused `500`/`503` instead of `422`. | **CLOSED:** `ContractValidation.parseBoundedOptionalInstant` bounds instants to `[1970-01-01T00:00:00Z, 9999-12-31T23:59:59.999999Z]` and rejects blank strings with `422 INVALID_VALUE`; verified in unit & IT tests. |
| `TG18-H-5` | HIGH | `AdminModerationWorkspace` omitted audit filters, accounts pagination, loading/empty separation, row-button concurrency lock, a11y labels, and `auditId` prop. | **CLOSED:** Added full filter form, dual cursor pagination, distinct loading/error/empty states, `disabled={busyId !== null}`, `scope="col"`, per-row `aria-label`, and `TechnicalDetailsDrawer.auditId`. |
| `TG18-M-1` | MEDIUM | `GET /api/v1/profile` ran two `READ COMMITTED` selects risking torn revision/facts snapshot. | **CLOSED:** Annotated with `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`. |
| `TG18-M-2` | MEDIUM | Body revisions and `If-Match` allowed values above `Number.MAX_SAFE_INTEGER` (`9_007_199_254_740_991`). | **CLOSED:** Enforced `MAX_SAFE_JSON_INTEGER` across `requireNonNegativeLong` (`422`) and `parseIfMatchRevision` (`400`). |
| `TG18-M-3` | MEDIUM | Blank `?cursor=` silently returned page 1, and unknown/duplicate GET query params were ignored. | **CLOSED:** `KeysetCursor.decode` treats only `null` as omitted; added `ContractValidation.requireOnlyQueryParams` on all 3 GET endpoints. |
| `TG18-M-4` | MEDIUM | Enum inputs were whitespace-trimmed; audit filters capped at 100 chars; empty PATCH misattributed `expectedRevision`. | **CLOSED:** Added exact `requireEnum`, expanded audit filters to `200`, and returned unattributed `422 INVALID_VALUE` on empty/no-op PATCH. |
| `TG18-M-5` | MEDIUM | `CandidateProfileWorkspace` lacked Retry card & `TechnicalDetailsDrawer` on load failure, consistent `409` reload recovery, and `noValidate` + `aria-invalid`/`aria-describedby` field errors. | **CLOSED:** Implemented Retry card, persistent `TechnicalDetailsDrawer`, consistent `409` reload recovery, accessible field errors, and functional state updaters; verified in Vitest. |
| `TG18-M-6` | MEDIUM | `AuthProvider.authedFetch` omitted pre-refresh on null token and left stale session on second `401`; `/recruiter` omitted actor context. | **CLOSED:** Hardened `authedFetchWithMeta` and added `RecruiterContext` on `/recruiter`. |
| `TG18-L-1` | LOW | Missing `updated != 1` check in `patchProfile`, JSON canonical HMAC + role check in `SyntheticProfileProvenance`, `.env.example` keys, and negative tests. | **CLOSED:** All 4 items implemented and verified; Round 2 polish items (`text-error-text` token and pure `setProfileEtag` placement) also closed. |

---

## 2. Independent Live Gate Results (`v0.2.0`)
- **Backend Unit & MockMvc:** `35/35` PASS (`0` failures/skipped).
- **Backend Live PostgreSQL 18 (`postgres-it`):** `14/14` PASS (`0` failures/skipped).
- **Frontend:** `tsc --noEmit` PASS, `39/39` Vitest PASS, `vite build` PASS.
- **Static & Security Gates:** `TG-018/verify.py` PASS (`6/6` frozen baselines, `4/4` archive, `18/58` sync, `0` secrets, `0` browser storage tokens), `gitleaks git` PASS (`0` leaks), `docker compose config --quiet` PASS.
- **Spend:** `USD 0.00` (mock AI only).

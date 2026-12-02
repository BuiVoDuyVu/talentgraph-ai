# IMPLEMENTATION-REPORT — TG-022: Candidate & Recruiter Dashboards + Phase 3 Live Demo #2

- **Task ID & Status:** `TG-022` · `v0.2.0 · ACCEPTED` (`2026-12-02`)
- **Milestone:** `M3.2 Product UI` (**Phase 3 Gate — Phase 3 `5/5` COMPLETE**)
- **Branch:** `feature/TG-022-dashboards-demo-2` (branched off `TG-021` `d6cf34f13c41c174a6ad7dda884827ba11aa5870`)
- **Implemented By:** Antigravity (under Product Owner Option 2 temporary delegated implementation while Codex is on weekly ChatGPT Plus cooldown until `2026-12-07T00:49:00+07:00`)
- **Independently Reviewed By:** Isolated read-only adversarial `research` subagent (`d7c0c725-91c8-417f-bd56-39329819f0f8`, Round 3 `REVIEW_PASS`)

## 1. Summary of Deliverables

### 1.1 Frontend Dashboard, Inspection, & Responsive UI
- **`frontend/src/components/ui/DashboardKpiGrid.tsx`:** Reusable Figma `v0.2.0`-aligned KPI summary grid (`Submitted`, `In review`, `Offered`, `Rejected` + `Total tracked applications`) with strict runtime count validation (`isValidDashboardCounts`), solid semantic surfaces (`bg-surface-subtle`, `bg-lavender`, `bg-success-bg`, `bg-danger-bg`), accessible `role="status"` loading skeleton wrapping `aria-hidden="true"` `<SkeletonCard />` placeholders (zero duplicate `region` landmarks), and responsive `text-[32px] leading-10 md:text-4xl` numerals.
- **`frontend/src/layout/AppShell.tsx`:** Added mobile-only (`md:hidden`) role-aware bottom `Quick navigation` bar with solid `bg-surface` backdrop, safe-area padding (`pb-[calc(6rem+env(safe-area-inset-bottom))] md:pb-12` on `<main>`), and `>=44px` touch targets.
- **`frontend/src/features/jobs/PublicJobDetail.tsx` (`P2`):** Added explicit guest `"Sign in to apply"` prompt (`inline-flex min-h-11 items-center`) linking to `/auth`, and a non-candidate informational notice for signed-in Recruiter/Admin users.
- **`frontend/src/features/profiles/CandidateProfileWorkspace.tsx` & `CandidateApplicationsPanel.tsx` (`C1`):**
  - Added quick section jump links (`Dashboard`, `Saved jobs`, `My applications`, `Profile & provenance`) with `>=44px` touch targets and solid `hover:bg-lavender`.
  - Integrated `DashboardKpiGrid`, actionable `<Link to="/">Browse published jobs</Link>` in the empty state, and `"Inspect details"` (`GET /api/v1/me/applications/{applicationId}`) with defensive payload validation (`isValidApplicationView`), async cancellation (`detailSeqRef`), per-row spinner isolation, accessible `<section tabIndex={-1} aria-labelledby>` focus movement with visible 2px `:focus-visible` ring, and post-commit focus restoration (`pendingFocusRestoreRef`).
- **`frontend/src/features/recruitment/RecruiterWorkspace.tsx`, `RecruiterPipelinePanel.tsx`, & `RecruiterShortlistPanel.tsx` (`R1`/`R4`/`R5`):**
  - Added dynamic recruiter section jump navigation (`Companies`, `Job listings`, `Pipeline`, `Shortlist`) with `>=44px` touch targets.
  - Integrated `DashboardKpiGrid` and `"Inspect details"` (`GET /api/v1/companies/{companyId}/applications/{applicationId}`) showing live & frozen D1 status, stage timeline, async race fencing (`inspectingAppId !== null` disabling concurrent transitions/filters/paging; `moveStage` synchronously cancelling stale inspect and clearing `selectedApp` on transition or `409`), visible 2px `:focus-visible` ring, and post-commit focus restoration.
- **`frontend/src/features/dashboards/Dashboards.test.tsx`:** Added 4 comprehensive Vitest suites verifying KPI loading accessibility, guest/Recruiter/Admin/Candidate `BroadcastChannel` navigation adaptation, Candidate `C1` inspection/focus/404/empty states, and Recruiter `R1`/`R4` frozen D1 inspect, in-flight Close cancellation + post-commit focus restoration, and `moveStage` `409` cleanup.

### 1.2 Phase 3 Live Intermediate Technical Demo #2
- Full live end-to-end synthetic workflow executed on disposable Compose project `tg022demo` (`3/3` healthy containers) across Desktop `1440×960` and Mobile `390×844` with zero console/page errors, zero horizontal overflow, host-verified screenshots, and clean teardown (`docs/coordination/tasks/TG-022/DEMO-2-EVIDENCE.md`).

## 2. Verification Evidence
- **Frontend `npm.cmd run typecheck`:** PASS (`0` errors)
- **Frontend `npm.cmd test`:** PASS (**55/55 tests across 11/11 test files**)
- **Frontend `npm.cmd run build`:** PASS (`dist/assets/index-CqH-13ZL.css`: `.bg-surface` & `.bg-lavender` compiled, `0` dropped `/opacity` utilities, `0` `outline-none`)
- **Backend Java 21 `mvn.cmd -o -B test`:** PASS (`37/37` unit tests)
- **Backend live PostgreSQL 18 `postgres-it`:** PASS (`22/22` integration tests)
- **Verification script (`python -I -B docs/coordination/tasks/TG-022/verify.py`):** PASS
- **Secret scan (`gitleaks git . --config .gitleaks.toml --redact --no-banner`):** PASS (`0` leaks)
- **Recorded AI spend:** `USD 0.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`)

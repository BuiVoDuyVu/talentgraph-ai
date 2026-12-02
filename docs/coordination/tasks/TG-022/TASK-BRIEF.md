# TASK-BRIEF — TG-022: Candidate & Recruiter Dashboards + Phase 3 Live Intermediate Technical Demo #2

## 1. Task ID & Version
- **Task ID:** `TG-022` — Candidate & Recruiter Dashboards (Phase 3, Milestone `M3.2 Product UI` — **Phase 3 Gate**)
- **Brief Version:** `v1.0.0` (`2026-12-02`)
- **Authorization:** Standing roadmap authorization under **`Full Autonomous Development — Final Acceptance Only`** + Product Owner Option 2 temporary implementation delegation (`docs/DECISION-LOG.md`, `2026-12-01 21:12 +07:00`, `USD 0.00` spend).
- **Active Branch:** `feature/TG-022-dashboards-demo-2` (branched off accepted `TG-021` commit `d6cf34f13c41c174a6ad7dda884827ba11aa5870`).

## 2. Objective
Deliver polished, responsive, accessible **Candidate (`C1`) and Recruiter (`R1`–`R5`) Dashboards** aligned with `TG-010 v0.2.0` (`docs/design/UI-UX-SPEC.md`), complete single-application inspection flows (`GET /me/applications/{applicationId}`, `GET /companies/{companyId}/applications/{applicationId}`), guest sign-in prompt on `P2` Public Job Detail, and mobile bottom navigation at `390×844`, followed by **Phase 3 Live Intermediate Technical Demo #2** on a disposable Docker Compose stack verified in a real browser across desktop (`1440×960`) and mobile (`390×844`) viewports.

## 3. Scope & Technical Requirements

### 3.1 Frontend Dashboard & Responsive Polish (`P2`, `C1`, `R1`–`R5`, `M2`/`M3`, `S1`)
- **`AppShell.tsx`:** Add mobile-only role-aware bottom quick navigation (`md:hidden`, safe-area padded, `min-h-11` touch targets) and bottom main padding (`pb-24 md:pb-12`) so mobile views at `390×844` keep navigation reachable without clipping content.
- **`PublicJobDetail.tsx` (`P2`):** Display an explicit guest sign-in prompt (`Sign in to save this job or apply`) linking to `/auth` when `!actor`, and a non-candidate informational notice when signed in as Recruiter/Admin.
- **`CandidateApplicationsPanel.tsx` (`C1`):**
  - Upgrade KPI summary tiles to Figma `v0.2.0` hierarchy (`font-display` KPI numerals, semantic status accents, `SkeletonCard` while loading per `S1`).
  - Add `"Inspect application"` button calling `GET /api/v1/me/applications/{applicationId}` with cancellation guard (`detailSeqRef`), loading/error states, and full stage timeline card.
  - Ensure first-use empty applications state includes an actionable `<Link to="/">Browse published jobs</Link>`.
- **`RecruiterWorkspace.tsx` & `RecruiterPipelinePanel.tsx` (`R1`/`R4`):**
  - Add quick section jump navigation (`Companies`, `Job listings`, `Pipeline`, `Shortlist`) and active company summary header.
  - Upgrade Recruiter Pipeline KPI tiles to Figma `v0.2.0` hierarchy (`font-display` numerals, semantic accents, `SkeletonCard` while loading).
  - Add `"Inspect application"` button calling `GET /api/v1/companies/{companyId}/applications/{applicationId}` with cancellation guard (`detailSeqRef`), showing live workflow fields, D1 frozen badge, stage history, and error recovery.
- **No backend contract changes** (`TG-018`–`TG-021` already implement all Phase 3 endpoints; all existing backend unit + live PostgreSQL 18 IT tests must continue passing `100%`).

### 3.2 Phase 3 Live Intermediate Technical Demo #2 (`DEMO-2-EVIDENCE.md`)
- Stand up disposable Compose project `tg022demo` (`SERVER_PORT=18080`, `FRONTEND_PORT=5173`, `COMPOSE_BAKE=false`, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `OPENAI_API_KEY=`, `AUTH_COOKIE_MODE=local-http`).
- Run full end-to-end synthetic Phase 3 journey in a live browser (`browser` subagent, Model `"flash"`) covering:
  1. Synthetic Recruiter creates company & draft job -> Admin clears job -> Recruiter publishes job.
  2. Guest browses public directory `/` & views `/jobs/:jobId` with guest sign-in prompt.
  3. Synthetic Candidate registers/signs in -> creates synthetic profile + manual skill assertion -> saves & applies to published job -> verifies Candidate Dashboard (`Submitted: 1`) & single-application detail.
  4. Synthetic Recruiter views Recruiter Pipeline Dashboard (`Submitted: 1`) -> inspects application detail -> advances `SUBMITTED -> IN_REVIEW -> OFFERED` (`Offered: 1`).
  5. Candidate reloads `/candidate` -> verifies `Offered: 1` and full 3-step timeline.
  6. Desktop (`1440×960`) and Mobile (`390×844`) responsive QA with zero console/page errors and zero horizontal overflow, followed by full `docker compose -p tg022demo down -v --remove-orphans` teardown.

## 4. Mandatory Quality & Acceptance Gates
1. `python -I -B docs/coordination/tasks/TG-022/verify.py` exits `0`.
2. `gitleaks git . --config .gitleaks.toml --redact --no-banner` exits `0` (`0` leaks).
3. Java 21 `mvn.cmd -o -B test` (`37/37`) and live PostgreSQL 18 `postgres-it` (`22/22`) pass `100%`.
4. Frontend `npm.cmd run typecheck`, `npm.cmd test`, and `npm.cmd run build` pass `100%`.
5. Independent adversarial `research` subagent review completes with `0` open `CRITICAL`/`HIGH`/`MEDIUM` findings (`REVIEW_PASS`).
6. Live Phase 3 Intermediate Technical Demo #2 verified in a real browser with host-verified evidence (`docs/coordination/tasks/TG-022/DEMO-2-EVIDENCE.md`) and clean Compose teardown.
7. `USD 0.00` spend, zero secrets committed, zero frozen baseline modifications.

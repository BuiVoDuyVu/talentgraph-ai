# TASK-BRIEF — TG-013: React Frontend Setup & Approved Premium Design System (`v0.2.0`)

## 1. Task ID
`TG-013` — React Setup (Phase 2, Milestone `M2.1 Repository & Environment`)

## 2. Brief Version
`v1.0.0` (2026-11-30 — Pre-authored by Antigravity during Codex quota pause; **strictly gated on `TG-012 REVIEW_PASS`**)

> **Execution Gate & Branching (`Full Autonomous Development — Final Acceptance Only`):**
> 1. **Prerequisite Gate:** Do NOT begin `TG-013` until `TG-012` (`Spring Boot Setup`) achieves **`REVIEW_PASS`** in `docs/coordination/tasks/TG-012/REVIEW-REPORT.md` and Antigravity (Release Manager) commits `TG-012` on `feature/TG-012-spring-boot-setup` and checks out **`feature/TG-013-react-setup`** off `feature/TG-012-spring-boot-setup` (keeping local `main` strictly untouched until final PO merge approval!).
> 2. **Close `TG-012` (`12/58`, Phase 2 `2/7`):** As Step 1 of `TG-013`, Codex verifies `TG-012/REVIEW-REPORT.md` (`REVIEW_PASS`) and closes `TG-012` as delegated `ACCEPTED` (`12/58`, Phase 2 `2/7`) across `ACCEPTANCE-LOG.md`, `TASK-BOARD.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md`.

## 3. Objective
Scaffold a clean, reproducible, accessible **React + TypeScript + Vite + Tailwind CSS + `shadcn/ui`-aligned** frontend application under `frontend/` that faithfully implements the Product Owner-approved **`v0.2.0` Premium AI SaaS Design System** (`docs/design/UI-UX-SPEC.md`, `35` exact `--tg-*` CSS custom properties, `Plus Jakarta Sans` / `Inter` / `JetBrains Mono`, Midnight Navy `#10162F` sidebar, Electric Violet `#7C3AED` / Indigo `#6366F1` / Cyan `#22D3EE` controlled AI accents, Emerald Teal `#10B981` positive indicators, light `#F5F7FC` canvas), core accessible UI primitives (`Button`, `StatusBadge`, `ProvenanceChip`, `AlertBanner`, `Card`, `TechnicalDetailsDrawer`), a typed `TG-006` HTTP API client (handling `ApiErrorResponse`, `X-Correlation-Id`, `Retry-After`, `200 KEYWORD_FALLBACK` vs `503`), a role-aware responsive navigation shell (`Public`, `Candidate`, `Recruiter`, `Admin`, desktop `1440px` + mobile `390×844` drawer), live `/api/v1/health` status check integration, and automated Vitest + React Testing Library tests.

## 4. Business Context
Product Owner **Bùi Võ Duy Vũ** approved `v0.2.0` Premium AI SaaS (`https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH`) as the flagship portfolio visual baseline. Building the exact `35` semantic CSS tokens, accessible primitives, typed API client, and responsive layout shell cleanly in `TG-013` ensures every Phase 3–5 screen (`TG-017`–`TG-036`) shares one cohesive, non-clipping, WCAG 2.1 AA-ready UI architecture.

## 5. Prerequisites
- `TG-010` (`docs/design/UI-UX-SPEC.md` `v0.1.0`, SHA-256 `88ef20bfb50185947c9422ed005386b9dd686b2c579849da520ddacda1f54813`) accepted (`10/58`).
- `TG-011` (`Repository & AGENTS.md`) accepted (`11/58`).
- `TG-012` (`Spring Boot Setup`) passed `REVIEW_PASS` (closing to `12/58` as Step 1 of this run).
- Verified host Node.js `v24.20.0` (`npm.cmd` on Windows; note sandbox network limits — if `npm.cmd install` requires network outside Codex sandbox, Codex creates exact `package.json`/source/test files cleanly and Antigravity runs `npm.cmd install`, `npm.cmd run build`, `npm.cmd test`, and browser visual QA!).

## 6. Scope
1. **Vite + React + TypeScript + Tailwind Project (`frontend/`):**
   - `frontend/package.json`: React `19` or `18`, TypeScript strict mode (`tsconfig.json`, `strict: true`, `noUncheckedIndexedAccess: true`), Vite, Tailwind CSS, `lucide-react` icons, `react-router-dom`, Vitest + `@testing-library/react` + `@testing-library/jest-dom` + `jsdom`.
   - Scripts: `dev` (port `5173`, Vite proxy `/api` → `http://localhost:8080` matching `CORS_ALLOWED_ORIGIN=http://localhost:5173`), `build` (`tsc --noEmit && vite build`), `lint` / `typecheck`, `test` (`vitest run`).
   - Clean `.env.example` compatibility (`VITE_API_BASE_URL=/api/v1` default so same-origin dev proxy satisfies `SameSite=Strict` cookie topology from `TG-008`!).
2. **Approved `v0.2.0` Design System & Semantic Tokens (`frontend/src/styles/tokens.css` & Tailwind config):**
   - Define ALL `35` exact `--tg-*` CSS custom properties verbatim from `docs/design/UI-UX-SPEC.md` lines 21–57 (`--tg-navy-sidebar: #10162F` through `--tg-shadow-active`).
   - Bind Tailwind theme keys (`navy-sidebar`, `navy-deep`, `violet`, `violet-dark`, `indigo`, `cyan`, `lavender`, `emerald`, `warning`, `error`, radii `r-sm..r-xl`, shadows `shadow-card/hero/active`) directly to `var(--tg-*)` — zero hardcoded hex colors scattered in components!
   - Configure fonts (`Plus Jakarta Sans`, `Inter`, `JetBrains Mono` with clean system fallback stack so offline/CI renders cleanly without blocking!).
   - Enforce visible `2px` focus rings on both Midnight Navy (`#10162F`) and light (`#F5F7FC`/`#FFFFFF`) surfaces, `prefers-reduced-motion` support, and non-clipping badge wrapping (`min-width` + `white-space: nowrap` on badge, wrapping container on narrow screens).
3. **Accessible Core UI Primitives (`frontend/src/components/ui/`):**
   - `Button` (`primary` violet-indigo controlled gradient/solid, `secondary`, `ghost`, `destructive`; explicit `disabled`, `loading` with `aria-busy` & spinner preventing double-submit).
   - `StatusBadge` (always icon + text label — NEVER color alone; supports `SUPPORTED` emerald `#047857`, `CONFIRMED_MISSING` error `#B91C1C`, `UNKNOWN` neutral slate, `KEYWORD_FALLBACK` amber `#B45309`, `SUBMITTED` / `IN_REVIEW` / `OFFERED` / `REJECTED` — zero fabricated `Expert`/`Advanced`/`Basic` levels or `Interview` stage!).
   - `ProvenanceChip` (`D2` `EXTRACTION_ACCEPTED` vs `OWNER_AUTHORED` independent badge).
   - `AlertBanner` (`info`, `success`, `warning`, `error` with `role="alert"` on actionable failures and `aria-live="polite"` on status updates).
   - `Card` & `SkeletonCard` (`aria-busy="true"` loading skeleton matching card dimensions).
   - `TechnicalDetailsDrawer` (collapsible disclosure keeping `correlationId`, `ETag`/`revision`, `operationKey`, and `micro-USD` out of everyday headers while remaining accessible for inspection).
4. **Responsive Layout Shell & Routing Skeleton (`frontend/src/layout/` & `frontend/src/routes/`):**
   - Consistent Midnight Navy `#10162F` left sidebar (`256px` desktop, collapsible accessible drawer on mobile `390×844` with `Escape` close & focus return), clean light header (`#FFFFFF`, role indicator, synthetic-data-only badge — ZERO unapproved `FR-22` notification bell!).
   - Skip-to-main link (`<a href="#main-content">Skip to main content</a>`) and semantic landmarks (`<nav>`, `<header>`, `<main id="main-content">`).
   - Route skeleton aligned with `UI-UX-SPEC.md` (`P1` `/`, `P2` `/jobs/:jobId`, `P3` `/auth`, `C1` `/candidate`, `R1` `/recruiter`, `A1` `/admin`, plus graceful `404` route) displaying honest foundation/coming-soon scaffolding for Phase 3–5 domain screens (zero fake/fabricated business metrics or invented records!) plus a live backend health badge calling `GET /api/v1/health` with explicit `Loading`, `Healthy (UP)`, and `Unavailable (503 / network error)` retryable states.
5. **Typed `TG-006` API Client (`frontend/src/lib/api/`):**
   - Typed `ApiErrorResponse`, `ApiErrorCode` (all 18 `TG-006` codes), `HealthResponse` (`{status: 'UP' | 'READY'}`), `Page<T>`, `RetrievalMode` (`HYBRID | SEMANTIC_ONLY | KEYWORD_FALLBACK | KEYWORD_ONLY`).
   - `apiFetch<T>` wrapper sending `credentials: 'include'` (same-origin `/api/v1`), optional `Idempotency-Key` / `If-Match` / `X-Profile-Id` / `Authorization: Bearer` headers, parsing structured `ApiErrorResponse` + `Retry-After` + `X-Correlation-Id` without throwing opaque crashes on non-JSON network failures.
6. **Automated Unit & Component Tests (`frontend/src/**/*.test.tsx`):**
   - Token stylesheet test verifying all `35` `--tg-*` CSS custom properties exist with exact hex/dimension values from `UI-UX-SPEC.md`.
   - Component tests verifying: `StatusBadge` renders icon + label for `SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN` (and exact 4 hiring stages), `Button` disables duplicate clicks while `loading`/`aria-busy`, `AlertBanner` sets `role="alert"` on error, `TechnicalDetailsDrawer` starts collapsed and toggles cleanly, `AppShell` renders skip link + Midnight Navy sidebar + synthetic-only indicator + ZERO notification bell (`FR-22` excluded).
   - Typed `apiFetch` tests (mocked `fetch`) verifying: `200 {"status":"UP"}`, `503 TEMPORARILY_UNAVAILABLE` parsing `correlationId` & `Retry-After`, network outage safe error normalization, and `Idempotency-Key`/`If-Match` header forwarding.
   - Live health status widget test verifying `Loading` → `UP` and `Loading` → `Error + Retry` recovery transitions.

## 7. Out of Scope
- Real authentication forms/JWT refresh loops (`TG-016`), real Profile/Job/Application CRUD (`TG-018`–`TG-022`), Resume Upload/Evidence Inspector (`TG-023`–`TG-029`), Search/Matching views (`TG-030`–`TG-036`), Playwright E2E suite (`TG-049`), or any deferred `FR-21`–`FR-23` feature.
- Modifying `backend/` (unless a bug is explicitly tracked), modifying accepted Phase 1 docs, or spending > `USD 0`.

## 8. Technical Requirements
1. `npm.cmd run build` (`tsc --noEmit && vite build`) and `npm.cmd test` (`vitest run`) MUST exit `0` with zero TypeScript errors, zero skipped tests, and clean production bundle.
2. Zero hardcoded real credentials, zero personal emails, zero external paid CDN dependencies required for build/test.
3. Zero `FR-21`–`FR-23` UI surfaces (explicitly NO notification bell, NO CV version picker, NO candidate comparison widget, NO taxonomy editor).

## 9. Implementation Strategy
1. After `TG-012` receives `REVIEW_PASS` and Antigravity creates `feature/TG-013-react-setup`, Codex closes `TG-012` (`12/58`) across tracking docs.
2. Codex scaffolds `frontend/` (`package.json`, `vite.config.ts`, `tsconfig.json`, Tailwind config, `tokens.css`, UI primitives, layout shell, routing skeleton, typed API client, Vitest tests).
3. Build & test execution: if Codex's network-restricted sandbox cannot fetch npm packages, Codex documents `npm install` pending external runner honestly and Antigravity executes `npm.cmd install`, `npm.cmd run build`, `npm.cmd test`, and live browser visual QA (desktop `1440×960` + mobile `390×844` with live `backend/` `/api/v1/health`!) before issuing `REVIEW_PASS`.
4. Codex writes `docs/coordination/tasks/TG-013/IMPLEMENTATION-REPORT.md`, syncs tracking/knowledge docs, adds `>= 4` Vietnamese React/TypeScript/Tailwind/accessibility interview Q&As in `docs/INTERVIEW-HANDBOOK.md`, and stops at `READY_FOR_REVIEW`.

## 10. Expected Deliverables
1. Closure of `TG-012` to delegated `ACCEPTED` (`12/58`, Phase 2 `2/7`).
2. Complete `frontend/` React + TypeScript + Vite + Tailwind + `v0.2.0` Design System application with typed `TG-006` API client and Vitest test suite.
3. Clean production build (`npm.cmd run build` exit `0`) + passing tests (`npm.cmd test` exit `0`) + live Antigravity browser visual verification (desktop + mobile `390×844`).
4. `docs/coordination/tasks/TG-013/IMPLEMENTATION-REPORT.md` + synchronized tracking & knowledge docs.

## 11. File Ownership
- **Antigravity:** Owns `docs/coordination/tasks/TG-013/TASK-BRIEF.md`, `docs/coordination/tasks/TG-013/REVIEW-REPORT.md`, independent `npm.cmd` build/test/browser QA, and local `.git` commits on `feature/TG-013-react-setup`.
- **Codex:** Owns all files under `frontend/`, `docs/coordination/tasks/TG-013/IMPLEMENTATION-REPORT.md`, and synchronized tracking/knowledge files.

## 12. Acceptance Criteria
1. **Exact `v0.2.0` Token Fidelity:** All `35` `--tg-*` CSS custom properties match `docs/design/UI-UX-SPEC.md` verbatim and map cleanly to Tailwind utilities.
2. **Accessible Primitives & Guardrails:** `Button`, `StatusBadge`, `ProvenanceChip`, `AlertBanner`, `Card`/`SkeletonCard`, `TechnicalDetailsDrawer`, skip-link, semantic landmarks, visible focus rings, zero notification bell (`FR-22`), zero fabricated proficiency levels or hiring stages.
3. **Typed `TG-006` Client & Live Health Flow:** Typed error/health client handles `200`, `503` + `Retry-After`, and network failures gracefully; Vite dev proxy forwards `/api` → `http://localhost:8080`.
4. **Verified Build, Tests & Visual QA:** `tsc --noEmit`, `vite build`, `vitest run` exit `0`, zero console errors in browser check (desktop `1440×960` + mobile `390×844`), `TG-012` closed at `12/58`, `USD 0` spend.

## 13. Testing Requirements
- **Automated (`vitest run`):** Token verification (`35/35`), component accessibility & guardrail tests, typed `apiFetch` success/503/network tests, health widget state transitions.
- **Independent Verification (Antigravity):** `npm.cmd run build`, `npm.cmd test`, plus live desktop & mobile browser screenshot check against running `backend/` `/api/v1/health`.
- **Deferred (`NOT_VERIFIED`):** Full Playwright E2E & axe-core automation (`TG-049`), auth session refresh (`TG-016`), real domain CRUD screens (`TG-018`–`TG-036`).

## 14. Security Considerations
- Zero secrets or personal emails in `frontend/`; never render untrusted HTML via `dangerouslySetInnerHTML`; same-origin `/api/v1` proxy supports `SameSite=Strict` refresh cookie without wildcard CORS.

## 15. Budget Constraints
- **Hard Total Project Cap:** `USD 10.00` lifetime across all 58 tasks.
- **Approved & Actual Spend for `TG-013`:** `USD 0.00`.

## 16. Risks and Trade-offs
1. **Same-Origin Dev Proxy (`/api` → `localhost:8080`):** Keeps local dev consistent with `TG-008`'s `SameSite=Strict` cookie topology while still verifying CORS explicitly on direct backend tests.
2. **Offline Font Fallbacks:** Declaring clean system sans/mono fallbacks behind `Plus Jakarta Sans` / `Inter` / `JetBrains Mono` ensures deterministic rendering in air-gapped CI and local environments.

## 17. Knowledge Transfer Requirements
In `TG-013/IMPLEMENTATION-REPORT.md` and `docs/INTERVIEW-HANDBOOK.md` (Vietnamese with English technical terms), explain:
1. Why CSS custom properties (`--tg-*`) + Tailwind theme binding beat hardcoded hex classes for maintainability and contrast audits.
2. How the typed `apiFetch` wrapper prevents leaking opaque exceptions and handles `correlationId` + `Retry-After` uniformly.
3. Why Vite dev proxy aligns with `SameSite=Strict` refresh cookie architecture (`TG-008`).
4. At least 4 concrete Vietnamese React/TypeScript/accessibility interview Q&As.

## 18. Definition of Done
`TG-013` transitions to delegated **`ACCEPTED`** (`13/58`, Phase 2 `3/7`) ONLY when `TG-012` is accepted (`12/58`), `frontend/` builds & passes all Vitest tests + live browser QA cleanly, and Antigravity records **`REVIEW_PASS`** in `docs/coordination/tasks/TG-013/REVIEW-REPORT.md`.

## 19. Authorization (`Full Autonomous Development — Final Acceptance Only`)
Pre-authored under Product Owner **Bùi Võ Duy Vũ**'s **`Full Autonomous Development — Final Acceptance Only`** authorization (`2026-11-30 08:41 AM`) at `USD 0` incremental cost. Execution activates automatically immediately after `TG-012 REVIEW_PASS`.

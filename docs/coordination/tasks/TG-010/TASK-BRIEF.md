# TASK-BRIEF — TG-010: UI/UX Design System, Approved Premium Redesign & Specification

## 1. Task ID
`TG-010` — UI/UX with Figma (Phase 1, Milestone `M1.2 Technical Design`)

## 2. Brief Version
`v1.4.0` (2026-11-30 — Reconciled cleanly with Product Owner's `v0.2.0` Premium Redesign approval, `TG-009 v0.1.0 REVIEW_PASS`, and `Full Autonomous Development — Final Acceptance Only`)

> **Standing Authorization & Exact Sequence (`2026-11-30`):**
> 1. **Close `TG-009 v0.1.0` (`9/58`, Phase 1 `9/10`):** Antigravity issued **`REVIEW_PASS`** in `docs/coordination/tasks/TG-009/REVIEW-REPORT.md` for `docs/architecture/ADRS.md` (`v0.1.0`, SHA-256 `55cc85b87c59225d51482117858a6f14787975b98e1a03d4d308c0db12ceade6`). Codex must first verify that exact SHA-256 and close `TG-009` as delegated **`ACCEPTED`** (`9/58`, Phase 1 `9/10`) across `ACCEPTANCE-LOG.md`, `TASK-BOARD.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md` (summary line only).
> 2. **Execute `TG-010` Specification (`docs/design/UI-UX-SPEC.md` `v0.1.0`):** Product Owner **Bùi Võ Duy Vũ** explicitly approved the complete `v0.2.0` Premium AI SaaS Figma Redesign (`https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH`) on `2026-11-30 08:41 AM` and upgraded operating mode to **`Full Autonomous Development — Final Acceptance Only`**. Codex must now produce the authoritative English UI/UX & Frontend Handoff Specification at `docs/design/UI-UX-SPEC.md`, run reproducible static verification, write `docs/coordination/tasks/TG-010/IMPLEMENTATION-REPORT.md`, synchronize tracking & knowledge docs (also resolving non-blocking polish note `TG9-L-001` from `TG-009/REVIEW-REPORT.md`), and submit `TG-010` as **`READY_FOR_REVIEW`** for Antigravity independent review (`10/58` closure happens only after `TG-010` receives `REVIEW_PASS`).

## 3. Objective
Deliver the authoritative engineering-ready UI/UX Design Specification (`docs/design/UI-UX-SPEC.md`) documenting the Product Owner-approved **`v0.2.0` Premium AI SaaS Design System & 26-Screen Visual Baseline** (`https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH`), its preserved Figma history (`v0.1.0` interactive prototype `RMrqEZwZS8AsDKdMjdf84I` and `v0.2.0 Step 1` snapshot `p3rcRGhKjJQb7avBsMC2eh`), exact Tailwind CSS / `shadcn/ui` custom properties (`--tg-*`), typography, interactive component states (`Hover`, `Focus`, `Active`, `Disabled`, `Loading`, `Error`), complete 26-screen-to-API/FR traceability, accessibility rules (`WCAG 2.1 AA`), and strict domain/privacy UI invariants for Phase 2–5 React implementation (`TG-013`, `TG-017`–`TG-036`).

## 4. Business Context
TalentGraph AI is a flagship Software Engineer portfolio project. The Product Owner directed an upgrade from the functional `v0.1.0` wireframe baseline to the **`v0.2.0` Premium AI SaaS** identity (Midnight Navy `#10162F` sidebar, Electric Violet `#7C3AED` / Bright Indigo `#6366F1` / Cyan `#22D3EE` controlled AI accents, Emerald Teal `#10B981` positive indicators, light `#F5F7FC` canvas with spacious white cards) while preserving 100% of accepted `TG-001`–`TG-009` privacy, provenance (`D1`/`D2`), non-fabrication (`SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN`), and `USD 10.000000` budget rules. Codifying this approved design in `docs/design/UI-UX-SPEC.md` gives `TG-013` and Phases 3–5 an unambiguous, zero-drift single source of truth.

## 5. Prerequisites
All upstream Phase 1 specifications (`TG-001`–`TG-009`) are accepted (with `TG-009 v0.1.0` closing to `9/58` as Step 1 of this run):
- `TG-001` (`v0.3.0`, historical `v0.2.0`), `TG-002` (`v0.2.0`), `TG-003` (`v0.1.1`), `TG-004` (`v0.1.0`)
- `TG-005` (`v0.2.0`, SHA-256 `915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378`)
- `TG-006` (`v0.2.0`, SHA-256 `d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc`)
- `TG-007` (`v0.2.0`, SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`)
- `TG-008` (`v0.2.0`, SHA-256 `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`)
- `TG-009` (`v0.1.0`, SHA-256 `55cc85b87c59225d51482117858a6f14787975b98e1a03d4d308c0db12ceade6`, Round 1 `REVIEW_PASS`)
- Product Owner **`v0.2.0` Figma Design Approval** recorded `2026-11-30 08:41 AM` in `ACCEPTANCE-LOG.md` (`DESIGN_APPROVED`, separate from technical task closure).

## 6. Scope
### A. Verified Approved Figma Artifacts (Pre-built by Antigravity & Approved by Product Owner, `USD 0` Spend)
1. **Primary Approved Visual Baseline — `v0.2.0` Premium AI SaaS (`https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH`, 3 Starter Pages):**
   - **Page 1 (`node-id=1-2`):** Design System & Interactive Component States (`DS`: palette swatches, typography hierarchy, button/input/badge/banner/card states for `Default`, `Hover`, `Focus`, `Active`, `Disabled`, `Loading`, `Error`) + Public & Auth (`P1`–`P3`) + Candidate End-to-End (`C1`–`C7`).
   - **Page 2 (`node-id=2-2`):** Recruiter Multi-Company Pipeline (`R1`–`R5`, explicit `D1` Frozen Read-Only vs Opt-Out) + Admin Moderation & `USD 10.000000` Lifetime Budget (`A1`–`A4`).
   - **Page 3 (`node-id=3-2`):** System Edge & Error States (`S1`–`S4`: Loading Skeleton & `200 Empty`, `200 KEYWORD_FALLBACK`, `503 SEARCH_UNAVAILABLE`, `409 REVISION_CONFLICT`/`APPLICATION_HISTORY_FROZEN` & `422 INVALID_VALUE`) + Mobile Responsive Views (`M1`–`M3`, `390×844`).
2. **Preserved Historical Snapshots (Zero Data Loss):**
   - **`v0.1.0` Interactive Prototype Baseline (`https://www.figma.com/design/RMrqEZwZS8AsDKdMjdf84I`):** 3 Starter Pages (`0:1`, `2:4`, `2:5`), 26 frames (`P1`–`P3`, `C1`–`C7`, `R1`–`R5`, `A1`–`A4`, `S1`–`S4`, `M1`–`M3`), 62 Figma variables, 6 component families, 6 named prototype flows (`4:12`, `5:97`, `7:301`, `9:434`, `10:12`, `10:93`), 207 wired click transitions (preserved as interaction-topology reference and v0.1.0 archive).
   - **`v0.2.0 Step 1` Candidate Dashboard Direction Snapshot (`https://www.figma.com/design/p3rcRGhKjJQb7avBsMC2eh?node-id=1-2`):** Initial PO-approved Premium Redesign direction checkpoint prior to full 26-screen rollout.
3. **Non-Production Visual QA Prototype (Scratch Artifact Outside Repo):**
   - Antigravity verified `DS` + all 26 `v0.2.0` screens in a non-production browser review harness (zero console errors, zero badge clipping after widening the skill-row badge column to `164px` — explicitly NOT production code and stored outside `F:\talentgraph-ai`).

### B. Exact Approved `v0.2.0` Design Tokens (Authoritative CSS Custom Properties for `UI-UX-SPEC.md` & `TG-013`)
Document every token below verbatim in `docs/design/UI-UX-SPEC.md` and map each to Tailwind CSS / `shadcn/ui` semantic slots:
- **Brand & Navigation Palette:**
  - `--tg-navy-sidebar: #10162F` (Midnight Navy — consistent left sidebar across Candidate, Recruiter, Admin)
  - `--tg-navy-deep: #080D20` (Deep Navy — dark surfaces, Evidence Inspector redacted document viewer, top-level contrast accents)
  - `--tg-violet: #7C3AED` (Electric Violet — primary brand, active nav highlight, hero keyword accent, primary CTA start)
  - `--tg-violet-dark: #6D28D9` (Hover/active primary brand state)
  - `--tg-indigo: #6366F1` (Bright Indigo — secondary brand, controlled Violet-Indigo-Cyan AI gradient mid-stop)
  - `--tg-cyan: #22D3EE` (Cyan — subtle AI graph/vector highlight accents; controlled use only, never primary text on white)
  - `--tg-lavender: #EDE9FE` / `--tg-lavender-border: #DDD6FE` (Soft Lavender — selected states, secondary chips, subtle AI badges)
- **Canvas, Surfaces, Borders & Text:**
  - `--tg-bg: #F5F7FC` (Main light workspace canvas)
  - `--tg-surface: #FFFFFF` (Card surface)
  - `--tg-surface-subtle: #F8FAFD` (Nested table/panel surface)
  - `--tg-text-primary: #0F172A` (Primary ink — WCAG AAA on `#FFFFFF`/`#F5F7FC`)
  - `--tg-text-secondary: #64748B` (Secondary body/label ink — WCAG AA >= 4.5:1 on `#FFFFFF`)
  - `--tg-text-muted: #94A3B8` (Placeholder/disabled decorative text only; never use for mandatory body copy)
  - `--tg-border: #E2E8F0` / `--tg-border-strong: #CBD5E1`
- **Semantic Status Palette (ALWAYS paired with icon + text label — never color alone):**
  - Success / `SUPPORTED` / Ready: `--tg-emerald: #10B981`, `--tg-emerald-soft: #ECFDF5`, `--tg-emerald-border: #A7F3D0`, `--tg-emerald-text: #047857` (dark emerald ink for WCAG AA text on soft mint)
  - Warning / `KEYWORD_FALLBACK` / `PENDING` / `409`: `--tg-warning: #F59E0B`, `--tg-warning-soft: #FFFBEB`, `--tg-warning-border: #FDE68A`, `--tg-warning-text: #B45309`
  - Error / `CONFIRMED_MISSING` / `FAILED` / `503` / `422`: `--tg-error: #EF4444`, `--tg-error-soft: #FEF2F2`, `--tg-error-border: #FECACA`, `--tg-error-text: #B91C1C`
- **Typography, Radii & Elevation:**
  - Fonts: `Plus Jakarta Sans` (Headings & KPI numerals), `Inter` (Body, controls, tables), `JetBrains Mono` (Technical metadata ONLY — `correlationId`, `USD 10.000000`, `ETag`/`revision`, `operationKey`, redaction offsets inside Admin consoles and collapsible `Technical details` drawers).
  - Radii: `--tg-r-sm: 8px`, `--tg-r-md: 12px`, `--tg-r-lg: 16px`, `--tg-r-xl: 20px`.
  - Shadows: `--tg-shadow-card: 0 2px 10px rgba(15, 23, 42, 0.035), 0 1px 2px rgba(15, 23, 42, 0.03)`, `--tg-shadow-hero: 0 14px 32px rgba(99, 102, 241, 0.22)`, `--tg-shadow-active: 0 8px 20px rgba(124, 58, 237, 0.34)`.

### C. Required Contents of `docs/design/UI-UX-SPEC.md` (`v0.1.0`, English — Owned by Codex)
1. **Design Governance, Figma Inventory & Version Lineage:**
   - Exact URLs and page/node references for `v0.2.0` Approved Baseline (`V2Qeu649wv6g7A5oOWXCvH`, pages `1-2`, `2-2`, `3-2`), `v0.1.0` Interactive Prototype Archive (`RMrqEZwZS8AsDKdMjdf84I`, pages `0:1`, `2:4`, `2:5` + 6 flow anchors), and `v0.2.0 Step 1` snapshot (`p3rcRGhKjJQb7avBsMC2eh?node-id=1-2`).
   - Product Owner `2026-11-30` approval record and Starter 3-page rationale (`USD 0` spend).
2. **Design System Specification & Tailwind/`shadcn/ui` Handoff (`TG-013` Contract):**
   - Complete CSS variable table (`--tg-*`), typography scale (`Display`, `H1`–`H3`, `Body`, `Caption`, `Mono`), spacing/grid/breakpoint rules (`Desktop >= 1280px` 1440 baseline, `Tablet 768–1279px`, `Mobile 390×844` drawer/bottom navigation), controlled AI gradient policy, and subtle vector node-graph identity (no irrelevant stock imagery).
   - Component & Interactive State Matrix covering `Default`, `Hover`, `Focus` (visible `2px` focus ring), `Active`, `Disabled`, `Loading` (skeletons + `aria-busy`), and `Error` across buttons, inputs, sidebar nav items, badges, provenance chips, alert banners, cards, tables, and drawers.
   - Layout & Information-Hierarchy Rules from Product Owner feedback:
     - Emphasize **AI Matching**, **Resume Analysis** (4-step pipeline + dark redacted Evidence Inspector), and **Skill Gap Analysis** (`SUPPORTED` / `CONFIRMED_MISSING` / `UNKNOWN`).
     - Keep technical internals (`rowRevision`, `contentRevision`, `ETag`, `Idempotency-Key`, `operationKey`, micro-USD strings, `correlationId`) inside **Admin Governance (`A1`–`A4`)** and **collapsible `Technical details` drawers** so everyday Candidate/Recruiter/Public views remain uncluttered.
3. **Complete 26-Screen Inventory, User Flows & API/Requirement Traceability:**
   - Explicit inventory of all 26 screens across the 6 journeys:
     - Public & Auth (`P1` Public Job Directory, `P2` Public Job Detail, `P3` Sign In / Candidate Register)
     - Candidate (`C1` Dashboard & Applications, `C2` Profile & Dual Provenance `D2`, `C3` Synthetic CV Upload & Async Jobs, `C4` Extraction Evidence Inspector, `C5` Hybrid Job Search & Fallback, `C6` Explainable Fit & Skill Gaps, `C7` Deletion & Cleanup Receipt)
     - Recruiter (`R1` Multi-Company Dashboard & Switcher, `R2` Company Jobs & Dual-Revision Clearance Lifecycle, `R3` Eligible Synthetic Profile Search, `R4` Application Pipeline `D1` Frozen vs Opt-Out, `R5` Manual Shortlist Workspace)
     - Admin (`A1` Moderation Console & `ReasonCode`, `A2` Redacted Processing & Cleanup Monitor, `A3` Append-Only Redacted Audit Log, `A4` AI Usage & `USD 10.000000` Lifetime Budget — read-only)
     - System Edge States (`S1` Loading Skeleton & `200 Empty`, `S2` `200 KEYWORD_FALLBACK`, `S3` `503 SEARCH_UNAVAILABLE`, `S4` `409 REVISION_CONFLICT`/`APPLICATION_HISTORY_FROZEN` & `422 INVALID_VALUE`)
     - Mobile `390×844` (`M1` Mobile Candidate Search & Fit, `M2` Mobile Applications & Cleanup, `M3` Mobile Recruiter Pipeline)
   - Map every screen 1-to-1 to exact `TG-006` HTTP endpoints, exact `FR-01`–`FR-20` & `NFR-05`–`NFR-07`, and required edge states.
   - Explicitly document every **Strict Domain Non-Fabrication & Privacy Guardrail** enforced on the UI:
     - Skill states strictly `SUPPORTED`, `CONFIRMED_MISSING`, or `UNKNOWN` (never fabricated `Expert`/`Advanced`/`Basic` levels; unknown never coerced to zero).
     - Application stages strictly `SUBMITTED`, `IN_REVIEW`, `OFFERED`, `REJECTED` (no invented `Interview` stage; manual recruiter transition only; advisory AI fit never mutates stage).
     - Zero deferred `FR-21`–`FR-23` features (no notification bell/inbox, no CV version history, no candidate comparison analytics, no admin taxonomy editor).
     - `A2` zero raw CV download button for any role including admin; `D1` frozen read-only application history on revoked profiles vs opt-out; `D2` explicit `ACCEPT_FROM_CV` vs `KEEP_INDEPENDENTLY` vs `MANUAL` actions; `P2` fail-fast `SCAN_ONLY_UNSUPPORTED` message; zero UI budget mutation controls on `A4`; synthetic-data banner & `422 INVALID_VALUE` handling for unverified opt-in; zero real personal data/emails.
4. **WCAG 2.1 AA Accessibility & Frontend QA Checklist:**
   - Contrast verification guidelines (explicitly noting light semantic inks `#047857`, `#B45309`, `#B91C1C` on tinted badges rather than pale foregrounds), keyboard navigation, skip links, focus management on drawers/modals, `aria-live="polite"` / `role="alert"` for async statuses & errors, no badge clipping (`min-width`/`white-space` safe layout), and explicit `NOT_VERIFIED` label for runtime React/Playwright/axe-core checks until `TG-013`, `TG-017`–`TG-036`, and `TG-049`.

## 7. Out of Scope
- Writing React/TypeScript/Vite/Tailwind source code (`TG-013`, `TG-017`–`TG-036`) or initializing `.git` (`TG-011`).
- Modifying accepted `TG-001`–`TG-009` baseline specifications.
- Designing deferred `FR-21`–`FR-23` features or upgrading Figma plan (`USD 0`).

## 8. Technical Requirements
1. Every screen route, HTTP status, error code, enum, lock/revision behavior, and privacy rule must match `TG-005`–`TG-009` verbatim.
2. Zero real personal emails, real CVs, secrets, or unapproved third-party assets.
3. Clearly separate **verified static/visual Figma design facts** from **`NOT_VERIFIED` runtime browser/React/axe-core checks**.

## 9. Implementation Strategy
1. Verify `TG-009 v0.1.0` SHA-256 (`55cc85b87c59225d51482117858a6f14787975b98e1a03d4d308c0db12ceade6`) against `docs/coordination/tasks/TG-009/REVIEW-REPORT.md` (`REVIEW_PASS`) and close `TG-009` as delegated `ACCEPTED` (`9/58`, Phase 1 `9/10`) across `ACCEPTANCE-LOG.md`, `TASK-BOARD.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md` summary line.
2. Author `docs/design/UI-UX-SPEC.md` (`TG-010 v0.1.0`, `IN_REVIEW`, English) covering all sections in Scope §6.B–C.
3. Run a reproducible Python static verification script verifying:
   - All 5 upstream technical baseline SHA-256 digests (`TG-005`–`TG-009`) unchanged,
   - All local Markdown links and anchors across the repository,
   - Exact presence of all 3 Figma file IDs (`V2Qeu649wv6g7A5oOWXCvH`, `RMrqEZwZS8AsDKdMjdf84I`, `p3rcRGhKjJQb7avBsMC2eh`), all 26 screen IDs (`P1`–`P3`, `C1`–`C7`, `R1`–`R5`, `A1`–`A4`, `S1`–`S4`, `M1`–`M3`), all core `--tg-*` tokens, all 6 interactive states (`Hover`, `Focus`, `Active`, `Disabled`, `Loading`, `Error`), all `FR-01`–`FR-20` + `NFR-05`–`NFR-07`, explicit deferred `FR-21`–`FR-23` exclusion, and `TG-006` route consistency,
   - Distinct accepted task count in `ACCEPTANCE-LOG.md` equals `9/58` (`TG-001`–`TG-009`; `TG-010` `DESIGN_APPROVED` + `IN_REVIEW`, not yet `ACCEPTED`),
   - Zero leaked secrets/emails and `.git` still absent (`TG-011`).
4. Also apply optional hygiene polish `TG9-L-001` (`docs/KNOWLEDGE-BASE.md` line 37 heading and `docs/PROJECT-CONTEXT.md` host-tool note that Docker is not currently installed on PATH while `C:\Program Files\PostgreSQL` exists).
5. Write `docs/coordination/tasks/TG-010/IMPLEMENTATION-REPORT.md` (with exact command, stdout, SHA-256 of `docs/design/UI-UX-SPEC.md`, and `NOT_VERIFIED` runtime boundaries), synchronize `WORKFLOW-STATUS.md` (`READY_FOR_REVIEW`), `TASK-BOARD.md` (`TG-010 IN_REVIEW`), `ACCEPTANCE-LOG.md` (`TG-010 v0.1.0 IN_REVIEW`), `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md` (`USD 0`), `KNOWLEDGE-BASE.md`, and `INTERVIEW-HANDBOOK.md` (`>= 4` Vietnamese UI/UX & frontend architecture Q&As with English technical terms).

## 10. Expected Deliverables
1. Closure of `TG-009 v0.1.0` to delegated `ACCEPTED` (`9/58`, Phase 1 `9/10`).
2. `docs/design/UI-UX-SPEC.md` (`TG-010 v0.1.0`, `IN_REVIEW`, English).
3. `docs/coordination/tasks/TG-010/IMPLEMENTATION-REPORT.md` with reproducible static verification script, exact stdout, SHA-256, and `NOT_VERIFIED` runtime boundaries.
4. Synchronized tracking & knowledge documents (`WORKFLOW-STATUS.md`, `TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md`, `KNOWLEDGE-BASE.md`, `INTERVIEW-HANDBOOK.md`, `PRODUCT-ROADMAP.md` summary line).

## 11. File Ownership
- **Antigravity:** Owns writing ONLY `docs/coordination/tasks/TG-010/TASK-BRIEF.md` and `docs/coordination/tasks/TG-010/REVIEW-REPORT.md` (plus prior Figma MCP design creation).
- **Codex:** Owns writing `docs/design/UI-UX-SPEC.md`, `docs/coordination/tasks/TG-010/IMPLEMENTATION-REPORT.md`, `docs/coordination/WORKFLOW-STATUS.md`, `docs/TASK-BOARD.md`, `docs/CHANGE-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/BUDGET-TRACKER.md`, `docs/KNOWLEDGE-BASE.md`, `docs/INTERVIEW-HANDBOOK.md`, `docs/product/ACCEPTANCE-LOG.md`, and `docs/product/PRODUCT-ROADMAP.md` (progress summary line only).
- **Prohibited Changes:** Must NOT modify accepted `TG-001`–`TG-009` baseline specifications, prior `tasks/TG-005..TG-009/*` files, or create `.git`/source code.

## 12. Acceptance Criteria
1. **Approved Visual & Token Fidelity:** Accurately documents `V2Qeu649wv6g7A5oOWXCvH` (`v0.2.0` Approved), preserved snapshots (`RMrqEZwZS8AsDKdMjdf84I`, `p3rcRGhKjJQb7avBsMC2eh`), every `--tg-*` CSS variable, typography rule, controlled AI gradient rule, and all 6 interactive component states.
2. **Complete 26-Screen & API Traceability:** Maps every screen (`P1`–`P3`, `C1`–`C7`, `R1`–`R5`, `A1`–`A4`, `S1`–`S4`, `M1`–`M3`) cleanly to exact `TG-006` routes, `FR-01`–`FR-20`, `NFR-05`–`NFR-07`, and explicit edge states with zero contradictions.
3. **Strict Domain & Privacy Enforcement:** Explicitly prohibits fabricated proficiency levels, invented hiring stages, deferred `FR-21`–`FR-23` UI surfaces, raw CV downloads (`A2`), UI budget mutations (`FR-19`), and uncluttered technical metadata placement.
4. **WCAG 2.1 AA & Honest Runtime Labeling:** Clear accessibility handoff checklist and explicit `NOT_VERIFIED` marking for React/Playwright/axe runtime checks.
5. **Clean Verification & Zero Spend:** Reproducible Python static checks pass, `TG-009` closed accurately at `9/58`, `TG-010` at `READY_FOR_REVIEW`, `USD 0` incremental spend, zero leaked secrets, `.git` absent.

## 13. Testing Requirements
- **Static Verification (Required now via reproducible Python script):** Verify upstream `TG-005`–`TG-009` SHA-256 digests (`5/5`), all local links/anchors, Figma URLs/IDs, 26/26 screen IDs, `--tg-*` tokens, 6 interactive states, `20/20` MVP FR + `NFR-05`–`NFR-07` coverage, `TG-006` route alignment, `9/58` distinct accepted tasks, credential scan, and `.git` absence.
- **Runtime UI Verification (`NOT_VERIFIED`):** Deferred to `TG-013`, `TG-017`–`TG-036`, and `TG-049`.

## 14. Security Considerations
- Zero real personal emails, credentials, or real CVs anywhere in `UI-UX-SPEC.md` or tracking docs.
- UI spec explicitly reflects `TG-008 v0.2.0` controls (`A1` non-disclosure UX, `A2` zero raw CV download, `422 INVALID_VALUE` unverified opt-in banner, read-only admin budget view, sanitized `503` error display with `correlationId` only, and synthetic-data disclaimer).

## 15. Budget Constraints
- **Hard Total Project Cap:** `USD 10.00` lifetime across all 58 tasks.
- **Approved & Actual Spend for `TG-010`:** `USD 0.00`.

## 16. Risks and Trade-offs
1. **Starter 3-Page Figma Constraint:** Grouping screens logically onto 3 pages (`V2Qeu649wv6g7A5oOWXCvH` pages `1-2`/`2-2`/`3-2`) kept design spend strictly at `USD 0` while preserving `v0.1.0` (`RMrqEZwZS8AsDKdMjdf84I`) as a 207-link interaction reference.
2. **Keeping Technical Data Accessible Without Clutter:** Placing `revision`/`ETag`/`operationKey`/`micro-USD` in Admin screens (`A1`–`A4`) and collapsible `Technical details` drawers satisfies both Product Owner's premium SaaS aesthetics and backend contract transparency.

## 17. Knowledge Transfer Requirements
In `TG-010/IMPLEMENTATION-REPORT.md` and `docs/INTERVIEW-HANDBOOK.md` (Vietnamese with English technical terms), explain:
1. How semantic CSS custom properties (`--tg-*`) bridge Figma variables to Tailwind CSS / `shadcn/ui` without hardcoding hex colors across components.
2. Why UI explicitly models `SUPPORTED` / `CONFIRMED_MISSING` / `UNKNOWN`, `200 KEYWORD_FALLBACK` vs `503 SEARCH_UNAVAILABLE`, `D1` frozen history, and `D2` dual provenance.
3. At least 4 concrete Vietnamese frontend/UX interview Q&As with English technical terms, marking runtime accessibility/responsive checks as `NOT_VERIFIED`.

## 18. Definition of Done
`TG-010` transitions to delegated **`ACCEPTED`** (`10/58`, Phase 1 `10/10` complete) ONLY when:
1. `TG-009 v0.1.0` is closed as delegated `ACCEPTED` (`9/58`).
2. Product Owner's explicit `2026-11-30` approval of `v0.2.0` Figma design (`V2Qeu649wv6g7A5oOWXCvH`) is documented in `UI-UX-SPEC.md` and preserved in `ACCEPTANCE-LOG.md`.
3. Codex submits `docs/design/UI-UX-SPEC.md`, `TG-010/IMPLEMENTATION-REPORT.md`, and synchronized tracking/knowledge docs, and Antigravity records **`REVIEW_PASS`** in `docs/coordination/tasks/TG-010/REVIEW-REPORT.md`.

## 19. Authorization (`Full Autonomous Development — Final Acceptance Only`)
Authorized under Product Owner **Bùi Võ Duy Vũ**'s **`Full Autonomous Development — Final Acceptance Only`** authorization (`2026-11-30 08:41 AM`) and explicit approval of `v0.2.0` Premium Redesign (`V2Qeu649wv6g7A5oOWXCvH`) at `USD 0` incremental cost. After `TG-010` achieves `REVIEW_PASS`, autonomous execution proceeds directly into **Phase 2 (`TG-011`–`TG-017`)** with mandatory internal demos and independent QA reviews, stopping for the Product Owner only at **`TG-058`** or an explicit Exception Gate.

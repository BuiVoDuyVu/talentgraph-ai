# Task Brief — TG-036: Job Recommendation, Skill Gap & Discovery UI (`C5`/`C6`/`R3`) + Live MVP Demo #4

- **Task ID:** `TG-036` (`M5.2 Matching` `3/3 COMPLETE`, **Phase 5 `7/7 COMPLETE` — MVP Gate**, overall `36/58` upon acceptance)
- **Version:** `v1.0.0` (`2026-12-17`)
- **Branch / Parent:** `feature/TG-036-job-recommendation-ui-demo-4` from `TG-035 v0.1.0 ACCEPTED` commit `429174158d0d988dc3cba1e490fa08c0a45e76dc`
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation during Codex weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget Guardrail:** Incremental spend `USD 0.00`; cumulative spend `USD 0.00 / USD 20.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`).

---

## 1. Objective & Frozen Specification Traceability

Complete the **Phase 5 MVP Gate** by delivering the accessible, responsive Figma `v0.2.0` React/TypeScript frontend interfaces for **`C5` Hybrid Job Search**, **`C6` Explainable AI Matching & Skill Gap Analysis**, and **`R3` Recruiter Eligible Profile Search** (including system states `S1`/`S2`/`S3` and mobile layout `M1`), followed by **Live MVP Intermediate Technical Demo #4** executed end-to-end on a disposable Docker Compose stack (`tg036demo`) verified by a real browser (`BROWSER_HOST_FACTS`, Desktop `1440×960` and Mobile `390×844`, clean teardown).

- **Frozen Specifications:**
  - [UI-UX-SPEC.md](../../../design/UI-UX-SPEC.md) L75, L106–L107 (`C5`, `C6`), L111 (`R3`), L118–L122 (`S1`–`S3`, `M1`), L128–L143 (domain/privacy rules & WCAG 2.1 AA checklist).
  - [API-CONTRACT.md](../../../api/API-CONTRACT.md) L110–L114 & L164–L166 (`Search<T>`, `Recommendation`, `Explanation`, `Component`, `Gap`, `Projection`).
  - [PRODUCT-ROADMAP.md](../../../product/PRODUCT-ROADMAP.md) L137 (Demo #4: *"Demonstrate integrated MVP search, fallback, recommendations and skill gaps with synthetic fixtures"*).

---

## 2. Scope & Invariants

### Allowed Modifications (`frontend/` + `docs/coordination/tasks/TG-036/`)
1. **`frontend/src/lib/api/types.ts`**: Add exact TypeScript types (`SearchMode`, `SearchResponse<T>`, `MatchComponentStatus`, `MatchComponent`, `RecommendationView`, `SkillGapStatus`, `SkillGapView`, `MatchExplanationView`).
2. **`frontend/src/components/ui/StatusBadge.tsx`**: Add WCAG AA contrast-tested status badges for `HYBRID`, `SEMANTIC_ONLY`, `KEYWORD_ONLY`, `AVAILABLE`, `UNAVAILABLE` (preserving all existing badges untouched).
3. **`frontend/src/features/discovery/CandidateRecommendationsPanel.tsx` (`C6`)**:
   - Leads the Candidate workspace with advisory AI Matching (`GET /api/v1/recommendations/jobs`) under a dark `bg-navy-deep` advisory header explicitly noting uncalibrated hypothesis weights (`45/30/20/5`), non-probabilistic advisory status, and zero effect on hiring stages.
   - Displays unit-interval fit scores (`AVAILABLE`) or explicit `Unknown` / `Unavailable` labels (NEVER rendering `null` as `0`), cursor pagination (`First page` / `Next page`), `S1` loading/empty state, and `S3` `503 SEARCH_UNAVAILABLE` retry state without fake zero results.
   - Interactive **`Inspect fit & skill gaps`** panel (`GET /api/v1/recommendations/jobs/{jobId}/explanation`) supporting `Escape` close & trigger focus restoration, rendering all 4 components (`Skill 45%`, `Semantic 30%`, `Experience 20%`, `Other 5%`) with evidence lists and `SUPPORTED` / `CONFIRMED_MISSING` (grounded non-fabricated `learningDirection`) / `UNKNOWN` skill gaps (`learningDirection` omitted/never invented when `null`).
4. **`frontend/src/features/discovery/CandidateJobSearchPanel.tsx` (`C5`)**:
   - Authenticated job search (`GET /api/v1/search/jobs`) with mode selector (`HYBRID` default, `SEMANTIC_ONLY`, `KEYWORD_ONLY`), `query`, `experienceBand`, `employmentType`, `location`, and optional comma-separated canonical skill UUIDs.
   - Preserves filters across cursor navigation (`First page` / `Next page`), displays server `retrievalMode` + `scoringVersion` + `modelVersion`, renders `S2` `KEYWORD_FALLBACK` warning banner preceding results, renders `S3` `503 SEARCH_UNAVAILABLE` error + retry without fake empty state, supports `Save job` / `Remove saved` (`PUT`/`DELETE /saved-jobs/{jobId}`), links to `/jobs/:jobId`, and invokes `C6` fit inspection directly.
5. **`frontend/src/features/discovery/RecruiterProfileSearchPanel.tsx` (`R3`)**:
   - Company-scoped eligible synthetic profile search (`GET /api/v1/companies/{companyId}/search/profiles`) supporting `query`, `mode` (`HYBRID`/`SEMANTIC_ONLY`/`KEYWORD_ONLY`), `experienceBand`, `location`, and optional canonical skill UUIDs (omitting job-only `employmentType`).
   - Resets all state & bumps sequence guards on company switch to prevent cross-company leaks; supports `S1`/`S2`/`S3` states, cursor pagination, live **`Inspect projection`** (`GET /companies/{companyId}/profiles/{profileId}`, purging stale detail on `404` opt-out), and manual **`Add to shortlist`** (`PUT /companies/{companyId}/shortlist/{profileId}`, refreshing `RecruiterShortlistPanel`).
6. **Workspace wiring**: Mount `C6` and `C5` in `CandidateProfileWorkspace.tsx` (with `#cand-recommendations` and `#cand-search` jump links, refreshing `C6` on profile revision changes) and `R3` in `RecruiterWorkspace.tsx` (with `#rec-profile-search` jump link and shortlist refresh token in `RecruiterShortlistPanel.tsx`). Add non-weakening `/api/v1/recommendations/jobs` mock stubs to existing Candidate workspace Vitest suites where strict fetch mocks throw on unknown URLs.
7. **Comprehensive Vitest Suite (`frontend/src/features/discovery/DiscoveryUi.test.tsx`)**: Cover `C6` recommendations + 4-component breakdown + `SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN` gaps + `null` preservation + `Escape` focus return + `503` retry; `C5` `HYBRID` / `SEMANTIC_ONLY` / `KEYWORD_ONLY` + `S2` `KEYWORD_FALLBACK` banner + `S3` `503` retry (never fake empty) + filter-preserving pagination + `Save`/`Unsave` + `Inspect fit` bridge; `R3` profile search + `S2`/`S3` + company-switch stale-response fencing + live `404` opt-out eviction + manual shortlist integration.
8. **Live MVP Intermediate Technical Demo #4 (`docs/coordination/tasks/TG-036/DEMO-4-EVIDENCE.md`)**: Run disposable Docker Compose (`tg036demo`, `mock` AI, `USD 0.00 / USD 20.00`, `AUTH_COOKIE_MODE=local-http`) with real browser verification (`BROWSER_HOST_FACTS`, Desktop `1440×960` and Mobile `390×844`, `0` console/page/`>= 500` errors, `0` horizontal overflow, clean teardown with `0` leftover containers/volumes/networks).

### Strictly Out of Scope / Immutable Baselines (`0` Changes)
- **`backend/` (100% untouched)**, Flyway **`V1`–`V8`**, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`, 6 frozen Phase 1 documents, and 4 Phase 1 archive files.
- Zero `localStorage`/`sessionStorage`/`document.cookie` token persistence, zero `dangerouslySetInnerHTML`, zero raw CV links, zero FR-21..23 deferred UI elements.
- No remote push, no merge to `main`, no paid AI dispatch (`USD 0.00`).

---

## 3. Acceptance Criteria

1. `C6` leads Candidate workspace with advisory AI Matching (`45/30/20/5` non-probabilistic notice), full 4-component explanation, distinct `SUPPORTED` / `CONFIRMED_MISSING` (grounded `learningDirection`) / `UNKNOWN` (`null` preserved, never `0`), and `Escape`/focus accessibility.
2. `C5` executes `HYBRID` / `SEMANTIC_ONLY` / `KEYWORD_ONLY` job search with visible `retrievalMode`, `S2` `KEYWORD_FALLBACK` banner before results, `S3` `503` retry (never fake `0` results), filter-preserving pagination, save/unsave toggle, and `Inspect fit` integration.
3. `R3` executes company-scoped eligible synthetic profile search with `S1`/`S2`/`S3` states, company-switch fencing, live `404` opt-out cache eviction, and manual shortlist refresh.
4. All automated gates pass (`npm format:check`/`lint`/`typecheck`/Vitest/`build`, Maven unit & live PostgreSQL 18/`pgvector` IT, `TG-036/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, Compose config, Trivy `0` HIGH/CRITICAL, Gitleaks `0` leaks, `0` CI warnings, NFR-08 PASS).
5. Isolated read-only `research` subagent issues **`REVIEW_PASS`** (`0` open findings, **`8/8` `SEC-STD-001` PASS**) AND **Live MVP Demo #4** passes Desktop `1440×960` + Mobile `390×844` host-verified browser QA with clean teardown (`0` leftovers, `USD 0.00`).

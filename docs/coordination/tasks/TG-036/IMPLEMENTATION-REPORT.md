# TG-036 v0.2.1 implementation report

- **Submission:** `feature/TG-036-job-recommendation-ui-demo-4` at parent `429174158d0d988dc3cba1e490fa08c0a45e76dc`. [Task brief v1.0.0](TASK-BRIEF.md) · [Independent review](REVIEW-REPORT.md) · [Demo #4 evidence](DEMO-4-EVIDENCE.md) · [Interview notes](INTERVIEW-NOTES.md)
- **Authority & Operating Mode:** Implemented under standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), PO standing **Option 2** temporary delegation while Codex is on weekly quota cooldown (no paid API key switch), and [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md).
- **Budget and progress:** Incremental and cumulative spend are `USD 0.00` under the `USD 20.00` lifetime cap (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`). **Delegated technical acceptance recorded (`ACCEPTED`):** `36/58` overall, **Phase 5 `7/7 COMPLETE`**, **`M5.2 Matching` `3/3 COMPLETE` (MVP Gate PASSED)** following isolated Round 3 `REVIEW_PASS` (`abc5bec2`, `8/8` `SEC-STD-001` PASS) and verified Live MVP Demo #4.

## Implementation

| Area | Design and behavior |
| --- | --- |
| Typed Discovery & Matching contracts (`types.ts`, `StatusBadge.tsx`) | Added exact frontend TypeScript interfaces matching `API-CONTRACT.md:164-166` (`SearchMode`, `SearchResponse<T>`, `MatchComponentStatus`, `MatchComponent`, `RecommendationView`, `SkillGapStatus`, `SkillGapView`, `MatchExplanationView`) and WCAG 2.1 AA contrast-tested badges (`HYBRID`, `SEMANTIC_ONLY`, `KEYWORD_ONLY`, `AVAILABLE`, `UNAVAILABLE`) preserving all existing badges unchanged. |
| `C6` Explainable AI Matching & Skill Gap Analysis (`CandidateRecommendationsPanel.tsx`) | Leads `CandidateProfileWorkspace` (`#cand-recommendations`) under a dark `.inspector-dark` `bg-navy-deep` advisory header (`10.67:1` cyan focus outline) explicitly noting uncalibrated hypothesis weights (`45/30/20/5`), non-probabilistic advisory status, and zero impact on application stages. Calls `GET /api/v1/recommendations/jobs` and `GET /api/v1/recommendations/jobs/{jobId}/explanation` on demand, resets open/in-flight explanation state cleanly on `profileRevision` changes, supports `C5 -> C6` job title + trigger focus restoration on `Escape`/Close, uses `min-w-0`/`break-all` for `390×844` and `320px` reflow safety, preserves `null` as `"Unknown (not scored as 0)"`, and shows grounded `learningDirection` only on `CONFIRMED_MISSING`. |
| `C5` Hybrid Job Search (`CandidateJobSearchPanel.tsx`) | Mounted at `#cand-search` with `HYBRID` (default) / `SEMANTIC_ONLY` / `KEYWORD_ONLY` mode selector, `query`, `experienceBand`, `employmentType`, `location`, and validated canonical skill UUID list (`<= 20`). Retains committed filters across cursor pagination, labels actual server `retrievalMode` + `scoringVersion` + `modelVersion` (`break-all`), renders `S2` `KEYWORD_FALLBACK` warning banner preceding results, renders `S3` `503` retry preserving filters without fake zero results, clears stale results without Retry on `422`, fences `toggleSaved` against `saved-jobs` hydration/unmount via `savedSeqRef`, encodes `/jobs/:jobId` links with `encodeURIComponent`, and passes `(jobId, title, trigger)` into `C6`. |
| `R3` Eligible Synthetic Profile Search (`RecruiterProfileSearchPanel.tsx`, `RecruiterShortlistPanel.tsx`, `RecruiterWorkspace.tsx`) | Mounted at `#rec-profile-search` per selected company with `HYBRID`/`SEMANTIC_ONLY`/`KEYWORD_ONLY` modes, `query`, `experienceBand`, `location`, and canonical skill UUID filters (strictly omitting job-only `employmentType`). Resets state and bumps sequence counters on company switch; clears cached `inspected` detail and fences `inspectSeqRef` on every new `executeSearch`; evicts stale entries immediately on `404` opt-out; clears stale results without Retry on `422`; triggers `R5` shortlist refresh via `lastRefreshRef`-guarded `refreshToken` (single `GET /shortlist` on company switch). |
| Unchanged boundaries & test integrity | `backend/` (`V1`–`V8`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), 6 frozen Phase 1 docs, and 4 archives are byte-identical to accepted `TG-035` (`4291741`). Zero `dangerouslySetInnerHTML`, zero `localStorage`/`sessionStorage`/`document.cookie`, zero `eval()`. Existing Candidate Vitest suites received strictly additive `/api/v1/recommendations/jobs` empty-page route stubs with `0` weakened assertions. |

## Round 1 Finding Dispositions (`v0.1.0 -> v0.2.0`)

| Finding ID | Severity | Status | Concrete Remediation |
| --- | --- | --- | --- |
| `TG36-R1-M1` | MEDIUM | Fixed | Reset `explainSeqRef`, `selectedJobId`, `selectedJobTitle`, `explainingJobId`, `explanation`, and `explainError` on `profileRevision` changes in `CandidateRecommendationsPanel.tsx` before reloading matches; added regression test in `DiscoveryUi.test.tsx`. |
| `TG36-R1-M2` | MEDIUM | Fixed | Added `.inspector-dark` + `text-surface` to `C6`'s dark `bg-navy-deep` header (`10.67:1` cyan focus outline) and forwarded `(jobId, jobTitle, triggerButton)` from `C5` through `CandidateProfileWorkspace` into `C6` so job title displays and `Escape`/Close restores focus to `C5` trigger; verified in `DiscoveryUi.test.tsx`. |
| `TG36-R1-M3` | MEDIUM | Fixed | Added `min-w-0` across discovery grid wrappers/cards/list items, `w-full min-w-0` on form inputs/selects, and `break-all` / `break-words` on monospace UUIDs (`selectedJobId`, `canonicalSkillId`) and `modelVersion` chips in `C6`, `C5`, and `R3`. |
| `TG36-R1-M4` | MEDIUM | Fixed | Incremented `inspectSeqRef.current++` and cleared `inspected` + `inspectingId` at the start of `RecruiterProfileSearchPanel.executeSearch`; verified stale opt-out detail eviction in `DiscoveryUi.test.tsx`. |
| `TG36-R1-M5` | MEDIUM | Fixed | Guarded `CandidateJobSearchPanel.toggleSaved` with `const seq = ++savedSeqRef.current;` across `try`/`catch`/`finally` so stale initial `saved-jobs` hydration or post-unmount settlement cannot overwrite saved state; verified in `DiscoveryUi.test.tsx`. |
| `TG36-R1-L1` | LOW | Fixed | Guarded `RecruiterShortlistPanel`'s `refreshToken` effect with `lastRefreshRef` and reset `shortlistRefreshToken` to `0` on company switch in `RecruiterWorkspace`; verified single `GET /shortlist` on mount with `refreshToken={3}` in `DiscoveryUi.test.tsx`. |
| `TG36-R1-L2` | LOW | Fixed | Wrapped `/jobs/:jobId` `<Link>` destinations in `encodeURIComponent` (`C6` & `C5`); updated `422` error branches in `C5` & `R3` to avoid committing invalid filters, clear stale `result`/`hasPrior`, and render Retry only when `unavailable && committed`. |
| `TG36-R1-L3` | LOW | Fixed | Expanded `DiscoveryUi.test.tsx` (`74/74` Vitest) to genuinely exercise `R3` `S2` `KEYWORD_FALLBACK`, `R3` `S3` `503` Retry without fake empty state, `C5` `SEMANTIC_ONLY`/`KEYWORD_ONLY` modes, `>20` skill UUIDs, `422` non-retry, and all Round 1 remediations. |

## Round 2 Finding Disposition (`v0.2.0 -> v0.2.1`)

| Finding ID | Severity | Status | Concrete Remediation |
| --- | --- | --- | --- |
| `TG36-R2-M1` | MEDIUM | Fixed | Replaced unemitted Tailwind v3 CSS-variable opacity token `text-surface/85` on `C6`'s dark `bg-navy-deep` advisory disclaimer (`CandidateRecommendationsPanel.tsx:223`) with solid theme token `text-lavender` (`#EDE9FE` on `#080D20` = **`16.25:1`** WCAG AAA contrast). Verified `.text-lavender{color:var(--tg-lavender)}` emitted in compiled `frontend/dist/assets/index-DE3A-Uz9.css` and inside `tg036demo-frontend-1`; split `DiscoveryUi.test.tsx` Test 5 into two fast tests (`6/6`, total `75/75` Vitest) asserting `p.text-lavender` renders on the advisory header. |

## Verification (`TG-036 v0.2.1` — Automated Gate Run `2026-12-17`)

| Gate | Observed result |
| --- | --- |
| Formatter, lint, typecheck & build | `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, and `npm.cmd run build` passed (`.text-lavender{color:var(--tg-lavender)}` verified in compiled `frontend/dist/assets/index-DE3A-Uz9.css`). |
| Vitest | `npm.cmd test` passed **75/75** tests across **16/16** files (including `DiscoveryUi.test.tsx` `6/6`). |
| Maven unit & backend baseline | `mvn.cmd -o -B test` passed **506/506** (`0` failures/errors/skips, `0` CI warnings, NFR-08 PASS). `backend/` verified byte-identical to accepted `TG-035` (`116/116` live PostgreSQL 18/`pgvector` IT baseline). |
| Governance & static security | `TG-036/verify.py`, `verify_cr002.py`, dynamic CI latest verifier (`TG-036/verify.py`), `test_scheduler.py`, and `docker compose --env-file .env.docker.example config --quiet` all passed (`0` forbidden UI sinks, `0` backend mutations). |
| Security scans | Gitleaks CI-parity scan (`528` files, `4.68 MB`) found **0 leaks**. Trivy config scans of `backend/Dockerfile` and `frontend/Dockerfile` found **0 HIGH/CRITICAL** findings. |
| Live MVP Demo #4 | **EXECUTED_AND_VERIFIED** on disposable Docker Compose `tg036demo` (`http://localhost:5173`, `BROWSER_HOST_FACTS`, Desktop `1440×960` & Mobile `390×844`): verified `C6` 4/4 components (`Skill 0.50`, `Semantic 0.31` via live 1536-dim `pgvector` `mock:hash-1536:v1:1536`, `Experience 1.00`, `Other 1.00`, fit `0.57/1.00`) + all 3 skill gap states (`SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN`), `C5` `HYBRID` & `KEYWORD_ONLY` + `Save` + `Inspect fit`, `R3` `HYBRID`/`KEYWORD_ONLY` + `Inspect live` + `Add to shortlist` -> `R5`, `0` console/page/`>= 500` errors, `0px` horizontal overflow, `cost_entry = 0` (`USD 0.00`), and clean teardown (`0` leftovers). [Demo #4 evidence](DEMO-4-EVIDENCE.md) |

## Source fingerprint (`TG-036 v0.2.1`)

- **Canonical `raw_digest` SHA-256** (`utf8(path) + \0 + sha256(bytes)` across **16** sorted non-Markdown files vs `429174158d0d988dc3cba1e490fa08c0a45e76dc`):
  `8ac339eade7a31542510231b4a2096ace5dcb433fbc2c190f32f8c5d4f6d56de`
- **Included non-Markdown files (`16`):**
  1. `docs/coordination/tasks/TG-036/verify.py`
  2. `frontend/src/components/ui/StatusBadge.tsx`
  3. `frontend/src/features/dashboards/Dashboards.test.tsx`
  4. `frontend/src/features/discovery/CandidateJobSearchPanel.tsx`
  5. `frontend/src/features/discovery/CandidateRecommendationsPanel.tsx`
  6. `frontend/src/features/discovery/DiscoveryUi.test.tsx`
  7. `frontend/src/features/discovery/RecruiterProfileSearchPanel.tsx`
  8. `frontend/src/features/profiles/CandidateProfileWorkspace.tsx`
  9. `frontend/src/features/profiles/JobApplications.test.tsx`
  10. `frontend/src/features/profiles/ProfilesAndAdmin.test.tsx`
  11. `frontend/src/features/recruitment/RecruiterShortlistPanel.tsx`
  12. `frontend/src/features/recruitment/RecruiterWorkspace.tsx`
  13. `frontend/src/features/resumes/EvidenceInspector.test.tsx`
  14. `frontend/src/features/resumes/ResumesAndCleanups.test.tsx`
  15. `frontend/src/features/resumes/ScreeningUi.test.tsx`
  16. `frontend/src/lib/api/types.ts`

# TG-036 Independent SEC-STD-001 Adversarial Review Report

- **Task:** `TG-036` — Job Recommendation, Skill Gap & Discovery UI (`C5`/`C6`/`R3`) + Live MVP Demo #4 (Phase 5 MVP Gate)
- **Branch / Parent:** `feature/TG-036-job-recommendation-ui-demo-4` vs `429174158d0d988dc3cba1e490fa08c0a45e76dc` (`TG-035 v0.1.0 ACCEPTED`)
- **Independent Reviewer:** Isolated read-only `research` subagent (`abc5bec2-8845-418c-8bb1-6c49d974b148`)
- **Governance Standard:** `SEC-STD-001` (8 dimensions), WCAG 2.1 AA, [TASK-BRIEF.md](TASK-BRIEF.md), frozen [UI-UX-SPEC.md](../../../design/UI-UX-SPEC.md) & [API-CONTRACT.md](../../../api/API-CONTRACT.md), `backend/` & `V1`–`V8` immutability, `USD 0.00 / USD 20.00` mock defaults.

---

## Round 1 Audit (`TG-036 v0.1.0` — `2026-12-17`)

- **Audited Fingerprint (`16` non-Markdown files, `raw_digest` SHA-256):** `ed1e6015295e7724817a0eff1410d4a0dbef66290ed84d84870ae4b36fdf965a` — **EXACT MATCH**.
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `0` HIGH, `5` MEDIUM, `3` LOW; `4/8` `SEC-STD-001` dimensions PASS, `4/8` FAIL).

### Round 1 Findings

1. **`TG36-R1-M1` (`MEDIUM`):** `profileRevision` changes in `C6` could deadlock in-flight `inspectExplanation` (`explainingJobId` never cleared) and leave open explanations stale against pre-edit profile data.
2. **`TG36-R1-M2` (`MEDIUM`):** Dark `bg-navy-deep` header in `C6` lacked `.inspector-dark` (`2.71:1` focus outline contrast < WCAG AA `3.0:1`), and clicking `Inspect fit` from `C5` passed `null` trigger/title so `Escape`/Close dropped focus to `document.body`.
3. **`TG36-R1-M3` (`MEDIUM`):** Unbroken 36-char monospace UUIDs (`selectedJobId`, `gap.canonicalSkillId`) and `modelVersion` inside CSS Grid containers lacked `min-w-0` and `break-all`, risking horizontal overflow at `390×844` / `320px`.
4. **`TG36-R1-M4` (`MEDIUM`):** `R3` `executeSearch` did not clear cached `inspected` projection or fence `inspectSeqRef`, leaving stale opt-out detail visible across new searches.
5. **`TG36-R1-M5` (`MEDIUM`):** `C5` `toggleSaved` did not increment/check `savedSeqRef`, allowing late initial `saved-jobs?limit=100` hydration to clobber a completed save/unsave toggle or update post-unmount.
6. **`TG36-R1-L1` (`LOW`):** Switching companies after an `R3` shortlist action remounted `RecruiterShortlistPanel` with `refreshToken > 0`, issuing duplicate `GET /shortlist` requests.
7. **`TG36-R1-L2` (`LOW`):** `<Link to="/jobs/${id}">` in `C6`/`C5` omitted `encodeURIComponent`, and `422 INVALID_VALUE` retained stale results + `Retry` button for invalid filters.
8. **`TG36-R1-L3` (`LOW`):** `DiscoveryUi.test.tsx` Test 3 claimed `R3` `S2` fallback without actually exercising `R3` `S2`/`S3` or `C5` `SEMANTIC_ONLY`/`KEYWORD_ONLY`/`>20` UUIDs.

---

## Round 2 Audit (`TG-036 v0.2.0` — `2026-12-17`)

- **Audited Fingerprint (`16` non-Markdown files, `raw_digest` SHA-256):** `f3009ad5c24698258fde989ad5c47d8c3f2cdd17ed62b81885067e8754b1cd0d` — **EXACT MATCH**.
- **Round 1 Closure:** **`8/8` Round 1 findings CLOSED** (`TG36-R1-M1`..`M5`, `TG36-R1-L1`..`L3`).
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, `0` HIGH, `1` MEDIUM, `0` LOW; **`7/8` `SEC-STD-001` dimensions PASS**).
- **Single Finding (`TG36-R2-M1`, `MEDIUM`):** `CandidateRecommendationsPanel.tsx:223` used `text-surface/85` on a CSS-variable Tailwind v3 color token without `<alpha-value>` RGB channel syntax, causing Tailwind v3 to emit no rule and leaving the advisory disclaimer `<p>` on dark `#080D20` inheriting `var(--tg-text-secondary)` (`#64748B`, `4.05:1 < 4.5:1`).

---

## Round 3 Audit (`TG-036 v0.2.1` — `2026-12-17`) — **`REVIEW_PASS`**

- **Audited Fingerprint (`16` non-Markdown files, `raw_digest` SHA-256):** `8ac339eade7a31542510231b4a2096ace5dcb433fbc2c190f32f8c5d4f6d56de` — **EXACT MATCH**.
- **Verdict:** **`REVIEW_PASS`** (`0` open CRITICAL/HIGH/MEDIUM/LOW; **`9/9` cumulative findings CLOSED**; `0` regressions; **`8/8` `SEC-STD-001` dimensions PASS**).
- **`TG36-R2-M1` Closure Verified:** `CandidateRecommendationsPanel.tsx:223` uses `<p className="text-sm text-lavender">` (`#EDE9FE` on `#080D20` = **`16.25:1`** WCAG AAA contrast); `.text-lavender{color:var(--tg-lavender)}` and `.inspector-dark :focus-visible{outline-color:var(--tg-cyan)}` (`10.67:1`) confirmed emitted in compiled `frontend/dist/assets/index-DE3A-Uz9.css` with `0` unemitted slash/opacity or missing Tailwind classes across `frontend/src/features/discovery/`; `DiscoveryUi.test.tsx:530-857` asserts `p.text-lavender` (`6/6`, total `75/75` Vitest).
- **Immutable Baselines Confirmed:** `backend/` (`V1`–`V8`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), 6 frozen Phase 1 docs, and 4 archives 100% byte-identical to `429174158d0d988dc3cba1e490fa08c0a45e76dc`; `TG-036/verify.py` exited `0` (`0` credential hits, `0` forbidden UI sinks).

### Final 8-Dimension `SEC-STD-001` Scorecard (`8/8` PASS)

| # | Dimension | Status |
|---|---|---|
| 1 | AuthN / AuthZ / Data Privacy & A2 | **PASS** |
| 2 | Input / Parser / Injection & XSS Safety | **PASS** |
| 3 | LLM / Pipeline / Responsible AI Fidelity | **PASS** |
| 4 | Concurrency / Async Race & State Integrity | **PASS** |
| 5 | Budget & Fail-Closed UI States (`S1`/`S2`/`S3`) | **PASS** |
| 6 | Frontend Accessibility (WCAG 2.1 AA) & Responsive Polish (`M1`) | **PASS** |
| 7 | NFR-08 Telemetry & Secret Hygiene | **PASS** |
| 8 | Code Quality & Test Integrity | **PASS** |

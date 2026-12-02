# TalentGraph AI — UI/UX Specification V2.0 Addendum

- **Version:** `2.0.0` (`2026-12-02`)
- **Authority:** Master Project Update V2.0 (`CR-001`) + Approved Figma `v0.2.0` Design System (`https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH`)
- **Companion Baseline:** Preserves frozen Phase 1 [`UI-UX-SPEC.md`](UI-UX-SPEC.md) byte-for-byte. **Zero visual redesign, zero token replacement, zero Tailwind v3 `/opacity` hex utilities, and zero `outline-none` focus suppression.**

---

## 1. Design Continuity Principle

All V2.0 Two-Stage CV Screening and USD 100.00 Budget additions reuse existing Figma `v0.2.0` semantic tokens (`--tg-surface`, `--tg-surface-subtle`, `--tg-violet`, `--tg-emerald-*`, `--tg-warning-*`, `--tg-error-*`), `Plus Jakarta Sans` / `Inter` / `JetBrains Mono` typography, `StatusBadge`, `Button`, card elevation (`shadow-card`), dark `navy-deep` Evidence Inspector, and WCAG 2.2 AA accessibility rules (visible `:focus-visible` outlines, keyboard operability, solid contrast-tested surfaces, responsive `1440×960` desktop & `390×844` mobile layouts).

---

## 2. Candidate UI Additions (`C3`, `C4`, `C5`, `C6`)

| Screen | V2.0 Addition | UX & Responsible AI Rules | Target Task |
|---|---|---|---|
| **C3 — Resume Upload & Screening** | Add **Screening Status Badge** (`PENDING_SCREENING`, `VALID`, `INVALID_FILE`, `QUARANTINED`, `DUPLICATE`, `SUSPECTED_SPAM`, `NEEDS_REVIEW`, `PROCESSING_FAILED`) alongside `state`; display server-returned redacted `evidenceSummary`, `qualityScore` labeled explicitly as **"Document readability score (not hiring score)"**, and a clear **"Upload revised synthetic CV"** action whenever a document is `INVALID_FILE`, `NEEDS_REVIEW`, or `PROCESSING_FAILED`. | Never invent percentage progress bars; only render server state (`UI-UX-SPEC.md`). For `DUPLICATE`, explain clearly that prior valid extraction is reused with zero redundant AI spend — never frame duplicates as misconduct. | `TG-025` |
| **C4 — Evidence Inspector** | Show Stage 1 eligibility banner (`Stage 1 Quality Gate: VALID -> Stage 2 Extraction Complete`) above validated verbatim code-point excerpts and `ACCEPT_FROM_CV` / `KEEP_INDEPENDENTLY` controls. | Dark `navy-deep` surface; zero unredacted raw CV download button (`A2`). | `TG-027` |
| **C5 / C6 — Matching & Skill Gaps** | Show transparent component breakdown (canonical skill overlap, experience alignment, semantic relevance, keyword match) with distinct badges for `SUPPORTED`, `CONFIRMED_MISSING`, and `UNKNOWN`. | Explicitly state **"Assistive match indicator — not a hiring probability"**. | `TG-034`–`TG-036` |

---

## 3. Recruiter UI Additions (`R1`, `R2`, `R4`, `R5`)

| Screen | V2.0 Addition | UX & Responsible AI Rules | Target Task |
|---|---|---|---|
| **R1 / R2 — Recruiter Dashboard & Jobs** | Compact **Job Screening Summary Strip** showing counts of valid eligible applications, pending/review items, and detached/non-eligible items per authorized job (`GET /companies/{id}/jobs/{jobId}/screening-summary`). | Scoped strictly to authorized company jobs; never reveals cross-candidate duplicates or private non-eligible profiles. | `TG-025`, `TG-034` |
| **R5 — Eligible Candidate Search & Explainable Ranking** | Display Stage 2 explainable fit evidence cards with matched skills, explicit unknowns, and manual shortlist / pipeline stage controls. | Zero auto-reject or auto-shortlist actions; zero sensitive attributes shown or ranked. | `TG-034`, `TG-035` |

---

## 4. Admin UI Additions (`A2`, `A4`)

| Screen | V2.0 Addition | UX & Responsible AI Rules | Target Task |
|---|---|---|---|
| **A2 — Screening & Processing Monitor** | Extend redacted processing & cleanup monitor with **Stage 1 Screening Telemetry** (counts by `screeningStatus`, pending human review queue count, Stage 1 avoided AI calls) and a **Human Review Queue panel** (`GET /admin/screening/review-queue`, `POST /admin/screening/{id}/decision`) with required `ReasonCode` selector and audit confirmation toast. | Redacted summaries only — zero raw CV download or raw candidate PII exposure (`A2`). | `TG-025`, `TG-029` |
| **A4 — AI Usage & USD 100.00 Budget Monitor** | Display the updated **`USD 100.000000`** lifetime cap, spent + reserved exposure, remaining allowance, non-binding envelope breakdown (`25/15/10/10/5/35`), **25% / 50% / 75% / 90% / 100% alert tier badge**, average cost per screened resume, and Stage 1 avoided AI calls. | Use `JetBrains Mono` for exact micro-USD strings; clearly badge `MOCK MODE (USD 0.00)` when paid dispatch is disabled. | `TG-029` |

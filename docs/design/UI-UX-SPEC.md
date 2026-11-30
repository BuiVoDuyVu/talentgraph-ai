# TalentGraph AI frontend design specification

TG-010 v0.1.0 · IN_REVIEW · 2026-11-30 · Engineering handoff for TG-013 and TG-017–TG-036.

## Design authority and lineage

Bùi Võ Duy Vũ approved the complete Premium AI SaaS v0.2.0 redesign on 2026-11-30 at 08:41 under Full Autonomous Development — Final Acceptance Only. Antigravity authored the visual baseline and supplied the frame inventory. Codex owns this engineering specification. The [acceptance log](../product/ACCEPTANCE-LOG.md) records design approval separately from technical acceptance.

| Approved Starter page | Contents |
|---|---|
| [Design system, public and candidate](https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH?node-id=1-2) | DS, P1–P3, C1–C7 |
| [Recruiter and admin](https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH?node-id=2-2) | R1–R5, A1–A4 |
| [System states and mobile](https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH?node-id=3-2) | S1–S4, M1–M3 |

The three-page grouping kept the redesign on Starter at USD 0. Preserve the [v0.1.0 interactive archive](https://www.figma.com/design/RMrqEZwZS8AsDKdMjdf84I) for navigation topology. Its pages are `0:1`, `2:4`, `2:5`. Across 26 frames it contains 62 variables, six component families and 207 wired transitions, with flow starts at `4:12`, `5:97`, `7:301`, `9:434`, `10:12`, `10:93`. The [Step 1 candidate dashboard](https://www.figma.com/design/p3rcRGhKjJQb7avBsMC2eh?node-id=1-2) preserves the earlier redesign direction. The [current brief](../coordination/tasks/TG-010/TASK-BRIEF.md) records Antigravity’s scratch-harness visual inspection. Fresh page metadata was unavailable to Codex at the Starter quota limit.

## Semantic tokens

TG-013 should bind each Tailwind theme key and shadcn semantic slot below to the same CSS custom property via `var(...)`. Slots for status families, AI accents, radii and shadows extend the component theme. Color keys support foreground, background, border or ring utilities as appropriate. Keep the hex and dimension literals in the theme.

| CSS declaration | Tailwind key | shadcn/ui slot or component role |
|---|---|---|
| `--tg-navy-sidebar: #10162F` | `navy-sidebar` | `sidebar-background` |
| `--tg-navy-deep: #080D20` | `navy-deep` | `navy-inspector` |
| `--tg-violet: #7C3AED` | `violet` | `primary` |
| `--tg-violet-dark: #6D28D9` | `violet-dark` | `primary-hover` |
| `--tg-indigo: #6366F1` | `indigo` | `ai-mid` |
| `--tg-cyan: #22D3EE` | `cyan` | `ai-highlight` |
| `--tg-lavender: #EDE9FE` | `lavender` | `accent` |
| `--tg-lavender-border: #DDD6FE` | `lavender-border` | `accent-border` |
| `--tg-bg: #F5F7FC` | `bg` | `background` |
| `--tg-surface: #FFFFFF` | `surface` | `card` |
| `--tg-surface-subtle: #F8FAFD` | `surface-subtle` | `muted` |
| `--tg-text-primary: #0F172A` | `text-primary` | `foreground` |
| `--tg-text-secondary: #64748B` | `text-secondary` | `secondary-foreground` |
| `--tg-text-muted: #94A3B8` | `text-muted` | `decorative-foreground` |
| `--tg-border: #E2E8F0` | `border` | `border` |
| `--tg-border-strong: #CBD5E1` | `border-strong` | `input` |
| `--tg-emerald: #10B981` | `emerald` | `success` |
| `--tg-emerald-soft: #ECFDF5` | `emerald-soft` | `success-background` |
| `--tg-emerald-border: #A7F3D0` | `emerald-border` | `success-border` |
| `--tg-emerald-text: #047857` | `emerald-text` | `success-foreground` |
| `--tg-warning: #F59E0B` | `warning` | `warning` |
| `--tg-warning-soft: #FFFBEB` | `warning-soft` | `warning-background` |
| `--tg-warning-border: #FDE68A` | `warning-border` | `warning-border` |
| `--tg-warning-text: #B45309` | `warning-text` | `warning-foreground` |
| `--tg-error: #EF4444` | `error` | `destructive` |
| `--tg-error-soft: #FEF2F2` | `error-soft` | `destructive-background` |
| `--tg-error-border: #FECACA` | `error-border` | `destructive-border` |
| `--tg-error-text: #B91C1C` | `error-text` | `destructive-foreground` |
| `--tg-r-sm: 8px` | `r-sm` | `radius-sm` |
| `--tg-r-md: 12px` | `r-md` | `radius-md` |
| `--tg-r-lg: 16px` | `r-lg` | `radius-lg` |
| `--tg-r-xl: 20px` | `r-xl` | `radius-xl` |
| `--tg-shadow-card: 0 2px 10px rgba(15, 23, 42, 0.035), 0 1px 2px rgba(15, 23, 42, 0.03)` | `shadow-card` | `elevation-card` |
| `--tg-shadow-hero: 0 14px 32px rgba(99, 102, 241, 0.22)` | `shadow-hero` | `elevation-hero` |
| `--tg-shadow-active: 0 8px 20px rgba(124, 58, 237, 0.34)` | `shadow-active` | `elevation-active` |

## Typography and layout

Use Plus Jakarta Sans for headings and KPI numerals, Inter for body, labels, tables and controls, and JetBrains Mono for technical identifiers and exact currency. The following engineering defaults give TG-013 a measurable starting point. Values are size/line-height in CSS pixels.

| Role | Desktop | Mobile | Weight |
|---|---|---|---|
| Display / hero KPI | 48/56 | 32/40 | 700 |
| H1 / page title | 36/44 | 28/36 | 700 |
| H2 / section | 24/32 | 22/30 | 700 |
| H3 / card | 18/26 | 18/26 | 600 |
| Body / input | 16/24 | 16/24 | 400–500 |
| Caption / status | 14/20 | 14/20 | 500 |
| Mono / metadata | 13/20 | 13/20 | 400 |

At desktop widths ≥1280px, use the 1440px baseline, navy sidebar and a 12-column content grid. Start with 32px outer padding, 24px gutters and 16–24px card padding on a 4px spacing scale. At 768–1279px reduce the grid to eight columns and collapse secondary panels. Below 768px use a single reading column, 16px side margins, drawer navigation and role-specific bottom navigation. At 390×844 reserve space for navigation and device safe areas. Keep one primary action within the current task. Use a subdued vector node graph and controlled violet–indigo–cyan gradient for AI identity. Keep text on a solid contrast-tested surface. Stock photography adds no domain information.

Lead with AI Matching recommendations, then Skill Gap Analysis with evidence. Resume Analysis presents four conceptual steps: upload a synthetic fixture, parse and redact, extract and validate, review evidence. Only the server processing state indicates progress. Never invent a percent or intermediate completion timestamp. The dark Evidence Inspector shows permitted redacted excerpts and validated spans. Keep rowRevision, contentRevision, ETag, Idempotency-Key, operationKey, micro-USD strings and correlationId in admin consoles or collapsed **Technical details**.

## Component states

An inert label or status does not gain a tab stop. The table describes interactive states on the owning control where a display component has no action.

| Family | Default | Hover | Focus | Active | Disabled | Loading | Error |
|---|---|---|---|---|---|---|---|
| Button | Verb and scope | Darken primary | 2px ring | Pressed feedback | Native disabled with adjacent reason | Keep width, aria-busy, prevent duplicate submit | Restore action and show recovery |
| Input | Persistent label | Strengthen border | Ring and caret | Editing value | Keep readable value | Retain draft during submit | aria-invalid and linked field message |
| Sidebar item | Icon and role label | Lighten navy row | Inset visible ring | Selected marker and aria-current | Explain unavailable destination | Preserve current navigation | Keep retry in content |
| Status badge | Icon and status text | Static | Static | Static | Preserve meaning | Pending text | Error icon and safe code |
| Provenance chip | Source and label | Highlight evidence trigger | Ring on trigger | Open evidence | Explain unavailable evidence | Announce pending evidence | Keep provenance, show failure |
| Alert banner | Icon, heading, message | Highlight action | Ring on action | Invoke recovery | Disable pending retry | Polite status | role="alert" once per failure |
| Card | Title, value, related action | Highlight linked title | Ring on link | Open detail | Explain unavailable action | Same-size skeleton | Inline recovery within card |
| Table | Named headers, scoped rows | Highlight actionable row link | Ring on cell control | Announce chosen row | Disable invalid commands | Keep headers and aria-busy body | Error row spans columns |
| Drawer | Named trigger | Highlight trigger | Ring, move focus into panel | Open titled panel | Hide unavailable commands | Retain heading and close control | Error inside panel, focus recovery |

## Screen and contract inventory

Every operation below uses the `/api/v1` prefix. Each row identifies one Figma screen and the exact method/path pairs it consumes. System and mobile screens reuse domain operations. The [HTTP contract](../api/API-CONTRACT.md) governs request bodies, guards, replay and pagination. NFR-05 carries version metadata into explanations and diagnostic details. NFR-06 uses feature-owned adapters and shared presentation components. NFR-07 covers responsive, accessible English flows throughout.

| ID | Screen | TG-006 operations | Requirements | Interaction and edge behavior |
|---|---|---|---|---|
| P1 | Public job directory | `GET /jobs` | FR-04, NFR-06, NFR-07 | Browse visible postings by keyword or metadata. An empty page retains filters. Retrieval failure offers retry. |
| P2 | Public job detail | `GET /jobs/{jobId}`<br>`GET /companies/{companyId}`<br>`PUT /saved-jobs/{jobId}`<br>`DELETE /saved-jobs/{jobId}`<br>`POST /jobs/{jobId}/applications` | FR-03, FR-04, FR-05, NFR-06, NFR-07 | Show current posting and public company. Prompt guests to sign in before saving or applying. Reuse application intent on retry. Hidden detail gets generic 404. |
| P3 | Sign in / candidate registration | `POST /auth/registrations`<br>`POST /auth/sessions`<br>`POST /auth/sessions/refresh`<br>`DELETE /auth/sessions/current`<br>`GET /me` | FR-01, NFR-06, NFR-07 | Register candidates only. Resolve home from the server actor. On expired refresh return to sign-in and clear private state. |
| C1 | Dashboard and applications | `GET /me/dashboard`<br>`GET /me/applications`<br>`GET /me/applications/{applicationId}`<br>`GET /saved-jobs` | FR-04, FR-05, FR-06, NFR-06, NFR-07 | Show scoped stage counts and history. First-use empty state links to job search. |
| C2 | Profile and fact provenance | `POST /profile`<br>`GET /profile`<br>`PATCH /profile`<br>`POST /profile/facts`<br>`PUT /profile/facts/{factId}`<br>`DELETE /profile/facts/{factId}` | FR-02, FR-09, FR-15, NFR-06, NFR-07 | Start private. Choose D2 action explicitly. Refetch on conflict; preserve unsent edits for reconciliation. |
| C3 | Synthetic CV and processing | `POST /resumes`<br>`GET /resumes`<br>`GET /resumes/{resumeId}`<br>`GET /processing-jobs/{jobId}` | FR-07, FR-08, NFR-06, NFR-07 | Upload once per intent, poll the returned job. Scan-only PDF ends with FAILED and a safe file-replacement instruction. |
| C4 | Evidence Inspector | `GET /resumes/{resumeId}/extraction`<br>`POST /profile/facts`<br>`PUT /profile/facts/{factId}` | FR-02, FR-09, FR-10, NFR-06, NFR-07, NFR-05 | Inspect a redacted span and its source before accepting. Wait on 409 EXTRACTION_PENDING. Never synthesize missing offsets. |
| C5 | Hybrid job search | `GET /search/jobs`<br>`PUT /saved-jobs/{jobId}`<br>`DELETE /saved-jobs/{jobId}` | FR-04, FR-11, FR-12, FR-13, FR-20, NFR-06, NFR-07, NFR-05 | Retain filters during cursor navigation. Show actual retrieval mode. Distinguish empty, fallback and unavailable. |
| C6 | Explainable fit and skill gaps | `GET /recommendations/jobs`<br>`GET /recommendations/jobs/{jobId}/explanation` | FR-14, FR-15, NFR-06, NFR-07, NFR-05 | Lead with advisory AI Matching. Explain supported evidence, missing and unknown separately. Preserve null/unknown values. |
| C7 | Deletion and cleanup receipt | `DELETE /profile`<br>`DELETE /resumes/{resumeId}`<br>`GET /cleanups`<br>`GET /cleanups/{cleanupId}` | FR-18, NFR-06, NFR-07 | Confirm target, show the receipt for 202 or 200 replay and retrieve progress after reload. Submission is distinct from physical purge. |
| R1 | Multi-company workspace | `GET /me/companies`<br>`GET /companies/{companyId}/dashboard`<br>`POST /companies`<br>`PATCH /companies/{companyId}` | FR-03, FR-06, NFR-06, NFR-07 | Select an enabled membership before loading counts. Clear old company data and discard late responses on switch. |
| R2 | Job and clearance lifecycle | `POST /companies/{companyId}/jobs`<br>`GET /companies/{companyId}/jobs`<br>`GET /companies/{companyId}/jobs/{jobId}`<br>`PUT /companies/{companyId}/jobs/{jobId}`<br>`POST /companies/{companyId}/jobs/{jobId}/publish`<br>`POST /companies/{companyId}/jobs/{jobId}/close` | FR-03, NFR-06, NFR-07 | Edit with rowRevision. A content change clears clearance and returns a published job to draft. Publish requires clearance for current contentRevision. Close is terminal. |
| R3 | Eligible profile search | `GET /companies/{companyId}/search/profiles`<br>`GET /companies/{companyId}/profiles/{profileId}`<br>`PUT /companies/{companyId}/shortlist/{profileId}` | FR-11, FR-12, FR-13, FR-16, FR-20, NFR-06, NFR-07, NFR-05 | Only verified synthetic opted-in projections. Remove inaccessible cached detail after opt-out. Empty results retain filters. |
| R4 | Application pipeline | `GET /companies/{companyId}/applications`<br>`GET /companies/{companyId}/applications/{applicationId}`<br>`POST /companies/{companyId}/applications/{applicationId}/stages` | FR-06, NFR-06, NFR-07 | Manual legal moves only. Show D1 frozen history after revocation. Reload on stale revision. |
| R5 | Manual shortlist | `GET /companies/{companyId}/shortlist`<br>`PUT /companies/{companyId}/shortlist/{profileId}`<br>`DELETE /companies/{companyId}/shortlist/{profileId}` | FR-16, NFR-06, NFR-07 | Display currently eligible projections only. Explicit company-scoped add/remove; recheck eligibility on refresh. |
| A1 | Moderation and reasons | `GET /admin/moderation/jobs`<br>`GET /admin/moderation/accounts`<br>`GET /admin/moderation/companies`<br>`PATCH /admin/accounts/{accountId}`<br>`PATCH /admin/companies/{companyId}`<br>`POST /admin/jobs/{jobId}/clearance`<br>`POST /admin/jobs/{jobId}/suppression` | FR-03, FR-17, NFR-06, NFR-07 | Select compatible ReasonCode and current epoch or revisions. On stale response reload before confirming a new command. |
| A2 | Processing and cleanup monitor | `GET /admin/processing-jobs`<br>`GET /admin/cleanups` | FR-17, FR-18, NFR-06, NFR-07 | Show redacted summaries and safe failure codes. No raw CV download for any role, including admin. |
| A3 | Audit events | `GET /admin/audit-events` | FR-17, NFR-06, NFR-07 | Read redacted append-only events by filter and cursor. Keep actor references minimized. No edit action. |
| A4 | AI usage and lifetime budget | `GET /admin/ai-usage`<br>`GET /admin/ai-usage/entries` | FR-17, FR-19, NFR-06, NFR-07 | Read-only USD 10.000000 cap. Show settled, outstanding holds and remaining allowance as six-place decimals. Unknown usage stays null. |
| S1 | Loading and successful empty | `GET /me/applications`<br>`GET /search/jobs` | FR-05, FR-06, FR-11, FR-12, FR-13, FR-20, NFR-06, NFR-07 | While pending show skeletons. Render an actionable empty state only after 200 with an empty collection. |
| S2 | Degraded search | `GET /search/jobs`<br>`GET /companies/{companyId}/search/profiles` | FR-11, FR-12, FR-13, FR-16, FR-20, NFR-06, NFR-07, NFR-05 | 200 KEYWORD_FALLBACK retains authorized keyword results. Label degraded mode and preserve query. |
| S3 | Search unavailable | `GET /jobs`<br>`GET /search/jobs`<br>`GET /companies/{companyId}/search/profiles` | FR-04, FR-11, FR-12, FR-13, FR-16, FR-20, NFR-06, NFR-07 | 503 SEARCH_UNAVAILABLE offers retry. Never show zero results. Only safe correlationId in Technical details. |
| S4 | Conflict and validation | `PUT /companies/{companyId}/jobs/{jobId}`<br>`POST /companies/{companyId}/applications/{applicationId}/stages`<br>`PATCH /profile` | FR-02, FR-03, FR-06, NFR-06, NFR-07 | 409 REVISION_CONFLICT reloads current entity. APPLICATION_HISTORY_FROZEN removes stage actions. 422 INVALID_VALUE associates an actionable error with the rejected field. |
| M1 | Mobile search and fit | `GET /search/jobs`<br>`GET /recommendations/jobs`<br>`GET /recommendations/jobs/{jobId}/explanation` | FR-11, FR-12, FR-13, FR-14, FR-15, FR-20, NFR-06, NFR-07, NFR-05 | Stack search and fit cards. Return to query context from explanation. Fallback banner precedes results. |
| M2 | Mobile applications and cleanup | `GET /me/applications`<br>`GET /me/applications/{applicationId}`<br>`GET /cleanups`<br>`GET /cleanups/{cleanupId}` | FR-05, FR-06, FR-18, NFR-06, NFR-07 | Stack history and receipt status. Announce pending cleanup and allow receipt lookup after navigation. |
| M3 | Mobile recruiter pipeline | `GET /me/companies`<br>`GET /companies/{companyId}/applications`<br>`GET /companies/{companyId}/applications/{applicationId}`<br>`POST /companies/{companyId}/applications/{applicationId}/stages` | FR-03, FR-06, NFR-06, NFR-07 | Choose company before opening application drawer. Keep stage action and frozen state reachable by keyboard. |

## Domain and privacy decisions

- **Evidence and D2.** SUPPORTED requires a matching confirmed owner assertion for the same canonical skill and taxonomy version. Only MANUAL can assert CONFIRMED_MISSING. Absence of evidence stays UNKNOWN and cannot be converted to zero or a proficiency label such as Expert, Advanced or Basic. ACCEPT_FROM_CV keeps extraction provenance even after editing a value. KEEP_INDEPENDENTLY requires explicit confirmation, keeps the professional value, and clears evidence references, offsets and quotes. MANUAL authors an independent assertion. Reject incompatible combinations with 422 INVALID_VALUE.
- **D1 and hiring.** The only stages are SUBMITTED, IN_REVIEW, OFFERED, REJECTED. A recruiter can move SUBMITTED to IN_REVIEW or REJECTED, and IN_REVIEW to OFFERED or REJECTED. Terminal stages have no action. AI fit is advisory. A revoked profile freezes minimized application history immediately. Hide unsafe details and disable new commands. Opt-out alone removes discovery and shortlist eligibility while permitting legal manual transitions on existing applications.
- **Disclosure.** Use synthetic-only banners on fixture, opt-in and review flows. Discovery defaults to private. A declaration alone cannot prove fixture provenance. For unverified opt-in, keep discovery off and explain 422 INVALID_VALUE. A1 non-disclosure follows the server guard order: 401 for unauthenticated, 403 for wrong role, applicable 409 profile precondition, indistinguishable 404 for invisible or absent objects. Clear private state on session or authority changes. Never render raw CVs, signed storage links, real personal data or emails. A2 admin inspection is limited to redacted summaries.
- **Scan-only policy P2.** This parser policy applies on C3, independently of the public screen named P2. A scan-only PDF fails fast without OCR. After asynchronous admission, a 200 processing response can carry FAILED / SCAN_ONLY_UNSUPPORTED. Ask for a supported text-based synthetic fixture.
- **Search.** A healthy empty result is 200. A degraded hybrid query can return 200 KEYWORD_FALLBACK with eligible rows or an empty collection. Keep the mode label in either case. For 503 SEARCH_UNAVAILABLE preserve filters and offer explicit retry. A failed semantic-only request cannot silently switch modes.
- **Budget.** A4 exposes ledger reads only. Display the USD 10.000000 lifetime cap, remaining allowance, holds and settlement separately. HELD, DISPATCHING and UNCERTAIN reserve headroom. Keep unknown costs unknown. No top-up, cap edit, dispatch switch or paid fallback.
- **Deferred scope.** FR-21, FR-22 and FR-23 are excluded from every screen. Omit notification bells/inboxes, CV version history, candidate comparison analytics, advanced admin model analytics and taxonomy editing from navigation, controls and empty states.

## WCAG 2.1 AA implementation checklist

- [ ] Measure rendered text at 4.5:1 or better (3:1 for large text). Check actual adjacent backgrounds for controls and focus indicators at 3:1. Use #047857, #B45309 and #B91C1C on their soft tints. Use icon plus text for every status. Reserve muted ink for decorative or disabled content.
- [ ] Provide skip-to-main, named landmarks, ordered headings, visible labels and logical tab order. Support Enter/Space on controls, Escape on dialogs, contained modal focus and focus return to trigger. Use a visible 2px focus ring with contrast on both navy and light backgrounds.
- [ ] Use aria-busy for loading regions, aria-live="polite" for progress and role="alert" for actionable failures. Associate field errors with their inputs. Keep retry available and avoid repeated announcements on every poll.
- [ ] Check zoom and reflow down to 320 CSS pixels, including 390×844. Keep status text visible at 200% text size. Use intrinsic badge min-width and white-space protection, then wrap the enclosing row before clipping. Antigravity reported a 164px badge column in the scratch harness. Test narrow content and long labels individually.
- [ ] Verify keyboard-only and screen-reader flows for sign-in, evidence decisions, manual stages, conflict recovery and deletion receipts. Respect reduced motion and preserve focus during async updates.

**NOT_VERIFIED:** Production React styles, font loading, contrast, responsive reflow, keyboard and assistive technology behavior, Playwright journeys, axe-core results, server authorization and production performance require the implementing milestones TG-013, TG-017–TG-036 and TG-049. Static traceability and Antigravity’s non-production harness are the available evidence.

# TASK-BRIEF — TG-009: Architecture Decision Records (ADRs)

## 1. Task ID
`TG-009` — Architecture Decision Records (`ADRs`) (Phase 1, Milestone `M1.2 Technical Design`)

## 2. Brief Version
`v1.0.0` (2026-11-30)

> **Standing Authorization & Gate Continuity:** Antigravity has verified `TG-008` (`docs/security/SECURITY-PRIVACY-DESIGN.md` `v0.2.0`, SHA-256 `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`) as **`REVIEW_PASS`** in `docs/coordination/tasks/TG-008/REVIEW-REPORT.md` (Round 2). Under Product Owner **Bùi Võ Duy Vũ**'s standing authorization (`Autonomous Development — Demo Approval Only`, `2026-11-30`), Codex must: (1) verify `TG-008 v0.2.0` SHA-256 against `REVIEW-REPORT.md` and close `TG-008` as delegated `ACCEPTED` (`8/58`, Phase 1 `8/10`) across `TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md` summary line; and (2) immediately execute `TG-009` under this brief (`v1.0.0`, `USD 0` incremental cost) and submit `docs/architecture/ADRS.md` (`v0.1.0`) for Antigravity independent review (`READY_FOR_REVIEW`).

## 3. Objective
Formalize all approved and delegated-accepted Phase 1 architectural, database, API, AI pipeline, security/privacy, and budget-governance decisions from `TG-001` through `TG-008` into an inspectable, interview-ready Architecture Decision Record catalog (`docs/architecture/ADRS.md`) documenting Context, Decision, Authority/Provenance, Alternatives Considered, Consequences/Trade-offs, Measurable Revisit Triggers, and Verification/Traceability Links — without inventing contradictory new decisions or changing any accepted baseline.

## 4. Business Context
TalentGraph AI targets Junior-or-stronger Software Engineering portfolio quality (`MVP-SCOPE.md`, `PRODUCT-ROADMAP.md`). Engineering reviewers and interviewers look not only at *what* was chosen, but *why* it was chosen over concrete alternatives, *what trade-offs* it accepts, and *what measured evidence* would trigger revisiting it (for example: when to split the in-JVM worker, when to move from exact `pgvector` scan to HNSW/IVFFlat, or why a stateful `session_epoch` check beats pure stateless JWTs for instant revocation). Consolidating these decisions in `TG-009` creates a single high-signal engineering index before `TG-010` UI/UX prototyping and Phase 2 implementation (`TG-011`–`TG-017`).

## 5. Prerequisites
All upstream Phase 1 specifications (`TG-001` through `TG-008`) are **ACCEPTED** (with `TG-008 v0.2.0` passing Round 2 `REVIEW_PASS` and closing to `8/58` before `TG-009` authoring):
- `TG-001` (`v0.3.0`, historical `v0.2.0`): `docs/product/PRD.md`, `docs/product/MVP-SCOPE.md`, `docs/product/PRODUCT-ROADMAP.md`, `docs/product/BUDGET-POLICY.md`, `docs/product/ACCEPTANCE-LOG.md`
- `TG-002` (`v0.2.0`): `docs/requirements/SRS.md`, `docs/requirements/USER-STORIES.md`, `docs/requirements/ACCEPTANCE-SCENARIOS.md`
- `TG-003` (`v0.1.1`): `docs/requirements/BUSINESS-RULES.md`, `docs/requirements/USE-CASES.md`, `docs/requirements/STATE-TRANSITIONS.md`, `docs/requirements/PERMISSION-MATRIX.md`, `docs/requirements/REQUIREMENTS-TRACEABILITY.md`
- `TG-004` (`v0.1.0`): `docs/architecture/SYSTEM-ARCHITECTURE.md`, `docs/DECISION-LOG.md`
- `TG-005` (`v0.2.0`, SHA-256 `915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378`): `docs/architecture/DATABASE-DESIGN.md` (`D1`, `D2`)
- `TG-006` (`v0.2.0`, SHA-256 `d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc`): `docs/api/API-CONTRACT.md` (`A1`, `A2`)
- `TG-007` (`v0.2.0`, SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`): `docs/architecture/AI-PIPELINE-DESIGN.md` (`P1`, `P2`)
- `TG-008` (`v0.2.0`, SHA-256 `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`): `docs/security/SECURITY-PRIVACY-DESIGN.md`

## 6. Scope
Produce **one authoritative English ADR catalog** at `docs/architecture/ADRS.md` containing:
1. **ADR Index & Governance Header:**
   - Status legend (`ACCEPTED — Explicit PO Approval` vs `ACCEPTED — Delegated Technical Acceptance under Standing Authorization`, plus lifecycle rules for `PROPOSED`, `SUPERSEDED`, `DEPRECATED` and change-control boundaries).
   - Quick-reference summary table of all 12 ADRs (`ADR-001` through `ADR-012`) mapping ID, Title, Status, Authority Source, Governing Spec(s), and Primary Verification Milestone(s).
2. **Twelve Formal ADRs (`ADR-001` through `ADR-012`)** — EVERY ADR must contain exact standardized subsections: **Metadata (`Status`, `Date`, `Authority`, `Governing Specs`, `Related FRs/NFRs`)**, **Context**, **Decision**, **Alternatives Considered (with rejection rationale — >= 2 concrete alternatives per ADR)**, **Consequences & Trade-offs (Positive / Negative / Residual Risks)**, and **Revisit Triggers & Verification Plan (explicitly marking runtime verification `NOT_VERIFIED`)**:
   - **`ADR-001` — Seven-Module Java 21 / Spring Boot Modular Monolith over Microservices:** Package boundaries (`Identity`, `Profiles`, `Recruitment`, `Resumes`, `Discovery`, `Administration`, `AI Usage`), single write owner per entity, shared PostgreSQL transactions (`TG-004`).
   - **`ADR-002` — PostgreSQL 16+ Unified Transactional Store, Full-Text Search (`tsvector`) & Exact `pgvector` Baseline:** Single authorization/eligibility predicate across transactional/FTS/vector queries; exact cosine scan before HNSW/IVFFlat (`TG-047`) and Redis (`TG-046`) (`TG-004`, `TG-005`, `TG-007`).
   - **`ADR-003` — Bounded In-JVM Background Worker with Durable PostgreSQL Job Claims (`SKIP LOCKED` + `clock_timestamp()` Fencing):** Crash-resilient durable jobs, `generation` + `lease_until > clock_timestamp()` fencing, bounded concurrency (`2` workers), clean handoff to RabbitMQ/Outbox (`TG-044`/`TG-045`) (`TG-004`, `TG-005`, `TG-007`).
   - **`ADR-004` — Private Object Storage Behind Resumes, Staging-Locator Advisory-Lock Reaper & Deferred Raw CV Download (`A2`):** Internal-only private bucket, opaque UUID locators, zero client/presigned URLs, no raw download route for any role including admin (`TG-004`, `TG-005`, `TG-006`, `TG-008`).
   - **`ADR-005` — Profile Deletion Freeze (`D1`), Explicit Dual Fact Provenance (`D2`) & Out-of-Snapshot Revocation Journal:** `D1` immediate freeze + minimized read-only company history vs opt-out; `D2` `EXTRACTION_ACCEPTED` vs explicit independent `OWNER_AUTHORED`; HMAC-chained 8-field out-of-snapshot revocation journal with 7 typed idempotent replay actions and fail-closed restore (`TG-005`, `TG-008`, `TG-054`).
   - **`ADR-006` — Non-Disclosing Scoped Authorization (`A1`: `401 → 403 → 409 → 404`), Path-Scoped Multi-Company Tenancy & `INSERT`-Only Audit Trail:** Deterministic guard ordering, `/companies/{companyId}/...`, last-admin advisory lock, application-generated `audit_event.id` via plain `INSERT` + owner-backed redacted view (`security_invoker = false`) (`TG-006`, `TG-008`).
   - **`ADR-007` — Short-Lived Ed25519 JWT with Live `session_epoch` Check, Single-Use `SameSite=Strict` Refresh Cookie & Bounded Argon2id Pool:** 15-min in-memory Bearer JWT + live DB check for instant disablement/sign-out; 7-day absolute rotating `HttpOnly`/`SameSite=Strict`/`Secure` cookie enforcing same-site topology invariant + bodyless non-form Origin CSRF defense + conservative epoch-bump reuse detection; Argon2id `64 MiB`/`t=3`/`p=1` with 2-slot fail-fast `503` pool (`TG-005`, `TG-006`, `TG-008`).
   - **`ADR-008` — Controlled Synthetic-Data Technical Admission (Signed Local Manifests vs Pre-Seeded Public Demo `TG-053`):** Technical enforcement proving declaration alone cannot set `synthetic_fixture`; HMAC-signed manifests for both local resumes and curated profiles (`422 INVALID_VALUE` fail-closed opt-in for unverified profiles); public demo `TG-053` blocks multipart at edge (`405`) + API (`403`), serves pre-seeded fixtures only under existing `TG-006` routes, zero production AI keys (`TG-001`, `TG-002`, `TG-006`, `TG-008`).
   - **`ADR-009` — Offline Mock-First AI Pipeline (`P1`), Fail-Fast Scan-Only Rejection (`P2`) & Quote-Anchored Unicode Offset Grounding:** Deterministic offline SHA-256 hash mock embeddings (`1536` dims) vs future gated `gpt-4o-mini`-class + `text-embedding-3-small`; Java PDFBox/POI bounded parsing excluding OCR; surrogate-pair-safe 1-for-1 block masking; strict OpenAI model output schema separate from server-finalized wire schema (`TG-007`).
   - **`ADR-010` — Deterministic Reciprocal Rank Fusion (`k=60`), Labeled `KEYWORD_FALLBACK` & Advisory Explainable Fit (`SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN`):** Pre-filter & post-recheck eligibility, `K_pool=100` + `id ASC` tie-break, `200 KEYWORD_FALLBACK` vs `503 SEARCH_UNAVAILABLE` dual outage, unknown never coerced to zero, no automatic hiring/stage mutation (`TG-006`, `TG-007`).
   - **`ADR-011` — Centralized Fail-Closed USD 10 Lifetime Budget Ledger with Ceiling Micro-USD Holds & Opaque HMAC `operation_key`:** Singleton `project_budget` → `budget_envelope` → `cost_entry` lock order, `NUMERIC(14,6)` ceiling rounding, `HELD → DISPATCHING → UNCERTAIN → SETTLED|RELEASED`, quiescent HMAC key rotation boundary, offline operator approval & reconciliation only, zero public/UI budget mutation endpoints (`TG-001`, `TG-005`, `TG-006`, `TG-007`, `TG-008`).
   - **`ADR-012` — Deterministic HTTP Concurrency, Replay & Keyset Pagination Contracts:** `apply-v1` submission digest, `stage_event(application_id, command_id)` replay before revision check, dual `rowRevision` + `contentRevision` job clearance, quoted revision `ETag`/`If-Match` for facts, caller/scope/filter-bound keyset cursors (`TG-005`, `TG-006`).
3. **Cross-ADR Traceability & Deferred Scope Boundary:**
   - Complete traceability matrix showing every `FR-01`–`FR-20` and `NFR-01`–`NFR-10` mapped to governing ADR ID(s) and downstream verification milestone(s).
   - Explicit confirmation that `FR-21`–`FR-23` remain deferred under change control and zero runtime benchmarks/metrics are claimed as verified.

## 7. Out of Scope
- Inventing new architectural changes, new endpoints, new schema columns, or modifying accepted `TG-001`–`TG-008` specifications.
- Creating UI/UX wireframes or Figma prototypes (`TG-010`).
- Writing source code, Flyway migrations, Dockerfiles, or initializing `.git` (`TG-011`–`TG-015`).
- Spending any portion of the USD 10 cap.

## 8. Technical Requirements
1. **Strict Baseline Fidelity:** Every number, enum, lock order, status code, retention window, token TTL, schema rule, and authority attribution (`Explicit PO Approval` vs `Delegated Technical Acceptance under Standing Authorization`) MUST match `TG-001`–`TG-008` and `docs/DECISION-LOG.md` / `docs/product/ACCEPTANCE-LOG.md` verbatim. Never attribute a delegated standing-authorization choice (such as `P1`/`P2` or `TG-008` defaults) to direct historical PO approval, and never misclassify PO-confirmed choices (`TG-004` 3 decisions, `D1`/`D2`, `A1`/`A2`, `USD 10` cap) as unapproved!
2. **Concrete Non-Generic Alternatives & Revisit Triggers:** Every ADR must evaluate >= 2 concrete engineering alternatives relevant to TalentGraph AI (not generic textbook filler) and define measurable, concrete revisit triggers referencing actual roadmap tasks (e.g., `TG-044`–`TG-050`, `TG-053`, `TG-054`).
3. **Honest Evidence Labeling:** Explicitly label every runtime benchmark, contention test, recall measurement, and restore drill as `NOT_VERIFIED` at Phase 1.

## 9. Implementation Strategy
1. Verify `TG-008 v0.2.0` SHA-256 (`ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`) against `docs/coordination/tasks/TG-008/REVIEW-REPORT.md` (Round 2 `REVIEW_PASS`) and close `TG-008` as delegated `ACCEPTED` (`8/58`, Phase 1 `8/10`) across `TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md` summary line.
2. Audit `docs/DECISION-LOG.md`, `docs/product/ACCEPTANCE-LOG.md`, and `TG-004`–`TG-008` specifications to ensure 100% authority and technical alignment across `ADR-001`–`ADR-012`.
3. Author `docs/architecture/ADRS.md` (`TG-009 v0.1.0`, `IN_REVIEW`, English) with the ADR Index, all 12 standardized ADRs (`ADR-001`–`ADR-012`), and the full `FR-01`–`FR-20` + `NFR-01`–`NFR-10` traceability matrix.
4. Run a reproducible Python static verification script validating:
   - Exact SHA-256 digests of all 4 upstream technical baselines (`TG-005` `DATABASE-DESIGN.md`, `TG-006` `API-CONTRACT.md`, `TG-007` `AI-PIPELINE-DESIGN.md`, `TG-008` `SECURITY-PRIVACY-DESIGN.md`),
   - All local Markdown links and heading anchors across the entire repository,
   - All 12 ADRs (`ADR-001`..`ADR-012`) exist in both the summary index and body with every required subsection (`Context`, `Decision`, `Alternatives`, `Consequences`, `Revisit` / `Verification`), >= 2 concrete alternatives each, and explicit authority classification,
   - Complete coverage of `FR-01`–`FR-20` and `NFR-01`–`NFR-10` in the ADR traceability matrix (and `FR-21`–`FR-23` explicitly marked deferred),
   - Distinct accepted task count in `ACCEPTANCE-LOG.md` equals `8/58` (`TG-001`..`TG-008`),
   - Zero leaked secrets/emails/credentials and `Test-Path .git == False`.
5. Write `docs/coordination/tasks/TG-009/IMPLEMENTATION-REPORT.md` with exact reproduction command, observed stdout, SHA-256 of `docs/architecture/ADRS.md`, explicit `NOT_VERIFIED` runtime boundaries, and `TG-010` / Phase 2 handoffs.
6. Synchronize `WORKFLOW-STATUS.md` (`READY_FOR_REVIEW` for `TG-009 v0.1.0` with SHA-256), `TASK-BOARD.md` (`TG-009 IN_REVIEW`), `DECISION-LOG.md` (reference formalized `ADR-001`–`ADR-012`), `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md` (`USD 0`), `ACCEPTANCE-LOG.md` (`TG-009 v0.1.0 IN_REVIEW`), `KNOWLEDGE-BASE.md`, and `INTERVIEW-HANDBOOK.md` (`>= 4` Vietnamese architecture-tradeoff Q&As with English technical terms).

## 10. Expected Deliverables
1. Closure of `TG-008 v0.2.0` to delegated `ACCEPTED` (`8/58`, Phase 1 `8/10`) matching verified SHA-256 `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`.
2. `docs/architecture/ADRS.md` (`TG-009 v0.1.0`, `IN_REVIEW`, English, `ADR-001`–`ADR-012` + full `FR`/`NFR` traceability).
3. `docs/coordination/tasks/TG-009/IMPLEMENTATION-REPORT.md` with reproducible Python verification script, exact stdout, SHA-256, and `NOT_VERIFIED` boundaries.
4. Synchronized tracking & knowledge documents (`WORKFLOW-STATUS.md`, `TASK-BOARD.md`, `DECISION-LOG.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md`, `ACCEPTANCE-LOG.md`, `KNOWLEDGE-BASE.md`, `INTERVIEW-HANDBOOK.md`).

## 11. File Ownership
- **Technical Lead / Independent Reviewer (Antigravity):** Owns writing ONLY `docs/coordination/tasks/TG-009/TASK-BRIEF.md` and `docs/coordination/tasks/TG-009/REVIEW-REPORT.md`. Read-only on all other files.
- **Implementation Engineer (Codex):** Owns writing `docs/architecture/ADRS.md`, `docs/coordination/tasks/TG-009/IMPLEMENTATION-REPORT.md`, `docs/coordination/WORKFLOW-STATUS.md`, `docs/TASK-BOARD.md`, `docs/DECISION-LOG.md`, `docs/CHANGE-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/BUDGET-TRACKER.md`, `docs/KNOWLEDGE-BASE.md`, `docs/INTERVIEW-HANDBOOK.md`, `docs/product/ACCEPTANCE-LOG.md`, and `docs/product/PRODUCT-ROADMAP.md` (progress summary line only).
- **Prohibited Changes:** Must NOT modify accepted `TG-001`–`TG-008` baseline specifications (`PRD.md`, `MVP-SCOPE.md`, `BUDGET-POLICY.md`, `docs/requirements/*`, `SYSTEM-ARCHITECTURE.md`, `DATABASE-DESIGN.md`, `API-CONTRACT.md`, `AI-PIPELINE-DESIGN.md`, `SECURITY-PRIVACY-DESIGN.md`), historical archives, or prior `tasks/TG-005..TG-008/*` files. Must NOT create source code, `.git`, or infrastructure files.

## 12. Acceptance Criteria
1. **Complete 12-ADR Coverage:** All 12 ADRs (`ADR-001`–`ADR-012`) are present, indexed, self-contained, and faithfully capture every major accepted Phase 1 decision with zero contradictions against `TG-001`–`TG-008`.
2. **Accurate Authority Provenance:** Explicitly and accurately distinguishes direct historical Product Owner decisions (`USD 10` cap, `TG-004` 3 decisions, `D1`/`D2`, `A1`/`A2`) from delegated standing-authorization technical acceptances (`P1`/`P2`, `TG-008` security/privacy controls).
3. **Real Alternatives & Trade-offs:** Every ADR documents >= 2 concrete alternatives with specific rejection rationales plus positive consequences, negative trade-offs, and honest residual risks.
4. **Actionable Revisit Triggers:** Every ADR states concrete, measurable revisit triggers linked to actual roadmap milestones (`TG-014`–`TG-054`) and explicitly labels runtime measurements as `NOT_VERIFIED`.
5. **Full Traceability & Hygiene:** All `FR-01`–`FR-20` and `NFR-01`–`NFR-10` map cleanly to governing ADRs (`FR-21`–`FR-23` explicitly deferred); all upstream digests, local links, and structural checks pass via reproducible Python script; `USD 0` spend; `TG-008` closed accurately at `8/58`.

## 13. Testing Requirements
- **Static Verification (Required now via reproducible Python script):** Verify all 4 upstream technical SHA-256 digests (`TG-005`–`TG-008`), all local Markdown links & anchors, 12/12 ADR index/body parity & mandatory subsections, >= 2 alternatives per ADR, 20/20 MVP FR + 10/10 NFR traceability + 3 deferred FR boundary, `8/58` distinct accepted tasks in `ACCEPTANCE-LOG.md`, and credential-pattern scan.
- **Deferred Runtime Verification:** Explicitly note all benchmark/revisit thresholds remain `NOT_VERIFIED` until their mapped implementation milestones (`TG-014`–`TG-054`).

## 14. Security Considerations
- Zero secrets, real emails, real credentials, or real CVs in `ADRS.md` or tracking docs.
- Ensure `ADR-005`, `ADR-006`, `ADR-007`, `ADR-008`, and `ADR-011` accurately reflect every security invariant closed in `TG-008 v0.2.0` (including profile/resume signed provenance, `TG-053` wire boundary, 8-field HMAC journal with 7 replay actions, `SameSite=Strict` same-site invariant + CORS headers, `INSERT`-only `audit_event` without `RETURNING`, and 2-slot Argon2id fail-fast `503`).

## 15. Budget Constraints
- **Hard Total Project Cap:** `USD 10.00` lifetime across all 58 tasks.
- **Approved Budget for `TG-009`:** `USD 0.00`.

## 16. Risks and Trade-offs
1. **Single consolidated `docs/architecture/ADRS.md` vs 12 separate files under `docs/architecture/adr/`:** A single consolidated file matches `SYSTEM-ARCHITECTURE.md`, `DATABASE-DESIGN.md`, `API-CONTRACT.md`, `AI-PIPELINE-DESIGN.md`, and `SECURITY-PRIVACY-DESIGN.md`, makes cross-ADR search/SHA-256 hashing/interview reading effortless, and can trivially be linked via heading anchors (`ADRS.md#adr-001-...`).
2. **Risk of subtle drift from accepted `TG-001`–`TG-008` specs:** Mitigated by keeping `TG-001`–`TG-008` strictly immutable, verifying all 4 technical SHA-256 digests in Python, and framing every ADR as an authoritative decision record pointing back to its governing spec.

## 17. Knowledge Transfer Requirements
In `IMPLEMENTATION-REPORT.md` and `docs/INTERVIEW-HANDBOOK.md` (Vietnamese with English technical terms), Codex must provide concise interview-ready architecture defense covering:
1. Why a modular monolith + PostgreSQL unified baseline (`ADR-001`, `ADR-002`) beats premature microservices + separate vector DB for a Junior+ portfolio MVP — and the exact metrics that would justify splitting.
2. How `ADR-003` (in-JVM durable worker), `ADR-005` (`D1`/`D2` + external revocation journal), `ADR-007` (stateful `session_epoch` + rotating cookie), and `ADR-011` (centralized USD 10 ledger) solve concrete distributed/concurrency failure modes.
3. At least 4 concrete Vietnamese interview Q&As with English technical terms, explicitly distinguishing **design rationale** from **`NOT_VERIFIED` runtime metrics**.

## 18. Definition of Done
`TG-009` transitions to delegated `ACCEPTED` (`9/58`, Phase 1 `9/10`) under standing authorization ONLY when:
1. `TG-008 v0.2.0` is formally closed as delegated `ACCEPTED` (`8/58`) matching verified SHA-256 `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`.
2. Codex delivers `docs/architecture/ADRS.md`, `docs/coordination/tasks/TG-009/IMPLEMENTATION-REPORT.md` with reproducible static verification, and updated tracking/knowledge documents.
3. Antigravity completes independent review and records `REVIEW_PASS` (zero open `CRITICAL`/`HIGH` findings) in `docs/coordination/tasks/TG-009/REVIEW-REPORT.md`.
4. Codex records delegated technical acceptance referencing `REVIEW_PASS` + verified SHA-256 (never before `REVIEW_PASS`).

## 19. Authorization (`Standing Authorization Applied`)
Authorized under Product Owner **Bùi Võ Duy Vũ**'s standing authorization (`2026-11-30`, `Autonomous Development — Demo Approval Only`) at `USD 0` incremental cost with zero exception triggers. Next mandatory Product Owner stop remains the **`TG-010` Interactive Figma Prototype Demo Gate**.

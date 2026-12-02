# Change Request CR-001 — Master Project Update V2.0

- **Change Request ID:** `CR-001` (`V2.0.0`)
- **Date:** `2026-12-02`
- **Authorizing Authority:** Product Owner **Bùi Võ Duy Vũ** (Master Project Update V2.0 + `docs/coordination/SOFTWARE-ENGINEERING-DIRECTIVE-v2.0.md`)
- **Prepared By:** Antigravity (Technical Lead / Solution Architect)
- **Baseline Checkpoint:** `TG-023 v0.2.0 ACCEPTED` (`75e951e`, `23/58` tasks accepted, `USD 0.00` recorded spend, Flyway `V1`–`V6` applied)
- **Roadmap Impact:** **58 task IDs preserved (`TG-001`–`TG-058`)** — zero accepted tasks reset, zero historical Flyway migrations modified, zero frozen Phase 1 SHA-256 baselines overwritten.

---

## 1. Strategic Upgrade & Priority Hierarchy

TalentGraph AI is upgraded to an **Enterprise-oriented AI Recruitment MVP Prototype with Scalable Architecture, Responsible AI and Security by Design**.

Binding engineering priority order:
1. Correctness, Security & Privacy
2. Product Quality & Business Value
3. AI Accuracy, Explainability & Fairness
4. Reliability & Maintainability
5. Scalability & Performance
6. Cost Optimization
7. Development Speed

No task may sacrifice correctness, security, privacy, or honesty of measured evidence to save cost or accelerate completion.

---

## 2. Comprehensive Gap Analysis (Baseline V1.x vs Master Update V2.0)

| Domain | Baseline V1.x (`TG-001`–`TG-023`) | Master Project Update V2.0 Requirement | Gap & Concrete Resolution |
|---|---|---|---|
| **Lifetime Budget Ceiling** | `USD 10.00` total cap (`V5` CHECK `<= 10.000000`, `AiBudgetProperties`, `.env*`, `docker-compose.yml`, `ci.yml`). No percent alert tiers. | **`USD 100.00`** total cap (maximum ceiling, not spending target), proposed envelopes (`25/15/10/10/5/35`), alerts at **25%, 50%, 75%, 90%** and hard stop at **100%**. Mock default preserved (`USD 0.00` current spend). | Forward-only Flyway **`V7__budget_v2_and_cv_screening.sql`** (preserving `V1`–`V6`), update `AiBudgetProperties` + `BudgetAlertLevel` + unit/Postgres ITs + Docker/CI/env templates + versioned policy/context/decision docs. |
| **CV Screening Pipeline** | Single-stage upload (`TG-023`) -> direct parse (`TG-024`) -> extraction (`TG-026`/`TG-027`). No spam/keyword-stuffing/non-resume/prompt-injection/near-duplicate gate before Stage 2 AI. | **Two-Stage CV Screening Pipeline**: **Stage 1 (CV Quality Gate)** local deterministic rules + duplicate detection BEFORE any paid AI; **Stage 2 (Talent Matching Engine)** only for `VALID` or human-approved resumes. | Introduce `cv_screening_result` table in `V7` (owned by `Resumes`), orthogonal to `processing_job.state` (`ADR-014`). Implement Stage 1 parser/quality/spam/prompt-injection/owner-scoped SHA-256 + normalized-text + SimHash duplicate detection in `TG-024`, durable state machine + human review/retry in `TG-025`, tiered AI strategy Levels 0–3 in `TG-026`, screening+extraction integration in `TG-027`. |
| **Duplicate Detection Timing** | Deduplication planned mainly at Phase 7 (`TG-046` Redis). | Must NOT delay correctness-critical Stage 1 duplicate detection to Phase 7. Must strictly preserve ownership & privacy (zero cross-owner disclosure). | Implement owner-scoped binary SHA-256 (`resume.content_digest`), normalized-text SHA-256 (`cv_screening_result.normalized_text_sha256`), and 64-bit SimHash (`cv_screening_result.simhash64`) directly in **Phase 4 (`TG-024`/`TG-025`)**; Redis accelerates cross-request caching in `TG-046`. |
| **Functional Requirements** | `FR-01`–`FR-20` (MVP) + `FR-21`–`FR-23` (deferred). | Add explicit FRs for CV security screening, content/spam detection, duplicate detection, screening status/explanation, human review, resubmission, Stage 2 AI eligibility gate, and job-specific matching. | Versioned **`docs/requirements/SRS-V2-ADDENDUM.md`** defining **`FR-24`–`FR-33`** and full V2.0 Requirement Traceability Matrix (`RTM`), keeping `FR-01`–`FR-23` intact. |
| **Non-Functional Requirements** | `NFR-01`–`NFR-10` without ISO/IEC 25010:2023 mapping or explicit WCAG 2.2 AA / OWASP ASVS 5.0 / NIST AI RMF references. | Map to ISO/IEC 25010:2023 (`NFR-01`–`NFR-14`), OWASP ASVS 5.0 L2, OWASP API/LLM, ISO/IEC 27001:2022, NIST AI RMF, WCAG 2.2 AA; measurable targets (`10k` profiles / `1k` jobs / `100` VUs / Core API P95 `<=500ms` / Hybrid P95 `<=1s` / critical logic coverage `>=80%` / `0` open HIGH/CRITICAL security findings) strictly tracked as `NOT_VERIFIED` until measured. | Documented with verification conditions in `docs/requirements/SRS-V2-ADDENDUM.md`, verified across Phases 6–7 (`TG-037`–`TG-051`) and audited at `TG-058`. |
| **Architecture Documentation** | Text diagrams in `SYSTEM-ARCHITECTURE.md` (V1.0), `ADR-001`–`ADR-012`. | Versioned Mermaid/PlantUML catalog covering As-Is, Target MVP, Future Scalable, C4 Context/Container/Component, Deployment, ERD, CV Quality Gate Flowchart, 4 Sequence Diagrams, DFD, Trust Boundaries, STRIDE Threat Model, Tech Stack Matrix, with explicit `IMPLEMENTED`/`VERIFIED`/`PLANNED`/`OPTIONAL`/`NOT_VERIFIED` labels. | Delivered in **`docs/architecture/ARCHITECTURE-V2-DIAGRAMS.md`** and **`docs/architecture/ADRS-V2.md`** (`ADR-013`–`ADR-016`), preserving frozen `ADRS.md` & `SYSTEM-ARCHITECTURE.md`. |
| **Evaluation Framework** | Phase 6 retrieval/ranking evaluation (`TG-037`–`TG-043`) without Stage 1 CV Quality Gate evaluation or ablation study. | Synthetic labeled screening dataset (15 categories incl. Vietnamese/English, junior/fresher, incomplete legitimate, scanned, prompt injection, near-duplicates); Stage 1 Precision/Recall/F1/Confusion Matrix/FPR (`<=1%` target, calibrated vs held-out split); Stage 2 Precision@K/Recall@K/MRR/nDCG@K/Fairness; **Ablation study** (Without vs With CV Quality Gate). | Allocated directly into Phase 6 (`TG-037`, `TG-039`, `TG-040`, `TG-041`, `TG-042`, `TG-043`) with calibration/held-out separation and independent ground truth. |
| **UI/UX Additions** | Figma `v0.2.0` design system implemented for `P1`–`P3`, `C1`–`C3`, `C7`, `R1`–`R5`, `A1`, `A3`. | Preserve Figma `v0.2.0` design system; add minimal screens/states for Candidate screening status/explanation/resubmission, Recruiter screening summary/valid list/review queue/explainable ranking, Admin screening/spam/failure/USD 100 budget telemetry. | Specified in **`docs/design/UI-UX-SPEC-V2-ADDENDUM.md`** and delivered incrementally in `TG-025`, `TG-027`, `TG-029`, `TG-034`–`TG-036`. |

---

## 3. Screening State Machine Reconciliation (`ADR-014`)

To prevent any conflict with accepted `TG-003` / `TG-005` / `TG-006` / `TG-023` invariants:
- **`processing_job.state`** remains strictly `{PENDING, PROCESSING, COMPLETED, FAILED, CANCELLED}`.
- **`cv_screening_result.screening_status`** tracks Stage 1 Quality Gate orthogonally: `{PENDING_SCREENING, VALID, INVALID_FILE, QUARANTINED, DUPLICATE, SUSPECTED_SPAM, NEEDS_REVIEW, PROCESSING_FAILED}`.

| Stage 1 Outcome (`screening_status`) | `processing_job.state` | `stage2_eligible` | `human_review_required` | Policy Action |
|---|---|---|---|---|
| `PENDING_SCREENING` | `PENDING` / `PROCESSING` | `false` | `false` | Awaiting local deterministic Stage 1 parser + Quality Gate. |
| `VALID` | `PROCESSING` -> `COMPLETED` | `true` | `false` | Eligible to proceed to Stage 2 structured extraction (`TG-026`/`TG-027`). |
| `INVALID_FILE` | `FAILED` | `false` | `false` | Safe failure code (`CORRUPT_ARCHIVE`, `OVERSIZED`, `SCAN_ONLY_UNSUPPORTED`, `INVALID_EXTRACTION`); prompt candidate to resubmit a valid text-based PDF/DOCX. Never auto-reject candidate. |
| `QUARANTINED` | `FAILED` | `false` | `true` | Unsafe/malicious/active-content document (`UNSAFE_CONTENT`); blocked from Stage 2 and flagged for security review. |
| `DUPLICATE` | `COMPLETED` | `false` | `false` | Owner-scoped exact binary or normalized-text match; reuse valid prior extraction/embeddings without redundant paid AI call. Zero cross-owner disclosure; never treated as fraud. |
| `SUSPECTED_SPAM` | `COMPLETED` | `false` | `true` | High-confidence spam/advertising/keyword-stuffing indicators; held for human review (never auto-rejects candidate). |
| `NEEDS_REVIEW` | `COMPLETED` | `false` | `true` | Ambiguous, low-text, multilingual edge case, or prompt-injection marker requiring human review or candidate resubmission. |
| `PROCESSING_FAILED` | `PENDING` (retry) / `FAILED` | `false` | `false` | Transient parser/storage timeout within retry bounds (`ATTEMPTS_EXHAUSTED` on exhaustion). |

**Responsible AI Safeguard:** Scanned PDFs, Vietnamese/English multilingual resumes, unusual formatting, junior/fresher resumes, short resumes, and incomplete legitimate resumes are **NEVER** automatically classified as `SUSPECTED_SPAM` or rejected from hiring.

---

## 4. Migration Plan (`V7` Onward — Strictly Forward-Only)

1. **`V1`–`V6` (Applied & Accepted):** **IMMUTABLE — ZERO EDITS.**
2. **`V7__budget_v2_and_cv_screening.sql` (Delivered in `CR-001`):**
   - Replaces `project_budget.cap_usd` and `budget_envelope.authorized_ceiling` upper bounds from `10.000000` to `100.000000` and sets singleton `project_budget.cap_usd = 100.000000` while preserving `reconciled = FALSE`, `execution_gate_enabled = FALSE`, and all historical rows.
   - Creates `cv_screening_result` (owned by `Resumes`) with composite ownership FK `(profile_id, resume_id) REFERENCES resume(profile_id, id)`, owner-scoped duplicate hash index `(profile_id, normalized_text_sha256)`, review queue partial index, and least-privilege `GRANT` to `talentgraph_app`.
3. **Future forward-only migrations (`V8+` as needed):**
   - `TG-028`: versioned skill taxonomy tables (`skill_taxonomy_concept`, `skill_taxonomy_alias`).
   - `TG-045`: transactional outbox table (`outbox_event`) for RabbitMQ delivery.
   - `TG-047`: measured pgvector expression/HNSW indexes if benchmarked superior to exact scan.

---

## 5. Roadmap Integration Plan (58 Tasks Unchanged)

| Tasks | V2.0 Deliverable Allocation |
|---|---|
| `TG-001`–`TG-023` | **ACCEPTED (`23/58`)** — preserved intact; `CR-001` upgrades budget ceiling (`V7` + config) and V2.0 specifications cleanly without resetting any accepted task. |
| `TG-024` | Safe Java PDF/DOCX local parsing (PDFBox + POI/OOXML zip-bomb bounds) + **Stage 1 CV Quality Gate** (readability, empty/non-resume, spam/keyword-stuffing, prompt-injection detection, owner-scoped SHA-256 + normalized-text + SimHash duplicate detection, Unicode normalization & PII masking). |
| `TG-025` | Persistent processing & screening worker (`FOR UPDATE SKIP LOCKED`, `clock_timestamp()` leases, bounded retries), full screening state machine persistence, human review & resubmission workflow, Candidate `C3` screening explanation & Admin/Recruiter scoped review views. |
| `TG-026` | Tiered AI Provider Strategy (Levels 0–3), mock default (`USD 0.00`), fail-closed budget guard, quality/cost model selection interface. |
| `TG-027` | Stage 2 Structured Outputs & Quote-to-Code-Point Evidence Validator, Stage 1 eligibility gate enforcement, `C4` Evidence Inspector + Screening Results UI. |
| `TG-028` | Versioned Skill Taxonomy & Normalization (`MAPPED`/`AMBIGUOUS`/`UNMAPPED`), preserving original terms. |
| `TG-029` | Atomic **USD 100.00** AI Usage Ledger, **25%/50%/75%/90% alerts & 100% hard stop**, cost-per-resume metrics, Admin screening/spam/budget monitor + **Live Phase 4 Demo #3**. |
| `TG-030`–`TG-036` | Keyword FTS, versioned embeddings, pgvector semantic search, hybrid RRF + `KEYWORD_FALLBACK`, job-specific explainable matching & skill gaps (no auto-rejection / no sensitive-attribute ranking) + **Live MVP Demo #4**. |
| `TG-037`–`TG-043` | Synthetic 10k/1k corpus + **15-category labeled screening dataset** (calibration vs held-out split), Stage 1 Precision/Recall/F1/FPR (`<=1%` target), Stage 2 Precision@K/Recall@K/MRR/nDCG@K/Fairness, and **Ablation Study** (Without vs With CV Quality Gate). |
| `TG-044`–`TG-047` | RabbitMQ retry/DLQ, Transactional Outbox, Redis scoped cache & embedding deduplication, PostgreSQL & pgvector `EXPLAIN ANALYZE` optimization. |
| `TG-048`–`TG-051` | OWASP ASVS 5.0 L2 threat model & security verification (Gitleaks, Trivy, local synthetic OWASP ZAP, file & prompt-injection suites), `>=80%` critical logic coverage, k6 100-VU load benchmarks, Prometheus/Grafana screening & AI usage observability. |
| `TG-052`–`TG-054` | Production-oriented Docker/TLS Nginx, budget-constrained local demo + optional Supabase Free Plan evaluation (`TG-053`), CI/CD + backup/restore/rollback verification. |
| `TG-055`–`TG-058` | Enterprise-oriented technical documentation refresh, honest evaluation & benchmark evidence, README/demo walkthrough, verified CV bullets, interview handbook, final audit & Product Owner acceptance at **`TG-058`**. |

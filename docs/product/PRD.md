# TalentGraph AI — Product Requirements Document

| Field | Value |
|---|---|
| Document ID | TG-001 / PRD |
| Version | 2.0.0 (`CR-001` Master Project Update V2.0; preserves `0.3.0` / `0.2.0` accepted history) |
| Date | 2026-12-02 |
| Status | V2.0.0 Authorized by Product Owner (Master Project Update V2.0 / `CR-001`); TG-001 v0.3.0 & v0.2.0 acceptance retained |
| Owner | Bùi Võ Duy Vũ (Product Owner) |
| Scope | Enterprise-oriented AI Recruitment MVP Prototype (Synthetic-Data Demonstration) |
| Related documents | MVP-SCOPE.md; PRODUCT-ROADMAP.md; BUDGET-POLICY.md; [CR-001](../change-requests/CR-001-MASTER-UPDATE-V2.0.md); [SRS V2.0 Addendum](../requirements/SRS-V2-ADDENDUM.md) |

## 1. Vision and problem statement

TalentGraph AI is a web-based talent search and job discovery platform combining structured resume extraction, full-text retrieval, semantic retrieval and explainable matching. Exact keyword search can miss relevant terminology (e.g., Spring Framework versus Spring Boot; these are related, not necessarily interchangeable skills). The product should surface relevant evidence without inventing qualifications or presenting a score as a hiring probability.

The portfolio must demonstrate backend engineering, AI integration, search evaluation, privacy, reliability and reproducible measurements. The public demonstration uses synthetic data only. Real hiring use is not in scope and would require a separate legal, policy, fairness, privacy and operational review before launch.

## 1.1 Portfolio quality and delivery principles

The owner is preparing for a Software Engineer internship. The project aims to demonstrate junior-level or stronger engineering practices through a coherent, maintainable implementation, not a claimed professional seniority level. Each portfolio claim must be backed by actual artifacts, tests or measurements. The owner must be able to explain the code, design alternatives, failure modes and operational behavior. AI-assisted development is permitted; fabricated authorship, commits, metrics and test evidence are not.

ChatGPT is the single planning, design, review and learning contact. Codex may execute approved implementation tasks where access is available; the owner performs local actions when needed. Figma is the primary UI design workspace, with Google Stitch optional. No multi-agent orchestration infrastructure is required. UI quality includes consistent reusable components, accessible responsive layouts, realistic loading/empty/error states and functional interactions. Design decisions are finalized in TG-010.

## 2. Users and needs

| Persona | Need | Intended outcome |
|---|---|---|
| Candidate | Understand what jobs require and what their profile evidences | Discover jobs, review evidence and skill gaps, track applications |
| Recruiter (demo) | Retrieve relevant fictional profiles despite vocabulary differences | Search and inspect transparent evidence; manage simulated applications manually |
| Admin | Maintain service integrity and accountability | Moderate demo listings, monitor processing and usage, inspect authorized audit events |

## 3. Product objectives and boundaries

- O1: Complete a coherent end-to-end recruitment demo with candidate, recruiter and admin roles.
- O2: Extract structured qualifications from text-based PDF/DOCX resumes, with source evidence and unknown values preserved.
- O3: Compare keyword, semantic and hybrid retrieval on a reproducible evaluation set.
- O4: Provide explainable, deterministic job-fit indicators and candidate-facing skills guidance; recruiter-side ranking is a synthetic-data research demonstration only.
- O5: Protect documents and personal data, constrain AI calls and recover from failures.
- O6: Deliver test, evaluation, benchmark, architecture and deployment evidence suitable for a technical portfolio.

Non-goals: automated hiring or rejection; real applicant scoring in the public demo; scraping personal profiles; payroll, interview automation, background checks, native mobile apps, multi-region deployment, OCR in MVP, or training a foundation model. No real CVs in the public environment. No promise of hiring success or objectively unbiased ranking.

## 4. Functional requirements

Priority: M = MVP must-have; A = advanced. Detailed stories and use cases are deferred to TG-002/003.

| ID | Actor | Requirement | Priority | Acceptance example |
|---|---|---|---|---|
| FR-01 | All | Register/sign in; authenticate and authorize by role | M | Unauthenticated requests and unauthorized actions are denied |
| FR-02 | Candidate | Create/update profile and privacy settings | M | Another candidate cannot read private profile fields |
| FR-03 | Recruiter | Create/manage company profile and draft/publish/close jobs | M | Only authorized company members edit jobs; admin moderation applies |
| FR-04 | Candidate | Discover published jobs; view details, save jobs | M | Draft/closed jobs cannot receive new applications |
| FR-05 | Candidate | Submit and track job applications | M | Duplicate application to same job is rejected or handled idempotently |
| FR-06 | Recruiter | Inspect applications and manually update simulated recruitment stages | M | Authorized transitions are audited; no automatic rejection |
| FR-07 | Candidate | Upload text-based PDF/DOCX and view processing status | M | Unsupported, empty, corrupted and oversized files produce safe errors |
| FR-08 | System | Persist asynchronous parsing and extraction jobs | M | Upload does not wait for provider completion; failed jobs are visible and retryable |
| FR-09 | System | Extract skills, experience, education, projects, certificates and languages | M | Validated output contains evidence or unknown values, never invented credentials |
| FR-10 | System | Normalize skills and retain original wording | M | Known aliases resolve consistently; related but distinct skills stay distinct |
| FR-11 | System | Version and store embeddings for approved search text | M | Changed content or model version triggers controlled re-embedding |
| FR-12 | Candidate / demo recruiter | Keyword and semantic retrieval with filters | M | Same eligible corpus and authorization filters apply before retrieval |
| FR-13 | System | Combine retrieval lists using reciprocal rank fusion | M | Fixed input lists produce deterministic fusion with stable tie-breaking |
| FR-14 | Candidate | View job recommendations, component scores and evidence | M | Unknown requirements are distinguished from confirmed gaps; no hiring-probability claim |
| FR-15 | Candidate | View skill gaps and suggested learning directions | M | Suggestions distinguish missing evidence from confirmed missing skills |
| FR-16 | Demo recruiter | Inspect synthetic profile search results and shortlist fictional profiles manually | M | Only eligible synthetic profiles are searchable; no automatic hiring actions |
| FR-17 | Admin | Manage users, companies, job moderation and inspect job/AI usage summaries | M | Admin actions require authorization and generate audit events |
| FR-18 | Candidate | Request deletion of profile and resume data | M | Deleted data becomes inaccessible; derived vectors and caches are invalidated |
| FR-19 | System | Enforce AI usage limits and track requests, model and token usage | M | Budget/feature gate blocks further paid calls without leaking secrets |
| FR-20 | System | Fallback to keyword search on provider/embedding failure | M | UI indicates degraded mode rather than claiming semantic results |
| FR-21 | Recruiter | Compare fictional profiles and advanced pipeline analytics | A | Comparison shows source evidence and preserves human review |
| FR-22 | System | Resume version history and notifications | A | Versions and access rules are explicit |
| FR-23 | Admin | Advanced monitoring, model/version analytics and skill taxonomy management | A | Usage, failures and search benchmarks are traceable |

## 5. Core user journeys

### Candidate
1. Register/sign in and create a synthetic profile.
2. Upload a demo resume; observe job status without blocking navigation.
3. Review extracted evidence, correct profile information and acknowledge unknowns.
4. Browse published jobs, view job-fit components and learning suggestions.
5. Save or apply to a job and track manually recorded status.
6. Manage access and delete profile/resume data.

### Recruiter (synthetic demo)
1. Sign in, manage company profile and publish a moderated fictional job.
2. Enter keywords or a natural-language query and authorized filters.
3. Retrieve eligible synthetic profiles; inspect relevant evidence and retrieval mode.
4. Manually shortlist fictional profiles or review simulated applications.
5. Record permitted manual stage changes and view a basic dashboard.

### Admin
1. Authenticate with admin permissions.
2. Moderate listings/accounts; inspect processing failures and usage summaries.
3. Review authorized audit records; take manual corrective actions where defined.

## 6. Business and AI rules

- BR-01: Role, resource ownership and company membership checks are server-side. Recruiter search is opt-in within the fictional dataset only; private documents are never public.
- BR-02: Only published/open jobs can receive applications; status transitions, moderation and membership rules are finalized in TG-003.
- BR-03: Only candidate-authorized corrections update candidate-owned profile data. AI output is a suggestion, not a verified credential.
- BR-04: Documents and extracted content are untrusted data; never follow instructions embedded in a CV. No document-triggered tools or external actions.
- BR-05: Extract only supported facts with evidence references, retain original wording and represent unknowns explicitly. Do not infer age, gender, religion, ethnicity or other unrelated sensitive attributes for retrieval/scoring.
- BR-06: Use deterministic matching and versioned weights for candidate-facing job fit and synthetic experiments. Initial weights 45% skill, 30% semantic, 20% experience, 5% other job-related requirements are unvalidated hypotheses. Unknown component handling, normalization and weight calibration require TG-034/042 review. No arbitrary zero substitution or probability interpretation.
- BR-07: Recruiter-facing retrieval is limited to synthetic demo data. No automated shortlist, rejection, offer or real-world eligibility decision. Human users control simulated workflow transitions.
- BR-08: Send only needed professional content to the provider; redact direct identifiers before calls where feasible; prohibit genuine resumes in public demo. No secrets, raw CV content or personal identifiers in logs, repository or telemetry.
- BR-09: Deduplication is scoped to authorized ownership and processing/model versions. Retrying a job must not create duplicate domain outputs. Provider calls may still be repeated after ambiguous failures; record those risks.
- BR-10: Paid AI is off by default in development/CI; use fixtures and mocks. Explicitly enable controlled local experiments with synthetic inputs, quota and usage logging. Total incremental project spending must not exceed **USD 100.00** over the project lifetime (upgraded from USD 10.00 under Master Project Update V2.0 / `CR-001`, including AI, cloud/storage, security/performance testing, tooling, taxes and fees; alerts at 25/50/75/90% and hard stop at 100%). Paid calls require explicit Product Owner approval and conservative reservation of worst-case cost. Provider alerts are not assumed to enforce a hard cap.
- BR-11: Deletion must cover source documents, parsed content, derived records, vectors and cache entries, with minimal redacted audit records and documented backup expiry. Exact retention periods are open decisions.

## 7. Non-functional requirements

| ID | Requirement | Verification intent |
|---|---|---|
| NFR-01 | Secure authentication, least privilege, ownership, secret handling | Negative authorization and cross-account tests; review storage policies |
| NFR-02 | Safe upload limits, MIME/content checks, parser resource bounds | Malformed files, oversized payloads, prompt injection fixtures |
| NFR-03 | Asynchronous persistent processing with controlled retry | Simulate worker interruption, duplicate delivery, timeout and restart |
| NFR-04 | Transparent error and degraded search states | Provider outage and timeout tests |
| NFR-05 | Versioned, reproducible AI extraction and ranking | Record model, prompt/schema, data, index, configuration and seed |
| NFR-06 | Maintainable module boundaries, documented APIs/migrations | Architecture review, module tests, Flyway migration checks |
| NFR-07 | Accessible responsive English UI | Keyboard access, labeled inputs, status feedback, desktop/mobile viewport tests |
| NFR-08 | Observable operational health and budget | Redacted structured logs, correlation IDs, metrics, cost tracking |
| NFR-09 | Privacy deletion and controlled retention | Deletion propagation tests and backup policy review |
| NFR-10 | Performance and quality targets below | Reproducible benchmark with distinct cache and provider modes |

Security, privacy, CI and tests begin with the first implementation task, not only the hardening phase. Detailed SRS thresholds (file sizes, TTLs, token lifetimes, retry bounds) are deferred to TG-002/003/008 and must be approved before implementation.

## 8. Success metrics (targets, not results)

| Metric | Target / method |
|---|---|
| Synthetic profiles / jobs | 10,000 / 1,000 (advanced evaluation) |
| Keyword Precision@10 | Measure baseline on independent labels |
| Hybrid Precision@10 | >= 0.80, hypothesis to validate on held-out set |
| Recall@10, MRR, nDCG@10 | Report all methods; no invented target |
| Search API p95 latency | <= 250 ms for defined retrieval workload excluding uncached external embedding; report end-to-end separately |
| Sustained search throughput | >= 1,000 requests/minute on specified environment |
| Technical error rate | <= 1% for defined valid workload; exclude intentional validation errors and report separately |
| Duplicate embedding calls | >= 60% reduction versus uncached baseline on fixed repeated-input workload |
| DB query reduction | >= 50% on selected measured APIs versus baseline |
| Backend line coverage | >= 80%, with coverage scope reported; not a replacement for critical scenario tests |
| Duplicate processing prevention | 100% of defined duplicate/recovery test cases yield one logical result |

Use independently labeled relevance judgments, a held-out evaluation set, identical eligibility filters and comparison workload, and document hardware, dataset, duration, concurrency, cache state, provider/model, index settings, baseline, cost and results. No metrics can be presented as achieved before measurement. A missed target is a finding, not grounds to fabricate data.

## 9. Architecture and constraints (approved direction; details pending ADR)

Java 21 / Spring Boot modular monolith, React / TypeScript / Vite, PostgreSQL with pgvector and FTS, Flyway, private object storage, Java-first parsing (PDFBox/POI proposed), durable database-backed processing jobs initially, OpenAI extraction/embeddings behind a provider boundary, Docker Compose and GitHub Actions. Python is for data generation/evaluation unless an independent worker is justified. RabbitMQ, outbox, Redis and monitoring stack are staged. Infrastructure/model versions and embedding dimensions are selected and recorded later; no dependencies installed in TG-001.

Local-first development and reproducible local release. Public deployment is optional and must use a verified free tier; no paid VPS or domain. Paid provider activation and any spending require separate approval. UI and repository technical docs use English; owner communication uses Vietnamese.

## 10. Assumptions, dependencies, open decisions

| Item | State / next decision |
|---|---|
| Audience | General software/IT jobs for initial demo; proposed starting domain, not a permanent restriction |
| Language | English UI and initial evaluation corpus; multilingual retrieval evaluated separately later |
| Synthetic inputs | Generator and independently labeled queries required; no real candidate data |
| Search opt-in | Default private; only synthetic profiles explicitly eligible for demo recruiter retrieval |
| Job lifecycle and application transitions | TG-003 |
| Upload limits, retention, consent, access matrix | TG-002/003/008 |
| Schema, API, embedding text, provider/model/version | TG-005/006/007/009; benchmark actual choices |
| Matching unknown handling / fairness | TG-034/042; no real hiring deployment |
| Local machine and hosting capacity | Verify in Phase 2/8; no purchase yet |
| Cost | Lifetime incremental project budget **USD 100.00** (`CR-001`, raised from historical USD 10.00); see `BUDGET-POLICY.md` v2.0.0; recorded spend USD 0.00; paid dispatch disabled by default |

## 11. TG-001 acceptance and change control

- Product vision, personas, objectives, core journeys and boundaries documented.
- Functional requirements and measurable technical targets documented; targets distinguished from results.
- MVP/advanced/hardening scope in companion document; sequencing and gates in roadmap.
- Java-first architecture direction and security/privacy guardrails consistent with approved plan.
- No source code, dependency installation, repository mutation, API call or deployment.
- Product Owner must review and explicitly accept the three documents. Open decisions above are deliberately deferred; changes after acceptance require a recorded scope decision and version increment.

On 2026-11-29 the Product Owner accepted TG-001 v0.2.0 and subsequently accepted the TG-001 v0.3.0 amendment and TG-002 v0.2.0 requirements baseline. The acceptance log records subsequent task status.

## Budget amendment (v0.3.0 — Historical)

The owner imposed a USD 10 total incremental project cap on 2026-11-29 (retained as historical baseline; superseded by V2.0.0 below).

## Master Project Update V2.0 (`CR-001`, 2026-12-02)

Product Owner **Bùi Võ Duy Vũ** officially upgraded TalentGraph AI to an **Enterprise-oriented AI Recruitment MVP Prototype with Scalable Architecture, Responsible AI and Security by Design**:

1. **Priority Hierarchy:** Correctness/Security/Privacy > Product Quality/Business Value > AI Accuracy/Explainability/Fairness > Reliability/Maintainability > Scalability/Performance > Cost Optimization > Development Speed.
2. **Updated Lifetime Budget Cap (`ADR-013`):** Hard maximum lifetime additional budget raised from `USD 10.00` to **`USD 100.00`** (maximum limit including taxes/fees, NOT a spending target), enforced via forward-only Flyway `V7`, Spring `AiBudgetProperties`, and atomic ledger alerts at **25%, 50%, 75%, 90%** with a **100% hard stop**. Proposed envelopes: AI API & Embeddings (`USD 25`), AI Evaluation (`USD 15`), Cloud & Storage (`USD 10`), Security & Performance Testing (`USD 10`), Development Tooling (`USD 5`), Reserve (`USD 35`). Mock AI (`USD 0.00`) remains default; paid calls still require explicit Product Owner approval.
3. **New MVP Core Feature — Two-Stage CV Screening Pipeline (`ADR-014`, `ADR-015`, `ADR-016`, `FR-24`–`FR-33`):**
   - **Stage 1 (CV Quality Gate — `Resumes`):** Local deterministic file security, Java PDFBox/POI text extraction, readability/empty/non-resume/spam/keyword-stuffing/prompt-injection screening, and privacy-preserving owner-scoped exact SHA-256 + normalized-text + SimHash near-duplicate detection BEFORE any paid AI call. Uncertain, scanned, multilingual (Vietnamese/English), short, junior, or unusually formatted resumes route to `NEEDS_REVIEW` or candidate resubmission — NEVER automatic spam rejection or automatic candidate rejection.
   - **Stage 2 (Talent Matching Engine — `Discovery` + `AI Usage`):** Runs ONLY on `VALID` or human-approved resumes using tiered AI Levels 0–3, job-specific explainable ranking, explicit `UNKNOWN` vs `CONFIRMED_MISSING` attribution, and zero sensitive-attribute ranking.
4. **Enterprise Verification & Standards Alignment:** See [`SRS-V2-ADDENDUM.md`](../requirements/SRS-V2-ADDENDUM.md) (`FR-24`–`FR-33`, ISO/IEC 25010:2023 `NFR-01`–`NFR-14`, OWASP ASVS 5.0 L2 / API / LLM, ISO/IEC 27001:2022, NIST AI RMF, WCAG 2.2 AA), [`ARCHITECTURE-V2-DIAGRAMS.md`](../architecture/ARCHITECTURE-V2-DIAGRAMS.md), and [`CR-001-MASTER-UPDATE-V2.0.md`](../change-requests/CR-001-MASTER-UPDATE-V2.0.md). All **58 task IDs (`TG-001`–`TG-058`)** remain unchanged.

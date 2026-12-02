# TalentGraph AI — Product Roadmap

**Task:** TG-001 | **Version:** `2.0.0` (`CR-001` Master Project Update V2.0; preserves `0.3.0` / `0.2.0`) | **Date:** 2026-12-02 | **Status:** V2.0.0 Authorized by Product Owner; 58 task IDs unchanged

## 1. Delivery approach

Eight phases, sixteen milestones, 58 task IDs. The Product Owner accepted TG-001 v0.3.0, TG-002 v0.2.0, TG-003 v0.1.1, TG-004 v0.1.0 and TG-005 v0.2.0. TG-006 through TG-008 v0.2.0 have also been accepted (Phase 1 10/10 COMPLETE including TG-009 and TG-010; Phase 2 7/7 COMPLETE including TG-011 through TG-017 and Live Demo #1; Phase 3 5/5 COMPLETE including TG-018 through TG-022 and Live Demo #2; Phase 4 1/7 including TG-023 v0.2.0; overall 23/58). The active milestone is M4.1 Document Ingestion (Phase 4), advancing to TG-024 Document Parsing. Recorded lifetime spend is USD 0.00. TG-008 v0.2.0, TG-009 v0.1.0 and TG-010 v0.1.0 received delegated technical acceptance after independent review. Schedule is a planning estimate for one developer using Codex (15–25 hours/week); no dates or results are guaranteed. Overlapping week ranges do not authorize bypassing task gates. MVP is targeted after Phase 5; production is a synthetic portfolio deployment only.

## 2. Master task inventory

Each row states the intended deliverable and gate; a detailed task brief with allowed paths, dependencies, acceptance tests and out-of-scope items must be approved before work. Task IDs remain stable.

### Phase 1 — Product Planning & System Design (weeks 1–2)

| Milestone | Task | Deliverable / acceptance intent |
|---|---|---|
| M1.1 Product Definition | TG-001 PRD & Scope | PRD, MVP scope, roadmap approved |
| M1.1 | TG-002 SRS & User Stories | Traceable functional/non-functional requirements, acceptance scenarios |
| M1.1 | TG-003 Business Rules & Use Cases | Actor permissions, state transitions, edge cases and privacy rules reviewed |
| M1.2 Technical Design | TG-004 System Architecture | Component/module boundaries and deployment diagrams reviewed |
| M1.2 | TG-005 Database Design & ERD | Entities, constraints, ownership, indexes and transactions reviewed |
| M1.2 | TG-006 API Contract | Endpoint contracts, errors, authorization and examples reviewed |
| M1.2 | TG-007 AI Pipeline Design | Extraction schema, evidence, embedding/versioning and failure design |
| M1.2 | TG-008 Security & Privacy Design | Threat model, access matrix, retention/deletion, AI budget and data controls |
| M1.2 | TG-009 ADRs | Approved decisions and alternatives recorded |
| M1.2 | TG-010 UI/UX with Figma (Stitch optional) | Design system, approved screens and responsive user flows |

Gate: Approved requirements, architecture, security, data/API contracts and UI flows. No implementation before approval.

### Phase 2 — Project Foundation (weeks 2–3)

| Milestone | Task | Deliverable / acceptance intent |
|---|---|---|
| M2.1 Repository & Environment | TG-011 Repository & AGENTS.md | Repository rules, safe Git workflow and initial docs |
| M2.1 | TG-012 Spring Boot Setup | Reproducible backend build and health test |
| M2.1 | TG-013 React Setup | Reproducible frontend build |
| M2.1 | TG-014 PostgreSQL, pgvector & Flyway | Reproducible database startup and migrations |
| M2.1 | TG-015 Docker Compose | Local environment starts with documented configuration |
| M2.2 Security & CI | TG-016 Authentication & RBAC | Role/ownership and negative access tests |
| M2.2 | TG-017 CI Pipeline | Build/test checks pass; paid AI disabled |

Gate: Reproducible local foundation, secure configuration and CI.

### Phase 3 — Core Recruitment Platform (weeks 3–4)

| Milestone | Task | Deliverable / acceptance intent |
|---|---|---|
| M3.1 Core Domain | TG-018 Candidate & Recruiter Profiles | Profile CRUD, ownership, privacy and minimal admin account controls |
| M3.1 | TG-019 Company & Job Management | Company membership, job lifecycle and admin moderation |
| M3.1 | TG-020 Job Applications | Save/apply/track flows with duplicate handling |
| M3.2 Product UI | TG-021 Recruitment Pipeline | Manual synthetic shortlist and application transitions |
| M3.2 | TG-022 Candidate & Recruiter Dashboards | Usable responsive core flows and basic dashboards |

Gate: Synthetic candidate applies to published job; authorized recruiter manually manages application.

### Phase 4 — Resume Processing & AI (weeks 5–6)

| Milestone | Task | Deliverable / acceptance intent |
|---|---|---|
| M4.1 Document Ingestion | TG-023 Resume Upload & Storage | Private safe upload, ownership and deletion |
| M4.1 | TG-024 Document Parsing | Java PDF/DOCX text parsing + Stage 1 CV Quality Gate (readability, spam/stuffing/prompt-injection, owner-scoped SHA-256 + normalized-text + SimHash duplicate detection, P2 scan-only policy) |
| M4.1 | TG-025 Persistent Processing Jobs | Durable async worker, bounded retry, recovery, orthogonal `cv_screening_result` state machine, human review queue & candidate resubmission UI |
| M4.2 AI Extraction | TG-026 AI Provider Integration | Tiered AI Provider Strategy (Levels 0–3), mock default (`USD 0.00`), Stage 1 eligibility gate & fail-closed budget guard |
| M4.2 | TG-027 Structured Outputs & Validation | Validated evidence-backed Stage 2 extraction, quote-to-code-point resolver, injection/unknown handling, `C4` Evidence Inspector + screening UI |
| M4.2 | TG-028 Skill Normalization | Versioned alias rules, original terms retained |
| M4.2 | TG-029 AI Usage Tracking | Atomic USD 100.00 usage/reservation ledger, 25/50/75/90% alerts & 100% hard stop, cost-per-resume & Stage 1 screening telemetry, Admin UI + Live Phase 4 Demo #3 |

Gate: Resume ingestion-to-extraction works, failure cases tested, no sensitive inputs or unapproved paid calls.

### Phase 5 — Search & Recommendation (weeks 6–7)

| Milestone | Task | Deliverable / acceptance intent |
|---|---|---|
| M5.1 Search Engine | TG-030 Keyword Search Baseline | FTS, authorization filters and deterministic fixtures |
| M5.1 | TG-031 Embedding Generation | Versioned embeddings, redacted input and invalidation |
| M5.1 | TG-032 Semantic Search | pgvector retrieval on eligible synthetic corpus |
| M5.1 | TG-033 Hybrid Search & RRF | Deterministic fusion, tie-break and keyword fallback |
| M5.2 Matching | TG-034 Matching Engine | Candidate-facing fit components and synthetic-only research scoring |
| M5.2 | TG-035 Explainable Score | Evidence, unknowns and limitations shown clearly |
| M5.2 | TG-036 Job Recommendation & Skill Gap | Candidate UI and integrated MVP acceptance |

Gate: MVP scope checklist passes, including security, deletion and critical failure cases. No full benchmark claim yet.

### Phase 6 — Data Engineering & Evaluation (weeks 8–10)

| Milestone | Task | Deliverable / acceptance intent |
|---|---|---|
| M6.1 Dataset Engineering | TG-037 Synthetic Data Generator | Reproducible 10,000 profiles and 1,000 jobs target |
| M6.1 | TG-038 Skill Taxonomy | Versioned synonyms and normalization evidence |
| M6.1 | TG-039 Labeled Evaluation Dataset | Independent relevance labels and held-out split |
| M6.2 Ranking Evaluation | TG-040 Search Quality Metrics | Verified Precision/Recall/MRR/nDCG calculations |
| M6.2 | TG-041 Ranking & Model Experiments | Comparable baseline/semantic/hybrid experiments |
| M6.2 | TG-042 Weight Calibration & Fairness | Calibration on development set; held-out and synthetic fairness review |
| M6.2 | TG-043 Evaluation Report | Reproducible results, failures and limitations |

Gate: Independent evaluation and documented measured outcomes, including missed targets.

### Phase 7 — Performance, Reliability & Security (weeks 10–13)

| Milestone | Task | Deliverable / acceptance intent |
|---|---|---|
| M7.1 Optimization | TG-044 RabbitMQ, Retry & DLQ | Broker integration, failure/retry tests; retain durable job state |
| M7.1 | TG-045 Transactional Outbox & Recovery | Atomic event persistence, duplicate/restart tests |
| M7.1 | TG-046 Redis & Embedding Deduplication | Scoped cache, invalidation and cost comparison |
| M7.1 | TG-047 DB & Vector Index Optimization | EXPLAIN ANALYZE and index benchmarks |
| M7.2 Production Readiness | TG-048 Security Hardening | Threat model review and security regression tests |
| M7.2 | TG-049 Automated Test Suite | Critical scenarios and measured coverage |
| M7.2 | TG-050 Load Testing & Benchmark | Reproducible latency/throughput/error reports |
| M7.2 | TG-051 Prometheus & Grafana | Operational metrics and redacted observability |

Gate: Security/reliability review and measured benchmark report; unresolved critical defects block release.

### Phase 8 — Production Deployment & Portfolio (weeks 13–16)

| Milestone | Task | Deliverable / acceptance intent |
|---|---|---|
| M8.1 Deployment | TG-052 Production Docker & Nginx | Secure production configuration and smoke tests |
| M8.1 | TG-053 Budget-Constrained Demo Deployment | Reproducible local demo; optional approved verified free-tier public demo with TLS and synthetic-only controls; no paid VPS/domain |
| M8.1 | TG-054 CI/CD, Backup & Rollback | Restore and rollback verified; release approvals |
| M8.2 Portfolio | TG-055 Technical Documentation | Updated architecture, ERD, ADR, APIs, evaluation and benchmarks |
| M8.2 | TG-056 README & Demo Video | Reproducible startup and honest demo |
| M8.2 | TG-057 CV Bullet Points | Claims trace to actual measured evidence |
| M8.2 | TG-058 Interview Preparation | Explain design tradeoffs, failure modes and metrics |

Gate: Reproducible approved local synthetic demo (or optional verified free-tier deployment), portfolio evidence, and owner acceptance. Production real recruitment is not authorized.

## 3. Team workflow

### Product Demo & Feedback

| Existing checkpoint | Experience presented to the Product Owner |
|---|---|
| TG-010 | Share an interactive Figma prototype. The owner tries the agreed user journeys and requests revisions before frontend implementation. Present the approved revisions for design sign-off. |
| TG-017 | Start the local foundation and demonstrate the available UI and access flows within foundation scope. |
| TG-022 | Demonstrate candidate and recruiter journeys across jobs, applications and dashboards. |
| TG-029 | Demonstrate a synthetic resume upload, processing status, extraction evidence and the authorized usage view with mock AI. |
| TG-036 | Demonstrate integrated MVP search, fallback, recommendations and skill gaps with synthetic fixtures. |
| Final product completion | Let the owner exercise the released portfolio journeys against the approved scope and record final feedback. |

From TG-017 onward, each completed group of UI functions also triggers a hands-on local demo between checkpoints. Verify and share the working local URL, supply synthetic demo account access privately when needed and give the owner time to try the interface. Capture natural-language feedback, assess scope, technical impact and cost, implement approved revisions, then demonstrate them again. Record version, feedback disposition and the owner's acceptance decision. Markdown supports the hands-on review. These checkpoints use the existing 58 task IDs and the **USD 100.00** lifetime ceiling (`CR-001`, raised from historical USD 10.00; current spend USD 0.00). Adding this policy grants no task transition or purchase.

| Role | Responsibility |
|---|---|
| Product Owner (Bùi Võ Duy Vũ) | Approve scope, decisions, costs, task completion and release; understand and demonstrate accepted work |
| Antigravity (Gemini 4 Hydrogen Extra) | Technical leadership, planning, versioned task briefs, architecture review, independent QA and review reports |
| Codex | Execute approved work, verify outcomes, fix findings and maintain official project documents, handoffs, demos and knowledge transfer |
| Figma | Primary design workspace; design system, flows, prototypes and handoff at TG-010 |
| Google Stitch | Optional design aid |
| GitHub | Versioned source/docs, issues, branches, PRs and CI evidence after TG-011 |

No multi-agent orchestrator or extra task IDs. After each substantial task, explain the actual implementation, alternatives, failure handling, evidence and interview questions to the owner; maintain the two existing Google Docs. A portfolio target is not a claim of achieved seniority.

Task states: PLANNED → READY (owner approves brief) → IN_PROGRESS → IN_REVIEW → ACCEPTED (owner approval). BLOCKED or CHANGES_REQUESTED may interrupt work; resume only when resolved. No next task before current acceptance. No merge, paid API activation or deployment without explicit scope/approval. No fabricated tests or results.

Task brief: ID, objective, dependencies, allowed files/modules, out-of-scope items, deliverables, acceptance criteria, tests, reporting and Git boundaries. Completion report: changed files, executed commands, actual results, evidence, unresolved defects/risks and next recommendation. For documentation-only tasks, review content and consistency instead of claiming software test success.

## 4. Progress and decision log

- Owner approved initial TalentGraph AI direction: local-first, Java-first modular monolith, English UI, OpenAI provider, PostgreSQL FTS/pgvector, synthetic data, initial $10 AI budget (historical; superseded by the lifetime project cap).
- Historical: TG-001 documents drafted; Product Owner acceptance subsequently received. No code, tests, repository creation, deployment or API calls performed.
- v0.2.0: Record SE internship portfolio goal, junior-level engineering quality target, ChatGPT as sole contact, Figma-first design and knowledge transfer. No task IDs or release boundaries changed.
- Historical checkpoint: TG-001 v0.2.0 accepted on 2026-11-29. TG-002 remains in review; next is TG-003 only after TG-002 acceptance. Detailed SRS, business rules, model choices, thresholds and architecture decisions remain pending.
- Optional advanced scope requires explicit change control; do not silently add tasks or change the 58-task inventory.

- v0.3.0: Owner imposed USD 10 total incremental lifetime spending cap. See BUDGET-POLICY.md. No new task IDs. Paid hosting replaced with a reproducible local release or verified free-tier optional deployment.

## Current governance amendment

Full Autonomous Development — Final Acceptance Only. Intermediate demo rows retain their technical evidence obligations (`TG-017` Demo #1 DONE, `TG-022` Demo #2 DONE, `TG-029` Demo #3 PLANNED, `TG-036` Demo #4 PLANNED). The owner approved the TG-010 Premium Redesign. **Master Project Update V2.0 (`CR-001`, 2026-12-02)** raised the hard lifetime project cap from USD 10.00 to **USD 100.00** (with 25/50/75/90% alerts & 100% hard stop), added the **Two-Stage CV Screening Pipeline** into Phases 4–6 (`TG-024`–`TG-043`, `TG-048`, `TG-051`), and aligned enterprise standards without changing the 58 task IDs (`TG-001`–`TG-058`). TG-058 remains the sole final Product Owner acceptance gate.

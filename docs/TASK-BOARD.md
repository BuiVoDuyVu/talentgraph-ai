# Task board

Snapshot on 2026-12-24. Full Autonomous Development — Final Acceptance Only. **46/58 ACCEPTED**, **Phase 7 3/8**, **M7.1 3/4**, **Phase 6 7/7 COMPLETE (Phase 6 Gate PASSED)**, **M6.2 4/4 COMPLETE**, M6.1 3/3 COMPLETE, Phase 5 7/7 COMPLETE (MVP Gate PASSED), M5.1 4/4 COMPLETE, M5.2 3/3 COMPLETE, Phase 4 7/7 COMPLETE, M4.2 4/4 COMPLETE, Phase 3 5/5 COMPLETE, Phase 2 7/7 COMPLETE, Phase 1 10/10 COMPLETE. The [roadmap](product/PRODUCT-ROADMAP.md) defines scope and the [acceptance log](product/ACCEPTANCE-LOG.md) records decisions.

TG-046 v0.2.0 Redis & Embedding Deduplication received delegated technical acceptance on 2026-12-24 after Antigravity's independent Round 2 `REVIEW_PASS` (`8/8` `SEC-STD-001` dimensions passed, `6/6` Round 1 findings closed, `0` open findings, exact 40-file `raw_digest` `8777a7908ca8c75586f89fd2cada1711ccdfc3e38cd2377128864565d0c68778`). Independent checks verified 620/620 unit and MockMvc tests, 122/122 host PG18 tests, 12/12 live RabbitMQ tests, 8/8 live Redis tests (`60 -> 4` embedding calls, 93.3333% reduction, USD 0.000000 settled), 75/75 frontend tests, NFR-08 across all four logs, Trivy 0.76.2 and Gitleaks (`0` leaks). Mock AI remains the default, paid dispatch is disabled, and cumulative spend remains **USD 0.00 / USD 20.00**. [Round 2 review](coordination/tasks/TG-046/REVIEW-REPORT.md) · [Remediation and measurements](coordination/tasks/TG-046/IMPLEMENTATION-REPORT.md) · [Interview notes](coordination/tasks/TG-046/INTERVIEW-NOTES.md)

TG-045 v0.2.1 Transactional Outbox & Recovery received delegated technical acceptance on 2026-12-24. Antigravity issued independent Round 3 `REVIEW_PASS` with 8/8 SEC-STD-001 dimensions passed, 4/4 findings closed and zero open findings. Cumulative spend is **USD 0.00 / USD 20.00**. Mock AI remains the default and paid dispatch is disabled. [Implementation evidence](coordination/tasks/TG-045/IMPLEMENTATION-REPORT.md), [independent review](coordination/tasks/TG-045/REVIEW-REPORT.md) and [interview notes](coordination/tasks/TG-045/INTERVIEW-NOTES.md)

TG-044 v0.2.0 RabbitMQ, Retry & DLQ received delegated technical acceptance on 2026-12-23. Antigravity issued independent Round 2 `REVIEW_PASS` with 8/8 SEC-STD-001 dimensions passed, 4/4 Round 1 findings closed and zero open findings. Cumulative spend is **USD 0.00 / USD 20.00**. [Implementation evidence](coordination/tasks/TG-044/IMPLEMENTATION-REPORT.md), [independent review](coordination/tasks/TG-044/REVIEW-REPORT.md) and [interview notes](coordination/tasks/TG-044/INTERVIEW-NOTES.md)

TG-043 v0.2.0 received delegated technical acceptance on 2026-12-22. Antigravity issued independent Round 2 `REVIEW_PASS` with 8/8 SEC-STD-001 dimensions passed, 4/4 findings closed and zero open findings. Cumulative spend is **USD 0.00 / USD 20.00**. [Evaluation report](evaluation/EVALUATION-REPORT.md) and [independent review](coordination/tasks/TG-043/REVIEW-REPORT.md)

TG-027 v0.2.1 received delegated technical acceptance after independent Round 3 REVIEW_PASS. Recorded cumulative spend is USD 0.00.

CR-002 v0.2.0 received delegated technical acceptance on 2026-12-10 after independent Round 2 REVIEW_PASS. Baseline V2.1.0 applies the USD 20.00 lifetime ceiling through Flyway V8 and SEC-STD-001. TG-028 v0.2.0 received delegated technical acceptance on 2026-12-10 after independent Round 2 REVIEW_PASS. [CR-002 specification](change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md) · [TG-028 review](coordination/tasks/TG-028/REVIEW-REPORT.md)

TG-029 v0.2.0 received delegated technical acceptance on 2026-12-11 after Antigravity's Round 2 SEC-STD-001 REVIEW_PASS and independently verified Live Phase 4 Demo #3. Cumulative spend is USD 0.00. [TG-029 review](coordination/tasks/TG-029/REVIEW-REPORT.md) · [Demo #3 evidence](coordination/tasks/TG-029/DEMO-3-EVIDENCE.md)

TG-030 v0.2.0 Keyword Search Baseline is ACCEPTED after Antigravity's independent Round 2 SEC-STD-001 REVIEW_PASS. Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-030 independent review](coordination/tasks/TG-030/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-030/IMPLEMENTATION-REPORT.md)

TG-031 v0.2.0 Embedding Generation is ACCEPTED after Antigravity's independent Round 2 SEC-STD-001 REVIEW_PASS. Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-031 independent review](coordination/tasks/TG-031/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-031/IMPLEMENTATION-REPORT.md)

TG-032 v0.2.0 Semantic Search is ACCEPTED after isolated Round 2 SEC-STD-001 REVIEW_PASS (completed under PO Option 2 after Codex reached its weekly quota mid-handoff). Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-032 independent review](coordination/tasks/TG-032/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-032/IMPLEMENTATION-REPORT.md)

TG-033 v0.1.0 Hybrid Search & RRF is ACCEPTED after isolated Round 1 SEC-STD-001 REVIEW_PASS (`M5.1` COMPLETE, implemented under PO Option 2 during Codex quota cooldown). Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-033 independent review](coordination/tasks/TG-033/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-033/IMPLEMENTATION-REPORT.md)

TG-034 v0.2.0 Matching Engine is ACCEPTED after isolated Round 2 SEC-STD-001 REVIEW_PASS (`M5.2` 1/3, implemented under PO Option 2 during Codex quota cooldown). Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-034 independent review](coordination/tasks/TG-034/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-034/IMPLEMENTATION-REPORT.md)

TG-035 v0.1.0 Explainable Score is ACCEPTED after isolated Round 1 SEC-STD-001 REVIEW_PASS (`M5.2` 2/3, implemented under PO Option 2 during Codex quota cooldown). Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-035 independent review](coordination/tasks/TG-035/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-035/IMPLEMENTATION-REPORT.md)

TG-036 v0.2.1 Job Recommendation, Skill Gap & Discovery UI (`C5`/`C6`/`R3`) + Live MVP Demo #4 is ACCEPTED after isolated Round 3 SEC-STD-001 REVIEW_PASS (`8/8` `SEC-STD-001` PASS) and host-verified Live MVP Demo #4 (`M5.2` 3/3 COMPLETE, **Phase 5 7/7 COMPLETE — MVP Gate PASSED**, implemented under PO Option 2 during Codex quota cooldown). Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-036 independent review](coordination/tasks/TG-036/REVIEW-REPORT.md) · [Demo #4 evidence](coordination/tasks/TG-036/DEMO-4-EVIDENCE.md) · [Implementation report](coordination/tasks/TG-036/IMPLEMENTATION-REPORT.md)

TG-037 v0.2.1 Reproducible Synthetic Data Generator (`10,000` profiles / `1,000` jobs + `FR-33` 15-category CV corpus) is ACCEPTED after isolated Round 3 SEC-STD-001 REVIEW_PASS (`8/8` `SEC-STD-001` PASS, `M6.1` 1/3, Phase 6 1/7, implemented under PO Option 2 during Codex quota cooldown). Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-037 independent review](coordination/tasks/TG-037/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-037/IMPLEMENTATION-REPORT.md)

TG-038 v0.2.0 Versioned Skill Taxonomy (`eval-1`, `80` skills, `252` keys, `120`-case normalization evidence) is ACCEPTED after isolated Round 2 SEC-STD-001 REVIEW_PASS (`8/8` `SEC-STD-001` PASS, `M6.1` 2/3, Phase 6 2/7, implemented under PO Option 2 during Codex quota cooldown). Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-038 independent review](coordination/tasks/TG-038/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-038/IMPLEMENTATION-REPORT.md)

TG-039 v0.2.1 Labeled Evaluation Dataset (`48` curated queries, independent `0/1/2/3` qrels, `15`-category `V7` CV evaluation labels, fail-closed `14`-check zero-leakage & manifest parity auditor) is ACCEPTED after isolated Round 3 SEC-STD-001 REVIEW_PASS (`8/8` `SEC-STD-001` PASS, **`M6.1` 3/3 COMPLETE**, Phase 6 3/7, implemented under PO Option 2 during Codex quota cooldown). Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-039 independent review](coordination/tasks/TG-039/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-039/IMPLEMENTATION-REPORT.md)

TG-040 v0.2.0 Search Quality Metrics & Stage 1 Screening Evaluator (`Precision@K`, `Recall@K`, `MRR`, graded `nDCG@K`, 8×8 `V7` confusion matrix, `FR-26` spam FP, Wilson & O(1)-memory Lentz exact Clopper–Pearson 95% CIs) is ACCEPTED after isolated Round 2 SEC-STD-001 REVIEW_PASS (`8/8` `SEC-STD-001` PASS, `M6.2` 1/4, Phase 6 4/7, implemented under PO Option 2 during Codex quota cooldown). Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-040 independent review](coordination/tasks/TG-040/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-040/IMPLEMENTATION-REPORT.md)

TG-041 v0.2.0 Ranking & Model Experiments + Stage 1 Quality-Gate Ablation (12 comparable Keyword/Semantic/Hybrid RRF `k = 20..100` configurations on `10k/1k` `held_out`, honest `PRD.md` hypothesis check, Without-vs-With Stage 1 `FR-33` ablation blocking `14/14` prompt injections and avoiding `40.00%` Stage 2 calls / `38.44%` modeled spend at `0.00%` legitimate FPR) is ACCEPTED after isolated Round 2 SEC-STD-001 REVIEW_PASS (`7cc936cc`, `5/5` Round 1 findings closed, `8/8` `SEC-STD-001` PASS, `M6.2` 2/4, Phase 6 5/7, implemented under PO Option 2 prior to clean Codex handover for `TG-042`). Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [TG-041 independent review](coordination/tasks/TG-041/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-041/IMPLEMENTATION-REPORT.md)

TG-042 v0.2.0 Weight Calibration & Fairness received delegated technical acceptance on 2026-12-19 after Antigravity's independent Round 2 SEC-STD-001 `REVIEW_PASS` on the exact seven-file fingerprint. The review verified all five Round 1 findings closed, 8/8 SEC-STD-001 dimensions passed, 47/47 evaluation tests passed, and Small and Full JSON reproduced byte for byte. Accepted progress is 42/58, Phase 6 6/7 and M6.2 3/4. Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [Independent review](coordination/tasks/TG-042/REVIEW-REPORT.md) · [Implementation report](coordination/tasks/TG-042/IMPLEMENTATION-REPORT.md)

## TG-005 Database Design and ERD

Round 1 requested changes to v0.1.0. Brief v1.0.0 and revision to v0.2.0 are approved. The owner confirmed D1 and D2. Antigravity issued REVIEW_PASS for v0.2.0 in round 2. The workflow is AWAITING_OWNER_ACCEPTANCE. The section below records the earlier approved plan. The [handoff status](coordination/WORKFLOW-STATUS.md) records the current independent-review handoff.

**ACCEPTED.** The Product Owner accepted the [v0.2.0 database design](architecture/DATABASE-DESIGN.md) after round 2. Milestone M1.2. Inputs are TG-001 v0.3.0, TG-002 v0.2.0, TG-003 v0.1.1 and the accepted [TG-004 architecture](architecture/SYSTEM-ARCHITECTURE.md). Estimated incremental cost USD 0.

| Work after approval | Acceptance evidence |
|---|---|
| Model the MVP data | Deliver a logical ERD and entity dictionary covering identity, profiles, companies/jobs/applications, private document references, durable processing, discovery, administrative audit and the usage ledger. Assign each entity one write owner within the seven accepted modules. Show cardinality, optionality, primary and foreign keys, uniqueness, version and deletion behavior. Trace all 20 MVP FRs, allowing read-only requirements to reuse existing entities. |
| Define integrity and transaction boundaries | For duplicate application versus job closure, stale recruiter writes, claim expiry versus deletion and concurrent AI reservations/settlements, identify the authoritative rows, constraints, serialization or revision checks, commit boundary and expected retry outcome. Separate row-level checks from cross-row invariants that require a transaction. |
| Design reads and indexes | Map candidate/company-scoped views, job claims, keyword search and eligible vector retrieval to query shapes and proposed indexes. Explain write/storage costs and identify choices that need later measurements. Include content/model version compatibility and permission rechecks. |
| Review privacy and lifecycle | Trace each private source to its object reference, suggestions, projections, vectors and cleanup state. Distinguish immediate access revocation, retryable physical purge and minimal audit/financial records. Verify opt-out preserves only the accepted application workflow fields. |
| Cross-check and submit | Compare ERD edges against keys and dictionary entries. Walk concurrent outcomes against TG-003, verify module ownership against TG-004, review links and record remaining decisions with their roadmap tasks. Submit as IN_REVIEW for separate owner acceptance. |

**Output and scope.** Produce one English document at `docs/architecture/DATABASE-DESIGN.md` containing the ERD, dictionary, constraint/transaction and query/index rationale. Update existing tracking and knowledge documents. Keep executable DDL, Flyway migrations and database startup at TG-014. TG-006 owns API contracts, TG-007 owns embedding/model parameters and TG-008 owns retention periods and detailed security design. Keep optional FR-21 through FR-23 deferred. This brief covers documentation and design checks only.

## TG-004 System Architecture

**ACCEPTED.** The Product Owner accepted [architecture v0.1.0](architecture/SYSTEM-ARCHITECTURE.md) and its three decisions. Milestone M1.2. Dependencies met: TG-001 v0.3.0, TG-002 v0.2.0 and TG-003 v0.1.1. Estimated incremental cost USD 0. The objective is to show how the approved modular monolith delivers the accepted behavior and how a developer can run the planned topology locally.

| Work after approval | Deliverable and acceptance check |
|---|---|
| Define system context and responsibilities | Identify actors, trust boundaries and external dependencies. Map each MVP FR to a responsible module. Specify which module owns each write and which consumers use its interface. Keep FR-21 through FR-23 deferred. |
| Draw component and local deployment views | Label dependencies and execution boundaries for the React client, Spring Boot modules and worker, PostgreSQL with FTS/pgvector, private object storage and provider adapter. Show local mock mode and the optional gated provider path. Mark later RabbitMQ, Redis and monitoring milestones separately. |
| Walk critical flows end to end | Trace job closure versus a retried application, resume processing versus deletion or claim expiry, eligible hybrid search with keyword fallback, and a provider timeout with outstanding budget reservation. Identify authorization checks, transaction boundaries, durable state and observable failure outcomes in each relevant flow. |
| Review trade-offs and handoffs | Explain why the approved local design and durable jobs fit the MVP. Review module names and arrows across diagrams, trace data ownership and compare each walkthrough to the accepted use cases and state transitions. Record unresolved decisions with downstream task owners. |

**Output and allowed changes.** Produce one English document at `docs/architecture/SYSTEM-ARCHITECTURE.md` with embedded diagrams, traceability and trade-offs. Update the task board, logs, reporting and interview notes as needed. Keep detailed ERD, API contracts, AI pipeline parameters, security design and ADRs with TG-005 through TG-009. No source, Git setup, infrastructure installation, deployment or paid API calls.

**Review gate.** Verify diagram readability and links, coverage of all 20 MVP FRs, agreement with the TG-003 permission and lifecycle rules, and explicit ownership of every critical write. Document findings and corrections. Submit the architecture for separate owner acceptance as IN_REVIEW.

## TG-003 review plan

**Review plan approved and executed on 2026-11-29.** The Product Owner accepted the corrected v0.1.1 submission on the same date. See the [review evidence](CHANGE-LOG.md#tg-003-review-evidence). Inputs are the accepted TG-001 v0.3.0 product baseline and TG-002 v0.2.0 requirements. The five submitted documents already exist under requirements/. Review and correct those documents within TG-003. Record evidence in the change log and submit issues affecting scope to the owner.

1. Walk all 13 business areas against the SRS. Check each rule and use case for a unique ID, related FR, actors, preconditions, main/alternative/exception flows, postconditions, validation, authorization and observable acceptance criteria.
2. Compare the job, resume processing and application transition tables with the use cases. Walk valid edges, rejected edges, terminal states, replay, concurrent submission and closure, stale stage writes and deletion during processing. Require one consistent outcome for each ordering.
3. Walk the permission matrix by role and resource owner. Check foreign companies, direct identifiers, opt-out after shortlisting, disabled accounts, deleted resumes, and the distinction between an existing application and discovery access.
4. Trace each MVP FR to its story, scenarios, rule and use case. Verify the 23 FR, 10 NFR, 23 stories and 46 scenarios. Keep FR-21 through FR-23 deferred. Check paid dispatch against both budget limits, ambiguous billing and duplicate settlement.
5. Resolve in-scope discrepancies, record document-level results and limitations, present alternatives and request explicit TG-003 acceptance. Success requires all five artifacts to agree, no unresolved scope or critical privacy, authorization or budget conflict, and zero incremental cost. Exclude source code, Git initialization, system setup, live provider experiments and TG-004.


## Phase 1 — Product Planning & System Design

| Milestone | ID | Task | Status |
|---|---|---|---|
| M1.1 | TG-001 | PRD & Scope | ACCEPTED |
| M1.1 | TG-002 | SRS & User Stories | ACCEPTED |
| M1.1 | TG-003 | Business Rules & Use Cases | ACCEPTED |
| M1.2 | TG-004 | System Architecture | ACCEPTED |
| M1.2 | TG-005 | Database Design & ERD | ACCEPTED |
| M1.2 | TG-006 | API Contract | ACCEPTED |
| M1.2 | TG-007 | AI Pipeline Design | ACCEPTED |
| M1.2 | TG-008 | Security & Privacy Design | ACCEPTED |
| M1.2 | TG-009 | ADRs | ACCEPTED |
| M1.2 | TG-010 | UI/UX with Figma (Stitch optional) | ACCEPTED |

## Phase 2 — Project Foundation

| Milestone | ID | Task | Status |
|---|---|---|---|
| M2.1 | TG-011 | Repository & AGENTS.md | ACCEPTED |
| M2.1 | TG-012 | Spring Boot Setup | ACCEPTED |
| M2.1 | TG-013 | React Setup | ACCEPTED |
| M2.1 | TG-014 | PostgreSQL, pgvector & Flyway | ACCEPTED |
| M2.1 | TG-015 | Docker Compose | ACCEPTED |
| M2.2 | TG-016 | Authentication & RBAC | ACCEPTED |
| M2.2 | TG-017 | CI Pipeline | ACCEPTED |

## Phase 3 — Core Recruitment Platform

| Milestone | ID | Task | Status |
|---|---|---|---|
| M3.1 | TG-018 | Candidate & Recruiter Profiles | ACCEPTED |
| M3.1 | TG-019 | Company & Job Management | ACCEPTED |
| M3.1 | TG-020 | Job Applications | ACCEPTED |
| M3.2 | TG-021 | Recruitment Pipeline | ACCEPTED |
| M3.2 | TG-022 | Candidate & Recruiter Dashboards | ACCEPTED |

## Phase 4 — Resume Processing & AI

| Milestone | ID | Task | Status |
|---|---|---|---|
| M4.1 | TG-023 | Resume Upload & Storage | ACCEPTED |
| M4.1 | TG-024 | Document Parsing | ACCEPTED |
| M4.1 | TG-025 | Persistent Processing Jobs | ACCEPTED |
| M4.2 | TG-026 | AI Provider Integration | ACCEPTED |
| M4.2 | TG-027 | Structured Outputs & Validation | ACCEPTED |
| M4.2 | TG-028 | Skill Normalization | ACCEPTED |
| M4.2 | TG-029 | AI Usage Tracking | ACCEPTED |

## Phase 5 — Search & Recommendation

| Milestone | ID | Task | Status |
|---|---|---|---|
| M5.1 | TG-030 | Keyword Search Baseline | ACCEPTED |
| M5.1 | TG-031 | Embedding Generation | ACCEPTED |
| M5.1 | TG-032 | Semantic Search | ACCEPTED |
| M5.1 | TG-033 | Hybrid Search & RRF | ACCEPTED |
| M5.2 | TG-034 | Matching Engine | ACCEPTED |
| M5.2 | TG-035 | Explainable Score | ACCEPTED |
| M5.2 | TG-036 | Job Recommendation & Skill Gap | ACCEPTED |

## Phase 6 — Data Engineering & Evaluation

| Milestone | ID | Task | Status |
|---|---|---|---|
| M6.1 | TG-037 | Synthetic Data Generator | ACCEPTED |
| M6.1 | TG-038 | Skill Taxonomy | ACCEPTED |
| M6.1 | TG-039 | Labeled Evaluation Dataset | ACCEPTED |
| M6.2 | TG-040 | Search Quality Metrics | ACCEPTED |
| M6.2 | TG-041 | Ranking & Model Experiments | ACCEPTED |
| M6.2 | TG-042 | Weight Calibration & Fairness | ACCEPTED |
| M6.2 | TG-043 | Evaluation Report | ACCEPTED |

## Phase 7 — Performance, Reliability & Security

| Milestone | ID | Task | Status |
|---|---|---|---|
| M7.1 | TG-044 | RabbitMQ, Retry & DLQ | ACCEPTED |
| M7.1 | TG-045 | Transactional Outbox & Recovery | ACCEPTED |
| M7.1 | TG-046 | Redis & Embedding Deduplication | ACCEPTED |
| M7.1 | TG-047 | DB & Vector Index Optimization | PLANNED |
| M7.2 | TG-048 | Security Hardening | PLANNED |
| M7.2 | TG-049 | Automated Test Suite | PLANNED |
| M7.2 | TG-050 | Load Testing & Benchmark | PLANNED |
| M7.2 | TG-051 | Prometheus & Grafana | PLANNED |

## Phase 8 — Production Deployment & Portfolio

| Milestone | ID | Task | Status |
|---|---|---|---|
| M8.1 | TG-052 | Production Docker & Nginx | PLANNED |
| M8.1 | TG-053 | Budget-Constrained Demo Deployment | PLANNED |
| M8.1 | TG-054 | CI/CD, Backup & Rollback | PLANNED |
| M8.2 | TG-055 | Technical Documentation | PLANNED |
| M8.2 | TG-056 | README & Demo Video | PLANNED |
| M8.2 | TG-057 | CV Bullet Points | PLANNED |
| M8.2 | TG-058 | Interview Preparation | PLANNED |

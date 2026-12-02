# TalentGraph AI — MVP Scope

**Task:** TG-001 | **Version:** `2.0.0` (`CR-001` Master Project Update V2.0; preserves `0.3.0` / `0.2.0`) | **Date:** 2026-12-02 | **Status:** V2.0.0 Authorized by Product Owner; TG-001 v0.3.0 & v0.2.0 acceptance retained

## 1. Release goal

Demonstrate an end-to-end workflow using only synthetic resumes and jobs: candidate uploads a resume, processing extracts evidence, candidate discovers relevant jobs with explanations, applies, and demo recruiter reviews simulated applications and searches eligible fictional profiles. Admin can moderate and inspect processing/usage. No real hiring decisions.

## 2. MVP must-have scope

| Area | Included | Acceptance boundary | Task(s) |
|---|---|---|---|
| Foundation | Java 21 Spring Boot, React TS, PostgreSQL/pgvector, Flyway, Docker Compose, CI | Local reproducible start and migration; CI checks | TG-011–017 |
| Access | Authentication, JWT/RBAC, ownership/company checks, candidate/recruiter/admin | Negative access tests; private by default | TG-016–019 |
| Recruitment | Profiles, companies, jobs, search/browse, saved jobs, applications, manual workflow and basic dashboards | Candidate applies to open job; authorized recruiter records simulated status | TG-018–022 |
| Document ingestion & Stage 1 CV Quality Gate (`CR-001`) | Private object storage, text PDF/DOCX, safe parsing, local deterministic Stage 1 CV Quality Gate (spam, keyword stuffing, prompt injection, readability), privacy-preserving owner-scoped SHA-256 + normalized-text + SimHash duplicate detection, durable processing & human review queue | Valid/approved documents proceed to Stage 2; invalid/uncertain/duplicate/spam documents blocked from paid AI safely without auto-rejecting candidates | TG-023–025 |
| AI extraction & Tiered Strategy (`CR-001`) | Tiered AI strategy (Levels 0–3), mock default, Stage 1 eligibility gate, structured validation, quote-to-offset evidence, skill normalization, USD 100 atomic ledger with 25/50/75/90/100% alerts | Mock CI (`USD 0.00`); gated synthetic experiments only; unsupported facts remain unknown | TG-026–029 |
| Search | FTS, embeddings, pgvector, semantic retrieval, RRF, scoped metadata filters and keyword fallback | Three retrieval modes testable on same eligible synthetic corpus | TG-030–033 |
| Job fit | Candidate-facing recommendations, component explanations, skill gaps | Deterministic outputs; no hiring probability; unknown evidence clearly marked | TG-034–036 |
| Demo recruiter | Manual shortlist and fictional applicant search | Synthetic-only data; no automated hiring actions | TG-021, TG-030–035 |
| Admin | Minimal moderation/account controls, AI job and usage visibility, redacted audit | Only admins can operate authorized controls | TG-018–029 (cross-cutting) |
| Privacy & reliability | Deletion propagation, bounded retry, idempotent output, provider gates, negative tests | Safe error states, no leaked data/secret, no duplicate logical output | TG-016–036 (cross-cutting) |

MVP needs a small deterministic synthetic fixture dataset and smoke evaluation before it can pass. Full 10,000/1,000 corpus and rigorous relevance evaluation are Phase 6, not MVP blockers. Exact release thresholds and fixture counts will be established in SRS/evaluation design rather than invented here.

## 3. Advanced scope (after MVP)

- Large reproducible synthetic dataset, skill taxonomy, independently labeled relevance dataset, held-out split, baseline comparisons, weight calibration and fairness review of synthetic experiments (TG-037–043).
- RabbitMQ, retry/DLQ, transactional outbox and recovery; Redis caching/dedup; DB/vector index benchmark including exact search versus HNSW/IVFFlat when justified (TG-044–047).
- Resume versioning, notifications, synthetic candidate comparison, advanced recruitment analytics and admin taxonomy management are optional enhancements. They are not separate approved task IDs yet; add them through change control, not by expanding an existing task silently.

## 4. Production hardening and portfolio

- Security review, comprehensive unit/integration/E2E/failure coverage and load testing (TG-048–050). Basic security and testing already required throughout MVP.
- Observability via Prometheus/Grafana and redacted logs (TG-051).
- Production-style Docker/Nginx, backup/restore, rollback and CI/CD (TG-052–054); local demo is sufficient. Optional free-tier public deployment requires separate approval, TLS and synthetic-only controls. No paid VPS/domain.
- Professional README, ADR/ERD/API docs, evaluation report, benchmark evidence, demo and truthful resume bullets (TG-055–058).

Public deployment remains a synthetic portfolio demonstration; no genuine candidate data and no real hiring use. Spending and provider calls require explicit approval and enablement under the **USD 100.00** lifetime total incremental cap (`BUDGET-POLICY.md` v2.0.0, raised from USD 10.00 in `CR-001`, alerts at 25/50/75/90%, hard stop at 100%). OCR, mobile apps, real-world recruiting rollout, model training, microservices/Kubernetes, and multi-provider expansion remain outside the approved MVP unless explicitly added. Phase 6 (`TG-037`–`TG-043`) now also includes the 15-category labeled synthetic CV screening evaluation (calibration vs held-out split) and Without-vs-With Quality Gate ablation study.

## 5. MVP release gate (after TG-036)

All must pass or have a formally accepted scope change; unfinished items are not silently deferred.

- Candidate can register, create a synthetic profile, upload a safe fixture and review extraction status/evidence; jobs and applications work end-to-end.
- Recruiter can manage authorized fictional company/job records, search eligible synthetic profiles, review and manually update applications; admin moderation/usage works.
- Keyword, semantic and hybrid retrieval plus fallback work; matching explanations distinguish unknowns and missing skills.
- RBAC/ownership, safe upload, deletion propagation, prompt injection fixtures, retries and duplicate-result prevention are verified.
- Local build/migrations, CI and critical automated tests pass with evidence. Paid provider tests, if approved, use synthetic inputs and record cost/results separately.
- Known defects, limitations and operational instructions are recorded. No requirement to hit Phase 6/7 benchmark targets yet.

## 6. Portfolio quality gate

The owner targets a Software Engineer internship with junior-level or stronger engineering practices. Demonstrate maintainable code, documented design trade-offs, real test evidence and a coherent, responsive UI with loading, empty and error states. Figma is the primary design workspace; design approval remains TG-010. The owner must be able to explain each accepted feature. No fake authorship, commits, benchmarks or tests. Multi-agent orchestration is excluded from project scope.

## 7. Scope control

If a request changes a core feature, actor, architecture, budget, safety boundary or acceptance condition, record it as a proposed change with impact on tasks and obtain owner approval. Update PRD and scope together and increment versions. No new code or infrastructure during TG-001.

# Project context

TalentGraph AI is a synthetic recruitment and explainable search portfolio for Bùi Võ Duy Vũ's Software Engineer Intern applications. The quality target is junior-level or stronger engineering supported by inspectable artifacts. Candidates review extraction evidence and explore jobs. Recruiters manage fictional workflows manually. Admins moderate and inspect redacted usage.

## Delivery snapshot on 2026-12-01

TG-016 Authentication & RBAC v0.2.0 is ACCEPTED under M2.2. See the [TG-016 implementation report](coordination/tasks/TG-016/IMPLEMENTATION-REPORT.md). Phase 1 is complete (10/10). TG-011 v0.1.0 received delegated technical acceptance after Antigravity’s Round 1 REVIEW_PASS. Overall progress is 16/58, with Phase 2 at 6/7. Recorded lifetime spend is USD 0.00. TG-001 v0.3.0 and TG-002 v0.2.0 are accepted. TG-001 v0.2.0 remains a historical acceptance. TG-003 v0.1.1 is accepted. The [TG-004 architecture brief](TASK-BOARD.md#tg-004-system-architecture) has been executed. The [TG-004 v0.1.0 architecture](architecture/SYSTEM-ARCHITECTURE.md) is accepted. The [TG-005 database design](architecture/DATABASE-DESIGN.md) received CHANGES_REQUESTED in round 1. The owner confirmed D1 and D2 under brief v1.0.0. Antigravity verified all eight findings fixed in v0.2.0. The Product Owner accepted v0.2.0. TG-006 API Contract v0.2.0 passed Round 2 and was accepted under owner-approved brief v1.0.0 (A1/A2). Git initialization belongs to TG-011. The workspace contains documentation and the baseline package. The previous environment inspection found Java 21 via JAVA_HOME, Java 23 on PATH, Maven using Java 21, Node.js and Git installed. Antigravity’s host check found Docker absent from PATH and the standard installation location. The PostgreSQL installation directory exists at `C:\Program Files\PostgreSQL`.

## Technical direction

Antigravity owns technical planning and independent review. Codex owns execution and official records. The [handoff status](coordination/WORKFLOW-STATUS.md) tracks coordination separately from the roadmap acceptance count.

Java 21, Spring Boot, Spring Security and Maven support a modular monolith with REST APIs. React, TypeScript, Vite and Tailwind CSS are the frontend direction. PostgreSQL owns transactional records, full-text search and pgvector retrieval. Flyway versions schema changes. Private object storage and durable database-backed jobs support resume processing. OpenAI access sits behind a provider interface with a mock default. RabbitMQ, outbox, Redis, Prometheus and Grafana enter at the relevant milestones. Docker Compose supports reproducible local delivery. Testing direction includes JUnit, Mockito, Testcontainers, Playwright and k6, with GitHub Actions for CI.

TG-010 owns the Figma design system, typography, brand, accessibility, responsive layouts and interaction states. The v0.1.0 [frontend specification](design/UI-UX-SPEC.md) received delegated technical acceptance after Round 1 REVIEW_PASS against approved design v0.2.0. The Starter quota limited fresh Figma inspection. The MVP gate is TG-036. See the [PRD](product/PRD.md), [scope](product/MVP-SCOPE.md), [roadmap](product/PRODUCT-ROADMAP.md) and [SRS](requirements/SRS.md) for normative requirements. Spending requires separate approval within USD 10 for the entire project.

## Full Autonomous Development — Final Acceptance Only

TG-008 v0.2.0 is technically accepted. The approved [Premium Figma design](https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH) governs future frontend work. The owner reserves final product acceptance at TG-058. See AGENTS.md for the technical demo and exception rules.

TG-009 ADR catalog v0.1.0 received delegated technical acceptance after Round 1 REVIEW_PASS.

TG-012 v0.1.0 received delegated technical acceptance after Round 1 REVIEW_PASS.

TG-013 v0.2.0 is technically accepted. TG-014 v0.2.0 received delegated technical acceptance after Antigravity verified PostgreSQL 18.0, pgvector 0.8.7 and Flyway V1–V6. TG-015 v0.3.0 received delegated technical acceptance after Antigravity verified all nine live Docker Compose gates in [Round 4](coordination/tasks/TG-015/REVIEW-REPORT.md). TG-016 v0.2.0 and TG-017 v0.2.0 (CI Pipeline & Live Phase 2 Demo #1) received delegated technical acceptance (`17/58`, Phase 2 `7/7 COMPLETE`, `USD 0.00`). TG-018 v0.2.0 (Candidate & Recruiter Profiles, D2 Provenance, Privacy & Minimal Admin Account Controls), TG-019 v0.2.0 (Company & Job Management, Moderation & Public Job Directory), and TG-020 v0.3.0 (Job Applications, Saved Jobs & Candidate Application Tracking) received delegated technical acceptance after independent adversarial `REVIEW_PASS` (`20/58`, Phase 3 `3/5`, M3.1 COMPLETE, `USD 0.00`). `TG-021` (Recruitment Pipeline & Manual Shortlist, M3.2) is next under Product Owner Option 2 temporary implementation delegation during Codex's weekly quota cooldown.

# Project decisions

| Date | Decision and authority | Consequence |
|---|---|---|
| 2026-11-29 | Product Owner accepted the TG-001 budget amendment and TG-002 requirements. | Use the [acceptance log](product/ACCEPTANCE-LOG.md) for version history. Review TG-003 against these baselines. |
| 2026-11-29 | Product Owner designated Codex as the single technical contact and authorized Phase 1 management documentation. | Codex prepares briefs, executes approved work and maintains evidence. Git remains scheduled for TG-011. |
| 2026-11-29 | Product Owner set a lifetime incremental spending ceiling of USD 10. | Apply prior authorization and worst-case reservation to paid attempts. Approval of a document grants no spending authority. |
| 2026-11-29 | Product Owner accepted TG-003 v0.1.1. | Its lifecycle and authorization rules are inputs to the TG-004 brief. |
| 2026-11-29 | Owner requires Product Demo & Feedback at TG-010, TG-017, TG-022, TG-029, TG-036 and final completion, plus every completed UI group from TG-017. | AGENTS.md and the roadmap carry the hands-on approval workflow within the existing inventory and spending limit. |
| 2026-11-29 | Owner accepted TG-004 v0.1.0 and one Spring Boot modular monolith with seven feature modules. | Each module owns its writes. Cross-module operations may share a PostgreSQL transaction. |
| 2026-11-29 | Owner approved an initially bounded worker inside the API JVM with durable PostgreSQL jobs. | Persist claims and fence stale workers. Revisit process isolation using measured contention and parser safety requirements. |
| 2026-11-29 | Owner approved PostgreSQL for transactional data, FTS and pgvector, with one AI Usage gate for paid provider calls. | Enforce eligibility on retrieval and atomic budget reservation for both extraction and embedding. |

| 2026-11-29 | Owner replaced the single-contact model with Antigravity as lead/reviewer and Codex as execution agent. | Versioned briefs and independent findings are exchanged through the shared workspace. Historical approvals remain attributable to their original scope. |

TG-009 will formalize the architecture decision records.

## 2026-11-30 — Autonomous Development — Demo Approval Only

Bùi Võ Duy Vũ authorized execution of the approved roadmap. The owner retains the six hands-on demo gates and all cost, access, irreversible action, scope, architecture and release exceptions. Lead briefs and independent review remain mandatory. No future delivery is accepted by this decision. For TG-007 Codex selected the brief's P1 future gated 1536-dimensional experiment and P2 permanent scan-only failure under delegated authority.

## 2026-11-30 — Full Autonomous Development — Final Acceptance Only

The owner authorizes the remaining work within the existing 58-task scope and architecture, including local Git commits from the scheduled Git milestone. Record authorization, implementation completion, independent REVIEW_PASS, technical acceptance and final Product Owner acceptance as separate events. Intermediate demos at TG-017, TG-022, TG-029 and TG-036 require working local flows, synthetic data, applicable tests, screenshots, evidence, technical review and corrections. Advance on technical acceptance. The owner confirmed the TG-010 Premium Redesign v0.2.0; this records design approval only. Use its semantic tokens and public, candidate, recruiter and admin flows for frontend implementation.

At TG-058 build both applications, migrate and start services, verify Compose, clean installation, role flows, backup/restore, security, AI evaluation, performance, accessibility, regression tests and actual budget. Provide a simple startup, local URL, private synthetic accounts, source, migrations, architecture/ERD, OpenAPI, all reports, Compose, CI-ready repository, README, demo reproduction, project/interview handbooks, CV description and acceptance checklist. Enter READY_FOR_FINAL_ACCEPTANCE only after Antigravity's final audit and all required gates. Only the owner records final acceptance. Preserve the lifetime USD 10 cap, separate spending approval, paid API gate, synthetic-only fixtures, secure development and existing exception gates. Checkpoint on quota exhaustion. Never claim that the owner tested a flow without evidence.

Effective 2026-11-30 at 08:41 AM, Bùi Võ Duy Vũ replaced Autonomous Development — Demo Approval Only with Full Autonomous Development — Final Acceptance Only and explicitly approved the [TG-010 v0.2.0 design](https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH). Preserve v0.1.0 RMrqEZwZS8AsDKdMjdf84I and v0.2.0 Step 1 p3rcRGhKjJQb7avBsMC2eh. Standing authority covers all remaining in-scope work through TG-058. Save working demo evidence at TG-017, TG-022, TG-029 and TG-036 for independent Antigravity review. All task quality gates and the USD 10 lifetime cap apply. Pause for the owner at TG-058 or before spending above USD 0, major scope or architecture changes, system-impacting installs, sensitive permissions or secrets, irreversible deletion, publication, push, merge or deployment. Escalate an unresolved blocker after three fix rounds.

TG-009 formalizes ADR-001 through ADR-012 in the [catalog](architecture/ADRS.md).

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

## 2026-12-01 — TG-014 Option 2, Scheduler Recovery, Phase 7 Security Tooling & TG-053 Supabase Cloud Option

Under **Full Autonomous Development — Final Acceptance Only** (USD 10 lifetime ceiling, zero architecture or roadmap-inventory changes, 58 task IDs unchanged, Figma v0.2.0 design baseline unchanged), Product Owner **Bùi Võ Duy Vũ** approved and recorded the following operational and milestone directives:

| Date | Decision and authority | Consequence |
|---|---|---|
| 2026-12-01 | Prioritize completing `TG-014` under Option 2: local Windows PostgreSQL 18.0 with compatible `pgvector` and real Flyway integration verification (`PostgresSchemaAndFlywayIT`). | Keep `TG-014` on `feature/TG-014-postgres-pgvector-flyway` per [TG-014 brief v1.2.0](coordination/tasks/TG-014/TASK-BRIEF.md); never skip the live PostgreSQL 18 + `pgvector` gate. Installing `pgvector` into `C:\Program Files\PostgreSQL\18` requires Windows Administrator elevation. |
| 2026-12-01 | Fix the `TalentGraph-Workflow` scheduler `Incomplete board` error and verify actual post-reboot recovery on Windows. | Normalize [TASK-BOARD.md](TASK-BOARD.md) `TG-014` status to a single uppercase token (`IN_PROGRESS` → `IN_REVIEW` on handoff) so `orchestrator.py` exits `0` and logs post-reboot `HOST_SAMPLE`. Preserve single-coordinator, single-writer execution (zero duplicate Codex sessions). |
| 2026-12-01 | Add **Gitleaks**, **Trivy**, and **OWASP ZAP** in Phase 7 (`TG-048` / `TG-054`) where equivalent tools are not already present. | Pre-documented in [TG-048 draft brief](coordination/tasks/TG-048/TASK-BRIEF.md): add secret scanning (Gitleaks), dependency/container/IaC vulnerability scanning (Trivy), and strictly defensive baseline DAST against local synthetic staging (OWASP ZAP) at USD 0 incremental cost. |
| 2026-12-01 | Add **Supabase Free Plan** to the optional Cloud deployment options list at `TG-053` as Managed PostgreSQL, `pgvector`, and Private Object Storage if suitable. | Pre-documented with a 9-point technical evaluation in [TG-053 draft brief](coordination/tasks/TG-053/TASK-BRIEF.md). Local PostgreSQL remains primary; Spring Boot, Spring Security, JWT, Flyway, and the Modular Monolith remain unchanged; frontend direct database access is strictly forbidden; synthetic data only; zero automatic cloud upload without explicit release readiness and owner gate. |
| 2026-12-01 | Authorize preparing and installing free (`USD 0`) roadmap tools on the local workstation after compatibility and license verification: official `pgvector` for PostgreSQL 18, Visual Studio 2022 C++ Build Tools (if needed to compile official `pgvector` from source), Docker Desktop Personal Free, WSL2, and roadmap test/security tools (`Gitleaks`, `Trivy`, `k6`, containerized `OWASP ZAP`). | Keep OS UAC, sandbox, and security boundaries intact (request owner UAC confirmation only where Windows requires Administrator elevation). Back up existing PostgreSQL 18 databases before initializing isolated TalentGraph AI databases/roles, store local credentials strictly in gitignored `.env` (never in Git), keep incremental cost `USD 0`, and never publish or deploy publicly without owner release approval. |

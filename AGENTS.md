# TalentGraph AI working agreement

## Project engineering standards

- Apply SOLID, DRY, KISS and YAGNI. Keep each function single-purpose and under 30 lines, with at most two nesting levels. Prefer early returns, intention-revealing names and named constants for unexplained numbers. Comments explain rationale, trade-offs or edge cases. Remove dead code, unused imports, commented-out code and debug output from the work before handoff.
- Keep HTTP controllers, business services and repositories/DAOs separate. Put business rules in services. Use dependency injection, explicit API DTOs and schemas, strict TypeScript without `any`, and complete Python type hints.
- Validate and sanitize external inputs at system boundaries. Use domain errors and centralized HTTP error mapping. Handle every caught exception. Use structured application logging. Read credentials and runtime settings from the environment and keep placeholder configuration in `.env.example`.
- Every feature and bug fix requires automated coverage. Exercise business rules with unit tests and API endpoints with integration tests. Include success, invalid input, access denial, empty states and failure paths as applicable. Before completion, run the project linter, formatter, type checker and test suite. Record actual results. The completion target is zero warnings and errors.
- Keep changes atomic and confined to the feature or fix. Use Conventional Commits with `feat:`, `fix:`, `refactor:`, `test:`, `docs:` or `chore:`. Before writing code for a complex feature, present the architecture plan and affected files and wait for approval.

Bùi Võ Duy Vũ owns scope, spending, exceptions and final product acceptance. Antigravity (Gemini 4 Hydrogen Extra) is Technical Lead and Independent Reviewer. Codex is Senior Software Engineer and Execution Agent. Coordinate directly through the shared workspace. Communicate in Vietnamese, write repository technical documents in English and maintain interview explanations in Vietnamese with English technical terms.

Follow the [shared workspace protocol](docs/coordination/PROTOCOL.md) and [current handoff](docs/coordination/WORKFLOW-STATUS.md). Antigravity authors task briefs and review findings. Codex owns implementation, official records, testing, approved Git/DevOps operations, demos, knowledge transfer and verified Google Docs synchronization.

## Start each session

For each UI demo, include the intended feedback questions and known limitations with the URL, accounts and walkthrough. Obtain owner approval before any scope or architecture change, new tool installation, important system configuration change or expenditure. Never switch to paid service automatically when free capacity runs out.

Read [project context](docs/PROJECT-CONTEXT.md), [task board](docs/TASK-BOARD.md), the latest [acceptance events](docs/product/ACCEPTANCE-LOG.md), relevant decisions, the roadmap row and the task's input artifacts. Resolve stale summaries against dated owner decisions and workspace evidence. Preserve accepted history. Count distinct accepted task IDs.

## Delivery

### Product Demo & Feedback

Use the approved Premium Redesign as the frontend design baseline. Hold intermediate technical demos under the operating policy below.

Read the current Antigravity brief before implementation. Verify task ID, version, baseline, dependencies and coverage by standing roadmap authorization. Report discrepancies in the Codex implementation report. Submit versioned artifacts for independent review, address verified findings and return them for review. Record technical acceptance under delegated authority after independent REVIEW_PASS and all applicable quality gates. Follow the final acceptance policy below. Maintain the board, logs, budget, weekly report and interview notes. Use the two designated Google Docs when accessible, otherwise maintain Markdown for later sync.

Keep the modular monolith and approved roadmap. Choose simple module boundaries, database integrity, explicit transactions, concurrency controls and reproducible tests. Apply server-side authorization, private defaults and redacted telemetry. Document alternatives and failure behavior. Report actual commands and outcomes. Attribute contributions accurately.

Owner approval is required for major architecture or scope changes, system-impacting installations, spending, destructive actions, publication, push, merge and deployment. Never store credentials or use real CVs. Use local synthetic fixtures and mock AI by default. Apply the **lifetime USD 100.00 cap** (upgraded from USD 10.00 on 2026-12-02 via [CR-001](docs/change-requests/CR-001-MASTER-UPDATE-V2.0.md) & [Software Engineering Directive V2.0](docs/coordination/SOFTWARE-ENGINEERING-DIRECTIVE-v2.0.md); maximum limit, not spending target; alerts at 25/50/75/90% and hard stop at 100%) and [budget policy](docs/product/BUDGET-POLICY.md). Do not buy subscriptions, credits, domains or VPSs. Respect phase gates for Git, implementation and infrastructure. Verify usable Figma access before TG-010. No multi-agent orchestration infrastructure.

After each task explain what, why, how, artifact or code responsibilities, architecture, alternatives, failure modes, tests, scaling and interview questions. Label design separately from observed results.

## Full Autonomous Development — Final Acceptance Only

The owner authorizes the remaining work within the existing 58-task scope and architecture, including local Git commits from the scheduled Git milestone. Record authorization, implementation completion, independent REVIEW_PASS, technical acceptance and final Product Owner acceptance as separate events. Intermediate demos at TG-017, TG-022, TG-029 and TG-036 require working local flows, synthetic data, applicable tests, screenshots, evidence, technical review and corrections. Advance on technical acceptance. The owner confirmed the TG-010 Premium Redesign v0.2.0; this records design approval only. Use its semantic tokens and public, candidate, recruiter and admin flows for frontend implementation.

At TG-058 build both applications, migrate and start services, verify Compose, clean installation, role flows, backup/restore, security, AI evaluation (including Two-Stage CV Screening & Quality Gate ablation), performance, accessibility, regression tests and actual budget. Provide a simple startup, local URL, private synthetic accounts, source, migrations, architecture/ERD, OpenAPI, all reports, Compose, CI-ready repository, README, demo reproduction, project/interview handbooks, CV description and acceptance checklist. Enter READY_FOR_FINAL_ACCEPTANCE only after Antigravity's final audit and all required gates. Only the owner records final acceptance. Preserve the lifetime **USD 100.00** cap (`CR-001`), separate spending approval, paid API gate, synthetic-only fixtures, secure development and existing exception gates. Checkpoint on quota exhaustion. Never claim that the owner tested a flow without evidence.

Effective 2026-11-30 at 08:41 AM, Bùi Võ Duy Vũ replaced Autonomous Development — Demo Approval Only with Full Autonomous Development — Final Acceptance Only and explicitly approved the [TG-010 v0.2.0 design](https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH). Preserve v0.1.0 RMrqEZwZS8AsDKdMjdf84I and v0.2.0 Step 1 p3rcRGhKjJQb7avBsMC2eh. Standing authority covers all remaining in-scope work through TG-058 (updated on 2026-12-02 by [CR-001](docs/change-requests/CR-001-MASTER-UPDATE-V2.0.md) for the USD 100.00 cap and Two-Stage CV Screening Pipeline). Save working demo evidence at TG-017, TG-022, TG-029 and TG-036 for independent Antigravity review. All task quality gates and the USD 100.00 lifetime cap apply. Pause for the owner at TG-058 or before spending above USD 0, major scope or architecture changes beyond V2.0, system-impacting installs, sensitive permissions or secrets, irreversible deletion, publication, push, merge or deployment. Escalate an unresolved blocker after three fix rounds.

## Phase 2 local engineering

Phase 1 is complete (10/10). Use local main and task branches as described in CONTRIBUTING.md. Set repo-local identity to TalentGraph AI Local <demo@example.invalid>. Keep zero remotes and use no push or destructive Git commands. Before staging, inspect files for credentials and personal emails. Keep .env.example placeholder-only and test with mock AI first. On Windows select Java 21 through JAVA_HOME for mvn.cmd and use npm.cmd for frontend tasks.

When Codex's workspace-write sandbox mounts .git read-only, Codex authors and verifies tracked files and inspects Git state with read-only commands. Antigravity acts as Release Manager for sanctioned local-only Git writes, including repository initialization, repo-local configuration, staging, commits and task branches. For TG-011, Antigravity creates the handoff commit, then independently runs the verifier on the clean tree.

## Local scheduler and single-writer handoff

The owner approved the existing TalentGraph-Workflow mechanism. At the next idle implementation handoff, follow the external-to-scheduler transfer in the runbook. For each agent's next real quota recovery, preserve the limit observation, eligibility time, actual launch source and first completed project action. Resume independent review in the existing Antigravity project session after its own deadline. Record reboot or network recovery only when supported by host and task evidence.

The local TalentGraph-Workflow scheduler and Antigravity share one Codex writer. Before each new dispatch inspect the scheduler status and pause/stop flags. Keep the existing runner until it checkpoints; then the Technical Lead may transfer future starts with delegate. While the scheduler owns launches, publish task briefs and reviews via the shared workspace and do not start Codex separately. On quota or worker failure record the affected agent's safe status and verified reset timestamp (if available). Antigravity remains the independent reviewer and release manager. At TG-058 READY_FOR_FINAL_ACCEPTANCE disable project scheduling. See the [scheduler runbook](docs/coordination/automation/README.md).

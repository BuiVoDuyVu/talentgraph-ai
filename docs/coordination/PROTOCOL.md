# Shared workspace protocol

Bùi Võ Duy Vũ pre-authorizes in-scope plans and implementation under Full Autonomous Development — Final Acceptance Only and retains final product and exception authority. Each task uses one directory under `docs/coordination/tasks/TG-NNN/`. The [workflow status](WORKFLOW-STATUS.md) is the current handoff. The [board](../TASK-BOARD.md) and [acceptance log](../product/ACCEPTANCE-LOG.md) retain official delivery history.

| Writer | Owned files and responsibilities |
|---|---|
| Antigravity | TASK-BRIEF.md and REVIEW-REPORT.md. Identify task, brief version, scope, dependencies, artifact version and acceptance criteria. Review the submitted revision independently and identify each finding, severity, evidence and disposition. |
| Codex | PROTOCOL.md, WORKFLOW-STATUS.md, IMPLEMENTATION-REPORT.md, official project files, code, approved Git operations, demos and synchronized reports. Record changes, commands, results, limitations, costs and outstanding findings. |

Each agent reads the current handoff and its inputs before acting. Only the owner of a file edits it. Codex records an incomplete or inconsistent brief in the implementation report for Antigravity. Keep the reviewed artifact stable during review. Re-read versions before writing. If a file changed during work, reconcile the change before submitting. Use relative paths, versions and a digest where needed to identify the exact artifact. The Product Owner receives decisions and demos directly. Handoffs proceed through files without a person forwarding prompts.

| Workflow state | Evidence for the next handoff |
|---|---|
| PLANNED | Antigravity publishes the versioned task brief. |
| BRIEF_READY | Codex verifies the task, baseline, allowed files and acceptance criteria. Record unresolved discrepancies for the lead. |
| Exception decision | Obtain owner approval only for an exception listed in AGENTS.md or surface an unresolvable blocker. |
| APPROVED | Record the applicable standing authorization and the verified brief version. |
| IMPLEMENTING | Codex implements, checks normal and failure paths, fixes issues and writes the implementation report. |
| READY_FOR_REVIEW | Codex hands Antigravity the identified artifact, report, commands and limitations. |
| REVIEWING | Antigravity independently reviews that task, brief version and artifact revision. Codex records progress from workspace evidence. |
| CHANGES_REQUESTED | Codex verifies each finding against the artifact, fixes supported issues in scope, records evidence for disagreements and reruns relevant checks. Return to READY_FOR_REVIEW with revision and finding dispositions. |
| REVIEW_PASS | Record Antigravity's explicit pass for the submitted revision. Unresolved CRITICAL or HIGH findings block acceptance. Resolve findings with the reviewer and escalate a serious unresolved blocker. |
| READY_FOR_FINAL_ACCEPTANCE | At TG-058 present verified final system and independent audit to the Product Owner. |
| ACCEPTED | Record technical acceptance under delegated authority for the exact independently passed artifact after all technical gates. Technical demos advance after independent review. Only TG-058 requires final Product Owner acceptance. Antigravity prepares the next brief under the roadmap gates. |

Codex maintains the status file from observed events. Report PASS or FAIL for executed checks, NOT_RUN for unexecuted checks and NOT_VERIFIED for evidence unavailable or unconfirmed. Keep design inspection separate from runtime tests and performance measurements. Preserve previous reviews and their findings. Keep secrets out of reports. Log settled costs, holds and commitments within the lifetime **USD 100.00** ceiling (`CR-001`, raised from historical USD 10.00 on 2026-12-02). All demo, privacy, approval and Git rules in [AGENTS.md](../../AGENTS.md) continue to apply.

Effective 2026-11-30 at 08:41 AM, Bùi Võ Duy Vũ replaced Autonomous Development — Demo Approval Only with Full Autonomous Development — Final Acceptance Only and explicitly approved the [TG-010 v0.2.0 design](https://www.figma.com/design/V2Qeu649wv6g7A5oOWXCvH). Preserve v0.1.0 RMrqEZwZS8AsDKdMjdf84I and v0.2.0 Step 1 p3rcRGhKjJQb7avBsMC2eh. Standing authority covers all remaining in-scope work through TG-058 (updated on 2026-12-02 by [CR-001](../change-requests/CR-001-MASTER-UPDATE-V2.0.md) for the USD 100.00 lifetime ceiling and Two-Stage CV Screening Pipeline). Save working demo evidence at TG-017, TG-022, TG-029 and TG-036 for independent Antigravity review. All task quality gates and the **USD 100.00** lifetime cap (`25/50/75/90%` alerts, `100%` hard stop) apply. Pause for the owner at TG-058 or before spending above USD 0, major scope or architecture changes beyond V2.0, system-impacting installs, sensitive permissions or secrets, irreversible deletion, publication, push, merge or deployment. Escalate an unresolved blocker after three fix rounds.

## Local scheduler and single-writer handoff

The local TalentGraph-Workflow scheduler and Antigravity share one Codex writer. Before each new dispatch inspect the scheduler status and pause/stop flags. Keep the existing runner until it checkpoints; then the Technical Lead may transfer future starts with delegate. While the scheduler owns launches, publish task briefs and reviews via the shared workspace and do not start Codex separately. On quota or worker failure record the affected agent's safe status and verified reset timestamp (if available). Antigravity remains the independent reviewer and release manager. At TG-058 READY_FOR_FINAL_ACCEPTANCE disable project scheduling. See the [scheduler runbook](automation/README.md).

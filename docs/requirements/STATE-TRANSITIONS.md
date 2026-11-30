# State transitions

TG-003 v0.1.1 | ACCEPTED | 2026-11-29

Each row is an allowed edge. Creation uses START as a marker outside the persisted states. All unlisted edges are denied. Check current authority, expected revision and guard at commit. Rejection leaves state, history and side effects unchanged. A replay identifies the same previously committed intent and returns its authorized outcome without applying another edge. A conflicting intent requires a fresh read and explicit decision.

## Job

| From | To | Trigger and authority | Commit condition and effect |
|---|---|---|---|
| START | DRAFT | Company recruiter creates listing | Active membership. Assign company and initial revision. |
| DRAFT | PUBLISHED | Company recruiter publishes | Complete fields, enabled company and current admin clearance for this content revision. |
| PUBLISHED | DRAFT | Company recruiter revises public content, or scoped admin suppresses | Hide listing, invalidate clearance and deny new applications in the same logical change. Suppression requires an audit reason. |
| PUBLISHED | CLOSED | Company recruiter closes | Serialize with new applications. Already committed applications retain their stages. |
| DRAFT | CLOSED | Company recruiter retires draft | Stop publication. Preserve scoped audit history. |

Draft content edits invalidate prior clearance. Granting clearance records the reviewed content revision without changing that content revision. Publish also checks the current moderation decision at commit. Clearance binds to the reviewed content revision. A suppressed job requires fresh admin clearance before republication. A disabled company hides its listings and blocks new applications irrespective of stored state. CLOSED is terminal. Examples of invalid commands include direct creation as PUBLISHED, publication without clearance, reopening CLOSED and publishing another company's draft.

## Resume processing job

| From | To | Trigger and authority | Commit condition and effect |
|---|---|---|---|
| START | PENDING | Ingestion service accepts upload | Private source exists. Persist owned reference and job before acknowledgment. |
| PENDING | PROCESSING | Worker claims | Source active, retry due and attempt available. Assign exclusive claim generation and count the attempt. |
| PROCESSING | COMPLETED | Current worker publishes | Check live source, unexpired claim, current generation and compatible processing version at commit. Persist validated output and completion together. |
| PROCESSING | PENDING | Current worker reports transient failure or recovery worker detects expired claim | Invalidate old generation. Schedule bounded backoff only if attempts remain. |
| PROCESSING | FAILED | Current worker or expiry recovery | Permanent validation failure, or no attempts left. Persist safe reason. Fence expired claim. |
| PENDING | CANCELLED | Deletion coordinator | Revoke queued work with the source. |
| PROCESSING | CANCELLED | Deletion coordinator | Invalidate claim and prevent publication even if external work completes later. |

COMPLETED, FAILED and CANCELLED end this job. A corrected upload can start a distinct job. Deleting a source after completion removes its output under the deletion contract. Cancellation does not settle a provider charge. Direct PENDING to COMPLETED, stale completion after reclaim, retries after terminal failure and CANCELLED to PROCESSING are invalid.

## Application

| From | To | Trigger and authority | Commit condition and effect |
|---|---|---|---|
| START | SUBMITTED | Candidate submits for self | Unique candidate/job, published and eligible at commit. Store initial history. |
| SUBMITTED | IN_REVIEW | Company recruiter begins review | Current revision, enabled company and scoped active membership. Record manual actor and stage. |
| SUBMITTED | REJECTED | Company recruiter records manual rejection | Same guards and audit. |
| IN_REVIEW | OFFERED | Company recruiter records simulated offer | Same guards and audit. |
| IN_REVIEW | REJECTED | Company recruiter records manual rejection | Same guards and audit. |

OFFERED and REJECTED are terminal demo outcomes. The manual discovery shortlist is a company/profile relationship independent of applications. A score never triggers an edge. SUBMITTED to OFFERED, reverse transitions, edits to terminal decisions and candidate-issued stage changes are invalid. Dashboard counts derive from committed states within the reader's scope.

## Concurrency review cases

| Competing operations | Required observable result |
|---|---|
| Application insert and listing closure | One serial order. An insert committed first survives closure. A close committed first bars a new insert. An authorized replay of an earlier committed application still returns its existing result. |
| Two recruiters decide on one revision | Exactly one stage change and matching audit. The loser sees a conflict and reloads. |
| Job suppression races with publication | Revision check prevents stale approval or stale command from restoring visibility. |
| Lease recovery races with completion | A completion committed before expiry wins once. At or after expiry the old claim cannot publish, including before a recovery worker runs. |
| Completion races with source deletion | If deletion commits first, reject publication. If completion commits first, revoke its output when deletion commits. |
| Committed write followed by lost HTTP response | Recheck authorization before returning the existing outcome. Never re-emit a stage change or duplicate result. |

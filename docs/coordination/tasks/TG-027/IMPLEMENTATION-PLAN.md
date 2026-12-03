# TG-027 approved implementation plan

The Product Owner approved this architecture and file plan on 2026-12-03. Implementation begins on the task branch after the TG-026 acceptance commit.

Baseline: TG-026 v0.2.1, independent REVIEW_PASS. The TG-026 acceptance commit is the branch point. This plan implements Antigravity's TG-027 brief v1.0.0 with synthetic data and the mock provider.

| Files affected | Responsibility |
|---|---|
| Resumes module: Stage2ExtractionHook.java, ProcessingJobWorker.java, new Stage2ExtractionService.java | Prepare the eligible, redacted source window and call the existing extraction port outside the database transaction. On publish, recheck the live source revision, generation, lease and ownership before writing the validated extraction and completing the job in one transaction. |
| Resumes module: new ProviderOutputValidator.java, EvidenceOffsetResolver.java and skill lookup for the demo-1 bridge | Reject malformed or unsafe envelopes. Resolve unique verbatim quotes against immutable normalized text using Unicode code points and mask boundaries. Assign trusted metadata on the server. Keep the full taxonomy expansion in TG-028. |
| Resumes module: ResumeController.java, extraction response DTOs and extraction read repository/service | Serve the committed extraction to its owner. Enforce role, ownership, revocation and pending/terminal status at the API boundary. |
| frontend/src/features/resumes/CandidateResumesPanel.tsx, new EvidenceInspectorPanel.tsx and frontend/src/lib/api/types.ts | Display validated evidence, per-suggestion actions and accessible pending, conflict and empty states. Reuse the existing profile facts API and revision handling. Coordinate C4 UI with Antigravity. |
| Backend unit and PostgreSQL integration tests, frontend component tests, TG-027/verify.py and implementation report | Test invalid envelopes, ambiguous and masked quotes, Unicode offsets, concurrent stale publication, revocation, human approval, role isolation and both profile fact actions. Run the database suite with a single Maven owner. |

Preserve all seven applied migrations, the six frozen documents and the seven-module DAG. Report results and hand off the exact revision for independent review. No production code has been changed for this plan.

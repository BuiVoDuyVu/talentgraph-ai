# Permission matrix

TG-003 v0.1.1 | ACCEPTED | 2026-11-29

Permissions apply server-side to list, detail, export-like reads, cached responses and writes. Deny every grant absent from the matrix. Resolve the caller, resource owner and current company membership from trusted state. A caller-supplied company, role or owner identifier only selects a resource to check. Disabled actors have no authenticated access. A denial must avoid revealing the existence of private resources.

| Resource and operation | Candidate | Recruiter | Admin | Other authorized actor or constraint |
|---|---|---|---|---|
| Public registration and sessions | Register as candidate, sign in/out for self | Sign in/out for self | Sign in/out for self | Visitor can register. Provision privileged roles only through the authorized TG-008 process. |
| Candidate profile, corrections and opt-in | Create, read and edit own profile | Read eligible synthetic projection only | Account moderation metadata only | Worker writes suggestions separately. Profile starts private. |
| Resume bytes, parse and extraction | Upload and inspect own source/status/evidence | Deny | Redacted processing status only | Assigned processing worker reads minimum needed input. Private storage obeys owner checks. |
| Company record and membership | Public listing fields only | Create within assigned context, edit authorized company fields | Moderate scoped company records | No self-enrolment into an existing company or implicit membership through a guessed ID. |
| Job draft, clearance and publishing | Deny | Write own company's drafts, publish cleared revision and close | Clear or suppress within moderation authority | Company and actor must be enabled. Admin clearance alone does not publish. |
| Published listings, job search and saves | Read published, save/unsave for self | Read published | Read published | Visitor may browse public jobs. All public reads enforce current visibility. |
| Profile retrieval and shortlist | Manage own eligibility only | Search eligible synthetic projections and manage own company's shortlist | Deny | Opt-out and deletion apply to cached entries, counts and direct lookup. |
| Match, components and gaps | View own fit for visible jobs | Deny | Deny | Search service evaluates eligible data. Scores never authorize decisions. |
| Application submission and stage history | Apply for self, read own history | For jobs of an enabled company with active membership, read application reference, job, stage and stage history | Deny | No automatic submission or transition. Applying grants no access to a raw CV. |
| Application stage writes and dashboard | Own status and counts only | Manual valid stages and aggregates for own company | Deny | Scope counts before aggregation. After opt-out the recruiter can still process the existing application using those workflow fields. Hide profile links, skills, contact details, resume evidence and raw bytes. Profile deletion separately revokes personal projections. |
| Account controls, moderation and audit | Deny | Deny | Scoped moderation with audited reason and redacted operational views | A role alone cannot impersonate a user. |
| Delete resume or profile | Request for self, read own cleanup status | Deny | Inspect redacted cleanup status only | Cleanup worker purges affected resources and invalidates stale work. |
| AI usage, reservations and dispatch | Deny | Deny | Inspect redacted usage only | Owner authorizes cost. Operator reconciles under approval. Worker reserves before each paid dispatch. |
| Optional comparison, version history and advanced analytics | Deferred | Deferred | Deferred | FR-21 through FR-23 require change control. No MVP grant. |

## Negative review cases

A recruiter belonging to companies A and B must select an authorized context for each write. Company B cannot update an application to company A's job. Each shortlist belongs to its company independently of job or application state. Revoking membership between page load and submit denies the write. For a cross-company application read, neither the application nor inferred counts are returned.

A candidate changing an owner field, requesting another user's resume by identifier or replaying another user's upload token receives no resource or mutation. A deleted source cannot be retrieved through an old link. The storage-access design at TG-008 must enforce this revocation boundary.

A recruiter who loses discovery access cannot recover profile evidence from a previously saved shortlist. An admin with access to usage summaries cannot download CVs, assign itself recruiter membership or send paid requests. Authorization is evaluated again when a deferred write commits.

# Use cases

TG-003 v0.1.1 | ACCEPTED | 2026-11-29

The following contracts specify business behavior. Database schemas, endpoints and wire errors belong to later tasks. Each use case includes its validation and authorization guards at the point where a reviewer needs them.

## UC-01

**Sign in to a scoped workspace**

| Field | Execution contract |
|---|---|
| Related requirements | FR-01 |
| Actors | Anonymous visitor and account holder |
| Preconditions | An account can be registered as a candidate or was provisioned through an authorized process. |
| Main flow | Register a candidate, verify credentials, open the authorized workspace and sign out. |
| Alternative flow | An already provisioned recruiter signs in with assigned company access. |
| Exception flow | Reject invalid credentials generically. Reject expired sessions and privileged role fields on self-registration. |
| Postconditions | Sign-out ends the session under the approved session policy. |
| Validation | Validate session validity and account enablement on protected operations. |
| Authorization | Public registration grants candidate access only. Privileged provisioning requires an authorized process under TG-008. |
| Acceptance criteria | A candidate submitting an admin role receives no admin capability. An ended session cannot perform a protected write. |

[Business rule TG3-BR-01](BUSINESS-RULES.md#tg3-br-01)

## UC-02

**Correct a profile and change discovery consent**

| Field | Execution contract |
|---|---|
| Related requirements | FR-02 |
| Actors | Candidate |
| Preconditions | The authenticated candidate owns an active synthetic profile or is creating one. |
| Main flow | Create a private profile, review suggestions, submit a correction and explicitly choose eligibility. |
| Alternative flow | Opting out removes eligibility before the next recruiter read, including saved links. |
| Exception flow | Reject another candidate's edit and return a conflict for a stale edit. |
| Postconditions | Only current owner-approved values and visibility are effective. |
| Validation | Validate editable fields, current revision and synthetic fixture eligibility. |
| Authorization | Derive owner from session. Recruiter access is limited to eligible projected fields. |
| Acceptance criteria | A new profile is absent from recruiter search. Opt-out hides an earlier hit on direct lookup. |

[Business rule TG3-BR-02](BUSINESS-RULES.md#tg3-br-02)

## UC-03

**Publish and close a fictional vacancy**

| Field | Execution contract |
|---|---|
| Related requirements | FR-03 |
| Actors | Recruiter and moderating admin |
| Preconditions | The recruiter has an authorized company context, or permission to create its fictional company record. |
| Main flow | Create or edit the company within its assigned scope, draft the job, obtain moderation clearance, publish and later close it. |
| Alternative flow | Revise a draft and submit the new revision for clearance. A published content change returns it to draft. |
| Exception flow | Reject foreign-company edits, stale clearance and conflicting revisions. |
| Postconditions | Published jobs become discoverable. Closing bars new applications and preserves existing application history. |
| Validation | Require title, description, requirements, authorized company and valid transition. |
| Authorization | Only an authorized member edits or publishes. A scoped admin can clear or suppress a listing. |
| Acceptance criteria | An approval for an earlier revision cannot publish edited content. A closed listing accepts zero new applications. |

[Business rule TG3-BR-03](BUSINESS-RULES.md#tg3-br-03)

## UC-04

**Discover and save a job**

| Field | Execution contract |
|---|---|
| Related requirements | FR-04 |
| Actors | Visitor and candidate |
| Preconditions | A listing exists or the authorized result set is empty. |
| Main flow | Browse jobs, open a visible detail and save it to the candidate's account. |
| Alternative flow | Unsave an existing relationship. Repeat save or unsave converges on the requested state. |
| Exception flow | An inaccessible identifier exposes no draft detail. A retrieval failure produces an error. |
| Postconditions | At most one save exists for the candidate and job. A saved link respects current visibility. |
| Validation | Validate filters and stable page bounds. Distinguish an empty result from failure. |
| Authorization | Visitors browse visible listings. Only the signed-in owner changes saves. |
| Acceptance criteria | Two saves create one relationship. Closing the listing hides its public detail even via a previous save. |

[Business rule TG3-BR-04](BUSINESS-RULES.md#tg3-br-04)

## UC-05

**Apply and track status**

| Field | Execution contract |
|---|---|
| Related requirements | FR-05 |
| Actors | Candidate |
| Preconditions | The candidate is signed in. A new submission requires an eligible job at commit. Replaying a previously accepted submission requires current read access to that application. |
| Main flow | Check the candidate and job at write time, submit once and display own application history. |
| Alternative flow | If submission committed before closure and the response was lost, an identical retry returns the existing authorized application even after closure. A fresh submission after closure is rejected. |
| Exception flow | If closing wins before a new insert, reject it. A duplicate cannot create another history record. |
| Postconditions | One application starts at SUBMITTED with its initial history entry. |
| Validation | Use the candidate/job pair as the business identity. A replay with changed intent cannot overwrite an application. |
| Authorization | Candidate initiates only for self and reads only own applications. |
| Acceptance criteria | Concurrent submissions produce one logical application. A winning close prevents a later new application. |

[Business rule TG3-BR-05](BUSINESS-RULES.md#tg3-br-05)

## UC-06

**Review and advance an application**

| Field | Execution contract |
|---|---|
| Related requirements | FR-06 |
| Actors | Company recruiter and candidate reader |
| Preconditions | An application belongs to a job managed by the recruiter's current company. |
| Main flow | Open the company dashboard, inspect scoped information, choose a permitted next stage and refresh counts. |
| Alternative flow | Closing a job still permits review of its existing applications. An exact replay returns the prior outcome to an authorized caller. |
| Exception flow | Reject stale revision, foreign application and terminal-state edits without a new stage event. |
| Postconditions | The applicant sees the committed stage and the recruiter sees counts for their scope. |
| Validation | Validate expected stage, revision and allowed edge in STATE-TRANSITIONS.md. |
| Authorization | An enabled recruiter with active membership in the enabled job-owning company writes. After discovery opt-out, the application view exposes only application reference, job, stage and stage history. Candidate sees own status. Scores and workers cannot advance a stage. |
| Acceptance criteria | Two recruiters moving the same revision yield one committed decision and one history entry for it. |

[Business rule TG3-BR-06](BUSINESS-RULES.md#tg3-br-06)

## UC-07

**Upload a resume and obtain a processing reference**

| Field | Execution contract |
|---|---|
| Related requirements | FR-07 |
| Actors | Candidate and ingestion service |
| Preconditions | An active candidate owns the target profile and supplies a permitted synthetic fixture. |
| Main flow | Validate the supported text PDF/DOCX, stage private bytes, bind ownership and create the job, then return its reference. |
| Alternative flow | An exact replay with the same owner, request identity and content returns the same reference. |
| Exception flow | Reject unsafe size or content. If persistence fails after staging, leave no visible job and clean up unreferenced bytes. A scan discovered during parsing fails safely. |
| Postconditions | An accepted upload has a private source and PENDING job. Provider completion is asynchronous. |
| Validation | Within an owner scope, reuse of the same request identity with different bytes yields a conflict and leaves the original job intact. Check actual type, nonempty content, bounded size and decompression. SRS proposes 10 MiB. Public mode permits controlled synthetic fixtures only. |
| Authorization | Only an owner may upload or read own status. Worker access is task-scoped. |
| Acceptance criteria | Invalid fixtures yield safe errors. Retrying a lost acknowledgment cannot expose or duplicate another owner's object. |

[Business rule TG3-BR-07](BUSINESS-RULES.md#tg3-br-07)

## UC-08

**Process a resume after a worker interruption**

| Field | Execution contract |
|---|---|
| Related requirements | FR-08 |
| Actors | Processing worker and candidate status reader |
| Preconditions | A durable job references an accessible source and has remaining attempts. |
| Main flow | Claim an eligible job atomically, increment attempts, process outside the claim transaction and publish once after rechecking validity. |
| Alternative flow | Recover an expired claim with bounded backoff and a fresh claim token if attempts remain. |
| Exception flow | Permanent failure or exhausted attempts produces FAILED. Deletion cancels live work and fences stale completions. |
| Postconditions | The owner sees a durable status and at most one logical result for this processing version. |
| Validation | Use SRS proposed ceiling of three total attempts. Classify permanent input failures separately from transient outages. |
| Authorization | Only an assigned worker holding a current, unexpired claim may commit output. Expiry alone bars publication, including before recovery assigns another worker. Candidates read own status. |
| Acceptance criteria | After claim expiry, an old worker cannot complete over its successor. Cancellation wins against a later publication. |

[Business rule TG3-BR-08](BUSINESS-RULES.md#tg3-br-08)

## UC-09

**Review extracted and normalized qualifications**

| Field | Execution contract |
|---|---|
| Related requirements | FR-09, FR-10 |
| Actors | Extraction worker and candidate |
| Preconditions | An owned synthetic resume was parsed successfully and the provider gate permits the selected mode. |
| Main flow | Extract supported fields, validate schema and evidence locations, map known aliases and present suggestions to the owner. |
| Alternative flow | Missing education stays unknown. An ambiguous alias remains unmapped. The owner may correct the profile separately. |
| Exception flow | Reject malformed structure or unsupported facts. Treat embedded instructions as document text and invoke no document-directed action. |
| Postconditions | Validated suggestions remain separate from confirmed profile data. |
| Validation | Check evidence against the source revision, supported fields and taxonomy version. Exclude unrelated sensitive attributes. |
| Authorization | Worker uses minimum necessary redacted content. Only the candidate accepts edits to their profile. |
| Acceptance criteria | An absent credential stays unknown, a known alias retains its original spelling, and instructions embedded in a fixture trigger no action. |

[Business rule TG3-BR-09](BUSINESS-RULES.md#tg3-br-09)

## UC-10

**Search jobs or eligible fictional profiles**

| Field | Execution contract |
|---|---|
| Related requirements | FR-11, FR-12, FR-13, FR-20 |
| Actors | Candidate, authorized recruiter and search worker |
| Preconditions | The query specifies a permitted target corpus and bounded filters. |
| Main flow | Build or reuse compatible vectors, retrieve keyword and semantic lists, fuse ranks and return a stable page of authorized records. |
| Alternative flow | If semantic retrieval fails, show authorized keyword results labeled as degraded. An empty successful search displays an empty state. |
| Exception flow | If both paths fail show a retriable error. Exclude stale vectors and suppress revoked results before delivery. |
| Postconditions | Every returned item remains eligible, unique and associated with the actual retrieval mode. |
| Validation | Reject invalid filters. An item missing from one ranked list earns no contribution from that list. Match model, dimensions and text revision. Deduplicate by item per list before RRF. Use stable item ID for score ties. |
| Authorization | Candidates search visible jobs. Recruiters search opted-in synthetic profile projections only. Apply the same gate to direct lookup. |
| Acceptance criteria | Fixed lists reproduce order. An opted-out cached result is excluded even on fallback. Incompatible vectors never enter the same ranking. |

[Business rule TG3-BR-10](BUSINESS-RULES.md#tg3-br-10)

## UC-11

**Understand a job recommendation**

| Field | Execution contract |
|---|---|
| Related requirements | FR-14, FR-15 |
| Actors | Candidate |
| Preconditions | An owner profile and visible job have authorized evidence and identifiable versions. |
| Main flow | Inspect a recommendation, open component evidence and review supported, confirmed missing and unknown skills with learning directions. |
| Alternative flow | With insufficient evidence show unknown or unavailable components and indicate the limitation. |
| Exception flow | Discard incompatible or stale inputs. Never invent courses, qualifications or a hiring probability. |
| Postconditions | The candidate sees the basis and limitations of the recommendation. |
| Validation | Repeat fixed inputs and scoring version deterministically. Proposed weights and unknown aggregation await TG-034/042. |
| Authorization | Owner sees own fit. Recruiter cannot use this flow to shortlist or reject automatically. |
| Acceptance criteria | An unmentioned skill appears as unknown. A confirmed gap can receive guidance without an invented credential or score of zero for unknown evidence. |

[Business rule TG3-BR-11](BUSINESS-RULES.md#tg3-br-11)

## UC-12

**Shortlist an eligible fictional profile**

| Field | Execution contract |
|---|---|
| Related requirements | FR-16 |
| Actors | Authorized recruiter |
| Preconditions | An active company member sees an opted-in synthetic profile. |
| Main flow | Inspect allowed evidence, select the profile and save one company-scoped entry. |
| Alternative flow | Repeating the same selection returns the existing scoped entry. |
| Exception flow | Reject after opt-out, membership loss or deletion. Suppress stale content on subsequent reads. |
| Postconditions | The shortlist contains at most one entry per company/profile. Application stage is independent. |
| Validation | Recheck eligibility and membership when saving and displaying the entry. |
| Authorization | Only authorized members of the same company can use its shortlist. |
| Acceptance criteria | A profile may be shortlisted once by that company. The action neither creates an application nor moves an existing one. |

[Business rule TG3-BR-12](BUSINESS-RULES.md#tg3-br-12)

## UC-13

**Moderate a listing and inspect operational usage**

| Field | Execution contract |
|---|---|
| Related requirements | FR-17 |
| Actors | Admin |
| Preconditions | An enabled admin has moderation or operational inspection authority for the requested operation. |
| Main flow | Inspect authorized account/company/job metadata, apply a scoped control and review processing and usage summaries. |
| Alternative flow | An admin can suppress an already published listing. Disabling an account removes its effective access. |
| Exception flow | Reject missing privilege or stale decisions. If the audit write fails, roll back the administrative mutation. |
| Postconditions | The changed control and audit agree. Subsequent reads enforce suppression or disabled status. |
| Validation | Record actor, action, target, reason and time. Exclude raw resume, secrets and direct identifiers from operational logs. |
| Authorization | Admin controls do not grant company authorship, candidate impersonation or spending authority. |
| Acceptance criteria | A nonadmin request changes nothing. Suppression removes the listing from browse, direct detail and new applications. |

[Business rule TG3-BR-13](BUSINESS-RULES.md#tg3-br-13)

## UC-14

**Delete a resume or profile and follow cleanup**

| Field | Execution contract |
|---|---|
| Related requirements | FR-18 |
| Actors | Candidate and cleanup worker |
| Preconditions | The request identifies an owned profile or owned resume. |
| Main flow | Authenticate the owner, mark affected resources inaccessible, fence active workers, then purge source, derived text, vectors and caches. |
| Alternative flow | Repeated requests return the same cleanup status. Retry failed cleanup steps independently. |
| Exception flow | A storage failure leaves cleanup pending. A stale worker cannot republish after revocation. |
| Postconditions | Affected data stays inaccessible throughout cleanup. Record completion only for verified purges. Backup expiry follows TG-008. |
| Validation | A resume deletion covers its derivatives. Profile deletion covers owned resumes and personal projections in saved, shortlist and application views. Retain only authorized minimized history. |
| Authorization | Owner requests deletion. Cleanup service can purge only the affected scope. Admin sees redacted progress. |
| Acceptance criteria | A failed object purge leaves no visible search hit. A restore must reapply revocations before serving data. |

[Business rule TG3-BR-14](BUSINESS-RULES.md#tg3-br-14)

## UC-15

**Authorize and reconcile a synthetic provider experiment**

| Field | Execution contract |
|---|---|
| Related requirements | FR-19 |
| Actors | Product Owner, authorized operator and provider worker |
| Preconditions | Paid mode defaults off. A paid attempt requires explicit approval, current reconciled billing and a bounded worst-case charge. |
| Main flow | Check synthetic input and approval, reserve worst-case cost including fees and taxes, then dispatch. Record attempt, model/version, request and token usage with estimated cost and billing status. Reconcile once per attempt without logging source text or secrets. |
| Alternative flow | CI and default local work use a mock. After an ambiguous dispatch or timeout, retain the full hold. Duplicate delivery of the same attempt cannot redispatch it. A separately approved retry must fit alongside the outstanding hold. |
| Exception flow | Deny unaffordable, unpriced or unapproved work before dispatch. A retry needs a fresh affordable reservation and applicable approval. |
| Postconditions | Settled charges plus outstanding reservations consume headroom. On confirmed settlement replace the hold with the actual charge atomically. A confirmed non-dispatch releases its hold. Duplicate settlement has no further effect. If a bill exceeds the bound, record the full charge, suspend paid dispatch and reconcile with the owner. |
| Validation | Use the lesser of envelope remaining and USD 10 lifetime project allowance net of all incremental charges and holds. Proposed 5/2/3 allocation alone grants no permission. |
| Authorization | Only the Product Owner approves spending. An admin can inspect redacted usage. Public demo has no production provider key. |
| Acceptance criteria | With USD 1 remaining, two concurrent USD 0.70 reservations allow at most one dispatch. A duplicate settlement changes the ledger once. |

[Business rule TG3-BR-15](BUSINESS-RULES.md#tg3-br-15)

## End-to-end walkthroughs for owner review

**Candidate journey.** In UC-01 and UC-02, a fictional candidate creates a private profile and keeps recruiter discovery off. In UC-07 the candidate uploads a permitted fixture. UC-08 exposes the processing status while UC-09 proposes evidence-backed skills. The candidate corrects a suggestion and opens a published job through UC-04. UC-11 explains which requirements have evidence. Submitting through UC-05 gives the recruiter access to the scoped application projection while the profile stays outside recruiter discovery. UC-06 makes a manual stage change visible in the candidate's history.

**Recruiter journey.** In UC-03 a recruiter drafts a fictional vacancy for company A. UC-13 clears that revision. After publication the recruiter searches eligible profiles through UC-10 and manually shortlists one through UC-12. A colleague from company B cannot read A's shortlist. If the candidate opts out in UC-02, the profile disappears from direct and shortlist discovery reads. The company can continue processing a separately submitted application under UC-06.

**Failure and recovery.** A worker claims an upload under UC-08. If a separately approved synthetic experiment times out after dispatch, UC-15 retains the reservation. If the candidate then deletes the resume through UC-14, the worker cannot publish its late result or retry against the deleted source. Cleanup and billing reconciliation can finish independently. Neither requires restoring access to the resume.

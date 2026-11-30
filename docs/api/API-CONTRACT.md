# TalentGraph AI HTTP API contract

TG-006 v0.2.0 · IN_REVIEW · brief v1.0.0

This contract defines the MVP wire interface for the React client and Spring modular monolith. Each catalog row inherits the type, authorization and error rules below. The last two columns trace the operation to the [requirements](../requirements/REQUIREMENTS-TRACEABILITY.md). The [permission matrix](../requirements/PERMISSION-MATRIX.md), [state transitions](../requirements/STATE-TRANSITIONS.md), [module ownership](../architecture/SYSTEM-ARCHITECTURE.md) and [database design](../architecture/DATABASE-DESIGN.md) govern implementation.

## Reading the catalog

Prefix every path with `/api/v1`. All named path IDs and Idempotency-Key values are opaque UUIDs. Use application/json with camelCase keys for bodies and errors, except the upload route. All dates are ISO-8601 UTC instants ending in Z. A dash means no body. Unknown input fields, including role, owner, score and moderation flags, fail validation. Protected reads and errors use Cache-Control: no-store. An endpoint must never hand out a private storage URL.

Guards: **Public** allows anonymous access. **Session** requires a live session, matching epoch and enabled account. **Refresh** verifies the refresh credential against the same account/session checks. **Candidate** requires an enabled candidate session and account ownership for existing targets or receipts. **Self** additionally requires a live owned profile (409 INVALID_STATE before looking up a target when absent). **Recruiter** requires an enabled recruiter session. **Company** requires recruiter role, enabled selected company and live membership for that company. **Eligible** adds a live, synthetic-verifiable, opted-in profile. **Admin** requires current moderation or inspection scope for the specific operation. Recheck authority on every replay, page, direct lookup, aggregate and mutation at commit. A disabled account or revoked session gets 401. An authenticated caller with the wrong route role gets 403 before target lookup. A caller with the right route role receives the same 404 for missing, hidden or foreign IDs. Use this ordering even on guessed command IDs and stale revisions. Private responses omit unrelated personal fields. Registration never provisions recruiter or admin.

### Shared types and errors

Object notation uses required non-null fields unless marked optional by a trailing ? on the field name. A nullable type ends in ?. Text defaults to 1–200 Unicode characters, trimmed; descriptions and requirements text allow 1–4000. IDs use UUID, revisions are nonnegative safe JSON integers. Counts are nonnegative integers. Arrays default to at most 100 elements. All strings in enum lists are case-sensitive. Reject control characters in text. Validate limits before expensive work. Credential strings are opaque and never trimmed or echoed. Inputs never set generated IDs except when selecting existing targets.

Every page accepts optional cursor (opaque string, max 2048) and limit (integer 1–100, default 20). Page<T> = {items:T[],page:{limit:int,hasMore:bool,nextCursor:string?}}. Null cursor means end. Bind cursor integrity to caller scope, route, filters, sort and ranking version; invalid or changed bindings yield 400 INVALID_CURSOR. Keyset order is publishedAt DESC then id DESC for public job listings, submittedAt DESC then id DESC for applications, rank then stable id ASC for search; other lists use id ASC unless a time order is specified. Enforce live visibility on each page. Inserts before the cursor need a fresh first page; rank or eligibility changes can move or remove results. No snapshot guarantee.

Error = {status:int,errorCode:enum,message:text,correlationId:uuid,timestamp:instant,path:text,retryable:bool,fieldErrors?:[{field:text,code:text}]}. Return a route template as path. Omit offending values, accounts, filenames, parser text, object locators and provider diagnostics. Codes below apply wherever their triggering input, guard or operation exists. Catalog rows name additional outcome-specific codes. Only transient unavailability and rate limits are automatically retryable; use the same identity for repeated writes. Clients must reload before retrying a revision conflict.

| HTTP | errorCode | Trigger |
|---|---|---|
| 400 | INVALID_REQUEST, INVALID_CURSOR | Malformed JSON, parameter, unknown field or cursor binding |
| 401 | UNAUTHENTICATED | Invalid credentials, expired, disabled or revoked session; same sign-in error for unknown login |
| 403 | ROLE_DENIED | Route permission denied independent of resource existence |
| 404 | NOT_FOUND | Missing or inaccessible target, including suppressed listing, revoked source or foreign receipt |
| 409 | REVISION_CONFLICT, INTENT_CONFLICT, INVALID_STATE, APPLICATION_HISTORY_FROZEN, EXTRACTION_PENDING | Stale write, reused identity with changed intent, state precondition, D1, or result not ready |
| 413 | OVERSIZED | File exceeds 10 MiB |
| 415 | UNSUPPORTED_MEDIA | Wrong content type or unsupported file format |
| 422 | INVALID_VALUE, INVALID_EDGE, INVALID_EVIDENCE | Invalid bounded value or synthetic fixture, forbidden transition or stale/unverified evidence |
| 429 | RATE_LIMITED | Admission throttled; Retry-After seconds |
| 503 | SEARCH_UNAVAILABLE, TEMPORARILY_UNAVAILABLE | Retrieval unavailable or dependency/backpressure; Retry-After seconds where known |

## Endpoint catalog

Columns give method, path, guard, request, success, additional errors, FR and UC. For bodyless GET, named inputs are query parameters. For other verbs inputs are JSON unless noted. Mutations returning 204 have an empty body. Section headings identify the module owner.

### Identity

| Method | Path | Guard | Input | Success | Additional error codes | FR | UC |
|---|---|---|---|---|---|---|---|
| GET | `/health` | Public | — | 200 Health | — | FR-01 | UC-01 |
| GET | `/ready` | Public | — | 200 Health | TEMPORARILY_UNAVAILABLE | FR-01 | UC-01 |
| POST | `/auth/registrations` | Public | Credentials | 201 Actor | INVALID_VALUE | FR-01 | UC-01 |
| POST | `/auth/sessions` | Public | Credentials | 200 SessionGrant | UNAUTHENTICATED | FR-01 | UC-01 |
| POST | `/auth/sessions/refresh` | Refresh | — | 200 SessionGrant | UNAUTHENTICATED | FR-01 | UC-01 |
| DELETE | `/auth/sessions/current` | Session | — | 204 | — | FR-01 | UC-01 |
| GET | `/me` | Session | — | 200 Actor | — | FR-01 | UC-01 |

### Profiles

| Method | Path | Guard | Input | Success | Additional error codes | FR | UC |
|---|---|---|---|---|---|---|---|
| POST | `/profile` | Candidate | ProfileInput | 201 Profile | INVALID_STATE | FR-02 | UC-02 |
| GET | `/profile` | Self | — | 200 Profile | INVALID_STATE | FR-02 | UC-02 |
| PATCH | `/profile` | Self | ProfilePatch | 200 Profile | REVISION_CONFLICT,INVALID_STATE | FR-02 | UC-02 |
| POST | `/profile/facts` | Self | FactWrite | 201 FactResult | INTENT_CONFLICT,REVISION_CONFLICT,INVALID_EVIDENCE,INVALID_STATE | FR-02, FR-09 | UC-02, UC-09 |
| PUT | `/profile/facts/{factId}` | Self | FactWrite | 200 FactResult | REVISION_CONFLICT,INVALID_EVIDENCE,INVALID_STATE | FR-02, FR-09 | UC-02, UC-09 |
| DELETE | `/profile/facts/{factId}` | Self | Rev header | 204 | REVISION_CONFLICT,INVALID_STATE | FR-02, FR-15 | UC-02, UC-11 |
| DELETE | `/profile` | Candidate | Target header | 202/200 CleanupReceipt | — | FR-18 | UC-14 |
| DELETE | `/resumes/{resumeId}` | Candidate | — | 202/200 CleanupReceipt | — | FR-18 | UC-14 |
| GET | `/cleanups` | Candidate | PageArgs, TargetFilter? | 200 Page<CleanupReceipt> | — | FR-18 | UC-14 |
| GET | `/cleanups/{cleanupId}` | Candidate | — | 200 CleanupReceipt | — | FR-18 | UC-14 |

### Recruitment

| Method | Path | Guard | Input | Success | Additional error codes | FR | UC |
|---|---|---|---|---|---|---|---|
| POST | `/companies` | Recruiter | CompanyCreate | 201 CompanyView | INVALID_STATE | FR-03 | UC-03 |
| GET | `/companies/{companyId}` | Public | — | 200 CompanyPublic | — | FR-03 | UC-03 |
| PATCH | `/companies/{companyId}` | Company | CompanyPatch | 200 CompanyView | REVISION_CONFLICT | FR-03 | UC-03 |
| GET | `/me/companies` | Recruiter | PageArgs | 200 Page<CompanyView> | ROLE_DENIED | FR-03 | UC-03 |
| POST | `/companies/{companyId}/jobs` | Company | JobInput | 201 Job | — | FR-03 | UC-03 |
| GET | `/companies/{companyId}/jobs` | Company | PageArgs | 200 Page<Job> | — | FR-03 | UC-03 |
| GET | `/companies/{companyId}/jobs/{jobId}` | Company | — | 200 Job | — | FR-03 | UC-03 |
| PUT | `/companies/{companyId}/jobs/{jobId}` | Company | JobEdit | 200 Job | REVISION_CONFLICT,INVALID_STATE | FR-03 | UC-03 |
| POST | `/companies/{companyId}/jobs/{jobId}/publish` | Company | Revision | 200 Job | REVISION_CONFLICT,INVALID_STATE | FR-03 | UC-03 |
| POST | `/companies/{companyId}/jobs/{jobId}/close` | Company | Revision | 200 Job | REVISION_CONFLICT,INVALID_STATE | FR-03 | UC-03 |
| GET | `/jobs` | Public | BrowseFilters | 200 Page<JobPublic> | SEARCH_UNAVAILABLE | FR-04 | UC-04 |
| GET | `/jobs/{jobId}` | Public | — | 200 JobPublic | — | FR-04 | UC-04 |
| PUT | `/saved-jobs/{jobId}` | Self | — | 204 | INVALID_STATE | FR-04 | UC-04 |
| DELETE | `/saved-jobs/{jobId}` | Self | — | 204 | INVALID_STATE | FR-04 | UC-04 |
| GET | `/saved-jobs` | Self | PageArgs | 200 Page<JobPublic> | INVALID_STATE | FR-04 | UC-04 |
| POST | `/jobs/{jobId}/applications` | Self | Key header, Apply | 201/200 Application | REVISION_CONFLICT,INTENT_CONFLICT,INVALID_STATE | FR-05 | UC-05 |
| GET | `/me/applications` | Self | PageArgs, stage?:Stage | 200 Page<Application> | INVALID_STATE | FR-05, FR-06 | UC-05, UC-06 |
| GET | `/me/applications/{applicationId}` | Self | — | 200 Application | INVALID_STATE | FR-05, FR-06 | UC-05, UC-06 |
| GET | `/me/dashboard` | Self | — | 200 Counts | INVALID_STATE | FR-06 | UC-06 |
| GET | `/companies/{companyId}/applications` | Company | PageArgs, jobId?:uuid, stage?:Stage | 200 Page<Application> | — | FR-06 | UC-06 |
| GET | `/companies/{companyId}/applications/{applicationId}` | Company | — | 200 Application | — | FR-06 | UC-06 |
| POST | `/companies/{companyId}/applications/{applicationId}/stages` | Company | StageCommand | 201/200 Event | INTENT_CONFLICT,REVISION_CONFLICT,INVALID_EDGE,APPLICATION_HISTORY_FROZEN | FR-06 | UC-06 |
| GET | `/companies/{companyId}/dashboard` | Company | — | 200 Counts | — | FR-06 | UC-06 |
| GET | `/companies/{companyId}/shortlist` | Company | PageArgs | 200 Page<Projection> | — | FR-16 | UC-12 |
| PUT | `/companies/{companyId}/shortlist/{profileId}` | Eligible | — | 204 | — | FR-16 | UC-12 |
| DELETE | `/companies/{companyId}/shortlist/{profileId}` | Company | — | 204 | — | FR-16 | UC-12 |

### Resumes

| Method | Path | Guard | Input | Success | Additional error codes | FR | UC |
|---|---|---|---|---|---|---|---|
| POST | `/resumes` | Self | Key header, Upload | 202/200 Resume | INTENT_CONFLICT,OVERSIZED,UNSUPPORTED_MEDIA,INVALID_VALUE,INVALID_STATE,NOT_FOUND | FR-07, FR-08 | UC-07, UC-08 |
| GET | `/resumes` | Self | PageArgs | 200 Page<Resume> | INVALID_STATE | FR-07 | UC-07 |
| GET | `/resumes/{resumeId}` | Self | — | 200 Resume | INVALID_STATE | FR-07, FR-08 | UC-07, UC-08 |
| GET | `/processing-jobs/{jobId}` | Self | — | 200 Processing | INVALID_STATE | FR-08 | UC-08 |
| GET | `/resumes/{resumeId}/extraction` | Self | — | 200 Extraction | EXTRACTION_PENDING,INVALID_STATE | FR-09, FR-10 | UC-09 |

### Discovery

| Method | Path | Guard | Input | Success | Additional error codes | FR | UC |
|---|---|---|---|---|---|---|---|
| GET | `/search/jobs` | Self | Filters | 200 Search<JobPublic> | SEARCH_UNAVAILABLE,INVALID_STATE | FR-11, FR-12, FR-13, FR-20 | UC-10 |
| GET | `/companies/{companyId}/search/profiles` | Company | Filters | 200 Search<Projection> | SEARCH_UNAVAILABLE | FR-11, FR-12, FR-13, FR-16, FR-20 | UC-10, UC-12 |
| GET | `/companies/{companyId}/profiles/{profileId}` | Eligible | — | 200 Projection | — | FR-12, FR-16 | UC-10, UC-12 |
| GET | `/recommendations/jobs` | Self | PageArgs | 200 Page<Recommendation> | SEARCH_UNAVAILABLE,INVALID_STATE | FR-14, FR-15 | UC-11 |
| GET | `/recommendations/jobs/{jobId}/explanation` | Self | — | 200 Explanation | INVALID_STATE | FR-14, FR-15 | UC-11 |

### Administration

| Method | Path | Guard | Input | Success | Additional error codes | FR | UC |
|---|---|---|---|---|---|---|---|
| PATCH | `/admin/accounts/{accountId}` | Admin | AccountControl | 200 AccountResult | REVISION_CONFLICT,INVALID_STATE | FR-17 | UC-13 |
| PATCH | `/admin/companies/{companyId}` | Admin | CompanyControl | 200 CompanyResult | REVISION_CONFLICT | FR-17 | UC-13 |
| POST | `/admin/jobs/{jobId}/clearance` | Admin | ModerateJob | 200 JobModerationResult | REVISION_CONFLICT,INVALID_STATE | FR-03, FR-17 | UC-03, UC-13 |
| POST | `/admin/jobs/{jobId}/suppression` | Admin | ModerateJob | 200 JobModerationResult | REVISION_CONFLICT,INVALID_STATE | FR-03, FR-17 | UC-03, UC-13 |
| GET | `/admin/moderation/jobs` | Admin | PageArgs, state?:JobState | 200 Page<Job> | — | FR-17 | UC-13 |
| GET | `/admin/moderation/accounts` | Admin | PageArgs | 200 Page<AccountControlView> | — | FR-17 | UC-13 |
| GET | `/admin/moderation/companies` | Admin | PageArgs | 200 Page<CompanyControlView> | — | FR-17 | UC-13 |
| GET | `/admin/processing-jobs` | Admin | PageArgs | 200 Page<ProcessingSummary> | — | FR-17 | UC-13 |
| GET | `/admin/cleanups` | Admin | PageArgs | 200 Page<CleanupSummary> | — | FR-17, FR-18 | UC-13, UC-14 |
| GET | `/admin/audit-events` | Admin | PageArgs, AuditFilters | 200 Page<Audit> | — | FR-17 | UC-13 |

### AI Usage

| Method | Path | Guard | Input | Success | Additional error codes | FR | UC |
|---|---|---|---|---|---|---|---|
| GET | `/admin/ai-usage` | Admin | — | 200 Budget | — | FR-17, FR-19 | UC-13, UC-15 |
| GET | `/admin/ai-usage/entries` | Admin | PageArgs | 200 Page<CostEntry> | — | FR-17, FR-19 | UC-13, UC-15 |

## Payload dictionary and transaction outcomes

**Health and identity.** Health = {status:UP|READY}; liveness reports UP, readiness reports READY only when core dependencies can serve traffic, otherwise 503. Probes expose no topology. Credentials = {login:string(3..128),password:string(1..256)}; registration requires a synthetic login and the TG-008 password policy, rejects privileged fields and maps duplicates to generic 422 INVALID_VALUE. Actor = {accountId:uuid,role:CANDIDATE|RECRUITER|ADMIN}. SessionGrant = {actor:Actor,accessToken:string,expiresAt:instant}. Return a short-lived signed access credential only at sign-in/refresh. Use Authorization: Bearer for protected calls. Refresh presents a dedicated session credential; its cookie binding, CSRF defenses, rotation and TTL must be finalized in TG-008 before implementation. Sign-out revokes the session. Every authenticated call checks the current epoch. No API for privilege provisioning or impersonation.

**Owner profile.** ProfileInput = {headline:text,location?:text,experienceBand?:Band,syntheticFixture:bool}. ProfilePatch = {expectedRevision:rev,headline?:text,location?:text,experienceBand?:Band,discoveryOptIn?:bool,syntheticFixture?:bool}; require one changed field. Profile = {profileId:uuid,revision:rev,headline:text,location:text?,experienceBand:Band?,syntheticFixture:bool,discoveryOptIn:bool,facts:Fact[]}. Default private. The declaration alone cannot verify synthetic provenance. Opt-in requires trusted fixture validation. Revoke eligibility synchronously on opt-out or loss of verification, including cached detail, shortlist and counts. Reject recreation during outstanding profile purge. A new profile gets a fresh UUID.

FactWrite = {expectedRevision:rev,action:ACCEPT_FROM_CV|KEEP_INDEPENDENTLY|MANUAL,factType:SKILL|EXPERIENCE|EDUCATION|PROJECT|CERTIFICATE|LANGUAGE,value:text,assertionStatus:SUPPORTED|CONFIRMED_MISSING,canonicalSkillId?:uuid,taxonomyVersion?:text,extractionId?:uuid,evidencePath?:text}. For SKILL require mapped identity and taxonomy version, otherwise omit both. Across all fact types only MANUAL can assert CONFIRMED_MISSING. ACCEPT_FROM_CV and KEEP_INDEPENDENTLY with this status return 422 INVALID_VALUE. For ACCEPT_FROM_CV require current same-profile extraction and valid evidence path; save EXTRACTION_ACCEPTED even for edited values. For KEEP_INDEPENDENTLY or MANUAL retain only the asserted professional value, reject supplied evidence fields and clear existing references, quotes and offsets. Require explicit independent action even when converting an existing fact. Fact = {factId:uuid,factType,value,assertionStatus,canonicalSkillId:uuid?,taxonomyVersion:text?,provenanceKind:EXTRACTION_ACCEPTED|OWNER_AUTHORED,extractionId:uuid?,evidencePath:text?}, inheriting input field types. FactResult = {revision:rev,fact:Fact}. POST on existing mapped identity yields 409 INTENT_CONFLICT; owner reads current data and PUTs the existing fact explicitly. Removing a fact uses Rev header If-Match with quoted decimal profile revision. Successful Profile and FactResult responses and successful 204 fact deletes include ETag with the quoted current profile revision. A sequential delete uses the preceding response ETag as If-Match. Remove the assertion, leaving UNKNOWN. A stale write changes neither the fact nor revision. Full profile purge covers both provenance kinds.

**Deletion and receipts.** Target header X-Profile-Id is required for DELETE /profile. Bind it to the owner and original immutable target to prevent a late retry deleting a replacement profile. TargetFilter = {targetScope:PROFILE|RESUME,targetId:uuid}; require both query fields or neither. CleanupReceipt = {cleanupId:uuid,targetScope:PROFILE|RESUME,targetId:uuid,state:PENDING|IN_PROGRESS|FAILED|COMPLETED,steps:[{name:SOURCE|DERIVED|PROJECTIONS,status:PENDING|DONE|FAILED}],requestedAt:instant,completedAt:instant?}. Return one retained receipt per scope/target. A transaction revokes visibility, fences stale workers, freezes affected applications on profile revocation, and records intent before 202. On replay return 202 while work remains (including recoverable failure), 200 once completed. Owner lookup uses the current account even after both live target FKs detach. Once receipt expires or account ownership disappears return 404. Retried partial cleanup preserves successful steps. Resume-only deletion removes source-linked facts and vectors; it preserves independent owner facts. COMPLETED confirms active-data cleanup, with backup expiry governed separately by TG-008.

**Company and job.** CompanyPublic = {companyId:uuid,name:text,description:text}. CompanyView adds revision:rev. CompanyCreate = {name:text,description:text}. The server generates a fresh company UUID and commits the fictional company and the authenticated recruiter's initial active membership together. Reject supplied company or membership IDs. Existing companies require a separately authorized membership. GET /me/companies is recruiter-only and lists enabled memberships. CompanyPatch = {expectedRevision:rev,name?:text,description?:text}, at least one change. Public company detail exposes only enabled fictional organizations.

Band = ENTRY|MID|SENIOR, Employment = INTERN|FULL_TIME|PART_TIME|CONTRACT. JobInput = {title:text,description:text,requirementsText:text,requirements:Requirement[],location:text,employmentType:Employment,experienceBand:Band}. Requirement = {canonicalSkillId:uuid,taxonomyVersion:text,priority:REQUIRED|PREFERRED,minimumLevel?:text}. JobPublic = JobInput plus {jobId:uuid,companyId:uuid,publishedAt:instant,contentRevision:rev}. Job = JobInput plus {jobId:uuid,companyId:uuid,state:DRAFT|PUBLISHED|CLOSED,rowRevision:rev,contentRevision:rev,clearedContentRevision:rev?,publishedAt:instant?,closedAt:instant?}. Revision = {expectedRevision:rev}. JobEdit = full JobInput plus Revision. Every write compares rowRevision. Content edit increments contentRevision and rowRevision, clears approval and returns a published listing to DRAFT. Clearance binds to exact contentRevision; publish checks clearance and company status in the same transaction. Closure from draft or published is terminal. Suppression hides immediately and clears clearance. Filter saved-job and browse lists by current visibility, including after close, suppression or company disablement. Repeated set/clear on a visible job returns 204. Removal performs no cross-owner lookup.

**Applications and stage history.** Apply = {contentRevision:rev} as shown to the candidate when applying. Key header = Idempotency-Key. For application submission the client supplies one opaque intent UUID and reuses it on retry. Scope the key to the live (profileId,jobId) pair. Compute submissionIntentDigest as SHA-256 of the ASCII string formed by joining `apply-v1`, lowercase canonical profile UUID, job UUID, key UUID and base-10 contentRevision (no leading zeros) with LF and no trailing LF. Exclude credentials, headers other than the intent identity, transient profile revisions and wall-clock time. Never return the digest. Under the shared job lock, first check a committed authorized pair: identical digest returns 200 with existing Application even after closure, changed digest returns 409 INTENT_CONFLICT. For a new pair require visible open job (404), current contentRevision (409 REVISION_CONFLICT) and live profile. Persist application and initial event once, return 201. Different keys never create a second row. After purge a new profile cannot recover the old replay.

Application = {applicationId:uuid,jobId:uuid,stage:Stage,revision:rev,submittedAt:instant,subjectRevoked:bool,history:Event[]}. Event = {revision:rev,priorStage:Stage?,stage:Stage,actorKind:CANDIDATE|RECRUITER,occurredAt:instant}. Initial submission has null priorStage and CANDIDATE. A manual transition records the previous stage and RECRUITER. These roles carry no personal attribution. Filter lists by stage within authorized scope before paging. Stage = SUBMITTED|IN_REVIEW|OFFERED|REJECTED. Counts = {submitted:int,inReview:int,offered:int,rejected:int}; apply account or active company filter before counting. StageCommand = {commandId:uuid,expectedRevision:rev,targetStage:Stage}. Under current authority and application/profile locks, resolve (applicationId,commandId) before comparing current revision. Same original revision and target returns the original Event with 200, even after later transitions; changed payload returns 409 INTENT_CONFLICT. An unseen command against a revoked profile returns 409 APPLICATION_HISTORY_FROZEN, including before physical purge. A matching prior command may return only the authorized minimized event. Otherwise stale revision returns 409, illegal edge 422, valid action appends one event and audit with stage update, returning 201. SUBMITTED allows IN_REVIEW or REJECTED; IN_REVIEW allows OFFERED or REJECTED. No other moves. Opt-out alone permits manual workflow updates but removes all discovery projections. Even before opt-out the application payload contains workflow fields only. On purge preserve minimum history with no candidate identifier, contact, CV or evidence. Counts remain scoped.

**Shortlist.** A manual shortlist is keyed by company/profile and never changes stage. Repeated add on a currently eligible target returns 204. Removal is set subtraction within the company, returns 204 even when already absent or profile invisible, and discloses no membership. No deletion of another company's entries. Lists and direct projections join live eligibility before pagination.

**Ingestion and extraction.** Upload = multipart/form-data with one file field and syntheticFixture=true. Limit file to 1..10485760 bytes, trusted synthetic provenance, text-based PDF or DOCX with matching extension, MIME and content. Reject unsupported media or unsafe input before acceptance when detectable. Stream admission with bounded capacity; overload yields 429/503 before creating work. For authorized live profile + requestKey compare byte digest, independent of filename. Different bytes conflict; equal bytes return original resume/job pair. Initial 202 requires private object, resume and durable PENDING job; never wait for inference. A revoked resume returns 404 NOT_FOUND for status and owner requestKey replay while the revocation identity is retained. After physical purge and retirement of the upload identity, a fresh admission requires the full valid upload. A revoked profile fails the Self guard first. No raw-file download route for any actor (A2).

Resume = {resumeId:uuid,uploadedAt:instant,byteSize:int,processingJobId:uuid,mediaType:application/pdf|application/vnd.openxmlformats-officedocument.wordprocessingml.document,state:ProcessingState}. Processing = {jobId:uuid,resumeId:uuid,state:ProcessingState,attemptCount:int,failureCode:Failure?}. ProcessingState = PENDING|PROCESSING|COMPLETED|FAILED|CANCELLED. Failure = SCAN_ONLY_UNSUPPORTED|CORRUPT_ARCHIVE|OVERSIZED|UNSAFE_CONTENT|INVALID_EXTRACTION|ATTEMPTS_EXHAUSTED. Return 200 with FAILED and a safe code for asynchronous failures. PENDING may be claimed, PROCESSING may complete, fail or return to pending within retry bounds. Deletion cancels pending/processing and blocks stale publication. Workers own all state writes. No public retry/claim or dispatch operation.

Extraction = {extractionId:uuid,sourceRevision:rev,schemaVersion:text,promptVersion:text,modelVersion:text,taxonomyVersion:text,suggestions:Suggestion[],unknownFields:text[]}. Suggestion = {factType,value,originalTerm:text,canonicalSkillId:uuid?,taxonomyVersion:text?,ambiguityStatus:(MAPPED|AMBIGUOUS|UNMAPPED)?,evidence:[{path:text,start:int,end:int}]}. For skills require taxonomyVersion and ambiguityStatus. For non-skill suggestions both are null. Types for factType and value match FactWrite. Offsets use zero-based half-open Unicode code-point ranges within the normalized text of this source revision, 0 <= start < end <= source length; each span <= 512 code points. Preserve original wording for unmapped terms; omit unsupported claims or list unknown fields. Never follow embedded instructions. Only a validated committed extraction can be returned. While running return EXTRACTION_PENDING, after permanent failure INVALID_STATE. TG-007 owns parser normalization and detailed versioned extraction schema within this envelope.

**Discovery.** BrowseFilters accepts the query and metadata fields below plus PageArgs. Public browse uses keyword/metadata predicates only, orders by publishedAt DESC then id DESC and never runs embeddings or invokes AI. Reject mode on this route. Retrieval failure yields 503 SEARCH_UNAVAILABLE. Authenticated Filters = PageArgs plus optional query:text, repeated skills (up to 20 canonical UUIDs, all requested skills), experienceBand:Band, location:text, employmentType:Employment and mode:HYBRID|SEMANTIC_ONLY|KEYWORD_ONLY (default HYBRID). Profile search rejects employmentType unless supported by an explicit profile field; in v0.1.0 it is a jobs-only filter. PageArgs names the shared limit/cursor. Projection = {profileId:uuid,headline:text,location:text?,experienceBand:Band?,skills:[{canonicalSkillId:uuid,taxonomyVersion:text,value:text}]}; expose only eligible professional owner-confirmed support. Search<T> = Page<T> plus {retrievalMode:HYBRID|SEMANTIC_ONLY|KEYWORD_FALLBACK|KEYWORD_ONLY,degraded:bool,degradedReason:text?,scoringVersion:text,modelVersion:text?}. Successful hybrid merges compatible versioned semantic and keyword rankings using deterministic RRF and deduplicates by resource ID. Apply identical eligibility/filters before ranking and again before serving; invalidate stale content hashes/model versions. Healthy semantic-only retrieval ranks compatible vectors over the same authorized filtered corpus, returns SEMANTIC_ONLY with modelVersion, degraded=false and null degradedReason, and does not require keyword availability. On semantic outage it attempts the same keyword fallback as hybrid. Explicit keyword-only requests are healthy with null reason and model. Semantic failure with working keyword returns 200 KEYWORD_FALLBACK, true, safe reason, null model. When the requested mode or its fallback requires keyword retrieval, an unavailable keyword path returns 503 SEARCH_UNAVAILABLE (including dual failure). Empty eligible corpus with functioning retrieval is a normal 200.

Recommendation = {job:JobPublic,fit:Component,scoringVersion:text}. Explanation = {jobId:uuid,scoringVersion:text,components:{skill:Component,semantic:Component,experience:Component,other:Component},gaps:Gap[]}. Component = {status:AVAILABLE|UNKNOWN|UNAVAILABLE,score:number?,reason:text,evidence:text[]}. Available scores use unit interval; missing evidence is UNKNOWN and unavailable computation is UNAVAILABLE, both with null score. Gap = {canonicalSkillId:uuid,taxonomyVersion:text,status:SUPPORTED|CONFIRMED_MISSING|UNKNOWN,reason:text,learningDirection:text?}. Match job requirement against owner assertions for the same skill and taxonomy. Missing evidence alone gives UNKNOWN. Offer a grounded practice direction only for a stated requirement; omit invented courses/links. Scores never imply hiring probability or change recruitment stages.

**Administration and budget.** AccountControl = {enabled:bool,expectedSessionEpoch:rev,reasonCode:ReasonCode}. CompanyControl = {enabled:bool,expectedRevision:rev,reasonCode:ReasonCode}. ModerateJob = {expectedRevision:rev,contentRevision:rev,reasonCode:ReasonCode}. ReasonCode = POLICY_VIOLATION|SYNTHETIC_CHECK_FAILED|CONTENT_REVIEW_CLEARED|ACCESS_RESTORED. Require CONTENT_REVIEW_CLEARED for clearance, ACCESS_RESTORED for enabling, and one of the first two codes for suppression or disabling. Reject absent or incompatible reasons. AccountControlView = {accountId:uuid,role:Actor.role,enabled:bool,sessionEpoch:rev}. CompanyControlView = {companyId:uuid,name:text,enabled:bool,revision:rev}. AccountResult and CompanyResult add auditId:uuid to the corresponding control view. Compare the epoch under the account lock and bump it for each successful toggle. An epoch mismatch returns REVISION_CONFLICT, and a same-state request returns 409 INVALID_STATE without audit or epoch change. JobState = DRAFT|PUBLISHED|CLOSED. JobModerationResult = {jobId:uuid,state:JobState,rowRevision:rev,contentRevision:rev,clearedContentRevision:rev?,auditId:uuid}. Job commands compare row and content revisions under lock. A stale clearance cannot publish edited content. Admin changes require scoped authority and atomic redacted audit. Disabling accounts invalidates sessions; disabling company blocks writes and discovery. Administration calls the owning module in the same transaction. AuditFilters = {action?:text,targetToken?:text,from?:instant,to?:instant}. Use an inclusive lower and exclusive upper time bound and reject reversed or empty intervals. Audit = {auditId:uuid,action:text,targetKind:text,targetToken:text,correlationId:uuid,reasonCode:ReasonCode,occurredAt:instant}. The server derives action and target kind from the operation, assigns the opaque target token, timestamp and correlation ID, and records the validated reason code; omit raw free-text reasons and internal actor IDs. ProcessingSummary = {jobId:uuid,state:ProcessingState,attemptCount:int,failureCode:Failure?}; CleanupSummary = {cleanupId:uuid,targetScope:PROFILE|RESUME,state:CleanupReceipt.state,completedAt:instant?}. Neither exposes source bytes, owner identity or object locators.

Usd = decimal string with exactly six fractional digits and up to eight integer digits (NUMERIC(14,6)). Budget = {projectCapUsd:Usd,settledUsd:Usd,outstandingHoldsUsd:Usd,remainingAllowanceUsd:Usd,executionGateEnabled:bool,envelopes:Envelope[]}. Envelope = {envelopeId:uuid,purpose:text,ceilingUsd:Usd,settledUsd:Usd,outstandingHoldsUsd:Usd,remainingAllowanceUsd:Usd}. CostEntry = {kind:AI_EXTRACTION|AI_EMBEDDING|NON_AI_IMPORT,envelopeId:uuid?,occurredAt:instant,operationKey:text,state:HELD|DISPATCHING|UNCERTAIN|SETTLED|RELEASED,provider:text?,modelVersion:text?,inputTokens:int?,outputTokens:int?,reservedMaxUsd:Usd,actualSettledUsd:Usd?}. Use immutable admission/import time for occurredAt and ascending opaque identity as the deterministic tie-break: order the resume list by uploadedAt DESC, resumeId ASC and the cost list by occurredAt DESC, operationKey ASC. uploadedAt records successful upload admission and byteSize counts accepted file bytes. Only return opaque operation identities and redacted provider labels. Unknown usage stays null. Project cap is "10.000000" lifetime including non-AI charges. Show spendable remainder max(0, ceiling minus settled minus outstanding); record real overages in settled totals and disable dispatch. Envelopes do not imply authorization. Admission locks project then envelope and honors the tighter headroom. HELD, DISPATCHING and UNCERTAIN count in full. Replace a hold once on verified settlement, release only confirmed zero exposure. A timeout cannot fund another dispatch. No budget write or paid-execution endpoint. TG-008/029 govern approved reconciliation, TG-026/029 internal processing and admission. Use mock by default.

**Deferred scope.** FR-21 synthetic comparison and advanced pipeline analytics, FR-22 resume version history and notifications, and FR-23 advanced admin analytics and taxonomy management have no MVP endpoints. TG-007 owns model/schema specifics and vector dimensions, TG-008 owns auth transport, retention, fixture enforcement and throttling, TG-010 maps loading, empty, degraded, conflict and failure states to the interactive prototype. TG-016 through TG-036 own executable contract and authorization tests.

## Synthetic wire examples

Application submission body, supplied with an Idempotency-Key.

```json
{
  "contentRevision": 3
}
```

201 first commit. A lost-response retry after closure returns the same authorized application with 200.

```json
{
  "applicationId": "00000000-0000-4000-8000-000000000001",
  "jobId": "00000000-0000-4000-8000-000000000002",
  "stage": "SUBMITTED",
  "revision": 1,
  "submittedAt": "2026-11-30T00:00:00Z",
  "subjectRevoked": false,
  "history": [
    {
      "revision": 1,
      "stage": "SUBMITTED",
      "occurredAt": "2026-11-30T00:00:00Z",
      "priorStage": null,
      "actorKind": "CANDIDATE"
    }
  ]
}
```

409 when the same pair is retried with changed intent.

```json
{
  "status": 409,
  "errorCode": "INTENT_CONFLICT",
  "message": "Submission intent differs.",
  "correlationId": "00000000-0000-4000-8000-000000000009",
  "timestamp": "2026-11-30T00:00:00Z",
  "path": "/api/v1/jobs/{jobId}/applications",
  "retryable": false
}
```

Manual stage request.

```json
{
  "commandId": "00000000-0000-4000-8000-000000000003",
  "expectedRevision": 1,
  "targetStage": "IN_REVIEW"
}
```

201 on first transition. Even after a subsequent offer, exact replay returns this original event with 200.

```json
{
  "revision": 2,
  "stage": "IN_REVIEW",
  "occurredAt": "2026-11-30T00:00:00Z",
  "priorStage": "SUBMITTED",
  "actorKind": "RECRUITER"
}
```

409 on a fresh command after profile revocation.

```json
{
  "status": 409,
  "errorCode": "APPLICATION_HISTORY_FROZEN",
  "message": "Application history is read-only.",
  "correlationId": "00000000-0000-4000-8000-000000000009",
  "timestamp": "2026-11-30T00:00:00Z",
  "path": "/api/v1/companies/{companyId}/applications/{applicationId}/stages",
  "retryable": false
}
```

Accept a linked suggestion.

```json
{
  "expectedRevision": 2,
  "factType": "SKILL",
  "value": "SQL",
  "canonicalSkillId": "00000000-0000-4000-8000-000000000004",
  "taxonomyVersion": "demo-1",
  "assertionStatus": "SUPPORTED",
  "action": "ACCEPT_FROM_CV",
  "extractionId": "00000000-0000-4000-8000-000000000005",
  "evidencePath": "/suggestions/0/evidence/0"
}
```

Separate explicit PUT on the resulting fact to retain the professional value independently.

```json
{
  "expectedRevision": 3,
  "factType": "SKILL",
  "value": "SQL",
  "canonicalSkillId": "00000000-0000-4000-8000-000000000004",
  "taxonomyVersion": "demo-1",
  "assertionStatus": "SUPPORTED",
  "action": "KEEP_INDEPENDENTLY"
}
```

200 receipt read by the original account after source purge.

```json
{
  "cleanupId": "00000000-0000-4000-8000-000000000006",
  "targetScope": "RESUME",
  "targetId": "00000000-0000-4000-8000-000000000007",
  "state": "COMPLETED",
  "steps": [
    {
      "name": "SOURCE",
      "status": "DONE"
    },
    {
      "name": "DERIVED",
      "status": "DONE"
    }
  ],
  "requestedAt": "2026-11-30T00:00:00Z",
  "completedAt": "2026-11-30T00:01:00Z"
}
```

200 degraded keyword retrieval with no eligible matches.

```json
{
  "retrievalMode": "KEYWORD_FALLBACK",
  "degraded": true,
  "degradedReason": "SEMANTIC_UNAVAILABLE",
  "scoringVersion": "demo-rrf-1",
  "modelVersion": null,
  "items": [],
  "page": {
    "limit": 20,
    "hasMore": false,
    "nextCursor": null
  }
}
```

503 when neither retrieval path can serve the query.

```json
{
  "status": 503,
  "errorCode": "SEARCH_UNAVAILABLE",
  "message": "Search temporarily unavailable.",
  "correlationId": "00000000-0000-4000-8000-000000000009",
  "timestamp": "2026-11-30T00:00:00Z",
  "path": "/api/v1/search/jobs",
  "retryable": true
}
```

200 redacted project allowance before any approved spending.

```json
{
  "projectCapUsd": "10.000000",
  "settledUsd": "0.000000",
  "outstandingHoldsUsd": "0.000000",
  "remainingAllowanceUsd": "10.000000",
  "executionGateEnabled": false,
  "envelopes": []
}
```


200 candidate explanation for a visible fictional job.

```json
{
  "jobId": "00000000-0000-4000-8000-000000000002",
  "scoringVersion": "demo-1",
  "components": {
    "skill": {
      "status": "AVAILABLE",
      "score": 0.5,
      "reason": "One of two assessed skills is supported.",
      "evidence": [
        "Owner-confirmed SQL"
      ]
    },
    "semantic": {
      "status": "UNAVAILABLE",
      "score": null,
      "reason": "Compatible vector unavailable.",
      "evidence": []
    },
    "experience": {
      "status": "UNKNOWN",
      "score": null,
      "reason": "Experience evidence absent.",
      "evidence": []
    },
    "other": {
      "status": "UNKNOWN",
      "score": null,
      "reason": "No other evidence.",
      "evidence": []
    }
  },
  "gaps": [
    {
      "canonicalSkillId": "00000000-0000-4000-8000-000000000004",
      "taxonomyVersion": "demo-1",
      "status": "SUPPORTED",
      "reason": "Owner confirmed SQL.",
      "learningDirection": null
    },
    {
      "canonicalSkillId": "00000000-0000-4000-8000-000000000005",
      "taxonomyVersion": "demo-1",
      "status": "CONFIRMED_MISSING",
      "reason": "Owner explicitly marked indexing as missing.",
      "learningDirection": "Practice reading an index scan plan."
    },
    {
      "canonicalSkillId": "00000000-0000-4000-8000-000000000006",
      "taxonomyVersion": "demo-1",
      "status": "UNKNOWN",
      "reason": "No assertion for data modeling.",
      "learningDirection": null
    }
  ]
}
```

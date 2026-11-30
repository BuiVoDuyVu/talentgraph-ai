# Architecture decision records

TG-009 v0.1.0 · IN_REVIEW · 2026-11-30 · Codex

## ADR index and governance

The status of each underlying decision comes from the [acceptance events](../product/ACCEPTANCE-LOG.md) and [decision log](../DECISION-LOG.md). Independent review of this catalog is pending. **ACCEPTED — Explicit PO Approval** identifies an owner-approved policy or baseline. **ACCEPTED — Delegated Technical Acceptance under Standing Authorization** identifies an independently reviewed technical choice under standing authority. Where a record combines both, its Authority field identifies the boundary. Dates below identify the catalog record date. Upstream approval dates remain in the event log.

Record a change as PROPOSED with rationale, affected requirements, authority and verification. The current accepted decision governs until its replacement passes the applicable review and exception gates. Mark the old record SUPERSEDED and cross-reference its accepted successor in both directions. Mark a retired decision DEPRECATED with its reason, affected callers and migration evidence. Preserve dated history. A revisit trigger opens analysis and confers no implementation or spending authority.

| ID | Title | Status | Authority source | Governing specs | Verification milestones |
|---|---|---|---|---|---|
| [ADR-001](#adr-001) | Seven-module Java 21 / Spring Boot modular monolith | ACCEPTED — Explicit PO Approval | The PO accepted TG-004 and its three architecture decisions on 2026-11-29. | [TG-003](../requirements/BUSINESS-RULES.md), [TG-004](SYSTEM-ARCHITECTURE.md), [TG-005](DATABASE-DESIGN.md) | TG-014, TG-049, TG-050 |
| [ADR-002](#adr-002) | PostgreSQL 16+, full-text search and exact pgvector retrieval | ACCEPTED — Explicit PO Approval | TG-004 unified storage was explicitly approved. TG-005 defines access paths. TG-007 supplies delegated retrieval defaults. | [TG-004](SYSTEM-ARCHITECTURE.md), [TG-005](DATABASE-DESIGN.md), [TG-007](AI-PIPELINE-DESIGN.md) | TG-030, TG-046, TG-047, TG-050 |
| [ADR-003](#adr-003) | Bounded in-JVM worker with durable PostgreSQL claims | ACCEPTED — Explicit PO Approval | TG-004 approved the worker topology. TG-005 governs claim fencing. TG-007 retry and concurrency defaults received delegated acceptance. | [TG-004](SYSTEM-ARCHITECTURE.md), [TG-005](DATABASE-DESIGN.md), [TG-007](AI-PIPELINE-DESIGN.md) | TG-025, TG-044, TG-045, TG-050 |
| [ADR-004](#adr-004) | Private resume storage and staging cleanup | ACCEPTED — Explicit PO Approval | TG-004 and TG-005 were PO-accepted. The PO explicitly selected TG-006 A2. TG-008 storage controls were delegated. | [TG-004](SYSTEM-ARCHITECTURE.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md) | TG-023, TG-024, TG-048 |
| [ADR-005](#adr-005) | D1 history freeze, D2 fact provenance and restore fencing | ACCEPTED — Explicit PO Approval | The PO confirmed D1 and D2 for TG-005. The TG-008 journal and replay controls received delegated acceptance. | [TG-003](../requirements/BUSINESS-RULES.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md) | TG-021, TG-023, TG-048, TG-054 |
| [ADR-006](#adr-006) | Scoped authorization, company paths and audit privileges | ACCEPTED — Explicit PO Approval | The PO explicitly approved A1. TG-006 defines the wire contract. TG-008 audit privileges and last-admin safeguards received delegated acceptance. | [TG-003](../requirements/BUSINESS-RULES.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md) | TG-016, TG-019, TG-029, TG-048 |
| [ADR-007](#adr-007) | Live session checks, rotating refresh and bounded Argon2id | ACCEPTED — Delegated Technical Acceptance under Standing Authorization | TG-008 mechanisms received delegated acceptance on 2026-11-30. TG-005 and TG-006 constrain session storage and endpoints. | [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md) | TG-016, TG-048, TG-052, TG-053 |
| [ADR-008](#adr-008) | Signed synthetic admission and pre-seeded public demo | ACCEPTED — Delegated Technical Acceptance under Standing Authorization | The PO-approved product and SRS require synthetic data. The technical admission mechanisms are TG-008 delegated decisions. | [TG-001](../product/PRD.md), [TG-002](../requirements/SRS.md), [TG-006](../api/API-CONTRACT.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md) | TG-018, TG-023, TG-048, TG-053 |
| [ADR-009](#adr-009) | Offline mock-first AI and quote-grounded extraction | ACCEPTED — Delegated Technical Acceptance under Standing Authorization | Codex selected P1 and P2 under standing authorization for TG-007. No paid execution was authorized. | [TG-002](../requirements/SRS.md), [TG-006](../api/API-CONTRACT.md), [TG-007](AI-PIPELINE-DESIGN.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md) | TG-024, TG-026, TG-027, TG-028, TG-031 |
| [ADR-010](#adr-010) | Reciprocal rank fusion and advisory fit | ACCEPTED — Delegated Technical Acceptance under Standing Authorization | The PO-approved SRS and business rules govern eligibility and manual decisions. TG-007 supplied the delegated scoring and pooling defaults. | [TG-002](../requirements/SRS.md), [TG-003](../requirements/BUSINESS-RULES.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-007](AI-PIPELINE-DESIGN.md) | TG-033, TG-034, TG-036, TG-040, TG-042 |
| [ADR-011](#adr-011) | Centralized lifetime budget and conservative holds | ACCEPTED — Explicit PO Approval | The PO approved the USD 10 lifetime cap and TG-004 shared gate. TG-005 defines ledger states. TG-007/008 provider and key-management defaults were delegated. | [TG-001](../product/PRD.md), [TG-004](SYSTEM-ARCHITECTURE.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-007](AI-PIPELINE-DESIGN.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md) | TG-014, TG-026, TG-029, TG-048 |
| [ADR-012](#adr-012) | HTTP concurrency, replay and keyset pagination | ACCEPTED — Explicit PO Approval | TG-005 received explicit PO acceptance. TG-006 v0.2.0 closed against its version-specific owner decision after Round 2. A1 and A2 were explicitly selected. | [TG-003](../requirements/BUSINESS-RULES.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md) | TG-014, TG-019, TG-020, TG-021, TG-049 |

## ADR-001

**Seven-module Java 21 / Spring Boot modular monolith**

### Metadata

- Status: ACCEPTED — Explicit PO Approval
- Date: 2026-11-30
- Authority: The PO accepted TG-004 and its three architecture decisions on 2026-11-29.
- Governing Specs: [TG-003](../requirements/BUSINESS-RULES.md), [TG-004](SYSTEM-ARCHITECTURE.md), [TG-005](DATABASE-DESIGN.md)
- Related FRs/NFRs: FR-05, NFR-06, NFR-10

### Context

Moderation, workflow history and visibility changes share consistency boundaries.

### Decision

One JVM hosts Identity, Profiles, Recruitment, Resumes, Discovery, Administration and AI Usage. Each entity has one write owner. Cross-module calls may join one PostgreSQL transaction.

From [TG-004](SYSTEM-ARCHITECTURE.md):

Identity authenticates the caller. Each owner enforces resource access at read or commit time. Administration delegates account and listing mutations to their owners. Discovery consumes eligible projections from Profiles and Recruitment. An adapter may return an extraction suggestion or a vector. Only its calling domain can validate and publish that result. React can request operations and display their outcomes. Client state, role hints, document text and provider output are untrusted inputs.

### Alternatives Considered

- Services per feature require distributed coordination for revocation.
- Shared repositories across modules bypass the owner enforcing lifecycle transitions.

### Consequences & Trade-offs

- Positive: A failed stage write can roll back its history.
- Negative: Modules deploy and scale together.
- Residual Risks: A parser CPU spike can delay interactive requests.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-014, TG-049, TG-050. Measure API p95 and throughput with the parser active and idle at identical load. Consider separation only for reproducible independent scaling or isolation needs.

## ADR-002

**PostgreSQL 16+, full-text search and exact pgvector retrieval**

### Metadata

- Status: ACCEPTED — Explicit PO Approval
- Date: 2026-11-30
- Authority: TG-004 unified storage was explicitly approved. TG-005 defines access paths. TG-007 supplies delegated retrieval defaults.
- Governing Specs: [TG-004](SYSTEM-ARCHITECTURE.md), [TG-005](DATABASE-DESIGN.md), [TG-007](AI-PIPELINE-DESIGN.md)
- Related FRs/NFRs: FR-04, FR-11, FR-12, FR-13, FR-20, NFR-06, NFR-09, NFR-10

### Context

Deletion and opt-out must affect transactional reads and every search path.

### Decision

Use PostgreSQL 16+ for business state, tsvector and exact cosine pgvector scans. Apply the same eligibility predicate before retrieval and recheck before serving.

From [TG-005](DATABASE-DESIGN.md):

**AC-12a/b and AC-20a/b.** In the source transaction, Discovery synchronously upserts the authorized projection and FTS text/hash/attributes for eligible edits, opt-in or publication. Synchronously remove or invalidate it on opt-out, deletion, suppression or closure. Activation changes re-establish eligible projections before exposure. Account/company disablement is effective immediately through live joins. Profile results require synthetic_fixture, opted-in, unrevoked and enabled account. Job results require PUBLISHED, cleared_content_revision = content_revision and an enabled company. Both paths apply the same scope, current revision, filter values and authorization before ranking and again at delivery if visibility changes. Filter skills, experience, location and employment type on the projection and company on the live job. Rebuild embeddings asynchronously. Only active model/dimension and embedding.content_hash = search_document.content_hash may rank. An edit becomes keyword-searchable on commit with zero stale vectors during a provider outage. A non-zero finite query and stored vector are required for cosine distance. At TG-047 benchmark dimension-specific indexes on compatible vector(N) expressions or partitions before choosing ANN.

### Alternatives Considered

- A separate vector service requires synchronizing revocation across stores.
- HNSW or IVFFlat from day one introduces a recall trade-off before exact retrieval has a measured baseline.

### Consequences & Trade-offs

- Positive: One eligibility rule covers all paths.
- Negative: Exact distance scans consume database resources.
- Residual Risks: Selective filters may change query plans as the corpus grows.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-030, TG-046, TG-047, TG-050. Compare EXPLAIN plans, p95 and recall against exact search on identical eligible fixtures. Evaluate Redis at TG-046 and approximate indexes at TG-047. Recheck eligibility on cache hits.

## ADR-003

**Bounded in-JVM worker with durable PostgreSQL claims**

### Metadata

- Status: ACCEPTED — Explicit PO Approval
- Date: 2026-11-30
- Authority: TG-004 approved the worker topology. TG-005 governs claim fencing. TG-007 retry and concurrency defaults received delegated acceptance.
- Governing Specs: [TG-004](SYSTEM-ARCHITECTURE.md), [TG-005](DATABASE-DESIGN.md), [TG-007](AI-PIPELINE-DESIGN.md)
- Related FRs/NFRs: FR-08, FR-11, FR-18, NFR-03, NFR-04, NFR-07, NFR-10

### Context

The JVM may stop after a claim or a provider call, and deletion may race with completion.

### Decision

Use two workers, SKIP LOCKED claims and a generation check together with lease_until > clock_timestamp() at guarded publication.

From [TG-005](DATABASE-DESIGN.md):

**Claim, completion and deletion** — Claim eligible PENDING rows in small batches with FOR UPDATE SKIP LOCKED. Increment generation/attempts and persist lease before parsing outside the transaction. To publish, lock live profile, resume and job, recheck current database clock, generation, PROCESSING state and unrevoked source. Insert extraction and conditionally complete the job in the same transaction. Use lease_until > clock_timestamp() at the guarded write after lock acquisition. now() and CURRENT_TIMESTAMP use the transaction start time and could admit an expired worker. An expired worker cannot publish before or after reassignment. Recovery invalidates the old claim, requeues with a due time if attempts remain, otherwise marks FAILED. Deletion takes the same source locks, revokes access, fences live jobs and records cleanup intent atomically. Completion first is followed by revocation. Deletion first rejects completion.

From [TG-007](AI-PIPELINE-DESIGN.md):

Use a 120 s database-clock lease without heartbeat. Poll due work/expired claims every 5 s. Increment generation and attempt count on claim PENDING → PROCESSING, max three total attempts. Backoff after failed attempts 1 and 2 is 5 s and 10 s respectively plus 0–1000 ms from the first two SHA-256 bytes of job UUID + colon + decimal attempt modulo 1001. Bound a provider request to 25 s, no library automatic retry. Budget time for object I/O, validation and commit inside the lease. Claim expiry or retry invalidates the old generation. Under live profile/resume/job locks at publish require PROCESSING, matching source/processing version, generation and lease_until > clock_timestamp(). Atomically insert the validated result and transition to COMPLETED. Duplicate publication has one logical result. Deletion cancels PENDING or PROCESSING. No late output recreates data. Terminal outcomes: COMPLETED, FAILED, CANCELLED.

### Alternatives Considered

- An in-memory executor loses pending jobs on restart.
- Holding a database transaction open during provider I/O pins locks and cannot undo a billable dispatch.

### Consequences & Trade-offs

- Positive: Restart can reclaim work.
- Negative: Polling and parsing share resources with API traffic.
- Residual Risks: A paused worker can resume after its lease expires.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-025, TG-044, TG-045, TG-050. Kill a worker before completion and attempt publication after expiry, before and after reassignment. Require zero stale outputs. Compare queue age and API p95 before broker/outbox evolution.

## ADR-004

**Private resume storage and staging cleanup**

### Metadata

- Status: ACCEPTED — Explicit PO Approval
- Date: 2026-11-30
- Authority: TG-004 and TG-005 were PO-accepted. The PO explicitly selected TG-006 A2. TG-008 storage controls were delegated.
- Governing Specs: [TG-004](SYSTEM-ARCHITECTURE.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md)
- Related FRs/NFRs: FR-07, FR-18, NFR-01, NFR-02, NFR-09

### Context

A crash can leave private bytes without a committed resume row. A locator exposed to clients could outlive access revocation.

### Decision

Resumes owns opaque UUID locators in an internal private bucket. A2 defers raw download for all roles, including admin. Expose neither object nor presigned URLs.

From [TG-005](DATABASE-DESIGN.md):

**Upload replay and orphan objects** — Stage bytes privately under a fresh locator. Lock live profile, resolve request key and digest, then commit resume and PENDING job together. A duplicate with identical content returns the original reference after authorization. A mismatched digest conflicts. Each immutable staging locator has a fixed expiry. After staging succeeds, acquire a transaction-scoped advisory lock for that locator before any domain row lock. Check the staging deadline again at the guarded attach using clock_timestamp(). The reaper takes the same locator lock only after expiry, then checks for a committed reference at READ COMMITTED. Once it confirms no reference, no future attach can pass the deadline. Commit, then delete bytes outside SQL and retry failed deletes. Never attach using a recycled locator.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

Only Resumes and its worker identity can access private immutable UUID locators on the internal Compose network. Disable anonymous access, external ports and all public/presigned client URLs. Never construct paths from supplied filenames. Stream at most 10 MiB, reject empty bytes, require matching extension, declared media, magic bytes and PDF/OOXML structure. Before domain locks take transaction advisory lock on staging locator, recheck deadline using clock_timestamp() and attach resume plus job atomically. After expiry reaper takes same lock and tests committed references at READ COMMITTED. Delete only confirmed unreferenced bytes outside SQL, retry failures and never recycle locators.

### Alternatives Considered

- Presigned links can remain usable after revocation.
- Deleting unattached objects on a plain existence check races with a concurrent attach.

### Consequences & Trade-offs

- Positive: Private bytes stay behind Resumes.
- Negative: Garbage collection spans SQL and storage.
- Residual Risks: An unavailable store can leave a pending purge.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-023, TG-024, TG-048. Race attach against expiry with two connections. Check that no committed reference loses bytes, retries converge and every role is denied raw access.

## ADR-005

**D1 history freeze, D2 fact provenance and restore fencing**

### Metadata

- Status: ACCEPTED — Explicit PO Approval
- Date: 2026-11-30
- Authority: The PO confirmed D1 and D2 for TG-005. The TG-008 journal and replay controls received delegated acceptance.
- Governing Specs: [TG-003](../requirements/BUSINESS-RULES.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md)
- Related FRs/NFRs: FR-02, FR-06, FR-08, FR-09, FR-16, FR-18, NFR-03, NFR-09

### Context

An older snapshot can contain a deleted profile. A recruiter may still have a legitimate scoped application history.

### Decision

D1 governs the distinction between deletion and opt-out. D2 separates EXTRACTION_ACCEPTED from explicit OWNER_AUTHORED assertions. Replay revocations before reopening restored services.

From [TG-005](DATABASE-DESIGN.md):

**D1: deletion and discovery opt-out.** Lock the profile against stage writers on accepting deletion. A stage transaction already committed remains history. Later commands cannot append events, even during the interval before physical FK detachment. Retain the application reference, job, last committed stage and minimized history for the job-owning company. During purge remove candidate attribution and identifying digests. No synthetic terminal event is needed. In contrast, opt-out alone removes discovery and shortlist access while preserving manual stage actions by an authorized active company member.

From [TG-005](DATABASE-DESIGN.md):

**D2: explicit independent storage.** Present two distinct choices when reviewing or editing an extracted fact. “Accept from CV” retains EXTRACTION_ACCEPTED with evidence. “Keep on my profile even if I delete the CV” records an explicit OWNER_AUTHORED assertion and strips the CV-derived evidence. A manually created assertion is independent. An ordinary click to accept or edit never silently converts provenance. Deleting a CV revokes the linked assertions and search contributions immediately. Deleting the profile removes all assertions.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

A deletion transaction locks its target, revokes visibility and creates cleanup intent together. Before SQL commit, append and fsync a conservative tombstone in a separately permissioned local append-only journal outside both DB and object snapshots. Serialize appends and authenticate each record with MAC(key, prev_mac || canonical_utf8(schema_version, sequence, action_type, target_scope, target_id, target_incarnation_or_min_epoch, revoked_at_utc, owner_account_hash_or_null)). Use HMAC-SHA-256, raw 32-byte previous MAC and a UTF-8 compact JSON array in that field order, without whitespace or ASCII escaping. Version and sequence are integers. Use canonical text IDs, an immutable incarnation string or integer epoch floor, UTC timestamps with fixed seconds and Z, and a lowercase hexadecimal owner hash or JSON null. Reject unknown schema, action or scope, invalid field types and non-contiguous sequence. Use separate keys for owner pseudonym and journal integrity. Failed append denies acknowledgement. Durable append followed by SQL rollback conservatively denies that target: reconcile the durable intent before serving it again. Maintain a serving fence during the transition, drain readers and keep readiness closed after an ambiguous commit or process crash until journal and DB agree. Retried deletion converges by target ID. Record completed cleanup steps, clear locator only after verified removal, and authorize receipt by owner.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

On every startup and after an ambiguous commit, fence readers and workers. Verify contiguous coverage against the independent head, then replay each durable tombstone beyond the PostgreSQL cursor, including an append whose SQL transaction rolled back. Commit each database effect, cleanup intent and cursor together. Complete or fence object/cache effects before serving. Keep /ready closed (503) if verification or reconciliation fails. A matching absent target already satisfies the denial. Never apply an old incarnation to a replacement.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

**DELETE_PROFILE** — Revoke profile, fence jobs, freeze applications under D1 and ensure one cleanup per target. Detach minimized application history and purge both fact kinds, resumes and dependent rows. | Delete owned bytes using cleanup locators, remove discovery projections, vectors and profile/shortlist cache entries.

**DELETE_RESUME** — Revoke resume, fence processing and ensure one cleanup. Remove D2 source-bound facts and extraction descendants. Preserve independent owner saves. | Delete target bytes, invalidate derived vectors and cached results, rebuild eligible profile projection from remaining facts.

**OPT_OUT_PROFILE** — Set discovery opt-in false. Suppress shortlist joins and counts while preserving authorized application stage actions. | Remove discovery projection and vectors, evict discovery and shortlist caches. Keep resume bytes.

**SUPPRESS_JOB** — Clear cleared_content_revision and return a published listing to DRAFT. Preserve CLOSED. Require fresh clearance before publication. | Remove job projection and vectors, evict listing, match and saved-job views. Keep objects.

**DISABLE_ACCOUNT** — Set enabled=false and session_epoch to at least the recorded floor. Deny sessions and account-dependent eligibility. | Evict session, membership and profile result caches, invalidate account-owned discovery projections. Keep objects for retention.

**DISABLE_COMPANY** — Set company enabled=false. Deny company-scoped access and visibility of its jobs through live joins. | Invalidate company job projections, vectors and cached company, listing and match results. Keep objects.

**REVOKE_MEMBERSHIP** — Set active=false on the matching company/account membership incarnation. Deny scoped reads and writes. | Evict membership authorization and affected recruiter-scoped caches. Keep objects and other memberships.

### Alternatives Considered

- Cascade deletion of all applications loses minimized company history.
- Keeping a revocation list only inside the database lets restoring an older snapshot undo revocation.

### Consequences & Trade-offs

- Positive: Surviving history has a defined scope.
- Negative: An ambiguous commit can fence serving until reconciliation.
- Residual Risks: Loss of journal coverage can prevent safe recovery.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-021, TG-023, TG-048, TG-054. Race deletion against a stage write and compare opt-out with deletion. Restore a pre-deletion snapshot, replay all seven actions twice, and require a closed readiness gate on a gap or changed MAC.

## ADR-006

**Scoped authorization, company paths and audit privileges**

### Metadata

- Status: ACCEPTED — Explicit PO Approval
- Date: 2026-11-30
- Authority: The PO explicitly approved A1. TG-006 defines the wire contract. TG-008 audit privileges and last-admin safeguards received delegated acceptance.
- Governing Specs: [TG-003](../requirements/BUSINESS-RULES.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md)
- Related FRs/NFRs: FR-01, FR-03, FR-04, FR-06, FR-12, FR-16, FR-17, NFR-01, NFR-08

### Context

Knowing a foreign company or application ID must never reveal its state. Concurrent admin disablements could remove the last administrator.

### Decision

Scope company routes under /companies/{companyId}/... . Apply A1 in the defined order and serialize last-admin changes with an advisory lock.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

A1 orders resource authorization as 401 → 403 → 409 → 404. Invalid, disabled, revoked or expired identity gets 401. Wrong route role gets 403 before target lookup. Missing live profile under Self gets 409 INVALID_STATE before target lookup. Return identical 404 NOT_FOUND for absent, foreign, hidden, suppressed, opted-out or revoked targets within the correct role where the route requires visibility. Check revisions and intent conflicts only after authorization. Candidate deletion status is an owner-bound receipt lookup via cleanup.owner_account_id even after source purge. Match /companies/{companyId}/... against both active membership and target company in SQL. Apply identical predicates before totals, ranking, pagination, replay and final commit. Reject unknown fields with strict DTO allowlists. Derive ownership, company scope, audit action and prices server-side.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

D1 freezes application changes immediately on profile revocation. Strip profile link, submission digest and candidate attribution at purge, preserve last committed stage as read-only company history. D2 removes source-bound accepted/edited evidence with the resume. Only an explicit independent owner save can retain a professional assertion with extraction link, offsets, quote and evidence path cleared. Profile purge removes both kinds. A2 exposes no raw CV download endpoint or object locator to any role, including admin. Separate Flyway schema owner from runtime login. Revoke PUBLIC defaults, deny runtime DDL, TRUNCATE, ownership and role inheritance into maintenance. Grant module table operations explicitly. Administration generates audit_event.id as a UUID and uses plain INSERT without RETURNING. Return that UUID as auditId only after commit. Runtime receives INSERT on base audit_event and zero SELECT, UPDATE, DELETE or TRUNCATE privileges there. For GET /admin/audit-events grant SELECT exclusively on the owner-backed redacted view (security_invoker = false), with Admin authorization before reading. Retention maintenance uses a separate time-bounded operator identity for expired rows. Audit insert failure rolls back moderation.

### Alternatives Considered

- Looking up an application before company authorization leaks its existence.
- Granting audit table SELECT for INSERT RETURNING exposes base audit records to runtime reads.

### Consequences & Trade-offs

- Positive: Authenticated callers see only permitted scope.
- Negative: Live checks and serialized admin mutations cost database work.
- Residual Risks: An incorrectly privileged view can disclose audit fields.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-016, TG-019, TG-029, TG-048. Exercise foreign paths, stale context and absent records. Race two last-admin changes and verify runtime grants, redacted reads and plain INSERT under the deployed role.

## ADR-007

**Live session checks, rotating refresh and bounded Argon2id**

### Metadata

- Status: ACCEPTED — Delegated Technical Acceptance under Standing Authorization
- Date: 2026-11-30
- Authority: TG-008 mechanisms received delegated acceptance on 2026-11-30. TG-005 and TG-006 constrain session storage and endpoints.
- Governing Specs: [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md)
- Related FRs/NFRs: FR-01, FR-17, NFR-01, NFR-07

### Context

A disabled account must lose access while a signed token still has time left. Parallel refresh and login overload require bounded outcomes.

### Decision

Verify a short-lived in-memory Bearer token against live session state. Rotate a single-use cookie under the original absolute expiry.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

Registration accepts only a synthetic login and password. Require 12..256 Unicode code points on creation, preserve exact UTF-8 bytes, forbid trimming, normalization and truncation. Hash with Argon2id v19, 64 MiB, three iterations, parallelism one, a fresh 16-byte random salt and 32-byte output. Store parameters with digest, upgrade on successful login. A bounded hashing pool admits two in parallel. When both slots are occupied, return 503 TEMPORARILY_UNAVAILABLE with Retry-After immediately, before allocating hash memory or queuing a servlet thread. A missing login runs a dummy hash at the same cost. Use generic 401 for wrong, unknown or disabled sign-in and generic 422 for invalid/duplicate registration. Unknown fields yield 400 per contract. Measure cost and peak memory at TG-016 before tuning.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

Issue a signed Ed25519 JWT for 15 minutes. Require pinned EdDSA, known local kid, exact issuer/audience, signature, exp, sub, sid, epoch and role. Never fetch a key from a JWT header. SPA keeps access tokens in memory and sends Bearer authorization. On every protected request join sid to sub, require session.revoked_at IS NULL, session.expires_at > clock_timestamp(), account.enabled, matching session and token epoch with account.session_epoch, and current account role. On writes recheck under locks in TG-005 order after waiting. DB uncertainty denies service. This indexed lookup buys immediate sign-out and disablement at the cost of a read per request.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

A session row represents one one-use refresh credential and binds its access token. Generate 32 cryptorandom bytes, store SHA-256 only in session.verifier_digest. Set a host-only HttpOnly, SameSite=Strict, Secure cookie with Path=/api/v1/auth/sessions/refresh and no Domain. Use a scoped cookie name (the __Host- prefix requires Path=/). Local HTTP exception requires explicit dev mode, loopback binding and exact loopback Origin. Use a separate development cookie name. Every other environment requires TLS. Absolute session lifetime seven days from sign-in. Cap cookie Max-Age and successor expiry at the original deadline. SameSite=Strict requires a same-origin or schemeful same-site SPA and API. Use the Nginx reverse proxy at TG-052/TG-053 and the Vite proxy or same-site localhost ports in development. Cross-site split hosting requires explicit security redesign before use. Before touching credentials on cookie-authenticated POST verify exact configured Origin, or exact parsed Referer origin when Origin is absent. Reject missing, null or mismatched origin before rotation. POST /api/v1/auth/sessions/refresh requires an empty body. Reject any body bytes and reject application/x-www-form-urlencoded, multipart/form-data and text/plain even on empty requests, matching the media type case-insensitively without parameters. Sign-in checks origin as well. Sign-out authenticates with Bearer and expires the refresh cookie at its original path.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

For refresh, resolve presented digest, lock account then matching session, recheck digest/expiry/epoch. In one transaction revoke consumed row and insert a fresh sid and digest with the original deadline/epoch. Issue tokens only after commit. Retain consumed digests for replay detection. A recognized revoked credential in the current live epoch before its deadline revokes the family conservatively by incrementing the account epoch. Commit invalidation before returning generic 401. Unknown bytes cannot bump an epoch. Old-epoch and expired credentials also get 401. Concurrent refresh or response loss may force reauthentication. SPA uses single-flight refresh across tabs. Sign-out revokes current sid. Refresh also rotates the access-token binding. Enabling an account never restores old credentials.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

Exact configured HTTPS SPA origins in CORS with Vary: Origin, explicit methods, Access-Control-Allow-Headers: Authorization, Content-Type, Idempotency-Key, If-Match, X-Profile-Id and Access-Control-Expose-Headers: ETag, Retry-After and credentials only where needed. No wildcard origin or origin reflection. Protected reads and errors carry Cache-Control: no-store. SPA CSP uses default-src 'self', script-src 'self', object-src 'none', base-uri 'none', frame-ancestors 'none', connect-src restricted to the configured API. Set X-Content-Type-Options: nosniff, Referrer-Policy: no-referrer, X-Frame-Options: DENY, and HSTS max-age=31536000 only on TLS. Verify actual proxy responses including errors at TG-052/053.

### Alternatives Considered

- Purely stateless JWTs permit use until expiry after account disablement.
- An unbounded password-hash queue permits memory or servlet thread exhaustion.

### Consequences & Trade-offs

- Positive: Epoch changes revoke old access.
- Negative: Every protected request checks live state.
- Residual Risks: A legitimate concurrent refresh can trigger conservative reuse handling.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-016, TG-048, TG-052, TG-053. Replay a consumed token and check successor denial. Occupy both hash slots and verify the third admission fails immediately. Test same-site topology, Origin and form rejection.

## ADR-008

**Signed synthetic admission and pre-seeded public demo**

### Metadata

- Status: ACCEPTED — Delegated Technical Acceptance under Standing Authorization
- Date: 2026-11-30
- Authority: The PO-approved product and SRS require synthetic data. The technical admission mechanisms are TG-008 delegated decisions.
- Governing Specs: [TG-001](../product/PRD.md), [TG-002](../requirements/SRS.md), [TG-006](../api/API-CONTRACT.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md)
- Related FRs/NFRs: FR-02, FR-07, FR-16, NFR-01, NFR-02, NFR-09

### Context

Consent or a filename does not establish fixture origin. A verified resume does not certify edited profile fields.

### Decision

Bind resumes and curated profiles independently to operator-signed manifests. The optional public demo serves pre-seeded fixtures via the accepted routes.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

Local dev permits uploads from a curator-built fixture pack. The operator reviews offline generator inputs, synthetic watermark and provenance, signs a canonical UTF-8 manifest of version, fixture ID, media type, length and SHA-256, and pins its version and signing key. Use HMAC-SHA-256 with an isolated operator admission verifier for local packs. Before attachment stream bytes into private staging, compare signed entry, length, type and digest, and compare MAC in constant time. Unknown signer, rollback, missing watermark/provenance, changed or unlisted bytes fail closed. A warning banner explains that only fictional records are allowed. Declaration and filename cannot set synthetic_fixture.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

In Local Dev Mode, the offline seeder verifies an operator-signed profile manifest entry binding its release, candidate account ID, profile ID and digest of the canonical curated profile fields. Only a matching seeded profile receives server-managed fixture_provenance and synthetic_fixture=true. New self-registered profiles start private and unverified. On opt-in, verify the proposed content against that binding before enabling discovery. An unverified profile requesting discoveryOptIn=true gets 422 INVALID_VALUE with no writes. Any edit outside the verified content clears provenance and discovery eligibility atomically. Resume admission alone does not certify the profile. Caller JSON syntheticFixture:true and filenames confer no provenance for either entity.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

At optional TG-053 public demo, verify the curated bundle offline at startup against the operator-approved signed manifest and pinned release digest. Block multipart POST /api/v1/resumes at the edge (405) and independently at the API (403), including direct calls. Existing TG-006 read and workflow routes serve strictly pre-seeded verified synthetic profiles, resumes and extractions within current authorization. Restrict content changes to verified curated data. Any interactive fixture-selection endpoint is deferred to explicit TG-053 API change control. Fail readiness on missing or invalid bundle. No production OpenAI key, paid adapter or external AI egress in public demo. TG-053 requires separate deployment approval.

### Alternatives Considered

- A caller-controlled fixture flag admits arbitrary data.
- A digest keyed only by file bytes cannot prove a profile belongs to the designated candidate.

### Consequences & Trade-offs

- Positive: Admission is independently checkable.
- Negative: Curators must sign updated fixture content.
- Residual Risks: A changed profile must lose discovery eligibility atomically.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-018, TG-023, TG-048, TG-053. Change bytes, profile owner and profile content independently. Expect rejected attachment or 422 opt-in with no writes. Verify edge 405 and API 403 for public multipart requests.

## ADR-009

**Offline mock-first AI and quote-grounded extraction**

### Metadata

- Status: ACCEPTED — Delegated Technical Acceptance under Standing Authorization
- Date: 2026-11-30
- Authority: Codex selected P1 and P2 under standing authorization for TG-007. No paid execution was authorized.
- Governing Specs: [TG-002](../requirements/SRS.md), [TG-006](../api/API-CONTRACT.md), [TG-007](AI-PIPELINE-DESIGN.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md)
- Related FRs/NFRs: FR-07, FR-09, FR-10, FR-11, FR-14, NFR-02, NFR-04, NFR-05

### Context

Model responses are untrusted and offsets can shift under Unicode normalization or redaction.

### Decision

Parse supported text using Java PDFBox/POI. P2 makes scan-only failure permanent. Keep the closed provider schema separate from server-finalized wire output.

From [TG-007](AI-PIPELINE-DESIGN.md):

Normalize CRLF and lone CR to LF, convert tabs to spaces, discard other control characters, NFC compose, collapse runs of ASCII space per line, trim line ends and remove leading/trailing blank lines. Join paragraphs/pages with LF. Pin parser versions, ordering and normalization as processingVersion. Record sourceRevision; never reinterpret earlier offsets using newer text. Java converts code-point positions to UTF-16 indices only at slicing boundaries. Count Unicode letters (L*) and decimal digits (Nd) after normalization per page. A PDF is SCAN_ONLY_UNSUPPORTED if raster images are present and either the document total is <50 or any image-bearing page has <20. This includes scans with short watermarks. An admitted PDF/DOCX with blank text and no images yields terminal FAILED / INVALID_EXTRACTION without dispatch or retry. The low-text threshold can reject short legitimate image-bearing documents; explain the text-based upload alternative. Request a text-based PDF/DOCX; P2 excludes OCR, AI dispatch and retry for a scan.

From [TG-007](AI-PIPELINE-DESIGN.md):

Only verified synthetic fixtures enter parsing. Before an outbound request allowlist professional sections and confirmed job-related text; mask fixture-manifest identity spans plus deterministic email, telephone, street/postal address, identity number, URL, name and handle matches. Uncertain classification or incomplete synthetic provenance denies outbound use. Replace each code point in overlapping sensitive intervals by one block character (union first); retain offsets and length, omit masked-only lines from neither the coordinate space nor the span checks. Send only bounded professional windows with a server-known base offset, <=8,000 code points per request; MVP starts at the first eligible professional line, uses its absolute code-point index as baseOffset, and cuts at 8,000 only when necessary. If the cut falls inside a token, move back to the last Unicode whitespace boundary; skip an unsplittable oversized token and mark omitted evidence unknown. MVP uses one contiguous window and marks omitted categories unknown. Retain normalized text and mask intervals privately for validation, never in logs. Example normalized string: `🧪 demo@example.invalid uses SQL`. Mask indices [2,22); SQL is [28,31) in both strings. Reject evidence intersecting a mask or crossing a window. No raw input, model content or protected attribute in diagnostics.

From [TG-007](AI-PIPELINE-DESIGN.md):

For each item require at least one [start,end) span within source and window, 1–512 code points, valid path bound to this source (v1 path /text), and exact literal support for value and originalTerm in the cited spans. The provider emits a verbatim quote plus a nullable lineIndex. Supply the redacted window as LF-delimited lines with separate zero-based window line numbers. The Java validator searches literal code points, including overlapping occurrences. With null lineIndex search the entire window. With an integer require a valid line and search only matches wholly within that line, keeping offsets relative to the original window. Require exactly one match, 1–512 code points, and no mask intersection. Add baseOffset to its window-relative start/end and compare the resulting normalized source slice to the quote. Reject absent, still-ambiguous, masked or unsupported quotes; never choose the first ambiguous hit. Suggestion.evidence[].path = "/text" identifies the normalized source stream; FactWrite.evidencePath /suggestions/{i}/evidence/{j} points into the committed extraction. Reject inference from neighboring text, negation, unsupported proficiency or qualifications. If entailment is uncertain drop the item, add its category to unknownFields. If all proposed items fail, fail the extraction; a genuinely empty valid response may contain unknown categories only. Recheck masked and original slices at commit against immutable revision. Owner alone may create a CONFIRMED_MISSING fact. An omission yields UNKNOWN.

From [TG-007](AI-PIPELINE-DESIGN.md):

ExtractionProvider receives redacted text window, offset base, pinned versions and bounded output budget; returns untrusted suggestions or typed permanent/transient failure. EmbeddingProvider receives eligible redacted canonical text + model space, returns a finite vector or typed failure. Default local mock: match checked-in literal alias fixtures at code-point boundaries, emit verbatim quotes with lineIndex in source order. For embedding tokenize normalized nonempty input on whitespace, hash each token with SHA-256, increment unsigned bucket (first 4 bytes big-endian modulo 1536), L2-normalize; empty input has no vector. Separate mock:model-v1 and OpenAI spaces. Mock and real use the same validation and redacted request/usage telemetry (mock USD 0.000000; no paid hold). Mock signals are useful for reproducibility only.

From [TG-007](AI-PIPELINE-DESIGN.md):

P1 selects a JSON-schema-capable gpt-4o-mini-class future experiment and text-embedding-3-small, 1536 dimensions. Snapshot availability, support and tariff must be freshly verified before any individually approved experiment. No current price or availability claim. At 11,000 vectors float32 payload alone is 67,584,000 bytes. Smaller vectors save space but require new compatibility identity and evaluation; local models add runtime dependencies. No live provider by default, in CI or public demo. Refuse dispatch on missing proof of synthetic eligibility, approval, current exact rates, token bound, secret isolation, quota, reconciled account balance or available envelope. Select offline/mock mode before admission. A hard gate denial (disabled gate, missing reconciliation/price or insufficient headroom) immediately terminates the admitted job as FAILED / ATTEMPTS_EXHAUSTED with zero backoff retries; record a separate redacted gate-denial operational reason and zero paid calls.

### Alternatives Considered

- OCR adds a new parser and cost surface outside P2.
- Trusting model-supplied offsets can attach plausible claims to unrelated text.

### Consequences & Trade-offs

- Positive: Mock fixtures exercise validation offline.
- Negative: Text-only parsing excludes scanned documents.
- Residual Risks: Repeated quotes can leave evidence ambiguous.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-024, TG-026, TG-027, TG-028, TG-031. Replay fixtures containing astral characters, repeated quotes, masked spans and scan-only PDFs. Require unique grounded evidence or the accepted failure outcome.

## ADR-010

**Reciprocal rank fusion and advisory fit**

### Metadata

- Status: ACCEPTED — Delegated Technical Acceptance under Standing Authorization
- Date: 2026-11-30
- Authority: The PO-approved SRS and business rules govern eligibility and manual decisions. TG-007 supplied the delegated scoring and pooling defaults.
- Governing Specs: [TG-002](../requirements/SRS.md), [TG-003](../requirements/BUSINESS-RULES.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-007](AI-PIPELINE-DESIGN.md)
- Related FRs/NFRs: FR-12, FR-13, FR-14, FR-15, FR-16, FR-20, NFR-04, NFR-05, NFR-07, NFR-10

### Context

Keyword and semantic scores use different scales. Missing evidence cannot establish that a candidate lacks a skill.

### Decision

Fuse eligible ranked lists deterministically. Preserve SUPPORTED, CONFIRMED_MISSING and UNKNOWN. Recommendations cannot mutate a hiring stage.

From [TG-007](AI-PIPELINE-DESIGN.md):

Rank identical authorized, filtered corpus. Public browse always keyword-only. Keyword uses FTS rank descending then UUID ascending. Semantic uses exact cosine distance ascending (pgvector <=>), same tie-break; exclude incompatible/stale vectors. With configurable K_pool=100 per list, hybrid pagination covers at most 200 distinct fused IDs at the default setting. Phase 6 TG-040/TG-041 evaluate this ceiling. For each requested list take up to K_pool unique eligible results, keep first occurrence and renumber distinct ranks starting at one. HYBRID adds 1/(60+rank) per available list containing the ID, absent contribution zero. Sort descending sum then id ASC. Recheck visibility before returning. KEYWORD_ONLY needs no embedding; SEMANTIC_ONLY uses compatible vectors alone. Missing semantic service or unusable query vector in hybrid/semantic-only → keyword retrieval, 200 KEYWORD_FALLBACK, degraded=true and safe reason. Keyword failure when required → 503 SEARCH_UNAVAILABLE retryable; a functioning empty corpus yields 200 empty. No silent replacement of the requested model with another vector space. Exact search before optional ANN tuning at TG-047.

From [TG-007](AI-PIPELINE-DESIGN.md):

Fit reports scoringVersion and evidence-backed components. Skill/semantic/experience/other weights 45/30/20/5 percent are hypotheses, not calibrated probabilities. AVAILABLE has an evidence-backed score; UNKNOWN or UNAVAILABLE has null score and reason. Do not compute a total from unknown inputs until the approved aggregation rule exists. Skill status SUPPORTED or CONFIRMED_MISSING requires explicit assertion for the same skill and taxonomy. Otherwise UNKNOWN. No automatic hiring decision or invented course. TG-034/042 own final aggregation and held-out evaluation.

### Alternatives Considered

- Adding raw cosine and text ranks makes the result depend on unrelated score scales.
- Coding unknown evidence as a zero skill score penalizes incomplete profiles.

### Consequences & Trade-offs

- Positive: Stable tie-breaking supports replay.
- Negative: Pool limits constrain pagination and recall.
- Residual Risks: Stale visibility can invalidate a previously ranked result.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-033, TG-034, TG-036, TG-040, TG-042. Replay ties and revoked candidates. Disable semantic retrieval and then both paths. Compare recall at the pool boundary and inspect unknown component handling.

## ADR-011

**Centralized lifetime budget and conservative holds**

### Metadata

- Status: ACCEPTED — Explicit PO Approval
- Date: 2026-11-30
- Authority: The PO approved the USD 10 lifetime cap and TG-004 shared gate. TG-005 defines ledger states. TG-007/008 provider and key-management defaults were delegated.
- Governing Specs: [TG-001](../product/PRD.md), [TG-004](SYSTEM-ARCHITECTURE.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md), [TG-007](AI-PIPELINE-DESIGN.md), [TG-008](../security/SECURITY-PRIVACY-DESIGN.md)
- Related FRs/NFRs: FR-17, FR-19, NFR-08

### Context

Concurrent extraction and embedding requests can consume the same headroom. A timeout leaves the actual charge unknown.

### Decision

Lock project_budget, budget_envelope and cost_entry in that order. Use NUMERIC(14,6), ceiling micro-USD reservations and an opaque HMAC operation_key. Only offline operators may approve or reconcile.

From [TG-005](DATABASE-DESIGN.md):

**Concurrent budget admission** — Lock the singleton project_budget then the affected budget_envelope. All writers, including other expense imports, gate updates and settlements, obey this order. After acquiring locks, sum settled charges plus outstanding worst-case holds independently at project and envelope level. Require approval, reconciled billing and positive affordable bound. Insert one held cost_entry for the attempt and commit before any network call. Unknown balance, insufficient funds or disabled gate blocks dispatch.

From [TG-005](DATABASE-DESIGN.md):

**START → HELD** — AC-19a/c. Hold the ceiling-rounded bound only if gate, current approval and both available balances permit dispatch. A denied admission creates no dispatchable row.

**START → SETTLED** — Import reconciled non-provider spend once by operation key. Include it in project exposure.

**HELD → RELEASED** — Cancel before committing any dispatch claim, with confirmed non-dispatch.

**HELD → DISPATCHING** — AC-19b. Single conditional claim commits before network I/O. Duplicate delivery cannot dispatch.

**DISPATCHING → UNCERTAIN** — AC-19d. Timeout or crash with unknown outcome preserves the full hold.

**DISPATCHING or UNCERTAIN → SETTLED** — Reconcile confirmed usage once. Replace reserved exposure with actual. If actual exceeds the hold, persist the full charge and disable the project gate in this commit.

**UNCERTAIN → RELEASED** — Reconciliation confirms zero billable exposure and no future charge. Elapsed time alone cannot release it.

From [TG-005](DATABASE-DESIGN.md):

SETTLED and RELEASED are terminal. Reject other edges. Under the project lock require total active authorized envelope ceilings ≤ project cap; reserve stays unallocated until approved. Admission headroom uses the minimum of project and envelope balances, subtracting settled costs and outstanding holds. The cap is an admission invariant; the ledger must record real charges even when reconciled overages push exposure above it.

**cost_entry.operation_key HMAC** — Offline-controlled key derives TG-007 opaque extraction UUID from processing_job_id. Use durable attempt count as ordinal. For scheduled rotation disable new paid extraction and drain every retryable job, uncertain dispatch and retained replay that could regenerate a key. Record cutover at a quiescent boundary and keep old key for recovery snapshots under restricted custody. Restore remains frozen until ledger reconciles. If the boundary cannot be proven, keep dispatch frozen. On compromise freeze immediately. Fresh approved query/embedding attempts use random UUID plus ordinal 1, replay reuses the admitted key.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

Mock is default. No public/UI budget mutation endpoint. Admin sees redacted usage only. Offline operator records explicit Bùi Võ Duy Vũ approval for a bounded experiment, current tariff, tax/fee allowance, worst-case token bounds and retries, reconciled provider statement and all non-AI project charges. Proposed USD 5/2/3 allocations grant no spending authority. Compare envelope and lifetime USD 10 headroom using exact decimals rounded upward to micro-USD. Lock project_budget, budget_envelope then cost_entry and reserve worst case before dispatch. Commit HELD to DISPATCHING once before network I/O. Duplicate delivery cannot redispatch. Unknown tariff, unavailable ledger, unreconciled billing, closed gate or insufficient funds yields zero paid calls.

From [TG-008](../security/SECURITY-PRIVACY-DESIGN.md):

Timeout leaves full UNCERTAIN hold. Operator matches unique provider/billing reference before replacing exposure with actual cost once. Release only on confirmed zero future charge. Every retry requires new affordable reservation and approval coverage. On overage record full actual amount, freeze globally, revoke dispatch credentials if necessary and reconcile external statement, outstanding holds and non-AI charges. Owner reviews evidence before any resumption within remaining cap. Exhausted lifetime headroom keeps paid execution off. Delayed external billing and alerts cannot enforce a hard external ceiling.

### Alternatives Considered

- Checking a balance before dispatch without locking oversubscribes the cap.
- Releasing on timeout permits a second dispatch while the first may still be billed.

### Consequences & Trade-offs

- Positive: One decision accounts for both call types.
- Negative: An uncertain hold reduces usable capacity.
- Residual Risks: Late confirmed overage must be recorded in full.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-014, TG-026, TG-029, TG-048. Race two USD 0.70 admissions against USD 1 headroom using the mock. Simulate a timeout, duplicate callback and HMAC cutover with an unresolved hold. Require one dispatch claim and fail-closed admission.

## ADR-012

**HTTP concurrency, replay and keyset pagination**

### Metadata

- Status: ACCEPTED — Explicit PO Approval
- Date: 2026-11-30
- Authority: TG-005 received explicit PO acceptance. TG-006 v0.2.0 closed against its version-specific owner decision after Round 2. A1 and A2 were explicitly selected.
- Governing Specs: [TG-003](../requirements/BUSINESS-RULES.md), [TG-005](DATABASE-DESIGN.md), [TG-006](../api/API-CONTRACT.md)
- Related FRs/NFRs: FR-02, FR-03, FR-05, FR-06, NFR-03, NFR-06, NFR-07

### Context

A committed command can lose its HTTP response. Edits, moderation and pagination can interleave with retries.

### Decision

Preserve apply-v1 intent, command-scoped stage history, distinct content and row revisions, quoted ETag/If-Match for facts and scope-bound cursors.

From [TG-006](../api/API-CONTRACT.md):

Every page accepts optional cursor (opaque string, max 2048) and limit (integer 1–100, default 20). Page<T> = {items:T[],page:{limit:int,hasMore:bool,nextCursor:string?}}. Null cursor means end. Bind cursor integrity to caller scope, route, filters, sort and ranking version; invalid or changed bindings yield 400 INVALID_CURSOR. Keyset order is publishedAt DESC then id DESC for public job listings, submittedAt DESC then id DESC for applications, rank then stable id ASC for search; other lists use id ASC unless a time order is specified. Enforce live visibility on each page. Inserts before the cursor need a fresh first page; rank or eligibility changes can move or remove results. No snapshot guarantee.

From [TG-006](../api/API-CONTRACT.md):

FactWrite = {expectedRevision:rev,action:ACCEPT_FROM_CV|KEEP_INDEPENDENTLY|MANUAL,factType:SKILL|EXPERIENCE|EDUCATION|PROJECT|CERTIFICATE|LANGUAGE,value:text,assertionStatus:SUPPORTED|CONFIRMED_MISSING,canonicalSkillId?:uuid,taxonomyVersion?:text,extractionId?:uuid,evidencePath?:text}. For SKILL require mapped identity and taxonomy version, otherwise omit both. Across all fact types only MANUAL can assert CONFIRMED_MISSING. ACCEPT_FROM_CV and KEEP_INDEPENDENTLY with this status return 422 INVALID_VALUE. For ACCEPT_FROM_CV require current same-profile extraction and valid evidence path; save EXTRACTION_ACCEPTED even for edited values. For KEEP_INDEPENDENTLY or MANUAL retain only the asserted professional value, reject supplied evidence fields and clear existing references, quotes and offsets. Require explicit independent action even when converting an existing fact. Fact = {factId:uuid,factType,value,assertionStatus,canonicalSkillId:uuid?,taxonomyVersion:text?,provenanceKind:EXTRACTION_ACCEPTED|OWNER_AUTHORED,extractionId:uuid?,evidencePath:text?}, inheriting input field types. FactResult = {revision:rev,fact:Fact}. POST on existing mapped identity yields 409 INTENT_CONFLICT; owner reads current data and PUTs the existing fact explicitly. Removing a fact uses Rev header If-Match with quoted decimal profile revision. Successful Profile and FactResult responses and successful 204 fact deletes include ETag with the quoted current profile revision. A sequential delete uses the preceding response ETag as If-Match. Remove the assertion, leaving UNKNOWN. A stale write changes neither the fact nor revision. Full profile purge covers both provenance kinds.

From [TG-006](../api/API-CONTRACT.md):

Band = ENTRY|MID|SENIOR, Employment = INTERN|FULL_TIME|PART_TIME|CONTRACT. JobInput = {title:text,description:text,requirementsText:text,requirements:Requirement[],location:text,employmentType:Employment,experienceBand:Band}. Requirement = {canonicalSkillId:uuid,taxonomyVersion:text,priority:REQUIRED|PREFERRED,minimumLevel?:text}. JobPublic = JobInput plus {jobId:uuid,companyId:uuid,publishedAt:instant,contentRevision:rev}. Job = JobInput plus {jobId:uuid,companyId:uuid,state:DRAFT|PUBLISHED|CLOSED,rowRevision:rev,contentRevision:rev,clearedContentRevision:rev?,publishedAt:instant?,closedAt:instant?}. Revision = {expectedRevision:rev}. JobEdit = full JobInput plus Revision. Every write compares rowRevision. Content edit increments contentRevision and rowRevision, clears approval and returns a published listing to DRAFT. Clearance binds to exact contentRevision; publish checks clearance and company status in the same transaction. Closure from draft or published is terminal. Suppression hides immediately and clears clearance. Filter saved-job and browse lists by current visibility, including after close, suppression or company disablement. Repeated set/clear on a visible job returns 204. Removal performs no cross-owner lookup.

From [TG-006](../api/API-CONTRACT.md):

**Applications and stage history.** Apply = {contentRevision:rev} as shown to the candidate when applying. Key header = Idempotency-Key. For application submission the client supplies one opaque intent UUID and reuses it on retry. Scope the key to the live (profileId,jobId) pair. Compute submissionIntentDigest as SHA-256 of the ASCII string formed by joining `apply-v1`, lowercase canonical profile UUID, job UUID, key UUID and base-10 contentRevision (no leading zeros) with LF and no trailing LF. Exclude credentials, headers other than the intent identity, transient profile revisions and wall-clock time. Never return the digest. Under the shared job lock, first check a committed authorized pair: identical digest returns 200 with existing Application even after closure, changed digest returns 409 INTENT_CONFLICT. For a new pair require visible open job (404), current contentRevision (409 REVISION_CONFLICT) and live profile. Persist application and initial event once, return 201. Different keys never create a second row. After purge a new profile cannot recover the old replay.

From [TG-006](../api/API-CONTRACT.md):

Application = {applicationId:uuid,jobId:uuid,stage:Stage,revision:rev,submittedAt:instant,subjectRevoked:bool,history:Event[]}. Event = {revision:rev,priorStage:Stage?,stage:Stage,actorKind:CANDIDATE|RECRUITER,occurredAt:instant}. Initial submission has null priorStage and CANDIDATE. A manual transition records the previous stage and RECRUITER. These roles carry no personal attribution. Filter lists by stage within authorized scope before paging. Stage = SUBMITTED|IN_REVIEW|OFFERED|REJECTED. Counts = {submitted:int,inReview:int,offered:int,rejected:int}; apply account or active company filter before counting. StageCommand = {commandId:uuid,expectedRevision:rev,targetStage:Stage}. Under current authority and application/profile locks, resolve (applicationId,commandId) before comparing current revision. Same original revision and target returns the original Event with 200, even after later transitions; changed payload returns 409 INTENT_CONFLICT. An unseen command against a revoked profile returns 409 APPLICATION_HISTORY_FROZEN, including before physical purge. A matching prior command may return only the authorized minimized event. Otherwise stale revision returns 409, illegal edge 422, valid action appends one event and audit with stage update, returning 201. SUBMITTED allows IN_REVIEW or REJECTED; IN_REVIEW allows OFFERED or REJECTED. No other moves. Opt-out alone permits manual workflow updates but removes all discovery projections. Even before opt-out the application payload contains workflow fields only. On purge preserve minimum history with no candidate identifier, contact, CV or evidence. Counts remain scoped.

### Alternatives Considered

- Checking current revision before looking for the committed command rejects valid retries.
- Offset pagination on changing data can skip or repeat records and cannot bind filters to the caller.

### Consequences & Trade-offs

- Positive: Clients can recover the committed outcome.
- Negative: The server retains replay identity and validates cursor context.
- Residual Risks: Eligibility can change between pages.

### Revisit Triggers & Verification Plan

NOT_VERIFIED — TG-014, TG-019, TG-020, TG-021, TG-049. Replay apply after closure and a stage command after another transition. Change intent under the same key, reuse a cursor across callers, and issue a stale fact edit. Check exact TG-006 statuses.

## Requirements traceability

Each milestone names planned verification. All runtime evidence is NOT_VERIFIED. The [SRS](../requirements/SRS.md) governs acceptance behavior.

| Requirement | Accepted requirement | Governing ADRs | Verification milestones |
|---|---|---|---|
| FR-01 | Register as candidate; authenticate; obtain authorized session; sign out. Recruiter/admin privilege is assigned only via an authorized process. | ADR-007, ADR-006 | TG-016 |
| FR-02 | Read and edit own professional profile; manage demo search eligibility, private by default; review/correct extracted suggestions. | ADR-005, ADR-008, ADR-012 | TG-018 |
| FR-03 | Authorized recruiter manages own fictional company and drafts/publishes/closes jobs subject to moderation. Capture title, description, requirements and publication state. | ADR-006, ADR-012 | TG-019 |
| FR-04 | Browse/search published jobs, view job detail, save/unsave for own account. | ADR-002, ADR-006 | TG-020/030 |
| FR-05 | Submit an application to an open published job; candidate views own history and status. | ADR-001, ADR-012 | TG-020 |
| FR-06 | Authorized demo recruiter reviews applications and manually updates allowed stages with audit history; basic dashboard summarizes scoped records. | ADR-005, ADR-006, ADR-012 | TG-021/022 |
| FR-07 | Candidate submits supported synthetic PDF/DOCX; system validates and saves privately and returns processing reference/status without waiting for AI. | ADR-004, ADR-008, ADR-009 | TG-023/024 |
| FR-08 | Durable job exposes PENDING, PROCESSING, COMPLETED, FAILED, CANCELLED; worker claims eligible work, records attempt and result; retries within limits. | ADR-003, ADR-005 | TG-025/044/045 |
| FR-09 | Extract skills, experience, education, projects, certificates, languages with evidence; validate output against schema; retain unknowns; owner can correct suggestions. | ADR-005, ADR-009 | TG-026/027 |
| FR-10 | Normalize known aliases against versioned taxonomy, retain original term and evidence; unknown terms remain identifiable. | ADR-009 | TG-028 |
| FR-11 | Store embeddings for approved search text with content hash, model/version and dimensions; invalidate changed or deleted inputs. | ADR-002, ADR-003, ADR-009 | TG-031 |
| FR-12 | Keyword and semantic search use common eligible corpus, filters and authorization; return paginated ranked results. | ADR-002, ADR-006, ADR-010 | TG-030/032 |
| FR-13 | Fuse ordered lists using deterministic reciprocal rank fusion (RRF) and stable tie-break. | ADR-002, ADR-010 | TG-033 |
| FR-14 | Candidate views job recommendations with versioned deterministic fit indicators, component explanations and evidence. | ADR-009, ADR-010 | TG-034/035 |
| FR-15 | Show skill-gap explanation and learning directions linked to job-related requirements. | ADR-010 | TG-036 |
| FR-16 | Demo recruiter searches and manually shortlists eligible synthetic profiles; can inspect allowed evidence. | ADR-005, ADR-006, ADR-008, ADR-010 | TG-021/030–035 |
| FR-17 | Admin manages authorized account/company/job moderation and views processing and usage summaries, redacted audit. | ADR-006, ADR-007, ADR-011 | TG-018/019/029 |
| FR-18 | Candidate requests deletion; revoke access and invalidate search immediately on accepted request; purge source, extracted and derived records with documented backup lifecycle. | ADR-003, ADR-004, ADR-005 | TG-023–036/048 |
| FR-19 | AI feature gate default off; record provider/model, requests, token usage, estimated cost; enforce approved quota and reserve worst-case cost atomically before paid requests; track settled and unresolved reservations. | ADR-011 | TG-026/029 |
| FR-20 | If semantic retrieval is unavailable, run authorized keyword retrieval where available and label degraded mode. | ADR-002, ADR-010 | TG-033 |
| NFR-01 | Server-side auth, RBAC, ownership, company membership, secret protection, least privilege. | ADR-004, ADR-006, ADR-007, ADR-008 | TG-016, TG-048 |
| NFR-02 | Validate extension, content and size; bounded parser time/memory and safe errors; treat CV text as untrusted. | ADR-004, ADR-008, ADR-009 | TG-024, TG-048 |
| NFR-03 | Durable processing, controlled retry, restart recovery and idempotent logical outputs. | ADR-003, ADR-005, ADR-012 | TG-025, TG-045 |
| NFR-04 | Transparent errors, degraded mode and recovery. | ADR-003, ADR-009, ADR-010 | TG-029, TG-033 |
| NFR-05 | Version models, prompt/schema, content, taxonomy, scoring configuration and dataset; record seed/index settings. | ADR-009, ADR-010 | TG-040, TG-042 |
| NFR-06 | Maintainable feature-based modules, migration history, documented APIs. | ADR-001, ADR-002, ADR-012 | TG-014, TG-049 |
| NFR-07 | Responsive accessible English UI, keyboard support, labels, focus and loading/empty/error states. | ADR-003, ADR-007, ADR-010, ADR-012 | TG-017, TG-036, TG-049 |
| NFR-08 | Redacted structured logs, correlation IDs, job metrics and AI usage. | ADR-006, ADR-011 | TG-029, TG-048 |
| NFR-09 | Deletion propagation, default privacy and controlled retention. | ADR-002, ADR-004, ADR-005, ADR-008 | TG-048, TG-054 |
| NFR-10 | Reproducible performance and relevance evaluation. | ADR-001, ADR-002, ADR-003, ADR-010 | TG-040, TG-047, TG-050 |

FR-21, FR-22 and FR-23 remain deferred under change control. Synthetic comparison and advanced pipeline analytics, resume versions and notifications, and advanced admin analytics and taxonomy management require separate scope approval.

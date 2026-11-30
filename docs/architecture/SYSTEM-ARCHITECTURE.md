# TalentGraph AI system architecture

**TG-004 v0.1.0 | ACCEPTED | 2026-11-29**

## Scope and inputs

This is the accepted MVP architecture for a local synthetic recruitment demo. It follows the [PRD](../product/PRD.md), [MVP scope](../product/MVP-SCOPE.md), [SRS](../requirements/SRS.md) and [accepted business rules](../requirements/BUSINESS-RULES.md). The [use cases](../requirements/USE-CASES.md), [state transitions](../requirements/STATE-TRANSITIONS.md) and [permission matrix](../requirements/PERMISSION-MATRIX.md) govern observable behavior. The design below assigns ownership and execution boundaries. It describes software to be built.

## Component view

Arrows indicate calls or access. Indented branches show responsibilities inside the same Java application. Domain packages expose operations to other packages. Each owner controls its repositories and writes. A use case can invoke several owners inside one PostgreSQL transaction.

```text
Visitor / Candidate / Recruiter / Admin
                  |
            React client
                  | REST
        Spring Security + request handlers
                  |
                  +--> Identity       accounts, sessions and current role
                  +--> Profiles       candidate facts, consent and deletion intent
                  +--> Recruitment    company, job and application workflow
                  +--> Resumes        private upload and durable processing
                  +--> Discovery      eligible retrieval and explained fit
                  +--> Administration scoped controls and operational summaries

Worker loop --> Resumes   --> private object storage
Worker loop --> Discovery --> PostgreSQL FTS and pgvector
Resumes / Discovery --> AI Usage --> mock or gated provider adapter
Domain owners --> PostgreSQL through owner-specific persistence operations
```

Identity authenticates the caller. Each owner enforces resource access at read or commit time. Administration delegates account and listing mutations to their owners. Discovery consumes eligible projections from Profiles and Recruitment. An adapter may return an extraction suggestion or a vector. Only its calling domain can validate and publish that result. React can request operations and display their outcomes. Client state, role hints, document text and provider output are untrusted inputs.

## Local deployment view

```text
Developer machine
  Browser running React <---- local frontend host (Vite during development)
          |
          | REST to local API
          v
  Compose network
    Spring Boot JVM (Java 21)
      |-- request handlers and bounded background worker loop
      |-- Flyway / owner repositories ----> PostgreSQL + pgvector volume
      |-- private object adapter ---------> local private object store + volume
      |-- AI Usage adapter ---------------> in-process mock (default, also in CI)
      '-- explicitly approved local experiment only
                    '-- outbound TLS -----> external provider
```

Expose the client and API locally for the owner demo. Keep data stores on the internal network. Load secrets at runtime only in the approved experiment environment. Public demo and CI use synthetic inputs with paid execution disabled. The planned startup order is private stores, database migrations, API and worker readiness, then the local client. An unavailable database keeps the API unready. An unavailable object store prevents upload acknowledgment. Loss of the semantic provider can still allow keyword search. TG-011 through TG-017 own runnable setup and verification. RabbitMQ/outbox, Redis and Prometheus/Grafana enter at TG-044/045, TG-046 and TG-051 respectively.

## Write ownership and requirement coverage

| Primary owner | MVP requirement | Owned operation and boundary |
|---|---|---|
| Identity | FR-01 | Register candidates and manage authentication state. Resolve current role and enabled status. Company membership is supplied by Recruitment. |
| Profiles | FR-02 | Write owner-confirmed facts and discovery consent. Candidate corrections require owner authority and current revision. |
| Recruitment | FR-03 | Own companies, membership, job content revisions and publication. A moderation decision applies only to its reviewed revision. |
| Recruitment | FR-04 | Serve visible listing details and own one save per candidate/job. Recheck visibility on saved links. |
| Recruitment | FR-05 | Serialize eligibility with closure and own the unique application and initial history. |
| Recruitment | FR-06 | Commit a valid manual stage change and audit together. Scope dashboard counts before aggregation. |
| Resumes | FR-07 | Stage private bytes, then persist an owned reference and processing job before acknowledging. Reclaim orphaned staged objects after failure. |
| Resumes | FR-08 | Own durable claims, attempts, safe failure reasons and output publication. Owner-scoped request replay with changed bytes is a conflict. |
| Resumes | FR-09 | Validate extraction schema and evidence against the source revision. Store suggestions separately from owner-approved facts. |
| Resumes | FR-10 | Normalize against a versioned taxonomy, retaining original wording and unresolved terms. |
| Discovery | FR-11 | Own versioned derived search text and vectors. Use only authorized current inputs. Gate paid embedding calls through AI Usage. |
| Discovery | FR-12 | Query the eligible corpus using common authorization, filters and stable pagination in both retrieval modes. |
| Discovery | FR-13 | Fuse unique ranks by reciprocal rank fusion with stable ID tie-breaking. |
| Discovery | FR-14 | Compute a candidate-facing fit from versioned inputs and expose the evidence for each available component. |
| Discovery | FR-15 | Show supported, confirmed missing and unknown skills distinctly. Scoring weights and unknown aggregation belong to TG-034/042. |
| Recruitment | FR-16 | Persist manual, company-scoped shortlist entries. Require current discovery eligibility on save and read. |
| Administration | FR-17 | Own redacted administrative audit. Invoke Identity or Recruitment to apply controls, committing the change and audit atomically. Read processing and usage summaries under separate inspection permissions. |
| Profiles | FR-18 | Coordinate owner deletion. Resumes handles source-specific revocation and purge, Discovery its derived records, Recruitment affected personal projections. |
| AI Usage | FR-19 | Own approved envelopes, project-wide exposure, per-attempt holds and reconciled usage. Only the Product Owner authorizes spending. |
| Discovery | FR-20 | Label keyword fallback and distinguish dual-path failure from an empty successful search. |

FR-21 through FR-23 remain deferred under change control. Job history, analytics or deployment infrastructure do not implicitly enable them.

## Four consistency walkthroughs

### 1. Application retry after job closure

Recruitment authenticates the candidate through Identity and checks current ownership. Resolve an identical previously committed submission first. Its authorized owner can read it after closure. For a new application, serialize the eligibility decision with closing or suppressing that job, enforce unique candidate/job identity and commit the initial history with the application. A close that wins first bars insertion. If insertion wins first, closure preserves the application. A lost response or unique-key race resolves to the existing authorized outcome. A conflicting payload cannot overwrite it. Company recruiters change stages manually against the current revision. A competing decision cannot add a second audit event.

### 2. Resume deletion or claim expiry during extraction

Only an owner may upload a supported synthetic fixture. Resumes stages private bytes, then commits the reference and PENDING job. A worker claims the job in a short transaction, counts its attempt and performs bounded parsing and provider work outside that transaction. It treats embedded text as data, sends only necessary redacted content and validates suggestions before publishing. At commit, verify current generation, unexpired claim, active source and processing version. The output and COMPLETED state commit together. Expiry prevents publication even before reassignment. Permanent errors and exhausted retries produce FAILED with a safe reason.

For a deletion, commit the affected access revocation, invalidation of live work and durable cleanup intent together. Reads, including direct object access through the application, consult current revocation. If deletion commits first, stale completion cannot recreate records. If completion wins first, deletion revokes the committed output. Physical object/vector cleanup can retry independently. Keep partial cleanup visible to the owner, reapply revocations before serving restored data, and leave backup expiry to TG-008. Financial reconciliation can continue using minimized attempt identifiers.

### 3. Eligible hybrid search and keyword fallback

Discovery derives the target from the actor. Candidates search visible jobs. Authorized recruiters search opted-in fictional profile projections. Apply the same current eligibility predicate before either FTS or vector retrieval, exclude incompatible vectors and recheck visibility before returning results or reusing a cache entry. Version vector identity by authorized scope, content, model and dimensions. Fuse lists deterministically, deduplicating each list and using a stable tie-break. Search performs no application-stage writes.

If embedding is unavailable or its gate refuses dispatch, return authorized keyword results labeled degraded. If both paths fail, return a retriable error. A valid empty corpus yields an empty state. Opt-out immediately removes discovery and shortlist evidence. An enabled company member processing an existing application retains only application reference, job, stage and stage history. Counts and direct lookup obey the same scope.

### 4. Ambiguous AI dispatch and spending

Route extraction and embedding through the same AI Usage operation. The default mock runs without credentials. Paid local work requires explicit approval, synthetic data, reconciled billing, current prices and bounded worst-case cost including fees and taxes. In one transaction reserve against both the approved envelope and the USD 10 lifetime project balance after all settled costs and outstanding holds. Persist attempt identity and claim the dispatch once before crossing the network. Keep provider calls outside the database transaction.

With USD 1 available, two concurrent USD 0.70 attempts can authorize at most one dispatch. A crash around dispatch or a timeout leaves its hold outstanding whenever non-dispatch cannot be confirmed. Redelivery of the same attempt cannot send it again. A separately approved retry needs its own affordable hold. On confirmed USD 0.50 settlement, atomically replace the USD 0.70 hold with the charge once. The resulting available balance is USD 0.50 in this example. Record actual overages and suspend paid execution on anomalies. A provider does not participate in the database transaction. Billing uncertainty remains until reconciliation. See the [budget policy](../product/BUDGET-POLICY.md).

## Maintainability, security and scale

| Decision | Benefit, cost and trigger to revisit |
|---|---|
| One deployable backend with feature packages | In-process calls can share transactions for moderation, stage history and revocation. All modules ship together. Enforce package interfaces and owner-only writes in reviews and module tests. Consider separation only with measured independent scaling or isolation needs. |
| Bounded worker in the initial JVM with durable database jobs | Restarts preserve work with few local dependencies. Parsing competes for CPU and memory with API requests. Bound concurrency, deadlines and decompression, and measure queue age, retries and API latency. The same claim contract can serve a separate worker process later. Validate parser isolation before enabling public upload. |
| PostgreSQL for business data, FTS and vectors | A single eligibility model makes privacy and replay easier to verify. Vector scans and job polling can compete with writes. Inspect query plans and p95 under a reproducible workload before choosing approximate indexes or Redis. Recheck authorization even on cache hits. |
| Private object storage behind Resumes | Keeps large binary data out of database transactions and owner checks at the serving boundary. Object and SQL writes can diverge. Use staged upload, cleanup intent and idempotent purge. |
| Shared provider gate with conservative holds | One enforcement point covers extraction and embedding. Uncertain charges temporarily reduce capacity. Keyword fallback and mock fixtures preserve useful local behavior while billing is unresolved. |

Send correlation IDs, durations, job state counts, fallback mode and redacted usage to operational diagnostics. Keep raw CVs, credentials and provider payloads out of logs. Restrict audit reads separately from private source access. Review least privilege, negative cross-company cases and revocation under load. Track worker backlog, storage cleanup age and unresolved reservations alongside throughput. No latency, fairness, cost saving or scale target is claimed as measured.

## Verification and downstream decisions

The four walkthroughs are design checks against UC-03/05/06, UC-07/08/09/14, UC-02/10/12 and UC-15. At implementation, verify competing commits and unique outputs with database integration tests, malformed uploads and lease expiry with worker fixtures, and owner/recruiter/administrator denial paths through normal entry points. Exercise authorized fallback and failure states through the UI. Use a mock ledger and provider for duplicate settlement and unknown-billing cases. Demo interactive flows at the checkpoints in the [roadmap](../product/PRODUCT-ROADMAP.md).

| Task | Decision handed forward |
|---|---|
| TG-005 | Tables, constraints, access paths and concrete serialization mechanism for the identified writes |
| TG-006 | HTTP contracts, replay representation, status and conflict responses |
| TG-007 | Parser and provider schemas, model/version compatibility, bounds and retry timing |
| TG-008 | Session revocation, secret handling, controlled synthetic uploads, storage authorization, retention and restore policy |
| TG-009 | Formal ADRs and rationale for design choices reviewed here |

Architecture acceptance concerns these ownership and failure contracts. Runtime startup, rendered UI, tests and performance evidence belong to their implementation milestones.

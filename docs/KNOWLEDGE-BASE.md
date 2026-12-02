# Engineering knowledge base

TG-005 round 2 implementation reminders: verify the profile-before-application locking path or atomically persist a revocation marker (TG-014/TG-021). Measure unfiltered recruiter pagination and search projection filter indexes on representative workloads (TG-014/TG-030/TG-047). These are future implementation checks.

TG-005 v0.2.0 separates a cleanup receipt from its deleted target, an independently saved assertion from source evidence, and synchronous keyword visibility from asynchronous vector computation. D1 freezes application stages when profile deletion is accepted. D2 preserves a fact after CV deletion only if the owner explicitly chose independent storage or entered it manually.

TG-005 distinguishes single-row checks, key constraints and shared-row serialization. See the [transaction walkthroughs](architecture/DATABASE-DESIGN.md#invariants-and-transaction-boundaries) for the proposed lock order, worker fence and lifetime cost ledger.

The accepted TG-004 architecture uses a single PostgreSQL commit for application creation and initial history, while external object storage and provider calls require separate recovery steps. See the [architecture walkthroughs](architecture/SYSTEM-ARCHITECTURE.md#four-consistency-walkthroughs).

The TG-003 v0.1.1 review distinguishes authorization to read a committed outcome from eligibility to perform a new write. A lost response followed by listing closure is the worked example in the [review evidence](CHANGE-LOG.md#tg-003-review-evidence).

| Topic | Project example | Evidence level |
|---|---|---|
| Business identity and idempotency | Candidate/job identifies one application even if a successful response is lost. | Proposed TG-003 contract, UC-05 |
| Transaction boundaries | Job closure and application creation need a consistent order. A stage update and its audit entry commit together. | Proposed TG-003 contract, UC-05 and UC-06 |
| Worker recovery | A new claim fences the previous worker. Completion rechecks the source and claim before publishing. | Proposed TG-003 contract, UC-08 |
| Privacy | Revocation cuts off access immediately. Cleanup can retry privately and backups follow their retention policy. | Proposed TG-003 contract, UC-14 |
| Budget | Atomic worst-case reservations bound concurrent dispatch. Ambiguous usage remains reserved. | Accepted SRS FR-19, proposed TG-003 workflow UC-15 |

Read the [use cases](requirements/USE-CASES.md) for observable outcomes and the [interview handbook](INTERVIEW-HANDBOOK.md) for a verbal walkthrough. Runtime behavior, throughput and coverage require evidence from later implementation tasks.

## TG-006 HTTP boundaries

The [API contract](api/API-CONTRACT.md) uses path-scoped company authority, keyset pagination, explicit command replay, revision checks and exact micro-USD strings. A deletion retry identifies the original profile independently of the current profile. Application replay checks the authorized committed intent before testing current job visibility. Unknown evidence and retrieval failure have distinct wire representations. Runtime verification belongs to the implementation tasks.

## TG-006 Round 1 corrections

The API uses the account session epoch as the moderation concurrency token. A recruiter can create a fresh company with its initial membership in one transaction. Editing an existing company always checks current membership. Public job browse is keyword-only; semantic retrieval stays on authenticated routes.

## TG-007 AI pipeline

Evidence uses normalized Unicode code points and rejects masked intervals. Durable publication checks the live generation after locks are acquired. Model space identity and scoped projection hash prevent stale vector reuse. RRF combines ranks, and budget holds survive ambiguous dispatch failures. See the [pipeline design](architecture/AI-PIPELINE-DESIGN.md).

TG-007 v0.2.0 separates provider quotes from validated wire offsets. The Java validator resolves one exact occurrence in the window or specified line, adds the window base in code points, and checks the original slice and mask intervals. A hard budget denial ends extraction immediately. An uncertain dispatch keeps its hold.

## TG-008 accepted security design

Identity serializes credential consumption. Recruitment applies live company predicates before counting or mutating. Resumes admits authenticated fixture bytes, and cleanup extends deletion across backup restore via an external journal. The [design](security/SECURITY-PRIVACY-DESIGN.md) assigns each negative case to an implementation milestone. The [verification report](coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md) separates model evidence from pending runtime checks. Before scaling beyond one JVM, verify admission across replicas, parser saturation and coherent revocation fences.

Round 1 clarified that a signed resume authenticates only its own bytes. Discovery requires an independently verified profile bound to its owner and current content. The revocation journal authenticates the action and sequence along with the target so replay cannot silently weaken deletion into opt-out. Startup verifies the independent head and reconciles durable intent into PostgreSQL before readiness.

## TG-009

Use the [ADR catalog](architecture/ADRS.md) to locate decision owners, rejected alternatives and measurable revisit triggers. Review results must identify an exact artifact.

## TG-010 frontend handoff

The [screen inventory](design/UI-UX-SPEC.md#screen-and-contract-inventory) connects design frames to server operations. Key recruiter requests and cached pages by selected company, and discard late responses after a switch. Use the same status components on desktop and mobile so error, evidence and frozen-history semantics stay consistent. Production behavior awaits runtime tests.

## TG-011 repository hygiene

Normalize ordinary source to LF and preserve reviewed artifact bytes through explicit attributes. A clean checkout should reproduce their SHA-256 values. Verify effective Git author and committer before creating objects. Ignore rules protect untracked local configuration; staged content needs a separate scan. For TG-011, hash the raw bytes returned by git show HEAD:<path> to detect staging conversions. Commit 2 records the verified Commit 1 ID and lets the independent reviewer run the clean-tree check against the handoff itself.

## TG-012 Spring MVC request lifecycle

Controller advice handles mapped controller errors. MVC preflight can terminate before a controller runs, so the CORS processor serializes the same error record using the configured ObjectMapper and Clock. The first filter attaches the server UUID to the servlet request and MDC. Readiness indicators can add dependency checks as the monolith grows while the public response stays generic. A busy dependency can make an instance unready while its process remains live. Load capacity awaits TG-050.

## TG-013 · Frontend foundation and verification

React renders role routes inside one responsive shell. The native dialog handles mobile modality and cancellation. Components consume Tailwind roles backed by the 35 approved CSS variables. A shared same-origin client preserves HTTP status, correlation ID, typed errors and retry delay. The shell probes health once per mount and on manual retry. Cleanup aborts stale requests. Route labels describe destinations and confer no permissions.

Reuse these primitives when domain screens arrive. Keep pagination cursor-based and authorize each resource on the server. Frontend throughput, production bundle size and accessibility measurements await their runtime gates.

## TG-014 · PostgreSQL schema foundation

Flyway runs as the schema owner. The runtime role appends an application-generated audit UUID in the business transaction and reads the owner's explicit column projection. Revoking base-table reads also rules out INSERT RETURNING there. The readiness indicator requires both connectivity and pgvector. Database exceptions yield an unavailable response through the existing readiness service.

Composite keys enforce cleanup ownership and envelope membership. The FK constraints alone cannot prove that an extraction belongs to the profile accepting a fact. The domain writer must lock and validate the source chain. D1 purge clears the candidate link and intent digest together. D2 keeps extraction evidence only for source-bound facts.

Two partial GIN indexes cover keyword search by source. Exact cosine distance supplies a baseline for TG-047, where recall, latency and index maintenance cost can be measured. The live suite rolls synthetic writes back and uses savepoints to distinguish privilege denials from check violations. Runtime results await independent review.

## TG-015 — Local Compose operations

The Postgres image creates roles and installs vector on first initialization. Flyway then uses the schema owner while normal queries use the restricted app role. TCP health probes avoid passing during the temporary socket-only bootstrap. The frontend publishes a single browser origin, and only the backend can reach both bridges. Inspect the failing dependency first when startup stalls. Persistent local volumes support one workstation. The [startup guide](../README.md) covers shutdown and volume retention.

## TG-016 — Identity, sessions and RBAC

Passwords owns the two Argon2id slots. AccessTokens signs short-lived grants and verifies against a local key ring. IdentityService owns the account-first transaction order, digest-only session storage and live authority checks. IdentitySecurity applies the TG-006 route catalogue before MVC dispatch. Downstream mutations must recheck ownership and authority in their own transaction.

For offline synthetic provisioning use AdminPopulationGuard.provision or change inside the application context. Every administrator transition acquires the same transaction advisory lock before locking the account. Refresh replay invalidates the epoch only after proving the revoked credential was live in the current epoch. The [TG-016 implementation report](coordination/tasks/TG-016/IMPLEMENTATION-REPORT.md) describes failure paths and verification.

## TG-017 CI and telemetry

Governance gates release three independent runner jobs. Maven and npm caches hold dependencies. Each backend job has a new PostgreSQL cluster with pgvector, a Flyway schema owner and a restricted application login. The integration profile checks the loopback database name before running tests. Cancelling superseded runs by ref bounds redundant builds as branch activity increases.

Gitleaks checks secret patterns in the working tree. The hash exception requires both the exact verifier path pattern and one reviewed digest. Trivy checks each Dockerfile before Compose builds. These scans cover different failure modes. The mock-only guard fails closed before application jobs can start.

A MockMvc probe captures Logback events synchronously with their MDC context. Each response correlation ID must occur in that request's events, each thread must release its MDC entry, and synthetic password, bearer and cookie markers must stay private. CI separately scans Maven output, including the live integration suite, and discards the private logs after verification. See the [implementation evidence](coordination/tasks/TG-017/IMPLEMENTATION-REPORT.md).


## TG-018 — Candidate Profiles, D2 Fact Provenance, Privacy & Admin Account Controls

- **Commit-Time Authority Recheck (`account -> session`):** HTTP filter verification alone is vulnerable to TOCTOU races if an administrator disables an account or a session is revoked while another write waits on locks. `AccountModerationPort.requireLiveUnderLock` locks `account` (`FOR UPDATE` or `FOR SHARE`) then `session` (`FOR SHARE`) and checks `enabled`, `role`, `session_epoch`, `revoked_at IS NULL`, `epoch_at_issue`, and `expires_at > clock_timestamp()` inside the write transaction. Dual-account admin moderation locks actor and target accounts in deterministic UUID order under `pg_advisory_xact_lock(840016)` to avoid deadlocks and verify actor liveness before target lookup.
- **D2 Provenance & TG-007 Evidence Pointer Validation:** Accepting a CV suggestion (`ACCEPT_FROM_CV`) requires locking `resume -> processing_job -> extraction` (`FOR SHARE`) in `TG-005` order, matching `extraction.source_revision = resume.source_revision`, and validating the raw `evidencePath` JSON Pointer (`^/suggestions/(0|[1-9][0-9]*)/evidence/(0|[1-9][0-9]*)$`) against a valid non-blank `path` and `0 <= start < end` span. Only an explicit `KEEP_INDEPENDENTLY` or `MANUAL` action persists `OWNER_AUTHORED` with cleared provenance; only `MANUAL` may assert `CONFIRMED_MISSING`.
- **Optimistic Locking & Snapshot Reads:** `GET /api/v1/profile` executes at `REPEATABLE_READ` so `revision`/`ETag` and `facts` share one MVCC snapshot. Sequential fact deletions forward the exact server-emitted quoted `ETag` from `204 No Content` as `If-Match`.
- **HMAC Keyset Cursors & Transactional Redacted Audit:** Cursors bind `(callerScope, route, filtersHash, sort, rankingVersion)` with HMAC-SHA-256 and reject blank/tampered/cross-scope cursors with `400 INVALID_CURSOR`. Admin account changes insert into `audit_event` (plain `INSERT`, no `RETURNING`, `Propagation.MANDATORY`) so audit failure rolls back the account toggle atomically; admin queries read exclusively from `audit_event_redacted` with bounded `[from, to)` UTC intervals. See [TG-018 implementation report](coordination/tasks/TG-018/IMPLEMENTATION-REPORT.md) and [TG-018 review report](coordination/tasks/TG-018/REVIEW-REPORT.md).


## TG-019 — Company & Job Management, Moderation & Synchronous Job Search Projection

- **Strict `search_document` Projection Alignment & Partial GIN Usage:** Public job browse (`GET /api/v1/jobs`) uses `INNER JOIN search_document sd ON sd.job_id = j.id` with explicit `sd.job_id IS NOT NULL` and `sd.source_revision = j.content_revision`, matching the partial GIN index `search_job_fts (WHERE job_id IS NOT NULL)` and excluding stale-revision projections immediately. Row-value tuple keyset comparison `(j.published_at, j.id) < (?, ?)` bound with UTC `OffsetDateTime` aligns directly with `job_published_page (published_at DESC, id DESC)`.
- **Module-Owned Lock Ordering on Company Disablement & Re-Enablement:** When Administration disables a company, `RecruitmentModerationPort.toggleCompanyEnabled` locks `account -> session -> company (FOR UPDATE) -> job (ORDER BY id ASC FOR SHARE)` inside `recruitment`, then passes the sorted `jobIds` to `DiscoveryProjectionPort.invalidateJobProjections` which locks `search_document (ORDER BY id ASC FOR UPDATE)` before deleting — preserving both `TG-005` deadlock-free lock order and strict module table ownership (Discovery never queries Recruitment's `job` table). Re-enabling a company synchronously re-upserts `search_document` for every currently `PUBLISHED` cleared job before commit.
- **TOCTOU-Free Company Reads & Non-Locking Pre-Check:** `getCompanyJob` enforces `company.enabled` and `membership.active` in a single atomic SQL join; `listCompanyJobs` runs at `Isolation.REPEATABLE_READ` with `company` + `membership` joined in SQL. Company write paths pre-check membership before taking `company FOR UPDATE` so unjoined recruiters cannot induce exclusive lock contention before receiving `404`.
- **Two-Revision Job Clearance Model (`rowRevision` vs `contentRevision`):** Admin clearance binds to exact `(rowRevision, contentRevision)` and never modifies `contentRevision`. Any Recruiter edit increments both `rowRevision` and `contentRevision`, clears `cleared_content_revision`, reverts `PUBLISHED` listings to `DRAFT`, and deletes `search_document` synchronously. See [TG-019 implementation report](coordination/tasks/TG-019/IMPLEMENTATION-REPORT.md) and [TG-019 review report](coordination/tasks/TG-019/REVIEW-REPORT.md).


## TG-020 — Saved Jobs, Idempotent Job Applications & Candidate Tracking

- **Apply-vs-Closure Serialization & `apply-v1` Intent Digest:** `ApplicationService.submitApplication` acquires locks in strict `TG-005` order (`account -> session -> company (FOR SHARE) -> profile (FOR SHARE) -> job (FOR UPDATE)`), re-verifying live profile ownership under lock before returning `404` on missing jobs or disabled companies (eliminating concurrent A1 profile-revocation leaks). Under `job FOR UPDATE`, it checks an existing `(profile_id, job_id)` row (`FOR SHARE`) BEFORE evaluating job visibility or `contentRevision`: identical SHA-256 `apply-v1` digest (compared with `MessageDigest.isEqual`) returns `200 OK` even after job closure, whereas changed intent (`Idempotency-Key` or `contentRevision`) returns `409 INTENT_CONFLICT`. New submissions check live visibility (`404`) before `contentRevision` (`409 REVISION_CONFLICT`), then atomically insert `application` (`revision = 1`) and initial `stage_event` (`revision = 1`, `prior_stage = NULL`, `actor_kind = CANDIDATE`). Read queries (`AppReadRow`) omit `submission_intent_digest` altogether.
- **Profile-Incarnation Keyset Cursors & Bodyless Validation:** `GET /saved-jobs` and `GET /me/applications` bind cursor scope to `"CANDIDATE:" + accountId + ":" + profileId` so cursors minted before a D1 profile purge & recreation (`profile_id = NULL, subject_revoked = TRUE, submission_intent_digest = NULL` + fresh `profileId`) are rejected with `400 INVALID_CURSOR`. `ContractValidation.requireEmptyBody(request)` enforces zero-byte request bodies on bodyless endpoints (`PUT`/`DELETE /saved-jobs/{jobId}`), returning `400 INVALID_REQUEST` on unexpected payloads.
- **Cross-Tab React Hydration & State Isolation:** `PublicJobDetail` separates `[jobId]` resource resets (`setJob(null); setCompany(null)`) from `[jobId, actor?.accountId]` candidate resets so cross-tab `BroadcastChannel` sign-in/sign-out never blanks an already-loaded job card, hydrates `saved`/`applied` with dual `seqRef`/`candidateSeqRef` guards, reuses one `Idempotency-Key` per `(jobId, contentRevision)` across transient retries, disables Apply on `409 REVISION_CONFLICT` until Reload, and forwards `correlationId` from `CandidateApplicationsPanel` via a ref-stabilized callback. See [TG-020 implementation report](coordination/tasks/TG-020/IMPLEMENTATION-REPORT.md) and [TG-020 review report](coordination/tasks/TG-020/REVIEW-REPORT.md).


## TG-021 — Recruitment Pipeline, Manual Shortlist & Acyclic Module SPIs

- **Acyclic Cross-Module SPIs (`shared.ports`):** Direct cross-module service imports between `recruitment`, `discovery`, and `administration` would introduce circular package dependencies (`recruitment <-> discovery` and `recruitment <-> administration`). Extracting `AuditEventRecorder`, `CompanyScopeAuthorizer`, and `ProfileProjectionReader` into `com.talentgraph.ai.shared.ports` preserves a strict DAG across all 7 feature modules (enforced programmatically in `TG-021/verify.py`) while keeping `@Transactional(propagation = Propagation.MANDATORY)` atomic commits intact.
- **Stage Transition Replay, D1 Freeze & Moderation Audit Separation:** `PipelineService.transitionStage` locks `account -> session -> company -> membership -> profile (FOR SHARE) -> job (FOR SHARE) -> application (FOR UPDATE)` before resolving `(application_id, command_id)`: exact replay returns the original `Event` (`200 OK`) with zero duplicate `stage_event`/`audit_event` writes even after later transitions or profile purge, while unseen commands check D1 freeze (`409 APPLICATION_HISTORY_FROZEN` both pre-purge `revoked_at IS NOT NULL` and post-purge `profile_id IS NULL`), optimistic lock (`409 REVISION_CONFLICT`), and `TG-003` edges (`422 INVALID_EDGE`). `AuditTrailService.listRedacted` filters `WHERE reason_code IS NOT NULL` so `GET /api/v1/admin/audit-events` strictly returns FR-17 moderation entries with non-null `ReasonCode` and never leaks FR-06 recruitment stage events.
- **Unsigned UUID Account Locking & Eligible Shortlist Joins:** Java's `UUID.compareTo` uses signed `long` comparison, inverting PostgreSQL's unsigned `ORDER BY id ASC` on ~50% of UUIDv4 pairs; `AccountModerationPort` compares MSB/LSB via `Long.compareUnsigned` so multi-account locks align with PostgreSQL ordering. Shortlist listing (`GET /companies/{companyId}/shortlist`) and direct projection (`GET /companies/{companyId}/profiles/{profileId}`) join live `revoked_at IS NULL`, verified `synthetic_fixture`/`fixture_provenance_hash`, `discovery_opt_in = TRUE`, `account.enabled = TRUE`, and `account.role = 'CANDIDATE'` before pagination and return strictly `SUPPORTED` `SKILL` facts.
- **Company-Keyed React Panels & Retryable-Only `commandId` Caching:** Keying `RecruiterPipelinePanel` and `RecruiterShortlistPanel` by `selectedCompanyId` alongside dedicated `mutationSeqRef` guards eliminates stuck-loading deadlocks and cross-company `finally` races. Stage `commandId` entries are reused strictly across retryable/ambiguous errors (`status === 0`, `429`, `5xx`, `retryable === true`) and invalidated immediately on terminal `4xx` rejections or `loadAll()`. See [TG-021 implementation report](coordination/tasks/TG-021/IMPLEMENTATION-REPORT.md) and [TG-021 review report](coordination/tasks/TG-021/REVIEW-REPORT.md).

## TG-022 — Dashboards, WCAG 2.1 AA Focus/Styling Guarantees, & Live Demo #2

- **Tailwind v3 Hex CSS Custom Properties & Opacity Modifiers:** When `tailwind.config.ts` binds color tokens directly to hex CSS variables (e.g., `surface: "var(--tg-surface)"`) without `<alpha-value>` RGB/HSL channels, Tailwind v3 silently omits opacity-suffixed utilities like `bg-surface/95` or `bg-lavender/40` from the production stylesheet. TalentGraph AI uses solid semantic token utilities (`bg-surface`, `bg-lavender`) and guards against dropped opacity modifiers in `TG-022/verify.py`.
- **Single-Landmark Loading Skeletons & Post-Commit Focus Restoration:** Wrapping visual `<SkeletonCard />` placeholders inside `aria-hidden="true"` under a single `<div role="status" aria-live="polite">` prevents duplicate `region` landmarks. Application detail panels use `<section ref={detailPanelRef} tabIndex={-1} aria-labelledby>` without `focus:outline-none` so the global 2px `:focus-visible` ring meets WCAG 2.1 AA 2.4.7, and closing a panel restores focus post-commit inside `useEffect([selectedApp, inspectingAppId])` once `disabled` clears on the triggering button.
- **Async Detail Inspection vs Stage Mutation Fencing:** Both `CandidateApplicationsPanel` and `RecruiterPipelinePanel` disable filter/pagination/transition controls while `inspectingAppId !== null` and increment `detailSeqRef` synchronously on `Close details`, reload, filter change, or `moveStage` so an in-flight detail response cannot overwrite newer pipeline state. See [TG-022 implementation report](coordination/tasks/TG-022/IMPLEMENTATION-REPORT.md), [TG-022 review report](coordination/tasks/TG-022/REVIEW-REPORT.md), and [Demo #2 evidence](coordination/tasks/TG-022/DEMO-2-EVIDENCE.md).

## TG-023 — Private Object Storage, Authenticated Revocation Journal & Cleanup Receipts

- **Lazy Multipart Parsing & Pre-Parse `Semaphore` Backpressure:** Enabling `spring.servlet.multipart.resolve-lazily: true` and pinning `spring.servlet.multipart.location` inside the private `0700` `STORAGE_LOCAL_ROOT` ensures `ResumeController` validates `Content-Type`, `Idempotency-Key`, and `Content-Length` and acquires the bounded `Semaphore` slot (`503` + `Retry-After`) *before* Tomcat parses multipart bodies or spills bytes to disk.
- **Database-First Serialization on the HMAC-Chained Local Revocation Journal:** Acquiring PostgreSQL `revocation_cursor WHERE id = 1 FOR UPDATE` *before* JVM `fileLock` and updating the durable on-disk head `(diskSequence, diskMacHex)` synchronously upon `FileChannel.force(true)` prevents monitor-over-DB-wait stalls and guarantees two concurrent commits advance sequentially without spurious `/api/v1/ready` `503`s while any rollback-after-append leaves `cursor < diskSequence` and fails closed immediately without ever forking the HMAC chain. Note that PostgreSQL rejects `SELECT ... FOR SHARE` inside `READ ONLY` transactions (`SQLSTATE 25006`), so `isReady()` uses a standard non-read-only `FOR SHARE` transaction.
- **Pinned Curator Synthetic Manifest & D1/D2 Cleanup Ordering:** `SyntheticFixtureAdmissionVerifier` verifies every curated synthetic fixture file and the canonical manifest bundle SHA-256 (`0bfa69bf...`) in constant time at startup and implements `ReadinessIndicator` so tampered or missing bundles fail `/api/v1/ready` closed. `CleanupProcessor` splits recruitment cleanup across `ApplicationPurgePort` (`application -> stage_event` before `resume`/`profile_fact`, `saved_job -> shortlist` after `profile_fact` and before `cleanup`) to obey `TG-005` canonical lock order and preserve `DERIVED`/`PROJECTIONS` receipts if `SOURCE` physical object deletion fails (`AC-18b`). See [TG-023 implementation report](coordination/tasks/TG-023/IMPLEMENTATION-REPORT.md) and [TG-023 review report](coordination/tasks/TG-023/REVIEW-REPORT.md).

## CR-001 — Master Project Update V2.0 (Forward-Only Flyway V7, USD 100 Cap & Orthogonal Stage 1 CV Screening)

- **Forward-Only Migration Discipline (`V7__budget_v2_and_cv_screening.sql`):** Never edit an applied Flyway migration (`V1`–`V6`), because Flyway validates checksums on startup and modifying historical SQL breaks every initialized environment. `V7` dynamically inspects `pg_constraint` via a PostgreSQL `DO $$` block to drop the unnamed V5 `<= 10.000000` CHECK constraints on `project_budget` and `budget_envelope`, adds explicitly named `<= 100.000000` constraints, updates the singleton `project_budget` row while preserving `reconciled = FALSE` and `execution_gate_enabled = FALSE`, and adds `cv_screening_result` with least-privilege `GRANT` to `talentgraph_app`.
- **Database-Enforced Two-Stage & Privacy Invariants (`ADR-014`, `ADR-016`):** `cv_screening_result` is orthogonal to `processing_job.state` so accepted `TG-003`/`TG-006`/`TG-023` job lifecycle invariants remain unbroken. Composite FKs `(resume_id, processing_job_id) -> processing_job(resume_id, id)`, `(profile_id, resume_id) -> resume(profile_id, id)`, and `(profile_id, duplicate_of_resume_id) -> resume(profile_id, id)` enforce strictly at the PostgreSQL layer that duplicate links can NEVER cross candidate profiles (`ADR-016`) and `CHECK (NOT (stage2_eligible AND screening_status <> 'VALID'))` guarantees non-`VALID` documents can NEVER enter Stage 2 AI (`FR-30`). On deletion, `ResumeService.purgeDerivedForResume` locks `processing_job -> cv_screening_result -> extraction`, clears sibling `duplicate_of_resume_id` pointers, and deletes `cv_screening_result` before deleting `processing_job`/`resume`.
- **Exact `BigDecimal` Budget Alert Thresholds (`ADR-013`):** `AiBudgetProperties.evaluateAlertLevel` computes `exposure * 100 >= cap * threshold` using exact `BigDecimal` multiplication (zero floating-point drift) across `25%`, `50%`, `75%`, `90%`, and `100%` hard-stop boundaries while keeping mock mode (`USD 0.00`) default. See [CR-001](change-requests/CR-001-MASTER-UPDATE-V2.0.md), [ADRS-V2](architecture/ADRS-V2.md), and [V2.0 Architecture Diagrams](architecture/ARCHITECTURE-V2-DIAGRAMS.md).

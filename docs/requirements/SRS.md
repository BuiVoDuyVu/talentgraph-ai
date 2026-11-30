# TalentGraph AI — Software Requirements Specification

**TG-002 | v0.2.0 | 2026-11-29 | ACCEPTED by the Product Owner**

Baseline: TG-001 PRD, MVP-SCOPE and PRODUCT-ROADMAP v0.2.0, accepted by Bùi Võ Duy Vũ on 2026-11-29. This document refines behavior and incorporates the owner-authorized USD 10 lifetime budget constraint via the accepted TG-001 v0.3.0 amendment; it does not authorize implementation. English UI and technical documentation; synthetic-data portfolio only.

## 1. System boundary and actors

Candidate owns a profile, resume and applications. Demo recruiter manages authorized fictional company/job records and eligible fictional profiles. Admin moderates and monitors authorized records. Anonymous visitors may view published jobs and public landing content. System workers perform durable processing, extraction and retrieval; AI output is untrusted and does not make hiring decisions. Public demo must not accept genuine resumes; use clearly labeled synthetic fixtures and controlled upload flow. A declaration alone is not a technical guarantee that a file is synthetic; TG-008 must finalize enforcement before deployment.

## 2. Functional requirements

Each FR is linked to a story and acceptance scenarios in the companion documents. All FR-01–20 are MVP; FR-21–23 are advanced/optional, not authorization for additional tasks.

| ID | Required behavior | Failure/edge behavior | Implementation trace |
|---|---|---|---|
| FR-01 | Register as candidate; authenticate; obtain authorized session; sign out. Recruiter/admin privilege is assigned only via an authorized process. | Reject invalid credentials generically, expired sessions and self-assigned privileged roles. | TG-016 |
| FR-02 | Read and edit own professional profile; manage demo search eligibility, private by default; review/correct extracted suggestions. | Reject other-user writes and private reads; opt-out removes search eligibility before next retrieval. | TG-018 |
| FR-03 | Authorized recruiter manages own fictional company and drafts/publishes/closes jobs subject to moderation. Capture title, description, requirements and publication state. | Deny foreign company access and invalid lifecycle transitions; draft or closed jobs cannot receive new applications. | TG-019 |
| FR-04 | Browse/search published jobs, view job detail, save/unsave for own account. | Empty results show clear empty state; nonvisible jobs cannot be discovered by direct identifier; duplicate save is idempotent. | TG-020/030 |
| FR-05 | Submit an application to an open published job; candidate views own history and status. | Concurrent duplicate submits yield one logical application; closed job rejects new application; unauthorized reads denied. | TG-020 |
| FR-06 | Authorized demo recruiter reviews applications and manually updates allowed stages with audit history; basic dashboard summarizes scoped records. | Reject invalid transitions, foreign records and stale conflicting updates; never auto-reject or offer. | TG-021/022 |
| FR-07 | Candidate submits supported synthetic PDF/DOCX; system validates and saves privately and returns processing reference/status without waiting for AI. | Reject oversized, empty, unsupported, corrupt or unsafe content; unsupported scan-only document receives clear error; no raw content in errors. | TG-023/024 |
| FR-08 | Durable job exposes PENDING, PROCESSING, COMPLETED, FAILED, CANCELLED; worker claims eligible work, records attempt and result; retries within limits. | Interruption recovers safely; duplicate delivery yields one logical result; deleted resume cannot be recreated; failed job visible. | TG-025/044/045 |
| FR-09 | Extract skills, experience, education, projects, certificates, languages with evidence; validate output against schema; retain unknowns; owner can correct suggestions. | Invalid JSON/schema or unsupported evidence is rejected or marked unknown, never fabricated; embedded instructions ignored. | TG-026/027 |
| FR-10 | Normalize known aliases against versioned taxonomy, retain original term and evidence; unknown terms remain identifiable. | Do not collapse distinct related skills; ambiguous terms require review or remain unmapped. | TG-028 |
| FR-11 | Store embeddings for approved search text with content hash, model/version and dimensions; invalidate changed or deleted inputs. | Incompatible vectors cannot mix in retrieval; retry/dedup scoped to ownership and version; failure is visible. | TG-031 |
| FR-12 | Keyword and semantic search use common eligible corpus, filters and authorization; return paginated ranked results. | No private or ineligible results, including direct lookup; unavailable semantic path reports degraded mode. | TG-030/032 |
| FR-13 | Fuse ordered lists using deterministic reciprocal rank fusion (RRF) and stable tie-break. | Handle empty lists, duplicate identifiers, missing ranks and invalid filter values; no invented scores. | TG-033 |
| FR-14 | Candidate views job recommendations with versioned deterministic fit indicators, component explanations and evidence. | Unknown evidence explicitly distinguished from confirmed gaps; never label fit as hiring probability; no unsupported qualification claims. | TG-034/035 |
| FR-15 | Show skill-gap explanation and learning directions linked to job-related requirements. | Distinguish confirmed missing skill, evidence unknown, and supported skill; avoid fabricated courses or guarantees. | TG-036 |
| FR-16 | Demo recruiter searches and manually shortlists eligible synthetic profiles; can inspect allowed evidence. | No real candidate ranking, private CV download, automatic shortlist or hiring actions; eligibility removal prevents retrieval. | TG-021/030–035 |
| FR-17 | Admin manages authorized account/company/job moderation and views processing and usage summaries, redacted audit. | Nonadmin actions denied; audit administrative changes; no unrestricted raw CV access. | TG-018/019/029 |
| FR-18 | Candidate requests deletion; revoke access and invalidate search immediately on accepted request; purge source, extracted and derived records with documented backup lifecycle. | Retry partial cleanup safely; block stale worker publication; show pending cleanup without claiming physical erasure before confirmation. | TG-023–036/048 |
| FR-19 | AI feature gate default off; record provider/model, requests, token usage, estimated cost; enforce approved quota and reserve worst-case cost atomically before paid requests; track settled and unresolved reservations. | When budget exhausted, unknown, disabled, or a request would exceed the approved allowance, refuse paid call and expose safe status; no secrets or raw CV in telemetry. | TG-026/029 |
| FR-20 | If semantic retrieval is unavailable, run authorized keyword retrieval where available and label degraded mode. | If keyword also fails, show retriable error, not a successful empty response. | TG-033 |
| FR-21 | Optional: compare fictional profiles with evidence and advanced pipeline analytics. | Same synthetic-only eligibility and human control; not MVP. | Change control |
| FR-22 | Optional: resume version history and notifications with explicit access rules. | No unauthorized past-version access; deletion applies to all relevant versions. | Change control |
| FR-23 | Optional: advanced admin model analytics and taxonomy management. | Version changes are auditable; monitoring planned TG-051 does not automatically authorize all optional features. | TG-051 / change control |

## 3. Non-functional requirements

| ID | Requirement | Verification |
|---|---|---|
| NFR-01 | Server-side auth, RBAC, ownership, company membership, secret protection, least privilege. | Negative route and cross-tenant tests; storage/secret policy review. |
| NFR-02 | Validate extension, content and size; bounded parser time/memory and safe errors; treat CV text as untrusted. | Invalid/corrupt/oversized/scan-only fixtures, zip expansion bounds, injection fixtures. |
| NFR-03 | Durable processing, controlled retry, restart recovery and idempotent logical outputs. | Interruption, duplicate delivery, timeout, cancellation/deletion races. |
| NFR-04 | Transparent errors, degraded mode and recovery. | Simulated provider outage, search failure and retry. |
| NFR-05 | Version models, prompt/schema, content, taxonomy, scoring configuration and dataset; record seed/index settings. | Repeat deterministic ranking; record AI nondeterminism rather than promising identical provider output. |
| NFR-06 | Maintainable feature-based modules, migration history, documented APIs. | Architecture review, build/migrations and module tests. |
| NFR-07 | Responsive accessible English UI, keyboard support, labels, focus and loading/empty/error states. | Playwright desktop/mobile viewport, keyboard and accessibility checks; human review. |
| NFR-08 | Redacted structured logs, correlation IDs, job metrics and AI usage. | Inspect success/failure traces; check no secrets/raw CV; quota, concurrent reservation and ambiguous billing fixtures. |
| NFR-09 | Deletion propagation, default privacy and controlled retention. | Cross-account and deletion tests including vectors, caches, objects and stale workers; backup policy review. |
| NFR-10 | Reproducible performance and relevance evaluation. | Compare identical eligible corpora/workloads; record hardware, concurrency, cache/provider mode and limitations. |

## 4. Proposed operating defaults (pending approval and refinement)

These are draft starting values, not measured capabilities or final security policy. TG-003/008 finalize lifecycle, retention and authorization, TG-006 defines wire formats, TG-007 defines parser/provider limits and TG-010 validates UX.

| Setting | Proposed default | Rationale |
|---|---|---|
| Resume file | PDF/DOCX, maximum 10 MiB, text-based only | Bound resource use; OCR out of MVP |
| Parser | 30-second wall-time limit, bounded decompressed size and text; exact limits TG-007 | Prevent unbounded document processing |
| Access token | 15 minutes; refresh/session strategy TG-008 | Limit exposure; do not finalize token storage prematurely |
| Job attempts | Maximum 3 total, transient failures only, backoff; timing TG-007 | Recover without infinite loops or uncontrolled spend |
| Search pagination | 20 default, 100 maximum; stable ordering | Bound requests and reproducibility |
| Public deployment | Optional verified free tier; synthetic fixture-only; upload safety and enforcement gate TG-008 | Avoid genuine candidate data exposure |
| AI | Disabled by default; USD 10 lifetime total incremental project cap; individually approved AI allocations only; local quotas conservative | Not a provider billing guarantee |
| Retention | Pending TG-008; no indefinite retention by default | Must coordinate primary data, derived data, backup and logs |
| MVP smoke fixture | Proposed 30 synthetic candidates, 20 fictional jobs, 10 independently labeled queries | Small reproducible end-to-end suite, not statistical evidence |

## 5. MVP integration and release verification

All MVP stories and critical security/failure scenarios must pass or have an approved scope change. Use deterministic mock AI in CI, separately approved synthetic provider experiments. Demonstrate registration, resume processing, discovery, explanation, application, manual recruiter workflow, admin, deletion and fallback. Verify no unauthorized result, no automatic hiring action, no duplicated logical result and no genuine candidate data in public demo. Verify local build, migrations and test logs. Small fixture smoke evaluation is required, not the full advanced benchmark.

Advanced targets inherited from PRD: 10,000 profiles/1,000 jobs; held-out hybrid Precision@10 >=0.80; report keyword baseline, Recall@10, MRR and nDCG@10; search p95 <=250 ms excluding uncached external embedding (report end-to-end separately); >=1,000 req/min; <=1% technical error rate in defined valid workload; >=60% duplicate embedding call reduction and >=50% selected API DB query reduction versus baselines; >=80% backend line coverage with scope; 100% defined duplicate/recovery cases with one logical result. None measured yet.

## 6. Open decisions and downstream gates

TG-003: lifecycle, permissions, moderation, conflict policy and use cases. TG-004–006: module boundaries, schema and REST contract. TG-007: extraction schema/evidence, model, embedding text, quotas and retry mechanics. TG-008: threat model, auth storage, retention/deletion and synthetic-only enforcement. TG-009: ADRs. TG-010: Figma UI flows, component states and accessibility. TG-034/042: unknown component handling and weight calibration. Optional FRs require change control. No implementation authorized until Phase 1 gate.

## 7. Budget amendment

BUDGET-POLICY.md defines the owner-approved ceiling and proposed allocations. No paid services are required for release; TG-053 accepts a reproducible local demo. Mock and real-provider evaluation results must be reported separately. No production provider key on a public demo. A budget-control failure blocks paid execution and never silently falls back to an unapproved paid provider.

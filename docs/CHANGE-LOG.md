# Change log

## TG-040 accepted on 2026-12-18

Delivered Search Quality Metrics & Stage 1 CV Screening Evaluator (`eval/metrics/`) on `feature/TG-040-search-quality-metrics` under standing authority, `CR-002` (`SEC-STD-001`, `USD 20.00` cap, mock default `USD 0.00`), and PO Option 2 temporary delegation: exact TREC/Järvelin–Kekäläinen `Precision@K`, `Recall@K`, `MRR`/`MRR@K`, graded `DCG@K`/`IDCG@K`/`nDCG@K`, Stage 1 8×8 `V7` confusion matrix + 15-category breakdown + `FR-26` spam FP tracking + Wilson score & O(1)-memory Lentz regularized incomplete beta exact Clopper–Pearson 95% CIs (`< 3.04e-18` error, `1.82 ms` at `n = 100,000`), hardened offline CLI with cryptographic `TG-039` manifest/split verification, and authorized `"math"` stdlib AST allowlist alignment across `TG-037..040/verify.py` while keeping `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`), `frontend/`, and `fixtures/synthetic/` 100% untouched. Isolated Round 2 adversarial review (`625c2fa3`) verified `5/5` Round 1 findings closed, `0` open findings, and **`8/8` `SEC-STD-001` PASS** on exact 10-file `raw_digest` `c64fefc0ba276675c18fab4baefd1e0f8e0e91c8cf4173d5032e8e384d346b2b`. Progress reaches **40/58** (**Phase 6 4/7**, **`M6.2` 1/4**), cumulative spend `USD 0.00 / USD 20.00`. See [TG-040 implementation report](coordination/tasks/TG-040/IMPLEMENTATION-REPORT.md) and [TG-040 review report](coordination/tasks/TG-040/REVIEW-REPORT.md).

## TG-039 accepted on 2026-12-18

Delivered Labeled Evaluation Dataset (`eval/dataset/`) on `feature/TG-039-labeled-evaluation-dataset` under standing authority, `CR-002` (`SEC-STD-001`, `USD 20.00` cap, mock default `USD 0.00`), and PO Option 2 temporary delegation: `48` curated natural-language queries (`24` `JOB_SEARCH` + `24` `PROFILE_SEARCH`, `16` `calibration` / `32` `held_out`), strictly retrieval-independent graded qrels (`0/1/2/3`, `small` `3,828` / `full` `27,379` qrels, byte-identical across runs), boolean `discoveryOptIn` privacy enforcement, cryptographic 5-file + `bundleSha256` + provenance corpus verification, and fail-closed `14`-check leakage & manifest parity auditor while keeping `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`), `frontend/`, and `fixtures/synthetic/` 100% untouched. Isolated Round 3 adversarial review (`dfe1393c`) verified `8/8` cumulative findings closed, `0` open findings, and **`8/8` `SEC-STD-001` PASS** on exact 7-file `raw_digest` `6b450cbf9e62aafafbe017d449b3d1c1b727a52730734e13d2d361708cf98bc4`. Progress reaches **39/58** (**Phase 6 3/7**, **Milestone `M6.1` 3/3 COMPLETE**), cumulative spend `USD 0.00 / USD 20.00`. See [TG-039 implementation report](coordination/tasks/TG-039/IMPLEMENTATION-REPORT.md) and [TG-039 review report](coordination/tasks/TG-039/REVIEW-REPORT.md).

## TG-025 accepted on 2026-12-02

Delivered Persistent Processing Jobs, Stage 1 Screening Worker (`ProcessingJobWorker`, `ProcessingJobScheduler`, `ProcessingJobProperties`, `Stage2ExtractionHook`), V2.0 Screening/Review/Recruiter-Summary HTTP APIs (`GET /resumes/{resumeId}/screening`, additive `screeningStatus` on `ResumeView`, `GET /admin/screening/summary`, `GET /admin/screening/review-queue`, `POST /admin/screening/{resumeId}/decision`, `GET /companies/{companyId}/jobs/{jobId}/screening-summary`) via acyclic `shared.ports` (`ScreeningAdminPort`, `ProfileScreeningSummaryPort`), and Figma `v0.2.0` `C3`/`R1-R2`/`A2` UI extensions (`AdminScreeningPanel.tsx`, `CandidateResumesPanel.tsx`, `RecruiterWorkspace.tsx`) on `feature/TG-025-persistent-processing-jobs` under standing authority, `CR-001`, and Option 2 temporary implementation delegation. Isolated adversarial review (`b4c6a847`) closed all 11 Round 1 findings (`3 HIGH`, `6 MEDIUM`, `2 LOW`, earning Round 2 `REVIEW_PASS`). Verified `78/78` Maven unit, `32/32` live PostgreSQL 18 IT (including live 2-thread concurrent Admin `FOR NO KEY UPDATE` race `{200, 409 REVISION_CONFLICT}` and `CONFIRM_NON_ELIGIBLE` summary shift), `60/60` Vitest + `tsc --noEmit` + `vite build`, `TG-025/verify.py`, `test_scheduler.py`, and Gitleaks `0` leaks. Progress is `25/58` (Phase 4 `3/7`, **Milestone `M4.1` COMPLETE**), lifetime spend `USD 0.00` / `USD 100.00`. See [TG-025 implementation report](coordination/tasks/TG-025/IMPLEMENTATION-REPORT.md) and [TG-025 review report](coordination/tasks/TG-025/REVIEW-REPORT.md).

## TG-024 accepted on 2026-12-02

Delivered Safe Bounded Java PDF/DOCX Document Parsing (`SafeDocumentParser`, Apache PDFBox `3.0.8` & Apache POI OOXML `5.5.1`, bounded `ThreadPoolExecutor` with worker-side permit release, 3-color DFS PDF active-content scanner, shared `OoxmlSecurityInspector` StAX & CD-vs-LFH ZIP-bomb gate across upload admission and parsing), exact `TG-007` Unicode NFC Normalization & Code-Point PII/Secret Redaction (`TextNormalizer`, `PiiRedactor`), deterministic local **Stage 1 CV Quality Gate** (`Stage1CvQualityGate`, Responsible AI safeguards for scanned/Vietnamese/bilingual/junior/short/divider-formatted CVs, prompt-injection/spam/stuffing/non-resume detection, closed-allowlist `reasonCodes`), and privacy-preserving **Owner-Scoped Exact & Near-Duplicate Detection** (`SimHash64`, `OwnerDuplicateDetector`, `Stage1ScreeningEvaluator`) on `feature/TG-024-document-parsing` under standing authority, `CR-001`, and Option 2 temporary implementation delegation. Isolated adversarial review (`f2fe3c28`) closed all 13 Round 1 findings and 1 Round 2 regression (`R2-MEDIUM-1`, earning Round 3 `REVIEW_PASS`). Verified `75/75` Maven unit, `29/29` live PostgreSQL 18 IT, `57/57` Vitest + typecheck, `TG-024/verify.py`, `verify_cr001.py`, and Gitleaks `0` leaks. Progress is `24/58` (Phase 4 `2/7`), lifetime spend `USD 0.00` / `USD 100.00`. See [TG-024 implementation report](coordination/tasks/TG-024/IMPLEMENTATION-REPORT.md) and [TG-024 review report](coordination/tasks/TG-024/REVIEW-REPORT.md).

## CR-001 Master Project Update V2.0 applied on 2026-12-02

Implemented Product Owner **Bùi Võ Duy Vũ's** **Master Project Update V2.0** (`CR-001`) on `feature/CR-001-master-update-v2` without resetting any of the `23/58` accepted tasks or mutating any frozen Phase 1 SHA-256 baseline or applied Flyway `V1`–`V6` migration:
- **Forward-only Flyway `V7__budget_v2_and_cv_screening.sql`:** Raised `project_budget.cap_usd` and `budget_envelope.authorized_ceiling` upper bounds from `USD 10.00` to `USD 100.00` (`ADR-013`) and added the orthogonal Stage 1 CV Quality Gate table `cv_screening_result` owned by `Resumes` (`ADR-014`, `ADR-016`) with composite ownership FKs, DB-enforced zero cross-owner duplicate link, `stage2_eligible -> VALID` invariant, and D1/D2 cleanup integration (`ResumeService`, `LocalRevocationJournal`).
- **USD 100.00 Runtime Budget Guard & Alerts:** Updated `AiBudgetProperties` (`MAX_LIFETIME_CAP_USD = 100.000000`, deterministic `BudgetAlertLevel` at `25%`, `50%`, `75%`, `90%`, `100%` hard stop), unit tests, live PostgreSQL 18 ITs, `application.yml`, `.env*` templates, `docker-compose.yml`, `.github/workflows/ci.yml`, and `Install-TalentGraphPrereqs.ps1` while preserving `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `OPENAI_API_KEY=`, and `USD 0.00` recorded spend.
- **Enterprise V2.0 Documentation Suite:** Published [`CR-001-MASTER-UPDATE-V2.0.md`](change-requests/CR-001-MASTER-UPDATE-V2.0.md), [`ADRS-V2.md`](architecture/ADRS-V2.md) (`ADR-013`–`ADR-016`), [`ARCHITECTURE-V2-DIAGRAMS.md`](architecture/ARCHITECTURE-V2-DIAGRAMS.md) (14 Mermaid diagrams & 2 matrices with explicit verification status labels), [`SRS-V2-ADDENDUM.md`](requirements/SRS-V2-ADDENDUM.md) (`FR-24`–`FR-33`, ISO/IEC 25010:2023 `NFR-01`–`NFR-14`, RTM), [`API-CONTRACT-V2-ADDENDUM.md`](api/API-CONTRACT-V2-ADDENDUM.md), [`UI-UX-SPEC-V2-ADDENDUM.md`](design/UI-UX-SPEC-V2-ADDENDUM.md), and synchronized product/governance trackers.

## TG-023 accepted on 2026-12-02

Delivered Private Local Object Storage (`LocalPrivateObjectStore`), Pinned Curator Synthetic Fixture Manifest (`SyntheticFixtureAdmissionVerifier`), Streaming Content & OOXML/ZIP-Bomb Validation, Lazy Multipart `Semaphore` Backpressure, Idempotent Request-Key Replay, HMAC-Chained Local Revocation Journal (`LocalRevocationJournal`), D1/D2 Deletion & Durable Cleanup Receipts (`CleanupService`, `CleanupProcessor`, `CleanupScheduler`, `StagingReaperScheduler`), and Candidate `C3`/`C7` UI on `feature/TG-023-resume-upload-storage` under standing authority and Option 2 temporary implementation delegation. Isolated adversarial review (`e7d90e8a`) closed all 15 Round 1 findings (`1 CRITICAL`, `4 HIGH`, `3 MEDIUM`, `7 LOW`, earning Round 2 `REVIEW_PASS`). Verified `44/44` Maven unit, `26/26` live PostgreSQL 18 IT, `57/57` Vitest + Vite build, `TG-023/verify.py`, and Gitleaks `0` leaks. Progress is `23/58` (Phase 4 `1/7`), lifetime spend `USD 0.00`. See [TG-023 implementation report](coordination/tasks/TG-023/IMPLEMENTATION-REPORT.md) and [TG-023 review report](coordination/tasks/TG-023/REVIEW-REPORT.md).

## TG-022 accepted on 2026-12-02

Delivered Candidate (`C1`) and Recruiter (`R1`/`R4`) Dashboards (`DashboardKpiGrid`), single-application detail inspection (`GET /me/applications/{applicationId}`, `GET /companies/{companyId}/applications/{applicationId}`), `P2` guest sign-in CTA, role-aware mobile bottom quick navigation, section jump links, and Live Phase 3 Intermediate Technical Demo #2 on `feature/TG-022-dashboards-demo-2` under standing authority and Option 2 temporary implementation delegation. Isolated adversarial review (`d7c0c725`) closed all 15 Round 1 findings and 2 Round 2 focus-accessibility findings (`REVIEW_PASS` Round 3). Verified `55/55` Vitest + Vite build (`.bg-surface`, `.bg-lavender`, `:focus-visible`, `0` dropped opacity utilities), `37/37` Maven unit, `22/22` live PostgreSQL 18 IT, Live Demo #2 (`tg022demo`, Desktop `1440×960` & Mobile `390×844`, clean teardown), `TG-022/verify.py`, and Gitleaks `0` leaks. Progress is `22/58` (**Phase 3 `5/5 COMPLETE`**), lifetime spend `USD 0.00`. See [TG-022 implementation report](coordination/tasks/TG-022/IMPLEMENTATION-REPORT.md), [TG-022 review report](coordination/tasks/TG-022/REVIEW-REPORT.md), and [Demo #2 evidence](coordination/tasks/TG-022/DEMO-2-EVIDENCE.md).

## TG-021 accepted on 2026-12-02

Delivered Recruiter Application Pipeline, Idempotent Manual Stage Transitions (with D1 pre/post-purge freeze, replay-before-revision precedence, and atomic redacted audit), Company Dashboard Counts, Manual Shortlist, Eligible Profile Projection, acyclic `shared.ports` SPIs, and `R4`/`R5` UI on `feature/TG-021-recruitment-pipeline` under standing authority and Option 2 temporary implementation delegation. Isolated adversarial review (`412154e7`) closed all 13 Round 1 findings (`REVIEW_PASS` Round 2). Verified `37/37` Maven unit, `22/22` live PostgreSQL 18 IT, `51/51` Vitest + Vite build, `TG-021/verify.py` (with automated acyclic module DAG verification), and Gitleaks `0` leaks. Progress is `21/58` (Phase 3 `4/5`), lifetime spend `USD 0.00`. See [TG-021 implementation report](coordination/tasks/TG-021/IMPLEMENTATION-REPORT.md) and [TG-021 review report](coordination/tasks/TG-021/REVIEW-REPORT.md).

## TG-020 accepted on 2026-12-02

Delivered Saved Jobs, `apply-v1` SHA-256 Idempotent Job Application Submission with closure serialization, Candidate Application History, Candidate Dashboard Counts, and P2/C1 UI on `feature/TG-020-job-applications` under standing authority and Option 2 temporary implementation delegation. Isolated adversarial review (`eb8b7bbe`) closed all 10 Round 1 findings and 2 Round 2 findings (`REVIEW_PASS` Round 3). Verified `36/36` Maven unit, `19/19` live PostgreSQL 18 IT (including 3 concurrency races and D1 purge/recreation cursor boundaries), `48/48` Vitest + Vite build, `TG-020/verify.py`, and Gitleaks `0` leaks. Progress is `20/58` (Phase 3 `3/5`, M3.1 COMPLETE), lifetime spend `USD 0.00`. See [TG-020 implementation report](coordination/tasks/TG-020/IMPLEMENTATION-REPORT.md) and [TG-020 review report](coordination/tasks/TG-020/REVIEW-REPORT.md).

## TG-019 accepted on 2026-12-01

Delivered Company Membership, Job Lifecycle, Synchronous Job Search Projection, Public Job Directory & Details, Admin Company/Job Moderation, and P1/P2/R1/R2/A1/A2 UI on `feature/TG-019-company-job-management` under standing authority and Option 2 temporary implementation delegation. Isolated adversarial review (`ed044e1e`) closed all 15 Round 1 findings (`REVIEW_PASS` Round 2). Verified `35/35` Maven unit, `16/16` live PostgreSQL 18 IT (including two-connection concurrency races), `43/43` Vitest + Vite build, `TG-019/verify.py`, and Gitleaks `0` leaks. Progress is `19/58` (Phase 3 `2/5`), lifetime spend `USD 0.00`. See [TG-019 implementation report](coordination/tasks/TG-019/IMPLEMENTATION-REPORT.md) and [TG-019 review report](coordination/tasks/TG-019/REVIEW-REPORT.md).

## TG-018 accepted on 2026-12-01

Delivered Candidate Profiles, D2 Fact Provenance, Synthetic Discovery Privacy, HMAC Keyset Cursors, Minimal Admin Account Controls, Redacted Audit Trail, and C2/A1/A3/Recruiter UI on `feature/TG-018-profiles-admin-controls` under standing authority and Option 2 temporary implementation delegation. Isolated adversarial review (`1f3cf828`) closed all 14 Round 1 findings (`REVIEW_PASS` Round 2). Verified `35/35` Maven unit, `14/14` live PostgreSQL 18 IT, `39/39` Vitest + Vite build, `TG-018/verify.py`, and Gitleaks `0` leaks. Progress is `18/58` (Phase 3 `1/5`), lifetime spend `USD 0.00`. See [TG-018 implementation report](coordination/tasks/TG-018/IMPLEMENTATION-REPORT.md) and [TG-018 review report](coordination/tasks/TG-018/REVIEW-REPORT.md).

## TG-006 revised after Round 1 on 2026-11-30

Submitted v0.2.0 with seven finding dispositions. Static verification covers 65 routes and 13 JSON examples. Progress remains 5/58. See the [submission report](coordination/tasks/TG-006/IMPLEMENTATION-REPORT.md).

## TG-006 API contract submitted on 2026-11-30

Owner approved brief v1.0.0 and A1/A2. Codex submitted v0.1.0 for independent review with 65 HTTP endpoints and 12 validated JSON examples. Accepted task count remains 5/58.

## TG-005 accepted on 2026-11-29

The Product Owner accepted v0.2.0 after round 2. The accepted artifact matches the reviewed SHA-256. Progress is 5/58. Antigravity owns the next brief for TG-006. Incremental cost USD 0.

## TG-005 independent review passed

Verified the round 2 verdict, artifact digest and all eight closed findings. Workflow moved to AWAITING_OWNER_ACCEPTANCE. Progress remains 4/58.

## TG-005 v0.2.0 independent review handoff

Applied owner-confirmed D1 and D2 and responded to the eight independent findings. The design now has 21 entities and 26 FK edges. Static and reference-model checks, exact PowerShell reproduction and SHA-256 are in the [implementation report](coordination/tasks/TG-005/IMPLEMENTATION-REPORT.md). Round 2 is pending.

## TG-005 round 1 intake

Verified the reviewed design digest and recorded owner approval of brief v1.0.0 and revision to v0.2.0. Independent verdict CHANGES_REQUESTED. D1 and D2 are pending. The submitted design remains at v0.1.0.

## 2026-11-29 — Shared workspace handoff

Established the two-agent agreement, ownership protocol, workflow status and TG-005 implementation report. The earlier owner-approved database design submission remains v0.1.0 in review. The handoff awaits Antigravity's versioned brief. The roadmap and acceptance count remain 4/58.

## TG-005 database design review

2026-11-29. Submitted v0.1.0 for owner acceptance. Static Python checks matched 21 dictionary entities to three ERD views and all 25 labeled relationship edges to foreign-key columns and parent entities. Identifying edges matched child primary keys. Coverage matched all 20 MVP FRs and their seven primary owners against TG-004. Local links resolved. A small reference model enumerated 16 serial event orders for application admission/closure, competing stage writes, deletion/expiry versus publication and budget reservations with repeated settlement. These checks examine logical outcomes. PostgreSQL contention, isolation, migration behavior and index performance remain unmeasured. Project progress remains 4/58.

## TG-004 acceptance and TG-005 planning

On 2026-11-29 the Product Owner accepted TG-004 v0.1.0 and all three architecture decisions. Updated the acceptance history and project summaries. TG-005 remains PLANNED with its database design brief submitted for approval. Progress is 4/58. Incremental cost USD 0.

## 2026-11-29 — TG-004 architecture submission

Submitted the [system architecture](architecture/SYSTEM-ARCHITECTURE.md) after owner approval of the brief. Coverage includes the 20 MVP requirements, module write ownership, two embedded text diagrams and four concurrency, privacy and failure walkthroughs. TG-004 is IN_REVIEW and acceptance remains at 3/58. The owner separately added hands-on Figma and local website demo checkpoints to the working agreement and roadmap. The policy added no task IDs or task transitions.

## 2026-11-29 ? TG-003 acceptance and TG-004 planning

Recorded owner acceptance of TG-003 v0.1.1 and aligned five document headers, the roadmap, context and board. Milestone M1.1 is complete at 3/3. Project progress is 3/58. The TG-004 architecture brief awaits approval on the task board. Incremental cost USD 0.

The static Markdown check matched FR-01 through FR-20 to the PRD, SRS and TG-003 traceability table, counted seven primary owners, verified all local architecture links, two text diagrams (maximum line width 82 columns), four walkthrough headings, demo checkpoints and all 58 board/roadmap IDs. The walkthrough outcomes were reviewed against the accepted use cases and state tables. No runtime tests or deployment were performed.

## TG-003 review evidence

2026-11-29. The owner approved the review plan for v0.1.0. The corrected specification is v0.1.1, IN_REVIEW. Business rule and use case identifiers are stable.

| Input or competing events | Required result in the reviewed specification |
|---|---|
| Two identical applications, then a lost response and listing closure | One application and initial history entry. A currently authorized replay returns it after closure. A different candidate cannot submit a new application after closure. |
| Two recruiters send different decisions against one revision | One stage change commits with its history. The losing command reports a conflict. An identical authorized replay adds no event. |
| Admin clears revision A, recruiter edits to revision B | Approval metadata leaves the reviewed content revision intact. Editing invalidates clearance. Publishing B requires fresh clearance. |
| A worker finishes after expiry but before reassignment | The expired worker cannot publish. Recovery may requeue within the attempt limit. Deletion before completion fences publication. Completion before deletion is followed by revocation. |
| Opt-out with an existing shortlist and application | Profile discovery, direct lookup and cached shortlist evidence cease. The authorized company's application view retains only application reference, job, stage and stage history. Membership loss denies that view. |
| Same upload identity with different content | The owner receives a conflict. The first job and its source survive unchanged. |
| Two USD 0.70 attempts compete for USD 1 of headroom | At most one reservation succeeds. After a timeout its USD 0.70 remains held, leaving USD 0.30. Settlement at USD 0.50 replaces the hold and leaves USD 0.50. Duplicate settlement leaves that balance unchanged. The tighter envelope or lifetime balance governs every admission. |

**Verification method.** Read the PRD, SRS, stories and scenarios against all 15 contracts, the three state tables and the permission matrix. A local Python check reads Markdown tables and checks the baseline IDs, FR/story/scenario mappings, required rule/use-case fields, matching rule/use-case guards, document links, unique and reachable transition edges, terminal states, roadmap inventory and historical file hashes. The cases above were walked against the specifications. Runtime tests for transaction isolation, authorization and provider billing belong to implementation. TG-006/007/008 retain wire contracts, retry timings, session controls and retention decisions.

## 2026-11-29 — Phase 1 project management

Established the working agreement, context, full roadmap board, decision history, budget tracker, knowledge base and Vietnamese interview handbook. Reconciled the repeated approval in the master instructions with the existing acceptance record. The current count remains 2/58. The five TG-003 v0.1.0 artifacts remain in review. The board contains the proposed review plan. This documentation checkpoint incurred USD 0.

## 2026-11-30 — Standing authorization and TG-007 submission

Closed TG-006 v0.2.0 as ACCEPTED on Round 2 evidence (6/58 distinct tasks). Recorded Autonomous Development — Demo Approval Only. Submitted TG-007 v0.1.0 with reproducible schema, offset, vector, ranking and reservation checks. Independent review pending.

## TG-007 v0.2.0 submitted for Round 2

Codex addressed the five Round 1 findings, verified both schema boundaries and ran the reference checks. The [implementation report](coordination/tasks/TG-007/IMPLEMENTATION-REPORT.md) records the reference checks for SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`. USD 0.

## 2026-11-30 — TG-007 accepted

Antigravity passed v0.2.0 in Round 2. Codex verified SHA-256 89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b and recorded delegated acceptance, 7/58 overall and 7/10 in Phase 1.

## 2026-11-30 — TG-008 submitted

Codex submitted the [security design](security/SECURITY-PRIVACY-DESIGN.md) and [implementation report](coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md) under standing authorization. Delivery is IN_REVIEW, 7/58 accepted.

## 2026-11-30 — TG-008 Round 2 submission

Codex revised synthetic admission, journal replay, refresh controls, database privileges and purge ordering, and overload handling in v0.2.0. Antigravity owns Round 2 verification. Progress remains 7/58.

## 2026-11-30 — TG-008 delegated acceptance

Codex verified Round 2 REVIEW_PASS for v0.2.0 at SHA-256 ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607. All five findings closed. Accepted 8/58, Phase 1 8/10.

## 2026-11-30 — Final acceptance only

Recorded the new authorization and approved Premium Redesign. Closed TG-008 after verifying the Round 2 digest. Submitted TG-009 for independent review. Count 8/58. No runtime benchmarks claimed.

## 2026-11-30 — TG-009 delegated acceptance

Round 1 REVIEW_PASS and matching ADR digest closed TG-009 v0.1.0 at 9/58. TG9-L-001 corrected the security heading and host-tool note.

## 2026-11-30 — TG-010 specification v0.1.0

Codex mapped 26 approved screens to the HTTP contract, documented semantic tokens, domain constraints and accessibility gates, and submitted the specification for independent review under brief v1.4.0. Accepted count remains 9/58.

## 2026-11-30 — Phase 1 complete

TG-010 v0.1.0 received delegated acceptance on the independently reviewed digest. Phase 1 closed at 10/10 and the project reached 10/58. TG10-L-001 carries the explicit keyword fallback contract into TG-032/TG-033.

## 2026-11-30 — TG-011 implementation checkpoint

Prepared six repository foundation files and the reproducible offline verifier. Read-only Git metadata blocks the initial commit and independent review handoff.

## TG-011 local foundation verified

Verified local main commit 8938af642510782c97ad156827e6d4288ac38e00 and submitted the documentation handoff under brief v1.1.0. Antigravity owns the second commit and independent verification.

## 2026-11-30 — TG-011 delegated acceptance

Antigravity issued REVIEW_PASS for both local main commits. Codex recorded technical acceptance. Overall progress reached 11/58, Phase 2 1/7.

## 2026-11-30 — TG-012 v0.1.0 in review

Added the Java 21 modular monolith foundation, health and readiness endpoints, error contract and mock AI configuration. Corrected the foreign-origin preflight response, scheduler process detection, reset parsing and retry ceiling after the preliminary audit.

## 2026-11-30 — TG-012 v0.1.0 technical acceptance

Antigravity passed Round 1 and committed the verified backend. Codex recorded delegated acceptance at 12/58, Phase 2 2/7.

## 2026-11-30 — TG-013 v0.1.0 in review

Codex submitted the React foundation, 35 semantic tokens, accessible UI primitives, role routes, typed same-origin client and live health widget. Independent build, tests and browser QA are pending.

## 2026-11-30 — TG-013 v0.2.0 in review

Corrected TG13-F-001 by reading the source CSS directly in the token and AppShell tests. Strict type checking and the Python verifier passed. Antigravity owns Round 2 verification. Accepted count is 12/58. Incremental cost is USD 0.

TG-013 v0.2.0 received delegated technical acceptance. Progress is 13/58, Phase 2 3/7.

## 2026-12-01 — TG-014 v0.1.0 in review

Submitted six Flyway migrations, role-separated PostgreSQL configuration, a readiness probe and tagged integration tests. Antigravity owns runtime verification under the local PostgreSQL 18 decision.

## 2026-12-01 — TG-014 v0.2.0 in review

Corrected the Surefire tag exclusion and TG-006 optional profile fields. Updated the live suite for PostgreSQL 16+ and added checks for nullable fields and D2 extraction provenance. Antigravity owns the offline Maven rerun and live database review. Accepted 13/58. Incremental cost USD 0.

## 2026-12-01 — TG-014 v0.2.0 accepted

Codex recorded delegated technical acceptance after Antigravity’s [Round 3 review](coordination/tasks/TG-014/REVIEW-REPORT.md). All 21 offline tests and all four live integration tests on each of two passes succeeded. Accepted 14/58, Phase 2 4/7. Recorded lifetime spend is USD 0.00.

## 2026-12-01 — TG-015 v0.1.0 in review

Added a loopback Compose stack, private PostgreSQL bootstrap, two multi-stage images, same-origin Nginx routing, private configuration template and static verification. [Implementation report](coordination/tasks/TG-015/IMPLEMENTATION-REPORT.md).

## 2026-12-01 — TG-015 v0.2.0 in review

Codex addressed both Round 1 findings. Nginx suppresses duplicate upstream security headers on API responses. The frontend listener, loopback mapping and healthcheck use container port 8080 without a kernel override. The verifier checks both corrections and the five versioned events. Antigravity owns Round 2 verification.

## 2026-12-01 — TG-015 v0.3.0 in review

Codex addressed TG15-F-003 after the Round 3 live frontend failure. The image rewrites the Nginx PID directive, removes the user directive and checks the writable PID path during the build. The static verifier checks the build guard and seven versioned events. Round 4 live verification is pending.

## 2026-12-01 — TG-015 v0.3.0 ACCEPTED

Antigravity issued Round 4 REVIEW_PASS after all nine live Docker Compose gates passed, with zero open findings. Codex recorded delegated technical acceptance under standing Product Owner roadmap authorization. Accepted 15/58, Phase 2 5/7. Recorded lifetime spend is USD 0.00. The active milestone is M2.2 Security & CI. The next task is TG-016 Authentication & RBAC. [Review report](coordination/tasks/TG-015/REVIEW-REPORT.md).

## 2026-12-01 — TG-016 v0.1.0

Codex submitted five identity endpoints, session revocation and rotation, the role catalogue, an offline administrator guard, P3 and the backend and frontend test suites. Review evidence is in the [TG-016 implementation report](coordination/tasks/TG-016/IMPLEMENTATION-REPORT.md).

## 2026-12-01 — TG-016 v0.2.0

After Round 1 CHANGES_REQUESTED, Codex pinned Bouncy Castle 1.87, synchronized fallback session snapshots under the Web Lock, added two multi-client refresh regressions, and tightened the locked account restoration rule with PostgreSQL coverage. Frontend tests passed 35/35. The [implementation report](coordination/tasks/TG-016/IMPLEMENTATION-REPORT.md) is ready for independent Round 2 review. Accepted 15/58.

## 2026-12-01 — TG-016 v0.2.0 delegated technical acceptance

Antigravity issued Round 2 REVIEW_PASS with all four findings closed at commit `13ef6b7800e2d78bee1d40f1420f978ba50c2d57` on `feature/TG-016-auth-rbac`. Codex recorded delegated technical acceptance under standing Product Owner roadmap authorization. Accepted 16/58, Phase 2 6/7. Recorded lifetime spend USD 0.00.

## 2026-12-01 — TG-017 v0.1.0 in review

Codex submitted `.github/workflows/ci.yml`, `.gitleaks.toml`, PostgreSQL 16+ alignment in `AuthAndRbacIT`, `TelemetryRedactionTest`, and `DEMO-1-EVIDENCE.md`.

## 2026-12-01 — TG-017 v0.2.0 in review

Under Product Owner Option 2 temporary implementation delegation during Codex weekly quota cooldown, closed Round 1 findings `TG17-F-001` (scoped `.gitleaks.toml` path allowlist for historical Phase 1 implementation reports' exact SHA-256 hashes) and `TG17-F-002` (existence-safe NFR-08 log scan in `.github/workflows/ci.yml`) and recorded verified Live Demo #1 evidence in `docs/coordination/tasks/TG-017/DEMO-1-EVIDENCE.md`.

## 2026-12-01 — TG-017 v0.2.0 ACCEPTED (Phase 2 COMPLETE — 17/58)

Antigravity issued Round 2 `REVIEW_PASS` at commit `5e887a0da9dc0a874f98e4c4b6e8d87c81a8e01e` and recorded delegated technical acceptance (`17/58`, Phase 2 `7/7 COMPLETE`, `USD 0.00`). Phase 3 (`M3.1 Core Domain` / `TG-018`) is now active.

Added four CI jobs, the scoped Gitleaks policy and a MockMvc log redaction check. Aligned auth integration tests with PostgreSQL 16+. Antigravity owns Demo #1 execution. [Implementation report](coordination/tasks/TG-017/IMPLEMENTATION-REPORT.md).

## 2026-12-10 — CR-002 v0.2.0 ACCEPTED (V2.1.0)

Applied SEC-STD-001, synchronized V2.1.0 architecture and configuration, and added forward-only Flyway V8 for the USD 20.00 lifetime ceiling. CI runs the latest task verifier and the CR-002 verifier. Antigravity issued Round 2 REVIEW_PASS, with all five findings closed and all eight SEC-STD-001 dimensions passed. Codex recorded delegated technical acceptance at 27/58 with USD 0.00 cumulative spend. [Implementation report](change-requests/CR-002-IMPLEMENTATION-REPORT.md) · [Independent review](change-requests/CR-002-REVIEW-REPORT.md)

## 2026-12-10 — TG-028 v0.2.0 ACCEPTED (28/58)

Added immutable demo-1 and mvp-1 skill taxonomies, strict versioned lookup and canonical skill labels with verbatim evidence. C4 distinguishes ambiguous and unmapped terms. Live PostgreSQL tests verified preservation of existing demo-1 records. Antigravity issued Round 2 REVIEW_PASS with five findings closed and all eight SEC-STD-001 checks passed. Codex recorded delegated technical acceptance at 28/58, Phase 4 6/7 and M4.2 3/4, with USD 0.00 cumulative spend. [Implementation report](coordination/tasks/TG-028/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-028/REVIEW-REPORT.md)

## 2026-12-11 — TG-029 v0.2.0 ACCEPTED (29/58, Phase 4 COMPLETE)

Delivered the atomic USD 20.00 AI usage ledger, read-only Admin telemetry APIs and A4 budget monitor. The ledger preserves holds for uncertain charges and freezes paid dispatch after billed settlement failures. Antigravity issued Round 2 `REVIEW_PASS` on the 30-file SHA-256 fingerprint `aacabe4a6ee24c161bf44998f762f5e83c2189f82c3b942da8254f50e8c9348d`, with 5/5 findings closed and 8/8 SEC-STD-001 checks passed. The independent run passed 315/315 Maven unit tests, 65/65 live PostgreSQL 18 integration tests and 69/69 Vitest tests. Live Phase 4 Demo #3 verified synthetic CV screening, canonical evidence acceptance and Admin A2/A4 on desktop and mobile, followed by clean Compose teardown. [Implementation report](coordination/tasks/TG-029/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-029/REVIEW-REPORT.md) · [Demo evidence](coordination/tasks/TG-029/DEMO-3-EVIDENCE.md)

Codex recorded delegated technical acceptance under standing Product Owner roadmap authority. Accepted progress is 29/58, Phase 4 is 7/7 COMPLETE and M4.2 is 4/4 COMPLETE. Incremental and cumulative spend are USD 0.00. Phase 5 opens with TG-030 Keyword Search Baseline.

## 2026-12-15 — TG-030 v0.2.0 ACCEPTED (30/58)

Delivered authenticated keyword search, synchronous eligible job and profile projections, deterministic full-text ranking and signed keyset pagination. Public job browse uses the stored full-text vector and sanitized location. Antigravity issued Round 2 `REVIEW_PASS` on the 34-file SHA-256 fingerprint `6ef68a4f8be0ce8e85f6dd93882981f63c5bff367e70842052a5b6bdca7d934b`. All five findings closed, all eight SEC-STD-001 dimensions passed and V1–V8 remained byte-identical. [Implementation report](coordination/tasks/TG-030/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-030/REVIEW-REPORT.md)

Codex recorded delegated technical acceptance at 30/58, Phase 5 1/7 and M5.1 1/4. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. TG-031 Embedding Generation is next.

## 2026-12-17 — TG-031 v0.2.0 ACCEPTED (31/58)

Delivered versioned embedding generation, strict `float32`/`double` vector codec validation (`EmbeddingVectorCodec`), three-phase asynchronous `pgvector` materialization (`EmbeddingMaterializationService`, `EmbeddingMaterializationRepository`, `EmbeddingMaterializationScheduler`, `EmbeddingProperties`) with canonical `TG-005` post-lock fences (`account -> profile -> search_document` and `company -> job -> search_document`), prune-before-insert PK conflict safety, random opaque `<uuid>:1` attempt keys, deadlock-free `purgeIncompatibleEmbeddings()`, and fail-closed paid auto-retry halt across uncertain and settled-invalid responses. Antigravity issued Round 2 `REVIEW_PASS` on the 21-file SHA-256 `raw_digest` fingerprint `4ac61f6663ca0c1c4b390f78f8d891030755b41ac71c259a7c9ef97e99cbeb3a` (`3/3` Round 1 findings closed, `8/8` SEC-STD-001 dimensions PASS, `423/423` Maven unit, `89/89` PostgreSQL 18/`pgvector` IT, `69/69` Vitest, `V1`–`V8` / `RoutePolicy.java` / `frontend/` untouched). [Implementation report](coordination/tasks/TG-031/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-031/REVIEW-REPORT.md)

Delegated technical acceptance recorded at 31/58, Phase 5 2/7 and M5.1 2/4 (recovered cleanly after a Codex client stream disconnect interrupted commit execution). Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. TG-032 Semantic Search is next.

## 2026-12-17 — TG-032 v0.2.0 ACCEPTED (32/58)

Delivered exact `pgvector` cosine semantic search (`JdbcSemanticSearchRepository`, `JdbcSearchCorpus`, `SemanticQueryEmbedding`, `SearchCursor`, `LiveSessionReader`, `KeywordSearchService`, `KeywordSearchResponse`) and `KeysetCursor` `allMatch` profile hardening on `feature/TG-032-semantic-search`. Semantic search enforces preflight authorization/filter/cursor checks with `0` provider dispatches on denied/invalid requests, transaction-free contact-redacted query embedding with random `<uuid>:1` keys and strict `EmbeddingVectorCodec` validation, fresh `REPEATABLE_READ` live session/scope/model rechecks after I/O, mixed-dimension `MATERIALIZED` CTE + `CASE` guards, finite self-cosine `(e.vec <=> e.vec)` float32-norm validation, lightweight fallback-recovery probing (`probeJobs`/`probeProfiles`), transparent `KEYWORD_FALLBACK`, and redacted `503 SEARCH_UNAVAILABLE` dual-outage responses while keeping public job browse (`GET /api/v1/jobs`) strictly keyword-only. Isolated Round 2 `SEC-STD-001` audit (`1351a547`) issued `REVIEW_PASS` on the exact 17-file SHA-256 `raw_digest` `bd874c2f97b35414eee94b660ecf1fca3903ad21b781495f27ac49eaa5e07904` (`4/4` Round 1 findings closed, `8/8` `SEC-STD-001` PASS, `452/452` Maven unit, `102/102` live PostgreSQL 18/`pgvector` IT, `69/69` Vitest, `0` CI warnings, `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `V1`–`V8`/`RoutePolicy.java`/`frontend/` untouched). [Implementation report](coordination/tasks/TG-032/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-032/REVIEW-REPORT.md)

Delegated technical acceptance recorded at 32/58, Phase 5 3/7 and M5.1 3/4 under standing roadmap authority and PO Option 2 temporary delegation after Codex reached its weekly usage limit following v0.1.0 implementation. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. TG-033 Hybrid Search & RRF is next.

## 2026-12-17 — TG-033 v0.1.0 ACCEPTED (33/58, M5.1 COMPLETE)

Delivered deterministic Hybrid Search & Reciprocal Rank Fusion (`ReciprocalRankFusion`, `SearchProperties`, `SearchCursor` `hybrid-rrf-1`, `KeywordSearchResponse.hybrid`, pool-ID & page-hydration queries in `JdbcKeywordSearchRepository`/`JdbcSemanticSearchRepository`, and `KeywordSearchService` hybrid orchestration) on `feature/TG-033-hybrid-search-rrf`. Activates live default `HYBRID` retrieval (`1/(60+rank)` exact `gcd`-reduced rational arithmetic with `BigInteger` overflow safety, configurable `K_pool = 100` validated in `[1, 1000]`, deduplication keeping first occurrence and renumbering from `1`, unsigned canonical UUID tie-breaking matching PostgreSQL `ORDER BY id ASC`, HMAC-signed `num/den|uuid` cursors bound to `filtersHash`/`model`/`poolSize`, single-`REPEATABLE_READ` snapshot fusion with page-only hydration, clean semantic rollback to `200 KEYWORD_FALLBACK`, and fail-closed `503 SEARCH_UNAVAILABLE` on keyword/hydration outage). Isolated Round 1 `SEC-STD-001` audit (`6a249f49`) issued `REVIEW_PASS` on the exact 17-file SHA-256 `raw_digest` `f9ce99b10acf5d99f942cbdc7563ac7d5009409af18eb7b6dc8d99f7812acedf` (`0` open findings, `8/8` `SEC-STD-001` PASS, `488/488` Maven unit, `110/110` live PostgreSQL 18/`pgvector` IT, `69/69` Vitest, `0` CI warnings, `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `V1`–`V8`/`RoutePolicy.java`/`frontend/` untouched). [Implementation report](coordination/tasks/TG-033/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-033/REVIEW-REPORT.md)

Delegated technical acceptance recorded at 33/58, Phase 5 4/7 and **M5.1 4/4 COMPLETE** under standing roadmap authority and PO Option 2 temporary delegation. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. Phase 5 `M5.2 Matching` opens with TG-034 Matching Engine.

## 2026-12-17 — TG-034 v0.2.0 ACCEPTED (34/58)

Delivered the evidence-backed Matching Engine and Candidate Job Recommendations (`MatchingEngine`, `MatchingModels`, `JdbcMatchingRepository`, `JobRecommendationService`, `RecommendationCursor`, `DiscoveryController`, `SearchProperties`, `IdentitySecurity`) on `feature/TG-034-matching-engine`. Implements `GET /api/v1/recommendations/jobs` under existing `RoutePolicy.java` `Guard.Self` with `match-v1` hypothesis weights `45/30/20/5` (`skill`/`semantic`/`experience`/`other`) renormalized strictly over `AVAILABLE` components (zero unknown-to-zero substitution), exact `(canonicalSkillId, taxonomyVersion)` matching with deduplication, single-`REPEATABLE_READ` `pgvector` cosine retrieval guarded by `MATERIALIZED` CTEs + `vector_dims` + finite self-cosine `(vec <=> vec)` checks (`0` external AI calls), filter & service fail-closed `503 SEARCH_UNAVAILABLE` (`Retry-After: 5`, single `Cache-Control: no-store`), deterministic ordering `(AVAILABLE DESC, score DESC, availableWeight DESC, unsigned jobId ASC)`, and HMAC-signed cursors bound to candidate/profile/model/dimensions/pool scope. Isolated Round 2 `SEC-STD-001` audit (`cf32865f`) issued `REVIEW_PASS` on the exact 18-file SHA-256 `raw_digest` `9880f50af31679ef070d96b62b94c4515890273bbd7647a796909c3e03a2c6a6` (`3/3` Round 1 findings closed, `0` open findings, `8/8` `SEC-STD-001` PASS, `504/504` Maven unit, `113/113` live PostgreSQL 18/`pgvector` IT, `69/69` Vitest, `0` CI warnings, `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `V1`–`V8`/`RoutePolicy.java`/`frontend/` untouched). [Implementation report](coordination/tasks/TG-034/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-034/REVIEW-REPORT.md)

Delegated technical acceptance recorded at 34/58, Phase 5 5/7 and M5.2 1/3 under standing roadmap authority and PO Option 2 temporary delegation. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. TG-035 Explainable Score is next.

## 2026-12-17 — TG-035 v0.1.0 ACCEPTED (35/58)

Delivered the candidate-facing Explainable Score & Skill Gap Analysis endpoint `GET /api/v1/recommendations/jobs/{jobId}/explanation` (`MatchingModels.Explanation`, `JdbcMatchingRepository.findEligibleJobCandidateById`, `JobRecommendationService.explainJob`, `DiscoveryController.explainJob`) on `feature/TG-035-explainable-score` under existing `RoutePolicy.java:43` `Guard.Self`. Reuses `MatchingEngine.evaluate` (`scoringVersion = "match-v1"`, `45/30/20/5` hypothesis weights) inside one read-only `REPEATABLE_READ` snapshot with `LEFT JOIN search_document` (`'v2'`) and `MATERIALIZED` CTE + `vector_dims` + finite self-cosine `pgvector` guards (`0` external AI calls), enforcing exact mathematical parity with `GET /recommendations/jobs`, distinct `SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN` skill gaps with taxonomy separation (`demo-1` vs `mvp-1`) and grounded non-fabricated `learningDirection`, strict canonical 36-char UUID & zero-query-param validation without reflection, uniform `404 NOT_FOUND` across hidden/suppressed/closed/disabled-company jobs, and contract-aligned `503 TEMPORARILY_UNAVAILABLE` (`Retry-After: 5`). Isolated Round 1 `SEC-STD-001` audit (`11c94f07`) issued `REVIEW_PASS` on the exact 8-file SHA-256 `raw_digest` `34e0f9d426705f38b6c7fd0b0bd35b778d79c31be95a6ef00f85b83b02ad68d3` (`0` open findings, `8/8` `SEC-STD-001` PASS, `506/506` Maven unit, `116/116` live PostgreSQL 18/`pgvector` IT, `69/69` Vitest, `0` CI warnings, `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `V1`–`V8`/`RoutePolicy.java`/`IdentitySecurity.java`/`application.yml`/`frontend/` untouched). [Implementation report](coordination/tasks/TG-035/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-035/REVIEW-REPORT.md)

Delegated technical acceptance recorded at 35/58, Phase 5 6/7 and M5.2 2/3 under standing roadmap authority and PO Option 2 temporary delegation. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. TG-036 Job Recommendation & Skill Gap UI (`C5`/`C6`/`R3`) + Live MVP Demo #4 is next (MVP Gate).

## 2026-12-17 — TG-036 v0.2.1 ACCEPTED (36/58, Phase 5 COMPLETE — MVP Gate PASSED)

Delivered Figma `v0.2.0` Discovery & Matching UI (`CandidateRecommendationsPanel` `C6`, `CandidateJobSearchPanel` `C5`, `RecruiterProfileSearchPanel` `R3`, typed `SearchResponse`/`RecommendationView`/`MatchExplanationView` contracts, WCAG AA `StatusBadge` modes, workspace wiring in `CandidateProfileWorkspace`/`RecruiterWorkspace`/`RecruiterShortlistPanel`, `DiscoveryUi.test.tsx`, and `TG-036/verify.py`) plus host-verified **Live MVP Intermediate Technical Demo #4** on `feature/TG-036-job-recommendation-ui-demo-4` with `backend/` (`V1`–`V8`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`) untouched. Isolated Round 3 `SEC-STD-001` audit (`abc5bec2`) issued **`REVIEW_PASS`** on exact 16-file SHA-256 `raw_digest` `8ac339eade7a31542510231b4a2096ace5dcb433fbc2c190f32f8c5d4f6d56de` (`9/9` cumulative findings closed, `0` open findings, **`8/8` `SEC-STD-001` PASS**, `75/75` Vitest across `16/16` files, `506/506` Maven unit, `116/116` PG 18/`pgvector` IT baseline, `0` CI warnings, `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `.text-lavender` & `.inspector-dark` verified emitted in compiled CSS). Live MVP Demo #4 (`tg036demo`, `BROWSER_HOST_FACTS` origin `http://localhost:5173`, Desktop `1440×960` & Mobile `390×844`) verified end-to-end 4/4 `C6` components including live `1536`-dim `pgvector` `Semantic similarity`, all 3 skill gap states (`SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN`), `C5` `HYBRID`/`KEYWORD_ONLY`/Save/`Inspect fit`, `R3` `HYBRID`/`KEYWORD_ONLY`/`Inspect live`/`Add to shortlist` -> `R5`, `0` console/page/`>= 500` errors, `0px` horizontal overflow, `cost_entry = 0` (`USD 0.00`), and clean teardown (`0` leftovers). [Implementation report](coordination/tasks/TG-036/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-036/REVIEW-REPORT.md) · [Demo #4 evidence](coordination/tasks/TG-036/DEMO-4-EVIDENCE.md)

Delegated technical acceptance recorded at **36/58**, **Phase 5 7/7 COMPLETE**, and **M5.2 3/3 COMPLETE (MVP Gate PASSED)** under standing roadmap authority and PO Option 2 temporary delegation. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. Phase 6 (`TG-037` Synthetic Data Generator) opens next.

## 2026-12-17 — TG-037 v0.2.1 ACCEPTED (37/58, Phase 6 `M6.1` 1/3)

Delivered the offline, pure-stdlib Reproducible Synthetic Data Generator (`eval/synthetic/{taxonomy,hygiene,generator,cli}.py`, `eval/synthetic/tests/test_generator.py`, `TG-037/verify.py`, and gitignored `/eval/out/`) on `feature/TG-037-synthetic-data-generator` with `backend/` (`V1`–`V8`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), `frontend/`, and `fixtures/synthetic/` 100% untouched. Produces deterministic `10,000` profiles (`V2` + `mvp-1`), `1,000` jobs (`V3` + `mvp-1`), `100` companies, isolated `eval_sidecar.jsonl` (`calibration`/`held_out` + 4 orthogonal style cohorts), and `300` labeled `FR-33` CV screening samples across all 15 categories strictly aligned with `V7` `screening_status` enums, `Stage1CvQualityGate.java` (`0` mismatches), and `SimHash64.java <= 6` via `ExitStack`-managed atomic staging (`os.replace()`), symlink/Windows-junction rejection, repo containment to `eval/out/`, bounded 4 MiB immutable taxonomy loading, and `PiiRedactor`-aligned synthetic hygiene. Isolated Round 3 `SEC-STD-001` audit (`c25b2559`) issued **`REVIEW_PASS`** on exact 10-file SHA-256 `raw_digest` `55ac7aaf96f83bf92bc09e9241e6e46d4dfec07109c931c8506756c73e75f0a1` (`8/8` cumulative findings closed, `0` open findings, **`8/8` `SEC-STD-001` PASS**, `6/6` tests, full-scale `10k/1k/300` double-run `bundleSha256 = 8c0188d8...` in `4.77s`/`4.15s`, `0` Gitleaks leaks, `0` Trivy HIGH/CRITICAL, `506/506` Maven unit & `75/75` Vitest baselines intact). [Implementation report](coordination/tasks/TG-037/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-037/REVIEW-REPORT.md)

Delegated technical acceptance recorded at **37/58**, **Phase 6 1/7**, and **M6.1 1/3** under standing roadmap authority and PO Option 2 temporary delegation. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. `TG-038` Skill Taxonomy Expansion & Normalization Evidence is next.

## 2026-12-17 — TG-038 v0.2.0 ACCEPTED (38/58, Phase 6 `M6.1` 2/3)

Delivered versioned evaluation skill taxonomy `eval-1.json` (`80` canonical skills, `252` normalized keys, `nonDestructiveSuperset = true` preserving all `6/6` `demo-1` and `45/45` `mvp-1` UUIDs/names verbatim, exact ambiguity set `{"spring", "orm", "e2e"}`, zero false-equivalence synonyms), pure-stdlib `TG-007` normalizer (`eval/taxonomy/normalizer.py`) matching Java `CompiledSkillTaxonomy` and `SkillTaxonomyLookup.areCompatible()`, curated `120`-case normalization benchmark (`eval/taxonomy/fixtures/normalization_cases.json`, `benchmark.py`, `cli.py` showing monotonic mapped coverage `demo-1` `10.53%` -> `mvp-1` `43.16%` -> `eval-1` `100.00%`, `120/120` accuracy, `0.00%` false-mapping rate, ASCII-safe stdout, and hardened `_validate_safe_path` blocking Windows extended/device/UNC prefixes & symlinks), `5/5` unit/security tests, and AST-enforced `TG-038/verify.py` on `feature/TG-038-skill-taxonomy` with `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`), `frontend/`, and `fixtures/synthetic/` 100% untouched. Isolated Round 2 `SEC-STD-001` audit (`cd79b275`) issued **`REVIEW_PASS`** on exact 9-file SHA-256 `raw_digest` `9e57bda4edc393d8a4354ba302f612c2f783b83b71e16923d3a10a5c326b8885` (`5/5` Round 1 findings closed, `0` open findings, **`8/8` `SEC-STD-001` PASS**, `0` Gitleaks leaks). [Implementation report](coordination/tasks/TG-038/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-038/REVIEW-REPORT.md)

Delegated technical acceptance recorded at **38/58**, **Phase 6 2/7**, and **M6.1 2/3** under standing roadmap authority and PO Option 2 temporary delegation. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. `TG-039` Labeled Evaluation Dataset (`M6.1` 3/3) is next.

## 2026-12-18 — TG-039 v0.2.1 ACCEPTED (39/58, Phase 6 `M6.1` 3/3 COMPLETE)

Delivered the pure-stdlib offline Labeled Evaluation Dataset builder & fail-closed 14-check zero-leakage auditor (`eval/dataset/{queries,builder,audit,cli}.py`, `eval/dataset/tests/test_dataset.py`, `TG-039/verify.py`) producing `48` curated natural-language queries (`16` `calibration` / `32` `held_out`), retrieval-independent `0/1/2/3` qrels (`3,828` `small` / `27,379` `full`), and `FR-33` CV labels with `backend/`, `frontend/`, and `fixtures/synthetic/` untouched. Isolated Round 3 `SEC-STD-001` audit (`dfe1393c`) issued **`REVIEW_PASS`** on exact 7-file `raw_digest` `6b450cbf9e62aafafbe017d449b3d1c1b727a52730734e13d2d361708cf98bc4` (`8/8` findings closed, `8/8` `SEC-STD-001` PASS, `0` Gitleaks leaks, commit `fd506d5`). [Implementation report](coordination/tasks/TG-039/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-039/REVIEW-REPORT.md)

## 2026-12-18 — TG-040 v0.2.0 ACCEPTED (40/58, Phase 6 `M6.2` 1/4)

Delivered the pure-stdlib offline Search Quality Metrics & Stage 1 CV Screening Evaluator (`eval/metrics/{ranking,screening,cli}.py`, `eval/metrics/tests/test_metrics.py`, `TG-040/verify.py`, authorized `"math"` stdlib AST allowlist alignment across `TG-037..040/verify.py`) implementing verified TREC/Järvelin–Kekäläinen `Precision@K`/`Recall@K`/`MRR`/`nDCG@K`, 8×8 `V7` confusion matrix, `FR-26` spam FP tracking, and O(1)-memory Lentz regularized incomplete beta exact Clopper–Pearson + Wilson 95% CIs with `backend/`, `frontend/`, and `fixtures/synthetic/` untouched. Isolated Round 2 `SEC-STD-001` audit (`625c2fa3`) issued **`REVIEW_PASS`** on exact 10-file `raw_digest` `c64fefc0ba276675c18fab4baefd1e0f8e0e91c8cf4173d5032e8e384d346b2b` (`5/5` findings closed, `8/8` `SEC-STD-001` PASS, `0` Gitleaks leaks, commit `0467ee7`). [Implementation report](coordination/tasks/TG-040/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-040/REVIEW-REPORT.md)

## 2026-12-18 — TG-041 v0.2.0 ACCEPTED (41/58, Phase 6 `M6.2` 2/4 — Clean Handover Back to Codex)

Delivered comparable offline Keyword (`keyword_pg_fts`, `keyword_bm25`), Semantic (`semantic_mock_hash1536`, `semantic_tfidf_eval1`), and Hybrid RRF (`k = 20, 40, 60, 80, 100`) ranking experiments plus Without-vs-With Stage 1 `FR-33` CV Quality Gate ablation (`eval/experiments/{retrievers,stage1_ablation,cli}.py`, `eval/experiments/tests/test_experiments.py`, `TG-041/verify.py`, plus zero-semantics-change internal validation deduplication in `eval/metrics/ranking.py`) with `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`), `frontend/`, and `fixtures/synthetic/` untouched. On `full` (`10k/1k`, `held_out`, `USD 0.00` actual spend), `hybrid_rrf_bm25_eval1_k60` achieved `P@10 = 0.8875`, `MRR = 1.0000`, `nDCG@10 = 0.6493` while honestly reporting `liveMockHybridPrecisionAt10 = 0.08125 < 0.80` and `keyword_pg_fts = 0.0000`; Stage 1 ablation avoided `84/210` (`40.00%`) Stage 2 calls, blocked `14/14` prompt injections (`0` reaching Stage 2), `0/126` legitimate FPR (Clopper–Pearson 95% CI `[0.0, 0.0289]`), `2.27–2.87 ms` median latency (`NFR-11 < 500 ms`), and `38.44%` modeled spend avoided (`MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND`, `0/5000` `AiCostEstimator.java` drift). Isolated Round 2 `SEC-STD-001` audit (`7cc936cc`) issued **`REVIEW_PASS`** on exact 8-file `raw_digest` `7b4e09aab74f8f4f5cfe56cd26db3a854dea5df06c158094f978160e40c3c864` (`5/5` Round 1 findings closed, `66/66` adversarial probes PASS, `8/8` `SEC-STD-001` PASS, `0` Gitleaks leaks). [Implementation report](coordination/tasks/TG-041/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-041/REVIEW-REPORT.md)

Delegated technical acceptance recorded at **41/58**, **Phase 6 5/7**, and **M6.2 2/4**. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. Execution authority returns cleanly to **Codex** on `feature/TG-042-weight-calibration-fairness` (`TG-042` Weight Calibration & Fairness).

## 2026-12-19 — TG-042 v0.2.0 ACCEPTED (42/58, Phase 6 6/7, M6.2 3/4)

Delivered offline weight calibration, held-out ranking evaluation, and synthetic fairness audits. The Round 2 revision tightened Unicode and input validation, matched Java location normalization, resolved the counterfactual headline marker collision, and restored root test discovery. The independent SEC-STD-001 review issued `REVIEW_PASS` on the seven-file SHA-256 `raw_digest` `c1fbfe25e143713564ae4450c60eb6ca2a98c73c32f2179da60218ddaee5c28a`. All eight review dimensions passed, all five Round 1 findings closed, and no findings remain. The review confirmed 47/47 evaluation tests, byte-identical Small and Full reports, and zero Gitleaks findings. [TG-042 implementation report](coordination/tasks/TG-042/IMPLEMENTATION-REPORT.md) · [Independent review](coordination/tasks/TG-042/REVIEW-REPORT.md)

Delegated technical acceptance brings the roadmap to **42/58**, Phase 6 to **6/7**, and M6.2 to **3/4** with cumulative spend of **USD 0.00 / USD 20.00**. Antigravity will issue the TG-043 Evaluation Report brief for the final task in Phase 6. [Workflow handoff](coordination/WORKFLOW-STATUS.md)

## 2026-12-22 — TG-043 v0.2.0 ACCEPTED

Published the Phase 6 evaluation report and linked it from the documentation portal. Round 2 restored ignored build directories, corrected the pooled Stage 1 eligibility explanation and tightened bytecode, Phase 7 claim and text hygiene checks. [Evaluation report](evaluation/EVALUATION-REPORT.md) and [independent review](coordination/tasks/TG-043/REVIEW-REPORT.md)

Codex recorded delegated technical acceptance of TG-043 v0.2.0 on 2026-12-22. Antigravity issued independent Round 2 `REVIEW_PASS` with 8/8 SEC-STD-001 dimensions passed, 4/4 findings closed and zero open findings. Progress is **43/58 ACCEPTED**, **Phase 6 7/7 COMPLETE (Phase 6 Gate PASSED)**, **M6.2 4/4 COMPLETE**. Cumulative spend is **USD 0.00 / USD 20.00**.

## 2026-12-23 — TG-044 v0.2.0 ACCEPTED

Added private RabbitMQ dispatch after commit, two retry tiers, sanitized dead letters and targeted claims backed by PostgreSQL polling. Round 2 preserved retry limits across attempt refunds, hardened input and credential validation, corrected exhausted job classification, and verified redacted mandatory returns and disposable stack cleanup. V1–V8 remain unchanged. [Implementation](coordination/tasks/TG-044/IMPLEMENTATION-REPORT.md) and [independent review](coordination/tasks/TG-044/REVIEW-REPORT.md)

Antigravity issued independent Round 2 `REVIEW_PASS` with 8/8 SEC-STD-001 dimensions passed, 4/4 Round 1 findings closed and zero open findings. Codex recorded delegated technical acceptance. Progress is **44/58 ACCEPTED**, **Phase 7 1/8**, **M7.1 1/4**. Cumulative spend is **USD 0.00 / USD 20.00**.

## 2026-12-24 — TG-045 v0.2.1 ACCEPTED

Added V9 and transactional outbox writes for resume uploads and approved screenings. The relay publishes after commit, reclaims expired leases and fences late completions. Both D1 and D2 lock and remove events before deleting jobs. The final revision isolated test fixtures to respect the existing authentication rate limit. [Implementation](coordination/tasks/TG-045/IMPLEMENTATION-REPORT.md) and [independent review](coordination/tasks/TG-045/REVIEW-REPORT.md)

Antigravity issued independent Round 3 `REVIEW_PASS` with 8/8 SEC-STD-001 dimensions passed, 4/4 findings closed and zero open findings. Codex recorded delegated technical acceptance after 585/585 unit and MockMvc tests, 122/122 PostgreSQL tests and 12/12 live broker scenarios passed. Progress is **45/58 ACCEPTED**, **Phase 7 2/8**, **M7.1 2/4**. Cumulative spend is **USD 0.00 / USD 20.00**. Mock AI remains the default and paid dispatch is disabled.

## 2026-12-24 — TG-046 v0.2.0 ACCEPTED

Added private ephemeral `redis:7.4.2-alpine`, domain-separated HMAC/AES-GCM caching (`qemb`, `demb`, `srch`), cycle-free `DiscoveryCacheInvalidationPort` SPI covering all six `TG-008` revocation paths, MVCC-safe older-snapshot bypass, unconditional startup global epoch rotation, account-bound profile `demb` epochs, non-blocking reconnect cooldown, and hardened `TG046` Trivy Compose Rego and verifier gates while keeping `V1`–`V9` unchanged. [Implementation](coordination/tasks/TG-046/IMPLEMENTATION-REPORT.md) and [independent review](coordination/tasks/TG-046/REVIEW-REPORT.md)

Antigravity issued independent Round 2 `REVIEW_PASS` with 8/8 SEC-STD-001 dimensions passed, 6/6 Round 1 findings closed and zero open findings on exact 40-file `raw_digest` `8777a7908ca8c75586f89fd2cada1711ccdfc3e38cd2377128864565d0c68778` (`620/620` unit, `122/122` PG18, `12/12` RabbitMQ, `8/8` Redis with `60 -> 4` calls / 93.3333% reduction, `75/75` Vitest, 4-log NFR-08, Trivy 0.76.2 and Gitleaks `0` leaks). Technical acceptance recorded per Product Owner decision (1A). Progress is **46/58 ACCEPTED**, **Phase 7 3/8**, **M7.1 3/4**. Cumulative spend is **USD 0.00 / USD 20.00**. Mock AI remains the default and paid dispatch is disabled.

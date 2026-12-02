# TalentGraph AI — Enterprise Architecture & Diagram Catalog (V2.0)

- **Version:** `2.0.0` (`2026-12-02`)
- **Authority:** Master Project Update V2.0 (`CR-001`) + Frozen Phase 1 [`SYSTEM-ARCHITECTURE.md`](SYSTEM-ARCHITECTURE.md)
- **Status Legend (applied to every component & edge):**
  - `IMPLEMENTED`: Source code exists on current branch.
  - `VERIFIED`: Tested with live automated checks (unit, PostgreSQL 18 IT, Vitest, or browser QA).
  - `PLANNED`: Approved in 58-task roadmap (`TG-024`–`TG-058`), not yet built.
  - `OPTIONAL`: Conditional capability requiring separate approval or measured justification (e.g., Supabase Free Plan at `TG-053`, OpenAI paid dispatch, Level 3 model escalation).
  - `NOT_VERIFIED`: Specified target or runtime behavior not yet measured.

---

## 1. As-Is Architecture (Checkpoint `TG-023`, `23/58` Accepted)

```mermaid
flowchart TB
    Browser["React 19 + TS SPA (IMPLEMENTED, VERIFIED)"]
    Nginx["Nginx Reverse Proxy & Static SPA (IMPLEMENTED, VERIFIED)"]
    subgraph Monolith["Spring Boot 3.5 / Java 21 Modular Monolith (IMPLEMENTED, VERIFIED)"]
        Sec["Spring Security: Ed25519 JWT, Refresh Cookie, RBAC, RateLimits (VERIFIED)"]
        ModId["Identity Module (VERIFIED)"]
        ModProf["Profiles & Cleanup Module (VERIFIED)"]
        ModRec["Recruitment Module (VERIFIED)"]
        ModRes["Resumes Module: Upload, Validation, Manifest, Staging (VERIFIED)"]
        ModDisc["Discovery Module: Job/Profile Projection Ports (IMPLEMENTED)"]
        ModAdm["Administration Module: Moderation & Redacted Audit (VERIFIED)"]
        ModAi["AI Usage Config: USD 100 Cap & Mock Guard (IMPLEMENTED)"]
        Ports["shared.ports Acyclic SPIs + LocalRevocationJournal (VERIFIED)"]
    end
    PG[("PostgreSQL 18 + pgvector, Flyway V1-V7 (VERIFIED)")]
    Obj[("Private Local Object Store 0700/0600 (VERIFIED)")]
    Journal[("Append-Only HMAC Revocation Journal + Checkpoint (VERIFIED)")]

    Browser -->|HTTPS/Loopback REST| Nginx --> Sec
    Sec --> ModId & ModProf & ModRec & ModRes & ModDisc & ModAdm
    ModProf & ModRec & ModRes --> Ports
    ModId & ModProf & ModRec & ModRes & ModDisc & ModAdm & Ports --> PG
    ModRes --> Obj
    Ports --> Journal
```

---

## 2. Target MVP Architecture (`TG-036`–`TG-051`)

```mermaid
flowchart TB
    Users["Candidate / Demo Recruiter / Admin (VERIFIED)"]
    SPA["React + TypeScript + Tailwind SPA — Figma v0.2.0 (IMPLEMENTED)"]
    Proxy["Nginx TLS Proxy + Security Headers (PLANNED TG-052)"]
    subgraph App["Java 21 Spring Boot Modular Monolith — 7 Modules"]
        Auth["Identity: Argon2id, Ed25519 JWT, RBAC (VERIFIED)"]
        Prof["Profiles: Facts, D1/D2 Privacy, Cleanups (VERIFIED)"]
        Rec["Recruitment: Companies, Jobs, Pipeline, Shortlist (VERIFIED)"]
        Res["Resumes: Upload + Stage 1 CV Quality Gate + Screening Worker (TG-023 VERIFIED / TG-024-028 PLANNED)"]
        Disc["Discovery: FTS, pgvector, Hybrid RRF, Stage 2 Explainable Matching (PLANNED TG-030-036)"]
        Adm["Administration: Moderation, Screening & Ops Summaries, Redacted Audit (TG-018-021 VERIFIED / TG-029 PLANNED)"]
        Ai["AI Usage: USD 100 Ledger, 25/50/75/90/100% Guards, Mock/Gated Adapter (PLANNED TG-026/029)"]
    end
    PG[("PostgreSQL + pgvector + FTS (VERIFIED)")]
    Store[("Private Object Storage (VERIFIED)")]
    RevLog[("External HMAC Revocation Journal (VERIFIED)")]
    Redis[("Redis Scoped Cache & Embedding Dedup (PLANNED TG-046)")]
    RMQ[("RabbitMQ + Retry/DLQ + Outbox (PLANNED TG-044-045)")]
    Obs["Prometheus + Grafana Redacted Telemetry (PLANNED TG-051)"]
    MockAI["Mock AI Provider — Default USD 0 (PLANNED TG-026)"]
    OpenAI["OpenAI API — Gated Paid Experiment Only (OPTIONAL)"]

    Users --> SPA --> Proxy --> Auth
    Auth --> Prof & Rec & Res & Disc & Adm
    Res --> Store
    Res & Disc --> Ai
    Ai --> MockAI
    Ai -.->|Explicit PO Approval Only| OpenAI
    Auth & Prof & Rec & Res & Disc & Adm & Ai --> PG
    Prof --> RevLog
    Disc -.-> Redis
    Res -.-> RMQ
    App -.-> Obs
```

---

## 3. Future Scalable Architecture (Post-MVP Evolution — `OPTIONAL / NOT_VERIFIED`)

```mermaid
flowchart LR
    CDN["TLS Ingress / WAF (OPTIONAL)"] --> API["Core Recruitment API Service (PLANNED Extraction Boundary)"]
    API --> Outbox[("PostgreSQL Primary + Transactional Outbox (PLANNED TG-045)")]
    Outbox --> Broker["Message Broker / RabbitMQ (PLANNED TG-044)"]
    Broker --> ParseWorker["Isolated CV Parsing & Stage 1 Screening Worker Pool (OPTIONAL Future Split)"]
    Broker --> AIWorker["Tiered AI Extraction & Embedding Worker Pool (OPTIONAL Future Split)"]
    API --> SearchSvc["Dedicated Hybrid Search & Matching Service (OPTIONAL Future Split)"]
    ParseWorker & AIWorker --> ObjStore[("Private S3-Compatible Object Storage (OPTIONAL TG-053)")]
    SearchSvc --> ReadReplica[("PostgreSQL Read Replica / Partitioned pgvector (OPTIONAL)")]
    SearchSvc --> Cache[("Redis Scoped Cache (PLANNED TG-046)")]
```

---

## 4. C4 Context Diagram

```mermaid
flowchart LR
    Cand["Candidate — Synthetic Demo Actor (VERIFIED)"]
    Rec["Recruiter — Synthetic Demo Actor (VERIFIED)"]
    Adm["Administrator — Demo Operator (VERIFIED)"]
    TG["TalentGraph AI Platform (IMPLEMENTED — Phases 1-3 VERIFIED, Phases 4-8 IN PROGRESS)"]
    Provider["External AI Provider: OpenAI API (OPTIONAL — Disabled by Default)"]
    CloudPG["Supabase Free Plan: Managed PG + S3 Storage (OPTIONAL — Evaluated at TG-053)"]

    Cand -->|Browse jobs, apply, upload synthetic CV, view screening & skill gaps| TG
    Rec -->|Manage fictional jobs, review valid CVs & explainable matches, manual stages| TG
    Adm -->|Moderate listings/accounts, monitor screening, audit & USD 100 budget| TG
    TG -.->|Redacted text window, gated by USD 100 ledger & PO approval| Provider
    TG -.->|Optional free-tier cloud backend, server-side only| CloudPG
```

---

## 5. C4 Container Diagram

```mermaid
flowchart TB
    Browser["Web Browser — React 19 / TS / Tailwind SPA (VERIFIED)"]
    Nginx["Nginx Container: Static Assets + /api Reverse Proxy (VERIFIED)"]
    Backend["Spring Boot 3.5 Container: REST API + Bounded In-JVM Workers (VERIFIED)"]
    PG[("PostgreSQL + pgvector Container: OLTP + FTS + Vectors (VERIFIED)")]
    VolStore[("Docker Private Volume: Staging & Objects 0700 (VERIFIED)")]
    VolJournal[("Docker Private Volume: HMAC Revocation Journal (VERIFIED)")]
    Redis[("Redis Container: Scoped Cache & Dedup (PLANNED TG-046)")]
    RMQ[("RabbitMQ Container: Retry & DLQ (PLANNED TG-044)")]
    Prom["Prometheus + Grafana Stack (PLANNED TG-051)"]

    Browser -->|HTTP/HTTPS| Nginx
    Nginx -->|/api/v1/*| Backend
    Backend -->|JDBC / Flyway V1-V7| PG
    Backend -->|FileChannel fsync| VolStore
    Backend -->|FileChannel fsync| VolJournal
    Backend -.-> Redis
    Backend -.-> RMQ
    Prom -.->|/actuator/prometheus| Backend
```

---

## 6. Component Diagram (7 Business Modules & Acyclic `shared.ports`)

```mermaid
flowchart TB
    Id["Identity (VERIFIED)"]
    Prof["Profiles & Cleanup (VERIFIED)"]
    Rec["Recruitment (VERIFIED)"]
    Res["Resumes & Stage 1 Quality Gate (TG-023 VERIFIED / TG-024-028 PLANNED)"]
    Disc["Discovery & Stage 2 Matching (TG-019-021 VERIFIED / TG-030-036 PLANNED)"]
    Adm["Administration (VERIFIED / TG-029 PLANNED)"]
    Ai["AI Usage Ledger & Budget Guard (TG-012/CR-001 VERIFIED / TG-026/029 PLANNED)"]
    Ports["shared.ports: AuditEventRecorder, CompanyScopeAuthorizer, ProfileProjectionReader, PrivateObjectStore, RevocationJournal, ResumeLifecyclePort, ApplicationPurgePort (VERIFIED)"]

    Prof --> Id & Disc & Ports
    Rec --> Id & Disc & Ports
    Res --> Id & Ports
    Disc --> Id & Ports
    Adm --> Id & Rec & Ports
    Res -.->|TG-026| Ai
    Disc -.->|TG-031| Ai
```

---

## 7. Deployment Diagram (Local Docker Compose & Optional TG-053 Cloud)

```mermaid
flowchart TB
    subgraph Host["Developer Workstation / Local Docker Compose (VERIFIED)"]
        Loopback["Loopback Network 127.0.0.1:5173 -> Nginx (VERIFIED)"]
        subgraph Internal["talentgraph-internal Bridge Network — No External Ports (VERIFIED)"]
            BE["talentgraph-backend (Java 21 non-root user, VERIFIED)"]
            DB[("pgvector/pgvector Postgres (VERIFIED)")]
            StoreVol[("private_storage 0700 (VERIFIED)")]
            JVol[("revocation_journal 0700 (VERIFIED)")]
        end
        Loopback --> BE
        BE --> DB & StoreVol & JVol
    end
    subgraph OptionalCloud["Optional TG-053 Evaluation — Requires Explicit PO Release Gate (OPTIONAL)"]
        SupaPG[("Supabase Managed PostgreSQL + pgvector (OPTIONAL)")]
        SupaS3[("Supabase Private S3 Storage (OPTIONAL)")]
    end
    BE -.->|TLS JDBC/S3 Server-Side Only| SupaPG & SupaS3
```

---

## 8. Entity Relationship Diagram (Flyway `V1`–`V7`, `VERIFIED`)

```mermaid
erDiagram
    ACCOUNT ||--o{ SESSION : owns
    ACCOUNT ||--o| PROFILE : owns
    ACCOUNT ||--o{ MEMBERSHIP : holds
    ACCOUNT ||--o{ CLEANUP : tracks
    COMPANY ||--o{ MEMBERSHIP : has
    COMPANY ||--o{ JOB : publishes
    PROFILE ||--o{ PROFILE_FACT : asserts
    PROFILE ||--o{ RESUME : uploads
    PROFILE ||--o{ SAVED_JOB : saves
    PROFILE ||--o{ SHORTLIST : shortlisted_in
    PROFILE ||--o| SEARCH_DOCUMENT : projects
    JOB ||--o| SEARCH_DOCUMENT : projects
    JOB ||--o{ APPLICATION : receives
    PROFILE |o--o{ APPLICATION : submits_or_D1_detached
    APPLICATION ||--o{ STAGE_EVENT : logs
    RESUME ||--o{ PROCESSING_JOB : runs
    PROFILE ||--o{ CV_SCREENING_RESULT : owns_V7
    RESUME ||--o{ CV_SCREENING_RESULT : screens_V7
    RESUME |o--o{ CV_SCREENING_RESULT : duplicate_of_same_profile_V7
    ACCOUNT |o--o{ CV_SCREENING_RESULT : reviewed_by_V7
    PROCESSING_JOB ||--o| CV_SCREENING_RESULT : screens_V7
    PROCESSING_JOB ||--o| EXTRACTION : extracts
    EXTRACTION ||--o{ PROFILE_FACT : evidences_D2
    SEARCH_DOCUMENT ||--o{ EMBEDDING : embeds
    PROJECT_BUDGET ||--o{ BUDGET_ENVELOPE : allocates
    PROJECT_BUDGET ||--o{ COST_ENTRY : accounts
    BUDGET_ENVELOPE |o--o{ COST_ENTRY : funds
```

---

## 9. Stage 1 CV Quality Gate Flowchart (`PLANNED TG-024/TG-025`)

```mermaid
flowchart TD
    Upload["POST /api/v1/resumes (VERIFIED TG-023)"] --> L0{"Level 0: Rate Limit 3/min, Semaphore, Size 1..10MiB, MIME/Magic/OOXML, Signed Manifest (VERIFIED TG-023)"}
    L0 -->|Fail| RejectHTTP["413 / 415 / 422 / 429 / 503 — No Job Created (VERIFIED)"]
    L0 -->|Pass| Persist["Store Private UUID Object + PENDING Job + PENDING_SCREENING (VERIFIED/V7)"]
    Persist --> Parse["Level 1 Local Java PDFBox / POI Parser: 30s Timeout, 64MiB Buffer, 100k Code Points (PLANNED TG-024)"]
    Parse -->|Corrupt/Encrypted/Active| Quar["INVALID_FILE or QUARANTINED — Safe Code, Prompt Resubmit (PLANNED)"]
    Parse -->|Scan-Only PDF P2| Scan["INVALID_FILE / SCAN_ONLY_UNSUPPORTED — No OCR, Prompt Text Fixture (PLANNED)"]
    Parse -->|Text Extracted| Norm["Unicode NFC Normalize + PII/Secret Mask + SHA-256 + SimHash64 (PLANNED TG-024)"]
    Norm --> Dup{"Owner-Scoped Duplicate Check: profile_id + Binary/NormHash/SimHash (PLANNED TG-024)"}
    Dup -->|Exact Same-Profile Match| Reuse["DUPLICATE — Reuse Prior Extraction/Embeddings, USD 0 AI Call (PLANNED)"]
    Dup -->|Unique or Revision| Rules{"Deterministic Content Quality Rules: Empty, Non-Resume, Spam, Stuffing, Prompt Injection (PLANNED TG-024)"}
    Rules -->|High-Confidence Spam| Spam["SUSPECTED_SPAM — Human Review Required, Never Auto-Reject Candidate (PLANNED)"]
    Rules -->|Uncertain / Multilingual Edge / Injection Marker| Review["NEEDS_REVIEW — Human Review or Candidate Resubmit (PLANNED)"]
    Rules -->|Legitimate Text Resume| Valid["VALID — stage2_eligible = true -> Proceed to Stage 2 AI Extraction (PLANNED TG-026/027)"]
```

---

## 10. Two-Stage CV Screening Sequence Diagram (`PLANNED TG-024`–`TG-029`)

```mermaid
sequenceDiagram
    actor Candidate
    participant API as Resumes API (TG-023 VERIFIED)
    participant Worker as Screening Worker (PLANNED TG-025)
    participant Gate as Stage 1 Quality Gate (PLANNED TG-024)
    participant Budget as AI Usage Ledger USD 100 (PLANNED TG-029)
    participant AI as Tiered AI Adapter Mock/OpenAI (PLANNED TG-026)
    participant PG as PostgreSQL V7 (VERIFIED)

    Candidate->>API: POST /api/v1/resumes (Idempotency-Key + PDF/DOCX)
    API->>PG: Attach resume + PENDING job + PENDING_SCREENING
    API-->>Candidate: 202 Accepted (never blocks on AI)
    Worker->>PG: Claim PENDING job (FOR UPDATE SKIP LOCKED, lease 120s)
    Worker->>Gate: Level 0/1 Parse, Normalize, Mask, Duplicate & Quality Rules (USD 0)
    Gate-->>Worker: ScreeningResult (VALID / DUPLICATE / NEEDS_REVIEW / INVALID_FILE / ...)
    Worker->>PG: Persist cv_screening_result (reason_codes, confidence, stage2_eligible)
    alt stage2_eligible == true
        Worker->>Budget: Atomic reserve worst-case hold (25/50/75/90/100% check)
        Budget-->>Worker: HELD -> DISPATCHING (or Mock USD 0)
        Worker->>AI: Send redacted bounded window (untrusted data, no tools)
        AI-->>Worker: Strict JSON suggestions + verbatim quotes
        Worker->>PG: Validate quotes/offsets -> commit extraction + COMPLETED (under lease fence)
        Worker->>Budget: Settle actual usage once
    else Not Stage 2 Eligible
        Worker->>PG: Record safe outcome & human_review_required (USD 0 AI spend)
    end
```

---

## 11. Authentication & Session Rotation Sequence Diagram (`VERIFIED TG-016`)

```mermaid
sequenceDiagram
    actor User
    participant SPA as React SPA — In-Memory Access Token Only (VERIFIED)
    participant Sec as IdentitySecurity + RateLimits (VERIFIED)
    participant Id as IdentityService + Argon2id/Ed25519 (VERIFIED)
    participant DB as PostgreSQL account + session (VERIFIED)

    User->>SPA: Submit synthetic login + password
    SPA->>Sec: POST /api/v1/auth/sessions (Origin checked, 10/min IP + 5/min login)
    Sec->>Id: Bounded Argon2id pool (2 slots -> 503 if saturated)
    Id->>DB: Insert hashed refresh verifier_digest + epoch
    Id-->>SPA: 200 SessionGrant (15m Ed25519 JWT) + HttpOnly SameSite=Strict Cookie
    SPA->>Sec: POST /api/v1/auth/sessions/refresh (empty body, exact Origin, cookie)
    Sec->>DB: Lock account -> session; rotate sid (or bump session_epoch on reuse!)
    Sec-->>SPA: Fresh 15m JWT + rotated refresh cookie
```

---

## 12. Hybrid Search & Keyword Fallback Sequence Diagram (`PLANNED TG-030`–`TG-033`)

```mermaid
sequenceDiagram
    actor Actor as Candidate / Authorized Recruiter
    participant Disc as Discovery Service (PLANNED)
    participant PG as PostgreSQL FTS + pgvector (VERIFIED Schema)
    participant Emb as AI Usage Embedding Adapter (PLANNED)

    Actor->>Disc: GET /search/jobs or /companies/{id}/search/profiles (HYBRID)
    Disc->>PG: Validate live eligibility & scope predicates BEFORE ranking
    par Keyword Retrieval (FTS)
        Disc->>PG: GIN tsvector query on eligible corpus
    and Semantic Retrieval (pgvector)
        Disc->>Emb: Embed query (or hit Redis/content_hash cache)
        alt Semantic Healthy
            Disc->>PG: Exact cosine distance on matching model_version + content_hash
        else Provider / Vector Unavailable
            Disc-->>Disc: Degrade to KEYWORD_FALLBACK (degraded=true)
        end
    end
    Disc-->>Disc: Deterministic Reciprocal Rank Fusion (RRF) + stable ID tie-break + recheck eligibility
    Disc-->>Actor: 200 Search page (HYBRID or KEYWORD_FALLBACK) or 503 SEARCH_UNAVAILABLE if both fail
```

---

## 13. D1/D2 Deletion, HMAC Revocation Journal & Cleanup Sequence (`VERIFIED TG-023 / CR-001`)

```mermaid
sequenceDiagram
    actor Candidate
    participant API as Profiles/Cleanup API (VERIFIED)
    participant PG as PostgreSQL V7 (VERIFIED)
    participant Jnl as HMAC Revocation Journal (VERIFIED)
    participant Worker as CleanupProcessor (VERIFIED)
    participant Store as Private Local Storage (VERIFIED)

    Candidate->>API: DELETE /api/v1/profile (X-Profile-Id) or /resumes/{id}
    API->>PG: Lock account -> session -> profile -> application/resume (TG-005 order)
    API->>PG: Mark revoked_at, freeze D1 apps, cancel active jobs, clear cv_screening_result flags
    API->>PG: Insert PENDING cleanup receipt & delete search_document
    API->>PG: Lock revocation_cursor FOR UPDATE (before fileLock)
    API->>Jnl: Append HMAC-SHA-256 tombstone + fsync journal & checkpoint
    API->>PG: Advance revocation_cursor & commit transaction
    API-->>Candidate: 202 Accepted (CleanupReceipt — zero objectKey leaked)
    Worker->>PG: Claim cleanup (FOR UPDATE SKIP LOCKED), prelock table-by-table (processing_job -> cv_screening_result -> extraction -> profile_fact)
    Worker->>PG: Purge profile_fact, clear sibling duplicate_of_resume_id, delete cv_screening_result/extraction/processing_job
    Worker->>Store: Delete private UUID object bytes outside SQL (AC-18b retries on I/O failure)
    Worker->>PG: Delete resume/profile anchors & mark cleanup COMPLETED
```

---

## 14. Data Flow & Trust Boundary Diagram (`IMPLEMENTED TG-016`–`TG-023` / `PLANNED TG-024`–`TG-052`)

```mermaid
flowchart LR
    subgraph TB1["Boundary 1: Untrusted Client Browser"]
        UI["React SPA (VERIFIED)"]
    end
    subgraph TB2["Boundary 2: Edge Proxy & API Perimeter"]
        Edge["Nginx + Spring Security + RateLimits + Lazy Multipart Semaphore (VERIFIED)"]
    end
    subgraph TB3["Boundary 3: Trusted Application & Bounded Worker JVM"]
        Domain["7 Feature Modules + Stage 1 Parser + Evidence Validator (VERIFIED/PLANNED)"]
    end
    subgraph TB4["Boundary 4: Isolated Persistence — Internal Network Only"]
        SQL[("PostgreSQL 18 + Least-Privilege talentgraph_app (VERIFIED)")]
        Obj[("Private Local Storage 0700/0600 (VERIFIED)")]
        Jnl[("HMAC Revocation Journal + Checkpoint (VERIFIED)")]
    end
    subgraph TB5["Boundary 5: External AI Egress — Gated"]
        LLM["Mock Default / Optional Gated OpenAI (PLANNED/OPTIONAL)"]
    end

    UI -->|TLS/Loopback JSON & Multipart| Edge
    Edge -->|Validated DTOs + Authenticated Principal| Domain
    Domain -->|Parameterized SQL, INSERT-only audit_event| SQL
    Domain -->|Opaque UUID Locators Only| Obj
    Domain -->|Fsync Chained Tombstones| Jnl
    Domain -.->|Redacted Synthetic Window Only, No Tools| LLM
```

---

## 15. STRIDE Threat Model & Control Matrix (V2.0 Update)

| STRIDE | Threat | Control & Owner | Status |
|---|---|---|---|
| **Spoofing** | Stolen refresh cookie replay; fake JWT header `kid` | Single-use hashed refresh rotation + epoch bump on reuse; pinned EdDSA local keys (`Identity`). | `VERIFIED` (`TG-016`) |
| **Tampering** | Modified synthetic fixture; stale worker overwrite; tampered revocation log | Pinned curator manifest `PINNED_BUNDLE_SHA256` (`Resumes`); `generation` + `clock_timestamp()` lease fence (`Resumes`/`Profiles`); HMAC-SHA-256 chained journal + `/ready` fail-closed (`shared.revocation`). | `VERIFIED` (`TG-023`) / `PLANNED` (`TG-025`) |
| **Repudiation** | Disputed moderation or manual hiring stage move | Atomic `audit_event` with `INSERT`-only DB grant for runtime role; `SELECT` via `audit_event_redacted` view (`Administration`). | `VERIFIED` (`TG-014`/`TG-018`/`TG-021`) |
| **Information Disclosure** | Cross-tenant company/profile lookup; cross-owner duplicate oracle; raw CV download; PII in logs | A1 `401->403->409->404` & SQL company joins (`Recruitment`/`Discovery`); owner-scoped `profile_id` duplicate queries (`Resumes`); A2 zero raw CV download route; redacted structured telemetry. | `VERIFIED` (`TG-018`–`TG-023`) / `PLANNED` (`TG-024`, `TG-048`) |
| **Denial of Service** | Argon2id memory exhaustion; 12 MB multipart flood; ZIP/PDF decompression bombs; infinite retries | 2-slot Argon2id semaphore (`Identity`); `3/min` upload limit + lazy multipart + pre-parse `Semaphore` (`Resumes`); 256-entry / 32 MiB / 100:1 ZIP bounds + 30s/64 MiB parser bounds (`Resumes`); 3-attempt cap (`TG-025`). | `VERIFIED` (`TG-016`/`TG-023`) / `PLANNED` (`TG-024`/`TG-025`/`TG-050`) |
| **Elevation of Privilege / Prompt Injection** | Self-assigned admin role; CV embedded instructions invoking actions or fabricating credentials | Strict DTO allowlists + last-admin advisory lock (`Identity`); CV treated strictly as untrusted data, zero tool calling, quote-to-code-point evidence verification, Stage 1 prompt-injection detection (`Resumes`). | `VERIFIED` (`TG-016`/`TG-018`) / `PLANNED` (`TG-024`/`TG-027`/`TG-048`) |

---

## 16. Technology Stack Matrix (V2.0)

| Layer | Technology | Role | Status |
|---|---|---|---|
| Backend Runtime | Java 21 + Spring Boot 3.5 + Spring Security | 7-module Modular Monolith + bounded workers | `VERIFIED` |
| Frontend | React 19 + TypeScript + Vite 6 + Tailwind CSS v3 | Accessible WCAG 2.2 AA responsive SPA (Figma v0.2.0) | `PARTIALLY_VERIFIED` (`TG-017`–`TG-023`; full WCAG 2.2 AA audit `PLANNED` through `TG-036`/`TG-058`) |
| Primary DB / Search / Vectors | PostgreSQL 18 (local) / PG16+ (`pgvector` 0.8.7, GIN FTS) + Flyway (`V1`–`V7`) | OLTP, FTS, exact/indexed cosine retrieval, durable jobs/ledger | `VERIFIED` |
| Document Parsing | Apache PDFBox + Apache POI / OOXML + Deterministic Quality Gate | Safe local Stage 1 parsing, spam/duplicate/injection screening | `PLANNED` (`TG-024`) |
| Async & Cache | RabbitMQ (Retry/DLQ + Outbox) + Redis | Phase 7 reliability & scoped cache/embedding deduplication | `PLANNED` (`TG-044`–`TG-046`) |
| Private Storage & Revocation | Local Private Volume (`0700`/`0600`) + HMAC Journal (Optional Supabase S3 `TG-053`) | Immutable UUID object store + crash-safe tombstone replay | `VERIFIED` (`TG-023`) / `OPTIONAL` (`TG-053`) |
| AI Provider | Mock AI Adapter (default `USD 0`) + Gated OpenAI Adapter (`USD 100` cap) | Tiered Level 2/3 structured extraction & embeddings | `PLANNED` (`TG-026`/`TG-029`) / `OPTIONAL` |
| Security & Testing | JUnit 5, Live PostgreSQL IT, Vitest, Gitleaks, Trivy, OWASP ZAP, k6 | Automated verification, DAST, container & load testing | `IMPLEMENTED` (`TG-017`–`TG-023`) / `PLANNED` (`TG-048`–`TG-050`) |
| Packaging & Observability | Docker Compose, Nginx, GitHub Actions, Prometheus, Grafana | Reproducible local deployment, CI gates, redacted metrics | `VERIFIED` (`TG-015`/`TG-017`) / `PLANNED` (`TG-051`–`TG-054`) |

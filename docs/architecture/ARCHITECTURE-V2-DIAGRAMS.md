# TalentGraph AI — Enterprise Architecture & Diagram Catalog (V2.1)

- **Version:** `2.1.0` (`2026-12-07` — refreshed from `2.0.0` `TG-023` checkpoint to verified **`TG-027` (`27/58`)** under [CR-002](../change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md))
- **Authority:** `CR-001` (Master Project Update V2.0) + [CR-002](../change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md) (`ADR-017`, `USD 20.00` ceiling, [SEC-STD-001](../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)) + Frozen Phase 1 [`SYSTEM-ARCHITECTURE.md`](SYSTEM-ARCHITECTURE.md)
- **Status Legend (applied to every component & edge):**
  - `IMPLEMENTED`: Source code exists on current branch.
  - `VERIFIED`: Tested with live automated checks (unit, PostgreSQL 18 IT, Vitest, or browser QA).
  - `PLANNED`: Approved in `CR-002` or 58-task roadmap (`TG-028`–`TG-058`), not yet built.
  - `OPTIONAL`: Conditional capability requiring separate approval or measured justification (e.g., Supabase Free Plan at `TG-053`, OpenAI paid dispatch, Level 3 model escalation).
  - `NOT_VERIFIED`: Specified target or runtime behavior not yet measured.

---

## 1. As-Is Architecture (Checkpoint `TG-027`, `27/58` Accepted at `e030f26`)

```mermaid
flowchart TB
    Browser["React 18 + TS SPA — Figma v0.2.0: P1-P3, C1-C4, C7, R1-R5, A1-A3 (VERIFIED TG-027)"]
    Nginx["Nginx Reverse Proxy & Static SPA (VERIFIED TG-015/022)"]
    subgraph Monolith["Spring Boot 3.5.16 / Java 21 Modular Monolith — 7 Acyclic Modules (VERIFIED)"]
        Sec["Spring Security: Ed25519 JWT, Refresh Cookie, Argon2id, RBAC, RateLimits (VERIFIED TG-016)"]
        ModId["Identity Module (VERIFIED TG-016/018)"]
        ModProf["Profiles, Facts D2 & Cleanup Module (VERIFIED TG-018/023)"]
        ModRec["Recruitment Module: Companies, Jobs, Pipeline, Shortlist (VERIFIED TG-019-021)"]
        ModRes["Resumes Module: Upload, PDFBox/POI Stage 1 Gate, Dedup, Worker, Stage 2 Validator, Offset Resolver, C4 API (VERIFIED TG-023-027)"]
        ModDisc["Discovery Module: Job/Profile Projection Ports (IMPLEMENTED TG-019-021)"]
        ModAdm["Administration Module: Moderation, Screening Review Queue & Redacted Audit (VERIFIED TG-018-025)"]
        ModAi["AI Usage Module: Tiered Levels 0-3, Mock Default USD 0, Fail-Closed OpenAI Adapter, V7 Cap (VERIFIED TG-026; V8 USD 20 PLANNED CR-002)"]
        Ports["shared.ports Acyclic SPIs + LocalRevocationJournal (VERIFIED TG-023-027)"]
    end
    PG[("PostgreSQL 18 + pgvector, Flyway V1-V7 (VERIFIED; V8 USD 20 PLANNED CR-002)")]
    Obj[("Private Local Object Store 0700/0600 (VERIFIED TG-023)")]
    Journal[("Append-Only HMAC Revocation Journal + Checkpoint (VERIFIED TG-023)")]
    MockAI["Mock AI Provider — Default USD 0.00 (VERIFIED TG-026-027)"]

    Browser -->|HTTPS/Loopback REST| Nginx --> Sec
    Sec --> ModId & ModProf & ModRec & ModRes & ModDisc & ModAdm
    ModProf & ModRec & ModRes --> Ports
    ModRes -->|ExtractionProviderPort| ModAi --> MockAI
    ModId & ModProf & ModRec & ModRes & ModDisc & ModAdm & ModAi & Ports --> PG
    ModRes --> Obj
    Ports --> Journal
```

---

## 2. Target MVP To-Be Architecture (`CR-002` + `TG-028`–`TG-052`)

```mermaid
flowchart TB
    Users["Candidate / Demo Recruiter / Admin (VERIFIED)"]
    SPA["React 18 + TypeScript + Tailwind SPA — Figma v0.2.0 (VERIFIED through C4; C5/C6/A4 PLANNED)"]
    Proxy["Nginx TLS Proxy + Security Headers (PLANNED TG-052)"]
    subgraph App["Java 21 Spring Boot Modular Monolith — 7 Modules + SEC-STD-001 Gate"]
        Auth["Identity: Argon2id, Ed25519 JWT, RBAC (VERIFIED)"]
        Prof["Profiles: Facts, D1/D2 Privacy, Cleanups (VERIFIED)"]
        Rec["Recruitment: Companies, Jobs, Pipeline, Shortlist (VERIFIED)"]
        Res["Resumes: Upload + Stage 1 Quality Gate + Worker + Stage 2 Validator (VERIFIED TG-023-027) + Full Skill Taxonomy (PLANNED TG-028)"]
        Disc["Discovery: FTS, pgvector, Hybrid RRF, Stage 2 Explainable Matching & Skill Gaps (PLANNED TG-030-036)"]
        Adm["Administration: Moderation, Screening Review, Redacted Audit (VERIFIED) + Budget Monitor A4 (PLANNED TG-029)"]
        Ai["AI Usage: Tiered Adapter (VERIFIED TG-026) + USD 20.00 V8 Cap (PLANNED CR-002) + Atomic Ledger & 25/50/75/90/100% Guards (PLANNED TG-029)"]
    end
    PG[("PostgreSQL + pgvector + FTS — Flyway V1-V8+ (V1-V7 VERIFIED; V8 PLANNED CR-002)")]
    Store[("Private Object Storage (VERIFIED)")]
    RevLog[("External HMAC Revocation Journal (VERIFIED)")]
    Redis[("Redis Scoped Cache & Embedding Dedup (PLANNED TG-046)")]
    RMQ[("RabbitMQ + Retry/DLQ + Outbox (PLANNED TG-044-045)")]
    Obs["Prometheus + Grafana Redacted Telemetry (PLANNED TG-051)"]
    MockAI["Mock AI Provider — Default USD 0.00 (VERIFIED TG-026)"]
    OpenAI["OpenAI API — Gated Paid Experiment Within USD 20 Cap Only (OPTIONAL)"]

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

## 3. Future Scalable To-Be Architecture (Post-MVP Evolution — `OPTIONAL / NOT_VERIFIED`)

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
    TG["TalentGraph AI Platform (Phases 1-3 + TG-023-027 VERIFIED; CR-002 & TG-028-058 PLANNED)"]
    Provider["External AI Provider: OpenAI API (OPTIONAL — Disabled by Default)"]
    CloudPG["Supabase Free Plan: Managed PG + S3 Storage (OPTIONAL — Evaluated at TG-053)"]

    Cand -->|Browse jobs, apply, upload synthetic CV, inspect screening & C4 evidence| TG
    Rec -->|Manage fictional jobs, review valid CVs & explainable matches, manual stages| TG
    Adm -->|Moderate listings/accounts, review screening queue, audit & USD 20 budget| TG
    TG -.->|Redacted text window, gated by USD 20 ledger & PO approval| Provider
    TG -.->|Optional free-tier cloud backend, server-side only| CloudPG
```

---

## 5. C4 Container Diagram

```mermaid
flowchart TB
    Browser["Web Browser — React 18 / TS / Tailwind SPA (VERIFIED)"]
    Nginx["Nginx Container: Static Assets + /api Reverse Proxy (VERIFIED)"]
    Backend["Spring Boot 3.5.16 Container: REST API + Bounded In-JVM Workers (VERIFIED)"]
    PG[("PostgreSQL + pgvector Container: OLTP + FTS + Vectors (VERIFIED)")]
    VolStore[("Docker Private Volume: Staging & Objects 0700 (VERIFIED)")]
    VolJournal[("Docker Private Volume: HMAC Revocation Journal (VERIFIED)")]
    Redis[("Redis Container: Scoped Cache & Dedup (PLANNED TG-046)")]
    RMQ[("RabbitMQ Container: Retry & DLQ (PLANNED TG-044)")]
    Prom["Prometheus + Grafana Stack (PLANNED TG-051)"]

    Browser -->|HTTP/HTTPS| Nginx
    Nginx -->|/api/v1/*| Backend
    Backend -->|JDBC / Flyway V1-V7 VERIFIED, V8 PLANNED| PG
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
    Id["Identity (VERIFIED TG-016/018)"]
    Prof["Profiles & Cleanup (VERIFIED TG-018/023)"]
    Rec["Recruitment (VERIFIED TG-019-021)"]
    Res["Resumes: Stage 1 Quality Gate + Worker + Stage 2 Extraction (VERIFIED TG-023-027 / TG-028 PLANNED)"]
    Disc["Discovery & Stage 2 Matching (TG-019-021 VERIFIED / TG-030-036 PLANNED)"]
    Adm["Administration (VERIFIED TG-018-025 / A4 Budget Monitor TG-029 PLANNED)"]
    Ai["AI Usage: Tiered Adapter & Budget Guard (VERIFIED TG-026 / V8 USD 20 CR-002 / Atomic Ledger TG-029 PLANNED)"]
    Ports["shared.ports: Acyclic SPIs — ExtractionProviderPort, EmbeddingProviderPort, AiModelRouterPort, ScreeningAdminPort, AuditEventRecorder, CompanyScopeAuthorizer, PrivateObjectStore, RevocationJournal (VERIFIED)"]

    Prof --> Id & Disc & Ports
    Rec --> Id & Disc & Ports
    Res --> Id & Ports
    Disc --> Id & Ports
    Adm --> Id & Rec & Ports
    Ai --> Ports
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

## 8. Entity Relationship Diagram (Flyway `V1`–`V7` `VERIFIED`; `V8` Tightens `project_budget`/`budget_envelope` CHECK to `USD 20.00`)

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
    PROJECT_BUDGET ||--o{ BUDGET_ENVELOPE : allocates_V8_USD20
    PROJECT_BUDGET ||--o{ COST_ENTRY : accounts
    BUDGET_ENVELOPE |o--o{ COST_ENTRY : funds
```

---

## 9. Stage 1 CV Quality Gate Flowchart (`VERIFIED TG-023`–`TG-025`)

```mermaid
flowchart TD
    Upload["POST /api/v1/resumes (VERIFIED TG-023)"] --> L0{"Level 0: Rate Limit 3/min, Semaphore, Size 1..10MiB, MIME/Magic/OOXML, Signed Manifest (VERIFIED TG-023)"}
    L0 -->|Fail| RejectHTTP["413 / 415 / 422 / 429 / 503 — No Job Created (VERIFIED)"]
    L0 -->|Pass| Persist["Store Private UUID Object + PENDING Job + PENDING_SCREENING (VERIFIED TG-023/025)"]
    Persist --> Parse["Level 1 Local Java PDFBox / POI Parser: 30s Timeout, 64MiB Buffer, 100k Code Points (VERIFIED TG-024)"]
    Parse -->|Corrupt/Encrypted/Active| Quar["INVALID_FILE or QUARANTINED — Safe Code, Prompt Resubmit (VERIFIED TG-024/025)"]
    Parse -->|Scan-Only PDF P2| Scan["INVALID_FILE / SCAN_ONLY_UNSUPPORTED — No OCR, Prompt Text Fixture (VERIFIED TG-024/025)"]
    Parse -->|Text Extracted| Norm["Unicode NFC Normalize + PII/Secret Mask + SHA-256 + SimHash64 (VERIFIED TG-024)"]
    Norm --> Dup{"Owner-Scoped Duplicate Check: profile_id + Binary/NormHash/SimHash (VERIFIED TG-024/025)"}
    Dup -->|Exact Same-Profile Match| Reuse["DUPLICATE — Reuse Prior Extraction/Embeddings, USD 0 AI Call (VERIFIED TG-024/025)"]
    Dup -->|Unique or Revision| Rules{"Deterministic Content Quality Rules: Empty, Non-Resume, Spam, Stuffing, Prompt Injection (VERIFIED TG-024)"}
    Rules -->|High-Confidence Spam| Spam["SUSPECTED_SPAM — Human Review Required, Never Auto-Reject Candidate (VERIFIED TG-024/025)"]
    Rules -->|Uncertain / Multilingual Edge / Injection Marker| Review["NEEDS_REVIEW — Human Review or Candidate Resubmit (VERIFIED TG-024/025)"]
    Rules -->|Legitimate Text Resume| Valid["VALID — stage2_eligible = true -> Proceed to Stage 2 AI Extraction (VERIFIED TG-025-027)"]
```

---

## 10. Two-Stage CV Screening & Extraction Sequence (`TG-023`–`TG-027 VERIFIED`; Atomic `USD 20.00` Ledger `PLANNED TG-029`)

```mermaid
sequenceDiagram
    actor Candidate
    participant API as Resumes API (VERIFIED TG-023/027)
    participant Worker as Screening Worker (VERIFIED TG-025/027)
    participant Gate as Stage 1 Quality Gate (VERIFIED TG-024)
    participant Budget as AI Usage Ledger USD 20 (TG-026 Gate VERIFIED / TG-029 Ledger PLANNED)
    participant AI as Tiered AI Adapter Mock/OpenAI (VERIFIED TG-026)
    participant PG as PostgreSQL V1-V7 VERIFIED / V8 PLANNED

    Candidate->>API: POST /api/v1/resumes (Idempotency-Key + PDF/DOCX)
    API->>PG: Attach resume + PENDING job + PENDING_SCREENING
    API-->>Candidate: 202 Accepted (never blocks on AI)
    Worker->>PG: Claim PENDING job (FOR UPDATE SKIP LOCKED, lease 120s, generation++)
    Worker->>Gate: Level 0/1 Parse, Normalize, Mask, Duplicate & Quality Rules (USD 0)
    Gate-->>Worker: ScreeningResult (VALID / DUPLICATE / NEEDS_REVIEW / INVALID_FILE / ...)
    Worker->>PG: Persist cv_screening_result (reason_codes, confidence, stage2_eligible)
    alt stage2_eligible == true
        Worker->>Budget: Atomic reserve worst-case hold (25/50/75/90/100% check against USD 20 cap)
        Budget-->>Worker: HELD -> DISPATCHING (or Mock USD 0, HMAC opaque operationKey)
        Worker->>AI: Send redacted bounded window (nonce-delimited untrusted data, no tools)
        AI-->>Worker: Strict JSON suggestions + verbatim quotes
        Worker->>PG: Validate JSON, quotes, code-point offsets -> commit extraction + COMPLETED (under generation & lease fence)
        Worker->>Budget: Settle actual usage once (TG-029)
    else Not Stage 2 Eligible
        Worker->>PG: Record safe outcome & human_review_required (USD 0 AI spend)
    end
```

---

## 11. Authentication & Session Rotation Sequence Diagram (`VERIFIED TG-016`)

```mermaid
sequenceDiagram
    actor User
    participant SPA as React 18 SPA — In-Memory Access Token Only (VERIFIED)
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
    participant Emb as AI Usage Embedding Adapter (TG-026 Adapter VERIFIED / TG-031 PLANNED)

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

## 13. D1/D2 Deletion, HMAC Revocation Journal & Cleanup Sequence (`VERIFIED TG-023`–`TG-027`)

```mermaid
sequenceDiagram
    actor Candidate
    participant API as Profiles/Cleanup API (VERIFIED)
    participant PG as PostgreSQL V1-V7 (VERIFIED)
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
    Worker->>PG: Purge D2 EXTRACTION_ACCEPTED facts, preserve KEEP_INDEPENDENTLY facts, delete cv_screening_result/extraction/processing_job
    Worker->>Store: Delete private UUID object bytes outside SQL (AC-18b retries on I/O failure)
    Worker->>PG: Delete resume/profile anchors & mark cleanup COMPLETED
```

---

## 14. Data Flow & Trust Boundary Diagram (`TG-016`–`TG-027 VERIFIED` / `TG-028`–`TG-052 PLANNED`)

```mermaid
flowchart LR
    subgraph TB1["Boundary 1: Untrusted Client Browser"]
        UI["React 18 SPA — Zero Storage Tokens, Runtime Span Check (VERIFIED)"]
    end
    subgraph TB2["Boundary 2: Edge Proxy & API Perimeter"]
        Edge["Nginx + Spring Security + RateLimits + Lazy Multipart Semaphore (VERIFIED)"]
    end
    subgraph TB3["Boundary 3: Trusted Application & Bounded Worker JVM"]
        Domain["7 Feature Modules + Stage 1 Parser + Stage 2 Validator + SEC-STD-001 Controls (VERIFIED)"]
    end
    subgraph TB4["Boundary 4: Isolated Persistence — Internal Network Only"]
        SQL[("PostgreSQL 18 + Least-Privilege talentgraph_app (VERIFIED)")]
        Obj[("Private Local Storage 0700/0600 (VERIFIED)")]
        Jnl[("HMAC Revocation Journal + Checkpoint (VERIFIED)")]
    end
    subgraph TB5["Boundary 5: External AI Egress — Gated"]
        LLM["Mock Default USD 0 / Optional Gated OpenAI <= USD 20 (TG-026 VERIFIED / OPTIONAL)"]
    end

    UI -->|TLS/Loopback JSON & Multipart| Edge
    Edge -->|Validated DTOs + Authenticated Principal| Domain
    Domain -->|Parameterized SQL, INSERT-only audit_event| SQL
    Domain -->|Opaque UUID Locators Only| Obj
    Domain -->|Fsync Chained Tombstones| Jnl
    Domain -.->|Redacted Nonce-Delimited Window, HMAC OpKey, No Tools| LLM
```

---

## 15. STRIDE Threat Model & Control Matrix (V2.1 Update — `TG-027` + `SEC-STD-001`)

| STRIDE | Threat | Control & Owner | Status |
|---|---|---|---|
| **Spoofing** | Stolen refresh cookie replay; fake JWT header `kid` | Single-use hashed refresh rotation + epoch bump on reuse; pinned EdDSA local keys (`Identity`). | `VERIFIED` (`TG-016`) |
| **Tampering** | Modified synthetic fixture; stale worker overwrite; tampered revocation log | Pinned curator manifest `PINNED_BUNDLE_SHA256` (`Resumes`); `generation` + `clock_timestamp()` lease fence on both dispatch (`liveFixture`) and publish (`Resumes`/`Profiles`); HMAC-SHA-256 chained journal + `/ready` fail-closed (`shared.revocation`). | `VERIFIED` (`TG-023`/`TG-025`/`TG-027`) |
| **Repudiation** | Disputed moderation, screening override, or manual hiring stage move | Atomic `audit_event` with `INSERT`-only DB grant for runtime role; `SELECT` via `audit_event_redacted` view (`Administration`). | `VERIFIED` (`TG-014`/`TG-018`/`TG-021`/`TG-025`) |
| **Information Disclosure** | Cross-tenant company/profile lookup; cross-owner duplicate oracle; raw CV download; raw `jobId` or PII in logs | A1 `401->403->409->404` (`REPEATABLE_READ`) & SQL joins; owner-scoped `profile_id` duplicate queries (`Resumes`); A2 zero raw CV download route; HMAC-SHA-256 opaque `<uuid>:<attempts>` `operationKey` with `allMatch` profile guard; NFR-08 redacted logs. | `VERIFIED` (`TG-018`–`TG-027`); full DAST/ASVS at `TG-048` |
| **Denial of Service** | Argon2id memory exhaustion; 12 MiB multipart flood; ZIP/PDF bombs; mid-body HTTP stall; infinite retries | 2-slot Argon2id semaphore; `3/min` upload limit + lazy multipart semaphore; 256-entry / 32 MiB / 100:1 ZIP bounds + 30s/64 MiB PDFBox/POI bounds; `sendAsync` + bounded reactive `BodySubscriber` + `future.get(timeout)`; 3-attempt cap. | `VERIFIED` (`TG-016`/`TG-023`–`TG-026`); load test at `TG-050` |
| **Elevation of Privilege / Prompt Injection** | Self-assigned admin role; CV embedded instructions, BiDi/control chars, or cross-skill coercion | Strict DTO allowlists + last-admin advisory lock (`Identity`); CV treated strictly as untrusted nonce-delimited data, zero tool calling, Stage 1 injection gate + Stage 2 strict closed-object JSON, ISO-control/FORMAT/surrogate rejection, token-boundary & coherent `SKILL` checks, verbatim code-point offset resolution (`Resumes`). | `VERIFIED` (`TG-016`/`TG-024`/`TG-026`/`TG-027`); adversarial suite at `TG-048` |

---

## 16. Technology Stack Matrix (V2.1 — Synced to `TG-027`)

| Layer | Technology | Role | Status |
|---|---|---|---|
| Backend Runtime | Java 21 + Spring Boot `3.5.16` + Spring Security + BouncyCastle `1.87` | 7-module Modular Monolith + bounded workers | `VERIFIED` (`TG-012`–`TG-027`) |
| Frontend | React `18.3.1` + TypeScript `5.8.3` + Vite `6.4.1` + Tailwind CSS `3.4.17` | Accessible WCAG 2.2 AA responsive SPA (Figma `v0.2.0`) | `PARTIALLY_VERIFIED` (`P1-P3`, `C1-C4`, `C7`, `R1-R5`, `A1-A3` `VERIFIED`; `C5`/`C6`/`A4` `PLANNED` `TG-029`–`TG-036`) |
| Primary DB / Search / Vectors | PostgreSQL 18 (`pgvector/pgvector:pg18`, `pgvector` `0.8.7`, GIN FTS) + Flyway `11.20.3` (`V1`–`V9`) | OLTP, FTS, exact cosine retrieval, durable jobs/outbox/ledger | `VERIFIED` (`V1`–`V9`; HNSW/GIN `V10` `PLANNED TG-047`) |
| Document Parsing & Stage 1/2 | Apache PDFBox `3.0.8` + Apache POI OOXML `5.5.1` + Quality Gate + Strict JSON & Offset Validator | Local Stage 1 parsing/screening/dedup + Stage 2 structured output validation | `VERIFIED` (`TG-024`–`TG-028`) |
| Async & Cache | RabbitMQ `4.4.2-alpine` (Retry/DLQ + `V9` Outbox) + Redis `7.4.2-alpine` | Phase 7 reliability & scoped cache/embedding deduplication | `VERIFIED` (`TG-044`–`TG-046`) |
| Private Storage & Revocation | Local Private Volume (`0700`/`0600`) + HMAC Journal (Optional Supabase S3 `TG-053`) | Immutable UUID object store + crash-safe tombstone replay | `VERIFIED` (`TG-023`) / `OPTIONAL` (`TG-053`) |
| AI Provider & Budget Guard | Mock AI Adapter (default `USD 0.00`) + Gated OpenAI Adapter (`USD 20.00` cap via `CR-002`/`V8`) | Tiered Level 0–3 extraction & embeddings + fail-closed budget enforcement | `VERIFIED` (`TG-026`, `CR-002` `V8`, `TG-029` ledger) / `OPTIONAL` (paid OpenAI) |
| Security, Formatting & Testing | JUnit 5, Live PostgreSQL/RabbitMQ/Redis IT, Vitest `3.2.4`, Prettier + `prettier-plugin-java`, Gitleaks `8.30.1`, Trivy `0.76.2`, OWASP ZAP, k6 | Automated verification, `SEC-STD-001` gates, zero-warning CI, DAST, container & load testing | `VERIFIED` (`TG-017`–`TG-046`) / `PLANNED` (`TG-048`–`TG-050`) |
| Packaging & Observability | Docker Compose, Nginx, GitHub Actions, Prometheus, Grafana | Reproducible local deployment, CI gates, redacted metrics | `VERIFIED` (`TG-015`/`TG-017`/`TG-044`–`TG-046`) / `PLANNED` (`TG-051`–`TG-054`) |

---

## 17. Baseline Architectural Trade-offs & Limits (`Pre-TG-047`)

1. **Single shared PostgreSQL database across 7 modules:** All seven feature modules store transactional, projection, outbox, and ledger tables in one PostgreSQL 18 instance. Write ownership is enforced per module with read-only cross-module joins/ports and zero cross-module table writes, but physical database isolation between modules does not exist.
2. **Runtime retrieval vs. offline evaluation models:** The Java runtime executes PostgreSQL Full-Text Search (`simple` dictionary + `ts_rank_cd`), `pgvector` cosine distance (`<=>`), and exact-rational Reciprocal Rank Fusion (`1/(60+rank)`). BM25 and TF-IDF ranking pipelines exist exclusively in the offline Python `eval/` suite for reproducible benchmarking and weight calibration.
3. **Fail-closed evidence highlighting on `normalizedText`:** Evidence spans resolve strictly as Unicode code-point intervals inside `normalizedText`, not PDF page bounding boxes. Quotes that match multiple locations ambiguously, overlap masked PII spans, or fall under local negation are rejected fail-closed.
4. **Process-scoped paid-retry halt combined with durable DB budget gates:** The automatic paid-retry circuit breaker triggered on uncertain provider settlement lives in JVM process memory (it resets on restart), while lifetime caps (`USD 20.00`), reservations, and settlement states are enforced durably in PostgreSQL (`project_budget`, `budget_envelope`, `cost_entry`).

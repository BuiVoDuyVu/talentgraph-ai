# TalentGraph AI — Enterprise Information Security Coding Standard

- **Document ID:** `SEC-STD-001` (`v1.0.0`, effective `2026-12-07` via [CR-002](../change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md))
- **Authority:** Product Owner **Bùi Võ Duy Vũ** · Technical Lead & Independent Reviewer **Antigravity**
- **Scope:** Mandatory secure coding, data protection, AI defense, and independent adversarial review baseline for all work from `CR-002` through `TG-058` across Backend (`backend/`), Frontend (`frontend/`), Database/Migrations (`db/migration/`), Infrastructure (`infra/`, `docker-compose.yml`), Scripts (`scripts/`), and CI (`.github/workflows/`).
- **Companion Frozen Baseline:** Extends without mutating frozen Phase 1 [SECURITY-PRIVACY-DESIGN.md](SECURITY-PRIVACY-DESIGN.md) (`TG-008`, SHA-256 pinned).
- **Compliance Alignment Notice:** This standard aligns engineering practices with **OWASP ASVS 5.0 Level 2**, **OWASP API Security Top 10 (2023)**, **OWASP Top 10 for LLM Applications (2025)**, **NIST SSDF (SP 800-218)**, **ISO/IEC 25010:2023**, and **ISO/IEC 27001:2022 Annex A.8**. It is a verifiable engineering benchmark and does **not** constitute formal external audit certification.

---

## 1. Security Priority & Fail-Closed Principle

Engineering priority order (non-negotiable):
**Correctness & Information Security > Product Quality > AI Accuracy & Fairness > Reliability > Scalability > Cost Optimization > Development Speed.**

Every control MUST **fail closed**:
- Unknown or ambiguous authorization, missing live session/profile state, missing encryption/HMAC keys in non-local profiles, unreadable database/journal state, malformed AI output, or unverified budget headroom MUST deny the operation rather than fall back permissively.
- All profile checks for local/dev fallbacks MUST use **`allMatch`** over effective Spring profiles (`active.length > 0 ? active : defaultProfiles`) against `Set.of("local", "test", "postgres-it")` — never `anyMatch` (`Profiles.of(...)`) which fails open on mixed profiles such as `prod,test`.

---

## 2. Java 21 / Spring Boot / Spring Security Rules

| Control Area | Standard Alignment | Mandatory Coding Rule |
|---|---|---|
| **Authentication & Session Integrity** | ASVS 5.0 V2/V3, API2 | Preserve Argon2id v19 (`64 MiB`, 3 iterations, parallelism 1, 2-slot semaphore returning `503` when saturated), pinned local Ed25519 JWTs (`15m`, known `kid`, no JWT header key lookup), single-use SHA-256 refresh cookies (`HttpOnly`, `SameSite=Strict`, `Secure` outside explicit loopback local-http mode), exact `Origin`/`Referer` enforcement, empty-body refresh, and account `session_epoch` bump on replay. |
| **Authorization & A1 Non-Disclosure** | ASVS 5.0 V4, API1, API5 | Register every endpoint explicitly in `RoutePolicy` (deny-by-default). Enforce strict A1 ordering: **`401` (invalid/revoked/disabled identity) -> `403` (wrong role) -> `409 INVALID_STATE` (missing live profile under `Self`) -> `404 NOT_FOUND` (absent, foreign, revoked, opted-out, or suppressed target)**. Bind tenant/company/owner scope in SQL `WHERE`/`JOIN` predicates; never fetch-then-filter in memory. |
| **Input Validation & Mass Assignment** | ASVS 5.0 V5, API3 | Use strict Java `record` DTOs rejecting unknown JSON fields, extra query parameters (`ContractValidation.requireOnlyQueryParams`), ISO control characters (`Character.isISOControl`), Unicode format/BiDi chars (`Character.FORMAT`), lone surrogates, and untrimmed text. Derive actor ID, role, ownership, company scope, audit action, prices, and model metadata exclusively server-side. |
| **File Parsing, XXE, ZIP-Bomb & SSRF** | ASVS 5.0 V5/V12, API4 | Allowlist PDF/DOCX only; validate magic bytes, MIME, size (`1..10 MiB`), signed synthetic manifest, lazy multipart semaphore, ZIP bounds (`<=256` entries, `<=8 MiB`/entry, `<=32 MiB` total, `<=100:1` ratio), PDF bounds (`<=100` pages, `<=20,000` objects, active content/macros/DTD/XXE disabled), parser wall-time (`<=30s`) and buffer (`<=64 MiB`). Never construct filesystem paths from client filenames; use opaque UUID object locators. Outbound provider HTTP calls must use pinned HTTPS base URLs (`http` loopback allowed strictly when all active profiles are test profiles), `sendAsync` + bounded reactive `BodySubscriber` + hard `future.get(timeoutMs)`. |
| **Error Handling & HTTP Security Headers** | ASVS 5.0 V7/V14, API8 | Map all exceptions centrally via `GlobalExceptionHandler` returning structured error envelopes with `correlationId` and safe fixed error codes — never return raw exception messages, SQL errors, parser stack traces, or internal paths. All protected reads and errors MUST carry single `Cache-Control: no-store`. Never expose raw CV download endpoints (`A2`). |
| **Concurrency & Transaction Boundaries** | ASVS 5.0 V1, ISO 25010 | Never hold SQL transactions open across external HTTP calls, Argon2id hashing, or heavy file parsing. Acquire row locks strictly in `TG-005` canonical order (`account -> session -> profile -> resume -> processing_job -> cv_screening_result`, and `project_budget -> budget_envelope`). Use `FOR UPDATE SKIP LOCKED`, `clock_timestamp()` leases, and `generation` + `source_revision` fencing on worker publication. Use `REPEATABLE_READ` read-only transactions when multi-table A1 consistency is required. |

---

## 3. PostgreSQL 18 / `pgvector` / Flyway Rules

| Control Area | Standard Alignment | Mandatory Coding Rule |
|---|---|---|
| **SQL Injection Prevention** | ASVS 5.0 V5.3, ISO 27001 A.8.28 | Use exclusively parameterized JDBC/Spring queries (`?` placeholders or typed bind parameters). Zero string concatenation of caller-controlled or model-controlled values into SQL statements. Dynamic identifiers are permitted only in vetted DDL migration scripts using PostgreSQL `format('%I', ...)`. |
| **Least-Privilege Database Roles** | ASVS 5.0 V4/V14, ISO 27001 A.8.2 | Separate schema owner/Flyway migrator (`talentgraph_migrator`) from application runtime role (`talentgraph_app`). Revoke `PUBLIC` schema privileges. Runtime role MUST NEVER hold DDL, `TRUNCATE`, superuser, or table ownership privileges. Base `audit_event` grants `INSERT` only to runtime; reads use `audit_event_redacted` (`security_invoker = false`) gated by `Admin` authorization. |
| **Forward-Only Immutable Migrations** | NIST SSDF PW.7, ISO 25010 | Applied Flyway migrations (`V1`–`V7`, and `V8+` once applied) are strictly **immutable**. Schema, constraint, or index evolutions MUST be delivered as new forward-only numbered migrations (`V8__...`, `V9__...`) validated against live PostgreSQL 18 in `PostgresSchemaAndFlywayIT`. |
| **Privacy Isolation & D1/D2 Erasure** | ASVS 5.0 V8, `TG-005`/`TG-008` | Scope all duplicate detection (`content_digest`, `normalized_text_sha256`, `simhash64`), extraction reads, and profile projections strictly by `profile_id`. Never join across different candidate profiles in duplicate checks. Every derived table (including `cv_screening_result`, `extraction`, `search_document`, `embedding`) MUST be integrated into synchronous visibility revocation, HMAC revocation journal tombstones, and durable D1/D2 cleanup purging. |

---

## 4. React 18 / TypeScript / Vite Frontend Rules

| Control Area | Standard Alignment | Mandatory Coding Rule |
|---|---|---|
| **XSS & Safe DOM Rendering** | ASVS 5.0 V5.3, OWASP Web | Strict TypeScript (`strict: true`, zero `any`, zero `@ts-ignore`). Render all API and CV-extracted strings strictly as React text nodes. **Forbid** `dangerouslySetInnerHTML`, `innerHTML`, `outerHTML`, `document.write`, `eval`, `new Function`, and unsanitized `javascript:` URLs. |
| **Token & Client Storage Hygiene** | ASVS 5.0 V3/V8 | Store access JWTs strictly in volatile JavaScript/Worker memory. **Forbid** `localStorage`, `sessionStorage`, `indexedDB`, and `document.cookie` across non-test frontend sources (enforced automatically by `TG-025..027/verify.py`). |
| **Zero Raw CV Exposure & Span Integrity** | `TG-008` A2, `TG-010` | Never render raw CV download buttons, blob URLs, or unvalidated offsets. Validate incoming evidence spans at runtime (`path === "/text"`, non-negative integers `start < end`), preserve original server array indices when constructing `evidencePath`, and never synthesize missing spans. |
| **Async Race Safety & Accessibility** | WCAG 2.2 AA, ISO 25010 | Guard every async fetch, save, and reload against out-of-order responses and cross-entity navigation using isolated sequence refs (`seqRef`, `reloadSeqRef`). Isolate per-row busy spinners, prevent conflict+refresh deadlocks, never use `outline-none`, preserve `:focus-visible` rings, manage focus restoration on inspector/modal close, and verify responsive layouts (`1440x960` and `390x844`). |

---

## 5. AI / LLM & Two-Stage CV Pipeline Defense Rules

| Control Area | Standard Alignment | Mandatory Coding Rule |
|---|---|---|
| **Prompt Injection & Untrusted Data** | OWASP LLM01, LLM06 | Treat all CV text strictly as untrusted data enclosed in per-request cryptorandom delimiters (`64-bit SecureRandom` nonce). Disable provider tool/function calling completely (`tools = none`, reject any `tool_calls`/`function_call` in responses). |
| **Stage 1 Gate Before Stage 2 AI** | `ADR-014`, `ADR-015`, `FR-30` | Execute deterministic local Stage 1 CV Quality Gate (`USD 0.00`) BEFORE any Stage 2 extraction or embedding call. Fail closed at service boundary unless `cv_screening_result.stage2_eligible = TRUE` (`VALID` or audited Admin `APPROVE_FOR_STAGE2`). |
| **Improper Output Handling & Evidence** | OWASP LLM05, `TG-007` | Bound raw provider JSON (`<= 32,768` UTF-8 bytes), reject duplicate JSON keys (root and nested), unknown properties, trailing tokens, ISO control/format/surrogate chars, untrimmed values, sensitive/protected attributes, and embedded instructions. Resolve quotes verbatim by Unicode code point (exact single match, overlapping-aware, zero mask intersection, token-interior boundaries for `C++`/`C#`/`Node.js`, coherent `SKILL` `value`/`originalTerm`). Server assigns all IDs and version metadata. |
| **Responsible AI & Fairness** | NIST AI RMF, `NFR-12` | Never use protected or sensitive attributes (gender, age, race/ethnicity, religion, health status, marital/family status) in prompts, features, or ranking. Never auto-reject candidates or auto-classify legitimate junior, multilingual, short, or scanned CVs as spam. Keep `UNKNOWN` distinct from `CONFIRMED_MISSING`. |
| **Cost Safety & Budget Fail-Closed** | `ADR-013`, `ADR-017`, `NFR-13` | Keep `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, and `OPENAI_API_KEY` empty by default (`USD 0.00`). Derive provider `operationKey` exclusively via domain-separated HMAC-SHA-256 (`<opaqueUuid>:<attempts>`) — never expose raw `processing_job_id`. Enforce atomic budget reservations (`project_budget -> budget_envelope`) under the **`USD 20.00`** lifetime hard cap (`CR-002` / `V8`). |

---

## 6. Secrets, Cryptography, NFR-08 Redacted Logging & Supply Chain

1. **Secrets & Environment Isolation (ASVS V6/V14, ISO 27001 A.8.24):**
   - Never commit real credentials, private keys, API keys, or personal emails (only synthetic `demo@example.invalid` is allowed in repo fixtures/tests).
   - Keep `.env` git-ignored; keep `.env.example` and `.env.docker.example` placeholder-only using `CHANGE_ME_LOCAL_*` prefixes. Reject blank or `CHANGE_ME_LOCAL_*` placeholders (after stripping whitespace) in all non-local profiles.
   - Use distinct cryptographic keys per domain label (JWT signing, fixture admission MAC, revocation journal MAC, owner pseudonym MAC, cursor MAC, audit pseudonym MAC, operation-key HMAC) and constant-time equality (`MessageDigest.isEqual`) for all MAC verification.
2. **NFR-08 Redacted Structured Telemetry (ISO 27001 A.8.15):**
   - Every HTTP request and background outcome log carries a server-generated UUID `correlationId` and bounded low-cardinality fields (`providerId`, `modelVersion` matching `[A-Za-z0-9._:-]{1,200}` else `redacted`, fixed safe reason code, latency bucket, status).
   - **Strictly forbidden in logs, traces, metrics, and error payloads:** passwords, `Authorization` headers, `Bearer` tokens, refresh cookies, raw CV text, filenames, storage object keys, raw `processing_job_id` in provider operation references, provider prompt/completion bodies, query strings, PII, SQL bind values, and arbitrary exception messages.
   - CI enforces automated sensitive-token log scanning AND a **zero-warning gate** (`r"\[WARNING\]|\bWARN\s|\bwarning:"`) on captured Maven unit and PostgreSQL IT logs.
3. **Supply Chain, Containers & Automated Scanners (NIST SSDF RV.1, ASVS V14):**
   - Run containers as non-root users; bind local ports to loopback `127.0.0.1` only; isolate PostgreSQL and private volumes on internal Docker bridge networks with `0700`/`0600` permissions.
   - Every task submission MUST pass: repository formatter (`npm.cmd run format:check`), TypeScript strict check, Vitest, Maven unit + live PostgreSQL 18 IT (`0` CI-regex warnings), task `verify.py` (6 frozen SHA-256 baselines, Markdown links, credential regex scan, acyclic 7-module DAG), `test_scheduler.py`, **Gitleaks (`0` findings)**, and **Trivy** container/config checks (`0` HIGH/CRITICAL in CI & `TG-048` full ASVS/ZAP audit).

---

## 7. Mandatory Adversarial Review Gate Checklist (`CR-002` → `TG-058`)

Every independent Antigravity adversarial review (`REVIEW-REPORT.md`) MUST explicitly verify and record pass/finding status across all 8 dimensions before issuing `REVIEW_PASS`:

1. **AuthN / AuthZ / A1 Ordering:** `401 -> 403 -> 409 -> 404`, tenant/owner SQL binding, `Cache-Control: no-store`, zero raw CV exposure (`A2`).
2. **Input / Parser / Injection Safety:** Strict DTO allowlists, extra query params rejected, parameterized SQL, ISO control / Unicode format / surrogate rejection, bounded parsing & HTTP timeouts.
3. **LLM / Pipeline Security:** Untrusted-data isolation, zero tools, Stage 1 eligibility gate, strict schema & code-point verification, HMAC opaque `operationKey`, zero sensitive attributes.
4. **Concurrency & Data Integrity:** `TG-005` lock ordering, `generation`/`lease`/`source_revision` fencing, no DB locks across I/O, forward-only immutable migrations, D1/D2 cleanup coverage.
5. **Budget & Fail-Closed Guards:** `allMatch` profile checks, `USD 20.00` ceiling (`V8` / `CR-002`), mock default (`USD 0.00`), atomic worst-case reservations (`TG-029`), uncertain-timeout hold retention.
6. **Frontend Security & Accessibility:** Zero `any`, zero HTML injection sinks, zero forbidden browser storage, async `seqRef` race guards, WCAG 2.2 AA contrast & focus management.
7. **NFR-08 Telemetry & Secret Hygiene:** Zero secret/PII leakage in logs/errors, correlated request probes, Gitleaks `0` findings, `0` CI-regex warnings.
8. **Code Quality & Test Integrity:** `AGENTS.md` SOLID/DRY/KISS compliance, single-purpose bounded functions, zero weakened assertions, full negative & concurrency coverage.

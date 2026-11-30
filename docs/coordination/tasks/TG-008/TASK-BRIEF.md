# TASK-BRIEF — TG-008: Security & Privacy Design

## 1. Task ID
`TG-008` — Security & Privacy Design (Phase 1, Milestone `M1.2 Technical Design`)

## 2. Brief Version
`v1.0.0` (2026-11-30)

> **Standing Authorization & Gate Continuity:** Antigravity has verified `TG-007` (`docs/architecture/AI-PIPELINE-DESIGN.md` `v0.2.0`, SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`) as **`REVIEW_PASS`** in `docs/coordination/tasks/TG-007/REVIEW-REPORT.md`. Under Product Owner **Bùi Võ Duy Vũ**'s standing authorization (`Autonomous Development — Demo Approval Only`, `2026-11-30`), Codex must: (1) close `TG-007` `v0.2.0` as delegated `ACCEPTED` (`7/58`, Phase 1 `7/10`, verifying exact SHA-256) across `TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md` summary line; and (2) immediately execute `TG-008` under this brief (`v1.0.0`, `USD 0` incremental cost) and submit `docs/security/SECURITY-PRIVACY-DESIGN.md` (`v0.1.0`) for Antigravity independent review (`READY_FOR_REVIEW`).

## 3. Objective
Produce a comprehensive, defense-in-depth Security & Privacy Design (`docs/security/SECURITY-PRIVACY-DESIGN.md`) closing every security, authentication, authorization, secret-management, synthetic-data enforcement, private storage, deletion/retention, out-of-snapshot backup re-revocation, audit/telemetry redaction, and AI-budget governance decision handed forward from `TG-001` through `TG-007`.

## 4. Business Context
TalentGraph AI handles synthetic candidate resumes, company recruitment workflows, private object storage, admin moderation, and a hard-capped USD 10 AI integration — and aims for Junior-or-stronger Software Engineering portfolio quality (`NFR-01`, `NFR-02`, `NFR-08`, `NFR-09`). Security starts at Phase 1/Phase 2 (`TG-016`), not only at Phase 7 hardening (`TG-048`). Unresolved gaps in refresh-token transport/CSRF, privileged account provisioning, synthetic-fixture technical verification, private storage revocation, retention windows, or backup restoration would lead to privilege escalation, real-CV exposure in a public demo, silent resurrection of deleted data after restore, or leaked API keys/PII.

## 5. Prerequisites
All upstream Phase 1 baselines are **ACCEPTED** (with `TG-007` `v0.2.0` passing Round 2 `REVIEW_PASS` and closing to `7/58` before `TG-008` authoring):
- `TG-001` (`v0.3.0`, historical `v0.2.0`): `docs/product/PRD.md`, `docs/product/MVP-SCOPE.md`, `docs/product/PRODUCT-ROADMAP.md`, `docs/product/BUDGET-POLICY.md`, `docs/product/ACCEPTANCE-LOG.md`
- `TG-002` (`v0.2.0`): `docs/requirements/SRS.md`, `docs/requirements/USER-STORIES.md`, `docs/requirements/ACCEPTANCE-SCENARIOS.md`
- `TG-003` (`v0.1.1`): `docs/requirements/BUSINESS-RULES.md`, `docs/requirements/USE-CASES.md`, `docs/requirements/STATE-TRANSITIONS.md`, `docs/requirements/PERMISSION-MATRIX.md`, `docs/requirements/REQUIREMENTS-TRACEABILITY.md`
- `TG-004` (`v0.1.0`): `docs/architecture/SYSTEM-ARCHITECTURE.md`, `docs/DECISION-LOG.md`
- `TG-005` (`v0.2.0`, SHA-256 `915ac48220183d6f56d9ceaeb5185fe4ec877c1317f82a062e149c2a9c59f378`): `docs/architecture/DATABASE-DESIGN.md` (`D1`, `D2`)
- `TG-006` (`v0.2.0`, SHA-256 `d1cf57a304cc0b259bf9fb71128278df1c5dde63284ac1aa09ea5ca4db684ebc`): `docs/api/API-CONTRACT.md` (`A1`, `A2`)
- `TG-007` (`v0.2.0`, SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`): `docs/architecture/AI-PIPELINE-DESIGN.md` (`P1`, `P2`)

## 6. Scope
Produce **one authoritative English specification** at `docs/security/SECURITY-PRIVACY-DESIGN.md` covering:
1. **STRIDE Threat Model & Trust Boundaries:**
   - Explicit trust boundaries (`Browser/React SPA` ↔ `Spring Security API` ↔ `PostgreSQL + pgvector` ↔ `Private Object Storage` ↔ `In-JVM Worker` ↔ `Optional Gated OpenAI Provider`) with concrete STRIDE threat table (`Spoofing`, `Tampering`, `Repudiation`, `Information Disclosure`, `Denial of Service`, `Elevation of Privilege`) mapping each threat to concrete controls, owning module, and verification task (`TG-016`–`TG-054`).
2. **Authentication, Password Policy, Session Lifecycle & CSRF (`FR-01`, `TG-005`/`TG-006` Handoff):**
   - Password hashing (`Argon2id` or `BCrypt` with concrete MVP cost parameters, min/max length `12..256` or justified MVP bounds, no truncation/trimming, generic `401`/`422` non-enumerating errors).
   - Access token (`15`-minute signed JWT or opaque token carrying `sub`, `sid`, `epoch`, `role`, `exp`; validated against `session.revoked_at`, `session.expires_at > clock_timestamp()`, `account.enabled`, and `account.session_epoch` per `TG-005` & `TG-006`!).
   - Refresh token transport & rotation: `HttpOnly`, `SameSite=Lax` (or `Strict`), `Path=/api/v1/auth/sessions/refresh`, `Secure` (enforced over TLS / `__Host-` prefix in HTTPS deployments; explicit localhost HTTP dev exception documented safely), single-use rotation with stored SHA-256 verifier digest (`session.verifier_digest`), reuse-detection family revocation (bumping `session_epoch` or revoking session chain), and explicit CSRF defense (`Origin`/`Referer` check + `SameSite` or double-submit token for cookie-authenticated refresh!).
   - Privileged account provisioning (`RECRUITER`, `ADMIN`): strictly offline/bootstrap/operator CLI or seeded synthetic fixtures — NEVER via `/api/v1/auth/registrations`; zero impersonation; admin cannot disable the last active admin or assign itself company membership.
3. **Authorization Matrix, Non-Disclosure (`A1`/`A2`) & Multi-Company Isolation (`NFR-01`):**
   - Server-side enforcement ordering matching `TG-006` `v0.2.0`: `401` (disabled/revoked/expired) → `403` (route role mismatch before target lookup) → `409 INVALID_STATE` (`Self` live-profile absence) → `404 NOT_FOUND` (missing/hidden/foreign/suppressed/opted-out/revoked IDs).
   - Multi-company recruiter isolation (`/companies/{companyId}/...`), defense against IDOR/mass assignment (`unknown fields rejected`, DTO allowlisting), `D1` application freeze & `D2` provenance isolation, and `A2` no raw CV download endpoint for any role.
   - Least-privilege PostgreSQL roles: runtime application DB role vs Flyway migration role, plus explicit **`INSERT`-only / append-only privilege on `audit_event`** (blocking `UPDATE`/`DELETE` from application runtime except authorized retention maintenance!).
4. **Controlled Synthetic-Data Enforcement (`SRS` Section 1 & `TG-006`/`TG-007` Handoff):**
   - Explicitly resolve the `SRS` requirement: *"A declaration alone is not a technical guarantee that a file is synthetic; TG-008 must finalize enforcement before deployment."*
   - Define distinct controls for **Local Dev Mode** (signed/allowlisted synthetic fixture manifest + clear synthetic watermark/provenance metadata + warning banner, prohibiting genuine CVs) vs **Optional Public Demo Mode (`TG-053`)** (strictly curated read-only/pre-seeded synthetic fixture selector or cryptographically signed fixture bundle allowlist — disabling arbitrary free-form file uploads from the public internet unless explicitly verified synthetic, plus zero production OpenAI API keys in any public deployment!).
5. **Private Object Storage & Upload Security (`FR-07`, `NFR-02`, `TG-005`–`TG-007`):**
   - Private bucket/volume isolated on internal Compose network; zero public buckets, zero presigned/public URLs handed to clients (`TG-006` line 9); opaque UUID object keys (never caller-supplied filenames or paths, zero path traversal); server-side streaming size cap (`10 MiB`), magic-byte/ZIP-bomb/XXE/parser isolation boundaries from `TG-007`, and advisory-lock staging orphan reaper (`TG-005` line 97).
6. **Data Retention, Deletion Propagation & Out-of-Snapshot Backup Re-Revocation (`FR-18`, `NFR-09`, `TG-005` Handoff):**
   - Concrete retention schedule table (zero indefinite retention by default per `SRS` Section 4) covering EVERY entity class:
     - Active candidate `profile` / `resume` / `extraction` / `profile_fact` / `search_document` / `embedding` (until owner deletion or inactivity policy)
     - Expired/revoked `session` rows (e.g., purge after `30 days` past expiry/revocation)
     - Completed `cleanup` receipts (e.g., retain minimized receipt for `90 days` post-completion, then purge)
     - Minimized purged `application` & `stage_event` history (`D1` read-only, e.g., `365 days` or scoped demo lifecycle)
     - `audit_event` redacted logs (e.g., `365 days`)
     - `cost_entry` financial records (retained for project lifetime / reconciliation window, decoupled from CV deletion)
     - Operational application logs (redacted, e.g., `30 days`)
     - Database/object backups (e.g., `14–30 days` rolling encrypted local backups).
   - **Out-of-Snapshot Revocation Log (`TG-005` lines 159, 199):** Concrete architecture for recording durable revocation tombstones (`(target_scope, target_id, revoked_at, owner_account_hash)`) in an append-only store **outside** the primary PostgreSQL snapshot, verifying log coverage through the recovery cutoff timestamp, replaying all post-snapshot revocations/deletions in maintenance mode **before** opening API traffic, and **failing closed** if revocation log integrity/coverage cannot be verified (handed to `TG-054`).
7. **Secrets Management, Key Rotation, Redacted Telemetry & Web Security Headers (`NFR-01`, `NFR-08`):**
   - Secret inventory & handling rules: DB credentials, JWT signing key (`HS256`/`RS256` or EdDSA with `kid` key rotation), private object storage credentials, `cost_entry.operation_key` HMAC key (`TG-007` line 381 — rotation strategy preserving stability across retry horizons!), and optional local OpenAI API key (runtime environment variable only, `.env` gitignored, `.env.example` placeholder-only, pre-commit/CI secret scanning at `TG-011`/`TG-017`).
   - Redacted structured logging & telemetry rules: mandatory `correlationId`, explicit allowlist/denylist prohibiting passwords, tokens, cookies, raw CV text, filenames, storage keys, provider prompts/outputs, and PII from logs, metrics, traces, and error envelopes.
   - HTTP security controls: rate limiting / admission throttling per route tier (`429 RATE_LIMITED` + `Retry-After` on auth, upload, search, general API), strict CORS allowlist (no `*` with credentials), `Cache-Control: no-store` on protected reads/errors, `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `Referrer-Policy`, `X-Frame-Options: DENY`, and `HSTS` under TLS (`TG-052`/`TG-053`).
8. **AI Budget & Operator Governance Controls (`FR-19`, `BUDGET-POLICY.md`):**
   - Hard enforcement boundary ensuring paid AI is OFF by default, zero public/UI budget mutation endpoints, offline/operator-only billing reconciliation & envelope approval workflow requiring explicit Product Owner sign-off, overage freeze recovery procedure, and residual risk disclosure (provider billing delay / alerts are NOT a hard cap).
9. **Traceability & Security Verification Plan (`NFR-01`, `NFR-02`, `NFR-08`, `NFR-09`, `FR-01`–`FR-20`):**
   - Map controls to `NFR-01`, `NFR-02`, `NFR-08`, `NFR-09`, `AC-01b`, `AC-02b`, `AC-03b`, `AC-06b`, `AC-07b`, `AC-08c`, `AC-09b`, `AC-12b`, `AC-16b`, `AC-17b`, `AC-18a/b`, `AC-19a..d`, and hand off executable negative security tests to `TG-016`–`TG-036`, `TG-048`, and `TG-054` (explicitly marking runtime verification as `NOT_VERIFIED`).

## 7. Out of Scope
- Writing Java Spring Security filters, Nginx configs, Dockerfiles, Flyway DDL, or automated tests (`TG-011`–`TG-054`).
- Initializing Git, installing software/scanners, configuring cloud KMS/IAM, or deploying to the internet (`TG-011`–`TG-053`).
- Modifying accepted `TG-001`–`TG-007` baseline specifications or exposing optional `FR-21`–`FR-23`.
- Purchasing paid security scanners, certificates, secrets managers, or spending any portion of the USD 10 cap.

## 8. Technical Requirements
1. **Zero Contradictions with `TG-003`–`TG-007`:** Every auth guard (`Public`, `Session`, `Refresh`, `Candidate`, `Self`, `Recruiter`, `Company`, `Eligible`, `Admin`), HTTP status (`401`/`403`/`404`/`409`/`429`), DB column (`session.verifier_digest`, `account.session_epoch`, `cleanup.owner_account_id`, `audit_event`, `cost_entry.operation_key`), and AI redaction/HMAC rule must align 1-to-1 with accepted `TG-005` `v0.2.0`, `TG-006` `v0.2.0`, and `TG-007` `v0.2.0`.
2. **Concrete Non-Vague Controls:** Avoid hand-wavy security slogans — specify exact algorithms, parameter defaults (e.g., Argon2id/BCrypt cost, token TTLs, retention durations, rate-limit buckets, cookie flags, DB role privileges), AND clearly separate **Phase 1 design defaults** from **unverified runtime checks (`NOT_VERIFIED`)**.
3. **Fail-Closed Everywhere Critical:** Revoked session, disabled account, missing synthetic verification, unverified backup revocation-log coverage, unverified AI tariff/reconciliation, or malformed JWT/CSRF must fail closed.
4. **Honest Residual Risks:** Explicitly document residual risks inherent to a local/free-tier synthetic portfolio (in-JVM parser CPU/heap sharing, delayed external provider billing, local machine physical access, single-node rate-limit state prior to Redis at `TG-046`).

## 9. Implementation Strategy
1. Close `TG-007` `v0.2.0` (`SHA-256 89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`) to delegated `ACCEPTED` (`7/58`, Phase 1 `7/10`) across `TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, and `PRODUCT-ROADMAP.md` summary line.
2. Audit all `TG-008` handoffs from `SRS.md`, `PERMISSION-MATRIX.md`, `SYSTEM-ARCHITECTURE.md`, `DATABASE-DESIGN.md` `v0.2.0`, `API-CONTRACT.md` `v0.2.0`, and `AI-PIPELINE-DESIGN.md` `v0.2.0`.
3. Author `docs/security/SECURITY-PRIVACY-DESIGN.md` (`TG-008 v0.1.0`, `IN_REVIEW`, English) covering all 9 scope areas completely and concisely.
4. Run a reproducible Python static & reference-model verification script checking: (a) upstream `TG-005`, `TG-006`, `TG-007` SHA-256 digests, (b) all local Markdown links/anchors resolve, (c) all 6 STRIDE categories + all 9 `TG-006` guards + all 21 `TG-005` entities/data classes covered in retention/access controls, (d) reference logic checks for session-epoch/refresh-reuse revocation, out-of-snapshot backup revocation replay (fail-closed on coverage gap!), and synthetic-fixture allowlist verification, (e) full negative `AC-*` & `NFR-01/02/08/09` traceability, and (f) zero real secrets/emails/credentials in the document.
5. Write `docs/coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md` with exact reproduction command, stdout, SHA-256 of `SECURITY-PRIVACY-DESIGN.md`, explicit `NOT_VERIFIED` runtime boundaries, and downstream handoffs (`TG-009`, `TG-011`, `TG-014`, `TG-016`–`TG-017`, `TG-048`, `TG-052`–`TG-054`).
6. Synchronize `WORKFLOW-STATUS.md` (`READY_FOR_REVIEW` for `TG-008 v0.1.0`), `TASK-BOARD.md` (`TG-008 IN_REVIEW`), `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md` (`USD 0`), `ACCEPTANCE-LOG.md` (`TG-008 v0.1.0 IN_REVIEW`), `KNOWLEDGE-BASE.md`, and `INTERVIEW-HANDBOOK.md` (`>= 4` Vietnamese Q&As with English technical terms).

## 10. Expected Deliverables
1. Closure of `TG-007` `v0.2.0` to `ACCEPTED` (`7/58`, Phase 1 `7/10`) matching verified SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`.
2. `docs/security/SECURITY-PRIVACY-DESIGN.md` (`TG-008 v0.1.0`, `IN_REVIEW`, English).
3. `docs/coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md` with reproducible verification script, stdout, SHA-256, `NOT_VERIFIED` runtime boundaries, and downstream handoffs.
4. Synchronized tracking & knowledge documents (`WORKFLOW-STATUS.md`, `TASK-BOARD.md`, `CHANGE-LOG.md`, `PROJECT-CONTEXT.md`, `BUDGET-TRACKER.md`, `ACCEPTANCE-LOG.md`, `KNOWLEDGE-BASE.md`, `INTERVIEW-HANDBOOK.md`).

## 11. File Ownership
- **Technical Lead / Independent Reviewer (Antigravity):** Owns writing ONLY `docs/coordination/tasks/TG-008/TASK-BRIEF.md` and `docs/coordination/tasks/TG-008/REVIEW-REPORT.md`. Read-only on all other files.
- **Implementation Engineer (Codex):** Owns writing `docs/security/SECURITY-PRIVACY-DESIGN.md`, `docs/coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md`, `docs/coordination/WORKFLOW-STATUS.md`, `docs/TASK-BOARD.md`, `docs/CHANGE-LOG.md`, `docs/PROJECT-CONTEXT.md`, `docs/BUDGET-TRACKER.md`, `docs/KNOWLEDGE-BASE.md`, `docs/INTERVIEW-HANDBOOK.md`, `docs/product/ACCEPTANCE-LOG.md`, and `docs/product/PRODUCT-ROADMAP.md` (progress summary line only).
- **Prohibited Changes:** Must NOT modify accepted `TG-001`–`TG-007` baseline specifications (`PRD.md`, `MVP-SCOPE.md`, `BUDGET-POLICY.md`, `docs/requirements/*`, `SYSTEM-ARCHITECTURE.md`, `DATABASE-DESIGN.md`, `API-CONTRACT.md`, `AI-PIPELINE-DESIGN.md`), historical archives, or prior `tasks/TG-005..TG-007/*` files. Must NOT create source code, `.git`, or infrastructure files.

## 12. Acceptance Criteria
1. **STRIDE Threat Model:** All 6 STRIDE categories mapped to concrete TalentGraph AI attack vectors, mitigations, residual risks, and verification milestones.
2. **Auth, Session & CSRF Precision:** Concrete password hashing, `15`-min access token, `HttpOnly`/`SameSite`/`Secure` refresh cookie with single-use rotation & reuse revocation, CSRF protection, `clock_timestamp()` + `session_epoch` enforcement, and non-public privileged provisioning (`RECRUITER`/`ADMIN`).
3. **Authorization, `A1`/`A2`, `D1`/`D2` & DB Least Privilege:** Exact status ordering (`401 → 403 → 409 → 404`), multi-company isolation, `INSERT`-only app privilege on `audit_event`, and zero raw CV download.
4. **Synthetic-Data Technical Enforcement:** Concrete separation of local dev vs optional public demo mode (`TG-053`) proving declaration alone is not relied upon, with zero production AI keys in public demo.
5. **Retention & Out-of-Snapshot Backup Re-Revocation:** Finite retention schedule covering all data/log/backup classes (no indefinite defaults) plus concrete out-of-snapshot revocation log & fail-closed restore replay protocol (`TG-054`).
6. **Secrets, Key Rotation & Redacted Telemetry:** Complete secret inventory (including JWT `kid` and `cost_entry` HMAC key rotation across retry horizons), strict log allowlist/denylist, rate limiting, CORS, and HTTP security headers.
7. **AI Budget Governance & Traceability:** Fail-closed offline/operator reconciliation boundary (`BUDGET-POLICY.md`), complete `NFR-01/02/08/09` + negative `AC-*` traceability, reproducible Python verification passing, `USD 0` spend, and honest `NOT_VERIFIED` runtime labeling.

## 13. Testing Requirements
Since `TG-008` is a Phase 1 design task:
- **Static & Reference-Model Verification (Required now via reproducible Python script):**
  - Verify upstream `TG-005`, `TG-006`, `TG-007` SHA-256 digests and all local Markdown links/anchors.
  - Verify all 6 STRIDE categories, all 9 `TG-006` guards, all negative security `AC-*` scenarios (`AC-01b`, `AC-02b`, `AC-03b`, `AC-06b`, `AC-07b`, `AC-08c`, `AC-09b`, `AC-12b`, `AC-16b`, `AC-17b`, `AC-18a/b`, `AC-19a..d`), and `NFR-01/02/08/09` appear and trace cleanly.
  - Exercise reference Python models verifying: (a) refresh-token reuse triggers family/epoch revocation, (b) out-of-snapshot revocation log replays deletions newer than snapshot cutoff and fails closed when log coverage is incomplete, and (c) synthetic-fixture signature/allowlist check rejects unsigned uploads in public demo mode.
- **Deferred Runtime Verification (Handed to `TG-016`–`TG-054`):**
  - Explicitly mark Spring Security filter tests, Argon2id/BCrypt timings, CSRF/cookie browser tests, PostgreSQL `REVOKE UPDATE/DELETE` role checks, secret scanning CI, and backup-restore drills as `NOT_VERIFIED` at Phase 1.

## 14. Security Considerations
- Meta-requirement: `SECURITY-PRIVACY-DESIGN.md` itself must contain zero real secrets, real emails, real keys, or real CVs; use `.invalid` / placeholder tokens exclusively.
- Explicitly protect against self-disablement of the last admin, refresh token replay, IDOR across companies/candidates, prompt-injection/PII egress, zip bombs, and backup-restore resurrection of deleted subjects.

## 15. Budget Constraints
- **Hard Total Project Cap:** `USD 10.00` lifetime across all 58 tasks.
- **Approved Budget for `TG-008`:** `USD 0.00`.
- Zero paid security services, zero paid KMS/hosting, zero API calls.

## 16. Risks and Trade-offs
1. **Short-lived stateless JWT + DB session/epoch lookup vs pure stateless JWT:** Checking `session`/`account.session_epoch` per protected request adds a narrow indexed DB lookup (cacheable later in `TG-046` with explicit invalidation) in exchange for **instant** account disablement and sign-out revocation required by `TG-003` (`UC-01`, `UC-13`).
2. **`HttpOnly` refresh cookie + Bearer access token vs all-cookie auth:** Keeping access tokens in memory (`Bearer`) and refresh tokens in `HttpOnly; SameSite` cookies protects refresh tokens from XSS exfiltration while scoping CSRF strictly to the refresh endpoint (`Origin`/`SameSite`/CSRF check).
3. **Restricting public demo (`TG-053`) uploads to curated/signed synthetic fixtures:** Prevents real candidate CVs from ever being uploaded to a public portfolio demo (eliminating legal/GDPR/privacy liability) while preserving full arbitrary synthetic-fixture upload testing in local Docker Compose dev mode.
4. **External out-of-snapshot revocation log:** Adds operational complexity at `TG-054` backup/restore, but is strictly necessary so restoring an older PostgreSQL backup cannot resurrect a user who deleted their profile afterward (`TG-003` `TG3-BR-14` / `TG-005` line 159).

## 17. Knowledge Transfer Requirements
In `IMPLEMENTATION-REPORT.md` and `docs/INTERVIEW-HANDBOOK.md` (Vietnamese with English technical terms), Codex must explain clearly (separating **designed security controls** from **unmeasured runtime verification**):
1. **What & Why:** STRIDE threat model highlights, why security begins at Phase 1/2, and why synthetic-only technical enforcement matters.
2. **How:** Access/refresh token rotation + reuse detection + `session_epoch`, `401→403→409→404` non-disclosure ordering, `INSERT`-only `audit_event` DB role, and out-of-snapshot revocation replay.
3. **Trade-offs & Alternatives:** Stateful session check vs pure stateless JWT; `HttpOnly` refresh cookie vs `localStorage`; curated public demo fixtures vs open public uploads.
4. **Failure Modes:** Refresh token theft/replay, last-admin lockout, cross-company IDOR, backup restoring deleted profile, and HMAC key rotation during in-flight retries.
5. **Interview Q&A:** At least 4 concrete Junior-to-Mid security interview questions & answers grounded in `TG-008`.

## 18. Definition of Done
`TG-008` transitions to delegated `ACCEPTED` (`8/58`, Phase 1 `8/10`) under standing authorization ONLY when:
1. `TG-007` `v0.2.0` is formally closed as `ACCEPTED` (`7/58`) matching verified SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`.
2. Codex delivers `docs/security/SECURITY-PRIVACY-DESIGN.md`, `docs/coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md` with reproducible static/reference-model verification, and updated tracking/knowledge documents.
3. Antigravity completes independent review and records `REVIEW_PASS` (zero open `CRITICAL`/`HIGH` findings) in `docs/coordination/tasks/TG-008/REVIEW-REPORT.md`.
4. Codex records delegated technical acceptance referencing `REVIEW_PASS` + verified SHA-256 (never before `REVIEW_PASS`).

## 19. Authorization (`Standing Authorization Applied`)
Authorized under Product Owner **Bùi Võ Duy Vũ**'s standing authorization (`2026-11-30`, `Autonomous Development — Demo Approval Only`) at `USD 0` incremental cost with zero exception triggers. Next mandatory Product Owner stop remains the **`TG-010` Interactive Figma Prototype Demo Gate**.

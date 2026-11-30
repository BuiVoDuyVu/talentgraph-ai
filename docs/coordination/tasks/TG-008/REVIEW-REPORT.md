# REVIEW-REPORT — TG-008: Security & Privacy Design

## Review Metadata (Latest — Round 2)
- **Task ID:** `TG-008` — Security & Privacy Design (Phase 1, Milestone `M1.2 Technical Design`)
- **Review Round:** **Round 2 (Final)**
- **Date:** `2026-11-30`
- **Reviewer:** Antigravity (`Gemini 4 Hydrogen Extra` — Technical Lead & Independent Reviewer)
- **Reviewed Artifact:** `docs/security/SECURITY-PRIVACY-DESIGN.md` (`v0.2.0`, `IN_REVIEW`)
- **Reviewed SHA-256:** `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`
- **Supporting Handoff Checked:** `docs/coordination/WORKFLOW-STATUS.md`, `docs/coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md` (`v0.2.0`), `docs/product/ACCEPTANCE-LOG.md`
- **Verdict:** **`REVIEW_PASS`** (0 `CRITICAL`, 0 `HIGH`, 0 `MEDIUM`, 0 `LOW` open findings — all 5 Round 1 findings verified closed)

---

## Round 2 Independent Verification (`2026-11-30`)

### 1. Digest & Reproducible Script Verification
Independently executed `Get-FileHash` and the exact PowerShell/Python reproduction command embedded in `docs/coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md` (`v0.2.0`) on `Python 3.13.7`:
- **SHA-256 confirmed:** `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607` (exact match across `SECURITY-PRIVACY-DESIGN.md`, `IMPLEMENTATION-REPORT.md`, `WORKFLOW-STATUS.md`, and `ACCEPTANCE-LOG.md`).
- **Observed independent stdout (all PASS):**
  - `PASS upstream SHA-256 3/3` (`TG-005`, `TG-006`, `TG-007` accepted artifacts untouched)
  - `PASS local Markdown links and anchors 171`
  - `PASS STRIDE 6, guards 9, retention entities 21`
  - `PASS scenario rows 16, NFR rows 4, credential-pattern scan`
  - `PASS recognized refresh reuse revokes successor epoch`
  - `PASS typed replay actions 7/7`
  - `PASS journal replay, coverage, gap and MAC binding of all 8 fields including action_type and sequence`
  - `PASS signed resume allowlist, tamper and public multipart denial`
  - `PASS discovery opt-in requires verified owner-, profile- and content-bound provenance`
  - `PASS distinct accepted tasks 7/58`
- **Workspace & Budget Hygiene:** Confirmed `Test-Path ".git" == False`, zero source code/installs created, runtime checks explicitly marked `NOT_VERIFIED`, and `USD 0` incremental spend.

### 2. Round 1 Finding Closure Verification

| ID | Severity | Verification Against `SECURITY-PRIVACY-DESIGN.md` `v0.2.0` | Status |
|---|---|---|---|
| `TG8-F-001` | **HIGH** | Line 54 explicitly binds local dev `profile` provenance to an operator-signed manifest entry (release, candidate account ID, profile ID, canonical curated profile digest); unverified profiles fail closed with `422 INVALID_VALUE` on `discoveryOptIn=true`; edits outside verified content clear provenance/eligibility atomically; caller JSON `syntheticFixture:true` and filenames confer no provenance. Line 56 clarifies `TG-053` blocks multipart `POST /api/v1/resumes` at edge (`405`) and API (`403`), serves strictly pre-seeded data via existing `TG-006` routes, and defers any interactive fixture-selection endpoint to `TG-053` change control. Verified via Python model lines 197–212. | **CLOSED** |
| `TG8-F-002` | **HIGH** | Line 84 cryptographically binds all 8 canonical fields (`schema_version, sequence, action_type, target_scope, target_id, target_incarnation_or_min_epoch, revoked_at_utc, owner_account_hash_or_null`) with `prev_mac` via HMAC-SHA-256 over compact UTF-8 JSON. Line 86 defines startup and ambiguous-commit fencing/idempotent replay keeping `/ready` closed (`503`) on failure. Lines 88–96 map all 7 typed actions (`DELETE_PROFILE`, `DELETE_RESUME`, `OPT_OUT_PROFILE`, `SUPPRESS_JOB`, `DISABLE_ACCOUNT`, `DISABLE_COMPANY`, `REVOKE_MEMBERSHIP`). Verified via Python model lines 142–175 mutating all 8 fields including `action_type` and `sequence`. | **CLOSED** |
| `TG8-F-003` | **MEDIUM** | Line 26 mandates same-origin/schemeful same-site SPA and API for `SameSite=Strict` (Nginx proxy at `TG-052`/`TG-053`, Vite proxy or same-site localhost ports in dev; cross-site split hosting prohibited without redesign), enforces empty body + case-insensitive rejection of `application/x-www-form-urlencoded`, `multipart/form-data`, and `text/plain` on `/auth/sessions/refresh`. Line 117 explicitly specifies `Access-Control-Allow-Headers: Authorization, Content-Type, Idempotency-Key, If-Match, X-Profile-Id` and `Access-Control-Expose-Headers: ETag, Retry-After`. | **CLOSED** |
| `TG8-F-004` | **MEDIUM** | Line 48 specifies application-generated UUID for `audit_event.id` with plain `INSERT` (no `RETURNING`), `INSERT`-only on base `audit_event` for runtime role, and `SELECT` exclusively on owner-backed redacted view (`security_invoker = false`) for `GET /admin/audit-events`. Line 70 defines FK-safe disabled `account` purge order (prelock in `TG-005` order → purge owned `profile`/descendants with `D1` detachment → purge `membership` → purge disabled-account `session` rows → `cleanup.owner_account_id = NULL` → delete `account`). | **CLOSED** |
| `TG8-F-005` | **LOW** | Line 22 specifies immediate `503 TEMPORARILY_UNAVAILABLE` with `Retry-After` when both Argon2id hashing slots are occupied, before allocating hash memory or queuing servlet threads. Line 115 routes trusted internal loopback/ingress `/health` and `/ready` probes outside the public anonymous rate-limit bucket and key table (never via caller-supplied headers). | **CLOSED** |

### 3. Round 2 Quality Gate Decision & Handoff
- **Verdict:** **`REVIEW_PASS`** for `docs/security/SECURITY-PRIVACY-DESIGN.md` (`v0.2.0`, SHA-256 `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`).
- **Authorized Next Step (Standing Authorization):** Codex may close `TG-008 v0.2.0` as delegated **`ACCEPTED`** (`8/58`, Phase 1 `8/10`) verifying exact SHA-256 `ddd262ce94d2232dd361478f33c255725d623b36993a6b9ac31aa1a92ed0d607`, and immediately proceed to **`TG-009` (Architecture Decision Records)** per `docs/coordination/tasks/TG-009/TASK-BRIEF.md` (`v1.0.0`).
- **Next Mandatory Product Owner Pause:** **`TG-010` Interactive Figma Prototype Demo Gate** (unless an Exception Gate triggers earlier).
- **Budget Spent:** `USD 0` (`USD 10` lifetime cap untouched).

---

## Archive — Round 1 Review (`2026-11-30`, Superseded by Round 2)

### Review Metadata (Round 1)
- **Task ID:** `TG-008` — Security & Privacy Design (Phase 1, Milestone `M1.2 Technical Design`)
- **Review Round:** Round 1
- **Date:** `2026-11-30`
- **Reviewer:** Antigravity (`Gemini 4 Hydrogen Extra` — Technical Lead & Independent Reviewer)
- **Reviewed Artifact:** `docs/security/SECURITY-PRIVACY-DESIGN.md` (`v0.1.0`, `IN_REVIEW`)
- **Reviewed SHA-256:** `0e63f102b5e0c713017ccf29c1239192e4e8c64b49d147239266d6f3a1b081fc`
- **Supporting Handoff Checked:** `docs/coordination/WORKFLOW-STATUS.md`, `docs/coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md`, `docs/TASK-BOARD.md`, `docs/product/ACCEPTANCE-LOG.md`, `docs/product/PRODUCT-ROADMAP.md`, `docs/PROJECT-CONTEXT.md`, `docs/CHANGE-LOG.md`, `docs/BUDGET-TRACKER.md`, `docs/KNOWLEDGE-BASE.md`, `docs/INTERVIEW-HANDBOOK.md`
- **Verdict:** **`CHANGES_REQUESTED`** (2 `HIGH`, 2 `MEDIUM`, 1 `LOW`; 0 `CRITICAL`)

---

## 1. Gate & Independent Verification Summary

1. **Prior Task Closure (`TG-007`):** Verified that `TG-007 v0.2.0` (`docs/architecture/AI-PIPELINE-DESIGN.md`, SHA-256 `89aa690fd0a6455b3bab710044c7a77fb8e7d9fd78e180f7efc791d34259612b`) was accurately closed as delegated `ACCEPTED` (`7/58`, Phase 1 `7/10`) across `TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `PRODUCT-ROADMAP.md`, `PROJECT-CONTEXT.md`, and `CHANGE-LOG.md`.
2. **Independent Digest & Script Reproduction:** Executed `Get-FileHash` and the exact PowerShell/Python verification command from `TG-008/IMPLEMENTATION-REPORT.md` on `Python 3.13.7`:
   - `TG-008` SHA-256 confirmed: `0e63f102b5e0c713017ccf29c1239192e4e8c64b49d147239266d6f3a1b081fc`.
   - Upstream `TG-005`, `TG-006`, `TG-007` SHA-256 digests unchanged (`3/3 PASS`).
   - Local Markdown links & anchors (`171 PASS`), STRIDE categories (`6`), `TG-006` guards (`9`), `TG-005` retention entities (`21`), negative `AC-*` rows (`16`) & `NFR` rows (`4`), credential-pattern scan, and all 3 reference models passed.
   - Confirmed `Test-Path ".git" == False`, zero source code/installs, and `USD 0` incremental spend.
3. **Strengths Observed:** Strong defense-in-depth coverage across Argon2id + Ed25519 JWT + `session_epoch` checks, conservative single-use refresh reuse revocation, last-admin advisory lock, `401 → 403 → 409 → 404` non-disclosure ordering, private object storage & parser bounds, `cost_entry.operation_key` HMAC cutover quiescence, fail-closed budget governance, and honest `NOT_VERIFIED` runtime demarcation.

---

## 2. Findings (Round 1)

| ID | Severity | Area | Summary | Disposition Required |
|---|---|---|---|---|
| `TG8-F-001` | **HIGH** | Synthetic Admission (`profile` Provenance & `TG-053` Wire Boundary) | Design defines signed-manifest admission for resume uploads and blocks multipart upload in `TG-053` in favor of a "fixture selector", but (a) leaves unspecified how a **`profile`** acquires verified `synthetic_fixture` provenance in Local Dev (`TG-018`–`TG-022`, `TG-030`–`TG-036`) so `discoveryOptIn=true` can legally succeed, and (b) references a `TG-053` fixture-selector flow not present in accepted `TG-006` `API-CONTRACT.md`. | **MUST FIX** |
| `TG8-F-002` | **HIGH** | Out-of-Snapshot Revocation Journal Integrity | Canonical MAC'd tuple `(target_scope, target_id, revoked_at, owner_account_hash)` omits `sequence` and `action_type` even though opt-out, job suppression, and account/company/membership invalidations share the same journal with typed deny actions. | **MUST FIX** |
| `TG8-F-003` | **MEDIUM** | Cookie Topology, CSRF Content-Type & CORS Headers | (a) `SameSite=Strict` refresh cookie requires a same-origin or same-site deployment topology (breaks silently if `TG-053` uses cross-site split hosting) — invariant not stated; (b) "unsupported request types" on `/auth/sessions/refresh` does not name rejected form `Content-Type`s and empty-body check; (c) CORS omits required `TG-006` request headers (`Idempotency-Key`, `If-Match`, `X-Profile-Id`) and exposed response headers (`ETag`, `Retry-After`). | **MUST FIX** |
| `TG8-F-004` | **MEDIUM** | PostgreSQL `INSERT`-Only `audit_event` & `account` Purge FK Ordering | (a) PostgreSQL `INSERT ... RETURNING id` fails without `SELECT` on `audit_event`, yet `TG-006` admin endpoints return `auditId`; (b) `account` purge at 30 days disabled vs `session` retention up to 37 days post-sign-in + `UNIQUE canonical login` needs explicit FK/tombstone ordering to avoid constraint violations at `TG-014`. | **MUST FIX** |
| `TG8-F-005` | **LOW** | Hashing Pool Saturation & Health Probe Isolation | (a) Bounded Argon2id hashing pool (`2` concurrent) omits saturation response (`503 TEMPORARILY_UNAVAILABLE` + `Retry-After` / fail-fast queue cap to prevent thread starvation); (b) general `120/min` anonymous limiter + key-table capacity rejection does not carve out internal `/health` and `/ready` probes. | **SHOULD FIX** |

---

### Detailed Finding Analysis

#### `TG8-F-001` (`HIGH`) — Synthetic Admission Gap for `profile` Provenance and `TG-053` Wire Boundary
- **Location:** `docs/security/SECURITY-PRIVACY-DESIGN.md` lines 50–55 vs `docs/api/API-CONTRACT.md` lines 100, 142, 158 and `docs/architecture/DATABASE-DESIGN.md` line 66.
- **Problem:**
  1. Line 52 states *"Declaration and filename cannot set `synthetic_fixture`"* and defines HMAC-signed manifest verification for resume file bytes. However, `TG-006` line 142 (`POST /profile`, `PATCH /profile { discoveryOptIn: true }`) requires trusted fixture validation on the **`profile`** entity itself (`DATABASE-DESIGN.md` line 66: `synthetic_fixture` flag and `fixture provenance`) — and Phase 3 (`TG-018`, `TG-021`, `TG-022`) plus Phase 5 (`TG-030`) require eligible opted-in synthetic profiles even before or without a resume upload. `v0.1.0` does not specify how `profile.synthetic_fixture` and `fixture_provenance` are verified in Local Dev (e.g., seeded/curated synthetic candidate profiles loaded offline from the signed local fixture pack carry verified `fixture_provenance`; newly self-registered accounts in local dev start unverified and fail closed with `422 INVALID_VALUE` on `discoveryOptIn=true` until either seeded/bound via the operator-signed local synthetic fixture pack or backed by an admitted signed fixture resume — never by caller JSON `syntheticFixture: true` alone).
  2. Line 54 states for optional `TG-053` public demo: *"Publish only pre-seeded fixture IDs through a selector. Block public multipart ingestion at edge and API, including direct API calls."* Accepted `TG-006` `API-CONTRACT.md` has no fixture-selector HTTP endpoint (only multipart `POST /api/v1/resumes`). Without clarification, `TG-008` appears to invent an uncontracted endpoint.
- **Required Fix:**
  1. Explicitly define **both** `profile` and `resume` synthetic provenance verification in Local Dev Mode (including exact `422 INVALID_VALUE` fail-closed behavior when an unverified profile attempts `discoveryOptIn=true`, and how seeded/verified synthetic profiles in `TG-018`/`TG-021`/`TG-030`/`TG-037` obtain server-trusted provenance from the signed fixture manifest).
  2. Explicitly clarify the `TG-053` public demo wire boundary: in public demo mode, multipart `POST /api/v1/resumes` is blocked at edge and API (`403`/`405`), users interact strictly with pre-seeded verified synthetic profiles/resumes/extractions under the existing `TG-006` read/workflow endpoints, and any interactive fixture-selection endpoint is deferred to explicit `TG-053` API change control (never silently added outside `TG-006`).

#### `TG8-F-002` (`HIGH`) — Out-of-Snapshot Revocation Journal MAC Tuple Omits `sequence` and `action_type`
- **Location:** `docs/security/SECURITY-PRIVACY-DESIGN.md` lines 82, 84 and `TG-008/IMPLEMENTATION-REPORT.md` lines 127–150.
- **Problem:** Line 82 defines the keyed hash over *"prior record and canonical `(target_scope, target_id, revoked_at, owner_account_hash)`"*, then adds *"Include opt-out/suppression and security invalidations in the journal with typed, idempotent deny actions."* Because `sequence`, `action_type`, and target incarnation/epoch parameters are not explicitly inside the canonical MAC'd tuple, tampering with `action_type` (e.g., changing `DELETE_PROFILE` to `OPT_OUT_PROFILE`) or re-sequencing records is not cryptographically detected by the documented tuple. Furthermore, replay actions for non-deletion deny events (`OPT_OUT_PROFILE`, `SUPPRESS_JOB`, `DISABLE_ACCOUNT`, `DISABLE_COMPANY`, `REVOKE_MEMBERSHIP`) are not explicitly mapped to idempotent SQL mutations.
- **Required Fix:**
  1. Include the full canonical tuple inside the keyed hash chain: `MAC(key, prev_mac || canonical_utf8(schema_version, sequence, action_type, target_scope, target_id, target_incarnation_or_min_epoch, revoked_at_utc, owner_account_hash_or_null))`.
  2. Provide a compact typed-action replay table mapping each journal `action_type` (`DELETE_PROFILE`, `DELETE_RESUME`, `OPT_OUT_PROFILE`, `SUPPRESS_JOB`, `DISABLE_ACCOUNT`, `DISABLE_COMPANY`, `REVOKE_MEMBERSHIP`) to its exact idempotent DB/object/cache replay effect.
  3. Clarify crash-recovery reconciliation between journal append and SQL commit: on startup or ambiguous commit, automatically reconcile any committed-in-journal-but-uncommitted-in-DB deny record idempotently into PostgreSQL before opening `/ready`, keeping `/ready` closed (`503`) if reconciliation or chain verification fails.
  4. Update the Python reference simulation in `TG-008/IMPLEMENTATION-REPORT.md` so the journal chain binds `(sequence, action_type, target_scope, target_id, revoked_at, owner_account_hash)` and explicitly verifies that tampering with `action_type` fails closed.

#### `TG8-F-003` (`MEDIUM`) — `SameSite=Strict` Deployment Invariant, Refresh CSRF Check & CORS Headers
- **Location:** `docs/security/SECURITY-PRIVACY-DESIGN.md` lines 26 & 103.
- **Problem:**
  1. `SameSite=Strict` cookies are dropped by browsers on cross-site `fetch()` calls. Pairing `SameSite=Strict` with generic CORS wording without declaring a same-origin/same-site topology invariant creates a silent authentication failure risk if `TG-053` ever splits SPA and API onto distinct registrable domains.
  2. Line 26 says reject *"unsupported request types"* on refresh without explicitly banning HTML form `Content-Type`s (`application/x-www-form-urlencoded`, `multipart/form-data`, `text/plain`) and non-empty request bodies on `POST /api/v1/auth/sessions/refresh`.
  3. Line 103 omits the explicit CORS allow/expose header lists required by `TG-006`: `Access-Control-Allow-Headers` must include `Authorization`, `Content-Type`, `Idempotency-Key`, `If-Match`, `X-Profile-Id`, and **`Access-Control-Expose-Headers` must include `ETag`, `Retry-After`** (otherwise browser JS cannot read `ETag` for sequential `DELETE /profile/facts/{factId}` or `Retry-After` on `429`/`503`).
- **Required Fix:** State the same-origin/same-site deployment invariant for `SameSite=Strict` (Nginx reverse proxy at `TG-052`/`TG-053` or Vite proxy / `localhost` same-site dev; cross-site split hosting prohibited without explicit security redesign), specify the exact bodyless + non-form-`Content-Type` CSRF check on `/auth/sessions/refresh`, and list exact allowed/exposed CORS headers matching `TG-006`.

#### `TG8-F-004` (`MEDIUM`) — PostgreSQL `INSERT`-Only `audit_event` (`RETURNING`) & `account` Purge FK Ordering
- **Location:** `docs/security/SECURITY-PRIVACY-DESIGN.md` lines 48 & 68–70.
- **Problem:**
  1. Line 48 grants the runtime DB role `INSERT` only on `audit_event`, while `TG-006` moderation responses return `auditId: uuid`. In PostgreSQL, `INSERT ... RETURNING id` requires `SELECT` privilege on the target table and fails at runtime if omitted.
  2. Line 68 purges `account` login/digest at 30 days disabled while line 69 retains `session` rows for up to 30 days past their 7-day absolute expiry (37 days), without specifying whether `account` purge deletes disabled-account `session` rows first and deletes `account` (after detaching `cleanup.owner_account_id`) OR keeps a tombstoned non-personal `account` row with an opaque unique placeholder login and `NULL` password digest until all child sessions expire.
- **Required Fix:**
  1. Specify explicitly that `audit_event.id` is application-generated (UUID) and inserted without `RETURNING` so the runtime role truly needs `INSERT` only on base table `audit_event` (zero `SELECT`/`UPDATE`/`DELETE`/`TRUNCATE` on base table) plus `SELECT` exclusively on an owner-backed redacted view (`security_invoker = false`) for `GET /admin/audit-events`.
  2. Specify exact FK-safe purge order for disabled `account` retirement: purge owned `profile` (and descendants), purge `membership`, purge expired/disabled-account `session` rows (already permanently invalidated by `session_epoch` bump), detach `cleanup.owner_account_id = NULL`, and either delete the `account` row or tombstone `login` to a unique opaque token with `password_digest = NULL` (consistent with `DATABASE-DESIGN.md` `NOT NULL`/`UNIQUE` constraints at `TG-014`).

#### `TG8-F-005` (`LOW`) — Hashing Pool Saturation & Internal Probe Rate-Limit Isolation
- **Location:** `docs/security/SECURITY-PRIVACY-DESIGN.md` lines 22 & 101.
- **Problem:**
  1. Line 22 limits Argon2id hashing to `2` concurrent slots without specifying behavior when saturated.
  2. Line 101 limits general API to `120/min` and rejects new keys at capacity without isolating internal `/health` and `/ready` probes from anonymous bucket exhaustion.
- **Required Fix:** Specify bounded fail-fast behavior when the 2-slot hashing pool is saturated (short bounded wait or immediate `503 TEMPORARILY_UNAVAILABLE` with `Retry-After` so servlet threads stay available), and exempt internal loopback/ingress liveness & readiness checks (`GET /api/v1/health`, `GET /api/v1/ready`) from public anonymous rate-limit buckets.

---

## 3. Round 1 Disposition & Next Step
- **Verdict:** **`CHANGES_REQUESTED`** (`TG-008` remains `IN_REVIEW`; do NOT mark `TG-008` `ACCEPTED` yet).
- **Required Action for Codex (Autonomous Fix Loop — Round 1 of max 3):**
  1. Revise `docs/security/SECURITY-PRIVACY-DESIGN.md` to **`v0.2.0`** resolving `TG8-F-001` through `TG8-F-005` cleanly with zero regressions to upstream `TG-001`–`TG-007` baselines.
  2. Update the reproducible Python verification script in `docs/coordination/tasks/TG-008/IMPLEMENTATION-REPORT.md` to also verify: (a) `action_type` tamper detection in the out-of-snapshot revocation journal chain, and (b) fail-closed `discoveryOptIn=true` rejection for unverified candidate profiles vs verified synthetic provenance. Re-run and paste exact stdout + new `v0.2.0` SHA-256.
  3. Update `WORKFLOW-STATUS.md` (`READY_FOR_REVIEW` for `TG-008 v0.2.0` with exact SHA-256), `CHANGE-LOG.md`, `ACCEPTANCE-LOG.md` (`CHANGES_REQUESTED` on `v0.1.0`, `IN_REVIEW` on `v0.2.0`), `KNOWLEDGE-BASE.md` / `INTERVIEW-HANDBOOK.md` if needed, and stop at `READY_FOR_REVIEW` for Antigravity Round 2 verification.
- **Budget Spent:** `USD 0` (`USD 10` lifetime cap untouched).
- **Exception Gate Triggered:** None.

# Implementation Report — TG-018: Candidate & Recruiter Profiles, Fact Provenance (D2), Privacy & Minimal Admin Account Controls

`TG-018 · v0.2.0 · ACCEPTED · 2026-12-01`

## 1. Execution Context & Governance
- **Branch:** `feature/TG-018-profiles-admin-controls` (branched from accepted `TG-017` commit `8de105aabf1c3b74196f05de29e4ff683c3f0450`).
- **Execution Authority:** Standing roadmap approval (`Full Autonomous Development — Final Acceptance Only`) + Product Owner **Option 2** temporary implementation delegation (`docs/DECISION-LOG.md`, `2026-12-01 21:12 +07:00`) while Codex is on weekly ChatGPT Plus cooldown (`resetTime = 2026-12-07T00:49:00+07:00`).
- **Independent Adversarial Review:** Performed by isolated read-only `research` subagent (`1f3cf828-a107-4a57-a63d-e51381f2e119`). Round 1 identified 14 findings (`2 CRITICAL`, `5 HIGH`, `6 MEDIUM`, `1 LOW`); all 14 findings plus 2 Round 2 polish items were remediated in `v0.2.0`, earning `REVIEW_PASS` (`0` open `CRITICAL`/`HIGH`/`MEDIUM`).
- **Recorded Spend:** `USD 0.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`).

## 2. Delivered Scope

### 2.1 Backend (`identity`, `shared`, `discovery`, `profiles`, `administration`)
- **Identity Port & Commit-Time Authority (`AccountModerationPort`, `AuthenticatedPrincipal`, `ActorView`, `ActorRole`):**
  - Exposes `requireLiveUnderLock(AuthenticatedPrincipal, boolean exclusiveAccountLock)` locking `account -> session` in `TG-005` canonical order and verifying `account.enabled`, `account.role`, `account.session_epoch`, `session.revoked_at IS NULL`, `session.epoch_at_issue`, and `session.expires_at > clock_timestamp()` after lock acquisition.
  - Exposes `toggleEnabled(AuthenticatedPrincipal actor, UUID targetAccountId, boolean enabled, long expectedSessionEpoch)` serialized under `pg_advisory_xact_lock(840016)`, locking actor and target accounts in deterministic UUID order, verifying caller authority before target lookup (`401` before `404`/`409`), enforcing `expectedSessionEpoch` (`409 REVISION_CONFLICT`), same-state protection (`409 INVALID_STATE`), last-enabled-admin protection (`409 INVALID_STATE`), and atomic epoch bump.
- **Shared API & HMAC Cursor (`KeysetCursor`, `PageResponse`, `ContractValidation`):**
  - HMAC-SHA-256 opaque base64url cursors (max `2048` chars, constant-time MAC compare) bound to `(callerScope, route, filtersHash, sort, rankingVersion)`; explicit empty/blank cursors return `400 INVALID_CURSOR`.
  - Strict JSON unknown-field rejection (`requireOnlyFields`), GET query-parameter allowlist + single-value check (`requireOnlyQueryParams`), safe JSON integer ceiling (`9_007_199_254_740_991L`) for revisions and quoted `If-Match` headers, untrimmed exact enum validation (`requireEnum`), and bounded UTC instant parsing (`[1970-01-01T00:00:00Z, 9999-12-31T23:59:59.999999Z]`).
- **Profiles Module (`ProfileController`, `ProfileService`, `SyntheticProfileProvenance`, `DiscoveryProjectionPort`):**
  - Implemented all 6 `TG-006 v0.2.0` profile & fact routes (`POST/GET/PATCH /api/v1/profile`, `POST /api/v1/profile/facts`, `PUT/DELETE /api/v1/profile/facts/{factId}`) with quoted `ETag: "<revision>"` (including on `204` delete) and `Cache-Control: no-store`.
  - `GET /api/v1/profile` uses `Isolation.REPEATABLE_READ` for atomic `profile` + `profile_fact` snapshots.
  - `POST /api/v1/profile` locks the account exclusively, blocks revoking profiles and pending `PROFILE` cleanups (`409 INVALID_STATE`), and never trusts client `syntheticFixture: true` declarations.
  - `SyntheticProfileProvenance` binds curated offline-seeded synthetic profiles with HMAC-SHA-256 over canonical JSON arrays. Any metadata edit or explicit opt-out clears verification/opt-in and synchronously deletes `search_document` (cascading `embedding`) in the same transaction.
  - Full `D2` provenance rules: strict `TG-006`/`TG-007` JSON Pointer validation (`^/suggestions/(0|[1-9][0-9]*)/evidence/(0|[1-9][0-9]*)$`) under `account -> session -> profile -> resume -> processing_job -> extraction -> profile_fact` locks, verifying `extraction.source_revision = resume.source_revision`, `A1` `404`-before-`409`/`422` ordering on `PUT`, `MANUAL`-only `CONFIRMED_MISSING`, duplicate skill `409 INTENT_CONFLICT`, and explicit `KEEP_INDEPENDENTLY` provenance clearing.
- **Administration Module (`AdministrationController`, `AdministrationService`, `AuditTrailService`):**
  - Implemented `GET /api/v1/admin/moderation/accounts`, `PATCH /api/v1/admin/accounts/{accountId}`, and `GET /api/v1/admin/audit-events`.
  - Plain `INSERT INTO audit_event` (no `RETURNING`, `Propagation.MANDATORY`) rolls back the account moderation transaction atomically on audit failure.
  - Redacted reads exclusively query `audit_event_redacted` with `[from, to)` validation and HMAC keyset cursors, exposing zero raw logins, free-text reasons, or internal actor IDs.

### 2.2 Frontend (`C2`, `A1`/`A3`, Recruiter Context)
- `frontend/src/lib/api/index.ts` & `AuthProvider.tsx`: Added `apiFetchWithMeta` / `authedFetchWithMeta` preserving server `ETag` and `X-Correlation-Id` even on `204`, acquiring/renewing Bearer tokens in-memory only (`0` browser storage tokens), and redirecting to `/auth` on persistent `401`.
- `CandidateProfileWorkspace.tsx`: Full `C2` profile CRUD, privacy opt-in toggle with `422` unverified feedback, `D2` `KEEP_INDEPENDENTLY` conversion, server `ETag` → `If-Match` forwarding across sequential deletes, `409` reload recovery, `Retry` error card, accessible `noValidate` + `aria-invalid`/`aria-describedby` field errors using `text-error-text`, and `TechnicalDetailsDrawer`.
- `AdminModerationWorkspace.tsx`: Account moderation table with `ReasonCode` selection, `expectedSessionEpoch` conflict handling, independent account & audit cursor pagination, audit filters (`action`, `targetToken`, `from`, `to`), `aria-busy` loading / Retry error / post-200 empty states, `scope="col"`, per-row `aria-label`, and `auditId` in `TechnicalDetailsDrawer`.
- `WorkspaceRoutes.tsx`: Authenticated Recruiter actor identity context view on `/recruiter` ahead of `TG-019`.

## 3. Verification Evidence (`v0.2.0`)
- **Backend Unit & MockMvc (Java 21, offline Maven):** `35/35` PASS (`0` failures, `0` skipped), including `KeysetCursorAndValidationTest` and `ProfileEvidencePointerTest`.
- **Backend Live PostgreSQL 18 (`postgres-it`, `talentgraph_test`):** `14/14` PASS (`0` failures, `0` skipped) across `PostgresSchemaAndFlywayIT` (`4/4`), `AuthAndRbacIT` (`7/7`), and `ProfilesAndAdminIT` (`3/3` covering privacy/provenance/opt-out sync delete, `D2` TG-007 JSON Pointer + `source_revision` + `A1` `404` + sequential `If-Match` deletes, admin moderation + HMAC cursors + `[from, to)` bounds + concurrent last-admin race + revoked-admin lock rejection + transactional audit rollback).
- **Frontend:** `npm.cmd run typecheck` PASS, `npm.cmd test` (`39/39` Vitest PASS), `npm.cmd run build` PASS.
- **Security & Governance:** `python -I -B docs/coordination/tasks/TG-018/verify.py` PASS (`18/58`, `6/6` frozen baselines, `4/4` archive, `0` secrets, `0` browser storage tokens), `gitleaks git . --config .gitleaks.toml --redact --no-banner` PASS (`0` leaks), `docker compose --env-file .env.docker.example config --quiet` PASS.

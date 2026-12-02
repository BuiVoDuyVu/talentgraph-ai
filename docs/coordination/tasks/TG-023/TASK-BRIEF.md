# TASK-BRIEF — TG-023: Resume Upload, Private Local Object Storage, Revocation Journal & Cleanup Receipts

## 1. Task ID & Version
- **Task ID:** `TG-023` — Resume Upload & Storage (Phase 4, Milestone `M4.1 Document Ingestion`)
- **Brief Version:** `v1.0.0` (`2026-12-02`)
- **Authorization:** Standing roadmap authorization under **`Full Autonomous Development — Final Acceptance Only`** + Product Owner Option 2 temporary implementation delegation (`docs/DECISION-LOG.md`, `USD 0.00` spend).
- **Active Branch:** `feature/TG-023-resume-upload-storage` (branched off accepted `TG-022` commit `13d9ecdb452c3cee6ffb16818af89c047a897a6f`).

## 2. Objective
Deliver secure, bounded, idempotent synthetic resume upload and private local object storage (`POST /api/v1/resumes`, `GET /api/v1/resumes`, `GET /api/v1/resumes/{resumeId}`, `GET /api/v1/processing-jobs/{jobId}`), authenticated append-only local revocation journaling (`revocation_cursor` + fail-closed `/api/v1/ready` reconciliation), D1/D2-compliant profile and resume deletion with durable cleanup receipts (`DELETE /api/v1/profile`, `DELETE /api/v1/resumes/{resumeId}`, `GET /api/v1/cleanups`, `GET /api/v1/cleanups/{cleanupId}`), curated signed synthetic resume fixtures, and Candidate `C3`/`C7` UI.

## 3. Scope & Technical Requirements

### 3.1 Private Local Object Storage & Signed Synthetic Admission (`resumes`)
- **`StorageProperties` & `LocalPrivateObjectStore` (`shared.ports.PrivateObjectStore`):**
  - Store uploaded bytes strictly outside web-served roots under `STORAGE_LOCAL_ROOT` (`0700` dirs / `0600` files where POSIX supported) using server-generated immutable opaque UUID locators (`objects/<uuid>.bin`); never use caller filenames in paths, DB rows, logs, or responses.
  - Stream incoming bytes directly to private staging (`staging/<uuid>.part`) while counting bytes (`1..10485760` bytes; `0` -> `422 INVALID_VALUE`, `>10 MiB` -> `413 OVERSIZED`) and computing `SHA-256`.
  - Enforce bounded concurrent upload capacity (`Semaphore.tryAcquire()`, returning `503 TEMPORARILY_UNAVAILABLE` + `Retry-After` on saturation before staging or DB access) and per-account upload rate limit (`3/min` default per `TG-008`, returning `429 RATE_LIMITED` + `Retry-After`).
  - Reject `POST /api/v1/resumes` with `403 ROLE_DENIED` when `PUBLIC_DEMO_READONLY=true` (`TG-008`).
  - Enforce matching file extension, declared `Content-Type`, magic bytes, and structural validation:
    - `application/pdf` (`.pdf`): `%PDF-` magic header and `%%EOF` structural trailer.
    - `application/vnd.openxmlformats-officedocument.wordprocessingml.document` (`.docx`): ZIP magic header, bounded entry count (`<=256`), per-entry uncompressed cap (`<=8 MiB`), total uncompressed cap (`<=32 MiB`), expansion ratio (`<=100:1`), zero escaping/duplicate entries, zero VBA macros, and required OOXML `[Content_Types].xml` + `word/document.xml`.
  - **`SyntheticFixtureAdmissionVerifier`:** Verify uploaded `(mediaType, byteSize, sha256Hex)` against a curator-signed HMAC-SHA-256 fixture manifest with pinned `releaseVersion` and constant-time MAC check (`MessageDigest.isEqual`), failing closed on tampered, unlisted, unknown-signer, or rolled-back fixtures (`422 INVALID_VALUE`). Ship curated synthetic PDF & DOCX fixtures in `fixtures/synthetic/` and classpath resources.
  - **Staging Attach & Orphan Reaper (`TG-005`):** Acquire `pg_advisory_xact_lock` on locator hash before domain locks, verify staging deadline with `clock_timestamp()`, attach `resume` + `processing_job` (`PENDING`, `processing_version=1`) atomically, and provide an orphan/expired staging reaper using the same advisory lock + `READ COMMITTED` reference check.
  - **Idempotent Replay:** Under `account -> session -> profile` locks, check `(profile_id, request_key)`: revoked resume -> `404 NOT_FOUND`; live resume with equal `content_digest` -> `200 OK` original `ResumeView`; live resume with differing `content_digest` -> `409 INTENT_CONFLICT`; new intent -> `202 Accepted`.
  - **Read Routes (`Guard.Self`):** `GET /api/v1/resumes` (`uploaded_at DESC, id ASC` with HMAC `KeysetCursor`), `GET /api/v1/resumes/{resumeId}`, `GET /api/v1/processing-jobs/{jobId}`. Zero raw-file download route for any role (`A2`).

### 3.2 Authenticated Revocation Journal & Cleanup Receipts (`shared.revocation`, `profiles`, `shared.ports`)
- **`LocalRevocationJournal` (`shared.ports.RevocationJournal` + `ReadinessIndicator`):**
  - Append-only HMAC-SHA-256 hash-chained local journal (`REVOCATION_JOURNAL_PATH`) + authenticated high-water checkpoint (`REVOCATION_JOURNAL_CHECKPOINT_PATH`) using separate integrity and owner-pseudonym HMAC keys.
  - Compact UTF-8 JSON array `[1, seq, action, scope, targetId, incarnation, revokedAtUtc, ownerHashOrNull]` chained with raw 32-byte `prev_mac` and fsynced (`FileChannel.force(true)`) before SQL commit of `revocation_cursor`.
  - Startup & on-demand verification + idempotent PostgreSQL replay of any committed-to-journal suffix beyond `revocation_cursor`; fail `/api/v1/ready` closed (`503`) on missing suffix, broken MAC chain, or unapplied mismatch.
- **`CleanupService`, `CleanupProcessor`, & `CleanupController` (`profiles`):**
  - `DELETE /api/v1/resumes/{resumeId}` (`Guard.Candidate`): idempotent per `(owner_account_id, 'RESUME', resumeId)` (`202` pending/failed, `200` completed); revokes resume, cancels active/pending `processing_job`, removes D2 `EXTRACTION_ACCEPTED` facts while preserving `OWNER_AUTHORED` facts, invalidates `search_document`/`embedding`, creates `cleanup` receipt, appends & fsyncs `DELETE_RESUME` tombstone.
  - `DELETE /api/v1/profile` (`Guard.Candidate`, required `X-Profile-Id` header): binds to owner & exact immutable profile UUID (preventing late retries from deleting replacement profiles); revokes profile, freezes affected applications immediately under D1 (`subject_revoked = TRUE`), revokes all owned resumes & jobs, invalidates projections, creates `cleanup` receipt, appends & fsyncs `DELETE_PROFILE` tombstone.
  - `CleanupProcessor`: claims pending/failed cleanup under generation fence, executes `PROJECTIONS` -> `DERIVED` -> `SOURCE` (physical object deletion outside SQL), preserves completed steps if object deletion fails (`FAILED`, retryable, never prematurely `COMPLETED`), detaches `cleanup.resume_id`/`cleanup.profile_id` before deleting anchors, clears internal object locators on completion, and marks `COMPLETED`.
  - `GET /api/v1/cleanups` (`PageArgs` + paired `targetScope`/`targetId` `TargetFilter`) and `GET /api/v1/cleanups/{cleanupId}` (`Guard.Candidate`): owner-bound receipts queryable even after anchor purge; zero raw locators/filenames exposed.
- **Strict Acyclic Module Graph:** Cross-module coordination strictly via `shared.ports` (`PrivateObjectStore`, `RevocationJournal`, `ResumeLifecyclePort`, `ApplicationPurgePort`).

### 3.3 Frontend `C3` & `C7` UI
- Add `CandidateResumesPanel.tsx` (`C3`: upload synthetic PDF/DOCX with `Idempotency-Key`, list resumes, inspect processing status, delete resume) and `CandidateCleanupPanel.tsx` (`C7`: confirmed profile deletion with `X-Profile-Id`, paginated cleanup receipts available even after profile deletion, single receipt inspection).
- Add Vitest coverage (`ResumesAndCleanups.test.tsx`) covering upload replay/conflict/413/415/422, resume deletion, profile deletion & post-deletion receipt retrieval.

## 4. Mandatory Quality & Acceptance Gates
1. `python -I -B docs/coordination/tasks/TG-023/verify.py` exits `0` (acyclic module DAG, zero storage tokens, zero `outline-none`, zero dropped Tailwind opacity utilities, zero raw CV download route).
2. `gitleaks git . --config .gitleaks.toml --redact --no-banner` exits `0` (`0` leaks).
3. Java 21 `mvn.cmd -o -B test` and live PostgreSQL 18 `postgres-it` pass `100%` (including `ResumeUploadAndCleanupIT`: upload replay/conflict/revoked-key 404, magic-byte/oversize/zip-bomb/tampered-manifest rejection, 429 upload rate limit, D2 resume deletion preserving `OWNER_AUTHORED`, D1 profile deletion + `X-Profile-Id` replacement protection, AC-18b object-delete failure -> partial receipt -> retry -> `COMPLETED`, and `LocalRevocationJournal` crash-after-append replay + tamper fail-closed `/ready` 503).
4. Frontend `npm.cmd run typecheck`, `npm.cmd test`, and `npm.cmd run build` pass `100%`.
5. Independent adversarial `research` subagent review completes with `0` open `CRITICAL`/`HIGH`/`MEDIUM` findings (`REVIEW_PASS`).
6. `USD 0.00` spend, zero secrets committed, zero frozen baseline modifications.

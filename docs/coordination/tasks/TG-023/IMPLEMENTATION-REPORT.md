# IMPLEMENTATION-REPORT — TG-023: Resume Upload, Private Local Object Storage, Revocation Journal & Cleanup Receipts

- **Task ID & Status:** `TG-023` · `v0.2.0 · ACCEPTED` (`2026-12-02`)
- **Milestone:** `M4.1 Document Ingestion` (Phase 4 `1/7`)
- **Branch:** `feature/TG-023-resume-upload-storage` (branched off accepted `TG-022` commit `13d9ecdb452c3cee6ffb16818af89c047a897a6f`)
- **Implemented By:** Antigravity (under Product Owner Option 2 temporary delegated implementation while Codex is on weekly ChatGPT Plus cooldown until `2026-12-07T00:49:00+07:00`)
- **Independently Reviewed By:** Isolated read-only adversarial `research` subagent (`e7d90e8a-2b41-44fc-9dc2-faa53d92a95e`, Round 2 `REVIEW_PASS`)

## 1. Summary of Deliverables

### 1.1 Private Local Object Storage, Signed Synthetic Admission & Resumes API (`resumes`)
- **Curated Synthetic Fixtures & Pinned Manifest (`fixtures/synthetic/manifest.json`, `backend/src/main/resources/fixtures/synthetic/`):** Shipped verified 100% synthetic PDF (`synthetic-candidate-backend-intern.pdf`), DOCX (`synthetic-candidate-fullstack-intern.docx`), and scan-only PDF (`synthetic-candidate-scan-only.pdf`) fixtures with pinned canonical bundle SHA-256 `0bfa69bf51e8ef27ea5c39a8eff7a3ae1e1cb1658f18153fdaaa1662bdd57476`.
- **`StorageProperties`, `LocalPrivateObjectStore` (`shared.ports.PrivateObjectStore`), `StagingReaperScheduler`:** Streams bytes (`1..10485760`) into private `0700`/`0600` staging (`staging/<uuid>.part`), computes SHA-256, aligns `stagingDeadline` with file `mtime`, promotes atomically to immutable opaque `objects/<uuid>.bin` (zero caller filenames in paths, DB, logs, or responses), cleans up promoted files on SQL rollback, and runs hourly `reapExpiredStaging()` under `pg_advisory_xact_lock` + `READ COMMITTED` reference checks.
- **`UploadContentValidator` & `SyntheticFixtureAdmissionVerifier` (`ReadinessIndicator`):** Enforces extension + declared MIME + magic bytes + PDF `%%EOF` + DOCX ZIP-bomb/OOXML bounds (`<=256` entries, `<=8 MiB`/entry, `<=32 MiB` total, `<=100:1` ratio, case-insensitive duplicate & NUL-byte rejection, zero path traversal or VBA macros). Verifies pinned bundle & fixture digests in constant time at startup (failing `/api/v1/ready` closed on tampering) and supports external HMAC-signed curator manifests.
- **`ResumeController` & `ResumeService` (`shared.ports.ResumeLifecyclePort`):** Configures `spring.servlet.multipart.resolve-lazily: true` and private `multipart-tmp`, enforces `401 -> 403 -> 403 (PUBLIC_DEMO_READONLY) -> 409 (Self) -> 429 (3/min upload)` + `Content-Length` + bounded `Semaphore` backpressure (`503` + `Retry-After: 5`) BEFORE multipart parsing, implements `(profile_id, request_key)` byte-digest idempotency (`202`/`200`/`409 INTENT_CONFLICT`/`404` on revoked), `GET /api/v1/resumes` (`uploaded_at DESC, id ASC`, `limit 1..100`), `GET /api/v1/resumes/{resumeId}`, `GET /api/v1/processing-jobs/{jobId}`, and strictly exposes ZERO raw-file download endpoints (`A2`).

### 1.2 Authenticated Revocation Journal & D1/D2 Cleanup Receipts (`shared.revocation`, `profiles`, `recruitment`, `shared.ports`)
- **`LocalRevocationJournal` (`shared.ports.RevocationJournal` + `ReadinessIndicator`):** Serialized append-only HMAC-SHA-256 hash-chained journal + authenticated high-water checkpoint using separate integrity and owner-pseudonym HMAC keys. Acquires PostgreSQL `revocation_cursor FOR UPDATE` before `fileLock` and tracks durable `(diskSequence, diskMacHex)` so concurrent commits advance cleanly while any rollback-after-append fails closed (`503`) without forking the HMAC chain; replays unapplied journal entries in canonical `domain -> revocation_cursor` order on startup/reconciliation.
- **`CleanupService`, `CleanupProcessor`, `CleanupScheduler`, `CleanupController`, `ApplicationPurgeAdapter` (`shared.ports.ApplicationPurgePort`):** Implements `DELETE /api/v1/resumes/{resumeId}`, `DELETE /api/v1/profile` (`X-Profile-Id` binding protecting replacement profiles), `GET /api/v1/cleanups` (`ORDER BY id ASC`, `limit 1..100`, paired `targetScope`/`targetId`), and `GET /api/v1/cleanups/{cleanupId}`. Enforces D1 immediate application freeze + post-purge detachment, D2 source-linked fact removal preserving `OWNER_AUTHORED` facts, strict `TG-005` canonical lock ordering, AC-18b partial step preservation on object-delete failure, scheduled lease recovery/retries, and zero `objectKey` exposure.
- **Strict Acyclic Module Graph:** All cross-module coordination routed via `shared.ports`.

### 1.3 Frontend `C3` & `C7` UI
- Added `CandidateResumesPanel.tsx` (`C3`), `CandidateCleanupPanel.tsx` (`C7`, visible even after profile deletion), `forwardRef` on `Button.tsx`, new processing/cleanup `StatusBadge` states, `profileSeqRef` stale-read fencing in `CandidateProfileWorkspace.tsx`, and `ResumesAndCleanups.test.tsx`.

## 2. Verification Evidence
- **Java 21 Maven unit tests (`mvn.cmd -o -B test`):** PASS (**44/44** tests)
- **Live PostgreSQL 18 IT (`postgres-it`):** PASS (**26/26** tests including `ResumeUploadAndCleanupIT` 4/4)
- **Frontend `tsc` + Vitest + Vite build:** PASS (**57/57** Vitest across `12/12` files, `HAS_OUTLINE_NONE=False`, `HAS_DROPPED_OPACITY=False`)
- **Verification script (`python -I -B docs/coordination/tasks/TG-023/verify.py`):** PASS
- **Secret scan (`gitleaks git . --config .gitleaks.toml --redact --no-banner`):** PASS (`0` leaks)
- **Recorded AI spend:** `USD 0.00` (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`)

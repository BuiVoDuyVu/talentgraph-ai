# REVIEW-REPORT — TG-023: Resume Upload, Private Local Object Storage, Revocation Journal & Cleanup Receipts

- **Task ID:** `TG-023` (`v0.2.0`)
- **Reviewer:** Isolated read-only adversarial `research` subagent (`e7d90e8a-2b41-44fc-9dc2-faa53d92a95e`)
- **Final Verdict:** **`REVIEW_PASS`** (`0 CRITICAL`, `0 HIGH`, `0 MEDIUM`, `0 LOW` open findings)

## Review Progression

### Round 1 (`REVIEW_FAIL` — 1 CRITICAL, 4 HIGH, 3 MEDIUM, 7 LOW)
Key findings caught and remediated:
- **`CRITICAL-1` (Concurrent Journal Contention & Rollback Fork):** Reordered `revocation_cursor FOR UPDATE` before `fileLock` and tracked durable `(diskSequence, diskMacHex)` synchronously on fsync so concurrent commits stay ready and rollback-after-append fails closed without forking the HMAC chain; verified with concurrent two-thread live PostgreSQL 18 tests.
- **`HIGH-1` (Curator Manifest Pinning):** Replaced runtime classpath self-signing with a committed pinned curator manifest (`PINNED_BUNDLE_SHA256`), constant-time byte & digest verification, `ReadinessIndicator` fail-closed readiness, external signed manifest support, and strict `registerVerifiedEntry` bounds.
- **`HIGH-2` (Promoted Object Leak on SQL Failure):** Inspected `promotedFlag[0]` directly inside `finally` to delete unattached promoted objects if SQL `INSERT`/`COMMIT` throws.
- **`HIGH-3` (Pre-Parse Multipart Backpressure):** Enabled `spring.servlet.multipart.resolve-lazily: true`, pinned `multipart-tmp` under `STORAGE_LOCAL_ROOT`, and validated headers/`Content-Length` + acquired `Semaphore` slot before touching multipart parts.
- **`HIGH-4` (Scheduled Recovery & Retries):** Added `@EnableScheduling`, `CleanupScheduler`, `StagingReaperScheduler`, and replay re-scheduling for unfinished `PENDING`/`FAILED` cleanups.
- **`MEDIUM-1` (TG-005 Canonical Lock Order):** Split `ApplicationPurgePort`, added `prelockDerivedForResume`, enforced `lease_until > clock_timestamp()` in `markSourceFailed`, and fixed per-entry journal replay lock order (`domain -> revocation_cursor`) + `profile.revision` bump.
- **`MEDIUM-2` (API Contract Alignment):** Switched to `PageResponse.parseLimit` (`1..100`) and `ORDER BY id ASC` on `GET /api/v1/cleanups`.
- **`MEDIUM-3` & `LOW-1`..`LOW-7`:** Added `profileSeqRef` stale-read fencing, C3/C7 pagination & focus guards (`Button` `forwardRef`), separate journal/owner key validation, UTC-seconds/action-scope/company-projection replay checks, `OffsetDateTime` + `mtime`-aligned deadlines, case-insensitive ZIP dup & NUL-byte checks, `aria-invalid`/`aria-describedby` bindings, removed duplicate `GET /cleanups`, and added 7 adversarial unit/IT coverage scenarios.

### Round 2 (`REVIEW_PASS` — 0 CRITICAL, 0 HIGH, 0 MEDIUM, 0 LOW)
- Independently verified all 15 remediations on disk, exact pinned bundle SHA-256 `0bfa69bf51e8ef27ea5c39a8eff7a3ae1e1cb1658f18153fdaaa1662bdd57476`, strict acyclic backend module DAG, `44/44` Maven unit, `26/26` live PostgreSQL 18 IT, and `57/57` Vitest + production build.

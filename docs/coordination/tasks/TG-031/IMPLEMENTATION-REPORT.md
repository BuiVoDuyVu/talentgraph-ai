# TG-031 v0.2.0 ACCEPTED

- **Branch and parent:** `feature/TG-031-embedding-generation` at `465c127abce69ced654210a65d50e85a18aed892` (TG-030 v0.2.0 accepted).
- **Status:** `ACCEPTED` (2026-12-17) after Antigravity's independent Round 2 SEC-STD-001 `REVIEW_PASS` on the exact 21-file `raw_digest` SHA-256 `4ac61f6663ca0c1c4b390f78f8d891030755b41ac71c259a7c9ef97e99cbeb3a`. Accepted roadmap progress is **31/58**, Phase 5 is **2/7**, and M5.1 is **2/4**.
- **Previous review:** On 2026-12-15, Antigravity returned `CHANGES_REQUESTED` for v0.1.0 on the 21-file fingerprint `81f348beba30ed4ccfc93a1f28745919dd97bc0110cbb25b354f8bae77ffa92e`. [Round 1 review](REVIEW-REPORT.md)
- **Authority:** The Product Owner approved the TG-031 implementation plan under standing roadmap authority and confirmed the canonical Phase C locks, prune-before-insert order and random embedding attempt identity. [Task brief v1.0.0](TASK-BRIEF.md) · [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)
- **Budget and progress:** Mock provider, paid dispatch disabled, no external calls or incremental spend. Cumulative spend USD 0.00 under the USD 20.00 ceiling. Accepted roadmap progress is 30/58, Phase 5 is 1/7, and M5.1 is 1/4.

## Implementation

| Area | Design and boundary |
| --- | --- |
| Phase A | A bounded, deterministic pending scan orders by `(updated_at, id)`. A read-only `REPEATABLE_READ` transaction loads only an eligible, current `v2` projection and checks the active model, dimensions and content hash. A compatible row is reused without dispatch. |
| Phase B | The service refuses an active caller transaction and closes its read snapshot before sending the bounded, redacted `authorized_text` through the shared embedding port. It uses a fresh random `<uuid>:1` per embedding attempt. Extraction retains its existing HMAC identity. Validation checks exact model space and dimensions, finite floats, positive double-precision norm and a finite, positive float32 squared norm. The codec uses `Float.toString` and persistence binds the vector as a SQL parameter. |
| Phase C | The write transaction uses `READ_COMMITTED` and locks `account → profile → search_document` or `company → job → search_document`. Owner rows use `FOR SHARE` and the document uses `FOR UPDATE`. The service checks current eligibility, ownership, revision, hash, text, projection version and active model under lock. It prunes incompatible rows before the conflict-safe insert, including an incompatible row sharing the same primary key. A stale or ineligible snapshot causes zero writes. |
| Polling and failure | The single-flight scheduler processes at most the configured batch size per poll, stops on gate denial and uses a rotating keyset boundary so a failing document does not starve later documents. In paid configuration, an unencodable provider success also halts automatic paid polling for the lifetime of that process, including a settled response. The tests exercise paid behavior with stubs. The existing ledger and approval gates govern any future paid dispatch. Keyword search reads the existing FTS projection independently. |
| Invalidation and purge | Existing TG-030 mutation paths still delete incompatible projections and vectors synchronously. An unrelated, non-skill edit that preserves the hash retains the vector. Explicit incompatible-vector purge locks affected documents in UUID order and rechecks the hash against the current projection. |

The corpus gate uses live publication and moderation clearance for jobs and live fixture provenance and consent for candidate profiles. CV-backed facts reach the allowlisted projection through the existing extraction and owner confirmation path. The worker sends only the redacted canonical projection. NFR-08 worker messages contain a generated correlation ID and fixed outcome codes. The in-process scheduler is a single-flight guard within one JVM, and its paid retry halt resets on restart. Any future paid background rollout must account for unresolved ledger attempts across restarts. Phase C serializes persistence with other writers at the database. Model quality, semantic HTTP retrieval and multi-instance work claiming are outside this task.

## Round 1 dispositions

| Finding | Remediation and regression coverage |
| --- | --- |
| `TG31-R1-H1` | A successful paid response with an unencodable vector returns `INVALID_VECTOR` and signals the scheduler to halt automatic paid polling even after settlement. The unit test covers settled paid and mock responses and verifies that neither writes an embedding. |
| `TG31-R1-H2` | The codec requires a finite, positive `float32` squared norm alongside the double-precision checks. Tests cover component and cumulative overflow, square underflow and the dimension bounds `0` and `4097`. |
| `TG31-R1-L1` | Tests exercise Spring Boot default binding and reject non-positive poll intervals. They verify that pending selection and purge refuse active transactions before invoking dependencies. The live corpus includes an otherwise eligible job projection with a stale source revision and verifies that it triggers no provider call or vector write. |

## Verification

| Gate | Observed result |
| --- | --- |
| Formatter and frontend | `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test` and `npm.cmd run build` passed. Vitest passed **69/69** cases in 15 files. Frontend files and RoutePolicy match the baseline. |
| Maven unit | `mvn.cmd -o -B test` on Java 21 passed **423/423**. Zero failures, errors, skips or CI-regex warning matches. The NFR-08 log probe found correlated request logs and zero sensitive matches. |
| Live PostgreSQL | `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` passed **89/89** on PostgreSQL 18 with pgvector and V1–V8 validated. Both suites used mock AI, disabled paid dispatch, `AI_LIFETIME_CAP_USD=20.000000`, and an empty provider key. The live run had zero failures, errors, skips, CI-regex warnings or NFR-08 sensitive-log matches. |
| Governance | `python -I -B docs/coordination/tasks/TG-031/verify.py`, `python -I -B docs/change-requests/verify_cr002.py` and the dynamic CI selector passed. The selector ran `TG-031/verify.py`. The verifier chain checked V1–V8 bytes, all six frozen Phase 1 documents, four archives, the module DAG, scheduler settings and mock defaults. |
| Scheduler and Compose | `python -I -B scripts/automation/test_scheduler.py` and `docker compose --env-file .env.docker.example config --quiet` passed. |
| Security scans | Trivy configuration scans of both Dockerfiles found **0 HIGH/CRITICAL** findings. The CI-parity Gitleaks scan of tracked and nonignored review-package files found **0 leaks**. |

Live tests verified deterministic 1536-dimensional vectors for equivalent text, eligibility and tied keyset selection, input bounds, exact reuse, and replacement of a wrong-dimension primary-key conflict. Captured requests matched the redacted projection. HTTP mutation coverage confirmed non-skill reuse and invalidation on skill edit, CV removal, opt-out, profile deletion, job edit, job close, suppression and company disable. Live races rejected stale publication after opt-out, skill edit, job close and company disable. The outage cases preserved keyword search results while the embedding attempt failed or the gate denied it.

## Source fingerprint

SHA-256 `4ac61f6663ca0c1c4b390f78f8d891030755b41ac71c259a7c9ef97e99cbeb3a` across **21 non-Markdown files**. The `raw_digest` manifest includes changes relative to `465c127` and nonignored untracked sources. For each sorted repo-relative path, it hashes the UTF-8 path, a NUL byte and the raw 32-byte SHA-256 of the file contents.

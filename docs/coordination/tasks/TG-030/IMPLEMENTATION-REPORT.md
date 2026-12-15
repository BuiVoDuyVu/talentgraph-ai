# TG-030 v0.2.0 READY_FOR_REVIEW

- **Branch and parent:** `feature/TG-030-keyword-search-baseline` at `c49fda044e6d915d58dd8ac9db04eb59f46794a8` (TG-029 v0.2.0 accepted).
- **Status (2026-12-14):** Ready for independent Round 2 SEC-STD-001 review. Codex has returned the execution and database slots to Antigravity. Technical acceptance and local commit await `REVIEW_PASS`.
- **Previous review:** Antigravity returned `CHANGES_REQUESTED` for v0.1.0 on 2026-12-14, after independently checking the 26-file fingerprint `f5062c2ef2d690934d14602eb4be3efa060e13f2bad0052170fedf52be350cac`. [Round 1 review](REVIEW-REPORT.md)
- **Authority:** Standing roadmap authority for M5.1, the USD 20.00 lifetime cap, and independent SEC-STD-001 review. Accepted progress remains 29/58, Phase 4 7/7 COMPLETE. Incremental and cumulative spend USD 0.00. [Task brief v1.0.0](TASK-BRIEF.md) · [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)

## Implementation

| Area | Implementation |
| --- | --- |
| Canonical projections | `DiscoveryProjectionPort` is a mandatory transaction participant. Version `v2` stores compact JSON with sorted skill or requirement triples and a SHA-256 hash of version, NUL and JSON bytes. PostgreSQL uses `to_tsvector('simple', …)` over the eligible human-readable fields. Non-skill facts, absent assertions, CV text, account fields and evidence stay outside the input. Recognizable direct contact strings are removed from indexed free text. A legacy taxonomy token that fails canonical validation stays out of the projection. |
| Synchronous ownership | Profile opt-in and supported-fact edits update the active source revision in the same transaction. Non-skill edits leave eligible text/hash/vector unchanged. CV revocation and the cleanup worker preserve eligible surviving skills and drop obsolete embeddings, including work resumed from journal replay. Full profile removal invalidates the document. Job publication and company re-enable write complete requirement triples. Job edit, close, suppression and company disable invalidate existing projections. |
| Authorized reads | Candidate job search and company recruiter profile search use a read-only `REPEATABLE_READ` snapshot. Eligibility and the current source revision and projection version are checked in SQL before ranking. Recruiter pages batch-hydrate only owner-confirmed `SUPPORTED` skills through the shared port. The job response mirrors the frozen `JobPublic` contract. Public browse retains its ordering and shares the stored FTS vocabulary and location filter with authenticated job search for canonical projections. |
| Ranking and page boundaries | The `simple` PostgreSQL dictionary uses `plainto_tsquery` with bound parameters. Rank is rounded to six decimal places and sorted descending with the entity UUID ascending. Blank query parameters are invalid. Omitting `query` sorts by UUID alone. HMAC cursors bind account or company scope, route, normalized filters, sort and version. The skill predicate requires all requested canonical IDs. Location matching escapes `%`, `_` and `\` before binding. |
| Availability | Explicit `KEYWORD_ONLY` is healthy. `HYBRID` and `SEMANTIC_ONLY` serve `KEYWORD_FALLBACK` with `SEMANTIC_UNAVAILABLE` and null model metadata. Retrieval and transaction failures return retryable `503 SEARCH_UNAVAILABLE` with a fixed message. |

The authenticated endpoints read canonical `v2` documents. Legacy `v1` job vectors stay outside authenticated ranking until the owning transaction refreshes them. Public browse continues to read published jobs with their existing projection, including retained `v1` rows. Previously opted-in profiles without a document enter the corpus on their next eligible synchronization. This revision uses existing migrations and preserves the stored source rows.

## Round 1 dispositions

| Finding | Remediation and regression evidence |
| --- | --- |
| `TG30-R1-H1` | Public browse again matches the stored vector directly and filters the projected location with an escaped, case-insensitive `LIKE`. The partial GIN predicate is usable without computing a vector over raw job text. Live fixtures create, clear and publish a job through HTTP and verify that public browse and authenticated search agree on vocabulary and contact redaction. |
| `TG30-R1-H2` | Contact redaction preserves scoped npm packages, Java annotations and monetary quantities while removing recognizable email, URL, social and telephone patterns. Empty optional locations become `null`. The same skill validation and sanitization protect the JSON, FTS input, skill IDs and profile responses. Search, detail and shortlist share the projection formatter. A wholly redacted headline gets a neutral label in the wire response only. |
| `TG30-R1-M1` | Profile-fact and job-requirement writes enforce `[A-Za-z0-9._-]{1,64}` before normalization or persistence. Invalid tokens return `422 INVALID_VALUE`. A pre-existing malformed alias stays out of the projection without changing the stored version or blocking opt-in. Tests cover create and edit, hidden Unicode characters, surrounding whitespace, token length and unchanged duplicate handling. |
| `TG30-R1-M2` | The security filter shares one response wrapper across authorization, controller dispatch and error resolution. Protected responses and error fixtures assert exactly one `Cache-Control: no-store`, including direct profile reads, throttling and a data-source failure during the security check. |
| `TG30-R1-L1` | Search normalizes Unicode space separators before trimming and cursor hashing. Parameterized tests cover repeated scalar keys and blank skills/cursors. A live recruiter `PUT` changes a published job to draft and removes it from search immediately, even with the original keyword still present in the updated text. |

## Review scope

The deterministic PostgreSQL fixtures reuse fixed entity IDs and explicit rank differences. Authorization and mutation tests also exercise the production HTTP paths with synthetic data. Indexed terms, ranking and cursor stability are evaluated on a bounded fixture corpus. Production-scale evaluation, embedding generation, semantic retrieval and search UI are later roadmap tasks. V1–V8 remain byte-identical to `c49fda0`. Discovery depends only on Identity and Shared, and AI Usage only on Shared.

## Verification

| Gate | Observed result |
| --- | --- |
| Format and frontend | `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test` and `npm.cmd run build` passed. **69/69** Vitest cases in 15 files. The frontend has no source changes. |
| Maven unit | `mvn.cmd -o -B test` passed **358/358** on Java 21. Zero failures, errors, skips or CI-regex warning matches. NFR-08 confirmed correlated request logs and zero sensitive matches. |
| Live PostgreSQL | `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` passed **78/78** on PostgreSQL **18.0** with V1–V8 validated. The run used `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, and an empty provider key. There were zero failures, errors, skips, CI-regex warnings or NFR-08 sensitive-log matches. Coverage includes deterministic keyset traversal, filters, RBAC, redacted failure handling, immediate HTTP CV-delete visibility, stale-vector removal, opt-out, cleanup replay, job invalidation and public browse parity. |
| Governance | `python -I -B docs/coordination/tasks/TG-030/verify.py` and `python -I -B docs/change-requests/verify_cr002.py` passed. The exact CI dynamic command selected TG-030 and passed. The chain verifies the seven-module dependency boundaries, the six frozen Phase 1 documents, four archive artifacts, V1–V8 bytes and mock-only defaults. |
| Scheduler and Compose | `python -I -B scripts/automation/test_scheduler.py` and `docker compose --env-file .env.docker.example config --quiet` passed. |
| Security scans | Trivy Dockerfile scans for backend and frontend found **0 HIGH/CRITICAL** misconfigurations. The redacted Gitleaks scan of tracked and nonignored review-package files found **0 leaks**. |

The HTTP CV-delete fixture uses a temporary revocation journal and restores the singleton cursor. The Round 2 live run used separate temporary default journal paths.

## Source fingerprint

`6ef68a4f8be0ce8e85f6dd93882981f63c5bff367e70842052a5b6bdca7d934b` across **34 non-Markdown files**.

The digest concatenates each sorted UTF-8 repo-relative path, a NUL byte, and the corresponding binary file SHA-256 digest. It includes non-Markdown files changed relative to `c49fda0` and nonignored untracked source.

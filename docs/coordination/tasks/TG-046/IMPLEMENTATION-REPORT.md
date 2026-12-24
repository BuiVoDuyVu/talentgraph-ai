# TG-046 v0.2.0 — Redis and embedding deduplication

Antigravity authored the [v1.0.0 brief](TASK-BRIEF.md) and approved the four implementation decisions in the [shared handoff](../../WORKFLOW-STATUS.md). Codex implemented and tested this candidate on `feature/TG-046-redis-embedding-dedup` from `0bd66681f5844b31652d34d9b4300b68c7d04ca0`. The v0.1.0 Round 1 verdict was CHANGES_REQUESTED. Independent SEC-STD-001 Round 2 review is pending. Accepted progress remains 45/58, Phase 7 2/8 and M7.1 2/4. All data is synthetic. Mock AI is the default, paid dispatch is disabled and the provider key is empty.

## Round 1 remediation

Antigravity requested changes to v0.1.0 in the [independent review](REVIEW-REPORT.md). The following changes are submitted for independent Round 2 verification. The reviewer retains the closure decision.

| Finding | Change in v0.2.0 | Regression evidence |
| --- | --- | --- |
| TG46-R1-H1 (HIGH) | Journal coverage now distinguishes a current cursor, an older SQL snapshot and an unavailable journal under the same file lock. An older snapshot bypasses page and vector access. A rejected hit drops the old ticket and query sequence. A cursor change at capture suppresses the page write. A broken journal or SQL ahead of disk still fails closed. | Redis IT 7 holds a real, uncommitted membership append open while another thread gets HTTP 200 and materializes a document with `CREATED`. The spy records zero page or vector lookups and writes. After rollback, search returns 503 until reconciliation. Semantic tests cover both restore and capture. Journal tests cover a cursor ahead of disk and corrupt framing. |
| TG46-R1-H2 (HIGH) | Rego constrains the service set, Redis fields, authenticated health check, privileges and backend connection settings. The verifier inventories all application profiles, checks active Java code after removing comments, rejects warning or error calls regardless of logger name and enforces unconditional CI jobs and checked live runners. It compares the Python AST and active Trivy steps against the accepted broker gate and the required Redis policy. | Trivy rejected 16 Redis and 4 broker mutations. `--negative-probes` rejected 46/46 configuration, Java and CI mutations. A further 48/48 targeted probes covered nested YAML, aliases, duplicate and dotted settings, TTL bounds, policy clauses, credential masking and log gates. |
| TG46-R1-M1 (MEDIUM) | Successful DB reconciliation rotates the global epoch once before readiness, including when no tombstone is pending. Startup can rotate directly. An active synchronization defers the write to commit. Failed writes block reuse until recovery succeeds. | Redis IT 7 compares keys before and after reconciling the same cursor. Unit tests cover startup failure, recovery and delayed transactional replay. |
| TG46-R1-M2 (MEDIUM) | Profile document keys include both the profile and its authoritative account. Their epochs depend on both scopes. Company jobs retain company-level reuse. | Publication tests verify the full owner scope. Unit and live IT 5 compare document keys across account disablement with a fixed sequence, model and input. |
| TG46-R1-M3 (MEDIUM) | One caller closes a stale handle and reconnects. Other callers bypass immediately while the lock is busy. A failed connection starts a monotonic cooldown of one configured timeout. | A two-thread latch test verifies immediate bypass. A fake clock verifies stale close ordering, ten suppressed attempts, then one reconnect at the deadline. |
| TG46-R1-L1 (LOW) | A transaction owns one callback with a set of scopes. Missing source revisions discard the reference list and prevent partial or false empty cache entries. The opacity check covers both candidate IDs, both recruiters, both companies, the second profile, city and studio. | Unit tests verify one callback and three distinct bumps for repeated account and corpus changes, plus a missing revision. Redis IT 2 inspects actual keys, values and TTLs. |

## Implementation and trust boundaries

- **Private Redis.** Compose starts `redis:7.4.2-alpine` as `redis` on the internal network with no host ports. It requires a password, disables AOF and RDB snapshots, caps memory at 128 MB with allkeys-lru eviction and checks authenticated PONG through `REDISCLI_AUTH`. The backend waits for health at startup. After startup, cache failures fall back to SQL or the mock provider and leave the existing readiness check intact.
- **Configuration.** Boot manages Lettuce. Both Redis auto-configurations are excluded. The disabled store creates no client. The base timeout is 1,000 ms and the entry bound is 32 KiB. The reader fetches at most the bound plus one byte to detect oversize. The templates carry placeholders only. Compose requires a separate cache HMAC secret. Missing key material permits a per-JVM 256-bit random secret only under a nonempty set of local, test or postgres-it profiles. Explicit blank and placeholder credentials are rejected.
- **Keys and values.** Domain-separated HMAC-SHA256 binds an opaque scope and the input to a generation and the authorized revocation sequence. `qemb` (300 s) binds candidate account or company plus recruiter to the normalized redacted query. `demb` (600 s) binds a profile and its account or a company to the document content hash. Both bind model space and dimensions. A MAC binds the vector to its full key. Hits pass vector checks for dimension, finiteness and usable norm.
- **Pages.** `srch` (60 s) adds corpus generation, route, mode, ranking version, filters, pool, limit and cursor. The sealed JSON contains ordered IDs and revisions, mode and next cursor only. AES-256-GCM uses its own derived key, a fresh 96-bit IV and the scoped Redis key as AAD. Strict Jackson decoding rejects duplicate, unknown or trailing fields. The live owner rows supply all display text. HTTP responses keep a single `Cache-Control: no-store`.
- **Authorization.** The first snapshot verifies the session and candidate profile or company membership, reads the journal sequence and checks local journal coverage. Page hits reauthorize in a fresh repeatable-read snapshot. Both routes reload by ID, recheck eligibility and revision, and rebuild the page on a missing or stale row. Published and cleared jobs require enabled companies. Live synthetic profiles require provenance, opt-in and enabled candidate accounts. Redis does not confer authority.
- **Publication.** A compatible PostgreSQL embedding still wins. Otherwise the eligible snapshot supplies the owner, content hash and model. Redis and provider I/O take place outside SQL locks. Both cached and freshly generated vectors pass the existing owner and document locks and the same publish-time verification. Invalid vectors, failed dispatch, denied gates and degraded responses cannot populate their corresponding caches.

## Invalidation and recovery

| Change | Effect after commit |
| --- | --- |
| DELETE_PROFILE, DELETE_RESUME, OPT_OUT_PROFILE | Rotate profile, candidate and profiles generations. Deletions also advance the durable journal cursor. |
| DISABLE_ACCOUNT | Rotate candidate and account generations, including profile document and recruiter scopes, and invalidate the profiles corpus. This includes the offline `AdminPopulationGuard.change` path as well as `AccountModerationPort`. |
| DISABLE_COMPANY, job edit, closure or suppression | Recruitment passes company IDs into Discovery, which rotates company and job corpus generations including bulk invalidation. |
| REVOKE_MEMBERSHIP | The existing journal replay revokes the company/account pair. Reconciliation rotates the shared generation before readiness. |
| Projection or vector change | Rotate the affected owner and corpus for projection mutations. Vector publication or pruning invalidates ranked pages. |

The shared invalidation SPI introduces no reverse business dependency. The journal key fallback also uses the effective-profile `allMatch` guard. A rollback schedules no Redis write. Every epoch key expires within 900 seconds. Missing epochs are initialized with fresh random tokens under conditional writes. A failed bump forces this process to refresh the global generation before further reuse. Old entries become unreachable and expire within their TTL. Requests write under captured keys only. Concurrent cold misses can still duplicate provider work. No distributed single-flight guarantee, production latency or workload-wide savings are claimed.

## Measured repeated-input workload

The disposable `DiscoveryRedisIT` ran the same synthetic input sequence twice with the application cache bypassed and enabled. A Mockito spy counted real calls and input tokens returned by the mock `EmbeddingProviderPort.embed` delegate. Counters exclude login, fixture setup, epoch commands and separate fault tests. A hit or miss below is one cache lookup with a non-null key. A page hit avoids a query-vector lookup altogether.

| Phase | Bypass calls / tokens | Redis calls / tokens | Redis hits / misses |
| --- | ---: | ---: | ---: |
| Ten prepublished clones within one company | 10 / 10 | 1 / 1 | 9 / 1 |
| Ten rematerializations of one unchanged profile | 10 / 10 | 1 / 1 | 9 / 1 |
| Cold search pass, both routes × semantic and hybrid | 4 / 8 | 2 / 4 | 2 / 6 |
| Nine warm passes, 36 requests | 36 / 72 | 0 / 0 | 36 / 0 |
| **Total** | **60 / 100** | **4 / 6** | **56 / 8** |

**56 of 60 calls avoided, 93.3333% reduction** against a 60.0% minimum. The 40 search responses compared equal, including item order, retrieval mode and page metadata. The first pass missed four page keys and two query vector keys. The two modes shared one query vector in each authority. All 36 warm reads hit the page cache. The isolated profile test removes only the fixture's PostgreSQL embedding between attempts in both arms to expose the Redis path. Excluding that phase, 50 calls fell to 3 (94%). Ordinary unchanged PostgreSQL hits already skip the provider.

**Actual billing.** The live database sum of `cost_entry.actual_settled` was USD 0.000000. No external dispatch occurred. Incremental spend USD 0.00, cumulative USD 0.00 / USD 20.00.

**Model only, non-billed.** The mock tokenizer counted 94 fewer whitespace tokens. At an illustrative assumption of USD 0.02 per million input tokens, the difference is 94 × 0.02 / 1,000,000 = USD 0.00000188. This sensitivity example makes no claim about a current provider tariff, production tokenization or realized financial savings.

## Test protocol and results

The local gates ran on Windows with Java 21. The offline Maven repository was populated once with the Boot-managed Redis starter. The existing Compose PostgreSQL version is unchanged. Both disposable stacks use PG18, an internal Docker network and an offline Java 21 Maven runner sharing the PG network namespace with UID 1000 and HOME=/tmp. The tests rely on isolated test credentials and disposable synthetic data.

| Gate | Observed result |
| --- | --- |
| `mvn.cmd -o -B test` | 620/620 passed in 2 min 29 s including cache configuration, malformed payloads, cryptographic binding, mock-only query checks and document hit/miss publication under the same fence. |
| `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` | 122/122 passed against loopback PostgreSQL 18.0 in a single uninterrupted Maven invocation lasting 18 min 26 s. All 14 schema tests passed. Redis stayed disabled. |
| `python -I -B docs/coordination/tasks/TG-045/verify.py --rabbitmq-it` | 12/12 passed on PG18, RabbitMQ 4.4.2 Alpine and Java 21. Maven took 3 min 51 s. The runner and both services used zero host ports. |
| `python -I -B docs/coordination/tasks/TG-046/verify.py --redis-it` | 8/8 passed on PG18, Redis 7.4.2 Alpine and Java 21. Maven took 4 min 17 s. Cache logs contained 62 distinct request correlation IDs including the real outage fallback. |
| NFR-08 | The workflow scanner checked unit, PostgreSQL, RabbitMQ and Redis logs. Zero warnings or detected leaks. The disposable gates also checked their generated credentials before cleanup. Independent inventory confirmed zero remaining TG-045/TG-046 networks and containers. |
| `npm.cmd run format:check`, `lint`, `typecheck`, `test`, `build` | Java and frontend format passed. Both lint and typecheck run `tsc --noEmit`. Both passed, as did the Vite production build. Vitest passed 75/75 across 16 files. |
| `docker compose --env-file .env.docker.example config --quiet` and Trivy 0.76.2 | Compose validation and both Dockerfiles passed with zero HIGH/CRITICAL issues. Rego reported PASS for TG044 and TG046 on the real Compose file. Two generated YAML batches returned exit 1 with explicit FAIL on each of the 4 TG044 and 16 TG046 negative cases, including entrypoint override, disabled health check, added capabilities, public ports and altered backend Redis settings. |
| Governance | Direct TG-046 and the dynamic CI selector, standalone CR-002, scheduler regression and `git diff --check` passed. The TG-046 verifier with `--negative-probes` rejected all 46 mutations (8 inventory and Compose, 9 Java, 17 step or port, 12 live script or policy). Separate in-memory checks rejected 36 profile and 12 additional CI changes. |
| CI-parity Gitleaks | A temporary copy of all 660 paths from `git ls-files --cached --others --exclude-standard` passed `gitleaks dir . --config .gitleaks.toml --redact --no-banner` with zero leaks. |

### Redis scenarios

1. The fixed two-arm workload compares actual calls, token counts and rankings. Seven logins in `@BeforeAll` supply reusable sessions under the ten-per-minute ceiling.
2. A second candidate, recruiter and company exercise scope isolation. Tests inspect real key families, values and TTLs, force epoch loss and compare document keys across model spaces and dimensions.
3. A corrupt page and oversized vector trigger recomputation. Transaction rollback leaves the new cached page reusable.
4. A direct job edit intentionally omits notification. SQL revalidation excludes the stale result. A committed closure also invalidates the job projection and disallows materialization.
5. Opt-out and account disable remove cached visibility. The disabled account loses its bearer session and its document key changes without a cursor advance.
6. Resume deletion advances the journal and forces a fresh query while eligible profile data survives. Profile deletion removes the owner from search.
7. Reconciliation with no pending entries changes the key. A concurrent search and document publication bypass cache during an uncommitted membership append. Rollback closes access until journal replay. The former member loses access. Company disablement removes its jobs.
8. The test stops the disposable Redis server. Search falls back through the mock provider and readiness remains HTTP 200.

During the v0.2.0 unit run the initial missing-revision test attempted to mock the final `JobPublic` record. The project uses the subclass mock maker. The corrected test creates a real synthetic record. The complete unit rerun passed without changing the mock maker or any production guard.

## Review artifact

The canonical non-Markdown `raw_digest` SHA-256 is **`8777a7908ca8c75586f89fd2cada1711ccdfc3e38cd2377128864565d0c68778`** over **40 files**. This includes 21 production Java files, 11 Java test files, two YAML profiles, the POM, Compose, two environment templates, CI and the verifier. Sort the union of paths changed against the parent and new non-ignored paths, excluding Markdown. For each path feed UTF-8 repository-relative path bytes, NUL and the raw 32-byte SHA-256 of its contents into SHA-256. The review candidate is unstaged and uncommitted.

V1–V9, the six frozen documents, four archive artifacts, evaluation inputs and report, frontend sources, taxonomies, protected Java files and both earlier verifiers were preserved. No new migration, paid dispatch, publication, push or merge occurred. [Vietnamese interview notes](INTERVIEW-NOTES.md)

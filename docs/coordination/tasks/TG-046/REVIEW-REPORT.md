# Independent SEC-STD-001 Review Report — TG-046 (Redis & Embedding Deduplication)

- **Task ID:** `TG-046` (`M7.1 Optimization` `3/4`, Phase 7 `3/8`)
- **Branch / Parent Commit:** `feature/TG-046-redis-embedding-dedup` vs `0bd66681f5844b31652d34d9b4300b68c7d04ca0` (`TG-045 v0.2.1 ACCEPTED`)
- **Independent Reviewer:** Antigravity (Technical Lead, Solution Architect & Independent `SEC-STD-001` Reviewer)
- **Execution Lead:** Codex
- **Budget & Cost Verification:** **`USD 0.00 / USD 20.00`** (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`, `V1`–`V9` untouched byte-for-byte, zero `V10` migration, live `cost_entry.actual_settled == USD 0.000000`)

---

## Round 1 — `TG-046 v0.1.0` (`2026-12-24`)

- **Audited Non-Markdown Fingerprint (`39` files, canonical `raw_digest` SHA-256):**
  `015bbaf891c3582d845faccb01e7d8142351262a11fb2d0d9f82e7bfe111e66c` — **EXACT MATCH** with [IMPLEMENTATION-REPORT.md](IMPLEMENTATION-REPORT.md) (`0` staged files, `0` protected-baseline modifications, `0` Flyway migration changes).
- **Verdict:** **`CHANGES_REQUESTED`** (`0` CRITICAL, **`2` HIGH**, **`3` MEDIUM**, **`1` LOW** · `5/8` `SEC-STD-001` dimensions PASS, `3/8` require targeted fixes).

### Independent Verification Summary (Round 1)

| Gate | Independent Result |
| --- | --- |
| Canonical SHA-256 (`39` non-Markdown files) & `git diff --check` | **PASS** — exact match (`015bbaf8...`), `0` staged files, `0` whitespace errors |
| Protected Baselines (`V1`–`V9`, 6 Phase 1 docs, 4 archives, `TG-044/verify.py`, `TG-045/verify.py`, `frontend/`, `eval/`, `fixtures/synthetic/`, protected Java & taxonomies) | **PASS** — 100% byte-identical vs `0bd66681` |
| Maven Unit & MockMvc (`mvn.cmd -o -B test`) + UTF-8 `NFR-08` log check | **PASS** — **`613/613`** PASS (`130.4 s`), `0` warnings, `0` leaks, correlated `correlationId` verified |
| Live Disposable Docker Redis IT (`TG-046/verify.py --redis-it`) | **PASS** — **`8/8`** PASS (`393.8 s`, `pgvector:pg18` + `redis:7.4.2-alpine` + `maven:3.9-eclipse-temurin-21`), `0` host ports, `calls=60/4` (`93.3333% >= 60%` reduction), `settled=0.000000`, `0` warnings, `0` leaks, clean teardown verified empty (`0` `tg046-*` containers/networks) |
| Live Disposable Docker RabbitMQ IT (`TG-045/verify.py --rabbitmq-it`) | **PASS** — **`12/12`** PASS (`223.8 s`), `0` host ports, `0` warnings, `0` leaks, clean teardown verified empty (`0` `tg045-*` containers/networks) |
| Uninterrupted Host PostgreSQL 18 IT (`-Dgroups=postgres-it`, Flyway `V1`–`V9`) | **PASS** — **`122/122`** PASS (`470.7 s`), `0` warnings, `0` leaks, Redis disabled |
| Strict CI 4-Log `NFR-08` Scan (`unit.log`, `postgres.log`, `rabbitmq.log`, `redis.log`) | **PASS** — `0` warnings, `0` credential/JWT/query leaks, correlated `resume_delivery` & `discovery_cache op=srch status=hit` verified |
| Frontend (`format:check` incl. Java Prettier, `lint`, `typecheck`, Vitest, `build`) | **PASS** — **`75/75`** Vitest (`16/16` files, uncontended run), Vite production build clean (`9.86 s`) |
| Infrastructure (`docker compose config`, Trivy `0.76.2` Dockerfiles & `TG044`/`TG046` Compose Rego) | **PASS on current files** (`0` HIGH/CRITICAL; `TG044` & `TG046` `PASS`), **but live Trivy `0.76.2` adversarial probes proved 3 `TG046` Rego bypasses (`TG46-R1-H2`)** |
| Governance (`TG-046/verify.py`, dynamic CI selector, `verify_cr002.py`, `test_scheduler.py`) | **PASS on current files** (`1,463` Markdown links/anchors), **but adversarial probes proved Compose, CI, Rego, and Java-comment bypasses (`TG46-R1-H2`)** |
| CI-Parity Gitleaks (`gitleaks dir . --config .gitleaks.toml --redact --no-banner`) | **PASS** — `0` leaks across `661` files (`5.93 MB`) |

### `SEC-STD-001` 8-Dimension Assessment (Round 1)

| Dimension | Status | Notes |
| --- | --- | --- |
| D1 — AuthN/AuthZ & Tenant Isolation | **PASS** (with `M2` hardening) | Pre-Redis live session/profile/membership authorization, per-scope HMAC separation (`CANDIDATE:<id>`, `COMPANY:<cid>:<aid>`, `PROFILE:<pid>`, `COMPANY:<cid>`), live `REPEATABLE_READ` re-authorization + `jobsByIds`/`profilesByIds` eligibility & revision verification, single `Cache-Control: no-store`. See **`TG46-R1-M2`** for `DISABLE_ACCOUNT` profile `demb` epoch binding. |
| D2 — Injection & Input Validation | **PASS** | Parameterized JDBC everywhere; strict Jackson codec (`FAIL_ON_UNKNOWN_PROPERTIES`, `FAIL_ON_TRAILING_TOKENS`, `STRICT_DUPLICATE_DETECTION`, zero default typing/Java serialization); bounded `RedisCacheProperties`; strict vector re-validation via `EmbeddingVectorCodec`. |
| D3 — Cryptography, Secrets & Privacy | **PASS** (with `L1` test coverage) | Separate HMAC-SHA256 and AES-256-GCM derived keys, fresh 96-bit `SecureRandom` IV, full scoped Redis key as AAD, reference-only sealed pages (zero free text/PII in Redis), strict `allMatch(local \| test \| postgres-it)` ephemeral-key guard in both `RedisCacheConfiguration` and `LocalRevocationJournal`, `0` Gitleaks leaks. |
| D4 — Transaction Boundaries, Concurrency & Data Lifecycle | **CHANGES_REQUESTED** | Zero Redis/provider I/O inside SQL transactions and clean `AFTER_COMMIT` rollback isolation, but concurrent deletion MVCC skew causes global HTTP 503s / materialization aborts (**`TG46-R1-H1`**), crash-between-commit-and-`afterCommit()` skips startup rotation (**`TG46-R1-M1`**), and `DISABLE_ACCOUNT` misses candidate `demb` epoch (**`TG46-R1-M2`**). |
| D5 — Resource Bounds & DoS Resilience | **CHANGES_REQUESTED** | Bounded 32 KiB `GETRANGE(0, maxBytes)` oversize detection, `<= 900 s` TTLs on all keys including epochs, 128 MB `allkeys-lru` Redis cap; however, `RedisCacheStore.commands()` holds `synchronized` across blocking `client.connect()` and leaks closed connection handles (**`TG46-R1-M3`**). See also **`TG46-R1-L1`** callback coalescing. |
| D6 — Error Handling & `NFR-08` Observability | **PASS** | Redacted `LOG.info("discovery_cache op={} status={}")` only, `0` warnings/leaks across all 4 backend logs, readiness stays `200` on Redis shutdown (once `TG46-R1-H1` separates MVCC skew from journal corruption). |
| D7 — Config, Infrastructure & Baseline Integrity | **CHANGES_REQUESTED** | Actual `docker-compose.yml`, `.env*.example`, `application*.yml`, `V1`–`V9`, and 7-module DAG are clean, but `TG-046/verify.py` and CI `TG046` Rego have empirically proven bypasses (**`TG46-R1-H2`**). |
| D8 — Budget & Zero Unapproved Spend (`CR-002`) | **PASS** | `V1`–`V9` untouched, mock AI default, paid dispatch disabled, measured `93.3333%` duplicate embedding reduction (`60 -> 4` calls) with `actual_settled == USD 0.000000` (`USD 0.00 / USD 20.00`). |

---

## Actionable Findings (Round 1)

### `TG46-R1-H1` (`HIGH` — Concurrency & MVCC Availability / `SEC-STD-001` D4)
- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/discovery/DiscoveryCacheSnapshot.java:36-41`
  - `backend/src/main/java/com/talentgraph/ai/shared/revocation/LocalRevocationJournal.java:141-145, 253, 274-282`
  - `backend/src/main/java/com/talentgraph/ai/discovery/KeywordSearchService.java:145, 164, 219, 245, 278`
  - `backend/src/main/java/com/talentgraph/ai/discovery/EmbeddingMaterializationService.java:76-78`
  - `backend/src/main/java/com/talentgraph/ai/discovery/EmbeddingMaterializationScheduler.java:58-65`
- **Issue:**
  - `LocalRevocationJournal.appendAndAdvanceCursor()` advances `diskSequence = nextSeq` (`N + 1`) at line 253 **before** `UPDATE revocation_cursor` commits to PostgreSQL.
  - `LocalRevocationJournal.covers(long sequence)` (line 143) checks strict equality `intact.get() && sequence == diskSequence`, and `DiscoveryCacheSnapshot.sequence()` (lines 38–40) runs inside `ISOLATION_REPEATABLE_READ, readOnly = true` snapshots and throws `ApiException.keywordSearchUnavailable()` (HTTP `503`) whenever `!journal.covers(seq)`.
  - **Deterministic failure modes under concurrency:**
    1. Whenever any candidate runs `DELETE /api/v1/resumes/{id}` or `DELETE /api/v1/profile`, between fsync (`diskSequence = N + 1`) and SQL commit, every concurrent search across all unrelated tenants sees committed `last_sequence = N != N + 1` and fails with **HTTP `503`**; concurrently, `EmbeddingMaterializationService.materialize()` throws an unhandled `ApiException`, breaking its `Result` contract and aborting the entire `EmbeddingMaterializationScheduler.pollSafely()` batch at line 63.
    2. Even after commit, any search whose `REPEATABLE_READ` snapshot began prior to commit and reaches `restore()` (`L245`) or `capture()` (`L278`) reads its pinned `last_sequence = N != N + 1` and throws **HTTP `503`** instead of returning a mismatch to recompute or skip `putPage()`.
- **Required Fix:**
  - Separate **genuine journal integrity/lag failure** (`!intact` or `seq > diskSequence` -> fail closed with `ApiException.keywordSearchUnavailable()`) from **normal MVCC skew / in-flight deletion commit** (`intact && seq < diskSequence` -> fail closed on **cache only**, returning a cache-bypass sentinel such as `OptionalLong.empty()` or `-1` so `ticket == null`, `restore()` returns `Optional.empty()` to recompute live from PostgreSQL, `capture()` skips `putPage()`, and `EmbeddingMaterializationService.materialize()` skips Redis and proceeds safely with PostgreSQL/provider without throwing `ApiException`).
  - Add unit/integration tests proving: (a) when `intact == true` and `seq < diskSequence`, search returns `200 OK` bypassing Redis (`0` cache reads/writes), `restore()` falls back to recomputation, `capture()` skips `putPage()`, and `materialize()` completes without throwing; (b) when `!intact` or `seq > diskSequence`, reads still fail closed.

### `TG46-R1-H2` (`HIGH` — Verifier & Trivy `TG046` Rego Bypasses / `SEC-STD-001` D7)
- **Locations:**
  - `docs/coordination/tasks/TG-046/verify.py:212-279`
  - `.github/workflows/ci.yml:237-273`
- **Issue (empirically proved via live Trivy `0.76.2` & in-memory mutation probes):**
  1. **Live Trivy `0.76.2` `TG046` Rego bypasses (3/3 reproduced with `exit=0`):**
     - Adding `entrypoint: ["redis-server"]` on `services.redis` (overrides `command`, silently disabling `--requirepass`, `--appendonly no`, `--save ""`, `--maxmemory 128mb`) passes `TG046`.
     - Adding `disable: true` under `services.redis.healthcheck` passes **both** `TG046` Rego and `TG-046/verify.py:verify_settings()`.
     - Adding `cap_add: ["NET_ADMIN"]` passes `TG046` Rego (likewise `devices`, `security_opt`, `mounts` are unchecked, and `backend.environment` `REDIS_ENABLED`/`REDIS_HOST`/`REDIS_PORT` are unchecked in `TG046`).
  2. **`TG-046/verify.py:verify_settings()` bypasses:**
     - `redis["healthcheck"]` keys are not constrained (allows `disable: true`).
     - `set(services)` is not constrained (allows adding a second unisolated `redis_public` service).
     - `backend/src/main/resources` is not checked for unexpected extra `application*.{yml,yaml,properties}` files (an added `application.properties` overrides `application.yml`).
  3. **`TG-046/verify.py:verify_ci()` bypasses:**
     - Replacing `aquasec/trivy:0.76.2 config --misconfig-scanners yaml --config-check /checks/tg046.rego` with a no-op (`BYPASS!! ci_fake_trivy_tg046`) or replacing the `TG046` Rego body with `safe if { true }` passes `verify_ci()`.
     - Adding `if: false` or `continue-on-error: true` on `backend-verify`, `compose-and-security-config`, or their `--rabbitmq-it` / `--redis-it` / `NFR-08` / Trivy steps passes `verify_ci()`.
     - Substring checks on `run` scripts do not strip `#` comments or require active `subprocess.run(..., check=True)`.
     - `require("6379:" not in ...)` misses `:6379` port mappings (e.g., `127.0.0.1:16380:6379`) or bare `"6379"`.
  4. **`TG-046/verify.py:verify_cache()` bypasses:**
     - Does not strip Java comments (`// ...`, `/* ... */`) before checking required guards/invalidation markers, and `LOG\s*\.\s*(?:warn|error)\s*\(` only catches a logger literally named `LOG`.
- **Required Fix:**
  - In `.github/workflows/ci.yml` (`TG046` Rego): add `not cache.entrypoint`, `not cache.cap_add`, `not cache.devices`, `not cache.security_opt`, `not cache.mounts`, `not cache.healthcheck.disable`, plus `backend.environment.REDIS_ENABLED == "true"`, `backend.environment.REDIS_HOST == "redis"`, `backend.environment.REDIS_PORT == "6379"`.
  - In `docs/coordination/tasks/TG-046/verify.py`:
    - Constrain `set(redis["healthcheck"]) == {"test", "interval", "timeout", "retries"}`, `set(services) == {"postgres", "rabbitmq", "redis", "backend", "frontend"}`, and exact inventory of `application*.{yml,yaml,properties}` under `backend/src/main/resources`.
    - In `verify_cache()`, strip Java comments before scanning for required guards/invalidation markers and reject any `.\s*(?:warn|error)\s*\(` logger call inside `discovery/cache/`.
    - In `verify_ci()`, forbid `if` / `continue-on-error` (other than explicit `!cancelled()` on NFR-08 and `always()` on log cleanup) on `backend-verify`, `compose-and-security-config`, and all required steps; strip shell/Python `#` comments before verifying `--rabbitmq-it`/`--redis-it` (`check=True`) and `aquasec/trivy:0.76.2 ... --config-check /checks/tg04[46].rego`; assert key structural clauses inside both `TG044` and `TG046` Rego bodies; reject any `:6379` or `6379:` exposure in `ci.yml`.
    - Keep `TG-044/verify.py` and `TG-045/verify.py` 100% byte-identical.

### `TG46-R1-M1` (`MEDIUM` — Startup Cache Rotation Skipped on 0-Entry Reconciliation / `SEC-STD-001` D4)
- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/shared/revocation/LocalRevocationJournal.java:135-139, 346-381`
  - `backend/src/main/java/com/talentgraph/ai/discovery/cache/CacheEpochs.java:88-103`
- **Issue:**
  - Non-deletion revocations and mutations (`OPT_OUT_PROFILE`, `DISABLE_ACCOUNT`, `DISABLE_COMPANY`, job edits/closures/suppression) do not append journal tombstones or advance `revocation_cursor.last_sequence`; they rely solely on `afterCommit()` bumping Redis epochs.
  - If the backend process crashes after PostgreSQL commits such a mutation and before `afterCommit()` writes to Redis (with Compose's persistent `CACHE_HMAC_KEY`), on restart `verifyAndReconcile()` sees `initialCursor.sequence() == journalSeq`, runs 0 replay iterations, and never calls `invalidation.replay()`. Pre-crash `qemb`/`demb` entries (up to 600 s) and empty `srch` pages (`refs = []`, 60 s) remain live in Redis after restart.
- **Required Fix:**
  - Unconditionally rotate the `GLOBAL` cache generation during `LocalRevocationJournal.verifyAndReconcile()` (when `db != null && txManager != null`) before opening readiness, even when `initialCursor.sequence() == journalSeq`.
  - Ensure `CacheEpochs.replay()` supports both active-transaction (`afterCommit()`) and non-transactional startup invocation cleanly (calling `bump(GLOBAL)` directly when no transaction synchronization is active, setting `dirty = true` fail-closed on Redis outage without breaking startup/readiness).
  - Add a test verifying `verifyAndReconcile()` invokes `invalidation.replay()` when `journalSeq == cursorSeq`.

### `TG46-R1-M2` (`MEDIUM` — `DISABLE_ACCOUNT` Does Not Invalidate Candidate Profile `demb` Epoch / `SEC-STD-001` D1 & D4)
- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/discovery/EmbeddingMaterializationService.java:94-97`
  - `backend/src/main/java/com/talentgraph/ai/discovery/cache/CacheEpochs.java:35-37, 74-76`
- **Issue:**
  - Profile `demb` entries are keyed with `owner = "PROFILE:" + row.ownerId()` (`profileId`), and `CacheEpochs.owner(scope)` computes `keys.tag("generation", global() + read(scope))` without folding in `account:<accountId>`.
  - `DISABLE_ACCOUNT` (`AccountModerationPort.toggleEnabled()` and `AdminPopulationGuard.change()`) calls only `invalidation.account(accountId)`, which bumps `account:<id>`, `CANDIDATE:<id>`, and `profiles` — leaving `PROFILE:<profileId>` `demb` entries untouched in Redis for up to 600 s.
- **Required Fix:**
  - Bind `account:<accountId>` into profile `demb` epoch derivation using `row.authorityId()` (already populated on `Snapshot` at `EmbeddingMaterializationRepository.java:83`), e.g., pass `"PROFILE:" + row.ownerId() + ":" + row.authorityId()` and fold `read("account:" + parts[2])` inside `CacheEpochs.owner()` (mirroring `CacheEpochs.authority()` for `COMPANY:<companyId>:<accountId>`), preserving the exact 7-module DAG.
  - Add unit (`ScopedDiscoveryCacheTest`) and live (`DiscoveryRedisIT`) assertions confirming `invalidation.account(accountId)` changes the profile `demb` key immediately.

### `TG46-R1-M3` (`MEDIUM` — Serialized Blocking `client.connect()` & Unclosed Stale Connection / `SEC-STD-001` D5)
- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/discovery/cache/RedisCacheStore.java:38-41, 71-74`
- **Issue:**
  - `RedisCacheStore.commands()` executes blocking `client.connect()` (up to `timeoutMs = 1000 ms`) while holding `synchronized (this)`. During a packet-drop / blackhole Redis outage, `N` concurrent threads queue serially behind the monitor (`N * timeoutMs` per lookup) instead of failing open immediately.
  - When `connection != null && !connection.isOpen()`, the closed `StatefulRedisConnection` is replaced without calling `connection.close()`.
- **Required Fix:**
  - Close any stale/closed `StatefulRedisConnection` safely before reconnecting.
  - Add a short bounded reconnect cooldown (e.g., atomic `nextReconnectNanos` backed off by at least `timeoutMs` on failed connect) so concurrent threads fail open immediately during an outage instead of piling up on serialized TCP connect timeouts.
  - Add a unit test proving repeated calls during the cooldown fail open immediately without invoking `connect()` again until cooldown expiry.

### `TG46-R1-L1` (`LOW` — Callback Coalescing, Null-Safe Revision Lookup & Opacity Test Completeness / `SEC-STD-001` D3 & D5)
- **Locations:**
  - `backend/src/main/java/com/talentgraph/ai/discovery/cache/CacheEpochs.java:93-103`
  - `backend/src/main/java/com/talentgraph/ai/discovery/DiscoveryCacheSnapshot.java:62`
  - `backend/src/test/java/com/talentgraph/ai/DiscoveryRedisIT.java:375-384`
- **Issue & Required Fix:**
  1. Coalesce pending scope invalidations per transaction in `CacheEpochs.schedule(...)` (via a transaction-bound set in `TransactionSynchronizationManager`) so bulk mutations (e.g., re-enabling a company with `N` eligible jobs) register one `afterCommit()` callback with deduplicated scopes instead of `N` duplicate callbacks issuing `3 * N` `SETEX` commands.
  2. Guard `versions.get(id)` against `null` in `DiscoveryCacheSnapshot.references()` (`L62`) before unboxing to `long` so any missing `search_document` row returns cleanly rather than throwing `NullPointerException`.
  3. Expand `DiscoveryRedisIT` Test 2's Redis key/value opacity assertions (`L375-384`) to also check `second.id()`, `recruiter.id()`, `otherRecruiter.id()`, `OTHER`, `"Hue"`, and `"Synthetic Studio"`.

---

## Handoff Decision (Round 1)

- **Execution & DB Slots:** Returned to **Codex** to remediate **`TG46-R1-H1`**, **`TG46-R1-H2`**, **`TG46-R1-M1`**, **`TG46-R1-M2`**, **`TG46-R1-M3`**, and **`TG46-R1-L1`** in **`TG-046 v0.2.0`**.
- **Required Before Round 2 Review:** Re-run full Maven unit, uninterrupted host PostgreSQL 18 IT, live Docker `TG-045/verify.py --rabbitmq-it` (`12/12`), live Docker `TG-046/verify.py --redis-it` (`8/8` proving `>= 60%` dedup reduction & `USD 0.000000`), 4-log `NFR-08`, frontend (`format:check`, `lint`, `typecheck`, `75/75` Vitest, `build`), Compose + Trivy `0.76.2` (both Dockerfiles + hardened `TG044`/`TG046` Rego + negative Rego probes), `TG-046/verify.py` (with expanded negative probes), dynamic CI selector, `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, and CI-parity Gitleaks (`0` leaks); update [IMPLEMENTATION-REPORT.md](IMPLEMENTATION-REPORT.md) with the Round 1 remediation table and fresh canonical non-Markdown `raw_digest` SHA-256; keep changes unstaged/uncommitted and return slots via [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md).

---

## Round 2 — `TG-046 v0.2.0` (`2026-12-24`)

- **Audited Non-Markdown Fingerprint (`40` files, canonical `raw_digest` SHA-256):**
  `8777a7908ca8c75586f89fd2cada1711ccdfc3e38cd2377128864565d0c68778` — **EXACT MATCH** with [IMPLEMENTATION-REPORT.md](IMPLEMENTATION-REPORT.md) (`0` staged files, `0` protected-baseline modifications, `0` Flyway migration changes, `TG-044/verify.py` and `TG-045/verify.py` 100% byte-identical).
- **Verdict:** **`REVIEW_PASS`** (**`0` open findings**, **`6/6` Round 1 findings VERIFIED CLOSED**, **`8/8` `SEC-STD-001` dimensions PASS**).

### Independent Verification Summary (Round 2)

| Gate | Independent Result |
| --- | --- |
| Canonical SHA-256 (`40` non-Markdown files) & `git diff --check` | **PASS** — exact match (`8777a790...`), `0` staged files, `0` whitespace errors |
| Protected Baselines (`V1`–`V9`, 6 Phase 1 docs, 4 archives, `TG-044/verify.py`, `TG-045/verify.py`, `frontend/`, `eval/`, `fixtures/synthetic/`, protected Java & taxonomies) | **PASS** — 100% byte-identical vs `0bd66681` |
| Maven Unit & MockMvc (`mvn.cmd -o -B test`) + UTF-8 `NFR-08` log check | **PASS** — **`620/620`** PASS (`143.6 s`), `0` warnings, `0` leaks, correlated `correlationId` verified |
| Live Disposable Docker Redis IT (`TG-046/verify.py --redis-it`) | **PASS** — **`8/8`** PASS (`150.3 s`, `pgvector:pg18` + `redis:7.4.2-alpine` + `maven:3.9-eclipse-temurin-21`), `0` host ports, `calls=60/4` (`93.3333% >= 60%` reduction), `settled=0.000000`, `0` warnings, `0` leaks, clean teardown verified empty (`0` `tg046-*` containers/networks) |
| Live Disposable Docker RabbitMQ IT (`TG-045/verify.py --rabbitmq-it`) | **PASS** — **`12/12`** PASS (`150.4 s`), `0` host ports, `0` warnings, `0` leaks, clean teardown verified empty (`0` `tg045-*` containers/networks) |
| Uninterrupted Host PostgreSQL 18 IT (`-Dgroups=postgres-it`, Flyway `V1`–`V9`) | **PASS** — **`122/122`** PASS (`642.5 s`, `14/14` schema/Flyway, `7/7` `ResumeUploadAndCleanupIT` in `21.90 s`), `0` warnings, `0` leaks, Redis disabled |
| Strict CI 4-Log `NFR-08` Scan (`unit.log`, `postgres.log`, `rabbitmq.log`, `redis.log`) | **PASS** — `0` warnings, `0` credential/JWT/query leaks, correlated `resume_delivery` & `discovery_cache op=srch status=hit` verified |
| Frontend (`format:check` incl. Java Prettier, `lint`, `typecheck`, Vitest, `build`) | **PASS** — **`75/75`** Vitest (`16/16` files), Vite production build clean (`9.09 s`) |
| Infrastructure (`docker compose config`, Trivy `0.76.2` Dockerfiles, `TG044`/`TG046` Rego & adversarial Rego probes) | **PASS** — `0` HIGH/CRITICAL on both Dockerfiles; `TG044` & `TG046` `PASS` on live Compose; **`6/6` independent adversarial `TG046` Rego probes explicitly blocked (`exit=1`, `TG046 FAIL`)** (`entrypoint`, `redis.healthcheck.disable`, `cap_add`, extra `redis_public` service, `REDIS_ENABLED: "false"`, `security_opt`) |
| Governance (`TG-046/verify.py`, `--negative-probes`, dynamic CI selector, `verify_cr002.py`, `test_scheduler.py`) | **PASS** — `1,472` Markdown links/anchors clean; **`46/46`** built-in negative probes rejected + **`17/17`** independent adversarial mutation probes blocked (`0` bypasses); dynamic CI latest selector, standalone CR-002, and scheduler checks all PASS |
| CI-Parity Gitleaks (`gitleaks dir . --config .gitleaks.toml --redact --no-banner`) | **PASS** — `0` leaks across `660` files (`5.89 MB`) |

### Round 1 Findings Closure Verification (6/6 VERIFIED CLOSED)

| Finding | Severity | Verification Evidence in `v0.2.0` | Status |
| --- | --- | --- | --- |
| `TG46-R1-H1` | HIGH | `LocalRevocationJournal.coverage(seq)` distinguishes `CURRENT`, `OLDER_SNAPSHOT`, and `UNAVAILABLE` under `fileLock`; `DiscoveryCacheSnapshot.sequence()` returns `-1` for `OLDER_SNAPSHOT` and throws `503` only on `UNAVAILABLE` (`!intact` or `seq > diskSequence`); `KeywordSearchService`, `SemanticQueryEmbedding`, and `EmbeddingMaterializationService` cleanly bypass Redis (`ticket = null`, clear rejected hit ticket, skip `putPage()`, materialize without throwing `ApiException`). Verified live in `DiscoveryRedisIT` Test 7 (in-flight uncommitted membership append + rollback `503` + replay) and `LocalRevocationJournalTest` / `SemanticSearchServiceTest`. | **CLOSED** |
| `TG46-R1-H2` | HIGH | `TG046` Rego in `.github/workflows/ci.yml` locks exact service set, `cache` & `cache.healthcheck` key sets, `not cache.entrypoint/cap_add/devices/security_opt/mounts/healthcheck.disable`, and `backend.environment.REDIS_ENABLED/HOST/PORT`. `TG-046/verify.py` adds `verify_inventory()`, comment-stripped `java_code()`, logger-agnostic `\.\s*(?:warn\|error)\s*\(`, unconditional job/step checks, Python AST equality for live runners, exact `TG044`/`TG046` Trivy & Rego checks, and `(?<![0-9])6379(?![0-9])`. Verified via `46/46` built-in probes, `17/17` independent verifier mutation probes (`0` bypasses), and `6/6` live Trivy `0.76.2` `TG046` Rego probes (`6/6` `TG046 FAIL`). | **CLOSED** |
| `TG46-R1-M1` | MEDIUM | `LocalRevocationJournal.verifyAndReconcile()` unconditionally invokes `invalidation.replay()` before `intact.set(true)` even when `initialCursor.sequence() == journalSeq`; `CacheEpochs.replay()` handles both transactional (`schedule(GLOBAL)`) and non-transactional (`bump(List.of(GLOBAL))`) startup paths safely with fail-open `failedBumps`. Verified in `DiscoveryRedisIT` Test 7 and `ScopedDiscoveryCacheTest`. | **CLOSED** |
| `TG46-R1-M2` | MEDIUM | `EmbeddingMaterializationService` passes `"PROFILE:" + row.ownerId() + ":" + row.authorityId()` and `CacheEpochs.owner()` validates all 3 segments and folds `global() + read("PROFILE:" + parts[1]) + read("account:" + parts[2])`. Verified in `ScopedDiscoveryCacheTest` and live `DiscoveryRedisIT` Test 5 (`DISABLE_ACCOUNT` immediately rotates profile `demb` key with fixed cursor). | **CLOSED** |
| `TG46-R1-M3` | MEDIUM | `RedisCacheStore.commands()` uses a lock-free `volatile` fast path, `reconnect.tryLock()` immediate fail-open for concurrent callers, closes stale handles before `client.connect()`, and applies a monotonic signed-diff cooldown (`nanoTime.getAsLong() - nextReconnectNanos < 0`). Verified in `RedisCacheStoreTest` (concurrent latch bypass + fake-clock stale close & cooldown). | **CLOSED** |
| `TG46-R1-L1` | LOW | `CacheEpochs.schedule()` coalesces duplicate scopes into one `Pending` `TransactionSynchronization` per transaction; `DiscoveryCacheSnapshot.references()` and `KeywordSearchService.capture()` guard missing source revisions without NPE or false empty cache entries; `DiscoveryRedisIT` Test 2 asserts key/value opacity across all primary and secondary fixture IDs/strings. Verified in unit + live Redis tests. | **CLOSED** |

### `SEC-STD-001` 8-Dimension Assessment (Round 2 — `8/8` PASS)

| Dimension | Status |
| --- | --- |
| D1 — AuthN/AuthZ & Tenant Isolation | **PASS** |
| D2 — Injection & Input Validation | **PASS** |
| D3 — Cryptography, Secrets & Privacy | **PASS** |
| D4 — Transaction Boundaries, Concurrency & Data Lifecycle | **PASS** |
| D5 — Resource Bounds & DoS Resilience | **PASS** |
| D6 — Error Handling & `NFR-08` Observability | **PASS** |
| D7 — Config, Infrastructure & Baseline Integrity | **PASS** |
| D8 — Budget & Zero Unapproved Spend (`CR-002`) | **PASS** |

## Handoff Decision (Round 2)

- **Verdict:** **`REVIEW_PASS`** (`TG-046 v0.2.0` cleared for delegated technical acceptance `46/58`, Phase 7 `3/8`, `M7.1` `3/4`, cumulative spend `USD 0.00 / USD 20.00`).
- **Execution & DB Slots:** Returned cleanly to **Codex** via [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md) to sync all 7 official trackers, verify staged 40-file canonical `raw_digest == 8777a7908ca8c75586f89fd2cada1711ccdfc3e38cd2377128864565d0c68778`, `TG-046/verify.py`, `verify_cr002.py`, `git diff --cached --check`, and `gitleaks protect --staged` (`0` leaks), create a single local commit on `feature/TG-046-redis-embedding-dedup` (no push/merge), and create + checkout `feature/TG-047-db-vector-index-optimization` returning execution & DB slots to Antigravity for `TG-047/TASK-BRIEF.md`. [Interview notes](INTERVIEW-NOTES.md)

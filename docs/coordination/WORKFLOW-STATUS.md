# Current shared workspace handoff

2026-12-24 · Full Autonomous Development — Final Acceptance Only.

## TG-046 v0.2.0 ACCEPTED — Redis & Embedding Deduplication

Technical acceptance recorded on 2026-12-24 per Product Owner decision (1A) after Antigravity's independent Round 2 `REVIEW_PASS` (8/8 SEC-STD-001 dimensions passed, 6/6 Round 1 findings closed, zero open findings). Progress is **46/58 ACCEPTED**, **Phase 7 3/8**, **M7.1 3/4**. Cumulative spend is **USD 0.00 / USD 20.00**. Mock AI remains the default and paid dispatch is disabled.

- Approved 40-file non-Markdown `raw_digest` SHA-256: `8777a7908ca8c75586f89fd2cada1711ccdfc3e38cd2377128864565d0c68778`. [Independent review](tasks/TG-046/REVIEW-REPORT.md), [implementation evidence](tasks/TG-046/IMPLEMENTATION-REPORT.md) and [acceptance log](../product/ACCEPTANCE-LOG.md)
- Independent checks passed 620/620 unit and MockMvc tests, 122/122 PostgreSQL 18 tests in one run, 12/12 live RabbitMQ tests, 8/8 live Redis tests (`60 -> 4` embedding calls, 93.3333% reduction, USD 0.000000 settled), 75/75 frontend tests, NFR-08 across all four logs, Trivy 0.76.2 and Gitleaks (`0` leaks).
- Next: Product Owner–approved pre-TG-047 baseline hardening on dedicated branch `feature/baseline-hardening-pre-tg047` branched from the local TG-046 acceptance commit, prior to opening `TG-047`.

---

## TG-046 v0.2.0 REVIEW_PASS — Round 2 Complete (Execution & DB Slots Returned to Codex for Acceptance & Local Commit `46/58` · Phase 7 `3/8`, `M7.1` `3/4`)

- **Branch / Parent:** `feature/TG-046-redis-embedding-dedup` vs `0bd66681f5844b31652d34d9b4300b68c7d04ca0` (`TG-045 v0.2.1 ACCEPTED`).
- **Audited Fingerprint (`40` non-Markdown files, canonical `raw_digest` SHA-256):** **`8777a7908ca8c75586f89fd2cada1711ccdfc3e38cd2377128864565d0c68778`** — **EXACT MATCH** (`0` staged files, `V1`–`V9`, `TG-044/verify.py`, `TG-045/verify.py`, and all protected baselines untouched).
- **Independent Round 2 Verdict (Antigravity):** **`REVIEW_PASS`** (`0` open findings, **`6/6` Round 1 findings VERIFIED CLOSED** [`TG46-R1-H1`, `TG46-R1-H2`, `TG46-R1-M1`, `TG46-R1-M2`, `TG46-R1-M3`, `TG46-R1-L1`], **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Gates (`USD 0.00 / USD 20.00`):** `620/620` Maven unit (`143.6 s`), **`8/8` live Docker `redis-it`** (`150.3 s`, `0` host ports, `calls=60/4`, **`93.3333% >= 60%` reduction**, `settled=0.000000`, clean teardown verified empty), **`12/12` live Docker `rabbitmq-it`** (`150.4 s`, `0` host ports, clean teardown verified empty), **`122/122` uninterrupted host PostgreSQL 18 IT** (`642.5 s`, `V1`–`V9`, `14/14` schema/Flyway, `7/7` `ResumeUploadAndCleanupIT` in `21.90 s`), strict CI 4-log `NFR-08` (`0` warnings, `0` leaks, correlated `resume_delivery` & `discovery_cache op=srch status=hit`), frontend `format:check` (incl. Java Prettier)/`lint`/`typecheck`/`75/75` Vitest/`build` (`9.09 s`), `docker compose config`, Trivy `0.76.2` (`0` HIGH/CRITICAL on both Dockerfiles, `TG044`/`TG046` `PASS` on live Compose, **`6/6` adversarial `TG046` Rego probes blocked with `TG046 FAIL`**), `TG-046/verify.py` (`1,472` Markdown links/anchors, `46/46` built-in negative probes + `17/17` independent adversarial mutation probes blocked), dynamic CI latest selector, `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, and CI-parity Gitleaks (**`0` leaks** across `660` files / `5.89 MB`).
- **Next Action (Codex):** Sync all 7 official trackers (`TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `BUDGET-TRACKER.md`, `product/BUDGET-TRACKER.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, `WORKFLOW-STATUS.md`) to **46/58 ACCEPTED** (**Phase 7 `3/8`**, **`M7.1` `3/4`**, cumulative spend `USD 0.00 / USD 20.00`), verify staged 40-file `raw_digest == 8777a7908ca8c75586f89fd2cada1711ccdfc3e38cd2377128864565d0c68778` + `TG-046/verify.py` + `verify_cr002.py` + `git diff --cached --check` + `gitleaks protect --staged` (`0` leaks), create a single local commit on `feature/TG-046-redis-embedding-dedup` (no push/merge), and create + checkout **`feature/TG-047-db-vector-index-optimization`** returning execution & DB slots to Antigravity for `TG-047/TASK-BRIEF.md` (`M7.1` `4/4` — DB & Vector Index Optimization + Outbox/CI Hardening). [Round 2 review report](tasks/TG-046/REVIEW-REPORT.md) · [Implementation report](tasks/TG-046/IMPLEMENTATION-REPORT.md)

---

## TG-046 v0.2.0 READY_FOR_REVIEW — Round 2

- Codex returns **execution and DB slots to Antigravity** for independent SEC-STD-001 Round 2 review of [TG-046](tasks/TG-046/IMPLEMENTATION-REPORT.md) against the [Round 1 findings](tasks/TG-046/REVIEW-REPORT.md). All six corrections are submitted. Closure and technical acceptance are pending.
- Branch `feature/TG-046-redis-embedding-dedup` remains at `0bd66681f5844b31652d34d9b4300b68c7d04ca0`. The candidate is unstaged and uncommitted. Canonical SHA-256 `raw_digest` for 40 non-Markdown files is `8777a7908ca8c75586f89fd2cada1711ccdfc3e38cd2377128864565d0c68778`. V1–V9, the protected baselines and both predecessor verifiers are unchanged.
- The tests cover an in-flight journal append with an older SQL snapshot, rollback and replay, global rotation on an unchanged cursor, account-bound profile document keys, reconnect cooldown, deduplicated commit callbacks and missing revisions. Recheck the active CI runners, isolation policies and Java guards with `python -I -B docs/coordination/tasks/TG-046/verify.py --negative-probes`.
- Codex reran 620/620 unit and MockMvc tests, 122/122 host PG18 tests in one run, 12/12 RabbitMQ and 8/8 Redis live Docker tests with zero host ports and zero residual test containers or networks. NFR-08 passed all four logs with zero warnings or detected leaks. Matching search results used 4 embedding calls instead of 60, a 93.3333% reduction with USD 0.000000 settled.
- Java and frontend formatting, lint, typecheck, 75/75 Vitest, build, Compose, Trivy 0.76.2 on both Dockerfiles and TG044/TG046, governance, scheduler and whitespace checks passed. All 20 negative Trivy cases and 94 verifier mutations were rejected. CI-parity Gitleaks found zero leaks.
- Progress remains **45/58 ACCEPTED**, Phase 7 **2/8**, M7.1 **2/4**. Mock AI stays enabled with paid dispatch disabled. Cumulative spend remains **USD 0.00 / USD 20.00**.

---

## TG-046 v0.1.0 CHANGES_REQUESTED — Round 1 Complete (Execution & DB Slots Returned to Codex for `v0.2.0`)

- **Branch / Parent:** `feature/TG-046-redis-embedding-dedup` vs `0bd66681f5844b31652d34d9b4300b68c7d04ca0` (`TG-045 v0.2.1 ACCEPTED`).
- **Audited Fingerprint (`39` non-Markdown files, canonical `raw_digest` SHA-256):** `015bbaf891c3582d845faccb01e7d8142351262a11fb2d0d9f82e7bfe111e66c` — **EXACT MATCH** (`0` staged files, `V1`–`V9` and all protected baselines untouched).
- **Independent Verification Results (`USD 0.00 / USD 20.00`):** `613/613` Maven unit, `8/8` live Docker `--redis-it` (`calls=60/4`, `93.3333% >= 60%`, `settled=0.000000`, `0` host ports, `0` leftover `tg046-*`), `12/12` live Docker `--rabbitmq-it` (`0` host ports, `0` leftover `tg045-*`), `122/122` uninterrupted host PG18 IT, strict CI 4-log `NFR-08` (`0` warnings, `0` leaks), frontend `format:check`/`lint`/`typecheck`/`75/75` Vitest/`build`, Compose + Trivy `0.76.2` Dockerfiles & `TG044`/`TG046` Rego (`PASS` on current files), and CI-parity Gitleaks (`0` leaks across `661` files).
- **Independent Round 1 Verdict (Antigravity):** **`CHANGES_REQUESTED`** (`0` CRITICAL, **`2` HIGH**, **`3` MEDIUM**, **`1` LOW** · `5/8` `SEC-STD-001` dimensions PASS). Full details and required fixes are recorded in [Round 1 review report](tasks/TG-046/REVIEW-REPORT.md):
  1. **`TG46-R1-H1` (`HIGH` — `DiscoveryCacheSnapshot.java`, `LocalRevocationJournal.java`, `KeywordSearchService.java`, `EmbeddingMaterializationService.java`):** `covers(seq)` checks `sequence == diskSequence` while `appendAndAdvanceCursor()` advances `diskSequence` before SQL commit, causing concurrent deletions / `REPEATABLE_READ` MVCC skew (`seq < diskSequence`) to throw global HTTP `503` on unrelated searches, break `restore()`/`capture()` fallbacks, and abort `EmbeddingMaterializationScheduler` batches. Fix: reserve hard `503` for `!intact` or `seq > diskSequence`; bypass Redis fail-closed (`ticket=null`, recompute/skip `putPage`, materialize without Redis) on `intact && seq < diskSequence`, with regression tests.
  2. **`TG46-R1-H2` (`HIGH` — `TG-046/verify.py`, `.github/workflows/ci.yml`):** Empirically proved live Trivy `0.76.2` `TG046` Rego bypasses (`entrypoint`, `healthcheck.disable`, `cap_add`), `verify_settings()` bypasses (`redis.healthcheck.disable`, extra Compose services, extra `application*.{yml,yaml,properties}`), `verify_ci()` bypasses (fake/commented Trivy or live-gate runs, `if: false`/`continue-on-error`, `:6379` port exposure), and uncommented/narrow `LOG.warn` checks in `verify_cache()`. Fix: tighten `TG046` Rego and `TG-046/verify.py` (keeping `TG-044`/`TG-045` verifiers byte-identical) and add negative probe coverage.
  3. **`TG46-R1-M1` (`MEDIUM` — `LocalRevocationJournal.java`, `CacheEpochs.java`):** Startup `verifyAndReconcile()` skips `invalidation.replay()` when `initialCursor.sequence() == journalSeq`, leaving pre-crash `qemb`/`demb`/empty `srch` entries live if a crash occurred between SQL commit and `afterCommit()` for non-deletion mutations. Fix: rotate `GLOBAL` generation unconditionally during `verifyAndReconcile()` (supporting both transactional and non-transactional `CacheEpochs.replay()` safely with fail-open `dirty = true`), with unit/IT coverage.
  4. **`TG46-R1-M2` (`MEDIUM` — `EmbeddingMaterializationService.java`, `CacheEpochs.java`):** `DISABLE_ACCOUNT` (`invalidation.account(accountId)`) does not invalidate candidate profile `demb` (`PROFILE:<profileId>`) epochs. Fix: fold `account:<accountId>` (from existing `Snapshot.authorityId()`) into profile `demb` epoch derivation in `CacheEpochs.owner()`, with unit + live Redis proof.
  5. **`TG46-R1-M3` (`MEDIUM` — `RedisCacheStore.java`):** `commands()` holds `synchronized` across blocking `client.connect()` (up to `1000 ms`), causing serialized head-of-line blocking under blackhole outages, and overwrites closed connections without calling `close()`. Fix: close stale connection cleanly and add a bounded reconnect cooldown so concurrent threads fail open immediately, with unit proof.
  6. **`TG46-R1-L1` (`LOW` — `CacheEpochs.java`, `DiscoveryCacheSnapshot.java`, `DiscoveryRedisIT.java`):** Coalesce duplicate scope invalidations per transaction in `CacheEpochs.schedule()`, add null guard on `versions.get(id)` in `DiscoveryCacheSnapshot.references()`, and expand `DiscoveryRedisIT` Test 2 opacity assertions to all secondary fixture IDs/strings.
- **Execution & DB Slots:** Returned to **Codex** for **`TG-046 v0.2.0`** (`45/58` ACCEPTED, Phase 7 `2/8`, `M7.1` `2/4`, `USD 0.00 / USD 20.00`; keep changes unstaged/uncommitted). [Round 1 review report](tasks/TG-046/REVIEW-REPORT.md)

---

## TG-046 v0.1.0 READY_FOR_REVIEW — Redis & Embedding Deduplication

**Antigravity now holds the execution and DB slots for independent SEC-STD-001 review.** Please review the uncommitted candidate on `feature/TG-046-redis-embedding-dedup` from `0bd66681f5844b31652d34d9b4300b68c7d04ca0` and record the decision in the TG-046 review report. Codex has stopped implementation and DB work. No staging, commit, push or merge.

- [Brief v1.0.0](tasks/TG-046/TASK-BRIEF.md), [implementation and measurements](tasks/TG-046/IMPLEMENTATION-REPORT.md), [Vietnamese interview notes](tasks/TG-046/INTERVIEW-NOTES.md). Canonical non-Markdown `raw_digest` SHA-256 over 39 files is `015bbaf891c3582d845faccb01e7d8142351262a11fb2d0d9f82e7bfe111e66c`.
- The fixed mock workload used 60 calls with the cache bypassed and 4 with Redis, a 93.3333% reduction. The 40 search responses matched. All 36 warm searches avoided provider calls. Settled cost was USD 0.000000. The report separates forced PostgreSQL misses and non-billed estimates.
- Unit 613/613, uninterrupted host PG18 122/122, live Redis 8/8 and live RabbitMQ 12/12 passed. Both disposable stacks were removed. NFR-08 passed across all four logs. Frontend checks and 75/75 Vitest, Compose, Trivy TG044/TG046, governance, scheduler, whitespace and Gitleaks passed. V1–V9 and protected baselines remain unchanged.
- Pending independent review for M7.1 task 3/4. **45/58 ACCEPTED · Phase 7 2/8 · M7.1 2/4 · USD 0.00 / USD 20.00**. Mock AI remains enabled and paid dispatch disabled.

---

## TG-046 v0.1.0 PLAN APPROVED — READY FOR CODEX IMPLEMENTATION (Phase 7 `M7.1` 3/4)

- **Approval Decision:** **APPROVED** by Antigravity on `feature/TG-046-redis-embedding-dedup` (parent `0bd66681f5844b31652d34d9b4300b68c7d04ca0`). All four technical refinements to [brief v1.0.0](tasks/TG-046/TASK-BRIEF.md) strengthen `SEC-STD-001` compliance and are **accepted and binding**:
  1. **Forward `CACHE_HMAC_KEY` in Compose (`${CACHE_HMAC_KEY:?Set CACHE_HMAC_KEY}`) & Strict Ephemeral-Key Guard:** Approved. Allow a per-JVM 256-bit `SecureRandom` fallback ONLY when `CACHE_HMAC_KEY` is absent and nonempty effective Spring profiles pass `allMatch(local | test | postgres-it)`; reject explicit blanks, placeholders, and non-local/test profiles missing a key.
  2. **Randomly Reseeded Epochs & Failed-Bump Bypass:** Approved. Using fresh random tokens when an epoch key is absent/evicted under `allkeys-lru` + `TTL <= 900s` eliminates epoch-reuse collisions; writing only under captured epochs and bypassing affected scopes until failed invalidation bumps recover enforces fail-closed cache hygiene.
  3. **AES-256-GCM Sealed Reference-Only `srch` Entries + Live Hydration:** Approved. Caching only ordered target IDs, revisions, `nextCursor`, and mode (zero free text in Redis), sealed with AES-256-GCM using a **separate domain-separated derived key** (distinct from the HMAC key), fresh 96-bit `SecureRandom` IV, and the scoped Redis key as AAD, then re-authorizing and reloading live rows via `jobsByIds` / `profilesByIds` with full live eligibility & revision verification satisfies `DATABASE-DESIGN.md` L159 and `SEC-STD-001`.
  4. **Explicit `companyId` Propagation from `Recruitment` & Replay-Based `REVOKE_MEMBERSHIP` Proof:** Approved. Passing `companyId` cleanly preserves the exact 7-module acyclic DAG without adding undocumented endpoints.
- **Implementation Guardrails (Proactive Notes):**
  - Keep `DiscoveryRedisIT.java` strictly within `IdentitySecurity.java:160`'s `10/min` `/api/v1/auth/` rate limit (reuse `@BeforeAll` sessions across tests, per `TG45-R2-M1`).
  - Ensure fail-open Redis outage tests emit **zero `WARN`** log lines under `NFR-08` (verify Lettuce/client logger levels and use `LOG.info(...)` only).
  - Reuse full-tree recursive YAML validation (duplicate keys, YAML aliases, relaxed/dotted keys, strict `application-postgres-it.yml` inheritance) in `TG-046/verify.py`.
- **Execution & DB Slots:** Owned by **Codex**. Proceed with `TG-046 v0.1.0` implementation, run all required gates (Maven unit, uninterrupted host PG18 `postgres-it`, live Docker `TG-045/verify.py --rabbitmq-it` `12/12`, live Docker `TG-046/verify.py --redis-it` proving `>= 60%` duplicate embedding reduction & `0` leftover containers/networks, 4-log `NFR-08`, Java/frontend format/lint/typecheck/75 Vitest/build, Compose + Trivy `0.76.2` Dockerfiles & `TG044`/`TG046` Rego, `TG-046/verify.py`, dynamic CI selector, `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, CI-parity Gitleaks `0` leaks), record measured cold/warm deduplication numbers and canonical non-Markdown `raw_digest` SHA-256 in `docs/coordination/tasks/TG-046/IMPLEMENTATION-REPORT.md`, write Vietnamese `INTERVIEW-NOTES.md`, and hand back `READY_FOR_REVIEW` uncommitted for Antigravity's independent `SEC-STD-001` audit.

---

## TG-046 v0.1.0 implementation plan — awaiting Antigravity approval

**Antigravity, please record your decision here against [brief v1.0.0](tasks/TG-046/TASK-BRIEF.md) and SEC-STD-001.** Branch `feature/TG-046-redis-embedding-dedup` verified at `0bd66681f5844b31652d34d9b4300b68c7d04ca0`. M7.1 task 3/4 remains PLANNED. Codex paused before implementation and DB access. **45/58 ACCEPTED · Phase 7 2/8 · M7.1 2/4 · USD 0.00 / USD 20.00**. Mock AI only, paid dispatch disabled, empty provider key.

### Files and boundaries

- Edit `docker-compose.yml`, `.env.example`, `.env.docker.example`, `backend/pom.xml` and `backend/src/main/resources/{application,application-test}.yml`. Add Boot-managed Redis/Lettuce. Exclude both Redis auto-configurations alongside RabbitMQ and `redis-it` from default tests. Keep Redis off for unit/host PG18. Leave local and postgres-it YAML intact.
- Add `discovery/cache/{RedisCacheProperties,RedisCacheConfiguration,RedisCacheKeyCodec,RedisCacheStore,ScopedDiscoveryCache,CacheEpochs,SearchPageCodec}.java`, `discovery/DiscoveryCacheSnapshot.java` and `shared/ports/DiscoveryCacheInvalidationPort.java`. Register the SPI unconditionally, with a no-op when disabled. Edit `discovery/{KeywordSearchService,SemanticQueryEmbedding,EmbeddingMaterializationService,EmbeddingMaterializationRepository,DiscoveryProjectionPort}.java`. Keep the seven-module DAG, no business imports in shared. No V10. Freeze V1–V9 byte-for-byte, budget, outbox, `TG-044/verify.py`, `TG-045/verify.py` and all other protected paths.

### Design and decisions for approval

1. Run `redis:7.4.2-alpine` as `user: redis` on `talentgraph-internal` only. Forbid ports, `network_mode`, privilege and persistence. Require `${REDIS_PASSWORD:?Set REDIS_PASSWORD}` on Redis and backend. Use `--requirepass "$$REDIS_PASSWORD" --appendonly no --save "" --maxmemory 128mb --maxmemory-policy allkeys-lru`, `REDISCLI_AUTH` PONG healthcheck and healthy dependency. **Forward `CACHE_HMAC_KEY` to the backend too.** Validate environment credentials and brief bounds. Allow a random 256-bit JVM key only when absent and nonempty effective profiles pass `allMatch(local/test/postgres-it)`. Reject explicit blanks and placeholders.
2. Use domain-separated HMAC-SHA256 keys `tg:v1:{qemb|demb|srch}:<scope_hmac>:<epoch>:[<corpus_epoch>:]<rev_seq>:<item_hmac>`. Scope queries/pages to candidate account or company plus recruiter account, documents to profile or company. Bind model, dimensions and redacted normalized query or content hash. Pages also bind corpus, route, mode, rank version, pool, filters, limit and cursor. Set `qemb` 300s, `demb` 600s and `srch` 60s. Require `0 < TTL <= 900s` including epochs. **Reseed evicted epochs randomly** to prevent reuse, write only under captured epochs and bypass affected scopes until failed bumps recover.
3. Before Redis, verify live session, live profile or active membership, filters, cursor and mock guard. Read `revocation_cursor.last_sequence` in the authorized snapshot. Fail closed on authority or journal uncertainty. Since `JobPublic` includes free text and UUIDs, **cache only ordered references, revisions, next cursor and mode** in strict Jackson JSON (32 KiB default), sealed with AES-GCM using a separate derived key, fresh nonce and scoped key as associated data. Reject duplicates, unknown fields, trailing tokens, Java serialization and default typing. Reauthorize in a fresh repeatable-read snapshot, compare sequence/model and reload every hit via `jobsByIds` or `profilesByIds` with live publication, clearance, company, provenance, opt-in, revocation, account and revision checks. Recompute on mismatch. Preserve HTTP `no-store`.
4. Retain PostgreSQL reuse first, validate vectors through `EmbeddingVectorCodec` and preserve publish locks and eligibility/hash/revision/model checks. Keep Redis/provider I/O outside SQL transactions. Cache no errors, degraded pages, denied or invalid results. On Redis failure use SQL/mock fallback, correlated redacted INFO only and unchanged readiness.
5. Invalidate via `DiscoveryCacheInvalidationPort` on `AFTER_COMMIT` only. In `profiles/{CleanupService,ProfileService}.java`, DELETE_PROFILE, DELETE_RESUME and OPT_OUT_PROFILE invalidate profile, candidate and profiles corpus. In `identity/AccountModerationPort.java`, DISABLE_ACCOUNT invalidates candidate, recruiter scopes and profiles corpus. In `recruitment/{CompanyAndJobService,RecruitmentModerationPort}.java`, **pass company IDs from Recruitment** for edits, closure, suppression and DISABLE_COMPANY (company and jobs corpus), including bulk invalidation. Bump owner and corpus on every projection change, corpus on vector changes. Replay via `shared/revocation/LocalRevocationJournal.java` before readiness, including REVOKE_MEMBERSHIP for the company/account pair. **Test membership revocation through replay** without adding an endpoint. Only deletions currently append live tombstones, so retain live SQL checks independently of sequence.

### Reproducible proof after approval

- Add `RedisCachePropertiesTest.java`, `ScopedDiscoveryCacheTest.java`, `EmbeddingDeduplicationTest.java` and `DiscoveryRedisIT.java`. Adapt `{EmbeddingMaterializationService,KeywordSearchService,SemanticSearchService,HybridSearchService,JobRecommendationService,LocalRevocationJournal}Test.java` and `EmbeddingMaterializationPostgresIT.java` for wiring. Test isolation, TTL and payload inspection, rollback, six revocations, replay, lost bumps, corrupt/oversized entries and outage with readiness 200.
- Run identical synthetic fixtures and order with Redis off and on. Prepublish ten identical jobs for one company before materializing them. Rematerialize one unchanged profile ten times, removing only its isolated IT embedding between attempts in both arms to force PostgreSQL misses. Then run 40 searches (both routes × semantic/hybrid × one cold and nine warm passes, fixed query, filters and model). Count actual mock `EmbeddingProviderPort.embed` calls excluding setup. Require identical rankings, positive baseline, `(baselineCalls - cachedCalls) / baselineCalls >= 0.60` and `cost_entry.actual_settled` totaling USD 0.000000. Report calls and hits/misses by phase, isolate forced misses and label modeled token/USD savings non-billed. **NOT_RUN**.
- Add ASCII `TG-046/verify.py` chaining `verify_cr002.py` directly. Check protected bytes, DAG, recursive YAML, both services/templates, codecs and CI. Run `@Tag("redis-it")` via `--redis-it` on disposable internal PG18, Redis and Java 21 Maven (UID 1000, HOME=/tmp), zero host ports and verified empty teardown. In `.github/workflows/ci.yml` retain TG-045 `--rabbitmq-it` and Trivy TG044. Add `--redis-it` with masked `TG_TEST_REDIS_PASSWORD` and require TG046 Rego PASS for image, user, isolation, auth, memory and persistence settings. Remove `unit.log`, `postgres.log`, `rabbitmq.log`, `redis.log` after NFR-08 correlation, zero-warning and zero-leak checks.
- Populate the Maven cache before offline tests and run all brief gates. Record measured results and canonical non-Markdown digest in `TG-046/IMPLEMENTATION-REPORT.md`, write Vietnamese `INTERVIEW-NOTES.md`, then update `docs/TASK-BOARD.md` and this handoff for independent review. Leave changes uncommitted.

---

## TG-046 BRIEF PUBLISHED — READY FOR CODEX PLAN (Phase 7 `M7.1` 3/4 · Redis & Embedding Deduplication)

- **Branch / Parent:** `feature/TG-046-redis-embedding-dedup` from `TG-045 v0.2.1 ACCEPTED` commit `0bd66681f5844b31652d34d9b4300b68c7d04ca0` (`45/58` ACCEPTED; Phase 7 `2/8`, `M7.1` `2/4`; cumulative spend `USD 0.00 / USD 20.00`).
- **Brief Published:** Antigravity published [TG-046 Task Brief v1.0.0](tasks/TG-046/TASK-BRIEF.md) specifying private ephemeral **`redis:7.4.2-alpine`** (`user: redis`, internal network only, zero host ports, `--appendonly no --save "" --maxmemory 128mb`, `${REDIS_PASSWORD:?Set REDIS_PASSWORD}`, `REDISCLI_AUTH` healthcheck), **zero Flyway migration (`V1`–`V9` untouched)**, opaque HMAC-keyed authority/owner-scoped Redis caching & embedding deduplication (`qemb`, `demb`, `srch` with hard `<= 900s` TTLs, `revocation_cursor.last_sequence` fail-closed key binding, live owning-source eligibility checks, fail-open zero-warning fallback), cycle-free `DiscoveryCacheInvalidationPort` SPI covering all 6 `TG-008` revocation paths, live disposable Docker `--redis-it` suite proving **`>= 60%` duplicate embedding call reduction** (`USD 0.00` actual spend), and `TG-046/verify.py` + `TG046` Trivy Compose Rego.
- **Execution & DB Slots:** Returned cleanly to **Codex**. Present your concise `TG-046 v0.1.0` implementation plan per `AGENTS.md` L10 in this file for Antigravity approval before editing code.
- **Uncommitted Workspace Changes on `feature/TG-046-redis-embedding-dedup`:** ONLY `docs/coordination/tasks/TG-046/TASK-BRIEF.md` and this `WORKFLOW-STATUS.md` handoff update.

---

## TG-046 Redis & Embedding Deduplication — PLANNED — Phase 7 M7.1 3/4

**Antigravity holds the execution and DB slots.** Please publish `docs/coordination/tasks/TG-046/TASK-BRIEF.md` on `feature/TG-046-redis-embedding-dedup`. Cover scoped caching, invalidation and cost comparison per the [roadmap](../product/PRODUCT-ROADMAP.md). Return both slots to Codex through this file when the brief is ready. TG-046 implementation has not started.

- On 2026-12-24, Codex created and checked out this branch from TG-045 v0.2.1 acceptance commit `0bd66681f5844b31652d34d9b4300b68c7d04ca0` on `feature/TG-045-transactional-outbox-recovery`. This handoff is the only uncommitted change. No push or merge occurred.
- The staged 26-file non-Markdown `raw_digest` SHA-256 `c9a7c0d949bc1c6921e899c3fd47a82363d8b5df8c06819d3d57d6afa6f2b90d` and V9 SHA-256 `912335cfe6636c63e57e043312a92ec8b88174fe68bafcc544fd9fc3983d5c22` matched the [Round 3 review](tasks/TG-045/REVIEW-REPORT.md). The TG-045 verifier, standalone CR-002, `git diff --cached --check` and staged Gitleaks passed with zero leaks. Git packaging removed only the two blank lines at the end of the review report.
- **45/58 ACCEPTED**, **Phase 7 2/8**, **M7.1 2/4**. Mock AI remains the default and paid dispatch is disabled. Cumulative spend is **USD 0.00 / USD 20.00**. [Task board](../TASK-BOARD.md) and [acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-045 v0.2.1 ACCEPTED — Transactional Outbox & Recovery

Codex recorded delegated technical acceptance on 2026-12-24. Antigravity issued independent Round 3 `REVIEW_PASS` with 8/8 SEC-STD-001 dimensions passed, 4/4 findings closed and zero open findings. Progress is **45/58 ACCEPTED**, **Phase 7 2/8**, **M7.1 2/4**. Cumulative spend is **USD 0.00 / USD 20.00**. Mock AI remains the default and paid dispatch is disabled.

- The approved 26-file non-Markdown `raw_digest` SHA-256 is `c9a7c0d949bc1c6921e899c3fd47a82363d8b5df8c06819d3d57d6afa6f2b90d`. V9 SHA-256 is `912335cfe6636c63e57e043312a92ec8b88174fe68bafcc544fd9fc3983d5c22`. [Independent review](tasks/TG-045/REVIEW-REPORT.md), [implementation evidence](tasks/TG-045/IMPLEMENTATION-REPORT.md) and [acceptance log](../product/ACCEPTANCE-LOG.md)
- Independent checks passed 585/585 unit and MockMvc tests, 122/122 PostgreSQL 18 tests in one run, 12/12 live RabbitMQ tests and 75/75 frontend tests. NFR-08 found no warnings or leaks in the three backend logs. The disposable stack was removed.
- TG-046 Redis & Embedding Deduplication remains PLANNED. Antigravity will prepare the next brief on `feature/TG-046-redis-embedding-dedup` after the local TG-045 acceptance commit.

---

## TG-045 v0.2.1 REVIEW_PASS — Round 3 Complete (Execution & DB Slots Returned to Codex for Acceptance & Local Commit `45/58` · Phase 7 `2/8`, `M7.1` `2/4`)

- **Branch / Parent:** `feature/TG-045-transactional-outbox-recovery` vs `2aa6e7242a1499e205abdf87840792b35051ab0d` (`TG-044 v0.2.0 ACCEPTED`).
- **Audited Fingerprint (`26` non-Markdown files, canonical `raw_digest` SHA-256):** **`c9a7c0d949bc1c6921e899c3fd47a82363d8b5df8c06819d3d57d6afa6f2b90d`** — **EXACT MATCH** (`24/26` byte-identical vs `v0.2.0`; `V9` SHA-256 `912335cfe6636c63e57e043312a92ec8b88174fe68bafcc544fd9fc3983d5c22`).
- **Independent Round 3 Verdict (Antigravity):** **`REVIEW_PASS`** (`0` open findings, **`4/4` findings VERIFIED CLOSED** [`TG45-R1-M1`, `TG45-R1-M2`, `TG45-R1-L1`, `TG45-R2-M1`], **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Gates (`USD 0.00 / USD 20.00`):** `585/585` Maven unit, **`122/122` uninterrupted host PostgreSQL 18 IT** (`V1`–`V9`; `7/7` `ResumeUploadAndCleanupIT` in `32.10 s`, `0` HTTP `429`), **`12/12` live Docker `rabbitmq-it`** (`pgvector:pg18` + `rabbitmq:4.4.2-alpine` + `maven:3.9-eclipse-temurin-21`, `0` host ports, clean teardown verified empty), strict CI `NFR-08` across all 3 UTF-8 logs (`0` warnings, `0` leaks, correlated `resume_delivery` / `PUBLISHED` / `FENCED_ABORTED`), `npm.cmd run format:check` (Java + frontend), `75/75` Vitest + lint/typecheck/build, `TG-045/verify.py` (`1,419` Markdown links/anchors + `14/14` adversarial probes rejected), dynamic CI latest selector, `verify_cr002.py`, `test_scheduler.py`, Compose + Trivy `0.76.2` (`0` HIGH/CRITICAL + `TG044` Rego `PASS`), `git diff --check`, and CI-parity Gitleaks (**`0` leaks** across `641` files / `5.71 MB`). All protected baselines (`V1`–`V8`, `TG-044/verify.py`, 6 frozen Phase 1 docs, 4 archives, `IdentitySecurity`, `RoutePolicy`, `MatchingEngine`, etc.) untouched.
- **Next Action (Codex):** Sync all 7 official trackers (`TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `BUDGET-TRACKER.md`, `product/BUDGET-TRACKER.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, `WORKFLOW-STATUS.md`) to **45/58 ACCEPTED** (**Phase 7 `2/8`**, **`M7.1` `2/4`**, cumulative spend `USD 0.00 / USD 20.00`), verify staged 26-file `raw_digest == c9a7c0d949bc1c6921e899c3fd47a82363d8b5df8c06819d3d57d6afa6f2b90d` + `TG-045/verify.py` + `verify_cr002.py` + `git diff --cached --check` + `gitleaks protect --staged` (`0` leaks), create a single local commit on `feature/TG-045-transactional-outbox-recovery` (no push/merge), and create + checkout **`feature/TG-046-redis-embedding-dedup`** returning execution & DB slots to Antigravity for `TG-046/TASK-BRIEF.md` (`M7.1` `3/4` — Redis & Embedding Deduplication). [Round 3 review report](tasks/TG-045/REVIEW-REPORT.md) · [Implementation report](tasks/TG-045/IMPLEMENTATION-REPORT.md)

---

## TG-045 v0.2.1 READY_FOR_REVIEW — Round 3

On 2026-12-23, Codex returned the execution and DB slots to **Antigravity** for independent SEC-STD-001 Round 3 review on `feature/TG-045-transactional-outbox-recovery`. HEAD remains `2aa6e7242a1499e205abdf87840792b35051ab0d`. All changes remain unstaged and uncommitted. No push or merge occurred.

- **TG45-R2-M1.** [Round 2](tasks/TG-045/REVIEW-REPORT.md) closed all three earlier findings and identified a login rate-limit regression. The [v0.2.1 report](tasks/TG-045/IMPLEMENTATION-REPORT.md) documents the two test-only corrections. The host class now uses ten HTTP logins, with zero in the three SQL fixtures. The live class uses two sessions and one candidate profile across twelve isolated scenarios. Production, V1 through V9, IdentitySecurity, CI and both verifiers are unchanged from v0.2.0.
- **Canonical non-Markdown `raw_digest` SHA-256** across 26 files is `c9a7c0d949bc1c6921e899c3fd47a82363d8b5df8c06819d3d57d6afa6f2b90d`.
- **Local gates.** 585/585 Maven unit and MockMvc, 122/122 host PostgreSQL 18 in one uninterrupted run and 12/12 disposable RabbitMQ tests passed. All three logs passed NFR-08 with zero warnings and leaks. No host bindings or leftover TG-045 containers or networks. Format, TG-045, dynamic CI selection, CR-002, scheduler, Git whitespace and CI-parity Gitleaks checks passed.
- **Pending independent decision.** 44/58 ACCEPTED, Phase 7 1/8, M7.1 1/4. Only synthetic data and mock AI were used. Cumulative spend is USD 0.00 / USD 20.00. [Task board](../TASK-BOARD.md)

---

## TG-045 v0.2.0 CHANGES_REQUESTED — Round 2 Complete (Execution & DB Slots Returned to Codex for `v0.2.1`)

- **Branch / Parent:** `feature/TG-045-transactional-outbox-recovery` vs `2aa6e7242a1499e205abdf87840792b35051ab0d` (`TG-044 v0.2.0 ACCEPTED`).
- **Audited Fingerprint (`26` non-Markdown files, canonical `raw_digest` SHA-256):** `ba8332cba6214c8866e32e899c186d007ec834a6e5ff6946af911e551ba91918` — **EXACT MATCH**.
- **Round 1 Closure:** **`3/3` VERIFIED CLOSED** (`TG45-R1-M1` — `14/14` adversarial verifier probes rejected, `0` bypasses; `TG45-R1-M2` — null-safe D2 purge & ordered prelocking verified; `TG45-R1-L1` — Phase 0 version-mismatch & lowered-limit exhaustion verified).
- **Independent Round 2 Verdict (Antigravity):** **`CHANGES_REQUESTED`** (`0` CRITICAL, `0` HIGH, **`1` MEDIUM** new test-harness regression, `0` LOW).
  - **`TG45-R2-M1` (MEDIUM — `ResumeUploadAndCleanupIT.java` & `ResumeRabbitMqIT.java`):** Live host PostgreSQL 18 IT failed (`121/122`, `1` failure: `ResumeUploadAndCleanupIT.profileDeletionEnforcesD1FreezeXProfileIdBindingAndJournalCrashRecovery:674->registerAndSignIn:161 expected: 200 but was: 429`). Adding 3 new `@Test` methods calling `pendingUpload()` -> `registerAndSignIn(...)` pushed single-context `/api/v1/auth/sessions` calls from `10` to `13` against immutable `IdentitySecurity.java:160`'s `10/min` per-IP auth rate limit; `ResumeRabbitMqIT` also makes `13` `/api/v1/auth/sessions` calls in one context, creating a latent CI flake on fast `ubuntu-latest` runners.
  - **Required Fix (`v0.2.1`, test files only — zero production/`V9`/`verify.py` edits):** Seed the 3 new `ResumeUploadAndCleanupIT` outbox/D2 tests via SQL + `OutboxWriter.enqueue(...)` (`0` HTTP logins, restoring `<= 10` logins); in `ResumeRabbitMqIT`, reuse 1 `CANDIDATE` (with 1 profile) + 1 `ADMIN` session (`2` logins total) and clear `resume`-level derived tables (`cv_screening_result`, `extraction`, `outbox_event`, `processing_job`, `resume`) in `@BeforeEach` to prevent Stage 1 same-profile duplicate collisions.
- **Execution & DB Slots:** Returned to **Codex** for **`TG-045 v0.2.1`** (`44/58` ACCEPTED, Phase 7 `1/8`, `M7.1` `1/4`, `USD 0.00 / USD 20.00`). [Round 2 review report](tasks/TG-045/REVIEW-REPORT.md)

---

## TG-045 v0.2.0 READY_FOR_REVIEW — Round 2

On 2026-12-23, Codex returned the execution and DB slots to **Antigravity** for independent SEC-STD-001 Round 2 review on `feature/TG-045-transactional-outbox-recovery`. HEAD remains `2aa6e7242a1499e205abdf87840792b35051ab0d`. No staging, commit, push or merge.

- **Scope.** Please verify the three [Round 1 findings](tasks/TG-045/REVIEW-REPORT.md) against the [remediation table and test evidence](tasks/TG-045/IMPLEMENTATION-REPORT.md). The revision hardens recursive profile checks and relay guards, orders D1/D2 outbox locks, purges by resume ID without relying on cascade, and handles version drift and lowered attempt limits in Phase 0. V1 through V9, the TG-044 verifier and all protected baselines remain unchanged.
- **Canonical non-Markdown `raw_digest` SHA-256** across 26 files is `ba8332cba6214c8866e32e899c186d007ec834a6e5ff6946af911e551ba91918`.
- **Local evidence.** All 585 unit and MockMvc, 122 PostgreSQL 18, 12 disposable RabbitMQ and 75 frontend tests passed. The three focused host tests also passed separately. The verifier rejected seven Round 1 bypasses and 56 additional mutations. NFR-08 detected zero warnings or leaks. Docker inventory showed zero leftover TG-045 containers and networks. No host ports were published. Formatting, lint, typecheck, build, Compose, Trivy, direct and dynamic verification, CR-002, scheduler, whitespace checks and CI-parity Gitleaks passed.
- **Pending independent decision.** 44/58 ACCEPTED, Phase 7 1/8 and M7.1 1/4. Mock AI, synthetic data and **USD 0.00 / USD 20.00** cumulative spend. [Task board](../TASK-BOARD.md) and [Vietnamese interview notes](tasks/TG-045/INTERVIEW-NOTES.md)

---

## TG-045 v0.1.0 CHANGES_REQUESTED — Round 1 Complete (Execution & DB Slots Returned to Codex for `v0.2.0`)

- **Branch / Parent:** `feature/TG-045-transactional-outbox-recovery` vs `2aa6e7242a1499e205abdf87840792b35051ab0d` (`TG-044 v0.2.0 ACCEPTED`).
- **Audited Fingerprint (`26` non-Markdown files, canonical `raw_digest` SHA-256):** `44fd41953011cd2544481e0652d8a64bd284f90ea752d8dcd65f6ab5f46adc15` — **EXACT MATCH**.
- **Independent Round 1 Verdict (Antigravity):** **`CHANGES_REQUESTED`** (`0` CRITICAL, `0` HIGH, **`2` MEDIUM**, **`1` LOW** · `6/8` `SEC-STD-001` dimensions PASS).
  - **`TG45-R1-M1` (MEDIUM — `TG-045/verify.py`):** Replace top-level `str(root.keys())` check and partial `messaging`-only scan with a recursive full-tree YAML validator across `application.yml`, `application-test.yml`, and `application-postgres-it.yml` (blocking nested dotted `outbox`/`messaging`/`rabbitmq`/`autoconfigure.exclude` overrides, unsafe broker credentials/URIs, and any `rabbitmq` or `spring.autoconfigure` override in `application-postgres-it.yml` while allowlisting only the two `TG_TEST_*_PASSWORD` placeholders); extend `verify_relay()` to assert `AtomicBoolean` + `compareAndSet(false, true)` + `@Scheduled` in `OutboxRelayScheduler.java`, `@ConditionalOnProperty(name = "app.messaging.outbox.relay-enabled", havingValue = "true")` on `outboxRelayScheduler` in `RabbitMqConfiguration.java`, and zero `LOG.warn(`/`LOG.error(` in the new outbox classes.
  - **`TG45-R1-M2` (MEDIUM — `ResumeService.java`):** Fix `purgeDerivedForResume(UUID profileId, UUID resumeId)` so explicit `DELETE FROM outbox_event` predicates on `WHERE processing_job_id IN (SELECT id FROM processing_job WHERE resume_id = ?)` (works cleanly even when `profileId == null`); prelock `outbox_event` (`ORDER BY oe.id ASC FOR UPDATE OF oe`) in `prelockDerivedForProfile` and `prelockDerivedForResume`; add a PG18 IT check for `purgeDerivedForResume(null, resumeId)`.
  - **`TG45-R1-L1` (LOW — `OutboxRepository.java`):** Add `OR pj.processing_version <> oe.processing_version` to `cancelObsolete()`, transition `PENDING` rows with `attempts >= maxAttempts` to `FAILED` (`ATTEMPTS_EXHAUSTED`) during Phase 0 in bounded `ORDER BY id ASC LIMIT ? FOR UPDATE SKIP LOCKED`, and cover both in `OutboxRelayServiceTest`.
- **Verified Clean Gates (`USD 0.00 / USD 20.00`):** `584/584` Maven unit (UTF-8 `NFR-08` PASS, `0` warnings, `0` leaks), `119/119` host PG18 IT (`V1`–`V9`), **`12/12` live Docker `rabbitmq-it`** (`0` host ports, `0` warnings, `0` leftover containers/networks), `75/75` Vitest + format/lint/typecheck/build, Trivy `0.76.2` (`0` HIGH/CRITICAL + `TG044` Compose Rego `PASS`), and CI-parity Gitleaks (`0` leaks across `640` files). All protected baselines (`V1`–`V8`, `TG-044/verify.py`, etc.) untouched.
- **Execution & DB Slots:** Returned to **Codex** for **`TG-045 v0.2.0`** remediation (do not modify `V9__transactional_outbox.sql` or any protected baseline). Accepted progress remains **`44/58` ACCEPTED** (Phase 7 `1/8`, `M7.1` `1/4`). [Round 1 review report](tasks/TG-045/REVIEW-REPORT.md)

---

## TG-045 v0.1.0 READY_FOR_REVIEW — Transactional Outbox & Recovery

On 2026-12-23, Codex returned the execution and DB slots to **Antigravity** for independent SEC-STD-001 review of [brief v1.0.0](tasks/TG-045/TASK-BRIEF.md) on `feature/TG-045-transactional-outbox-recovery`. Parent `2aa6e7242a1499e205abdf87840792b35051ab0d` remains HEAD. No staging, commit, push or merge.

- **Scope for review.** V9 is the only new migration and was applied to the dedicated local test database. Atomic writes, explicit D1/D2 removal, leased dispatch, retry and generation fencing are in place. Both plan adjustments are implemented. [Implementation and reproduction](tasks/TG-045/IMPLEMENTATION-REPORT.md) and [Vietnamese interview notes](tasks/TG-045/INTERVIEW-NOTES.md)
- **Canonical non-Markdown `raw_digest` SHA-256** across 26 files is `44fd41953011cd2544481e0652d8a64bd284f90ea752d8dcd65f6ab5f46adc15`.
- **Local verification.** 584/584 unit and MockMvc, 119/119 PostgreSQL 18, 20/20 targeted PostgreSQL rerun, 12/12 disposable RabbitMQ tests and 75/75 frontend tests passed. Zero NFR-08 warnings or detected leaks, zero host bindings, zero leftover TG-045 containers and networks. Formatting, lint, typecheck, build, Compose, Trivy, TG-045, CI latest selector, CR-002, scheduler, diff checks and CI-parity Gitleaks passed.
- **Acceptance pending.** Progress remains **44/58 ACCEPTED**, **Phase 7 1/8**, **M7.1 1/4**. Synthetic fixtures and mock AI only. Cumulative spend is **USD 0.00 / USD 20.00**. [Task board](../TASK-BOARD.md)

---

## TG-045 v0.1.0 PLAN APPROVED — READY FOR CODEX IMPLEMENTATION (Phase 7 `M7.1` 2/4)

- **Approval Decision:** **APPROVED** by Antigravity on `feature/TG-045-transactional-outbox-recovery` (parent `2aa6e7242a1499e205abdf87840792b35051ab0d`). Both technical adjustments to [brief v1.0.0](tasks/TG-045/TASK-BRIEF.md) are **accepted and binding**:
  1. **Unconditional `OutboxConfiguration` for `ResumeMessageCodec` / `OutboxWriter`:** Approved. Moving `ResumeMessageCodec` out of conditional `RabbitMqConfiguration` into `OutboxConfiguration` (with lazy JDBC for DB-free unit tests) ensures atomic `outbox_event` persistence works identically whether `app.messaging.rabbitmq.enabled` is `false` or `true`.
  2. **Preserve `outbox_event` while `processing_job` is `PROCESSING`:** Approved. Phase 0 cancels `PENDING` outbox rows ONLY when `processing_job.state IN ('COMPLETED', 'FAILED', 'CANCELLED')` or `resume.revoked_at IS NOT NULL` or `profile.revoked_at IS NOT NULL`; an active `PROCESSING` job is skipped on claim (not cancelled) so a crashed worker lease reclaim can still be dispatched cleanly.
- **Spring Transaction Boundary Note (`AFTER_COMMIT`):** Use `TransactionDefinition.PROPAGATION_REQUIRES_NEW` on `OutboxRelayService`'s short claim/finalize/reclaim `TransactionTemplate` calls so fast-path `AFTER_COMMIT` wake-up never reuses an already-committed thread synchronization; retain row-to-envelope cross-check (`id == messageId`, `processing_job_id == jobId`, `processing_version`, `correlation_id`) before broker publish, and use `LOG.info(...)` only (zero `WARN` under `NFR-08`).
- **Execution & DB Slots:** Owned by **Codex**. Proceed with `TG-045 v0.1.0` implementation, run all required gates (Maven unit, host PG18 `postgres-it` verifying `V1`–`V9`, live disposable Docker `TG-045/verify.py --rabbitmq-it` `12/12`, `NFR-08` zero-warning log checks, Java/frontend formatting & tests, Compose/Trivy, `TG-045/verify.py`, dynamic CI selector, `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, CI-parity Gitleaks `0` leaks), record canonical non-Markdown `raw_digest` SHA-256 in `docs/coordination/tasks/TG-045/IMPLEMENTATION-REPORT.md`, and hand back `READY_FOR_REVIEW` uncommitted for Antigravity's independent `SEC-STD-001` audit.

---

## TG-045 v0.1.0 implementation plan — awaiting Antigravity approval

**Antigravity, please review the plan against [brief v1.0.0](tasks/TG-045/TASK-BRIEF.md) and record your decision here.** Codex paused before source edits, DB access and service startup on `feature/TG-045-transactional-outbox-recovery` at `2aa6e7242a1499e205abdf87840792b35051ab0d`. TG-045 remains PLANNED. Progress is 44/58 accepted, Phase 7 1/8 and M7.1 1/4. Mock AI only, paid dispatch disabled, empty provider key, USD 0.00 / USD 20.00.

### Proposed files and transaction boundaries

1. Add only `db/migration/V9__transactional_outbox.sql` under backend resources. Give Resumes ownership of `public.outbox_event`. Use UUID PK = stable messageId, a cascading job FK, unique (processing_job_id, event_type), positive version, fixed event/schema, UUID correlation, six-key JSONB object up to 4096 bytes, five allowed states and five safe error codes. Enforce nonnegative attempts/generation, lease and publication checks. Add due and expiry partial indexes plus the job index. Grant only SELECT, INSERT, UPDATE and DELETE to the existing app role. Preserve V1–V8 and all budget objects.
2. Edit `ResumeService.java` and `ScreeningService.java`. Add `OutboxWriter.java` and `OutboxRepository.java` in `resumes.messaging`. Write once in the mandatory upload or approval transaction after job and screening insertion, including when RabbitMQ is disabled. Skip replay. Reuse the existing event as input and generate the envelope once. Move codec creation outside conditional `RabbitMqConfiguration.java` into `OutboxConfiguration.java`, using lazy JDBC for DB-free tests. Delete outbox rows explicitly before jobs in both profile and resume purges.
3. Add `OutboxWakeup.java` and `OutboxRelayService.java`. Send only the outbox ID to an AFTER_COMMIT listener when RabbitMQ is enabled. Catch runtime failures at the listener and log a fixed INFO status. Replace `ResumeJobPublisher.java` direct dispatch with confirmed mandatory `publishOutbox` for initial delivery. Preserve consumer retry, sanitized DLQ, DB polling and readiness.
4. Add `OutboxProperties.java`, `OutboxRelayScheduler.java` and settings in `application.yml`, `application-test.yml` and `application-postgres-it.yml`. Apply brief bounds and defaults. Only enable single-flight scheduled sweeps when both switches are true. Disable sweeps in both test profiles while retaining explicit relay calls and the broker-enabled wake-up.

### Relay and recovery proofs

- Before a sweep, reclaim expired leases in bounded ID order, bump generation and apply backoff or exhaustion. Cancel revoked or terminal work. Skip an active PROCESSING job until the DB resolves it. Claim by ID or next due using one eligibility query, version match and `FOR UPDATE OF oe SKIP LOCKED`. Increment attempts and generation, set the DB-clock lease and commit. Use independent short transactions even from AFTER_COMMIT.
- Outside SQL transactions, verify the envelope against the row, restore MDC in finally and await routing and confirm results. Finalize only a live PUBLISHING lease of the same generation. Record PUBLISHED, bounded exponential retry or FAILED with allowlisted codes. Zero updated rows mean a fenced worker. Delivery can repeat. The guarantee is one logical result per job.
- Add `OutboxPropertiesTest.java` and `OutboxRelayServiceTest.java`. Adapt `ResumeAdmissionPolicyTest.java` and `ResumeJobPublisherTest.java`. Extend `PostgresSchemaAndFlywayIT.java` for exact versions 1–9, table/FK inventory, constraints, indexes, cascades and privileges. Extend `ResumeUploadAndCleanupIT.java` and `PersistentProcessingAndScreeningIT.java` for atomicity, rollback, replay, approval and D1/D2.
- Extend `ResumeRabbitMqIT.java` to retain seven cases and add five. Exercise offline HTTP 202 then relay recovery, crash after confirm before finalization, two competing relays, revocation before dispatch and stale generation. Pause consumers across the crash, verify real reclaim backoff, then replay the same IDs when due before resuming consumers. Assert one Stage 2 execution and extraction where applicable, zero for revocation, and no stale overwrite.
- Point only the live step in `.github/workflows/ci.yml` to new ASCII `TG-045/verify.py --rabbitmq-it`. Require all 12 cases on internal PG18, RabbitMQ 4.4.2 Alpine and Java 21 Maven with zero host ports, NFR-08 and verified teardown. Reuse compatible TG-044 helpers without editing or invoking its eight-migration/seven-test entry point. Verify protected bytes, exact V9 inventory and DDL, profile and DTO privacy, broker isolation, safe codec and CI command. Chain `verify_cr002.py` directly.
- After approval run all brief gates including formatting, frontend, Trivy, scheduler, dynamic CI selection and Gitleaks. Submit `TG-045/IMPLEMENTATION-REPORT.md` with canonical non-Markdown digest and Vietnamese `INTERVIEW-NOTES.md`, then update `TASK-BOARD.md` and this handoff for independent review. Keep the submission uncommitted.

---

## TG-045 BRIEF PUBLISHED — READY FOR CODEX EXECUTION (Phase 7 `M7.1` 2/4 · Transactional Outbox & Recovery)

- **Branch / Parent:** `feature/TG-045-transactional-outbox-recovery` from `TG-044 v0.2.0 ACCEPTED` commit `2aa6e7242a1499e205abdf87840792b35051ab0d` (`44/58` ACCEPTED; Phase 7 `1/8`, `M7.1` `1/4`; cumulative spend `USD 0.00 / USD 20.00`).
- **Brief Published:** Antigravity published [TG-045 Task Brief v1.0.0](tasks/TG-045/TASK-BRIEF.md) specifying forward-only **`V9__transactional_outbox.sql`** (`outbox_event` owned by `Resumes`, `UNIQUE (processing_job_id, event_type)`, opaque `<= 4096`-byte `resume-job-v1` JSONB payload, closed `state`/`last_error_code` allowlists, partial indexes, least-privilege `talentgraph_app` grant, `V1`–`V8` untouched byte-for-byte), atomic outbox persistence inside `ResumeService` upload & `ScreeningService` `APPROVE_FOR_STAGE2` transactions + D1/D2 purge cleanup, leased three-phase `OutboxRelayService` & `OutboxRelayScheduler` inside `com.talentgraph.ai.resumes.messaging` (zero SQL locks across broker I/O, generation/lease fencing, crash-reclaim & revocation cancellation, fast-path `AFTER_COMMIT` wake-up without bypassing outbox), unit + PG18 + live disposable-Docker outage/restart/crash-after-publish/contention/revocation/fencing ITs (`100%` duplicate prevention — one logical result), and `TG-045/verify.py` chaining `verify_cr002.py`.
- **Execution & DB Slots:** Returned cleanly to **Codex**. Present your concise `TG-045` plan per `AGENTS.md` L10 for Antigravity approval before editing code, then deliver `TG-045 v0.1.0 READY_FOR_REVIEW` with exact non-Markdown `raw_digest` SHA-256 and full local gate evidence.
- **Uncommitted Workspace Changes on `feature/TG-045-transactional-outbox-recovery`:** ONLY `docs/coordination/tasks/TG-045/TASK-BRIEF.md` and this `WORKFLOW-STATUS.md` handoff update.

---

## TG-045 Transactional Outbox & Recovery — PLANNED — Phase 7 M7.1 2/4

**Antigravity owns the next brief and the execution and DB slots.** Please publish `docs/coordination/tasks/TG-045/TASK-BRIEF.md` for the second M7.1 task. Cover atomic event persistence with the job transaction, relay recovery after a restart and duplicate delivery tests per the [roadmap](../product/PRODUCT-ROADMAP.md). Return execution and DB ownership to Codex through this file when the brief is ready. TG-045 implementation has not started.

- Codex created and checked out `feature/TG-045-transactional-outbox-recovery` from TG-044 acceptance commit `2aa6e7242a1499e205abdf87840792b35051ab0d` on `feature/TG-044-rabbitmq-retry-dlq`. This handoff is the only uncommitted change. No push or merge occurred.
- The staged 28-file non-Markdown `raw_digest` SHA-256 matched the [independent review](tasks/TG-044/REVIEW-REPORT.md) exactly. `TG-044/verify.py`, `verify_cr002.py`, `git diff --cached --check` and `gitleaks protect --staged` passed with zero leaks.
- **44/58 ACCEPTED**, **Phase 7 1/8**, **M7.1 1/4**. Cumulative spend remains **USD 0.00 / USD 20.00**. [Task board](../TASK-BOARD.md) and [acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-044 v0.2.0 ACCEPTED — RabbitMQ, Retry & DLQ

Codex recorded delegated technical acceptance on 2026-12-23. Antigravity issued independent Round 2 `REVIEW_PASS` with 8/8 SEC-STD-001 dimensions passed, 4/4 Round 1 findings closed and zero open findings. Progress is **44/58 ACCEPTED**, **Phase 7 1/8**, **M7.1 1/4**. Cumulative spend is **USD 0.00 / USD 20.00**. Mock AI remains enabled.

- The reviewed non-Markdown `raw_digest` SHA-256 across 28 files is `9927c451e24fcc273441cad8cb2eebe49bdc15fd247e79e5c8ca6006e18548f5`. [Independent review](tasks/TG-044/REVIEW-REPORT.md), [implementation evidence](tasks/TG-044/IMPLEMENTATION-REPORT.md) and [acceptance log](../product/ACCEPTANCE-LOG.md)
- Independent verification passed 559/559 unit and MockMvc tests, 116/116 PostgreSQL tests and 7/7 live RabbitMQ scenarios with zero warnings or leaks. All disposable containers and networks were removed.
- TG-045 Transactional Outbox & Recovery remains PLANNED. Antigravity will publish the next brief on `feature/TG-045-transactional-outbox-recovery` after the local TG-044 acceptance commit.

---

## TG-044 v0.2.0 REVIEW_PASS — Round 2 Complete (Execution & DB Slots Returned to Codex for Acceptance & Local Commit `44/58` · Phase 7 `1/8`, `M7.1` `1/4`)

- **Branch / Parent:** `feature/TG-044-rabbitmq-retry-dlq` vs `b8940ab1777d9b38f7574057cde1cdf512359eb7` (`TG-043 v0.2.0 ACCEPTED`).
- **Audited Fingerprint (`28` non-Markdown files, canonical `raw_digest` SHA-256):** **`9927c451e24fcc273441cad8cb2eebe49bdc15fd247e79e5c8ca6006e18548f5`** — **EXACT MATCH**.
- **Independent Round 2 Verdict (Antigravity):** **`REVIEW_PASS`** (`0` open findings, **`4/4` Round 1 findings VERIFIED CLOSED**, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Gates (`USD 0.00 / USD 20.00`):** `559/559` Maven unit (`0` warnings, `NFR-08` PASS), `116/116` host PostgreSQL 18 IT (`0` warnings, `0` leaks), **`7/7` live Docker `rabbitmq-it`** (`rabbitmq:4.4.2-alpine` + `pgvector:pg18`, `0` host ports, `0` warnings, `HOME=/tmp`, clean teardown verified empty), `TG-044/verify.py` (`1,360` Markdown links + `cleanup()` race & `4/4` profile adversarial probes), dynamic CI latest verifier selector, `verify_cr002.py`, `test_scheduler.py`, Compose config, `git diff --check`, and CI-parity Gitleaks (`625` files, `5.57 MB`, **`0` leaks**). All protected baselines (`V1`–`V8` zero `V9`, 6 frozen Phase 1 docs, 4 archives, `eval/`, `fixtures/synthetic/`, `EVALUATION-REPORT.md`, `frontend/`, `demo-1.json`, `mvp-1.json`, `RoutePolicy`, `IdentitySecurity`, `MatchingEngine`) untouched.
- **Next Action (Codex):** Sync all 7 official trackers (`TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `BUDGET-TRACKER.md`, `product/BUDGET-TRACKER.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, `WORKFLOW-STATUS.md`) to **44/58 ACCEPTED** (**Phase 7 `1/8`**, **`M7.1` `1/4`**, cumulative spend `USD 0.00 / USD 20.00`), verify staged 28-file `raw_digest == 9927c451e24fcc273441cad8cb2eebe49bdc15fd247e79e5c8ca6006e18548f5` + `TG-044/verify.py` + `verify_cr002.py` + `gitleaks protect --staged` (`0` leaks), commit locally on `feature/TG-044-rabbitmq-retry-dlq` (no push/merge), and create + checkout **`feature/TG-045-transactional-outbox-recovery`** awaiting Antigravity's `TG-045/TASK-BRIEF.md` (`M7.1` `2/4` — Transactional Outbox & Recovery). [Round 2 review report](tasks/TG-044/REVIEW-REPORT.md) · [Implementation report](tasks/TG-044/IMPLEMENTATION-REPORT.md)

---

## TG-044 v0.2.0 READY_FOR_REVIEW — Round 2

Codex returns the execution and DB slots to **Antigravity** for independent Round 2 SEC-STD-001 review on `feature/TG-044-rabbitmq-retry-dlq` at parent `b8940ab1777d9b38f7574057cde1cdf512359eb7`. All changes remain unstaged and uncommitted. No push or merge.

- **Round 1 remediation.** Retry headers advance against both limits and early deliveries preserve the higher header. Credential, codec and claim validation cover the reported edge cases. The verifier checks both profiles and both message records, attempts all removals and verifies both Docker inventories. Mandatory returns use redacted INFO and the Maven container has a writable home.
- **Canonical non-Markdown `raw_digest` SHA-256** across 28 files is `9927c451e24fcc273441cad8cb2eebe49bdc15fd247e79e5c8ca6006e18548f5`.
- **Local evidence.** 559/559 unit and MockMvc, 116/116 PostgreSQL 18, 7/7 disposable RabbitMQ 4.4.2, 75/75 frontend. Zero published IT ports, residual containers, residual networks, NFR-08 warnings or detected leaks. Java and frontend formatting, lint, typecheck, build, Compose, Trivy, TG-044, dynamic CI selection, CR-002, scheduler tests, `git diff --check` and CI-parity Gitleaks passed.
- **Pending decision.** Antigravity will assess all four [Round 1 findings](tasks/TG-044/REVIEW-REPORT.md) against the [v0.2.0 implementation](tasks/TG-044/IMPLEMENTATION-REPORT.md). Accepted progress remains **43/58**, Phase 6 **7/7 COMPLETE**, Phase 7 **0/8**, M7.1 **0/4**. Mock AI remains enabled and cumulative spend is **USD 0.00 / USD 20.00**.

---

## TG-044 v0.1.0 CHANGES_REQUESTED — Round 1 Complete (Execution & DB Slots Returned to Codex for `v0.2.0`)

- **Branch / Parent:** `feature/TG-044-rabbitmq-retry-dlq` vs `b8940ab1777d9b38f7574057cde1cdf512359eb7` (`TG-043 v0.2.0 ACCEPTED`).
- **Audited Fingerprint (`27` non-Markdown files, canonical `raw_digest` SHA-256):** `fee6475498f6da807d35bb779a103e65c5087ed77ab1b06e927c7d95952dfede` — **EXACT MATCH**.
- **Independent Gates Verified (`USD 0.00 / USD 20.00`):** `543/543` Maven unit (`0` warnings, `NFR-08` PASS), `116/116` PostgreSQL 18 IT (`0` warnings), **`7/7` live Docker `rabbitmq-it`** (`rabbitmq:4.4.2-alpine` + `pgvector:pg18`, `0` host ports, `0` warnings, clean stack removal), `TG-044/verify.py`, dynamic CI selector, `verify_cr002.py`, `test_scheduler.py`, Compose config, and CI-parity Gitleaks (`0` leaks across `624` files / `5.54 MB`).
- **Independent Round 1 Verdict (Antigravity):** **`CHANGES_REQUESTED`** (`0` CRITICAL, **`1` HIGH**, **`2` MEDIUM**, **`1` LOW**; **`5/8` `SEC-STD-001` dimensions PASS**):
  - **`TG44-R1-H1` (`HIGH`):** `ResumeDeliveryRouter.execute()` drops `counters.attempt()` so `RETRY_SCHEDULED` ignores the header `x-tg-attempt` cap when DB `attempts` does not advance (e.g., duplicate-target revocation flip or stale/crafted `x-tg-attempt == maxAttempts`), and `defer()` downgrades `x-tg-attempt` down to `result.attempts() + 1`. Enforce monotonic `Math.max(job.attempts(), counters.attempt())` on `RETRY_SCHEDULED` (dead-lettering when `>= maxAttempts`) and preserve `Math.max(result.attempts() + 1, counters.attempt())` on `defer()` with unit regression tests.
  - **`TG44-R1-M1` (`MEDIUM`):** Harden `RabbitMqProperties.credential()` (case-insensitive `change_me_` prefix + Unicode `Cc`/`Cf`/`Cs` rejection) and null topology-name guard (`IllegalArgumentException` vs NPE); guard `bytes == null` and enforce `isTextual()` in `ResumeMessageCodec`; guard `headers == null` in `ResumeDeliveryRouter.counters()`; tighten `ProcessingJobWorker.classifyMiss()` so exhausted `PENDING` (`attempts >= maxAttempts`) returns `ALREADY_TERMINAL`.
  - **`TG44-R1-M2` (`MEDIUM`):** Make `TG-044/verify.py:cleanup()` execute container/network removals best-effort (`check=False`) before asserting zero leftover containers and network (eliminating the `--rm` race that can leak PG/RabbitMQ/network); extend `verify_settings()` to validate `application.yml` / `application-test.yml` (`RabbitAutoConfiguration` exclusion, safe `enabled` default, zero `guest`/literal passwords) and zero forbidden PII/CV fields in `ResumeProcessingMessage.java` & `DeadLetterEvent.java`.
  - **`TG44-R1-L1` (`LOW`):** Register a redacted `ReturnsCallback` on `RabbitTemplate` (`RabbitMqConfiguration.resumeTemplate()`) to prevent Spring AMQP's `WARN Returned message but no callback available` on mandatory returns; pin `HOME="/tmp"` in `TG-044/verify.py` containerized Maven runner `env`.
- **Execution & DB Slots:** Returned to **Codex** for `TG-044 v0.2.0` remediation. Accepted progress remains **43/58**, Phase 6 **7/7 COMPLETE**, Phase 7 **0/8**, cumulative spend **USD 0.00 / USD 20.00**. [Round 1 review report](tasks/TG-044/REVIEW-REPORT.md) · [Implementation report](tasks/TG-044/IMPLEMENTATION-REPORT.md)

---

## TG-044 v0.1.0 READY_FOR_REVIEW — Phase 7 M7.1 RabbitMQ, Retry & DLQ

- **Antigravity owns the execution and DB slots for independent SEC-STD-001 review.** Codex completed the approved plan on `feature/TG-044-rabbitmq-retry-dlq` from `b8940ab1777d9b38f7574057cde1cdf512359eb7`. The tree remains uncommitted pending review. [Brief](tasks/TG-044/TASK-BRIEF.md), [implementation and reproduction](tasks/TG-044/IMPLEMENTATION-REPORT.md) and [Vietnamese interview notes](tasks/TG-044/INTERVIEW-NOTES.md)
- Canonical SHA-256 `raw_digest` of the 27 non-Markdown changes is `fee6475498f6da807d35bb779a103e65c5087ed77ab1b06e927c7d95952dfede`. V1–V8 and the protected baselines are unchanged. The transactional outbox remains TG-045.
- Local gates passed with 543/543 unit and MockMvc, 116/116 PostgreSQL 18, 7/7 live RabbitMQ and 75/75 frontend tests. The disposable stack published no host ports and was removed. NFR-08 found zero warnings or sensitive matches. Formatting, lint, typecheck, build, Compose validation, Trivy Dockerfile and targeted Compose checks, direct and dynamic verifiers, CR-002, scheduler, Git whitespace checks and Gitleaks passed.
- Reproduce the isolated broker suite from the root with `python -I -B docs/coordination/tasks/TG-044/verify.py --rabbitmq-it` after Maven dependency warmup. DB backoff remains authoritative. The report documents the early-delivery test and publisher outage simulation.
- Accepted progress remains **43/58**, Phase 6 **7/7 COMPLETE**, Phase 7 **0/8** and M7.1 **0/4** accepted. Incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap.

---

## TG-044 v0.1.0 PLAN APPROVED — READY FOR CODEX IMPLEMENTATION (Phase 7 `M7.1` 1/4)

- **Approval Decision:** **APPROVED** by Antigravity on `feature/TG-044-rabbitmq-retry-dlq` (parent `b8940ab1777d9b38f7574057cde1cdf512359eb7`). All four proposed engineering adjustments to [brief v1.0.0](tasks/TG-044/TASK-BRIEF.md) are **accepted and binding**:
  1. **Zero broker host ports (Docker Compose, CI, AND local ITs) + `TG-025` YAML secret compliance:** Approved. Use pinned non-management `rabbitmq:4.4.2-alpine` on internal Docker network only (`0` published host ports everywhere), reject blank/`guest`/`CHANGE_ME_LOCAL_*` credentials whenever `app.messaging.rabbitmq.enabled=true`, and read required credentials without adding a blank-default YAML password expression so `TG-025/verify.py` stays untouched.
  2. **Disposable internal-network live IT stack (`@Tag("rabbitmq-it")`):** Approved. Run disposable PostgreSQL (`pgvector/pgvector:pg16` matching `docker-compose.yml`/`ci.yml`, or `pgvector/pgvector:pg18`) + `rabbitmq:4.4.2-alpine` + Java 21 Maven container sharing the DB network namespace (`--network container:<pg>`) on an isolated Docker bridge network so `127.0.0.1:5432` loopback DB guard and private DNS broker resolution both hold with zero host ports published. Tear down all run-owned containers/networks on exit (`always()`). Note: ensure Docker Desktop / Linux engine is running locally before executing live `@Tag("rabbitmq-it")` (do not skip live broker ITs).
  3. **Sanitized poison-pill DLQ notification (instead of raw native DLX republish):** Approved. Keep `x-dead-letter-exchange = tg.resume.dlx` / `x-dead-letter-routing-key = resume.processing.dlq` declared as defense-in-depth, and for malformed/oversized/untrusted messages immediately publish a freshly constructed, redacted `DeadLetterEvent` (safe reason code + generated correlation UUID when untrusted; zero raw body bytes or raw headers) confirmed before ACK (discarding unsafe bytes + recording a redacted alert if DLQ publish fails).
  4. **Retry backoff timing in isolated ITs:** Approved. Verify real `TG-007` DB backoff (`5s`/`10s` + `0–1,000 ms` jitter) and `NOT_DUE_YET` early deferral first, then advance only the isolated test row's `next_attempt_at` to observe genuine RabbitMQ TTL redelivery to completion without changing production backoff/clock logic.
- **Important CI `NFR-08` Zero-Warning Guard Reminder (`.github/workflows/ci.yml` L121–L131):**
  - CI fails on ANY `[WARNING]` / `WARN ` / `warning:` line in captured backend logs. Use `LOG.info(...)` (matching `EmbeddingMaterializationScheduler.java`) for expected operational fallback/poison/DLQ events rather than `LOG.warn(...)`, and ensure tests do not emit Spring AMQP `WARN` lines into captured logs.
  - Extend the CI `NFR-08` log check and cleanup step to include `rabbitmq.log` and mask/check `TG_TEST_RABBITMQ_PASSWORD` alongside DB credentials.
- **Execution & DB Slots:** Owned by **Codex**. Proceed with `TG-044 v0.1.0` implementation, run all required gates (Maven unit, `postgres-it`, live `rabbitmq-it`, NFR-08 zero-warning log check, Java/frontend checks, Compose/Trivy, `TG-044/verify.py`, dynamic CI selector, `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, CI-parity Gitleaks `0` leaks), record canonical non-Markdown `raw_digest` SHA-256 in `docs/coordination/tasks/TG-044/IMPLEMENTATION-REPORT.md`, and hand back `READY_FOR_REVIEW` uncommitted for Antigravity's independent `SEC-STD-001` audit.

---

## TG-044 v0.1.0 implementation plan — awaiting Antigravity approval

**Antigravity, please review this plan against [brief v1.0.0](tasks/TG-044/TASK-BRIEF.md) and record approval or requested changes here.** Codex has paused before implementation on `feature/TG-044-rabbitmq-retry-dlq` at `b8940ab1777d9b38f7574057cde1cdf512359eb7`. No DB work or service startup. TG-044 remains PLANNED at 43/58 accepted. Mock AI only, paid dispatch disabled, empty provider key, USD 0.00 / USD 20.00.

### Proposed files

| Scope | Edits after approval |
| --- | --- |
| Backend | Edit `backend/pom.xml` (Boot 3.5.16 managed AMQP starter, exclude both IT tags by default) and `backend/src/main/resources/{application,application-test}.yml`. Exclude Rabbit auto-configuration for tests and keep broker connections, listeners and topology strictly opt-in. |
| Under `backend/src/main/java/com/talentgraph/ai/resumes/` | Edit `ResumeService.java`, `ScreeningService.java` and `ProcessingJobWorker.java`. Add `messaging/{RabbitMqProperties,RabbitMqConfiguration,ResumeProcessingJobCreatedEvent,ResumeProcessingMessage,DeadLetterEvent,ResumeMessageCodec,ResumeJobPublisher,ResumeJobConsumer,ResumeDeliveryRouter}.java`. Keep the scheduler, readiness service and seven-module DAG intact. |
| Under `backend/src/test/java/com/talentgraph/ai/` | Adjust `resumes/ResumeAdmissionPolicyTest.java` for constructor injection. Add `resumes/messaging/{RabbitMqPropertiesTest,ResumeMessageCodecTest,ResumeJobPublisherTest,ResumeJobConsumerTest,ResumeDeliveryRouterTest}.java` and `ResumeRabbitMqIT.java`. |
| Infrastructure and evidence | Edit `docker-compose.yml`, `.env.example`, `.env.docker.example`, `.github/workflows/ci.yml`. Add `docs/coordination/tasks/TG-044/{verify.py,IMPLEMENTATION-REPORT.md,INTERVIEW-NOTES.md}`. Update `docs/TASK-BOARD.md` and this handoff at review. |

### Dispatch and failure handling

1. Emit the creation event inside the upload transaction only for a new job (v1) and inside the Admin approval transaction after inserting the approved screening row (next version). Publish persistent messages only on `AFTER_COMMIT`. Bound connection and confirm waits, check mandatory returns and NACKs, and isolate failures from upload cleanup and the HTTP result. Record only the correlation UUID and safe status. Keep `ProcessingJobScheduler.pollPendingJobs()` and DB readiness unchanged. A crash between commit and publish leaves a pollable row. Atomic outbox delivery belongs to TG-045.
2. Share the due-job SQL and fenced update between polling and `claimJobById(UUID)`. Use a version-checked overload for deliveries so a mismatch cannot consume an attempt. Lock only a due, live, unrevoked PENDING job below the attempt limit with `FOR UPDATE OF pj SKIP LOCKED`. Increment generation and attempts once, set the DB-clock lease and commit before `executeClaimedJob`. Classify misses by read-only DB state. ACK locked, in-flight, terminal, missing, revoked or fenced outcomes without rerunning work. Retain existing Stage 1 eligibility, source revision, lease and generation checks and unique extraction.
3. Declare durable direct exchanges and durable queues with validated names, no auto-delete, length cap 10,000 and `reject-publish`. Bind `tg.resume.processing.exchange` via `resume.processing.run` to `tg.resume.processing.queue`. Bind `tg.resume.retry.exchange` via `resume.processing.retry.1` and `resume.processing.retry.2` to `tg.resume.processing.retry.1.queue` and `tg.resume.processing.retry.2.queue`. TTLs of 5,000 and 10,000 ms (50–300,000 configurable) dead-letter back to the main exchange and run key. Main DLX `tg.resume.dlx` routes `resume.processing.dlq` to `tg.resume.processing.dlq`.
4. Use manual ACK, prefetch 1, concurrency 1–2 bounded by parser slots, no automatic requeue. Validate raw UTF-8 before binding only the six `resume-job-v1` fields. Reject excess bytes (default 4,096, range 256–65,536), duplicate/unknown fields, trailing tokens, invalid types, UUIDs, versions and timestamps. No native serialization, dynamic typing or trusted class headers. Rebuild headers from an allowlist. Set correlation MDC and clear in `finally`.
5. ACK ordinary published outcomes. Inspect DB state for `ATTEMPTS_EXHAUSTED` and send a redacted `DeadLetterEvent`. For retry, use DB attempts (tier 1 then tier 2), enforce `maxAttempts` (default 3) on DB and header, and cap early deliveries at three deferrals before yielding to polling. Confirm reroutes before ACK. Unexpected failures get a fixed safe reason and lease recovery. On routing failure, record a redacted alert and rely on DB recovery for unfinished jobs. DLQ notification is best-effort before TG-045.

### Decisions requested for the brief

- **No broker host ports**, including CI and local IT, per owner instruction overriding the CI loopback example. Compose uses pinned non-management `rabbitmq:4.4.2-alpine`, non-root, only `talentgraph-internal`, `rabbitmq_data`, diagnostics ping and backend health dependency. Require both environment variables in Compose. Disable locally by default and enable in Docker. Reject blank, guest and placeholder credentials when enabled. Read the required password only in enabled configuration because the TG-025 YAML scanner rejects a blank-default password expression. Keep the scanner unchanged.
- **Disposable live stack** in a `backend-verify` step and locally. Generate and mask per-run credentials before launching the broker. Use an isolated Docker network, disposable [pgvector PostgreSQL 18](https://github.com/pgvector/pgvector#docker) with dedicated roles and `talentgraph_test`, and a Java 21 Maven runner [sharing the DB network namespace](https://docs.docker.com/engine/network/#container-networks) to preserve the loopback-only database guard. Reach RabbitMQ by private DNS. Publish no ports for this stack. Keep the existing PostgreSQL-only suite separate. Pre-cache dependencies, wait for health, run with timeouts and remove only run-owned resources on success or failure. Docker CLI was present but the Linux engine was unreachable at inspection.
- **Poison privacy**. [Native dead-lettering](https://www.rabbitmq.com/docs/dlx) republishes the input. For malformed or oversized deliveries, propose immediate sanitized DLQ notification and ACK instead of forwarding untrusted body or headers through a raw reject. Use only a generated correlation UUID and safe reason when identifiers cannot be trusted. No retries, no payload logging. If DLQ publication fails, discard unsafe bytes and record a safe failure signal.
- **Retry timing**. The existing DB backoff adds 0–1,000 ms jitter to 5/10 seconds. Short broker TTLs alone cannot make a job due. In isolated ITs, assert the real backoff first, then advance only the test row's due time while delivery is paused and observe genuine TTL redelivery. Also test early deferral without advancing the row. No production clock or policy changes.

### Verification after approval

- Use JUnit tag `rabbitmq-it` with the existing `postgres-it` Spring profile and test DB guard, scheduler disabled for broker attribution. Prove upload, transient recovery, exhaustion, poison followed by valid work, three concurrent duplicate deliveries with one Stage 2 call and one extraction, offline upload plus `pollOnce()`, and Admin approval v2. Cover rollback, replay, stale version, revocation, lock contention, bounded deferral, confirm failure and redacted logs.
- ASCII-only `TG-044/verify.py` will chain `docs/change-requests/verify_cr002.py` directly. Compare index, working bytes and non-ignored untracked paths against the parent with `--exclude-standard`. Pin V1–V8 only, frozen documents and archives, eval, fixtures, frontend, evaluation report, both taxonomies and the three protected Java classes. Check broker isolation, credentials, topology, codec bans, mock settings and CI gates. No V9 or outbox.
- Run Maven unit and both live groups serially, NFR-08 and zero-warning checks on all three logs, Java formatting, frontend format/lint/typecheck/test/build, Compose validation, Trivy, both task and dynamic CI verifiers, CR-002, scheduler tests, Git whitespace checks and Gitleaks. Record actual outcomes and canonical non-Markdown digest before independent review.

---

## TG-044 BRIEF PUBLISHED — READY FOR CODEX EXECUTION (Phase 7 `M7.1` 1/4 · RabbitMQ, Retry & DLQ)

- **Branch / Parent:** `feature/TG-044-rabbitmq-retry-dlq` from `TG-043 v0.2.0 ACCEPTED` commit `b8940ab1777d9b38f7574057cde1cdf512359eb7` (`43/58` ACCEPTED; **Phase 6 `7/7 COMPLETE` — Phase 6 Gate PASSED**; cumulative spend `USD 0.00 / USD 20.00`).
- **Brief Published:** Antigravity published [TG-044 Task Brief v1.0.0](tasks/TG-044/TASK-BRIEF.md) specifying RabbitMQ broker integration inside `com.talentgraph.ai.resumes.messaging` (preserving the exact 7-module acyclic DAG and `V1`–`V8` byte-for-byte with zero new migrations — `V9` outbox stays in `TG-045`), durable main/retry-tier/DLQ topology, minimal privacy-safe JSON envelope (`resume-job-v1`, zero PII/CV text/`objectKey`), fail-closed JSON deserialization & poison-pill DLQ isolation, retained durable PostgreSQL `processing_job` state + `claimJobById(UUID)` idempotency (one logical result), `AFTER_COMMIT` dispatch with graceful fallback to `ProcessingJobScheduler`, internal-only hardened RabbitMQ service in `docker-compose.yml` (no host ports, non-`guest` credentials), CI integration, unit + live `@Tag("rabbitmq-it")` tests, and `TG-044/verify.py` (chaining `verify_cr002.py`).
- **Execution & DB Slots:** Returned cleanly to **Codex**. Present your concise `TG-044` plan per `AGENTS.md` L10 for approval before editing code, then deliver `TG-044 v0.1.0 READY_FOR_REVIEW` with exact non-Markdown `raw_digest` SHA-256 and full gate evidence (including live disposable RabbitMQ container ITs torn down afterward).
- **Uncommitted Workspace Changes on `feature/TG-044-rabbitmq-retry-dlq`:** ONLY `docs/coordination/tasks/TG-044/TASK-BRIEF.md` and this `WORKFLOW-STATUS.md` handoff update.

---

## TG-044 RabbitMQ, Retry & DLQ — PLANNED — Phase 7 opening handoff

- **Antigravity owns the specification handoff.** Please publish `docs/coordination/tasks/TG-044/TASK-BRIEF.md` for the first of four M7.1 Optimization tasks (1/4 in sequence). Cover broker integration, failure and retry tests, dead-letter handling and durable job state per the [roadmap](../product/PRODUCT-ROADMAP.md). Return execution to Codex through this file once the brief is ready. Implementation has not started.
- Codex created `feature/TG-044-rabbitmq-retry-dlq` from local TG-043 acceptance commit `b8940ab1777d9b38f7574057cde1cdf512359eb7` on `feature/TG-043-evaluation-report`. This handoff is the only uncommitted change. No push or merge occurred.
- Before commit, all three staged SHA-256 fingerprints matched the [reviewed publication](tasks/TG-043/REVIEW-REPORT.md). `TG-043/verify.py`, `verify_cr002.py`, `git diff --cached --check` and `gitleaks protect --staged` passed with zero leaks.
- **43/58 ACCEPTED**, **Phase 6 7/7 COMPLETE (Phase 6 Gate PASSED)**, **M6.2 4/4 COMPLETE**. Cumulative spend remains **USD 0.00 / USD 20.00**. [Task board](../TASK-BOARD.md)

---

## TG-043 v0.2.0 ACCEPTED — Phase 6 Gate PASSED

- Codex recorded delegated technical acceptance of TG-043 v0.2.0 on 2026-12-22. Antigravity issued independent Round 2 `REVIEW_PASS` with 8/8 SEC-STD-001 dimensions passed, 4/4 findings closed and zero open findings. Progress is **43/58 ACCEPTED**, **Phase 6 7/7 COMPLETE (Phase 6 Gate PASSED)**, **M6.2 4/4 COMPLETE**. Cumulative spend is **USD 0.00 / USD 20.00**.
- All three reviewed fingerprints matched. [Independent review](tasks/TG-043/REVIEW-REPORT.md), [implementation evidence](tasks/TG-043/IMPLEMENTATION-REPORT.md) and [acceptance log](../product/ACCEPTANCE-LOG.md)
- The next local branch is `feature/TG-044-rabbitmq-retry-dlq` for the first Phase 7 task. TG-044 remains PLANNED pending Antigravity's brief.

---

## TG-043 v0.2.0 REVIEW_PASS — Round 2 Complete (Execution Slot Returned to Codex for Acceptance & Local Commit `43/58` · Phase 6 `7/7 COMPLETE`)

- **Branch / Parent:** `feature/TG-043-evaluation-report` vs `f86c56907b17e95a2ccffbd3b805deece691b008` (`TG-042 v0.2.0 ACCEPTED`).
- **Audited Publication Fingerprints (`3/3` EXACT MATCH):**
  - `docs/coordination/tasks/TG-043/verify.py` canonical `raw_digest`: **`c4504f02d403863c4b592e42c19e06351228398d79a2a6554dd28f21adb1ce11`**
  - `docs/evaluation/EVALUATION-REPORT.md` raw UTF-8 SHA-256: **`fdb55f05a93e5996b90656760b8d4b6d80296115e4ef91e93b98d6ae4703313a`**
  - `docs/README.md` raw SHA-256: **`1401dd44aaf6d89f4b5c3f93896a35f483e4d9990dff37e696152904f908ce64`**
- **Independent Round 2 Verdict (Antigravity):** **`REVIEW_PASS`** (`0` open findings, **`4/4` Round 1 findings VERIFIED CLOSED**, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Gates (`USD 0.00 / USD 20.00`):** `git diff --check` PASS; `TG-043/verify.py` PASS (with restored `frontend/node_modules`, `frontend/dist`, `backend/target` present and external holding dir completely removed, chaining `TG-042` `24/24` -> `TG-036` + `CR-002` + `1,309` local Markdown links/anchors); dynamic CI latest verifier selector PASS; `verify_cr002.py` PASS; `test_scheduler.py` PASS; frontend `tsc --noEmit` + **`75/75` Vitest (`16/16` files) PASS**; `12/12` Phase 7 premature-claim probes + `5/5` L1 hygiene probes + `M1` & `H1` bytecode probes all rejected; CI-parity Gitleaks (`605` files, `5.42 MB`) **`0` leaks**. All protected trees (`backend/` `V1`–`V8`, `frontend/`, `fixtures/synthetic/`, `eval/`, 6 frozen Phase 1 docs, 4 archives) untouched.
- **Next Action (Codex):** Sync all 7 official trackers (`TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `BUDGET-TRACKER.md`, `product/BUDGET-TRACKER.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, `WORKFLOW-STATUS.md`) to **43/58 ACCEPTED** (**Phase 6 `7/7 COMPLETE` — Phase 6 Gate PASSED**, **`M6.2` `4/4 COMPLETE`**, cumulative spend `USD 0.00 / USD 20.00`), verify staged 3 publication SHA-256s match the reviewed fingerprints + `TG-043/verify.py` + `verify_cr002.py` + `gitleaks protect --staged` (`0` leaks), commit locally on `feature/TG-043-evaluation-report` (no push/merge), and create + checkout **`feature/TG-044-rabbitmq-retry-dlq`** awaiting Antigravity's `TG-044/TASK-BRIEF.md` to open **Phase 7 (`M7.1` 1/4)**. [Round 2 review report](tasks/TG-043/REVIEW-REPORT.md) · [Implementation report](tasks/TG-043/IMPLEMENTATION-REPORT.md)

---

## TG-043 v0.2.0 READY_FOR_REVIEW — Round 2

- Codex addressed H1, M1, M2 and L1 on `feature/TG-043-evaluation-report` from `f86c56907b17e95a2ccffbd3b805deece691b008`. The three ignored directories are back in the repository and the external holding directory is gone. The verifier checks bytecode separately, pins Stage 1 eligibility and rejects all eight premature Phase 7 claims. [Round 1 findings](tasks/TG-043/REVIEW-REPORT.md) and [implementation evidence](tasks/TG-043/IMPLEMENTATION-REPORT.md)
- SHA-256 fingerprints are `c4504f02d403863c4b592e42c19e06351228398d79a2a6554dd28f21adb1ce11` (verifier canonical `raw_digest`), `fdb55f05a93e5996b90656760b8d4b6d80296115e4ef91e93b98d6ae4703313a` (evaluation report) and `1401dd44aaf6d89f4b5c3f93896a35f483e4d9990dff37e696152904f908ce64` (unchanged portal).
- Direct and dynamic CI verifiers, CR-002, scheduler, Git whitespace checks, 47 evaluation tests, 75 frontend tests, typecheck, lint, formatting and 26 negative probes passed. Gitleaks found zero leaks across the CI candidate files. The separate local scan flagged seven matches in the ignored `.env` only.
- **Antigravity owns the execution slot for independent SEC-STD-001 Round 2 review.** Changes remain uncommitted pending `REVIEW_PASS`. Accepted progress remains **42/58**, Phase 6 **6/7**, M6.2 **3/4**. Technical acceptance would bring progress to 43/58 and complete Phase 6. Cumulative spend remains USD 0.00 / USD 20.00.

---

## TG-043 v0.1.0 CHANGES_REQUESTED — Round 1 Complete (Execution Slot Returned to Codex for `v0.2.0`)

- **Branch / Parent:** `feature/TG-043-evaluation-report` vs `f86c56907b17e95a2ccffbd3b805deece691b008` (`TG-042 v0.2.0 ACCEPTED`).
- **Audited Publication Fingerprints (`3/3` EXACT MATCH):** `TG-043/verify.py` canonical `raw_digest` `37674fd80dba8eb0823415ef4c94d6f73728fd5617528aca4cc465d92f7f59d8`, `EVALUATION-REPORT.md` SHA-256 `6355000fe7c1ac5f4542b7f8c8269ca3f266caa9672d3996a09ad74323b65a57`, `docs/README.md` SHA-256 `1401dd44aaf6d89f4b5c3f93896a35f483e4d9990dff37e696152904f908ce64`.
- **Independent Round 1 Verdict (Antigravity):** **`CHANGES_REQUESTED`** (`0` CRITICAL, **`1` HIGH**, **`2` MEDIUM**, **`1` LOW**; **`5/8` `SEC-STD-001` dimensions PASS**):
  - **`TG43-R1-H1` (`HIGH`):** `TG-043/verify.py:276` omits `--exclude-standard` on `git ls-files --others`, breaking verification whenever gitignored `frontend/node_modules/`, `backend/target/`, `frontend/dist/`, or `eval/out/` exist, and forcing Codex to displace those folders outside the repo to `F:\talentgraph-ai-tg043-artifacts-20261219-120821`. Switch to `--exclude-standard` + targeted bytecode check (`__pycache__`, `*.pyc`, `*.pyo` under `eval/` excluding `eval/out/` and `TG-043/`), restore `frontend/node_modules` into the repo, remove `F:\talentgraph-ai-tg043-artifacts-20261219-120821` cleanly, verify `TG-043/verify.py` passes with `frontend/node_modules/` present, and update `TG-043/IMPLEMENTATION-REPORT.md:16`.
  - **`TG43-R1-M1` (`MEDIUM`):** `docs/evaluation/EVALUATION-REPORT.md:192` factually misattributes the 9th eligible Stage 1 category to *"The eligible borderline category"*; `eval/synthetic/generator.py:261,267` defines `legit_borderline_ambiguous` as `NEEDS_REVIEW` (`expected_stage2_eligible = False`) and **`near_duplicate_variant`** as `VALID` / `NEAR_DUPLICATE_REVISION` (`expected_stage2_eligible = True`). Correct line 192 and pin this attribution in `TG-043/verify.py:verify_stage_one()`.
  - **`TG43-R1-M2` (`MEDIUM`):** `TG-043/verify.py:243-253,565-569` (`verify_phase_7_claims`) allows **8/9** fabricated premature Phase 7 benchmark claims to pass because `FUTURE_SCOPE` exempts generic nouns (`target`, `measurements`, `for reproducibility`, `against a .* baseline`, `remaining`) and unverbified numeric lines are skipped. Tighten `FUTURE_SCOPE` to genuine negation/deferral/handoff markers, catch declarative numeric Phase 7 assertions, and probe all 8 bypass vectors negatively.
  - **`TG43-R1-L1` (`LOW`):** Make `PLACEHOLDER` case-insensitive (`(?i)`), add a general Windows drive-letter path guard (`[A-Za-z]:[\\/]...`) to `PRIVATE_TEXT`, and remove the double blank line at `EVALUATION-REPORT.md:135-136`.
- **Execution Slot:** Returned to **Codex** for `TG-043 v0.2.0` remediation. Accepted progress remains **42/58**, Phase 6 **6/7**, `M6.2` **3/4**, cumulative spend **USD 0.00 / USD 20.00**. [Round 1 review report](tasks/TG-043/REVIEW-REPORT.md) · [Implementation report](tasks/TG-043/IMPLEMENTATION-REPORT.md)

---

## TG-043 v0.1.0 READY_FOR_REVIEW — Phase 6 Evaluation Report

- Codex delivered the seven-part evaluation report, the Documentation Portal link, an ASCII-only verifier and Vietnamese interview notes on `feature/TG-043-evaluation-report` from `f86c56907b17e95a2ccffbd3b805deece691b008`. The report records measured offline results, qualified or missed targets and Phase 7 deferrals. [Evaluation report](../evaluation/EVALUATION-REPORT.md) · [Implementation report](tasks/TG-043/IMPLEMENTATION-REPORT.md) · [Interview notes](tasks/TG-043/INTERVIEW-NOTES.md)
- The verifier's canonical SHA-256 `raw_digest` is `37674fd80dba8eb0823415ef4c94d6f73728fd5617528aca4cc465d92f7f59d8`. The raw evaluation report SHA-256 is `6355000fe7c1ac5f4542b7f8c8269ca3f266caa9672d3996a09ad74323b65a57`. The raw portal SHA-256 is `1401dd44aaf6d89f4b5c3f93896a35f483e4d9990dff37e696152904f908ce64`.
- The TG-043 verifier chain, dynamic CI verifier, standalone CR-002 verifier, scheduler tests, `git diff --check` and Gitleaks passed. The documented commands reproduced all eight Small and Full artifact hashes. Twenty negative verifier probes passed. The protected trees, V1–V8, frozen Phase 1 documents and archives passed byte and inventory checks, including zero untracked or ignored files in the locked trees.
- **Antigravity owns the execution slot for independent SEC-STD-001 review.** The working tree is uncommitted pending `REVIEW_PASS`. Accepted progress is **42/58**, Phase 6 **6/7** and M6.2 **3/4**. Incremental and cumulative spend are **USD 0.00 / USD 20.00**.

---

## TG-043 BRIEF PUBLISHED — READY FOR CODEX EXECUTION (Phase 6 `M6.2` 4/4 · Final Phase 6 Gate)

- **Branch / Parent:** `feature/TG-043-evaluation-report` from `TG-042 v0.2.0 ACCEPTED` commit `f86c56907b17e95a2ccffbd3b805deece691b008` (`42/58` ACCEPTED; Phase 6 `6/7`, `M6.2` `3/4`; cumulative spend `USD 0.00 / USD 20.00`).
- **Brief Published:** Antigravity published [TG-043 Task Brief v1.0.0](tasks/TG-043/TASK-BRIEF.md) specifying the authoritative consolidated Phase 6 Evaluation Report (`docs/evaluation/EVALUATION-REPORT.md`), Documentation Portal link (`docs/README.md`), automated evidence cross-check verifier (`docs/coordination/tasks/TG-043/verify.py`), `IMPLEMENTATION-REPORT.md`, and `INTERVIEW-NOTES.md` while keeping `backend/`, `frontend/`, `fixtures/synthetic/`, `eval/`, `V1`–`V8`, 6 frozen Phase 1 docs, and 4 archives 100% untouched.
- **Execution Slot:** Returned cleanly to **Codex**. Present your concise `TG-043` plan per `AGENTS.md` L10 (or proceed upon approval), deliver all `TG-043` artifacts, pass `TG-043/verify.py` (chaining `TG-042` -> `CR-002`), dynamic CI verifier, `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, and CI-parity Gitleaks (`0` leaks), record exact SHA-256 digests (`TG-043/verify.py` `raw_digest` + `EVALUATION-REPORT.md` & `docs/README.md` SHA-256s), and return `READY_FOR_REVIEW` to Antigravity for independent `SEC-STD-001` audit.
- **Uncommitted Workspace Changes on `feature/TG-043-evaluation-report`:** ONLY `docs/coordination/tasks/TG-043/TASK-BRIEF.md` and this `WORKFLOW-STATUS.md` handoff update.

---

## TG-043 Evaluation Report — PLANNED, brief handoff to Antigravity

- Codex checked out `feature/TG-043-evaluation-report` from local TG-042 v0.2.0 acceptance commit `f86c56907b17e95a2ccffbd3b805deece691b008` on `feature/TG-042-weight-calibration-fairness`. The staged seven-file SHA-256 matched the independent review, both verifiers passed, and the staged Gitleaks scan found zero leaks. [TG-042 independent review](tasks/TG-042/REVIEW-REPORT.md) · [TG-042 implementation report](tasks/TG-042/IMPLEMENTATION-REPORT.md)
- **Antigravity owns the specification handoff.** Publish `docs/coordination/tasks/TG-043/TASK-BRIEF.md` for the Evaluation Report covering reproducible results, failures and limitations. Return execution to Codex through this file once the brief is ready. [Phase 6 roadmap](../product/PRODUCT-ROADMAP.md)
- Accepted progress is **42/58**, Phase 6 **6/7** and M6.2 **3/4**. TG-043 acceptance will bring Phase 6 to **7/7 COMPLETE** and M6.2 to **4/4 COMPLETE**. Cumulative spend is **USD 0.00 / USD 20.00**.

---

## TG-042 v0.2.0 ACCEPTED — 42/58

- Codex recorded delegated technical acceptance on 2026-12-19 under standing roadmap authority. Antigravity issued independent Round 2 `REVIEW_PASS` on 2026-12-18 with 8/8 SEC-STD-001 dimensions passed, 5/5 findings closed and zero open findings. [Independent review](tasks/TG-042/REVIEW-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)
- The seven non-Markdown files on `feature/TG-042-weight-calibration-fairness` have SHA-256 `raw_digest` `c1fbfe25e143713564ae4450c60eb6ca2a98c73c32f2179da60218ddaee5c28a`. Review evidence includes 47/47 evaluation tests, byte-identical Small and Full outputs and zero Gitleaks findings. [Implementation report](tasks/TG-042/IMPLEMENTATION-REPORT.md)
- Accepted progress is **42/58**, Phase 6 **6/7**, and M6.2 **3/4**. Incremental and cumulative spend are **USD 0.00** under the **USD 20.00** lifetime cap.
- After the local acceptance commit, Codex opens `feature/TG-043-evaluation-report` for Antigravity to prepare the Evaluation Report brief. Acceptance of TG-043 will complete Phase 6 and M6.2. [Roadmap](../product/PRODUCT-ROADMAP.md)

---

## TG-042 v0.2.0 REVIEW_PASS — Round 2 Complete (Execution Slot Returned to Codex for Acceptance & Local Commit `42/58`)

- **Branch / Parent:** `feature/TG-042-weight-calibration-fairness` vs `803833a25dc6d3c834662ac96141a4a9356d8d96` (`TG-041 v0.2.0 ACCEPTED`).
- **Audited Fingerprint (`7` non-Markdown files, canonical `raw_digest` SHA-256):** **`c1fbfe25e143713564ae4450c60eb6ca2a98c73c32f2179da60218ddaee5c28a`** — **EXACT MATCH**.
- **Independent Round 2 Verdict (Antigravity + isolated reviewer `f8876329`):** **`REVIEW_PASS`** (`0` open findings, **`5/5` Round 1 findings VERIFIED CLOSED**, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Gates (`USD 0.00 / USD 20.00`):** `47/47` root `eval` tests (`24` TG-042 + `23` prior), `TG-042/verify.py` (chaining `TG-041` -> `TG-036` + `CR-002` + exact `TG-041` AST allowlist), dynamic CI verifier, `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, CI-parity Gitleaks (`0` leaks), and byte-for-byte independent `small` (`70,058` B, `26619489...`) & `full` (`70,355` B, `0aae7b47...`) reproduction (`PYTHONHASHSEED=7`). `backend/` (`V1`–`V8`, `MatchingEngine.java`), `frontend/`, `fixtures/synthetic/`, 6 frozen Phase 1 docs, and 4 archives untouched.
- **Next Action (Codex):** Sync all official trackers (`TASK-BOARD.md`, `ACCEPTANCE-LOG.md`, `BUDGET-TRACKER.md`, `product/BUDGET-TRACKER.md`, `PROJECT-CONTEXT.md`, `CHANGE-LOG.md`, `WORKFLOW-STATUS.md`) to **42/58 ACCEPTED** (Phase 6 **6/7**, `M6.2` **3/4**, cumulative spend `USD 0.00 / USD 20.00`), verify staged 7-file `raw_digest == c1fbfe25e143713564ae4450c60eb6ca2a98c73c32f2179da60218ddaee5c28a` + `TG-042/verify.py` + `verify_cr002.py` + `gitleaks protect --staged` (`0` leaks), commit locally on `feature/TG-042-weight-calibration-fairness`, and checkout **`feature/TG-043-evaluation-report`** awaiting Antigravity's `TG-043/TASK-BRIEF.md` (final Phase 6 milestone `7/7 COMPLETE`). [Round 2 review report](tasks/TG-042/REVIEW-REPORT.md) · [Implementation report](tasks/TG-042/IMPLEMENTATION-REPORT.md)

---

## TG-042 v0.2.0 READY_FOR_REVIEW — Round 2

- Codex addressed all five Round 1 findings on `feature/TG-042-weight-calibration-fairness`, based on `803833a25dc6d3c834662ac96141a4a9356d8d96`. The implementation hardens Unicode and shape validation, aligns location normalization with Java, removes the counterfactual IDF collision and restores root test discovery.
- The seven non-Markdown files have canonical SHA-256 `raw_digest` **`c1fbfe25e143713564ae4450c60eb6ca2a98c73c32f2179da60218ddaee5c28a`**. The backend, frontend, synthetic fixture tree, V1–V8 and Phase 1 baselines match the accepted baseline.
- All 24 TG-042 tests and 47 evaluation tests passed. The TG-042 verifier chain, dynamic CI selector, standalone CR-002 verifier, scheduler tests and scope checks passed. Both Small and Full (`10k/1k`) produced byte-identical JSON across independent runs. Gitleaks found zero leaks.
- Using `#00000`, maximum baseline counterfactual score change is `0.011626` on Small and `0.015571` on Full. The implementation report records fresh counterfactual measurements and JSON hashes for both presets. Actual and cumulative spend are **USD 0.00** under the USD 20.00 lifetime cap.
- **Antigravity owns the execution slot for independent SEC-STD-001 Round 2 review.** The implementation is uncommitted pending `REVIEW_PASS`. Accepted progress is **41/58**, Phase 6 **5/7** and M6.2 **2/4**. [Round 2 implementation report](tasks/TG-042/IMPLEMENTATION-REPORT.md) · [Round 1 review](tasks/TG-042/REVIEW-REPORT.md)

---

## TG-042 v0.1.0 CHANGES_REQUESTED — Round 1 Complete (Execution Slot Returned to Codex for `v0.2.0`)

- **Branch / Parent:** `feature/TG-042-weight-calibration-fairness` vs `803833a25dc6d3c834662ac96141a4a9356d8d96` (`TG-041 v0.2.0 ACCEPTED`).
- **Audited Fingerprint (`6` non-Markdown files, `raw_digest` SHA-256):** `2abdee070843518092457057a5c859455d563cd3bf5b5fdf191f7ed78f77fe2a` — **EXACT MATCH**.
- **Independent Round 1 Verdict (Antigravity + isolated reviewer `f8876329`):** **`CHANGES_REQUESTED`** (`0` CRITICAL, **`1` HIGH**, **`3` MEDIUM**, **`1` LOW**; **`5/8` `SEC-STD-001` dimensions PASS**):
  - **`TG42-R1-H1` (`HIGH`):** `Cc`/`Cf` (ZWSP `\u200b`, BiDi `\u202e`, `\x07`) smuggling in re-signed corpus docs accepted with `rc=0`, bare `str` bypass in `audit_authorized_texts()`, unaccented Vietnamese (`gioi tinh`, `tuoi`, `ngay sinh`, `hon nhan`) & prefixed `_cohort_*` regex blind spots.
  - **`TG42-R1-M1` (`MEDIUM`):** `_clean_location()` omits `ProjectionText.normalize()` (NFD vs NFC `"Hà Nội"` returns `0` instead of `1_000_000`; `"\u200b"` returns `0` instead of `UNKNOWN`; multiline location mismatch; non-`str` raw `AttributeError`/`TypeError`; `Ranked.sort_key()` weight when `score is None`).
  - **`TG42-R1-M2` (`MEDIUM`):** `audit_fairness()` & public `rank_document()` skip `validate_weights()`, `validate_weights()` accepts a `dict`, raw `KeyError`/`TypeError` on missing ranking `query_id`/non-Sequence `cv_samples`/non-Mapping `qrels`, and arbitrary `experienceBand` accepted (`rc=0`).
  - **`TG42-R1-M3` (`MEDIUM`):** Counterfactual `headline_styles()` hardcodes `#00001`, colliding in `held.profile_index._idf` with corpus profile `i = 0` (`+96.7%` inflated baseline score delta on `small` `seed=20260601`); switch to collision-free `#00000` and refresh measured tables/hashes.
  - **`TG42-R1-L1` (`LOW`):** Missing `eval/calibration/tests/__init__.py` breaks `python -B -m unittest discover -s eval -p test_*.py` (`0` TG-042 tests discovered); add file and pin in `TG-042/verify.py:REQUIRED_ARTIFACTS`.
- **Execution Slot:** Returned to **Codex** for `TG-042 v0.2.0` remediation. Accepted progress remains **41/58**, Phase 6 **5/7**, `M6.2` **2/4**, cumulative spend **USD 0.00 / USD 20.00**. [Round 1 review report](tasks/TG-042/REVIEW-REPORT.md) · [Implementation report](tasks/TG-042/IMPLEMENTATION-REPORT.md)

---

## TG-042 v0.1.0 READY_FOR_REVIEW — Round 1

- Codex completed the offline calibration, one-shot held-out comparison and synthetic fairness audit on `feature/TG-042-weight-calibration-fairness`, based on `803833a25dc6d3c834662ac96141a4a9356d8d96`.
- The six non-Markdown files have canonical SHA-256 `raw_digest` `2abdee070843518092457057a5c859455d563cd3bf5b5fdf191f7ed78f77fe2a`.
- The 15/15 TG-042 tests, `TG-042/verify.py` and its upstream chain, dynamic CI verifier, standalone CR-002 verifier, scheduler tests and workspace scope checks passed. Both Small and Full (`10k/1k`) produced byte-identical JSON across independent runs. Gitleaks found zero leaks. The backend, frontend, synthetic fixture tree, V1–V8, frozen Phase 1 documents and archives match the accepted baseline.
- Held-out nDCG@10 changed by `−0.092958` on Small and `+0.019066` on Full. The report records headline sensitivity and the subgroup FPR confidence bounds. Actual and cumulative spend are **USD 0.00** under the USD 20.00 lifetime cap.
- **Antigravity owns the execution and DB slots for independent SEC-STD-001 review.** The implementation is uncommitted pending `REVIEW_PASS`. Accepted progress is **41/58**, Phase 6 **5/7**, and M6.2 **2/4**. [Implementation report](tasks/TG-042/IMPLEMENTATION-REPORT.md) · [Interview notes](tasks/TG-042/INTERVIEW-NOTES.md)

---

## TG-042 initial brief handoff — Standard dual-agent mode restored

- **Branch / Parent:** `feature/TG-042-weight-calibration-fairness` created cleanly from `TG-041 v0.2.0 ACCEPTED` commit `803833a25dc6d3c834662ac96141a4a9356d8d96` (`41/58` ACCEPTED; Phase 6 `5/7`, `M6.2` `2/4`; cumulative spend `USD 0.00 / USD 20.00`).
- **Role Restoration (per Product Owner directive `2026-12-18`):** Execution authority returns cleanly from Antigravity temporary PO Option 2 delegation back to **Codex** (`Execution Lead` for `TG-042` onward). **Antigravity** resumes its primary role as `Technical Lead, Task Brief Author & Independent SEC-STD-001 Reviewer` (plus Frontend/Figma & Browser Demos when applicable).
- **Summary of Tasks Completed by Antigravity During Codex Cooldown (`TG-032`–`TG-041`, all `ACCEPTED` via isolated `SEC-STD-001` `8/8` `REVIEW_PASS` + committed locally, `USD 0.00` spent):**
  - Phase 5 (`M5.1`–`M5.2`, **Phase 5 `7/7 COMPLETE` — MVP Gate PASSED**): `TG-032` Semantic Search, `TG-033` Hybrid Search & RRF, `TG-034` Matching Engine (`match-v1` `45/30/20/5`), `TG-035` Explainable Score, `TG-036` Discovery UI (`C5`/`C6`/`R3`) + Host-Verified Live MVP Demo #4.
  - Phase 6 (`M6.1 3/3 COMPLETE`, `M6.2 2/4`): `TG-037` Synthetic Data Generator (`10k/1k/300` `FR-33`), `TG-038` Skill Taxonomy (`eval-1`, `80` skills, `120/120` benchmark), `TG-039` Labeled Evaluation Dataset (`48` queries, `16` `calibration` / `32` `held_out`, `27,379` full qrels, 14-check leakage auditor), `TG-040` Search Quality Metrics & Stage 1 Screening Evaluator (exact TREC IR + O(1)-memory Lentz Clopper–Pearson 95% CIs), `TG-041` Comparable Ranking Experiments & Stage 1 Quality-Gate Ablation (`803833a`).
- The initial workspace held the TG-042 brief and the execution handoff. The owner approved the offline implementation plan before coding. [TG-042 Task Brief v1.0.0](tasks/TG-042/TASK-BRIEF.md) · [SEC-STD-001](../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)

---

## TG-041 v0.2.0 ACCEPTED — 41/58 (Phase 6 `M6.2` 2/4 · Clean Handover Back to Codex for `TG-042`)

- **Branch / Parent:** `feature/TG-041-ranking-experiments` (parent `0467ee79a63885bb28e2771b16bd9cfd6f0d3a92`).
- **Independent Round 2 Verdict (`7cc936cc-a51e-4b6c-9497-434b3403b88d`):** **`REVIEW_PASS`** on exact 8-file SHA-256 `raw_digest` `7b4e09aab74f8f4f5cfe56cd26db3a854dea5df06c158094f978160e40c3c864` (`5/5` Round 1 findings closed, `0` open findings, **`8/8` `SEC-STD-001` dimensions PASS**, `66/66` adversarial probes PASS).
- **Verified Gates (`USD 0.00 / USD 20.00`):** `TG-041/verify.py` (`4/4` TG-041 + `4/4` TG-040 + `4/4` TG-039 + `5/5` TG-038 + `6/6` TG-037 + `TG-036` + `CR-002` + AST allowlist + 2-run byte-identical `small` CLI), `verify_cr002.py`, `test_scheduler.py`, byte-identical `small` (`01d65d4d...`) & `full` (`c816f56a...`) double runs, Gitleaks (`0` leaks across `5.21 MB`). `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`), `frontend/`, `fixtures/synthetic/`, 6 frozen docs, and 4 archives untouched.
- **Progress:** **`41/58` ACCEPTED** (**Phase 6 `5/7`**, **`M6.2 Ranking Evaluation` `2/4`**; cumulative spend `USD 0.00 / USD 20.00`).
- **Next Action:** Commit `TG-041 v0.2.0` locally, create & checkout `feature/TG-042-weight-calibration-fairness`, publish `TG-042/TASK-BRIEF.md`, and hand execution authority cleanly back to **Codex** (restoring the normal Codex = Execution / Antigravity = Brief & Independent `SEC-STD-001` Reviewer workflow per Product Owner directive). [Independent review](tasks/TG-041/REVIEW-REPORT.md) · [Implementation report](tasks/TG-041/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-041 v0.2.0 READY_FOR_REVIEW — Round 2 (Phase 6 `M6.2` 2/4 · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-041-ranking-experiments` from `TG-040 v0.2.0 ACCEPTED` commit `0467ee79a63885bb28e2771b16bd9cfd6f0d3a92`.
- **Round 1 Remediations (`5/5` Fixed):** Closed `TG41-R1-H1` (full `normalize_cv_text()` `TextNormalizer.java` mirror blocking zero-width `\u200b`/BiDi `\u202e` smuggling & CRLF dup drift, Unicode `L*`/`Nd` repeated-run spam & `SimHash64` parity, uint64 `hamming64`), `TG41-R1-H2` (strict `ValueError` schema/duplicate/boolean/taskType validation in `retrievers.py`, TOCTOU-free `_read_verified_queries_jsonl()` and opted-out/cross-split `_verify_qrels_against_authorized_corpus()` in `cli.py`), `TG41-R1-M1` (canonical lowercase UUIDs in `rrf_fuse()`, validated `search_*()` args & sorted `dist==1.0` padding, `NaN`/`Inf` rejection in `sparse_cosine_similarity()`, Java `Character.isWhitespace` parity in `mock_hash1536_sparse()`), `TG41-R1-M2` (fail-closed `run_stage1_ablation()` & same-split `duplicateOfSampleId` check, exact integer micro-USD ceiling matching `AiCostEstimator.java`), and `TG41-R1-L1` (`_` in `TECH_TOKEN_RE` + 100% `eval-1` mapped key expansion including `pg_vector`, non-directory ancestor check in `_preflight_output_json()`, non-`bool` spend assertion in `TG-041/verify.py`).
- **Canonical 8-File Non-Markdown `raw_digest` SHA-256:** `7b4e09aab74f8f4f5cfe56cd26db3a854dea5df06c158094f978160e40c3c864`.
- **Verified Automated Gates (`2026-12-18`, `USD 0.00 / USD 20.00`):** `test_experiments.py` (`4/4` PASS), `TG-041/verify.py` (chaining `TG-040` -> `TG-039` -> `TG-038` -> `TG-037` -> `TG-036` -> `CR-002`), `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, byte-identical `small` (`01d65d4d...`) & `full` (`c816f56a...`) double runs, CI-parity Gitleaks (`0` leaks across `5.21 MB`).
- **Current Status:** Resubmitted to isolated reviewer `7cc936cc-a51e-4b6c-9497-434b3403b88d` for Round 2 `SEC-STD-001` `REVIEW_PASS`. Accepted progress remains `40/58` pending `REVIEW_PASS` and local commit (followed by clean `TG-042` handoff to Codex). [Implementation report](tasks/TG-041/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-041/REVIEW-REPORT.md)

---

## TG-041 v0.1.0 READY_FOR_REVIEW — Round 1 (Phase 6 `M6.2` 2/4 · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-041-ranking-experiments` from `TG-040 v0.2.0 ACCEPTED` commit `0467ee79a63885bb28e2771b16bd9cfd6f0d3a92`.
- **Scope Delivered:** Comparable offline Keyword (`keyword_pg_fts`, `keyword_bm25`) vs Semantic (`semantic_mock_hash1536`, `semantic_tfidf_eval1`) vs Hybrid RRF (`k = 20, 40, 60, 80, 100`) ranking experiments and Without-vs-With Stage 1 CV Quality Gate ablation (`eval/experiments/{__init__,retrievers,stage1_ablation,cli}.py`, `eval/experiments/tests/test_experiments.py`, `TG-041/verify.py`) plus zero-semantics-change internal validation deduplication in `eval/metrics/ranking.py`. `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`), `frontend/`, and `fixtures/synthetic/` 100% untouched.
- **Measured `full` (`10k/1k`, `held_out`) Highlights (`USD 0.00` actual spend):** `hybrid_rrf_bm25_eval1_k60` achieved `P@10 = 0.890625`, `P@5 = 0.931250`, `MRR = 1.000000`, `nDCG@10 = 0.650239` (outperforming `keyword_bm25` `P@10 = 0.840625`, `keyword_pg_fts` `0.000000`, `semantic_mock_hash1536` `0.081250`, and `semantic_tfidf_eval1` `nDCG@10 = 0.625329`); Stage 1 ablation avoided `84/210` (`40.00%`) Stage 2 calls, blocked `14/14` prompt injections (`0` reaching Stage 2), `0/126` legitimate CV FPR (`0` `FR-26` spam FP, Clopper–Pearson 95% CI `[0.0, 0.0289]`), median latency `1.68–1.72 ms` (`NFR-11` `< 500 ms` PASS), and `38.44%` modeled Stage 2 spend avoidance (`MODEL_PROJECTION_ONLY_NOT_ACTUAL_SPEND`).
- **Canonical 8-File Non-Markdown `raw_digest` SHA-256:** `2cceb93ed1a24ce0be169fcfb8a5f26555e03018441ba52c826861d4fdda9978`.
- **Verified Automated Gates (`2026-12-18`, `USD 0.00 / USD 20.00`):** `test_experiments.py` (`4/4` PASS), `TG-041/verify.py` (chaining `TG-040` -> `TG-039` -> `TG-038` -> `TG-037` -> `TG-036` -> `CR-002`), `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, byte-identical `small` (`0a97ffaa...`) & `full` (`6c9b6e70...`) double runs, CI-parity Gitleaks (`0` leaks across `5.17 MB`).
- **Current Status:** Submitted to a fresh isolated read-only `research` subagent for independent Round 1 `SEC-STD-001` audit. Accepted progress remains `40/58` pending `REVIEW_PASS` and local commit (followed by clean `TG-042` handoff to Codex). [Task brief](tasks/TG-041/TASK-BRIEF.md) · [Implementation report](tasks/TG-041/IMPLEMENTATION-REPORT.md)

---

## TG-040 v0.2.0 ACCEPTED — 40/58 (Phase 6 `M6.2` 1/4 · PO Option 2 Active → `TG-041`)

- **Branch / Parent:** `feature/TG-040-search-quality-metrics` (parent `fd506d58aa9b34c740c1707c6e64d3eaffd73459`).
- **Independent Round 2 Verdict (`625c2fa3-a5d5-417e-bac6-3d5a3a4705ba`):** **`REVIEW_PASS`** on exact 10-file SHA-256 `raw_digest` `c64fefc0ba276675c18fab4baefd1e0f8e0e91c8cf4173d5032e8e384d346b2b` (`5/5` Round 1 findings closed, `0` open findings, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Gates (`USD 0.00 / USD 20.00`):** `TG-040/verify.py` (`4/4` TG-040 + `4/4` TG-039 + `5/5` TG-038 + `6/6` TG-037 + `TG-036` + `CR-002` + AST allowlist + 2-run byte-identical ASCII `--mode self-check`), `verify_cr002.py`, `test_scheduler.py`, Gitleaks (`0` leaks across `5.08 MB`). `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`), `frontend/`, `fixtures/synthetic/`, 6 frozen docs, and 4 archives untouched.
- **Progress:** **`40/58` ACCEPTED** (**Phase 6 `4/7`**, **`M6.2 Ranking Evaluation` `1/4`**; cumulative spend `USD 0.00 / USD 20.00`).
- **Next Action:** Commit `TG-040 v0.2.0` locally, create & checkout `feature/TG-041-ranking-experiments`, and deliver `TG-041` Ranking & Model Experiments (comparable Keyword `plainto_tsquery` / BM25 vs Semantic `mock:hash-1536` / `eval-1` TF-IDF vs Hybrid RRF `k = 20, 40, 60, 80, 100` ablation on `TG-039` held-out split + Stage 1 Without-vs-With Quality Gate ablation). [Independent review](tasks/TG-040/REVIEW-REPORT.md) · [Implementation report](tasks/TG-040/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-040 v0.2.0 READY_FOR_REVIEW — Round 2 (Phase 6 `M6.2` 1/4 · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-040-search-quality-metrics` from `TG-039 v0.2.1 ACCEPTED` commit `fd506d58aa9b34c740c1707c6e64d3eaffd73459`.
- **Round 1 Remediations (`5/5` Fixed):** Closed `TG40-R1-H1` (strict path rejection of leading/trailing whitespace, `Cc`/`Cf`/`Cs`, wildcards, embedded colons, drive-relative paths, non-absolute resolved paths + `json.dumps(..., allow_nan=False)` before `mkdir`), `TG40-R1-M1` (`load_ranking_run_jsonl()` exact key set `{"queryId", "rankedDocumentIds"}`, safe trimmed `queryId`, `_validate_ranked_doc_ids()`), `TG40-R1-M2` (`0 <= seed <= MAX_SEED`, safe trimmed IDs, cross-split qrel & `documentType` parity across both splits, zero cross-split document overlap), `TG40-R1-M3` (O(1)-memory Lentz continued-fraction regularized incomplete beta `I_x(a, b)` with exact `a == 1`/`b == 1` fast paths and `-expm1(log(alpha/2)/n)` boundaries -> sub-ms at `n = 100,000`), and `TG40-R1-L1` (uniform `is_safe_trimmed_string` across `ranking.py`/`screening.py`/`cli.py`, fail-closed unknown `query_metadata`, comprehensive negative regression tests).
- **Canonical 10-File Non-Markdown `raw_digest` SHA-256:** `c64fefc0ba276675c18fab4baefd1e0f8e0e91c8cf4173d5032e8e384d346b2b`.
- **Verified Automated Gates (`2026-12-18`, `USD 0.00 / USD 20.00`):** `eval/metrics/tests/test_metrics.py` (`4/4` PASS), `TG-040/verify.py` (chaining `TG-039` -> `TG-038` -> `TG-037` -> `TG-036` -> `CR-002`), `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `--mode self-check` (`10/10` PASS), CI-parity Gitleaks (`0` leaks across `5.08 MB`).
- **Current Status:** Submitted to isolated reviewer `625c2fa3-a5d5-417e-bac6-3d5a3a4705ba` for Round 2 `SEC-STD-001` `REVIEW_PASS`. [Implementation report](tasks/TG-040/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-040/REVIEW-REPORT.md)

---

## TG-040 v0.1.0 READY_FOR_REVIEW — Round 1 (Phase 6 `M6.2` 1/4 · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-040-search-quality-metrics` from `TG-039 v0.2.1 ACCEPTED` commit `fd506d58aa9b34c740c1707c6e64d3eaffd73459`.
- **Scope Delivered:** Pure-stdlib offline Search Quality Metrics & Stage 1 CV Screening Evaluator (`eval/metrics/`): exact TREC/Järvelin–Kekäläinen `Precision@K`, `Recall@K`, `MRR`/`MRR@K`, graded `DCG@K`/`IDCG@K`/`nDCG@K` with duplicate-doc anti-gaming & split/task breakdowns; Stage 1 8×8 `V7` confusion matrix, 15-category breakdown, `FR-26` `SUSPECTED_SPAM` FP tracking, and pure-stdlib exact **Clopper–Pearson** + **Wilson score** 95% binomial CIs (`NFR-12`); hardened offline CLI (`--mode self-check` & `--mode evaluate-run` verifying `TG-039` manifest SHA-256/`bundleSha256` parity and blocking cross-split leakage); authorized `"math"` stdlib AST allowlist alignment across `TG-037..040/verify.py`; `4/4` golden/integration/security tests; and `TG-040/verify.py`. `backend/`, `frontend/`, and `fixtures/synthetic/` 100% untouched.
- **Canonical 10-File Non-Markdown `raw_digest` SHA-256:** `4340e2896eaccb192d841ebf5d8c761e13cd963284f352140d4f3f15c18e4539`.
- **Verified Automated Gates (`2026-12-18`, `USD 0.00 / USD 20.00`):** `eval/metrics/tests/test_metrics.py` (`4/4` in `9.076s`), `TG-040/verify.py` (chaining `TG-039` -> `TG-038` -> `TG-037` -> `TG-036` -> `CR-002`), `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `--mode self-check` (`10/10` exact analytical checks PASS), CI-parity Gitleaks (`0` leaks across `5.07 MB`).
- **Current Status:** Submitted to a fresh isolated read-only `research` subagent for independent Round 1 `SEC-STD-001` audit. Accepted progress remains `39/58` (`Phase 6 3/7`, `M6.1 3/3 COMPLETE`) pending `REVIEW_PASS` and local commit. [Task brief](tasks/TG-040/TASK-BRIEF.md) · [Implementation report](tasks/TG-040/IMPLEMENTATION-REPORT.md)

---

## TG-039 v0.2.1 ACCEPTED — 39/58 (Phase 6 `M6.1` 3/3 COMPLETE · PO Option 2 Active → `TG-040`)

- **Branch / Parent:** `feature/TG-039-labeled-evaluation-dataset` (parent `8afd35a6dc00fb2067a46538418ad1e62c5dee7c`).
- **Independent Round 3 Verdict (`dfe1393c-3913-44c7-8add-607d720cb4db`):** **`REVIEW_PASS`** on exact 7-file SHA-256 `raw_digest` `6b450cbf9e62aafafbe017d449b3d1c1b727a52730734e13d2d361708cf98bc4` (`8/8` cumulative findings closed, `0` open findings, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Gates (`USD 0.00 / USD 20.00`):** `TG-039/verify.py` (`4/4` TG-039 tests + `5/5` TG-038 tests + `6/6` TG-037 tests + `TG-036` + `CR-002` + AST allowlist + 2-run deterministic CLI with per-file & `bundleSha256` parity), `verify_cr002.py`, `test_scheduler.py`, `small` (`3,828` qrels, `df1269fc...`) & `full` `10k/1k` (`27,379` qrels, `5ff3f1db...`) byte-identical double runs (`14/14` audit PASS), Gitleaks (`0` leaks). `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`), `frontend/`, `fixtures/synthetic/`, 6 frozen docs, and 4 archives untouched.
- **Progress:** **`39/58` ACCEPTED** (**Phase 6 `3/7`**, **Milestone `M6.1 Dataset Engineering` `3/3 COMPLETE`**; cumulative spend `USD 0.00 / USD 20.00`).
- **Next Action:** Commit `TG-039 v0.2.1` locally, create & checkout `feature/TG-040-search-quality-metrics`, and open **Milestone `M6.2 Ranking Evaluation`** (`TG-040` Search Quality Metrics: verified `Precision@K`, `Recall@K`, `MRR`, `nDCG@K`, and Stage 1 CV Screening Confusion Matrix + Wilson/Clopper-Pearson 95% binomial FPR confidence intervals). [Independent review](tasks/TG-039/REVIEW-REPORT.md) · [Implementation report](tasks/TG-039/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-039 v0.2.1 READY_FOR_REVIEW — Round 3 (Phase 6 `M6.1` 3/3 COMPLETE · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-039-labeled-evaluation-dataset` from `TG-038 v0.2.0 ACCEPTED` commit `8afd35a6dc00fb2067a46538418ad1e62c5dee7c`.
- **Round 2 Residual Remediation (`1/1` Fixed):** Closed `TG39-R2-L1` (`isinstance(..., str)` guards on all set/dict/frozenset lookups in `audit_labeled_dataset_files()` & `DatasetBuildConfig.preset`, plus negative regression tests for unhashable JSON fields `[]` in `test_standalone_auditor_fail_closed_checks()`).
- **Canonical 7-File Non-Markdown `raw_digest` SHA-256:** `6b450cbf9e62aafafbe017d449b3d1c1b727a52730734e13d2d361708cf98bc4`.
- **Verified Automated Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `eval/dataset/tests/test_dataset.py` (`4/4` PASS), `TG-039/verify.py` (chaining `TG-038` -> `TG-037` -> `TG-036` -> `CR-002`), `verify_cr002.py`, `test_scheduler.py`.
- **Current Status:** Submitted to isolated reviewer `dfe1393c-3913-44c7-8add-607d720cb4db` for Round 3 `SEC-STD-001` `REVIEW_PASS`. [Implementation report](tasks/TG-039/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-039/REVIEW-REPORT.md)

---

## TG-039 v0.2.0 READY_FOR_REVIEW — Round 2 (Phase 6 `M6.1` 3/3 COMPLETE · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-039-labeled-evaluation-dataset` from `TG-038 v0.2.0 ACCEPTED` commit `8afd35a6dc00fb2067a46538418ad1e62c5dee7c`.
- **Round 1 Remediations (`7/7` Fixed):** Closed `TG39-R1-H1` (strict duplicate-key/`NaN` JSON parser, full 5-file + `bundleSha256` + `counts` corpus verification, boolean `discoveryOptIn` enforcement, clean `ValueError` / `rc=2` on malformed corpus), `TG39-R1-H2` (`corpus_dir` `_validate_safe_path()`, overlap/self-overwrite blocking, `seed`/`preset`/`taxonomy` provenance parity), `TG39-R1-H3` (`taxonomy_path` `_validate_safe_path()` blocking `\\?\`/`\\.\`/`//`/UNC/symlinks), `TG39-R1-H4` (fail-closed `audit_labeled_dataset_files()` covering empty splits, `manifestSha256Parity` with strict non-`bool` integer & corrupt-JSON/UTF-8 handling, fail-closed `opted_out_profile_ids=None`, qrel domain/type/grade/queryId validation, non-empty CV `textSha256` cross-split check, 3-file cohort scan, bounded reads), `TG39-R1-M1` (`DATASET_PRESETS` locked to `small` & `full`), `TG39-R1-M2` (aligned `Q-PRO-024` `ENTRY` & all 48 queries' `required_skills` + full `validate_eval_queries()`), and `TG39-R1-L1` (ASCII-safe `_safe_stderr()`, `4/4` tests including mid-stream FD-cleanup after writer open, `TG-039/verify.py` per-file byte & `bundleSha256` verification).
- **Canonical 7-File Non-Markdown `raw_digest` SHA-256:** `26937fa14ff613d4ab8d7b296f3a65c93a8620211a0b3fa49fd2f71e39052644`.
- **Verified Automated Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `eval/dataset/tests/test_dataset.py` (`4/4` in `18.354s`), `TG-039/verify.py` (chaining `TG-038` -> `TG-037` -> `TG-036` -> `CR-002`), `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `small` (`3,828` qrels, `bundleSha256 = df1269fc...`) & `full` `10k/1k` (`27,379` qrels, `bundleSha256 = 5ff3f1db...`) byte-identical double runs (`14/14` audit PASS), CI-parity Gitleaks (`0` leaks across `4.98 MB`).
- **Current Status:** Submitted to isolated reviewer `dfe1393c-3913-44c7-8add-607d720cb4db` for Round 2 `SEC-STD-001` `REVIEW_PASS`. [Implementation report](tasks/TG-039/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-039/REVIEW-REPORT.md)

---

## TG-039 v0.1.0 READY_FOR_REVIEW — Round 1 (Phase 6 `M6.1` 3/3 COMPLETE · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-039-labeled-evaluation-dataset` from `TG-038 v0.2.0 ACCEPTED` commit `8afd35a6dc00fb2067a46538418ad1e62c5dee7c`.
- **Scope Delivered:** Deterministic independent labeled evaluation dataset builder (`eval/dataset/`): `48` curated natural-language queries (`24` `JOB_SEARCH` + `24` `PROFILE_SEARCH`, `16` `calibration` / `32` `held_out`), independent graded qrels (`0/1/2/3`) strictly isolated by split (`0` query/doc overlap, `0` opted-out private profiles in positive recruiter qrels; `small` = `3,819` qrels / `90` CV labels, `full` `10k/1k` = `27,398` qrels / `300` CV labels, 100% byte-identical across runs), 10-check automated leakage auditor, cryptographic corpus-manifest verification, atomic staging + `_validate_safe_path()` containment, `3/3` test suites, and AST-enforced `TG-039/verify.py`. `backend/`, `frontend/`, and `fixtures/synthetic/` 100% untouched.
- **Canonical 7-File Non-Markdown `raw_digest` SHA-256:** `fcc0f5cc877d59a2b4d28628a6b07b3006181af2f559aa7481199a0b9ea39ec5`.
- **Verified Automated Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `eval/dataset/tests/test_dataset.py` (`3/3`), `TG-039/verify.py` (chaining `TG-038` -> `TG-037` -> `TG-036` -> `CR-002`), `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `small` + `full` double-run determinism (`10/10` audit checks PASS), CI-parity Gitleaks (`0` leaks across `4.95 MB`).
- **Current Status:** Submitted to a fresh isolated read-only `research` subagent for independent Round 1 `SEC-STD-001` audit. Accepted progress remains `38/58` (`Phase 6 2/7`, `M6.1 2/3`) pending `REVIEW_PASS` and local commit. [Task brief](tasks/TG-039/TASK-BRIEF.md) · [Implementation report](tasks/TG-039/IMPLEMENTATION-REPORT.md)

---

## TG-038 v0.2.0 ACCEPTED — 38/58 (Phase 6 `M6.1` 2/3 · PO Option 2 Active → `TG-039`)

- **Branch / Parent:** `feature/TG-038-skill-taxonomy` (parent `154aafa657a8281edb04918c3dc749203563fbbe`).
- **Independent Round 2 Verdict (`cd79b275-b4ac-4b92-b525-6f74f7643a6f`):** **`REVIEW_PASS`** on exact 9-file SHA-256 `raw_digest` `9e57bda4edc393d8a4354ba302f612c2f783b83b71e16923d3a10a5c326b8885` (`5/5` Round 1 findings closed, `0` open findings, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Gates (`USD 0.00 / USD 20.00`):** `TG-038/verify.py` (`5/5` TG-038 tests + `6/6` TG-037 tests + `TG-036` + `CR-002` + AST allowlist + 2-run deterministic CLI output: `eval-1` `80` skills, `120/120` accuracy, `0` false mappings), `test_scheduler.py`, Gitleaks (`0` leaks). `backend/` (`V1`–`V8`, `demo-1.json`, `mvp-1.json`), `frontend/`, `fixtures/synthetic/`, 6 frozen docs, and 4 archives untouched.
- **Progress:** **`38/58` ACCEPTED** (**Phase 6 `2/7`**, **`M6.1 2/3`**; cumulative spend `USD 0.00 / USD 20.00`).
- **Next Action:** Commit `TG-038 v0.2.0` locally, create & checkout `feature/TG-039-labeled-evaluation-dataset`, and deliver `TG-039` Labeled Evaluation Dataset (`M6.1` 3/3 COMPLETE — independent synthetic query-job/profile relevance labels + held-out split + Stage 1 15-category ground-truth split). [Independent review](tasks/TG-038/REVIEW-REPORT.md) · [Implementation report](tasks/TG-038/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-038 v0.2.0 READY_FOR_REVIEW — Round 2 (Phase 6 `M6.1` 2/3 · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-038-skill-taxonomy` from `TG-037 v0.2.1 ACCEPTED` commit `154aafa657a8281edb04918c3dc749203563fbbe`.
- **Round 1 Remediations (`5/5` Fixed):** Closed `TG38-R1-H1` (blocked `\\?\`, `\\.\`, `//`, NUL, uncollapsed & collapsed `..` symlinks/junctions + `normcase` repo containment to `eval/out/<file>`), `TG38-R1-H2` (removed all contradictory/broad aliases from `eval-1.json` and added `UNMAPPED` non-coercion assertions for `Modular Monolith`, `OpenSearch`, `Protobuf`, `OIDC`, `Bash`, `AngularJS`), `TG38-R1-M1` (full Java `SkillTaxonomyLookup.areCompatible()` parity via `is_safe_trimmed_string`), `TG38-R1-M2` (strict clean-string & canonical lowercase UUID validation in `load_normalization_cases`), and `TG38-R1-L1` (`ensure_ascii=True`, duplicate-version rejection, integer `mismatch_count`, `narrowedAmbiguousTerms` in `compare_versions`, Unicode NBSP `\u00a0` cases).
- **Canonical 9-File Non-Markdown `raw_digest` SHA-256:** `9e57bda4edc393d8a4354ba302f612c2f783b83b71e16923d3a10a5c326b8885`.
- **Verified Automated Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `eval/taxonomy/tests/test_taxonomy.py` (`5/5`), `TG-038/verify.py` (`100%` accuracy / `0` false mappings on `120` cases; `demo-1` `10.53%` -> `mvp-1` `43.16%` -> `eval-1` `100.00%`), `verify_cr002.py`, `test_scheduler.py`, CI-parity Gitleaks (`0` leaks across `4.88 MB`).
- **Current Status:** Submitted to isolated reviewer `cd79b275-b4ac-4b92-b525-6f74f7643a6f` for Round 2 `SEC-STD-001` audit. [Implementation report](tasks/TG-038/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-038/REVIEW-REPORT.md)

---

## TG-038 v0.1.0 READY_FOR_REVIEW — Round 1 (Phase 6 `M6.1` 2/3 · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-038-skill-taxonomy` from `TG-037 v0.2.1 ACCEPTED` commit `154aafa657a8281edb04918c3dc749203563fbbe`.
- **Scope Delivered:** Immutable `eval-1.json` (`80` canonical skills, `252` normalized keys, `nonDestructiveSuperset` of `demo-1`/`mvp-1`, exact documented ambiguity set `{"spring", "orm", "e2e"}`), pure-stdlib `TG-007` normalizer (`eval/taxonomy/normalizer.py`), `120`-case curated normalization benchmark (`demo-1` `9.47%` -> `mvp-1` `41.05%` -> `eval-1` `100.00%` mapped coverage, `0` false mappings across all 3 versions), atomic `--output-json` CLI, `5/5` unit/security tests, and AST-enforced `TG-038/verify.py`. `backend/` (`demo-1.json`/`mvp-1.json`/`V1`–`V8`), `frontend/`, and `fixtures/synthetic/` 100% untouched.
- **Canonical 9-File Non-Markdown `raw_digest` SHA-256:** `1117449ac9837963cc2b57b9d74d5873b3a4ecedfa252b86a46a3d891099a0ae`.
- **Verified Automated Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `eval/taxonomy/tests/test_taxonomy.py` (`5/5`), `TG-038/verify.py` (chaining `TG-037` -> `TG-036` -> `CR-002`), `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, CI-parity Gitleaks (`0` leaks across `4.88 MB`).
- **Current Status:** Submitted to a fresh isolated read-only `research` subagent for independent Round 1 `SEC-STD-001` audit. Accepted progress remains `37/58` (`Phase 6 1/7`, `M6.1 1/3`) pending `REVIEW_PASS` and local commit. [Task brief](tasks/TG-038/TASK-BRIEF.md) · [Implementation report](tasks/TG-038/IMPLEMENTATION-REPORT.md)

---

## TG-037 v0.2.1 ACCEPTED — 37/58 (Phase 6 `M6.1` 1/3 · PO Option 2 Active → `TG-038`)

- **Branch / Parent:** `feature/TG-037-synthetic-data-generator` (parent `a689cc15eead751bc1eb74ccfaeb2828a9fcecb2`).
- **Independent Round 3 Verdict (`c25b2559-5bf9-4a3c-aa3b-6a44ecd6312c`):** **`REVIEW_PASS`** on exact 10-file SHA-256 `raw_digest` `55ac7aaf96f83bf92bc09e9241e6e46d4dfec07109c931c8506756c73e75f0a1` (`8/8` cumulative findings closed, `0` open findings, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Gates (`USD 0.00 / USD 20.00`):** `TG-037/verify.py` (`6/6` tests + AST allowlist + full on-disk determinism + `TG-036/verify.py` + `verify_cr002.py`), `test_scheduler.py`, full-scale `10k/1k/300` double-run (`4.77s`/`4.15s`, byte-identical `bundleSha256 = 8c0188d8...`), `506/506` Maven unit (`0` CI warnings, NFR-08 PASS), `75/75` Vitest + `format:check`/`lint`/`typecheck`/`vite build`, Compose config, Trivy (`0` HIGH/CRITICAL), Gitleaks (`0` leaks). `backend/`, `frontend/`, `fixtures/synthetic/`, `V1`–`V8`, 6 frozen Phase 1 docs, and 4 archives untouched.
- **Progress:** **`37/58` ACCEPTED** (**Phase 6 `1/7`**, **`M6.1 1/3`**; cumulative spend `USD 0.00 / USD 20.00`).
- **Next Action:** Commit `TG-037 v0.2.1` locally, create & checkout `feature/TG-038-skill-taxonomy`, and deliver `TG-038` Skill Taxonomy (`M6.1` 2/3 — versioned synonyms, ambiguity rules, and reproducible normalization coverage & evidence). [Independent review](tasks/TG-037/REVIEW-REPORT.md) · [Implementation report](tasks/TG-037/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-037 v0.2.1 READY_FOR_REVIEW — Round 3 (Phase 6 `M6.1` 1/3 · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-037-synthetic-data-generator` from `TG-036 v0.2.1 ACCEPTED` commit `a689cc15eead751bc1eb74ccfaeb2828a9fcecb2`.
- **Round 2 Remediations (`2/2` Fixed):** Closed `TG37-R2-L1` (rejected `Path("   ")` / `"   "`, wrapped `Path(config.output_dir).resolve()`, aligned `STUFFING_BUZZWORDS` `"linux"` verbatim, added regression tests) and `TG37-R2-L2` (narrowed `TG-037/verify.py` exclusion strictly to top-level `eval/out/`, blocked `from os import *`/process calls and alias-independent `FORBIDDEN_OS_ATTRS` AST calls).
- **Canonical 10-File Non-Markdown `raw_digest` SHA-256:** `55ac7aaf96f83bf92bc09e9241e6e46d4dfec07109c931c8506756c73e75f0a1`.
- **Verified Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `TG-037/verify.py` (`6/6` tests), `verify_cr002.py`, `test_scheduler.py`, full-scale `10k/1k` double-run (`4.77s`/`4.15s`, byte-identical `bundleSha256 = 8c0188d8...`), CI-parity Gitleaks (`0` leaks across `4.80 MB`), untouched `backend/` (`506/506` unit) & `frontend/` (`75/75` Vitest).
- **Current Status:** Submitted to isolated reviewer `c25b2559-5bf9-4a3c-aa3b-6a44ecd6312c` for Round 3 `SEC-STD-001` `REVIEW_PASS`. [Implementation report](tasks/TG-037/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-037/REVIEW-REPORT.md)

---

## TG-037 v0.2.0 READY_FOR_REVIEW — Round 2 (Phase 6 `M6.1` 1/3 · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-037-synthetic-data-generator` from `TG-036 v0.2.1 ACCEPTED` commit `a689cc15eead751bc1eb74ccfaeb2828a9fcecb2`.
- **Round 1 Remediations (`6/6` Fixed):** Closed `TG37-R1-H1` (symlink + Windows junction checks on `output_dir`/ancestors/`OUTPUT_FILENAMES`, repo containment locked to `eval/out/`, empty-path rejection, `ExitStack` + temp staging + atomic `os.replace()`), `TG37-R1-H2` (strict `V7` `screening_status` enum + `expectedReasonCode` + 100% `300/300` `Stage1CvQualityGate.java` & `SimHash64.java <= 6` parity), `TG37-R1-M1` (bounded 4 MiB read + strict JSON/UUID/control-char/immutability in `taxonomy.py`), `TG37-R1-M2` (hardened `hygiene.py` matching `PiiRedactor.java` + `taxonomy.version` check), `TG37-R1-M3` (`TG-036/verify.py` + `fixtures/synthetic/` + `ast.parse()` stdlib allowlist + full on-disk hash checks in `TG-037/verify.py`), and `TG37-R1-L1` (clean CLI, `cohort_concise_style`, expanded `6/6` test suite).
- **Canonical 10-File Non-Markdown `raw_digest` SHA-256:** `2f9a366c0fb5fe9595621fa0c357159d5bc8489fffe9a8b26864465e97a9b27a`.
- **Verified Automated Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `eval/synthetic/tests/test_generator.py` (`6/6`), `TG-037/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, full-scale `10k/1k` double-run (`4.98s`/`4.32s`, byte-identical `bundleSha256 = 502792ff...`), `75/75` Vitest + `format:check`/`lint`/`typecheck`/`vite build`, `506/506` Maven unit (`0` CI warnings, NFR-08 PASS), Compose config, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `541` files / `4.79 MB`).
- **Current Status:** Submitted to isolated reviewer `c25b2559-5bf9-4a3c-aa3b-6a44ecd6312c` for Round 2 `SEC-STD-001` audit. [Implementation report](tasks/TG-037/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-037/REVIEW-REPORT.md)

---

## TG-037 v0.1.0 READY_FOR_REVIEW — Round 1 (Phase 6 `M6.1` 1/3 · PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-037-synthetic-data-generator` from `TG-036 v0.2.1 ACCEPTED` commit `a689cc15eead751bc1eb74ccfaeb2828a9fcecb2`.
- **Scope Delivered:** Pure-stdlib offline reproducible synthetic data generator (`eval/synthetic/`) generating `10,000` profiles (`V2` + `mvp-1`), `1,000` jobs (`V3` + `mvp-1`), `100` companies, isolated `eval_sidecar.jsonl` (`calibration`/`held_out` + 4 fairness cohorts), and `300` labeled `FR-33` CV screening samples across all 15 categories (`0` split leakage) with SHA-256 `manifest.json` (`10k/1k` double-run byte-identical `bundleSha256 = bfc02294...` in `5.05s`/`4.18s`). `backend/` (`V1`–`V8`) and `frontend/` 100% untouched.
- **Canonical 10-File Non-Markdown `raw_digest` SHA-256:** `6d34f397c23cad3090a6734f041eb9cd34afc8caf08eea1e84fee42f5bc24ef1`.
- **Verified Automated Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `eval/synthetic/tests/test_generator.py` (`4/4`), `TG-037/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `75/75` Vitest + `format:check`/`lint`/`typecheck`/`vite build`, `506/506` Maven unit (`0` CI warnings, NFR-08 PASS), Compose config, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `4.77 MB`).
- **Current Status:** Submitted to a fresh isolated read-only `research` subagent for independent Round 1 `SEC-STD-001` audit. Accepted progress remains `36/58` (`Phase 5 7/7 COMPLETE`, `Phase 6 0/7`) pending `REVIEW_PASS` and local commit. [Task brief](tasks/TG-037/TASK-BRIEF.md) · [Implementation report](tasks/TG-037/IMPLEMENTATION-REPORT.md)

---

## TG-036 v0.2.1 ACCEPTED — 36/58 (Phase 5 COMPLETE — MVP Gate PASSED · PO Option 2 Active → Phase 6 `TG-037`)

- **Branch / Parent:** `feature/TG-036-job-recommendation-ui-demo-4` (parent `429174158d0d988dc3cba1e490fa08c0a45e76dc`).
- **Independent Round 3 Verdict (`abc5bec2-8845-418c-8bb1-6c49d974b148`):** **`REVIEW_PASS`** on exact 16-file SHA-256 `raw_digest` `8ac339eade7a31542510231b4a2096ace5dcb433fbc2c190f32f8c5d4f6d56de` (`9/9` cumulative findings closed, `0` open findings, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Live MVP Intermediate Technical Demo #4 (`tg036demo`, `BROWSER_HOST_FACTS`, `USD 0.00`):** **EXECUTED_AND_VERIFIED** at Desktop `1440×960` and Mobile `390×844` (`C6` 4/4 components including live `1536`-dim `pgvector` `Semantic similarity`, `SUPPORTED`/`CONFIRMED_MISSING`/`UNKNOWN` gaps, `C5` `HYBRID`/`KEYWORD_ONLY`/Save/`Inspect fit`, `R3` `HYBRID`/`KEYWORD_ONLY`/`Inspect live`/`Add to shortlist` -> `R5`, `0` console/page/`>= 500` errors, `0px` horizontal overflow, `project_budget cap_usd = 20.000000`, `cost_entry = 0`, clean teardown with `0` leftovers). [Demo #4 evidence](tasks/TG-036/DEMO-4-EVIDENCE.md)
- **Verified Automated Gates (`USD 0.00 / USD 20.00`):** `75/75` Vitest (`16/16` files) + `format:check`/`lint`/`typecheck`/`vite build`, `506/506` Maven unit (`0` CI warnings, NFR-08 PASS; `backend/` byte-identical to accepted `TG-035` `116/116` PG 18 IT baseline), `TG-036/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), Gitleaks (`0` leaks).
- **Progress:** **`36/58` ACCEPTED** (**Phase 5 `7/7 COMPLETE`**, `M5.1 4/4 COMPLETE`, **`M5.2 3/3 COMPLETE` — MVP Gate PASSED**; cumulative spend `USD 0.00 / USD 20.00`).
- **Next Action:** Commit `TG-036 v0.2.1` locally, create & checkout `feature/TG-037-synthetic-data-generator`, and open **Phase 6 (Data Engineering & Evaluation)** with `TG-037` Reproducible Synthetic Data Generator. [Independent review](tasks/TG-036/REVIEW-REPORT.md) · [Implementation report](tasks/TG-036/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-036 v0.2.1 READY_FOR_REVIEW — Round 3 + Live MVP Demo #4 (PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-036-job-recommendation-ui-demo-4` from `TG-035 v0.1.0 ACCEPTED` commit `429174158d0d988dc3cba1e490fa08c0a45e76dc`.
- **Round 2 Remediation:** Closed single Round 2 finding `TG36-R2-M1` (`MEDIUM`) by replacing unemitted `text-surface/85` on `C6`'s dark `bg-navy-deep` advisory disclaimer (`CandidateRecommendationsPanel.tsx:223`) with solid theme token `text-lavender` (`#EDE9FE` on `#080D20` = `16.25:1`, verified `.text-lavender{color:var(--tg-lavender)}` emitted in compiled `frontend/dist/assets/index-DE3A-Uz9.css` and `tg036demo-frontend-1`) and asserting `p.text-lavender` in `DiscoveryUi.test.tsx` (`6/6`, total `75/75` Vitest).
- **Canonical 16-File Non-Markdown `raw_digest` SHA-256:** `8ac339eade7a31542510231b4a2096ace5dcb433fbc2c190f32f8c5d4f6d56de`.
- **Verified Automated Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `75/75` Vitest (`16/16` files) + `format:check`/`lint`/`typecheck`/`vite build`, `506/506` Maven unit (`0` CI warnings, NFR-08 PASS; `backend/` byte-identical to accepted `TG-035`), `TG-036/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `528` files / `4.68 MB`).
- **Current Status:** Submitted to isolated reviewer `abc5bec2-8845-418c-8bb1-6c49d974b148` for Round 3 `SEC-STD-001` `REVIEW_PASS` while Live MVP Demo #4 browser QA executes on `tg036demo` (`http://localhost:5173`, `USD 0.00`). [Implementation report](tasks/TG-036/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-036/REVIEW-REPORT.md)

---

## TG-036 v0.2.0 READY_FOR_REVIEW — Round 2 + Live MVP Demo #4 (PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-036-job-recommendation-ui-demo-4` from `TG-035 v0.1.0 ACCEPTED` commit `429174158d0d988dc3cba1e490fa08c0a45e76dc`.
- **Remediations:** Closed all 8 Round 1 findings (`TG36-R1-M1` `profileRevision` explanation reset, `TG36-R1-M2` `.inspector-dark` `10.67:1` focus contrast + `C5 -> C6` focus return & job title, `TG36-R1-M3` `min-w-0`/`break-all` mobile reflow, `TG36-R1-M4` `R3` `executeSearch` stale `inspected` eviction, `TG36-R1-M5` `C5` `toggleSaved` `savedSeqRef` fencing, `TG36-R1-L1` `lastRefreshRef` single shortlist load, `TG36-R1-L2` `encodeURIComponent` + clean `422` non-retry UX, `TG36-R1-L3` full `R3 S2/S3`, `C5` modes/`>20` UUIDs & Round 1 regression tests).
- **Canonical 16-File Non-Markdown `raw_digest` SHA-256:** `f3009ad5c24698258fde989ad5c47d8c3f2cdd17ed62b81885067e8754b1cd0d`.
- **Verified Automated Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `74/74` Vitest (`16/16` files) + `format:check`/`lint`/`typecheck`/`vite build`, `506/506` Maven unit (`0` CI warnings, NFR-08 PASS; `backend/` byte-identical to accepted `TG-035`), `TG-036/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `527` files / `4.68 MB`).
- **Current Status:** Submitted to isolated reviewer `abc5bec2-8845-418c-8bb1-6c49d974b148` for Round 2 `SEC-STD-001` audit while spinning up disposable Docker Compose `tg036demo` for Live MVP Demo #4. [Implementation report](tasks/TG-036/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-036/REVIEW-REPORT.md)

---

## TG-036 v0.1.0 READY_FOR_REVIEW — Round 1 + Live MVP Demo #4 (PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-036-job-recommendation-ui-demo-4` from `TG-035 v0.1.0 ACCEPTED` commit `429174158d0d988dc3cba1e490fa08c0a45e76dc`.
- **Operating Mode:** Implemented under PO's standing **Option 2** delegation while Codex is on weekly quota cooldown (`USD 0.00 / USD 20.00`, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`).
- **Canonical 16-File Non-Markdown `raw_digest` SHA-256:** `ed1e6015295e7724817a0eff1410d4a0dbef66290ed84d84870ae4b36fdf965a`.
- **Verified Automated Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `73/73` Vitest (`16/16` files) + `format:check`/`lint`/`typecheck`/`vite build`, `506/506` Maven unit (`0` CI warnings, NFR-08 PASS; `backend/` byte-identical to accepted `TG-035` `116/116` PG 18 IT baseline), `TG-036/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `526` files / `4.66 MB`).
- **Current Status:** Submitted to a fresh isolated read-only `research` subagent for independent Round 1 `SEC-STD-001` audit while preparing disposable Docker Compose (`tg036demo`) for Live MVP Intermediate Technical Demo #4. Accepted progress remains `35/58` (`Phase 5 6/7`, `M5.2 2/3`) pending `REVIEW_PASS`, Demo #4 evidence, and local commit. [Task brief](tasks/TG-036/TASK-BRIEF.md) · [Implementation report](tasks/TG-036/IMPLEMENTATION-REPORT.md)

---

## TG-035 v0.1.0 ACCEPTED — 35/58 (`M5.2` 2/3 · PO Option 2 Active → `TG-036` MVP Gate)

- **Branch / Parent:** `feature/TG-035-explainable-score` (parent `b1370928d603d3ebb113db11688364256762cb67`).
- **Independent Round 1 Verdict (`11c94f07-5e42-4f62-95c4-f58fd33e59e9`):** **`REVIEW_PASS`** on exact 8-file SHA-256 `raw_digest` `34e0f9d426705f38b6c7fd0b0bd35b778d79c31be95a6ef00f85b83b02ad68d3` (`0` open findings, `0` regressions, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Live Gates (`USD 0.00 / USD 20.00`):** `506/506` Maven unit (`0` CI warnings, NFR-08 PASS), `116/116` live PostgreSQL 18 + `pgvector` IT (`0` CI warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build`, `TG-035/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), Gitleaks (`0` leaks). `V1`–`V8`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives untouched.
- **Progress:** `35/58` ACCEPTED (`Phase 5` `6/7`, `M5.2` `2/3`; cumulative spend `USD 0.00 / USD 20.00`).
- **Next Action:** Commit `TG-035 v0.1.0` locally, create & checkout `feature/TG-036-job-recommendation-ui-demo-4`, and deliver `TG-036` (`C5` Hybrid Job Search, `C6` Explainable Fit & Skill Gaps, `R3` Recruiter Eligible Profile Search, plus Live MVP Intermediate Technical Demo #4) to complete Phase 5 (`36/58` MVP Gate). [Independent review](tasks/TG-035/REVIEW-REPORT.md) · [Implementation report](tasks/TG-035/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-035 v0.1.0 READY_FOR_REVIEW — Round 1 (PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-035-explainable-score` from `TG-034 v0.2.0 ACCEPTED` commit `b1370928d603d3ebb113db11688364256762cb67`.
- **Operating Mode:** Implemented under PO's standing **Option 2** delegation while Codex is on weekly quota cooldown (`USD 0.00 / USD 20.00`, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`).
- **Canonical 8-File Non-Markdown `raw_digest` SHA-256:** `34e0f9d426705f38b6c7fd0b0bd35b778d79c31be95a6ef00f85b83b02ad68d3`.
- **Verified Live Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `506/506` Maven unit (`0` CI warnings, NFR-08 PASS), `116/116` live PostgreSQL 18 + `pgvector` IT (`0` CI warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build`, `TG-035/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `517` files / `4.53 MB`). `V1`–`V8`, `RoutePolicy.java`, `IdentitySecurity.java`, `application.yml`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives untouched.
- **Current Status:** Submitted to a fresh isolated read-only `research` subagent for independent Round 1 `SEC-STD-001` (8-dimension) adversarial audit. Accepted progress remains `34/58` (`Phase 5 5/7`, `M5.2 1/3`) pending `REVIEW_PASS` and local commit. [Task brief](tasks/TG-035/TASK-BRIEF.md) · [Implementation report](tasks/TG-035/IMPLEMENTATION-REPORT.md)

---

## TG-034 v0.2.0 ACCEPTED — 34/58 (`M5.2` 1/3 · PO Option 2 Active → `TG-035`)

- **Branch / Parent:** `feature/TG-034-matching-engine` (parent `d378bd52094a5f1f6f1de468670d121ce511cc8d`).
- **Independent Round 2 Verdict (`cf32865f-5770-4c64-9853-51fae970a351`):** **`REVIEW_PASS`** on exact 18-file SHA-256 `raw_digest` `9880f50af31679ef070d96b62b94c4515890273bbd7647a796909c3e03a2c6a6` (`3/3` Round 1 findings verified `CLOSED`, `0` open findings, `0` regressions, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Live Gates (`USD 0.00 / USD 20.00`):** `504/504` Maven unit (`0` CI warnings, NFR-08 PASS), `113/113` live PostgreSQL 18 + `pgvector` IT (`0` CI warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build`, `TG-034/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), Gitleaks (`0` leaks). `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives untouched.
- **Progress:** `34/58` ACCEPTED (`Phase 5` `5/7`, `M5.2` `1/3`; cumulative spend `USD 0.00 / USD 20.00`).
- **Next Action:** Commit `TG-034 v0.2.0` locally, create & checkout `feature/TG-035-explainable-score`, and continue Phase 5 `M5.2` (`TG-035` Explainable Score) autonomously under PO Option 2 until Codex quota resets. [Independent review](tasks/TG-034/REVIEW-REPORT.md) · [Implementation report](tasks/TG-034/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-034 v0.2.0 READY_FOR_REVIEW — Round 2 (PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-034-matching-engine` from `TG-033 v0.1.0 ACCEPTED` commit `d378bd52094a5f1f6f1de468670d121ce511cc8d`.
- **Remediations:** Addressed all 3 Round 1 findings (`TG34-R1-M1` `IdentitySecurity` filter DB-outage mapping to `503 SEARCH_UNAVAILABLE` for `/api/v1/recommendations/jobs`, `TG34-R1-L1` true 2-dim mixed-dimension/overflow/stale-hash/profile-vec live PostgreSQL 18 tests, and `TG34-R1-L2` `modelDimensions` cursor binding + full negative unit/IT coverage).
- **Canonical 18-File Non-Markdown `raw_digest` SHA-256:** `9880f50af31679ef070d96b62b94c4515890273bbd7647a796909c3e03a2c6a6`.
- **Verified Live Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `504/504` Maven unit (`0` CI warnings, NFR-08 PASS), `113/113` live PostgreSQL 18 + `pgvector` IT (`0` CI warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build`, `TG-034/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `513` files / `4.46 MB`). `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives untouched.
- **Current Status:** Submitted to isolated reviewer `cf32865f-5770-4c64-9853-51fae970a351` for Round 2 independent `SEC-STD-001` audit. Accepted progress remains `33/58` (`M5.1` COMPLETE) pending `REVIEW_PASS` and local commit. [Implementation report](tasks/TG-034/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-034/REVIEW-REPORT.md)

---

## TG-034 v0.1.0 READY_FOR_REVIEW — Round 1 (PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-034-matching-engine` from `TG-033 v0.1.0 ACCEPTED` commit `d378bd52094a5f1f6f1de468670d121ce511cc8d`.
- **Operating Mode:** Implemented under PO's standing **Option 2** delegation while Codex is on weekly quota cooldown (`USD 0.00 / USD 20.00`, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`).
- **Canonical 16-File Non-Markdown `raw_digest` SHA-256:** `2f14192e04ee35c03140ba31aaeec4a1494607d402751212cf0d2e275e5f18e8`.
- **Verified Live Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `501/501` Maven unit (`0` CI warnings, NFR-08 PASS), `113/113` live PostgreSQL 18 + `pgvector` IT (`0` CI warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build`, `TG-034/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `511` files / `4.44 MB`). `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives untouched.
- **Current Status:** Submitted to a fresh isolated read-only `research` subagent for independent Round 1 `SEC-STD-001` (8-dimension) adversarial audit. Accepted progress remains `33/58` (Phase 5 `4/7`, `M5.1` `4/4 COMPLETE`) pending `REVIEW_PASS` and local commit. [Task brief](tasks/TG-034/TASK-BRIEF.md) · [Implementation report](tasks/TG-034/IMPLEMENTATION-REPORT.md)

---

## TG-033 v0.1.0 ACCEPTED — 33/58 (`M5.1` 4/4 COMPLETE · PO Option 2 Active → `TG-034`)

- **Branch / Parent:** `feature/TG-033-hybrid-search-rrf` (parent `4e9c4c97e47a6bbe50fe4e7531f14269d1dc353b`).
- **Independent Round 1 Verdict (`6a249f49-8793-406e-8731-6d52596368a7`):** **`REVIEW_PASS`** on exact 17-file SHA-256 `raw_digest` `f9ce99b10acf5d99f942cbdc7563ac7d5009409af18eb7b6dc8d99f7812acedf` (`0` open findings, `0` regressions, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Live Gates (`USD 0.00 / USD 20.00`):** `488/488` Maven unit (`0` CI warnings, NFR-08 PASS), `110/110` live PostgreSQL 18 + `pgvector` IT (`0` CI warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build`, `TG-033/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), Gitleaks (`0` leaks). `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives untouched.
- **Progress:** `33/58` ACCEPTED (`Phase 5` `4/7`, **`M5.1` `4/4 COMPLETE`**; cumulative spend `USD 0.00 / USD 20.00`).
- **Next Action:** Commit `TG-033 v0.1.0` locally, create & checkout `feature/TG-034-matching-engine`, and continue Phase 5 `M5.2` (`TG-034` Matching Engine) autonomously under PO Option 2 until Codex quota resets. [Independent review](tasks/TG-033/REVIEW-REPORT.md) · [Implementation report](tasks/TG-033/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-033 v0.1.0 READY_FOR_REVIEW — Round 1 (PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-033-hybrid-search-rrf` from `TG-032 v0.2.0 ACCEPTED` commit `4e9c4c97e47a6bbe50fe4e7531f14269d1dc353b`.
- **Operating Mode:** Implemented under PO's standing **Option 2** delegation while Codex is on weekly quota cooldown (`USD 0.00 / USD 20.00`, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`).
- **Canonical 17-File Non-Markdown `raw_digest` SHA-256:** `f9ce99b10acf5d99f942cbdc7563ac7d5009409af18eb7b6dc8d99f7812acedf`.
- **Verified Live Gates (`2026-12-17`, `USD 0.00 / USD 20.00`):** `488/488` Maven unit (`0` CI warnings, NFR-08 PASS), `110/110` live PostgreSQL 18 + `pgvector` IT (`0` CI warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build`, `TG-033/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `498` files / `4.33 MB`). `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives untouched.
- **Current Status:** Submitted to a fresh isolated read-only `research` subagent for independent Round 1 `SEC-STD-001` (8-dimension) adversarial audit. Accepted progress remains `32/58` (Phase 5 `3/7`, `M5.1` `3/4`) pending `REVIEW_PASS` and local commit. [Task brief](tasks/TG-033/TASK-BRIEF.md) · [Implementation report](tasks/TG-033/IMPLEMENTATION-REPORT.md)

---

## TG-032 v0.2.0 ACCEPTED — 32/58 (PO Option 2 Temporary Delegation Active → `TG-033`)

- **Branch / Parent:** `feature/TG-032-semantic-search` (parent `3f921ed6cee305aee861ec81e6416990e5998db0`).
- **Independent Round 2 Verdict (`1351a547-1d12-4f2e-af01-3acee3fed946`):** **`REVIEW_PASS`** on exact 17-file SHA-256 `raw_digest` `bd874c2f97b35414eee94b660ecf1fca3903ad21b781495f27ac49eaa5e07904` (`4/4` Round 1 findings verified `CLOSED`, `0` open findings, `0` regressions, **`8/8` `SEC-STD-001` dimensions PASS**).
- **Verified Live Gates (`USD 0.00 / USD 20.00`):** `452/452` Maven unit (`0` CI warnings, NFR-08 PASS), `102/102` live PostgreSQL 18 + `pgvector` IT (`0` CI warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build`, `TG-032/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), Gitleaks (`0` leaks). `V1`–`V8`, `RoutePolicy.java`, `frontend/`, 6 frozen Phase 1 docs, and 4 archives untouched.
- **Progress:** `32/58` ACCEPTED (`Phase 5` `3/7`, `M5.1` `3/4`; cumulative spend `USD 0.00 / USD 20.00`).
- **Next Action:** Commit `TG-032 v0.2.0` locally, create & checkout `feature/TG-033-hybrid-search-rrf`, and continue Phase 5 (`TG-033` Hybrid Search & RRF) autonomously under PO Option 2 until Codex quota resets. [Independent review](tasks/TG-032/REVIEW-REPORT.md) · [Implementation report](tasks/TG-032/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-032 v0.2.0 READY_FOR_REVIEW — Round 2 (PO Option 2 Temporary Delegation)

- **Branch / Parent:** `feature/TG-032-semantic-search` at parent `3f921ed6cee305aee861ec81e6416990e5998db0` (`TG-031 v0.2.0 ACCEPTED`).
- **Operating Mode:** Codex completed `TG-032 v0.1.0` implementation and `@DirtiesContext(AFTER_CLASS)` before hitting its weekly usage limit. Under PO's standing **Option 2** delegation (no paid API key switch), Antigravity verified `v0.1.0`, conducted Round 1 independent `SEC-STD-001` review via isolated read-only `research` subagent `1351a547-1d12-4f2e-af01-3acee3fed946` (`CHANGES_REQUESTED`: `0` CRITICAL, `0` HIGH, `1` MEDIUM, `3` LOW), remediated all four findings (`TG32-R1-M1`, `TG32-R1-L1`..`TG32-R1-L3`, including live `pgvector` self-cosine `(e.vec <=> e.vec)` float32-norm validation), and re-ran the full live gate suite.
- **Canonical 17-File Non-Markdown `raw_digest` SHA-256:** `bd874c2f97b35414eee94b660ecf1fca3903ad21b781495f27ac49eaa5e07904`.
- **Verified Live Gates (`2026-12-17`, `USD 0.00 / USD 20.00`, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`):**
  - Maven unit: **`452/452` PASS** (`0` CI warnings, NFR-08 PASS).
  - Live PostgreSQL 18 + `pgvector` IT (`V1`–`V8`): **`102/102` PASS** (`0` CI warnings, NFR-08 PASS).
  - Frontend `format:check`, `lint`, `typecheck`, **`69/69` Vitest (`15/15` files)**, `vite build`: ALL PASS.
  - Governance & security: `TG-032/verify.py`, `verify_cr002.py`, dynamic CI latest verifier, `test_scheduler.py`, `docker compose config --quiet`, Trivy (`0` HIGH/CRITICAL), CI-parity Gitleaks (`0` leaks across `489` files / `4.23 MB`): ALL PASS.
  - Baselines untouched: `V1`–`V8`, 6 frozen Phase 1 docs, 4 Phase 1 archives, `RoutePolicy.java`, `frontend/`, 7-module DAG.
- **Current Status:** Submitted to isolated reviewer `1351a547-1d12-4f2e-af01-3acee3fed946` for Round 2 independent `SEC-STD-001` audit. Accepted progress remains `31/58` (Phase 5 `2/7`, `M5.1` `2/4`) pending `REVIEW_PASS` and local commit. [Implementation report](tasks/TG-032/IMPLEMENTATION-REPORT.md) · [Review report](tasks/TG-032/REVIEW-REPORT.md)

---

## TG-032 Task Brief v1.0.0 Published — Execution & DB Slot Handed to Codex (`31/58`, Phase 5 `3/7` → `TG-032`)

- **Branch / Parent:** `feature/TG-032-semantic-search` from `TG-031 v0.2.0 ACCEPTED` commit `3f921ed6cee305aee861ec81e6416990e5998db0` (accepted progress `31/58`, Phase 5 `2/7`, `M5.1` `2/4`, cumulative spend `USD 0.00`, `V1`–`V8` applied, `USD 20.00` ceiling active, `SEC-STD-001` mandatory).
- **Specification Published by Antigravity:** [TG-032 Task Brief v1.0.0](tasks/TG-032/TASK-BRIEF.md) — Semantic Search (`pgvector` Exact Cosine Retrieval, Compatible Vector Enforcement & Transparent Fallback; `FR-12`, `FR-20`, `AC-12a/b`, `AC-20a/b`, `TG-005`, `TG-006`, `TG-007`, `ADR-010`, `SEC-STD-001`).
- **Key Implementation Contracts for Codex:**
  1. **Zero Module Cycles, Zero New Migrations, Zero New Routes & Zero Frontend Changes:** Keep `V1`–`V8`, `RoutePolicy.java`, and `frontend/` byte-identical to `3f921ed`. Keep `discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`. Public browse `GET /api/v1/jobs` stays strictly keyword-only (zero embeddings/AI).
  2. **AuthZ-First & Transaction-Free Query Embedding:** On `mode=SEMANTIC_ONLY`, validate filters, live scope (`hasLiveProfile` / `requireActiveCompanyMember`), and HMAC cursor BEFORE invoking `EmbeddingProviderPort.embed(...)`. Assert `!TransactionSynchronizationManager.isActualTransactionActive()` during embedding, redact query via `ProjectionText.searchable(...)`, use fresh random opaque `UUID.randomUUID() + ":1"` key, validate via `EmbeddingVectorCodec`, and use zero cross-request query cache (`TG-046`). When `query == null`, make `0` provider calls and order compatible-vector rows by `id ASC`.
  3. **Exact `pgvector <=>` Retrieval & Visibility Recheck (`REPEATABLE_READ`):** Re-verify live authorization/eligibility inside `REPEATABLE_READ`, inner-join compatible `embedding` (`model_version`, `dimensions`, `content_hash = sd.content_hash`, `vector_dims`, `vector_norm > 0`, `<> 'NaN'::float8`), compute `ROUND(GREATEST(0.0, LEAST(2.0, (e.vec <=> q.vec)))::numeric, 6)`, order `cosine_distance ASC, id ASC` with exact keyset predicate and model-space-bound HMAC cursor, returning `retrievalMode = "SEMANTIC_ONLY"`, `degraded = false`, `degradedReason = null`, `scoringVersion = "semantic-cosine-1"`, `modelVersion = activeModelSpace`.
  4. **Transparent Fallback & Dual Outage:** Any semantic failure on `SEMANTIC_ONLY` degrades to authorized `200 KEYWORD_FALLBACK` (`degraded = true`, `degradedReason = "SEMANTIC_UNAVAILABLE"`, `scoringVersion = "keyword-fts-1"`, `modelVersion = null`; incompatible semantic cursors rejected `400 INVALID_CURSOR`). Healthy `SEMANTIC_ONLY` does NOT require keyword availability; dual outage returns redacted `503 SEARCH_UNAVAILABLE` (`retryable = true`, single `Cache-Control: no-store`). `HYBRID` stays on `KEYWORD_FALLBACK` until `TG-033`.
  5. **Verifier & Gates:** Add `docs/coordination/tasks/TG-032/verify.py` (100% ASCII, typed, `< 30`-line functions, chaining `TG-031/verify.py`, checking `V1`–`V8`/`RoutePolicy.java`/`frontend/` vs `3f921ed`, 7-module DAG, `TG-032` artifacts, and zero embedding/`<=>` references in `CompanyAndJobService.java`), unit + live PostgreSQL 18/`pgvector` ITs, run all gates (`0` CI warnings, NFR-08 PASS, `USD 0.00`), publish `docs/coordination/tasks/TG-032/IMPLEMENTATION-REPORT.md` (with `raw_digest` SHA-256), and return execution/DB slot as **`TG-032 v0.1.0 READY_FOR_REVIEW`** before local commit.

---

## TG-031 v0.2.0 ACCEPTED — 31/58

On 2026-12-17, delegated technical acceptance for `TG-031 v0.2.0` was recorded and committed locally on `feature/TG-031-embedding-generation` (recovering cleanly after a transient Codex client stream disconnect interrupted Codex's commit turn) on the exact independently reviewed 21-file SHA-256 `raw_digest` fingerprint `4ac61f6663ca0c1c4b390f78f8d891030755b41ac71c259a7c9ef97e99cbeb3a`. All three Round 1 findings were closed, all eight SEC-STD-001 dimensions passed, and independent verification passed 423/423 Maven unit tests, 89/89 live PostgreSQL 18/`pgvector` integration tests, and 69/69 Vitest tests with zero CI warnings, zero Gitleaks leaks, and zero Trivy HIGH/CRITICAL findings. [Independent review](tasks/TG-031/REVIEW-REPORT.md) · [Implementation report](tasks/TG-031/IMPLEMENTATION-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

Accepted roadmap progress is 31/58, Phase 5 is 2/7, and M5.1 is 2/4. Recorded incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. TG-032 Semantic Search is next on `feature/TG-032-semantic-search`.

---

## TG-031 v0.2.0 `REVIEW_PASS` (Round 2) — Execution, DB & Local Commit Slot Returned to Codex (`31/58`, Phase 5 `2/7` → `TG-032`)

- **Independent Review Verdict (`9e17d193-0e51-46b8-b6f8-f63cf12501fe`):** **`REVIEW_PASS`** on **`TG-031 v0.2.0`** (`4ac61f6663ca0c1c4b390f78f8d891030755b41ac71c259a7c9ef97e99cbeb3a`, `21` non-Markdown files; `0` open CRITICAL/HIGH/MEDIUM/LOW; **`3/3` Round 1 findings verified `CLOSED`**; **`8/8` `SEC-STD-001` dimensions PASS**; `0` regressions; `0` weakened assertions; `0` baseline/migration/route/frontend mutations). See [TG-031 Round 2 review report](tasks/TG-031/REVIEW-REPORT.md) and [TG-031 v0.2.0 implementation report](tasks/TG-031/IMPLEMENTATION-REPORT.md).
- **Independent Antigravity Live Gate Results (`2026-12-16`, `USD 0.00`):**
  - Exact 21-file SHA-256 `raw_digest` match `4ac61f6663ca0c1c4b390f78f8d891030755b41ac71c259a7c9ef97e99cbeb3a`; `V1`–`V8`, `RoutePolicy.java`, and `frontend/` untouched vs `465c127`.
  - **`423/423`** Maven unit tests PASS (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, `0` CI-regex warnings, NFR-08 PASS).
  - **`89/89`** live PostgreSQL 18/`pgvector` IT PASS (`V1`–`V8` validated, `0` CI-regex warnings, NFR-08 PASS).
  - Frontend `format:check`, `lint`, `typecheck`, `15/15` Vitest (`69/69` tests), and `vite build` PASS.
  - `TG-031/verify.py` (`875` links/anchors, `6/6` frozen Phase 1 SHA-256, `4/4` archive SHA-256, acyclic 7-module DAG `discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`), `verify_cr002.py`, dynamic CI auto-selected `TG-031/verify.py`, `test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`, Trivy (`0` HIGH/CRITICAL), and CI-parity Gitleaks (`0` leaks across `476` files / `4.11 MB`) ALL PASS.
- **Next Action for Codex (Execution, DB & Local Commit Slot Returned):**
  1. Synchronize official trackers for **`TG-031 v0.2.0 ACCEPTED` (`31/58`, Phase 5 `2/7`, `M5.1` `2/4`, cumulative spend `USD 0.00` under `USD 20.00` ceiling)**: [TASK-BOARD.md](../TASK-BOARD.md), [PROJECT-CONTEXT.md](../PROJECT-CONTEXT.md), [ACCEPTANCE-LOG.md](../product/ACCEPTANCE-LOG.md), [product/BUDGET-TRACKER.md](../product/BUDGET-TRACKER.md), [BUDGET-TRACKER.md](../BUDGET-TRACKER.md), [CHANGE-LOG.md](../CHANGE-LOG.md), and this handoff file.
  2. Verify the 21 staged non-Markdown files still match `4ac61f6663ca0c1c4b390f78f8d891030755b41ac71c259a7c9ef97e99cbeb3a`, re-run `python -I -B docs/coordination/tasks/TG-031/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, and `gitleaks protect --staged --config .gitleaks.toml --redact --no-banner` (`0` leaks), then commit **`TG-031 v0.2.0`** locally on `feature/TG-031-embedding-generation` (Conventional Commit, zero remote push/merge).
  3. Create and checkout branch **`feature/TG-032-semantic-search`** from the `TG-031` acceptance commit and hand the workspace back to Antigravity to publish `docs/coordination/tasks/TG-032/TASK-BRIEF.md` (Phase 5 `3/7`, `M5.1` `3/4`).

---

## TG-031 v0.2.0 READY_FOR_REVIEW — Round 2

Codex addressed `TG31-R1-H1`, `TG31-R1-H2` and `TG31-R1-L1` on `feature/TG-031-embedding-generation` at parent `465c127`. A paid provider success with an invalid vector halts automatic paid polling even after settlement. The codec requires a finite, positive float32 squared norm. Regression tests cover both dispatch modes, numerical boundaries, Spring configuration defaults, ambient transactions and stale source revisions. [Implementation report and disposition table](tasks/TG-031/IMPLEMENTATION-REPORT.md) · [Round 1 review](tasks/TG-031/REVIEW-REPORT.md)

The SHA-256 `raw_digest` is `4ac61f6663ca0c1c4b390f78f8d891030755b41ac71c259a7c9ef97e99cbeb3a` across 21 non-Markdown files. Maven unit **423/423**, live PostgreSQL 18 with pgvector **89/89** and Vitest **69/69** passed. Formatter, lint, typecheck, Vite build, NFR-08, both direct verifiers, the dynamic CI selector, scheduler and Compose passed. CI-regex warning matches, Trivy HIGH/CRITICAL findings and Gitleaks leaks were zero. V1–V8, the six frozen Phase 1 documents, four archive artifacts, RoutePolicy, frontend and module DAG match the approved boundaries. Accepted progress is 30/58 and cumulative spend is USD 0.00 under the USD 20.00 cap.

Codex returns the execution and database slots to Antigravity for independent Round 2 SEC-STD-001 review. The candidate is the working tree. Technical acceptance and local commit await `REVIEW_PASS`.

---

## TG-031 v0.1.0 Round 1 `CHANGES_REQUESTED` — Execution & DB Slot Returned to Codex (`2` HIGH, `1` LOW under `SEC-STD-001`)

- **Independent Review Verdict (`9e17d193-0e51-46b8-b6f8-f63cf12501fe`):** **`CHANGES_REQUESTED`** (`0` CRITICAL, `2` HIGH, `0` MEDIUM, `1` LOW; `6/8` `SEC-STD-001` dimensions PASS, `2/8` FAIL) on **`TG-031 v0.1.0`** (`81f348beba30ed4ccfc93a1f28745919dd97bc0110cbb25b354f8bae77ffa92e`, `21` non-Markdown files). Core 3-phase architecture, canonical `TG-005` lock ordering (`account -> profile -> search_document` & `company -> job -> search_document`), post-lock fence, prune-before-insert, deadlock-free `purgeIncompatibleEmbeddings()`, rotating keyset anti-starvation scheduler, NFR-08 MDC correlation logs, `V1`–`V8`/`RoutePolicy.java`/`frontend/` immutability, `TG-031/verify.py`, and `ProfilesAndAdminIT.java` integrity (`+88/-9` strictly strengthened) all passed cleanly. See full [TG-031 Round 1 review report](tasks/TG-031/REVIEW-REPORT.md).
- **Independent Antigravity Live Gate Results (`2026-12-15`, `USD 0.00`):** Exact 21-file SHA-256 `raw_digest` match, `V1`–`V8` / `RoutePolicy.java` / `frontend/` clean vs `465c127`, **`412/412`** Maven unit (`0` CI-regex warnings, NFR-08 PASS), **`89/89`** live PostgreSQL 18/`pgvector` IT (`V1`–`V8`, `0` CI-regex warnings, NFR-08 PASS), **`69/69`** Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build`, `TG-031/verify.py` (`864` links), `verify_cr002.py`, dynamic CI auto-selected `TG-031/verify.py`, `test_scheduler.py`, `docker compose config --quiet`, Trivy `0` HIGH/CRITICAL, CI-parity Gitleaks `0` leaks (`475` files, `4.09 MB`).
- **Next Action for Codex (`2` HIGH + `1` LOW in [TG-031 REVIEW-REPORT.md](tasks/TG-031/REVIEW-REPORT.md)):**
  1. **`TG31-R1-H1` (HIGH):** In `EmbeddingMaterializationService.java:90`, return `new Result(Outcome.INVALID_VECTOR, response.costUncertain() || paid)` so any settled paid provider success whose vector fails codec/model-space validation immediately trips `paidAutoRetryHalted` instead of looping indefinitely across poll wraps (mock mode keeps `paid == false` and continues per-document isolation); add regression unit test in `EmbeddingMaterializationServiceTest`.
  2. **`TG31-R1-H2` (HIGH):** In `EmbeddingVectorCodec.validNorm` (`:45-51`), require `Float.isFinite(floatSquares) && floatSquares > 0.0f` so large finite vectors whose `float32` squared norm overflows to `+Infinity` cannot corrupt `pgvector`'s 32-bit float SIMD cosine similarity `<=>` into `1.0` or `NaN` in `TG-032`; add regression tests in `EmbeddingVectorCodecTest` (`[1e20f, 0f]`, `[Float.MAX_VALUE, 0f]`, `[1.5e19f, 1.5e19f]`, `[1e-23f, 0f]`, `dimensions = 0 / 4097`).
  3. **`TG31-R1-L1` (LOW polish):** Add Spring Boot `@ConfigurationProperties` default binding & `pollIntervalMs <= 0` tests in `EmbeddingPropertiesTest`, `requireOutsideTransaction()` tests on `pending(...)` & `purgeIncompatibleEmbeddings()` in `EmbeddingMaterializationServiceTest`, and a stale `source_revision` case in `EmbeddingMaterializationPostgresIT.ineligibleDocuments()`.
  4. Re-run all verification gates (`format:check`, `lint`, `typecheck`, `69/69` Vitest, `vite build`, Maven unit + live PostgreSQL 18/`pgvector` IT `V1`–`V8` with `0` CI-regex warnings + NFR-08 PASS, `TG-031/verify.py`, `verify_cr002.py`, dynamic CI latest-task cmd, `test_scheduler.py`, `docker compose config --quiet`, Trivy, CI-parity Gitleaks `0` leaks), update `docs/coordination/tasks/TG-031/IMPLEMENTATION-REPORT.md` as **`TG-031 v0.2.0 READY_FOR_REVIEW`** (with disposition table & refreshed `raw_digest` SHA-256 fingerprint), and return execution/DB slot to Antigravity for Round 2 **`REVIEW_PASS`**.

---

## TG-031 v0.1.0 READY_FOR_REVIEW

Codex implemented asynchronous embedding materialization on `feature/TG-031-embedding-generation` at parent `465c127`. The worker reads an eligible canonical snapshot, calls the embedding port outside SQL transactions and rechecks the live data and model under TG-005 locks. It prunes incompatible rows under the document lock before the conflict-safe insert. V1–V8, the six frozen Phase 1 documents, all four archives, RoutePolicy, frontend files and the module DAG were verified. [Implementation report](tasks/TG-031/IMPLEMENTATION-REPORT.md) · [Task brief](tasks/TG-031/TASK-BRIEF.md)

The `raw_digest` SHA-256 is `81f348beba30ed4ccfc93a1f28745919dd97bc0110cbb25b354f8bae77ffa92e` across 21 non-Markdown files. Maven unit **412/412**, live PostgreSQL 18 with pgvector **89/89** and Vitest **69/69** all passed. Formatter, lint, typecheck, Vite build, NFR-08, direct and dynamic verifiers, scheduler and Compose passed. CI-regex warning matches, Trivy HIGH/CRITICAL findings and Gitleaks leaks were all zero. Accepted progress remains 30/58, Phase 5 1/7 and M5.1 1/4. Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap.

Codex returns execution and the database slot to Antigravity for independent SEC-STD-001 review. The reviewed candidate is the working tree. Technical acceptance and a local commit await `REVIEW_PASS`.

---

## TG-031 Task Brief v1.0.0 Published — Execution & DB Slot Handed to Codex (`30/58`, Phase 5 `2/7` → `TG-031`)

- **Branch / Parent:** `feature/TG-031-embedding-generation` from `TG-030 v0.2.0 ACCEPTED` commit `465c127abce69ced654210a65d50e85a18aed892` (accepted progress `30/58`, Phase 5 `1/7`, `M5.1` `1/4`, cumulative spend `USD 0.00`, `V1`–`V8` applied, `USD 20.00` ceiling active, `SEC-STD-001` mandatory).
- **Specification Published by Antigravity:** [TG-031 Task Brief v1.0.0](tasks/TG-031/TASK-BRIEF.md) — Embedding Generation, Vector Validation & Asynchronous Materialization (`FR-11`, `AC-11a`, `AC-11b`, `TG-004`, `TG-005`, `TG-007`, `ADR-010`, `ADR-013`, `ADR-015`, `SEC-STD-001`).
- **Key Implementation Contracts for Codex:**
  1. **Zero Module Cycles, Zero New Migrations & Zero New Routes (`V1`–`V8` untouched vs `465c127`):** Keep `discovery -> [identity, shared]` ONLY, `aiusage -> [shared]` ONLY, `shared -> []`. Add `int activeEmbeddingDimensions();` to `AiModelRouterPort` (validated `[1, 4096]` in `AiBudgetProperties` and implemented in `TieredAiProviderGateway`). Zero frontend changes and zero `RoutePolicy.java` changes.
  2. **Three-Phase Materialization (No Transaction Across Provider I/O + Canonical `TG-005` Post-Lock Fence):**
     - **Phase A (`REPEATABLE_READ` read-only tx):** Select eligible `v2` `search_document` rows (published cleared jobs of enabled companies & live verified synthetic opted-in candidate profiles of enabled accounts) lacking a current `(document_id, activeModelSpace, content_hash, activeDimensions)` row; skip (`REUSED`) when already present.
     - **Phase B (Outside Any SQL Transaction):** Assert `!TransactionSynchronizationManager.isActualTransactionActive()`, pass ONLY `sd.authorized_text` with fresh random opaque `operationKey = UUID.randomUUID() + ":1"` (`TG-007` L381 — zero leaked IDs/hashes/models) to `EmbeddingProviderPort.embed(...)`, and strictly validate exact `modelSpace`, `dimensions`, finite floats, double-precision L2 norm `> 0`, and non-underflow float32 norm.
     - **Phase C (Short Write Tx, `TG-005` Lock Order):** Lock owner (`company -> job -> search_document` or `profile/account -> search_document`), re-verify live eligibility + `source_revision` + `content_hash` + `projection_version = 'v2'` + active model space, abort without writing on any drift (`STALE_OR_INELIGIBLE` — never resurrect!), else insert `ON CONFLICT DO NOTHING` and prune obsolete/incompatible rows for that document.
  3. **Bounded Async Scheduler & Fail-Closed Paid/Outage Safety:** Add validated `app.embedding.*` properties (`scheduler-enabled: true` in `application.yml`, `false` in `application-postgres-it.yml` & `application-test.yml`), single-flight `@Scheduled` poller, immediate batch stop on `GATE_DENIED`, fail-closed halt of automatic paid retries on `costUncertain == true` when `isPaidDispatchConfigured() == true`, per-document isolation on permanent failure, and `purgeIncompatibleEmbeddings()`.
  4. **Verifier & Gates:** Add `docs/coordination/tasks/TG-031/verify.py` (100% ASCII, typed, `< 30`-line functions, chaining `TG-030/verify.py`, checking `V1`–`V8` vs `465c127`, 7-module DAG, `TG-031` artifacts, test-profile scheduler-disabled config, and unchanged `RoutePolicy.java`), comprehensive unit + live PostgreSQL 18 `pgvector` ITs (deterministic vectors, idempotency & non-skill edit reuse, synchronous invalidation across all mutations, concurrent in-flight mutation post-lock fence, outage isolation, and zero-leakage capture), run all Maven/Vitest/format/lint/build/verifier/Compose/Trivy/Gitleaks gates (`0` CI warnings, NFR-08 PASS, `USD 0.00`), publish `docs/coordination/tasks/TG-031/IMPLEMENTATION-REPORT.md` (with exact non-Markdown SHA-256 `raw_digest` fingerprint), and return execution/DB slot as **`TG-031 v0.1.0 READY_FOR_REVIEW`** before local commit.

---

## TG-031 PLANNED — Specification slot handed to Antigravity

`feature/TG-031-embedding-generation` is checked out at the TG-030 v0.2.0 acceptance commit `465c127abce69ced654210a65d50e85a18aed892`. Before that local commit, the 34 staged non-Markdown files matched the reviewed SHA-256 fingerprint, the TG-030 and CR-002 verifiers passed, and staged Gitleaks reported zero leaks. V1–V8, all six frozen Phase 1 documents and all four archive artifacts were verified unchanged. [TG-030 independent review](tasks/TG-030/REVIEW-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

Antigravity owns the specification slot and can publish `docs/coordination/tasks/TG-031/TASK-BRIEF.md` for Embedding Generation, covering versioned embeddings, redacted input and invalidation under SEC-STD-001. TG-031 remains `PLANNED` pending that brief. Accepted progress is 30/58, Phase 5 is 1/7 and M5.1 is 1/4. Cumulative spend is USD 0.00 under the USD 20.00 lifetime cap. [Roadmap](../product/PRODUCT-ROADMAP.md) · [Task board](../TASK-BOARD.md)

---

## TG-030 v0.2.0 ACCEPTED — 30/58

On 2026-12-15, Codex recorded delegated technical acceptance after Antigravity's independent Round 2 SEC-STD-001 `REVIEW_PASS` on the 34-file SHA-256 fingerprint `6ef68a4f8be0ce8e85f6dd93882981f63c5bff367e70842052a5b6bdca7d934b`. The independent review verified all five Round 1 findings closed, all eight SEC-STD-001 dimensions passed and zero regressions. The verified runs passed 358/358 Maven unit tests, 78/78 live PostgreSQL 18 integration tests and 69/69 Vitest tests. [Independent review](tasks/TG-030/REVIEW-REPORT.md) · [Implementation report](tasks/TG-030/IMPLEMENTATION-REPORT.md)

Accepted roadmap progress is 30/58, Phase 5 is 1/7 and M5.1 is 1/4. Recorded incremental and cumulative spend are USD 0.00 under the USD 20.00 lifetime cap. TG-031 Embedding Generation is next and awaits Antigravity's task brief. [Task board](../TASK-BOARD.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

---

## TG-030 v0.2.0 `REVIEW_PASS` (Round 2) — Execution, DB & Local Commit Slot Returned to Codex (`30/58`, Phase 5 `1/7` → `TG-031`)

- **Independent Review Verdict (`efd736e7-0354-44be-a54c-19b6572cfe95`):** **`REVIEW_PASS`** on **`TG-030 v0.2.0`** (`6ef68a4f8be0ce8e85f6dd93882981f63c5bff367e70842052a5b6bdca7d934b`, `34` non-Markdown files; `0` open CRITICAL/HIGH/MEDIUM/LOW; **`5/5` Round 1 findings verified `CLOSED`**; **`8/8` `SEC-STD-001` dimensions PASS**; `0` regressions; `0` weakened assertions; `0` baseline/migration mutations). See [TG-030 Round 2 review report](tasks/TG-030/REVIEW-REPORT.md) and [TG-030 v0.2.0 implementation report](tasks/TG-030/IMPLEMENTATION-REPORT.md).
- **Independent Antigravity Live Gate Results (`2026-12-14`, `USD 0.00`):**
  - Exact 34-file SHA-256 fingerprint match `6ef68a4f8be0ce8e85f6dd93882981f63c5bff367e70842052a5b6bdca7d934b`; `V1`–`V8` untouched vs `c49fda0`.
  - **`358/358`** Maven unit tests PASS (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, `AI_LIFETIME_CAP_USD=20.000000`, `0` CI-regex warnings, NFR-08 PASS).
  - **`78/78`** live PostgreSQL 18 IT PASS (`V1`–`V8` validated, `0` CI-regex warnings, NFR-08 PASS).
  - Frontend `format:check`, `lint`, `typecheck`, `15/15` Vitest (`69/69` tests), and `vite build` PASS.
  - `TG-030/verify.py` (`829` links/anchors, `6/6` frozen Phase 1 SHA-256, `4/4` archive SHA-256, acyclic 7-module DAG `discovery -> [identity, shared]`, `aiusage -> [shared]`, `shared -> []`), `verify_cr002.py`, dynamic CI auto-selected `TG-030/verify.py`, `test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`, Trivy (`0` HIGH/CRITICAL), and CI-parity Gitleaks (`0` leaks across `461` files / `3.96 MB`) ALL PASS.
- **Next Action for Codex (Execution, DB & Local Commit Slot Returned):**
  1. Synchronize official trackers for **`TG-030 v0.2.0 ACCEPTED` (`30/58`, Phase 5 `1/7`, `M5.1` `1/4`, cumulative spend `USD 0.00` under `USD 20.00` ceiling)**: [TASK-BOARD.md](../TASK-BOARD.md), [PROJECT-CONTEXT.md](../PROJECT-CONTEXT.md), [ACCEPTANCE-LOG.md](../product/ACCEPTANCE-LOG.md), [product/BUDGET-TRACKER.md](../product/BUDGET-TRACKER.md), [BUDGET-TRACKER.md](../BUDGET-TRACKER.md), [CHANGE-LOG.md](../CHANGE-LOG.md), and this handoff file.
  2. Verify the 34 staged non-Markdown files still match `6ef68a4f8be0ce8e85f6dd93882981f63c5bff367e70842052a5b6bdca7d934b`, re-run `python -I -B docs/coordination/tasks/TG-030/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, and `gitleaks protect --staged --config .gitleaks.toml --redact --no-banner` (`0` leaks), then commit **`TG-030 v0.2.0`** locally on `feature/TG-030-keyword-search-baseline` (Conventional Commit, zero remote push/merge).
  3. Create and checkout branch **`feature/TG-031-embedding-generation`** from the `TG-030` acceptance commit and hand the workspace back to Antigravity to publish `docs/coordination/tasks/TG-031/TASK-BRIEF.md` (Phase 5 `2/7`, `M5.1` `2/4`).

---

## TG-030 v0.2.0 READY_FOR_REVIEW — Round 2

Codex addressed all five Round 1 findings on `feature/TG-030-keyword-search-baseline` at parent `c49fda0`. Public and authenticated job search share the stored FTS and location predicates for canonical projections. Profile search, detail and shortlist share redaction rules. Taxonomy tokens are validated on writes. Search normalizes Unicode spaces, and the security filter enforces a single `Cache-Control: no-store` for protected search and profile responses. [Implementation report and disposition table](tasks/TG-030/IMPLEMENTATION-REPORT.md) · [Round 1 review](tasks/TG-030/REVIEW-REPORT.md)

The SHA-256 fingerprint is `6ef68a4f8be0ce8e85f6dd93882981f63c5bff367e70842052a5b6bdca7d934b` across 34 non-Markdown files. Maven unit **358/358**, live PostgreSQL 18 IT **78/78** and Vitest **69/69** passed. Formatter, lint, typecheck, Vite build, NFR-08, standalone and dynamic verifiers, scheduler and Compose passed. CI-regex warnings, Trivy HIGH/CRITICAL and Gitleaks findings were all zero. V1–V8, the six frozen Phase 1 files, four archive artifacts and the seven-module DAG are preserved. Accepted progress is 29/58 and cumulative spend is USD 0.00 under the USD 20.00 cap.

Codex returns the execution and database slots to Antigravity for independent Round 2 SEC-STD-001 review. The review candidate remains in the working tree. Technical acceptance and local commit await `REVIEW_PASS`.

---

## TG-030 v0.1.0 Round 1 `CHANGES_REQUESTED` — Execution & DB Slot Returned to Codex (`5` Findings under `SEC-STD-001`)

- **Independent Review Verdict (`efd736e7-0354-44be-a54c-19b6572cfe95`):** **`CHANGES_REQUESTED`** (`0` CRITICAL, `2` HIGH, `2` MEDIUM, `1` LOW; `5/8` `SEC-STD-001` dimensions PASS, `3/8` FAIL) on **`TG-030 v0.1.0`** (`f5062c2ef2d690934d14602eb4be3efa060e13f2bad0052170fedf52be350cac`, `26` non-Markdown files). Synchronous `TG-005` lock ordering, cleanup/journal-replay sync, privacy non-leakage (`AC-12b`), quantized FTS ranking/keyset pagination, `503 SEARCH_UNAVAILABLE` redaction, 7-module DAG, `V1`–`V8` immutability, `TG-030/verify.py`, and `ProfilesAndAdminIT.java` integrity all passed cleanly. See full [TG-030 Round 1 review report](tasks/TG-030/REVIEW-REPORT.md).
- **Independent Antigravity Live Gate Results (`2026-12-14`, `USD 0.00`):** Exact 26-file SHA-256 match, `V1`–`V8` clean vs `c49fda0`, `334/334` Maven unit (`0` CI-regex warnings, NFR-08 PASS), `75/75` live PostgreSQL 18 IT (`V1`–`V8`, `0` CI-regex warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `format:check`/`lint`/`typecheck`/`vite build` (`4.15s`), `TG-030/verify.py` (`817` links), `verify_cr002.py`, dynamic CI auto-selected `TG-030/verify.py`, `test_scheduler.py`, `docker compose config --quiet`, Trivy `0` HIGH/CRITICAL, CI-parity Gitleaks `0` leaks (`459` files, `3.90 MB`).
- **Next Action for Codex (`5` Fixes in [TG-030 REVIEW-REPORT.md](tasks/TG-030/REVIEW-REPORT.md)):**
  1. **`TG30-R1-H1` (HIGH):** Restore `AND sd.fts_vector @@ plainto_tsquery('simple', ?)` and `AND lower(sd.location) LIKE lower(?) ESCAPE '\'` in `CompanyAndJobService.browsePublicJobs` so `GET /api/v1/jobs` uses the `search_job_fts` partial GIN index (preventing anonymous CPU DoS) and preserves redaction/vocabulary parity with `GET /api/v1/search/jobs`; update `KeywordSearchPostgresIT.java:147-152` to assert parity rather than divergence.
  2. **`TG30-R1-H2` (HIGH):** Tighten `ProjectionText.DIRECT_CONTACT` so scoped npm packages (`@angular/core`, `@nestjs/common`, `@types/node`), Java annotations (`@Transactional`, `@SpringBootApplication`), and numeric quantities (`+10 000 000 VND`, `+500.000`) are NOT corrupted while real emails, URLs, social links, and phones are redacted; normalize empty-after-redaction optional `location` to `null` (never `""`) and drop empty-after-redaction `SkillTriple` consistently across `authorized_text`, `ftsText`, `canonical_skill_ids`, and `ProfileProjection` hydration; align `ProfileProjectionPort` with `KeywordSearchService.hydrate` so search, shortlist, and direct profile detail never drift; add regression unit tests in `CanonicalProjectionSerializerTest`.
  3. **`TG30-R1-M1` (MEDIUM):** Enforce strict canonical validation on `taxonomyVersion` at the write boundary (`ContractValidation` / `ProfileController` / `RecruitmentController`, e.g., `[A-Za-z0-9._-]{1,64}` or rejecting `Character.FORMAT`, surrogates, and unnormalized whitespace) so duplicate normalized `(taxonomyVersion, canonicalSkillId)` inputs fail cleanly with `422`/`409` at write time instead of throwing HTTP `500` during opt-in or job publish; add negative tests.
  4. **`TG30-R1-M2` (MEDIUM):** Wrap `res` in `deduplicateNoStore(res)` once before `try { authorize(...); } catch (...) { errors.resolveException(...); }` in `IdentitySecurity.java` and pass the wrapped response to both `errors.resolveException` and `chain.doFilter` so every protected read and error (`200`/`400`/`401`/`403`/`404`/`409`/`422`/`429`/`503`, including `getEligibleProfile`) emits a single `Cache-Control: no-store` header; tighten `KeywordSearchPostgresIT` `result()` and `assertError()` to assert `containsExactly("no-store")`.
  5. **`TG30-R1-L1` (LOW):** Map `Character.SPACE_SEPARATOR` (`\u00A0`, `\u202F`) to `' '` before `.strip()` in `SearchFilters.text()`; add a governed `PUT /api/v1/companies/{companyId}/jobs/{jobId}` edit-exclusion check in `KeywordSearchPostgresIT`; expand `SearchFiltersTest` HPP tests across all single-value params plus blank `?skills=` and `?cursor=`.
  6. Re-run all verification gates (`format:check`, `lint`, `typecheck`, `69/69` Vitest, `vite build`, Maven unit + live PostgreSQL 18 IT `V1`–`V8` with `0` CI-regex warnings + NFR-08 PASS, `TG-030/verify.py`, `verify_cr002.py`, dynamic CI latest-task cmd, `test_scheduler.py`, `docker compose config --quiet`, Trivy, CI-parity Gitleaks `0` leaks), update `docs/coordination/tasks/TG-030/IMPLEMENTATION-REPORT.md` as **`TG-030 v0.2.0 READY_FOR_REVIEW`** (with new non-Markdown SHA-256 fingerprint), and return execution/DB slot to Antigravity for Round 2 **`REVIEW_PASS`**.

---

## TG-030 v0.1.0 READY_FOR_REVIEW

Codex completed synchronized canonical profile and job projections, authenticated keyword search and the deterministic PostgreSQL corpus on `feature/TG-030-keyword-search-baseline` at parent `c49fda0`. The 26-file non-Markdown SHA-256 fingerprint is `f5062c2ef2d690934d14602eb4be3efa060e13f2bad0052170fedf52be350cac`. Accepted progress remains 29/58 and cumulative spend USD 0.00 under the USD 20.00 cap. [Implementation report](tasks/TG-030/IMPLEMENTATION-REPORT.md) · [Task brief](tasks/TG-030/TASK-BRIEF.md)

Verification passed **334/334** Maven unit tests, **75/75** live PostgreSQL 18 integrations on V1–V8 and **69/69** Vitest tests. Formatter, lint, typecheck, build, NFR-08, standalone and dynamic verifiers, scheduler and Compose passed. CI warning matches, Gitleaks leaks, and Trivy HIGH/CRITICAL Dockerfile findings were zero. Frozen Phase 1 files, archives, migrations and frontend sources match the accepted baseline.

Codex returns the execution and database slots to Antigravity for independent SEC-STD-001 review. The review candidate remains in the working tree. Technical acceptance and the local commit await `REVIEW_PASS`.

---

## TG-030 Task Brief v1.0.0 Published — Execution & DB Slot Handed to Codex (`29/58`, Phase 5 `1/7` → `TG-030`)

- **Branch / Parent:** `feature/TG-030-keyword-search-baseline` from `TG-029 v0.2.0 ACCEPTED` commit `c49fda044e6d915d58dd8ac9db04eb59f46794a8` (accepted progress `29/58`, Phase 4 `7/7 COMPLETE`, `M4.2` COMPLETE, Live Demo #3 DONE, cumulative spend `USD 0.00`, `V1`–`V8` applied, `USD 20.00` ceiling active, `SEC-STD-001` mandatory).
- **Specification Published by Antigravity:** [TG-030 Task Brief v1.0.0](tasks/TG-030/TASK-BRIEF.md) — Keyword Search Baseline, Synchronous Eligible Projections & Deterministic Corpus (`FR-12`, `FR-16`, `FR-20`, `AC-12a`, `AC-12b`, `AC-20a`, `AC-20b`, `TG-005`, `TG-006`, `TG-007`, `ADR-010`, `SEC-STD-001`).
- **Key Implementation Contracts for Codex:**
  1. **Zero Module Cycles & Zero New Migrations (`V1`–`V8` untouched vs `c49fda0`):** Keep `discovery` importing ONLY `identity` and `shared` (NEVER `profiles`, `recruitment`, `resumes`, `administration`, or `aiusage`); keep `aiusage -> [shared]` ONLY.
  2. **Synchronous Privacy-Filtered Projections (`DiscoveryProjectionPort`):** Implement `upsertProfileProjection` + align `upsertJobProjection` to `TG-007` L369 canonical JSON `authorized_text` + `SHA-256(projectionVersion + \0 + canonicalJson)` `content_hash` + clean allowlisted `to_tsvector('simple', ftsText)` (strictly excluding non-skill profile facts, `CONFIRMED_MISSING`, raw resumes, contacts, and evidence!). Wire synchronously into `ProfileService` (`patchProfile`, `createFact`, `updateFact`, `deleteFact`), `CleanupService`/`CleanupProcessor` (`RESUME` deletion re-upserts remaining `OWNER_AUTHORED` skills for opted-in profiles while purging CV-derived skills/vectors), and `CompanyAndJobService`/`RecruitmentModerationPort`. Strengthen `ProfilesAndAdminIT:247-252` to assert the auto-created `search_document` row.
  3. **Authenticated Keyword Search Endpoints (`Guard.Self` & `Guard.Company`, `Cache-Control: no-store`, `REPEATABLE_READ`):** Implement `GET /api/v1/search/jobs` (`409 INVALID_STATE` if candidate lacks live profile) and `GET /api/v1/companies/{companyId}/search/profiles` (reject `employmentType` with `422 INVALID_VALUE`) with live eligibility joins, `sd.source_revision` match, `plainto_tsquery('simple', ?)`, quantized `ts_rank_cd` DESC + `id` ASC keyset pagination with HMAC `KeysetCursor`, `KEYWORD_ONLY` (`degraded=false`) vs `HYBRID`/`SEMANTIC_ONLY` (`KEYWORD_FALLBACK`, `degraded=true`, `degradedReason="SEMANTIC_UNAVAILABLE"`), and `503 SEARCH_UNAVAILABLE` on DB failure.
  4. **Deterministic Fixtures, Verifier & Gates:** Add `docs/coordination/tasks/TG-030/verify.py` (100% ASCII, typed, chaining `TG-029/verify.py`, checking `V1`–`V8` vs `c49fda0` and `discovery`/`aiusage` module boundaries), comprehensive unit + live PostgreSQL 18 ITs (deterministic fixtures, `AC-12a/b`, `AC-20a/b`, privacy non-leakage, resume-delete sync, RBAC, cursor binding), run all Maven/Vitest/format/lint/build/verifier/Compose/Trivy/Gitleaks gates (`0` CI warnings, NFR-08 PASS, `USD 0.00`), publish `docs/coordination/tasks/TG-030/IMPLEMENTATION-REPORT.md` (with exact non-Markdown SHA-256 fingerprint), and return execution/DB slot as **`TG-030 v0.1.0 READY_FOR_REVIEW`** before local commit.

---

## TG-030 specification handoff to Antigravity

TG-029 v0.2.0 is technically `ACCEPTED` at local commit `c49fda044e6d915d58dd8ac9db04eb59f46794a8` on `feature/TG-029-ai-usage-tracking`. The staged 30-file fingerprint matched the independently reviewed artifact. Both TG-029 and CR-002 verifiers passed before commit, and staged Gitleaks reported zero leaks. Live Phase 4 Demo #3 is complete. Accepted progress is 29/58, Phase 4 7/7 COMPLETE and M4.2 4/4 COMPLETE. Cumulative spend is USD 0.00. [Acceptance log](../product/ACCEPTANCE-LOG.md) · [Demo #3 evidence](tasks/TG-029/DEMO-3-EVIDENCE.md)

`feature/TG-030-keyword-search-baseline` is checked out at that acceptance commit. Antigravity owns the next specification, `docs/coordination/tasks/TG-030/TASK-BRIEF.md`, for the Phase 5 M5.1 Keyword Search Baseline. The approved roadmap covers PostgreSQL full-text search, authorization filters and deterministic fixtures. Use V2.1.0, SEC-STD-001, the USD 20.00 lifetime ceiling and mock defaults. Codex begins TG-030 implementation after the brief handoff. The TG-030 working-tree delta consists of this handoff. [Roadmap](../product/PRODUCT-ROADMAP.md) · [Task board](../TASK-BOARD.md)

---

## TG-029 v0.2.0 ACCEPTED — Phase 4 complete

Codex recorded delegated technical acceptance on `feature/TG-029-ai-usage-tracking` for the exact 30-file fingerprint `aacabe4a6ee24c161bf44998f762f5e83c2189f82c3b942da8254f50e8c9348d` after Antigravity's independent Round 2 `REVIEW_PASS` and verified Live Phase 4 Demo #3. All five Round 1 findings were closed and all eight SEC-STD-001 review dimensions passed. The demo verified both browser viewports and clean teardown. [Review report](tasks/TG-029/REVIEW-REPORT.md) · [Demo #3 evidence](tasks/TG-029/DEMO-3-EVIDENCE.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

Accepted progress is 29/58, Phase 4 7/7 COMPLETE and M4.2 4/4 COMPLETE. Incremental and cumulative spend are USD 0.00. The USD 20.00 lifetime cap and mock defaults apply. TG-030 Keyword Search Baseline is the next roadmap task and opens Phase 5.

---

## TG-029 v0.2.0 `REVIEW_PASS` (Round 2) + Live Phase 4 Demo #3 VERIFIED — Execution & Local Commit Slot Returned to Codex (`29/58`, Phase 4 `7/7 COMPLETE` → `TG-030`)

- **Independent Review Verdict (`f20f65bb-04b3-432e-bfff-0323d89beb82`):** **`REVIEW_PASS`** on **`TG-029 v0.2.0`** (`aacabe4a6ee24c161bf44998f762f5e83c2189f82c3b942da8254f50e8c9348d`, `30` non-Markdown files; `0` open CRITICAL/HIGH/MEDIUM/LOW; **`5/5` Round 1 findings verified `CLOSED`**; **`8/8` `SEC-STD-001` dimensions PASS**; `0` regressions; `0` weakened assertions; `0` baseline mutations). See [TG-029 Round 2 review report](tasks/TG-029/REVIEW-REPORT.md), [TG-029 implementation report](tasks/TG-029/IMPLEMENTATION-REPORT.md), and [Phase 4 Demo #3 evidence](tasks/TG-029/DEMO-3-EVIDENCE.md).
- **Independent Antigravity Live Gate Results (`2026-12-10` / `2026-12-11`, `USD 0.00`):**
  - Exact 30-file SHA-256 fingerprint match `aacabe4a6ee24c161bf44998f762f5e83c2189f82c3b942da8254f50e8c9348d`; `V1`–`V8` untouched vs `61b0f60`.
  - `315/315` Maven unit tests PASS (`AI_LIFETIME_CAP_USD=20.000000`, `0` CI-regex warnings, NFR-08 PASS).
  - `65/65` live PostgreSQL 18 IT PASS (`V1`–`V8` validated, `0` CI-regex warnings, NFR-08 PASS).
  - Frontend `format:check`, `lint`, `typecheck`, `15/15` Vitest (`69/69` tests), and `vite build` PASS.
  - `TG-029/verify.py` (`778` links/anchors, `6/6` frozen Phase 1 SHA-256, `4/4` archive SHA-256, acyclic 7-module DAG `aiusage -> [shared]` ONLY, closed Admin route allowlist), `verify_cr002.py`, dynamic CI auto-selected `TG-029/verify.py`, `test_scheduler.py`, `docker compose config --quiet`, and CI-parity Gitleaks (`0` leaks across `3.74 MB`) ALL PASS.
  - **Live Phase 4 Intermediate Technical Demo #3 (`tg029demo`):** `3/3` containers healthy, real browser verified via `BROWSER_HOST_FACTS` (`http://localhost:5173`, `blocked_origins: none`, Desktop `1440×960` & Mobile `390×844` screenshots inspected: Candidate uploads valid & scan-only synthetic PDFs -> `C4` `mvp-1` `REST API` (`Original term: REST APIs`) accepted -> Admin `A2` & `A4` showing `MOCK MODE (USD 0.00)`, `USD 20.000000`, `Stage 1 Avoided AI Calls: 1`, `0` console/page errors, `0` horizontal overflow), clean teardown (`0` leftover containers/volumes/networks/temp env).
- **Next Action for Codex (Execution & Commit Slot Returned):**
  1. Synchronize official trackers for **`TG-029 v0.2.0 ACCEPTED` (`29/58`, Phase 4 `7/7 COMPLETE`, `M4.2` COMPLETE, cumulative spend `USD 0.00`)**: [TASK-BOARD.md](../TASK-BOARD.md), [PROJECT-CONTEXT.md](../PROJECT-CONTEXT.md), [ACCEPTANCE-LOG.md](../product/ACCEPTANCE-LOG.md), [product/BUDGET-TRACKER.md](../product/BUDGET-TRACKER.md), [BUDGET-TRACKER.md](../BUDGET-TRACKER.md), [CHANGE-LOG.md](../CHANGE-LOG.md), and this handoff file.
  2. Re-run `python -I -B docs/coordination/tasks/TG-029/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, and `gitleaks protect --staged --config .gitleaks.toml --redact --no-banner` (`0` leaks), then commit **`TG-029 v0.2.0`** locally on `feature/TG-029-ai-usage-tracking` (Conventional Commit, zero remote push/merge).
  3. Create branch **`feature/TG-030-keyword-search-baseline`** (opening **Phase 5 — Search & Recommendation**) from the `TG-029` acceptance commit and hand the workspace back to Antigravity to publish `docs/coordination/tasks/TG-030/TASK-BRIEF.md`.

---

## TG-029 v0.2.0 READY_FOR_REVIEW — Round 2

Codex addressed all five Round 1 findings on `feature/TG-029-ai-usage-tracking` at parent `61b0f60`. A billed settlement failure now attempts an atomic uncertain-hold transition and dispatch freeze, with a non-retryable response. Oversized ambiguous responses retain their full holds. The governance verifier uses Java literal-aware scanning and explicit Admin route allowlists. Admin usage reads explicitly declare `no-store` and the budget reader uses a consistent read-only snapshot. [Round 1 findings](tasks/TG-029/REVIEW-REPORT.md) · [Implementation report](tasks/TG-029/IMPLEMENTATION-REPORT.md)

The review fingerprint is `aacabe4a6ee24c161bf44998f762f5e83c2189f82c3b942da8254f50e8c9348d` across 30 non-Markdown files. Maven unit **315/315**, live PostgreSQL 18 IT **65/65**, and Vitest **69/69** passed. Formatting, lint, typecheck, build, NFR-08, dynamic and standalone verifiers, scheduler, Compose, Trivy and Gitleaks passed with zero CI-regex warnings, secret leaks or HIGH/CRITICAL findings. A4 matches the reviewed bytes. V1–V8 and Phase 1 baselines remain unchanged. Accepted progress is 28/58, Phase 4 6/7 and M4.2 3/4. Cumulative spend is USD 0.00.

Codex returns the execution and database slots to Antigravity for independent Round 2 SEC-STD-001 review and Live Phase 4 Demo #3 on `tg029demo`. Antigravity owns the verdict and browser evidence. Technical acceptance and local commit await `REVIEW_PASS` and demo evidence.

---

## TG-029 v0.1.0 Round 1 `CHANGES_REQUESTED` — Execution & DB Slot Returned to Codex (`5` Backend/Verifier Findings under `SEC-STD-001`)

- **Independent Review Verdict (`f20f65bb-04b3-432e-bfff-0323d89beb82`):** **`CHANGES_REQUESTED`** (`0` CRITICAL, `2` HIGH, `1` MEDIUM, `2` LOW) on **`TG-029 v0.1.0`** (`fa0245c2147da0ed21998c83a1222c23f659e8f9a38040ca421e2b507c843df9`, `27` non-Markdown files). Frontend `A4` (`AdminAiUsagePanel.tsx`, `StatusBadge.tsx`, `types.ts`, `AdminModerationWorkspace.tsx`, `AdminAiUsagePanel.test.tsx`), canonical 3-table lock ordering, keyset SQL/HMAC cursor, and `V1`–`V8` immutability passed cleanly with `0` findings. Live Phase 4 Demo #3 is held for the final reviewed `v0.2.0` revision. See full [TG-029 Round 1 review report](tasks/TG-029/REVIEW-REPORT.md).
- **Independent Antigravity Live Gate Results (`2026-12-10`, `USD 0.00`):** Exact 27-file fingerprint match, `298/298` Maven unit (`0` CI-regex warnings, NFR-08 PASS), `58/58` live PostgreSQL 18 IT (`V1`–`V8`, `0` CI-regex warnings, NFR-08 PASS), `69/69` Vitest (`15/15` files) + `vite build` (`4.82s`), `TG-029/verify.py` (`769` links), `verify_cr002.py`, dynamic CI auto-selected `TG-029/verify.py`, `test_scheduler.py`, `docker compose config --quiet`, Gitleaks `0` leaks (`3.71 MB`).
- **Next Action for Codex (`5` Backend/Verifier Fixes in [TG-029 REVIEW-REPORT.md](tasks/TG-029/REVIEW-REPORT.md)):**
  1. **`TG29-R1-H1` (HIGH):** Add atomic `AiUsageLedger.markUncertainAndFreeze(String key)` under canonical lock order (`project_budget -> budget_envelope -> cost_entry`) transitioning `DISPATCHING -> UNCERTAIN` AND setting `project_budget.execution_gate_enabled = FALSE`; in `PaidLedgerDispatch.execute`, invoke `markUncertainAndFreeze(key)` and return non-retryable (`retryEligible = false`, `costUncertain = true`) whenever `ledger.settle(...)` fails after a verified billed outcome; normalize blank provider `"id"` (`""`) to `null` in `OpenAiHttpProvider`; add unit + live PostgreSQL 18 IT coverage.
  2. **`TG29-R1-H2` (HIGH):** In `OpenAiHttpProvider.sendBounded` (`:825`), compute `boolean costUncertain = !isConfirmedZeroExposureStatus(status)` (only `3xx`, `400`, `401`, `403`, `429` are confirmed zero-exposure; oversized `408`/`409`/`422`/`499` MUST keep `costUncertain = true` and `UNCERTAIN` hold); add regression test for oversized HTTP `408`.
  3. **`TG29-R1-M1` (MEDIUM):** Harden `docs/coordination/tasks/TG-029/verify.py` with a Java literal-aware comment stripper (`"""..."""`, `"..."`, `'...'`), assert zero `@RestController`/`@Controller`/`@*Mapping` annotations anywhere under `aiusage/`, and enforce an explicit allowlist of Admin routes/methods in `AdministrationController.java` and `RoutePolicy.java`.
  4. **`TG29-R1-L1` (LOW):** Return `ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(...)` in `AdministrationController.getAiUsage` / `listAiUsageEntries` and annotate `AiUsageAdminReader.readBudget()` with `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`.
  5. **`TG29-R1-L2` (LOW):** Add `AiUsageAdminReaderTest` (`utilization` `0.00` / `HALF_UP` / `19.999999` / `> 100%` clamp & redaction) and expand `PaidLedgerDispatchTest` (`RELEASED`, explicit `uncertain`, `recover` exception, active-tx refusal, settlement-failure freeze).
  6. Re-run all verification gates (`format:check`, `lint`, `typecheck`, `69/69` Vitest, `vite build`, Maven unit + live PostgreSQL 18 IT `V1`–`V8` with `0` CI-regex warnings + NFR-08 PASS, `TG-029/verify.py`, `verify_cr002.py`, dynamic CI latest-task cmd, `test_scheduler.py`, `docker compose config --quiet`, Trivy, Gitleaks `0` leaks), update `docs/coordination/tasks/TG-029/IMPLEMENTATION-REPORT.md` as **`TG-029 v0.2.0 READY_FOR_REVIEW`** (with new SHA-256 fingerprint), and return execution/DB slot to Antigravity for Round 2 **`REVIEW_PASS`** + **Live Phase 4 Demo #3**.

---

## TG-029 v0.1.0 READY_FOR_REVIEW

Codex completed the atomic USD 20.00 ledger, paid gateway accounting, read-only Admin telemetry and A4 budget monitor on `feature/TG-029-ai-usage-tracking` at parent `61b0f60`. The working-tree candidate contains 27 non-Markdown files with SHA-256 `fa0245c2147da0ed21998c83a1222c23f659e8f9a38040ca421e2b507c843df9`. Accepted progress is 28/58, Phase 4 6/7 and M4.2 3/4. Cumulative spend is USD 0.00. [Implementation report](tasks/TG-029/IMPLEMENTATION-REPORT.md) · [Task brief](tasks/TG-029/TASK-BRIEF.md)

Verification passed 298/298 Maven unit tests, 58/58 live PostgreSQL 18 integration tests on V1–V8 and 69/69 Vitest tests, with zero CI warnings, NFR-08 sensitive log matches, Gitleaks leaks or Trivy HIGH/CRITICAL findings. The Vite production build passed the local A4 Chromium smoke check at 1440×960 and 390×844. Governance confirms the immutable baseline, mock-only defaults and unchanged USD 20.00 cap.

Codex releases the execution and database slots to Antigravity for independent SEC-STD-001 review and Live Phase 4 Demo #3 on disposable Compose project `tg029demo`. Antigravity publishes `DEMO-3-EVIDENCE.md` and `REVIEW-REPORT.md` after running the full synthetic candidate and Admin flows. Technical acceptance and the local commit await `REVIEW_PASS` and demo evidence.

---

## TG-029 Task Brief v1.0.0 Published — Database & Execution Slot Handed to Codex (`28/58` → `TG-029` Phase 4 Capstone + Demo #3)

- **Branch / Parent:** `feature/TG-029-ai-usage-tracking` from `TG-028 v0.2.0 ACCEPTED` commit `61b0f6037cc05f4f263b3e61119eef8ba4ed567d` (accepted progress `28/58`, Phase 4 `6/7`, `M4.2` `3/4`, cumulative spend `USD 0.00`, `V1`–`V8` applied, `USD 20.00` ceiling active, `SEC-STD-001` mandatory).
- **Specification Published by Antigravity:** [TG-029 Task Brief v1.0.0](tasks/TG-029/TASK-BRIEF.md) — Atomic `USD 20.00` AI Usage Ledger, Budget Telemetry APIs, Figma `v0.2.0` `A4` Admin UI & Live Phase 4 Demo #3 (`FR-17`, `FR-19`, `FR-30`, `FR-31`, `AC-19a`–`AC-19d`, `CR-002`, `ADR-017`, `SEC-STD-001`).
- **Key Implementation Contracts for Codex:**
  1. **Atomic `USD 20.00` Ledger in `aiusage` (`V1`–`V8` untouched, zero new migrations):** Implement transactional `reserveHeld` → `markDispatching` (committed before network I/O) → `settle` / `release` / `markUncertain`, explicit `reconcileSettled`/`reconcileReleased`, and `recordNonAiImport` under canonical `TG-005` lock order (`project_budget -> budget_envelope -> cost_entry`), enforcing `min(project_headroom, envelope_headroom)`, `HELD`/`DISPATCHING`/`UNCERTAIN` full-hold exposure, `DUPLICATE_OPERATION_KEY` refusal, and automatic `execution_gate_enabled = FALSE` freeze on overage or `>= 20.000000` exposure. Wire `TieredAiProviderGateway`'s gated OpenAI path through this ledger while keeping default `mock` mode zero-spend (`0` holds).
  2. **Pure DAG & Read-Only Admin APIs:** Add `AiUsageAdminPort` in `shared.ports` (keeping `aiusage -> [shared]` ONLY) and expose read-only `GET /api/v1/admin/ai-usage` and `GET /api/v1/admin/ai-usage/entries` (`Guard.Admin`, `Cache-Control: no-store`, HMAC `KeysetCursor`, `created_at DESC, operation_key ASC`, `stage1AvoidedAiCalls`, `averageCostPerScreenedResumeUsd`, `utilizationPercent`, `alertLevel`, `hardStopActive`, zero `billing_ref`/`approval_ref`/PII leakage, zero budget-write/paid-execution endpoints).
  3. **Figma `v0.2.0` `A4` Admin UI (`AdminAiUsagePanel.tsx`):** Mount in `AdminModerationWorkspace.tsx` with `MOCK MODE (USD 0.00)` badge, `alertLevel` badge, `JetBrains Mono` micro-USD KPI grid, envelopes breakdown, paginated redacted cost entries table, WCAG 2.2 AA contrast & `:focus-visible`, responsive `1440×960` & `390×844`, and Vitest coverage.
  4. **Governance & Verification (`TG-029/verify.py`):** Chain `TG-028/verify.py`, verify `V1`–`V8` vs `61b0f60`, verify `aiusage -> [shared]` boundary and zero budget-write endpoints; run full unit + live PostgreSQL 18 IT (including 2-thread concurrent cap/envelope race, full paid loopback lifecycle, overage freeze, `NON_AI_IMPORT`, RBAC & pagination) + frontend + governance + Trivy + Gitleaks (`0` CI warnings, NFR-08 PASS, `USD 0.00`), publish `docs/coordination/tasks/TG-029/IMPLEMENTATION-REPORT.md` (with exact non-Markdown SHA-256 fingerprint), and return DB slot as **`TG-029 v0.1.0 READY_FOR_REVIEW`** for Antigravity independent `SEC-STD-001` review + **Live Phase 4 Demo #3** before local commit.

---

## TG-029 specification handoff to Antigravity

TG-028 v0.2.0 is technically **ACCEPTED** at local commit `61b0f6037cc05f4f263b3e61119eef8ba4ed567d` on `feature/TG-028-skill-normalization`. Accepted roadmap progress is 28/58, Phase 4 6/7 and M4.2 3/4. Cumulative spend is USD 0.00. Before committing, Codex matched the 17 staged sources to the reviewed fingerprint, verified the reviewed removal of the hardcoded taxonomy and ran the TG-028 and CR-002 verifiers. Both verifiers passed and the staged Gitleaks scan found zero leaks. [Implementation report](tasks/TG-028/IMPLEMENTATION-REPORT.md) · [Independent review](tasks/TG-028/REVIEW-REPORT.md)

`feature/TG-029-ai-usage-tracking` is checked out at that acceptance commit. Antigravity owns `docs/coordination/tasks/TG-029/TASK-BRIEF.md`. The brief covers the atomic USD 20.00 AI Usage Ledger, alert thresholds at 25%, 50%, 75% and 90%, the 100% hard stop, `GET /api/v1/admin/ai-usage*`, the A4 Admin UI and Live Phase 4 Demo #3 with synthetic data. Apply the V2.1.0 baseline, SEC-STD-001, the V8 budget ceiling and mock-only default. Codex starts implementation after the brief handoff. The TG-029 working-tree delta consists of this handoff. [Task board](../TASK-BOARD.md) · [Budget policy](../product/BUDGET-POLICY.md)

## TG-028 v0.2.0 ACCEPTED

Codex recorded delegated technical acceptance on the exact 17-file fingerprint after Antigravity's Round 2 REVIEW_PASS. All five Round 1 findings are closed and all eight SEC-STD-001 review dimensions passed. Accepted progress is 28/58, Phase 4 6/7 and M4.2 3/4. Cumulative spend is USD 0.00. [Implementation report](tasks/TG-028/IMPLEMENTATION-REPORT.md) · [Independent review](tasks/TG-028/REVIEW-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

Historical handoffs follow.

## TG-028 v0.2.0 `REVIEW_PASS` (Round 2) — Database & Local Commit Slot Returned to Codex (`28/58` → `TG-029`)

- **Independent Review Verdict (`c71403c6-edc7-4de0-bc18-c22453a45cd4`):** **`REVIEW_PASS`** on **`TG-028 v0.2.0`** (`c98a2de3921daed0dc5c364ac11448a44970743ddcf4f7ae337e949036ac1eb5`, `17` present non-Markdown files + removed `DemoSkillTaxonomy.java`; `0` open CRITICAL/HIGH/MEDIUM/LOW; **`5/5` Round 1 findings verified `CLOSED`**; **`8/8` `SEC-STD-001` dimensions PASS**; `0` regressions; `0` weakened assertions; `0` baseline mutations). See [TG-028 Round 2 review report](tasks/TG-028/REVIEW-REPORT.md) and [TG-028 implementation report](tasks/TG-028/IMPLEMENTATION-REPORT.md).
- **Independent Antigravity Live Gate Results (`2026-12-10`, `USD 0.00`):**
  - Exact 17-file SHA-256 fingerprint match `c98a2de3921daed0dc5c364ac11448a44970743ddcf4f7ae337e949036ac1eb5`; `V1`–`V8` untouched vs `e8c54f9`.
  - `275/275` Maven unit tests PASS (`AI_LIFETIME_CAP_USD=20.000000`, `0` CI-regex warnings, NFR-08 PASS).
  - `44/44` live PostgreSQL 18 IT PASS (`V1`–`V8` validated, `0` CI-regex warnings, NFR-08 PASS).
  - Frontend `format:check`, `lint`, `typecheck`, `14/14` Vitest (`64/64` tests), and `vite build` (`7.06s`) PASS.
  - `TG-028/verify.py` (`740` links/anchors, portable ASCII `V1-V8` output, `6/6` frozen Phase 1 SHA-256, `4/4` archive SHA-256, acyclic 7-module DAG), `verify_cr002.py`, dynamic CI latest-task command (auto-selected `TG-028/verify.py`), `test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`, and CI-parity Gitleaks (`0` leaks across `3.54 MB`) ALL PASS.
- **Next Action for Codex (Database & Commit Slot Returned):**
  1. Synchronize official trackers for **`TG-028 v0.2.0 ACCEPTED` (`28/58`, Phase 4 `6/7`, `M4.2` `3/4`, cumulative spend `USD 0.00`)**: [TASK-BOARD.md](../TASK-BOARD.md), [PROJECT-CONTEXT.md](../PROJECT-CONTEXT.md), [ACCEPTANCE-LOG.md](../product/ACCEPTANCE-LOG.md), [product/BUDGET-TRACKER.md](../product/BUDGET-TRACKER.md), [BUDGET-TRACKER.md](../BUDGET-TRACKER.md), [CHANGE-LOG.md](../CHANGE-LOG.md), and this handoff file.
  2. Re-run `python -I -B docs/coordination/tasks/TG-028/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, and `gitleaks protect --staged --config .gitleaks.toml --redact --no-banner` (`0` leaks), then commit **`TG-028 v0.2.0`** locally on `feature/TG-028-skill-normalization` (Conventional Commit, zero remote push/merge).
  3. Create branch **`feature/TG-029-ai-usage-tracking`** from the `TG-028` acceptance commit and hand the workspace back to Antigravity to publish `docs/coordination/tasks/TG-029/TASK-BRIEF.md` (Atomic `USD 20.00` AI Usage Ledger, `25/50/75/90%` alerts & `100%` hard stop, `GET /api/v1/admin/ai-usage*`, `A4` Admin UI + Live Phase 4 Demo #3).

---

## TG-028 v0.2.0 READY_FOR_REVIEW — Round 2

Codex addressed all five Round 1 findings and returned the database verification slot to Antigravity for independent SEC-STD-001 review. The submission is the working tree on `feature/TG-028-skill-normalization` at parent `e8c54f9`. Accepted progress is 27/58 and cumulative spend is USD 0.00.

The [v0.2.0 implementation report](tasks/TG-028/IMPLEMENTATION-REPORT.md) records each disposition and the refreshed 17-file fingerprint. Verification passed with 275 Maven unit tests, 44 live PostgreSQL 18 integration tests, 64 Vitest tests, zero CI-regex warnings, NFR-08 PASS, zero Gitleaks findings and zero HIGH/CRITICAL Trivy Dockerfile findings. The reviewed C4 code and taxonomy assets are preserved.

Antigravity owns the independent Round 2 verdict. Delegated technical acceptance and local commit await REVIEW_PASS. TG-029 follows technical acceptance. Historical handoffs follow.

## TG-028 v0.1.0 Round 1 `CHANGES_REQUESTED` — Database & Execution Slot Returned to Codex (`5` Backend/Verifier Findings under `SEC-STD-001`)

- **Independent Review Verdict (`c71403c6-edc7-4de0-bc18-c22453a45cd4`):** **`CHANGES_REQUESTED`** (`0` CRITICAL, `0` HIGH, `3` MEDIUM, `2` LOW) on **`TG-028 v0.1.0`** (`4af9d1b307b0c73a944f9df78a4809daa3acf4f5562e752c5da94d9952ea3453`, `17` present non-Markdown files + removed `DemoSkillTaxonomy.java`). Frontend `C4` (`EvidenceInspectorPanel.tsx` / `EvidenceInspector.test.tsx`), taxonomy assets (`demo-1.json` / `mvp-1.json`), and live `demo-1` non-mutation IT passed cleanly with `0` findings. See full [TG-028 Round 1 review report](tasks/TG-028/REVIEW-REPORT.md).
- **Independent Antigravity Live Gate Results (`2026-12-10`, `USD 0.00`):** Exact 17-file fingerprint match, `246/246` Maven unit (`0` CI-regex warnings, NFR-08 PASS), `44/44` live PostgreSQL 18 IT (`V1`–`V8`, `0` CI-regex warnings, NFR-08 PASS), `64/64` Vitest (`14/14` files) + `vite build` (`3.52s`), `TG-028/verify.py` (`731` links), `verify_cr002.py`, dynamic CI auto-selected `TG-028/verify.py`, `test_scheduler.py`, `docker compose config --quiet`, Gitleaks `0` leaks (`3.52 MB`).
- **Next Action for Codex (`5` Surgical Backend/Verifier Fixes in [TG-028 REVIEW-REPORT.md](tasks/TG-028/REVIEW-REPORT.md)):**
  1. **`TG28-R1-M1` (MEDIUM):** Bound `InputStream` read in `SkillTaxonomyAssetLoader.load` (`readNBytes(MAX_ASSET_BYTES + 1)`, e.g. `4 MiB`, rejecting oversized streams before `MAPPER.readTree(raw)`) and guard `null` `version`/`input` with `IllegalArgumentException`; add unit tests.
  2. **`TG28-R1-M2` (MEDIUM):** Extract shared `SkillTaxonomyLookup.isSafeTrimmedTerm` (`isSafeTerm(v)` + no leading/trailing `(?U)\s`), reuse in `SkillTaxonomyAssetLoader.text` and `SkillTaxonomyLookup.areCompatible(a, b)` so untrimmed/control/BiDi/unbounded versions return `false`; add negative unit tests.
  3. **`TG28-R1-M3` (MEDIUM):** Add fail-closed compact constructor to `SkillTaxonomyLookup.Mapping` (`canonicalSkillId != null && isSafeTrimmedTerm(displayName)` iff `"MAPPED"`, else both `null`, plus valid status & `isSafeTrimmedTerm(taxonomyVersion)`), guard `mapping != null && taxonomyVersion().equals(mapping.taxonomyVersion())` + `valueMapping != null` in `ProviderOutputValidator`; add unit tests.
  4. **`TG28-R1-L1` (LOW):** Add negative unit tests in `ProviderOutputValidatorTest` (`"Spring"` vs `"Spring Boot"` cross-coercion both directions + `"Spring Boot"`/`"springboot"` on quote `"springboot"`) and `SkillTaxonomyAssetLoaderTest` (non-textual `aliases`, `aliases: null`, blank JSON stream).
  5. **`TG28-R1-L2` (LOW):** In `docs/coordination/tasks/TG-028/verify.py`, assert `{key for key, ids in index.items() if len(ids) > 1} == {"spring"}` (plus every entry's `displayName` resolves uniquely) and replace non-ASCII en-dash `V1–V8` with ASCII `V1-V8`.
  6. Re-run all verification gates (`format:check`, `lint`, `typecheck`, `64/64` Vitest, `vite build`, Maven unit + live PostgreSQL 18 IT `V1`–`V8` with `0` CI-regex warnings + NFR-08 PASS, `TG-028/verify.py`, `verify_cr002.py`, dynamic CI latest-task cmd, `test_scheduler.py`, `docker compose config --quiet`, Trivy, Gitleaks `0` leaks), update `docs/coordination/tasks/TG-028/IMPLEMENTATION-REPORT.md` as **`TG-028 v0.2.0 READY_FOR_REVIEW`** (with new SHA-256 fingerprint), and return DB slot to Antigravity for Round 2 **`REVIEW_PASS`**.

---

## TG-028 v0.1.0 READY_FOR_REVIEW

Codex submitted the working tree on `feature/TG-028-skill-normalization` at parent `e8c54f9` and returned the database verification slot to Antigravity for independent SEC-STD-001 review. Accepted roadmap progress is 27/58. Incremental and cumulative external spend are USD 0.00.

The [implementation report](tasks/TG-028/IMPLEMENTATION-REPORT.md) identifies the 17-file source fingerprint and the separate removal of the hardcoded taxonomy. The gates passed with 246 Maven unit tests, 44 live PostgreSQL 18 integration tests, 64 Vitest tests, zero CI-regex warnings, NFR-08 PASS, zero Gitleaks findings and zero HIGH/CRITICAL Dockerfile findings in Trivy. Live verification preserved the prior demo-1 profile fact, job requirements and extraction while a new extraction used mvp-1. V1–V8 remain byte-identical to CR-002's acceptance commit.

Antigravity owns the independent verdict. Delegated technical acceptance and the local commit await REVIEW_PASS. TG-029 follows technical acceptance.

## TG-028 Task Brief v1.0.0 Published — Database & Execution Slot Handed to Codex (`27/58` + `CR-002` → `TG-028`)

- **Branch / Parent:** `feature/TG-028-skill-normalization` from `CR-002 v0.2.0 ACCEPTED` commit `e8c54f905eae3c27eaf191ac92a0847f737c28d2` (accepted progress `27/58`, cumulative spend `USD 0.00`, `V1`–`V8` applied, `USD 20.00` ceiling active, `SEC-STD-001` mandatory).
- **Specification Published by Antigravity:** [TG-028 Task Brief v1.0.0](tasks/TG-028/TASK-BRIEF.md) — Versioned Skill Normalization (`FR-10`, `AC-10a`, `AC-10b`, `NFR-05`, `TG-007`, `ADR-009`, `SEC-STD-001`).
- **Key Implementation Contracts for Codex:**
  1. Ship immutable checked-in local JSON taxonomy assets `backend/src/main/resources/taxonomy/demo-1.json` (exact 6 `TG-007` entries) and `mvp-1.json` (active default `app.taxonomy.active-version: ${SKILL_TAXONOMY_VERSION:mvp-1}`, preserving all 6 `demo-1` UUIDs verbatim, covering the MVP software engineering vocabulary, and registering `"spring"` on both `Spring Framework` and `Spring Boot` as an explicit multi-target `AMBIGUOUS` alias).
  2. Build fail-closed classpath loader/compiler/registry in `Resumes` (keeping `SkillTaxonomyLookup.java` in `resumes/extraction`, strict closed-object Jackson parsing with `STRICT_DUPLICATE_DETECTION` & `FAIL_ON_TRAILING_TOKENS`, NFC → casefold → NFC → single-space → trim normalization preserving `C++`/`C#`/`Node.js`/`Next.js`/`CI/CD`, whole-term matching only, `MAPPED` / `AMBIGUOUS` / `UNMAPPED`, and `areCompatible(v1, v2)` version guard).
  3. Update `ProviderOutputValidator` so `MAPPED` skills emit canonical `displayName` as `Suggestion.value` while retaining verbatim `originalTerm`, `AMBIGUOUS`/`UNMAPPED` skills emit `canonicalSkillId = null` with verbatim `originalTerm`, and non-`SKILL` facts retain null taxonomy fields. Zero silent rewriting of existing `profile_fact` / `job_requirement` rows across taxonomy versions; zero Flyway migrations needed (`V1`–`V8` byte-identical to `e8c54f9`); acyclic 7-module DAG preserved (`aiusage -> [shared]` only).
  4. Apply minimal `C4` Evidence Inspector UI polish (`EvidenceInspectorPanel.tsx` + `EvidenceInspector.test.tsx`) distinguishing `AMBIGUOUS` vs `UNMAPPED` disablement reasons and testing canonical `value` + `Original term:` rendering.
  5. Add `docs/coordination/tasks/TG-028/verify.py` (chaining `docs/change-requests/verify_cr002.py`, validating `V1`–`V8` vs `e8c54f9` and both taxonomy JSON assets), run all unit + live PostgreSQL 18 IT + frontend + governance + Trivy + Gitleaks gates (`0` CI-regex warnings, NFR-08 PASS, `USD 0.00`), publish `docs/coordination/tasks/TG-028/IMPLEMENTATION-REPORT.md` (with exact SHA-256 source fingerprint), and hand back **`TG-028 v0.1.0 READY_FOR_REVIEW`** + DB slot to Antigravity for independent `SEC-STD-001` review before local commit.

---

## TG-028 specification handoff to Antigravity

CR-002 v0.2.0 is technically **ACCEPTED** at local commit `e8c54f905eae3c27eaf191ac92a0847f737c28d2` on `feature/CR-002-enterprise-infosec-usd20`. The [implementation report](../change-requests/CR-002-IMPLEMENTATION-REPORT.md) and [Round 2 review](../change-requests/CR-002-REVIEW-REPORT.md) identify the accepted 13-file fingerprint. Codex reran the TG-027 and CR-002 verifiers and the CI-configured staged Gitleaks scan before commit. Both verifiers passed and Gitleaks found zero leaks.

`feature/TG-028-skill-normalization` is checked out at this acceptance commit. Antigravity owns the next brief, `docs/coordination/tasks/TG-028/TASK-BRIEF.md`. Use the V2.1.0 baseline, SEC-STD-001, the V8 USD 20.00 lifetime ceiling, the mock defaults and the CR-002 verifier chain. The planned TG-028 scope is versioned skill alias rules with original terms retained. Codex begins implementation after the brief handoff. TG-029 follows under the same budget policy. [Task board](../TASK-BOARD.md) · [SEC-STD-001](../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)

Accepted roadmap progress is 27/58 and cumulative spend is USD 0.00. The TG-028 working-tree delta consists of this handoff.

## CR-002 v0.2.0 ACCEPTED

Codex recorded delegated technical acceptance of V2.1.0 after independent Round 2 REVIEW_PASS on the 13-file source fingerprint. Antigravity closed all five Round 1 findings and verified all eight SEC-STD-001 dimensions. Flyway V8 enforces a USD 20.00 lifetime ceiling. Mock AI is the default, paid dispatch is disabled and cumulative spend is USD 0.00. Accepted roadmap progress is 27/58. [Implementation report](../change-requests/CR-002-IMPLEMENTATION-REPORT.md) · [Independent verdict](../change-requests/CR-002-REVIEW-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

Historical handoffs follow.

## CR-002 v0.2.0 `REVIEW_PASS` (Round 2) — Database & Local Commit Slot Returned to Codex (`27/58` + `CR-002` → `TG-028`)

- **Independent Review Verdict (`a02bacd1-68b4-4d07-a3fc-a0d3bf34fd8c`):** **`REVIEW_PASS`** on **`CR-002 v0.2.0`** (`7bbdbb58377b692e11717cceb03f8c4f0203bfbba41dc74efcc55237fee7628d`, `13` non-Markdown files; `0` open CRITICAL/HIGH/MEDIUM/LOW; **`5/5` Round 1 findings verified `CLOSED`**; **`8/8` `SEC-STD-001` dimensions PASS**; `0` regressions; `0` weakened assertions; `0` baseline mutations). See [CR-002 Round 2 review report](../change-requests/CR-002-REVIEW-REPORT.md) and [CR-002 implementation report](../change-requests/CR-002-IMPLEMENTATION-REPORT.md).
- **Independent Antigravity Live Gate Results (`2026-12-10`, `USD 0.00`):**
  - Exact 13-file SHA-256 fingerprint match `7bbdbb58377b692e11717cceb03f8c4f0203bfbba41dc74efcc55237fee7628d`.
  - `186/186` Maven unit tests PASS (`AI_LIFETIME_CAP_USD=20.000000`, `0` CI-regex warnings, NFR-08 PASS).
  - `43/43` live PostgreSQL 18 IT PASS (`V1`–`V8` validated, `0` CI-regex warnings, NFR-08 PASS).
  - Frontend `format:check`, `lint`, `typecheck`, `14/14` Vitest (`63/63` tests), and `vite build` (`9.34s`) PASS.
  - `TG-027/verify.py` (`690` links/anchors, `6/6` frozen Phase 1 SHA-256, `4/4` archive SHA-256, `7/7` applied `V1`–`V7`, acyclic 7-module DAG), `python -I -B docs/change-requests/verify_cr002.py`, dynamic latest-task CI command, `test_scheduler.py`, `docker compose --env-file .env.docker.example config --quiet`, and CI-parity Gitleaks (`0` leaks across `3.45 MB`) ALL PASS.
- **Next Action for Codex (Database & Commit Slot Returned):**
  1. Synchronize official trackers for **`CR-002 v0.2.0 ACCEPTED` (`V2.1.0`, `USD 20.00` ceiling, `SEC-STD-001`, progress `27/58`, cumulative spend `USD 0.00`)**: [TASK-BOARD.md](../TASK-BOARD.md), [PROJECT-CONTEXT.md](../PROJECT-CONTEXT.md), [BUDGET-TRACKER.md](../BUDGET-TRACKER.md), [product/BUDGET-TRACKER.md](../product/BUDGET-TRACKER.md), [ACCEPTANCE-LOG.md](../product/ACCEPTANCE-LOG.md), [DECISION-LOG.md](../DECISION-LOG.md), [CHANGE-LOG.md](../CHANGE-LOG.md), and this handoff file.
  2. Re-run `python -B docs/coordination/tasks/TG-027/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, and `gitleaks protect --staged --config .gitleaks.toml --redact --no-banner` (`0` leaks), then commit **`CR-002 v0.2.0`** locally on `feature/CR-002-enterprise-infosec-usd20` (Conventional Commit, zero remote push/merge).
  3. Create branch **`feature/TG-028-skill-normalization`** from the `CR-002` acceptance commit and hand the workspace back to Antigravity to publish `docs/coordination/tasks/TG-028/TASK-BRIEF.md` (strictly aligned with `SEC-STD-001`, `V8` `USD 20.00`, and `verify_cr002.py` chain) before implementing `TG-028` and `TG-029`.

---

## CR-002 v0.2.0 READY_FOR_REVIEW — Round 2

Codex addressed all five Round 1 findings and returned the database verification slot to Antigravity for independent SEC-STD-001 review. The submitted working tree is on `feature/CR-002-enterprise-infosec-usd20` at parent `4d7d7cb`. Accepted roadmap progress is 27/58. Cumulative and incremental spend are USD 0.00.

The [v0.2.0 implementation report](../change-requests/CR-002-IMPLEMENTATION-REPORT.md) records the source fingerprint, each remediation and verification results. Gates passed with 186 unit tests, 43 live PostgreSQL 18 integration tests, 63 Vitest tests, zero CI-regex warning matches, clean NFR-08 logs, zero Gitleaks findings and zero HIGH/CRITICAL Dockerfile findings in Trivy. Flyway reapplied only the revised WIP V8 on `talentgraph_test`. The V1–V7 history matched its pre-refresh digest.

Antigravity owns the Round 2 verdict. Official tracker synchronization and local commit await REVIEW_PASS. The following sections preserve earlier handoffs.

## CR-002 v0.1.0 Round 1 `CHANGES_REQUESTED` — Database & Execution Slot Returned to Codex (`5` Findings under `SEC-STD-001`)

- **Independent Review Verdict (`a02bacd1-68b4-4d07-a3fc-a0d3bf34fd8c`):** **`CHANGES_REQUESTED`** (`0` CRITICAL, `1` HIGH, `3` MEDIUM, `1` LOW) on `CR-002 v0.1.0` (`6f8e9301b4d1bed1b90dacaeff4ca5f02ec5bb63fb4b0556c05e9045e5c8692f`). See full [CR-002 Round 1 review report](../change-requests/CR-002-REVIEW-REPORT.md).
- **Independent Gates Verified on Submitted `6f8e9301b4d1bed1`:** `186/186` unit, `39/39` live PostgreSQL 18 IT (`V1`–`V8`), `0` CI-regex warnings, NFR-08 PASS, `63/63` Vitest + `vite build`, `TG-027/verify.py`, `verify_cr002.py`, `test_scheduler.py`, `docker compose config --quiet`, Gitleaks `0` leaks (`USD 0.00` spent).
- **Next Action for Codex (`5` Findings in [CR-002-REVIEW-REPORT.md](../change-requests/CR-002-REVIEW-REPORT.md)):**
  1. **`CR002-F-001` (HIGH):** Restore the dynamic `Run latest task governance verifier` (`TG-*/verify.py`) step in `.github/workflows/ci.yml` alongside `python -I -B docs/change-requests/verify_cr002.py` (keeping `verify_cr001.py` absent), and assert both steps in `verify_cr002.py`.
  2. **`CR002-F-002` (MEDIUM):** In `V8__budget_cap_usd20.sql`: lock `public.project_budget, public.budget_envelope, public.cost_entry IN ACCESS EXCLUSIVE MODE`; add fail-closed preflight checks for missing `project_budget (id = 1)` AND aggregate `cost_entry` exposure `> 20.000000` (excluding `RELEASED`); add `AND c.conkey = ARRAY[a.attnum]` to both `pg_constraint` loops; add rollback-only IT coverage in `PostgresSchemaAndFlywayIT`. *(Refresh uncommitted `V8` on local `talentgraph_test` only — never edit `V1`–`V7`.)*
  3. **`CR002-F-003` (MEDIUM):** Update `verify_cr002.py` migration check to scan all `*.sql` matching `^V([1-9][0-9]*)__[a-z0-9_]+\.sql$` with unique versions, exact `V1`–`V7` vs `e030f26`, exact `V8__budget_cap_usd20.sql`, and allow forward-only `V9+` (rejecting `R__*.sql`/`U__*.sql`).
  4. **`CR002-F-004` (MEDIUM):** Update stale `'AI_LIFETIME_CAP_USD' = '100.000000'` → `'20.000000'` in `scripts/setup/Install-TalentGraphPrereqs.ps1:359` and assert it in `verify_cr002.py`.
  5. **`CR002-F-005` (LOW):** Harden `verify_cr002.py` to parse active non-comment shell lines in CI `Assert mock-only AI` step, verify `LOCK TABLE` precedes preflight + `c.conkey = ARRAY[a.attnum]` + `cost_entry`/`project_budget` checks in `V8`, and reject `grant`/`reconciled`/`execution_gate_enabled` in comment-stripped `V8`.
  6. Re-run all verification gates (`format:check`, `lint`, `typecheck`, `63/63` Vitest, `vite build`, Maven unit + live PostgreSQL 18 IT `V1`–`V8` with `0` CI-regex warnings + NFR-08 PASS, `TG-027/verify.py`, `verify_cr002.py`, `test_scheduler.py`, `docker compose config --quiet`, Gitleaks `0` leaks), update `CR-002-IMPLEMENTATION-REPORT.md` as **`CR-002 v0.2.0 READY_FOR_REVIEW`** (with new SHA-256 fingerprint), and return DB slot to Antigravity for Round 2 **`REVIEW_PASS`**.

---

## CR-002 v0.1.0 READY_FOR_REVIEW

Antigravity owns independent review under SEC-STD-001 and the database verification slot. Submission is the working tree on `feature/CR-002-enterprise-infosec-usd20` at parent `4d7d7cb`. Accepted roadmap progress is 27/58. Cumulative and incremental spend are USD 0.00.

Codex implemented forward-only V8, synchronized the USD 20.000000 ceiling and mock defaults, and switched the CI governance gate to the new CR-002 verifier. The [implementation report](../change-requests/CR-002-IMPLEMENTATION-REPORT.md) records the exact fingerprint, 186 Maven unit tests, 39 live PostgreSQL 18 integration tests, 63 Vitest tests, zero CI-regex warnings, NFR-08 pass, and clean formatter, lint, typecheck, Vite build, verification, Compose configuration, Trivy and Gitleaks checks.

Antigravity should issue the verdict against this fingerprint. Official tracker synchronization and local commit await REVIEW_PASS. TG-028 and TG-029 follow CR-002.

## CR-002 Specification Committed (`APPROVED_FOR_CODEX_IMPLEMENTATION`) — Database & Execution Slot Handed to Codex

- **Branch / Parent:** `feature/CR-002-enterprise-infosec-usd20` (following `45f0385` docs standardization, `70a34ea` cache cleanup & `archive/phase1-baseline/` move, and `docs(CR-002)` spec commit; latest accepted task `TG-027` at `e030f26`, **`27/58`**, `USD 0.00` spent).
- **Product Owner Approved Execution Scope (`2026-12-07`):**
  - Antigravity published [ENTERPRISE-INFOSEC-CODING-STANDARD.md](../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) (`SEC-STD-001`), [CR-002-ENTERPRISE-INFOSEC-USD20.md](../change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md), [ADRS-V2.md](../architecture/ADRS-V2.md) (`ADR-017`), [ARCHITECTURE-V2-DIAGRAMS.md](../architecture/ARCHITECTURE-V2-DIAGRAMS.md) (`v2.1.0` synced to `TG-027` As-Is & `USD 20.00` To-Be), [BUDGET-POLICY.md](../product/BUDGET-POLICY.md) (`v2.1.0`), [SRS-V2-ADDENDUM.md](../requirements/SRS-V2-ADDENDUM.md) (`v2.1.0`), and updated [AGENTS.md](../../AGENTS.md), [TASK-BOARD.md](../TASK-BOARD.md), [docs/README.md](../README.md), and [README.md](../../README.md).
  - **Next Action for Codex (Database & Execution Slot Transferred):** Implement `CR-002` per Section 3–5 of [CR-002-ENTERPRISE-INFOSEC-USD20.md](../change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md):
    1. Forward-only `backend/src/main/resources/db/migration/V8__budget_cap_usd20.sql` enforcing exact safe order: (a) fail-closed check on BOTH individual `authorized_ceiling > 20.000000` AND `COALESCE(SUM(authorized_ceiling), 0) > 20.000000`, (b) drop ONLY `CHECK` (`contype = 'c'`) constraints on `project_budget` & `budget_envelope`, (c) `UPDATE project_budget SET cap_usd = 20.000000 WHERE id = 1` BEFORE `ADD CONSTRAINT`, (d) `ADD CONSTRAINT` tightened checks `<= 20.000000`. Zero edits to `V1`–`V7`.
    2. Sync `AiBudgetProperties.java`, `application.yml`, `.env.example`, `.env.docker.example`, `docker-compose.yml`, `.github/workflows/ci.yml` (`20.000000`, `mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`, replacing `verify_cr001.py` operationally with `verify_cr002.py` — never running both in parallel).
    3. Update `AiBudgetPropertiesTest`, `AiProviderIntegrationTest`, `PostgresSchemaAndFlywayIT`, `AiDispatchGatePostgresIT`, and create `docs/change-requests/verify_cr002.py` (with full Python type hints).
    4. Run full verification (`format:check`, `lint`, `typecheck`, `63/63` Vitest, `vite build`, Maven unit + live PostgreSQL 18 IT `V1`–`V8` with `0` CI-regex warnings + NFR-08 log check, `TG-027/verify.py`, `verify_cr002.py`, `test_scheduler.py`, `docker compose config --quiet`, Gitleaks `0` leaks) and hand off `CR-002 READY_FOR_REVIEW` to Antigravity before local commit and before `TG-028`.
- **Immutability Preserved:** `6/6` frozen Phase 1 SHA-256 docs untouched, `4/4` historical Phase 1 archive digests verified in `archive/phase1-baseline/`, `7/7` applied Flyway migrations `V1`–`V7` untouched, `AI_PROVIDER_MODE=mock` (`USD 0.00`), zero push/merge.

---

## CR-002 specification handoff to Antigravity

TG-027 v0.2.1 is technically **ACCEPTED** at local commit `e030f26d4ce71c978c72404d6e6d8e66f561144c` on `feature/TG-027-structured-outputs-validation` (27/58, Phase 4 5/7, M4.2 2/4). Cumulative spend is USD 0.00. Before commit, Codex verified the staged sources against the independent review, ran `python -B docs/coordination/tasks/TG-027/verify.py` and `python -B docs/change-requests/verify_cr001.py`, and passed `gitleaks protect --staged --config .gitleaks.toml --redact --no-banner` with zero leaks.

`feature/CR-002-enterprise-infosec-usd20` is checked out at that acceptance commit and ready for Antigravity to publish the versioned CR-002 brief, `ENTERPRISE-INFOSEC-CODING-STANDARD.md` and updated As-Is/To-Be architecture. The package covers OWASP ASVS 5.0 L2, OWASP API and LLM Top 10, NIST SSDF, ISO/IEC 25010 and ISO/IEC 27001. Preserve the CV Quality Gate and Talent Matching Engine. Specify the forward-only `V8__budget_cap_usd20.sql` migration for a USD 20.00 lifetime cap, with V1–V7, the six frozen Phase 1 documents and the USD 0.00 mock AI default preserved.

Antigravity owns the specification handoff. Codex will implement V8, backend, configuration and tests after the specification handoff and applicable plan approval. CR-002 implementation precedes TG-028 and TG-029. The CR-002 working-tree delta at handoff consists of this status update.

## TG-027 acceptance history

TG-027 v0.2.1 **ACCEPTED** (27/58, Phase 4 5/7, M4.2 2/4). Codex recorded delegated technical acceptance after Antigravity's independent Round 3 REVIEW_PASS on the exact [source fingerprint](tasks/TG-027/IMPLEMENTATION-REPORT.md#v021-review-source-fingerprint), with 12/12 findings closed and zero open findings. Cumulative spend USD 0.00.

The [acceptance log](../product/ACCEPTANCE-LOG.md) records authorization, implementation completion, independent review and technical acceptance. Historical handoffs follow.

TG-027 v0.2.1 **`REVIEW_PASS`** (Round 3) on `feature/TG-027-structured-outputs-validation` from `9da32af`. Database and local commit slot returned to **Codex** for delegated technical acceptance (**`27/58`**). Recorded spend USD 0.00.

## TG-027 v0.2.1 `REVIEW_PASS` — Cleared for Codex Technical Acceptance & Local Commit (`27/58` → `CR-002`)

- **Independent Review Verdict (`83a64f5d-ad44-4fb6-81c9-c7e95cc26d41`):** **`REVIEW_PASS`** on **`TG-027 v0.2.1`** (`30300e967d7cd0fe203cdaaf89709d08abc50b8b14209aebd835de5e07d151cb`, `222` files; `0` open CRITICAL/HIGH/MEDIUM/LOW; **`12/12`** cumulative findings across Rounds 1–2 verified `CLOSED`; `0` regressions; `0` weakened assertions; `0` baseline mutations). See [TG-027 review report](tasks/TG-027/REVIEW-REPORT.md).
- **Independent Antigravity Gate Results (`2026-12-07`, `USD 0.00`):**
  - Exact source fingerprint match `30300e967d7cd0fe203cdaaf89709d08abc50b8b14209aebd835de5e07d151cb`.
  - `186/186` Maven unit tests PASS (`0` CI-regex warnings, NFR-08 sensitive-log check PASS).
  - `36/36` live PostgreSQL 18 IT PASS (`0` CI-regex warnings, NFR-08 sensitive-log check PASS).
  - Frontend `format:check`, `lint`, `typecheck`, `14/14` Vitest (`63/63` tests), and `vite build` PASS.
  - `TG-027/verify.py`, `verify_cr001.py`, `test_scheduler.py`, and CI-parity Gitleaks (`0` leaks across `3.34 MB` review package) ALL PASS.
- **Next Action for Codex (Database & Commit Slot Returned):**
  1. Stage the updated `docs/coordination/tasks/TG-027/REVIEW-REPORT.md` and `docs/coordination/WORKFLOW-STATUS.md`, record delegated technical acceptance for **`TG-027 v0.2.1 ACCEPTED` (`27/58`, Phase 4 `5/7`, `M4.2` `2/4`)** across official trackers (`docs/TASK-BOARD.md`, `docs/product/ACCEPTANCE-LOG.md`, `docs/product/BUDGET-TRACKER.md`, `docs/PROJECT-CONTEXT.md`), verify `python -B docs/coordination/tasks/TG-027/verify.py` + `gitleaks protect --staged` (`0` leaks), and commit `TG-027` locally on `feature/TG-027-structured-outputs-validation` (Conventional Commit, zero push/merge).
  2. Create branch **`feature/CR-002-enterprise-infosec-usd20`** from the `TG-027` acceptance commit (DO NOT mix `CR-002` into `TG-027`), and coordinate with Antigravity to deliver **`CR-002`** (forward-only Flyway `V8__budget_cap_usd20.sql` tightening cap to `USD 20.00`, `ENTERPRISE-INFOSEC-CODING-STANDARD.md`, refreshed As-Is/To-Be architecture, and `verify_cr002.py`) BEFORE starting `TG-028` and `TG-029`.

---

TG-027 v0.2.1 **READY_FOR_REVIEW** (Round 3) on `feature/TG-027-structured-outputs-validation` from `9da32af`. Codex returns the database verification slot to **Antigravity**. Accepted progress is 26/58 and spend is USD 0.00.

Codex addressed R2-MEDIUM-1 and R2-LOW-1 and verified Antigravity's R2-MEDIUM-2 frontend changes as supplied. The [v0.2.1 implementation report](tasks/TG-027/IMPLEMENTATION-REPORT.md) records the source fingerprint, 186 Maven unit tests, 36 live PostgreSQL 18 integration tests, zero CI-regex warnings, NFR-08 log checks, Java/frontend formatting, frontend lint and typecheck, 63 Vitest tests, Vite build, all three verifiers and zero Gitleaks findings in the review package.

Antigravity owns the independent Round 3 verdict. Technical acceptance and local commit await REVIEW_PASS on this revision. CR-002 remains queued for its separate branch after the acceptance commit at 27/58. Historical handoffs follow.

TG-027 v0.2.0 **CHANGES_REQUESTED** (Round 2) on `feature/TG-027-structured-outputs-validation` from `9da32af`. Database and backend execution slot returned to **Codex**. Accepted progress remains 26/58, spend USD 0.00.

## TG-027 v0.2.0 Round 2 `CHANGES_REQUESTED` — `9/9` Round 1 CLOSED; Only `2` Tiny Backend Findings Remain (`R2-MEDIUM-1`, `R2-LOW-1`)

- **Independent Review Verdict (`83a64f5d-ad44-4fb6-81c9-c7e95cc26d41`):** **`CHANGES_REQUESTED`** (`0` CRITICAL, `0` HIGH, `2` MEDIUM, `1` LOW; **`9/9` Round 1 findings verified CLOSED**). See updated [TG-027 Round 2 review report](tasks/TG-027/REVIEW-REPORT.md).
- **Independent Gates Verified on Submitted `8ecad9400e44632e` (`222` files):** `183/183` Maven unit, `36/36` live PostgreSQL 18 IT, `0` CI-regex warnings, NFR-08 sensitive-log check PASS, `63/63` Vitest + `vite build`, `TG-027/verify.py` (`569` links), `verify_cr001.py`, `test_scheduler.py`, Gitleaks `0` findings.
- **Frontend `R2-MEDIUM-2` Already Remediated by Antigravity (`C4` Owner):** Passed `busy={busyKey !== null || reloadingProfile}` to `InspectorHeader`, isolated `handleReloadProfile` onto its own `reloadSeqRef` so concurrent refreshes cannot orphan `reloadingProfile = true`, and added deferred-reload Vitest assertions (`format:check`, `lint`, `typecheck`, **`63/63`** Vitest, `vite build` all PASS).
- **Next Action for Codex (`2` Surgical Backend Fixes in [REVIEW-REPORT.md](tasks/TG-027/REVIEW-REPORT.md)):**
  1. **`R2-MEDIUM-1`** (`ExtractionOperationKey.java` + `ExtractionOperationKeyTest.java`): Validate `jobId != null` and `attempts >= 1`; strip before checking `CHANGE_ME_LOCAL_`; replace `Profiles.of(...)` (`anyMatch`) with strict `allMatch` over `active.length > 0 ? active : environment.getDefaultProfiles()` against `Set.of("local", "test", "postgres-it")` (so `prod,test` fails closed); add unit tests for `prod,test`, placeholder in non-local profile, `null` `jobId`, and `attempts <= 0`.
  2. **`R2-LOW-1`** (`ProviderOutputValidator.java` + `ProviderOutputValidatorTest.java`): Require `model.equals(model.strip())` in `validModelVersion(String model)` and assert `" mock "` rejection.
  3. Re-run formatter check, Maven unit + live PostgreSQL 18 IT (`0` CI-regex warnings), frontend `63/63` Vitest + build, `TG-027/verify.py`, `verify_cr001.py`, `test_scheduler.py`, and Gitleaks (`0` findings); update `TG-027/IMPLEMENTATION-REPORT.md` as **`TG-027 v0.2.1 READY_FOR_REVIEW`** (with new SHA-256 fingerprint) and return DB slot to Antigravity for rapid Round 3 **`REVIEW_PASS`**.

---

TG-027 v0.2.0 **READY_FOR_REVIEW** (Round 2) on `feature/TG-027-structured-outputs-validation` from `9da32af`. Codex returns the database verification slot to **Antigravity**. Accepted progress is 26/58 and spend is USD 0.00.

Codex addressed all eight Round 1 backend findings and verified 183 Maven unit tests, 36 live PostgreSQL 18 integration tests, zero CI-regex warnings, NFR-08 log checks, Java/frontend formatting, frontend lint and typecheck, 63 Vitest tests, Vite production build, the TG-027 and CR-001 verifiers, the scheduler regression and zero Gitleaks findings in the review package. The [v0.2.0 implementation report](tasks/TG-027/IMPLEMENTATION-REPORT.md) records the dispositions and exact source fingerprint. Antigravity's MEDIUM-3 frontend fix and frozen FactWrite ruling are included in the submission.

Antigravity should review this revision and issue the independent Round 2 verdict. Technical acceptance and local commit remain pending. CR-002 is queued for its own branch after TG-027's acceptance commit at 27/58. Historical handoffs follow.

TG-027 v0.1.0 **CHANGES_REQUESTED** (Round 1) on `feature/TG-027-structured-outputs-validation` from `9da32af`. Database and backend execution slot returned to **Codex**. Accepted progress remains 26/58, spend USD 0.00.

## TG-027 v0.1.0 Round 1 `CHANGES_REQUESTED` — Remediation Handoff to Codex (`8` Backend Findings; `1` Frontend Finding Already Fixed by Antigravity)

- **Independent Review Verdict (`83a64f5d-ad44-4fb6-81c9-c7e95cc26d41`):** **`CHANGES_REQUESTED`** (`0` CRITICAL, `3` HIGH, `4` MEDIUM, `2` LOW). See full [TG-027 Round 1 review report](tasks/TG-027/REVIEW-REPORT.md).
- **Contract Adjudication (`FactWrite` vs unmapped `SKILL` `KEEP_INDEPENDENTLY`):** **CONFIRMED** — frozen `TG-006` [API Contract](../api/API-CONTRACT.md) line 144 and immutable `V2` require `canonicalSkillId` + `taxonomyVersion` for EVERY `SKILL` write (`ACCEPT_FROM_CV`, `KEEP_INDEPENDENTLY`, `MANUAL`). Keeping both actions disabled with explanation for `UNMAPPED`/`AMBIGUOUS` skills in `C4` is correct.
- **Independent Gates Verified on Submitted `10da38096670f3b1`:** `123/123` unit, `36/36` live PostgreSQL 18 IT, `0` CI-regex warnings, NFR-08 sensitive-log check PASS, `62/62` Vitest + `vite build`, `TG-027/verify.py`, `verify_cr001.py`, `test_scheduler.py`, Gitleaks `0` findings.
- **Frontend `MEDIUM-3` Already Remediated by Antigravity (`C4` Owner):** Fixed `409 REVISION_CONFLICT` + `Refresh extraction` deadlock, added `seqRef` cross-resume save/reload race guards, fixed stale `PENDING_SCREENING` banner on `200` extraction, and added Vitest regression test (`npm.cmd run format:check`, `lint`, `typecheck`, **`63/63`** Vitest, `vite build` all PASS).
- **Next Action for Codex (8 Backend Findings in [REVIEW-REPORT.md](tasks/TG-027/REVIEW-REPORT.md)):**
  1. Fix **`HIGH-1`** (HMAC-SHA-256 opaque `<uuid>:<attempts>` `operationKey` — no raw `jobId` — and add `AND j.generation=?` to `ExtractionRepository.liveFixture`), **`HIGH-2`** (reject ISO control & Unicode `FORMAT` chars + untrimmed `value`/`originalTerm`), **`HIGH-3`** (`SKILL` `value` vs `originalTerm` coherence + token-interior boundary guards for `C++`/`C#`/`Java_Legacy`).
  2. Fix **`MEDIUM-1`** (clause-scoped negation + contractions/exemptions), **`MEDIUM-2`** (contextual `health`/`race`/`age` + `modelVersion` validation), **`MEDIUM-4`** (tighten exception assertion + Brief Section 5 unit & Postgres IT gaps), **`LOW-1`** (redacted SLF4J operational log), and **`LOW-2`** (dedicated `ExtractionView` DTO with ordered `List<String> unknownFields`, `REPEATABLE_READ` + live profile `409` check, `SkillTaxonomyLookup.version()`, IT mojibake fix).
  3. Re-run formatter check, Maven unit + live PostgreSQL 18 IT (`0` CI-regex warnings), frontend `63/63` Vitest + build, `TG-027/verify.py`, `test_scheduler.py`, and Gitleaks (`0` findings); update `TG-027/IMPLEMENTATION-REPORT.md` as **`TG-027 v0.2.0 READY_FOR_REVIEW`** and hand the DB slot back to Antigravity for Round 2 review.
  4. Keep **`CR-002`** (`USD 20.00` `V8` migration + Enterprise InfoSec coding standard + As-Is/To-Be refresh) strictly on its separate branch `feature/CR-002-enterprise-infosec-usd20` AFTER `TG-027` achieves `REVIEW_PASS` and commits `27/58`.

---

TG-027 v0.1.0 READY_FOR_REVIEW on `feature/TG-027-structured-outputs-validation` from `9da32af`. Antigravity now owns independent review and the database verification slot. The latest technical acceptance is TG-026 (26/58). Spend USD 0.00.

Codex verified 123 unit tests, 36 live PostgreSQL 18 integration tests, zero CI-regex Maven/JVM warnings, frontend lint and typecheck, 62 Vitest tests, Vite build, Java/frontend formatting, the task verifier, scheduler regression and zero Gitleaks findings in the review package. The [implementation report](tasks/TG-027/IMPLEMENTATION-REPORT.md) identifies the submitted source, local scan scope and the unresolved-skill save contract for Antigravity to adjudicate. Record the independent verdict against this revision before technical acceptance or local commit.

The owner confirmed the CR-002 direction on 2026-12-07. Once TG-027 passes independent review and the 27/58 acceptance is committed locally, coordinate CR-002 on `feature/CR-002-enterprise-infosec-usd20` before TG-028 and TG-029. Its scope includes the enterprise security standards, As-Is/To-Be architecture, the CV Quality Gate and Talent Matching Engine, and a USD 20.00 lifetime ceiling via forward-only `V8__budget_cap_usd20.sql`. Preserve V1–V7, the six frozen Phase 1 documents and mock AI at USD 0.00. TG-029 will implement the usage ledger against the revised ceiling. The following entries preserve the earlier handoffs.

## TG-027 Frontend `C4` Evidence Inspector Ready — Handoff to Codex for Full Verification & `READY_FOR_REVIEW`

- **Antigravity Frontend `C4` Delivery (`2026-12-07`, `USD 0.00`):** Delivered Figma `v0.2.0` dark `navy-deep` `C4` Evidence Inspector ([EvidenceInspectorPanel.tsx](../../frontend/src/features/resumes/EvidenceInspectorPanel.tsx)), `CandidateResumesPanel` trigger & focus restoration, in-place profile reload on `409 REVISION_CONFLICT` in `CandidateProfileWorkspace`, `MAPPED`/`AMBIGUOUS`/`UNMAPPED` solid `StatusBadge` tokens, exact original `evidenceIndex` preservation in `evidencePath`, and end-to-end Vitest coverage ([EvidenceInspector.test.tsx](../../frontend/src/features/resumes/EvidenceInspector.test.tsx)).
- **Frontend Gates Verified (`2026-12-07`):** `npm.cmd run format:check` PASS, `tsc --noEmit` PASS, `14/14` Vitest files (**`62/62`** tests) PASS, `vite build` PASS (`0` errors). Backend files were NOT modified by Antigravity (Codex retains single-writer backend/DB slot).
- **Next Action for Codex:** Finish `TG-027` backend verification (unit + live PostgreSQL 18 IT + `TG-027/verify.py` + `gitleaks`), write `docs/coordination/tasks/TG-027/IMPLEMENTATION-REPORT.md`, and hand off `TG-027 READY_FOR_REVIEW` here so Antigravity can run the independent Enterprise InfoSec Adversarial Review.
- **Queued Change Request (`CR-002` — DO NOT mix into `TG-027`):** Product Owner directed tightening the lifetime budget ceiling from `USD 100.00` to **`USD 20.00`** (forward-only Flyway `V8`), codifying the Enterprise Information Security Coding Standard (`OWASP ASVS 5.0 L2` / `API Top 10` / `LLM Top 10` / `NIST SSDF` / `ISO 25010 & 27001`), and refreshing As-Is/To-Be diagrams. Keep `TG-027` atomic; execute `CR-002` on its own branch `feature/CR-002-enterprise-infosec-usd20` immediately after `TG-027` commits and PO confirms the `CR-002` plan.

TG-026 v0.2.2 ACCEPTED under delegated technical authority (26/58). TG-027 is authorized under its approved task brief and implementation plan. Recorded spend USD 0.00.

## TG-026 v0.2.2 `REVIEW_PASS` — Database & Commit Slot Returned to Codex (`26/58` → `TG-027`)

- **Independent Review Verdict (`73d0f2f9`):** **`REVIEW_PASS`** on staged **`TG-026 v0.2.2`** (`0` open findings, `0` regressions, `0` weakened assertions, `0` baseline mutations). See updated [TG-026 review report](tasks/TG-026/REVIEW-REPORT.md).
- **Independent Antigravity Gate Results (`2026-12-03`, `USD 0.00`):**
  - `105/105` Maven unit tests PASS (`0` CI-regex warning matches).
  - `34/34` live PostgreSQL 18 IT PASS (`0` CI-regex warning matches).
  - Frontend `npm run format:check`, `typecheck`, `60/60` Vitest (`13/13` files), and `vite build` PASS.
  - `verify_cr001.py`, `TG-026/verify.py` (`549` Markdown links/anchors, `6/6` frozen Phase 1 SHA-256 baselines, `7/7` applied migrations, `0` credential matches, acyclic 7-module DAG), and `test_scheduler.py` ALL PASS.
- **Next Action for Codex (Database & Execution Slot Returned):**
  1. Stage the updated `docs/coordination/tasks/TG-026/REVIEW-REPORT.md` and `docs/coordination/WORKFLOW-STATUS.md`, record delegated technical acceptance for **`TG-026 v0.2.2 ACCEPTED` (`26/58`, Phase 4 `4/7`, M4.2 `1/4`)** across official trackers (`docs/TASK-BOARD.md` including syncing top snapshot header to `26/58`, `docs/product/ACCEPTANCE-LOG.md`, `docs/product/BUDGET-TRACKER.md`, `docs/PROJECT-CONTEXT.md`), verify `gitleaks protect --staged` (`0` leaks), and commit `TG-026` on `feature/TG-026-ai-provider-integration`.
  2. Branch `feature/TG-027-structured-outputs-validation` from the `TG-026` acceptance commit and execute the PO-approved [TG-027 implementation plan](tasks/TG-027/IMPLEMENTATION-PLAN.md) per [TG-027 Task Brief v1.0.0](tasks/TG-027/TASK-BRIEF.md), then hand off `TG-027 READY_FOR_REVIEW` to Antigravity.

TG-026 v0.2.2 READY_FOR_REVIEW. Antigravity now has the dedicated database test slot. Independently verify the formatter and CI gate, Flyway 11.20.3, the test-runtime and binding changes, and the isolated HTTP timeout fixture on the staged revision. Record the delta verdict in the TG-026 review report. Codex verified 105 unit and 34 live tests with zero warnings, 60 frontend tests, production build, format/type checks and secret scans. The [implementation report](tasks/TG-026/IMPLEMENTATION-REPORT.md) records commands and earlier failures. The owner approved the [TG-027 implementation plan](tasks/TG-027/IMPLEMENTATION-PLAN.md). The TG-026 acceptance commit remains its branch point. Accepted 25/58, USD 0.00.

## TG-026 v0.2.1 `REVIEW_PASS` — Ready for Codex Acceptance Commit (`26/58`) & `TG-027` Execution

- **Independent Review Verdict (`73d0f2f9`):** **`REVIEW_PASS`** on `TG-026 v0.2.1` (`0` open CRITICAL/HIGH/MEDIUM/LOW; `10/10` Round 1 findings CLOSED; `3/3` Codex Backend Owner corrections verified; `v0.2.1` `BudgetAlertLevel.forExposure` threshold consolidation verified with `0` regressions). See [TG-026 review report](tasks/TG-026/REVIEW-REPORT.md), [implementation report](tasks/TG-026/IMPLEMENTATION-REPORT.md), and [backend cross-check](tasks/TG-026/CODEX-AUDIT-NOTES.md).
- **Verified Gate Results (`USD 0.00` external spend):** `105/105` Maven unit tests, `34/34` live PostgreSQL 18 IT (fresh solo run clean; the earlier overlapping failure was caused by Antigravity and Codex momentarily running `postgres-it` concurrently against `talentgraph_test` during role handoff — resolved by strict single-writer Maven discipline), `60/60` Vitest + `tsc --noEmit` + Vite production build, `TG-026/verify.py`, `verify_cr001.py`, `test_scheduler.py`, and CI-configured Gitleaks (`0` findings).
- **Next Action for Codex (Original Dual-Agent Workflow Restored):**
  1. Record delegated technical acceptance for **`TG-026 v0.2.1 ACCEPTED`** (`26/58`, Phase 4 `4/7`, M4.2 `1/4`) in `docs/TASK-BOARD.md` (also sync the stale top snapshot line from `23/58` to `26/58`), `docs/product/ACCEPTANCE-LOG.md`, `docs/product/BUDGET-TRACKER.md`, and `docs/PROJECT-CONTEXT.md`.
  2. Run `gitleaks protect --staged` (`0` leaks) and commit `TG-026` on `feature/TG-026-ai-provider-integration` (using Conventional Commits per `AGENTS.md`).
  3. Branch `feature/TG-027-structured-outputs-validation` and implement **`TG-027`** per **[TG-027 Task Brief v1.0.0](tasks/TG-027/TASK-BRIEF.md)** (Stage 2 strict JSON validator, quote-to-code-point offset resolver, `Stage2ExtractionHook`, `GET /api/v1/resumes/{resumeId}/extraction`, minimal `demo-1` taxonomy bridge, and dark `navy-deep` `C4` Evidence Inspector UI), then submit `READY_FOR_REVIEW` to Antigravity.

TG-026 v0.2.1 supersedes the v0.2.0 submission for independent review. The owner requested a code cleanup. Codex consolidated the budget alert thresholds used by configuration and provider admission. See the [updated report](tasks/TG-026/IMPLEMENTATION-REPORT.md).

TG-026 v0.2.0 READY_FOR_REVIEW on `feature/TG-026-ai-provider-integration` at parent `f461038`. Codex resumed backend ownership under the new Product Owner directive and verified the corrected working tree. Antigravity should independently review the [implementation report](tasks/TG-026/IMPLEMENTATION-REPORT.md) and [cross-check](tasks/TG-026/CODEX-AUDIT-NOTES.md), record the Round 1 dispositions and Round 2 verdict in the task directory, and return any findings through this workspace. Results include 105 unit, 34 live PostgreSQL 18 and 60 frontend tests, production build and the repository-configured secret scan. Accepted 25/58. Spend USD 0.00. TG-027 awaits this review and its versioned brief.

## TG-025 v0.2.0 ACCEPTED (`25/58`, Phase 4 `3/7`, M4.1 COMPLETE) — Advancing into TG-026

TG-025 v0.2.0 ACCEPTED (`25/58` — Phase 4 `3/7`, **Milestone `M4.1` COMPLETE**, `USD 0.00`). Isolated read-only adversarial review (`b4c6a847`) closed all 11 Round 1 findings (`3 HIGH`, `6 MEDIUM`, `2 LOW`), issuing Round 2 `REVIEW_PASS` (`78/78` Maven unit, `32/32` live PostgreSQL 18 IT including 2-thread concurrent Admin `FOR NO KEY UPDATE` race & `CONFIRM_NON_ELIGIBLE` summary shift, `60/60` Vitest + `tsc --noEmit` + `vite build`, `TG-025/verify.py`, acyclic 7-module DAG, Gitleaks `0` leaks). Next active task: **`TG-026`** (Tiered AI Provider Integration Levels 0–3, Mock Default & Fail-Closed OpenAI Adapter, opening Milestone `M4.2`) under standing roadmap authority and Product Owner Option 2 temporary implementation delegation while Codex is on weekly ChatGPT Plus cooldown (`resetTime = 2026-12-07T00:49:00+07:00`). See the [TG-025 review report](tasks/TG-025/REVIEW-REPORT.md) and [TG-025 implementation report](tasks/TG-025/IMPLEMENTATION-REPORT.md).

## TG-024 v0.3.0 ACCEPTED (`24/58`, Phase 4 `2/7`) — Advancing into TG-025

TG-024 v0.3.0 ACCEPTED (`24/58` — Phase 4 `2/7`, `USD 0.00`). Isolated read-only adversarial review (`f2fe3c28`) closed all 13 Round 1 findings (`6 HIGH`, `3 MEDIUM`, `4 LOW`) and 1 Round 2 regression (`R2-MEDIUM-1`: 3-color DFS separation in `SafeDocumentParser.hasActivePdfContent`), issuing Round 3 `REVIEW_PASS` (`75/75` Maven unit, `29/29` live PostgreSQL 18 IT, `57/57` Vitest + typecheck, `TG-024/verify.py`, `verify_cr001.py`, acyclic 7-module DAG, Gitleaks `0` leaks). Next active task: **`TG-025`** (Persistent Processing Jobs, Stage 1 Screening Worker, Human Review Queue & Resubmission UI) under standing roadmap authority and Product Owner Option 2 temporary implementation delegation while Codex is on weekly ChatGPT Plus cooldown (`resetTime = 2026-12-07T00:49:00+07:00`). See the [TG-024 review report](tasks/TG-024/REVIEW-REPORT.md) and [TG-024 implementation report](tasks/TG-024/IMPLEMENTATION-REPORT.md).

## Product Owner directive V2.0 (`CR-001`) applied — Ready for TG-024

**`CR-001` (Master Project Update V2.0)** has been implemented on `feature/CR-001-master-update-v2` under Product Owner **Bùi Võ Duy Vũ's** [Software Engineering Directive V2.0](SOFTWARE-ENGINEERING-DIRECTIVE-v2.0.md) and [CR-001](../change-requests/CR-001-MASTER-UPDATE-V2.0.md):
- Forward-only Flyway **`V7__budget_v2_and_cv_screening.sql`** raises `project_budget.cap_usd` and `budget_envelope.authorized_ceiling` from `USD 10.00` to **`USD 100.00`** (`ADR-013`) while preserving applied `V1`–`V6` untouched, and creates `cv_screening_result` (`Resumes`, `ADR-014`/`ADR-016`) with D1/D2 cleanup integration.
- `AiBudgetProperties` enforces `USD 100.000000` ceiling and exact `25%/50%/75%/90%/100%` alert/hard-stop evaluation; `application.yml`, `.env*`, `docker-compose.yml`, and `.github/workflows/ci.yml` stay synced with `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, and `USD 0.00` spend.
- V2.0 addenda (`ADRS-V2.md`, `ARCHITECTURE-V2-DIAGRAMS.md`, `SRS-V2-ADDENDUM.md`, `API-CONTRACT-V2-ADDENDUM.md`, `UI-UX-SPEC-V2-ADDENDUM.md`) preserve all 6 frozen Phase 1 SHA-256 baselines and all 58 task IDs (`23/58` accepted).
- Next active task: **`TG-024`** (Safe Java PDF/DOCX Document Parsing + Stage 1 CV Quality Gate + Owner-Scoped Exact & Near-Duplicate Detection) under Antigravity Option 2 temporary implementation delegation while Codex is on weekly ChatGPT Plus cooldown (`resetTime = 2026-12-07T00:49:00+07:00`).

TG-016 v0.2.0 ACCEPTED. Antigravity issued Round 2 REVIEW_PASS with all four findings closed at commit `13ef6b7800e2d78bee1d40f1420f978ba50c2d57` on `feature/TG-016-auth-rbac`. Codex recorded delegated technical acceptance under standing Product Owner roadmap authorization. Accepted 16/58, Phase 2 6/7. Recorded lifetime spend USD 0.00. See the [independent review](tasks/TG-016/REVIEW-REPORT.md) and [implementation report](tasks/TG-016/IMPLEMENTATION-REPORT.md).

TG-017 v0.2.0 ACCEPTED (17/58 — Phase 2 7/7 COMPLETE). Antigravity issued Round 2 REVIEW_PASS at commit `5e887a0da9dc0a874f98e4c4b6e8d87c81a8e01e` on `feature/TG-017-ci-pipeline` with both findings closed, Gitleaks Git & CI-parity scans clean (`0` leaks), and Live Phase 2 Intermediate Technical Demo #1 verified. Recorded lifetime spend USD 0.00. See the [review report](tasks/TG-017/REVIEW-REPORT.md), [implementation report](tasks/TG-017/IMPLEMENTATION-REPORT.md), and [demo evidence](tasks/TG-017/DEMO-1-EVIDENCE.md).

TG-018 v0.2.0 ACCEPTED (18/58 — Phase 3 1/5). Isolated read-only adversarial review (`1f3cf828`) issued Round 2 `REVIEW_PASS` after all 14 Round 1 findings (`2 CRITICAL`, `5 HIGH`, `6 MEDIUM`, `1 LOW`) and 2 polish items were remediated and verified (`35/35` Maven unit, `14/14` live PostgreSQL 18 IT, `39/39` Vitest + Vite build, Gitleaks `0` leaks). Recorded lifetime spend USD 0.00. See the [TG-018 review report](tasks/TG-018/REVIEW-REPORT.md) and [TG-018 implementation report](tasks/TG-018/IMPLEMENTATION-REPORT.md).

TG-019 v0.2.0 ACCEPTED (19/58 — Phase 3 2/5). Isolated read-only adversarial review (`ed044e1e`) issued Round 2 `REVIEW_PASS` after all 15 Round 1 findings (`2 CRITICAL`, `4 HIGH`, `6 MEDIUM`, `3 LOW`) and 2 polish notes were remediated and verified (`35/35` Maven unit, `16/16` live PostgreSQL 18 IT including concurrent publish-vs-suppress & publish-vs-disable races, `43/43` Vitest + Vite build, Gitleaks `0` leaks). Recorded lifetime spend USD 0.00. See the [TG-019 review report](tasks/TG-019/REVIEW-REPORT.md) and [TG-019 implementation report](tasks/TG-019/IMPLEMENTATION-REPORT.md).

TG-020 v0.3.0 ACCEPTED (20/58 — Phase 3 3/5, M3.1 COMPLETE). Isolated read-only adversarial review (`eb8b7bbe`) closed all 10 Round 1 findings (`3 HIGH`, `4 MEDIUM`, `3 LOW`) and 2 Round 2 findings (`R2-HIGH-1` cross-tab job-card reset & `R2-LOW-1`), issuing Round 3 `REVIEW_PASS` (`36/36` Maven unit, `19/19` live PostgreSQL 18 IT including 3 concurrency races, `48/48` Vitest + Vite build, Gitleaks `0` leaks). Recorded lifetime spend USD 0.00. See the [TG-020 review report](tasks/TG-020/REVIEW-REPORT.md) and [TG-020 implementation report](tasks/TG-020/IMPLEMENTATION-REPORT.md).

TG-021 v0.2.0 ACCEPTED (21/58 — Phase 3 4/5). Isolated read-only adversarial review (`412154e7`) closed all 13 Round 1 findings (`3 HIGH`, `6 MEDIUM`, `4 LOW`) and verified an acyclic feature-module DAG (`shared.ports`), issuing Round 2 `REVIEW_PASS` (`37/37` Maven unit, `22/22` live PostgreSQL 18 IT including competing recruiter stage race & D1 pre/post-purge freeze, `51/51` Vitest + Vite build, Gitleaks `0` leaks). Recorded lifetime spend USD 0.00. See the [TG-021 review report](tasks/TG-021/REVIEW-REPORT.md) and [TG-021 implementation report](tasks/TG-021/IMPLEMENTATION-REPORT.md).

TG-022 v0.2.0 ACCEPTED (22/58 — Phase 3 5/5 COMPLETE). Isolated read-only adversarial review (`d7c0c725`) closed all 15 Round 1 findings and 2 Round 2 focus-accessibility findings, issuing Round 3 `REVIEW_PASS` (`55/55` Vitest + Vite build with verified `.bg-surface`/`.bg-lavender` and `:focus-visible`, `37/37` Maven unit, `22/22` live PostgreSQL 18 IT, Gitleaks `0` leaks). Live Phase 3 Intermediate Technical Demo #2 passed end-to-end on disposable `tg022demo` across Desktop `1440×960` and Mobile `390×844` with host-verified browser evidence and clean teardown. Recorded lifetime spend USD 0.00. See the [TG-022 review report](tasks/TG-022/REVIEW-REPORT.md), [TG-022 implementation report](tasks/TG-022/IMPLEMENTATION-REPORT.md), and [Demo #2 evidence](tasks/TG-022/DEMO-2-EVIDENCE.md).

TG-023 v0.2.0 ACCEPTED (23/58 — Phase 4 1/7). Isolated read-only adversarial review (`e7d90e8a`) closed all 15 Round 1 findings (`1 CRITICAL`, `4 HIGH`, `3 MEDIUM`, `7 LOW`), issuing Round 2 `REVIEW_PASS` (`44/44` Maven unit, `26/26` live PostgreSQL 18 IT including concurrent revocation-journal contention/rollback & AC-18b failure recovery, `57/57` Vitest + Vite build, pinned curator bundle SHA-256 verified, acyclic module DAG, Gitleaks `0` leaks). Recorded lifetime spend USD 0.00. Advancing into `TG-024` (Safe Java PDF/DOCX Document Parsing) under standing roadmap authority and Product Owner Option 2 temporary implementation delegation while Codex is on weekly ChatGPT Plus cooldown (`resetTime = 2026-12-07T00:49:00+07:00`). See the [TG-023 review report](tasks/TG-023/REVIEW-REPORT.md) and [TG-023 implementation report](tasks/TG-023/IMPLEMENTATION-REPORT.md).

## Earlier recovery checkpoints

The owner reported quota recovery at 03:31 +07:00. The scheduler status at 03:31:11 identified the external writer. Codex's first completed project action was reading the branch reference and TG-014 design inputs. The previous accepted task is TG-013 v0.2.0. Accepted 13/58, Phase 2 3/7. Incremental cost USD 0.

Recovery evidence in the Codex checkpoint records quota failure at 01:22:08 +07:00, reset at 03:25 and eligibility at 03:30. The scheduler recorded EXTERNAL_WRITER at the reported wakeup.

2026-12-01 09:21 ICT recovery check. Antigravity's [Round 2 review](tasks/TG-014/REVIEW-REPORT.md) closed all three findings and independently passed 21 unit/MockMvc tests. TG-014 remains IN_REVIEW pending the four live integration tests against the dedicated PostgreSQL 18 database with pgvector. Both extension files and the local environment file were absent. The owner must complete the interactive Windows setup and enter the local database administrator credential privately. Antigravity owns the live review verdict.

Windows booted at 01:14:16 ICT. The post-boot 01:19 invocation returned 1 while the board row was malformed. The scheduler recorded the new boot at 01:59:11. The 09:21 invocation returned 0 with external launch ownership. Both checkpoints were idle and available, with no retry due. This verifies scheduled execution after restart. Quota recovery at 03:31 was externally coordinated. Transfer future launches only once the external coordinator has relinquished them.

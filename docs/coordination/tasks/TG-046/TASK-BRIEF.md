# Task Brief — TG-046: Redis & Embedding Deduplication

- **Task ID:** `TG-046` (**`M7.1 Optimization` `3/4`**, **Phase 7 `3/8`**, overall `46/58` upon acceptance)
- **Brief Version:** `v1.0.0` (`2026-12-24`)
- **Author:** Antigravity (Technical Lead, Solution Architect & Independent `SEC-STD-001` Reviewer)
- **Execution Lead:** **Codex** (Senior Software Engineer — Private Redis Compose Service, Scoped HMAC-Keyed Redis Caching & Embedding Deduplication, Immediate Revocation/Mutation Invalidation, Reproducible `>= 60%` Duplicate-Embedding Reduction Proof, Unit + Host PG18 + Live Disposable Docker Redis ITs, `TG-046/verify.py`, Implementation Report, Vietnamese Interview Notes, Official Records & Local Git upon `REVIEW_PASS`)
- **Authority & Operating Mode:** Standing Product Owner roadmap authorization (`Full Autonomous Development — Final Acceptance Only`), standard Codex = Execution / Antigravity = Brief & Independent `SEC-STD-001` Reviewer workflow, [CR-002](../../../change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md), [SEC-STD-001](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md), and [AGENTS.md](../../../../AGENTS.md).
- **Predecessor & Branch:** `feature/TG-046-redis-embedding-dedup` branched from `TG-045 v0.2.1 ACCEPTED` commit `0bd66681f5844b31652d34d9b4300b68c7d04ca0` (`45/58` accepted; Phase 7 `2/8`, `M7.1` `2/4`; `V1`–`V9` applied; `USD 20.00` ceiling active).
- **Budget Guardrail:** Incremental spend **`USD 0.00`**; cumulative spend **`USD 0.00 / USD 20.00`** (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`, zero paid API calls).

---

## 1. Objective & Traceability

Add an isolated, fail-open **Redis scoped cache and embedding deduplication layer** for the `Discovery` module so repeated semantic/hybrid search queries and repeated canonical document embeddings eliminate redundant `EmbeddingProviderPort` calls while strictly enforcing tenant/authority isolation, `<= 15`-minute TTLs, immediate invalidation on revocation/mutation, and reproducible cost-comparison evidence:

- **Specification Traceability:**
  - [PRODUCT-ROADMAP.md](../../../product/PRODUCT-ROADMAP.md) (`M7.1 Optimization` · `TG-046`: *"Scoped cache, invalidation and cost comparison"*).
  - [PRD.md](../../../product/PRD.md) §8 (`PRD Duplicate embedding calls`: **`>= 60%` reduction versus uncached baseline** on a fixed repeated-input workload; `FR-18` / `BR-11` deletion covers derived vectors and cache entries; *"No metrics can be presented as achieved before measurement"*).
  - [EVALUATION-REPORT.md](../../../evaluation/EVALUATION-REPORT.md) §1 & §7 (`TG-046` handoff: cold and warm repeated-input workload with scoped Redis cache keys, invalidation checks, and duplicate embedding calls versus uncached baseline, separating actual `USD 0.00` spend from modeled avoided spend).
  - [SECURITY-PRIVACY-DESIGN.md](../../../security/SECURITY-PRIVACY-DESIGN.md) (`TG-008`: scope cache by authority/revision, invalidate immediately on `DELETE_PROFILE`, `DELETE_RESUME`, `OPT_OUT_PROFILE`, `DISABLE_ACCOUNT`, `DISABLE_COMPANY`, `REVOKE_MEMBERSHIP`, TTL **`<= 15 minutes`**, zero raw bodies or personal labels).
  - [DATABASE-DESIGN.md](../../../architecture/DATABASE-DESIGN.md) (*"For an accepted deletion or opt-out, every serving path checks the current owning source before returning any cached projection."*).
  - [ENTERPRISE-INFOSEC-CODING-STANDARD.md](../../../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) (`SEC-STD-001`: private internal-only Redis, authenticated access, zero PII/CV text/raw query/`objectKey` in keys or values, safe JSON serialization with zero Java/default-typing deserialization, single `Cache-Control: no-store` on protected HTTP responses, `NFR-08` zero-warning redacted telemetry).

---

## 2. Architecture, Redis Isolation & Hard Security Invariants

### 2.1 Zero Flyway Migration (`V1`–`V9` Untouched Byte-for-Byte)
- Add **no** new Flyway migration (`V1`–`V9` remain 100% byte-identical vs `0bd66681f5844b31652d34d9b4300b68c7d04ca0`; never touch budget tables or `outbox_event`).

### 2.2 Private Ephemeral Redis Infrastructure (`docker-compose.yml`, `.env*.example`, `backend/pom.xml`, `application*.yml`)
- **Docker Compose (`docker-compose.yml`):**
  - Add service `redis` using exact pinned image **`redis:7.4.2-alpine`**, non-root **`user: redis`**, internal-only **`networks: [talentgraph-internal]`** (`internal: true`), **ZERO `ports`, ZERO `network_mode`, ZERO `privileged`**, ephemeral memory-only cache configuration (`--appendonly no`, `--save ""`, `--maxmemory 128mb`, `--maxmemory-policy allkeys-lru`, `--requirepass "$REDIS_PASSWORD"` — zero disk persistence of cached vectors/search results).
  - Authenticate via required environment variable `${REDIS_PASSWORD:?Set REDIS_PASSWORD}` in both `redis` and `backend` (never empty, never hardcoded).
  - Healthcheck via `REDISCLI_AUTH` (`REDISCLI_AUTH="$$REDIS_PASSWORD" redis-cli ping | grep -qx PONG`) so `redis-cli` never exposes the credential on the command line or emits CLI password warnings.
  - Wire `backend.depends_on.redis.condition: service_healthy` alongside existing `rabbitmq` and `postgres` dependencies (preserving all existing `TG-044` RabbitMQ isolation invariants!).
  - Pass `REDIS_ENABLED: "true"`, `REDIS_HOST: redis`, `REDIS_PORT: "6379"`, `REDIS_PASSWORD: ${REDIS_PASSWORD:?Set REDIS_PASSWORD}` to `backend`.
- **Environment Templates (`.env.example`, `.env.docker.example`):**
  - `.env.example`: `REDIS_ENABLED=false`, `REDIS_HOST=localhost`, `REDIS_PORT=6379`, `REDIS_PASSWORD=CHANGE_ME_LOCAL_REDIS_PASSWORD`, `CACHE_HMAC_KEY=CHANGE_ME_LOCAL_CACHE_HMAC_KEY`.
  - `.env.docker.example`: `REDIS_ENABLED=true`, `REDIS_HOST=redis`, `REDIS_PORT=6379`, `REDIS_PASSWORD=CHANGE_ME_LOCAL_REDIS_PASSWORD`, `CACHE_HMAC_KEY=CHANGE_ME_LOCAL_CACHE_HMAC_KEY`.
- **Dependencies & Profiles (`backend/pom.xml`, `application*.yml`):**
  - Add `org.springframework.boot:spring-boot-starter-data-redis` (Spring Boot `3.5.16` managed version, Lettuce client) to `backend/pom.xml` and update `<test.excludedGroups>postgres-it,rabbitmq-it,redis-it</test.excludedGroups>`.
  - Exclude BOTH `org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration` AND `org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration` in `spring.autoconfigure.exclude` inside `application.yml` and `application-test.yml` (alongside `RabbitAutoConfiguration`) so disabled-Redis runs never attempt connections or emit warnings.
  - Configure `app.cache.redis` in `application.yml` (and explicit `enabled: false` in `application-test.yml`; inherited disabled in `application-postgres-it.yml`, with zero `redis` credentials or `autoconfigure` overrides in YAML):
    - `enabled: ${REDIS_ENABLED:false}`
    - `host: ${REDIS_HOST:localhost}` (regex-validated hostname, matching `RabbitMqProperties`)
    - `port: ${REDIS_PORT:6379}` (`1..65535`)
    - `timeout-ms: 1000` (`50..5000`)
    - `query-embedding-ttl-seconds: 300` (`10..900`, hard ceiling `<= 15 minutes` per `TG-008`)
    - `document-embedding-ttl-seconds: 600` (`10..900`, hard ceiling `<= 15 minutes`)
    - `search-result-ttl-seconds: 60` (`5..900`, hard ceiling `<= 15 minutes`)
    - `max-entry-bytes: 32768` (`1024..65536`)
  - Configure `app.cache.hmac-key: ${CACHE_HMAC_KEY:}` (read via `RedisCacheProperties` / `Environment`; if blank in local/test, derive a per-JVM 256-bit `SecureRandom` key; if explicitly provided, reject blank/whitespace/`CHANGE_ME_*`/control-format-surrogate characters; `REDIS_PASSWORD` MUST be read exclusively from `Environment` when `app.cache.redis.enabled=true` and validated with the exact same strict credential checks as `RabbitMqProperties.credential(...)`).

### 2.3 Exact 7-Module Acyclic DAG & Scoped Cache Architecture
Keep all new Redis/cache classes strictly inside **`com.talentgraph.ai.discovery.cache`** (or `com.talentgraph.ai.discovery`), plus one cycle-free SPI interface **`com.talentgraph.ai.shared.ports.DiscoveryCacheInvalidationPort`** (zero business-module imports in `shared` — preserving `TG-026/verify.py`'s exact 7-module acyclic DAG!):

1. **Opaque Domain-Separated HMAC Keys (`RedisCacheKeyCodec` — ZERO Plaintext PII/Queries/IDs in Redis):**
   - Never place raw search query strings, CV text, emails, phone numbers, `objectKey`, or raw UUIDs in Redis keys!
   - Construct every key using domain-separated **HMAC-SHA256**:
     - **Query Embedding Cache (`qemb`):** `tg:v1:qemb:<scope_hmac>:<epoch>:<rev_seq>:<item_hmac>` where:
       - `scope_hmac` = HMAC(`"scope:" + authorityScope`) (`CANDIDATE:<accountId>` or `COMPANY:<companyId>:<accountId>`),
       - `epoch` = Redis-backed scope epoch (or `0` before first bump),
       - `rev_seq` = PostgreSQL `revocation_cursor.last_sequence` read inside the caller's authorized DB snapshot (fail-closed instantaneous cutover on ANY revocation even if a Redis `INCR` were dropped!),
       - `item_hmac` = HMAC(`modelSpace + "\0" + dimensions + "\0" + normalizedRedactedQuery`).
       - Cached value = strictly validated vector payload (`<= maxEntryBytes`, re-validated via `EmbeddingVectorCodec` on read — zero raw query text).
     - **Document Embedding Deduplication Cache (`demb`):** `tg:v1:demb:<owner_scope_hmac>:<owner_epoch>:<rev_seq>:<item_hmac>` where:
       - `owner_scope_hmac` = HMAC(`"owner:" + ownerScope`) (`PROFILE:<profileId>` for candidate projections; `COMPANY:<companyId>` for company job projections — enabling zero-cost dedup across repeated/cloned company jobs and unchanged profile re-materialization with strict tenant isolation!),
       - `owner_epoch` = per-owner invalidation epoch,
       - `rev_seq` = PostgreSQL `revocation_cursor.last_sequence`,
       - `item_hmac` = HMAC(`modelSpace + "\0" + dimensions + "\0" + contentHash`).
       - Cached value = validated vector string (`<= maxEntryBytes`, re-validated via `EmbeddingVectorCodec`). Before persisting to PostgreSQL `embedding`, `EmbeddingMaterializationRepository.publish()` STILL acquires TG-005 owner `FOR SHARE` + `search_document FOR UPDATE` locks and re-verifies live eligibility, `source_revision`, `content_hash`, and `activeModel`!
     - **Scoped Discovery Search Result Cache (`srch`):** `tg:v1:srch:<scope_hmac>:<scope_epoch>:<corpus_epoch>:<rev_seq>:<request_hmac>` for authorized `GET /api/v1/search/jobs` and `GET /api/v1/companies/{companyId}/search/profiles` pages:
       - `corpus_epoch` = `jobs` or `profiles` corpus epoch bumped on every `DiscoveryProjectionPort` upsert/invalidation.
       - `request_hmac` = HMAC(route + mode + modelSpace + dimensions + canonical filters + cursor).
       - Cached value = strict Jackson JSON (`<= maxEntryBytes`, `FAIL_ON_UNKNOWN_PROPERTIES`, `FAIL_ON_TRAILING_TOKENS`, `STRICT_DUPLICATE_DETECTION`, zero default typing, zero `ObjectInputStream` / `JdkSerializationRedisSerializer`) storing ONLY redacted response items (`JobPublic` or `ProfileProjection` — zero CV text, contact info, or `objectKey`) + `nextCursor` + mode metadata.
       - **Mandatory Live-Authority & Owning-Source Re-Check (`DATABASE-DESIGN.md` L159):**
         - Every request MUST complete live DB authorization (`sessions.requireLive`, `hasLiveProfile` / `requireActiveCompanyMember`) and read current `revocation_cursor.last_sequence` BEFORE touching Redis.
         - On any `srch` cache hit, verify live owning-source eligibility in PostgreSQL for the returned target IDs (`job` published & company enabled & `cleared_content_revision = content_revision`; `profile` live & `discovery_opt_in` & `revoked_at IS NULL` & candidate account enabled) inside the read snapshot BEFORE returning the cached payload — falling back to a fresh DB query if any cached item is no longer eligible!
         - All protected HTTP search responses retain single `Cache-Control: no-store`.
         - Never cache unauthenticated errors, `401`/`403`/`404`/`409`/`422`/`503` responses, or `GATE_DENIED` / invalid embedding outcomes.

2. **Immediate Scoped Invalidation (`DiscoveryCacheInvalidationPort` — `SECURITY-PRIVACY-DESIGN.md` L80, L90–L96):**
   - Implement an unconditional `DiscoveryCacheInvalidationPort` bean (no-op when Redis is disabled; active Redis `AFTER_COMMIT` epoch-bumper / key-evictor when Redis is enabled — running strictly outside SQL locks with fail-open `LOG.info` on Redis errors).
   - Wire immediate invalidation on ALL mutation & revocation paths:
     - `DiscoveryProjectionPort.upsertProfileProjection` / `invalidateProfileProjection` -> invalidate `PROFILE:<profileId>` and `corpus:profiles`.
     - `DiscoveryProjectionPort.upsertJobProjection` / `invalidateJobProjection` / `invalidateJobProjections` -> invalidate affected `COMPANY:<companyId>` (or job scope) and `corpus:jobs`.
     - `DELETE_PROFILE`, `DELETE_RESUME`, `OPT_OUT_PROFILE` -> invalidate `PROFILE:<profileId>`, `CANDIDATE:<accountId>`, and `corpus:profiles`.
     - `DISABLE_ACCOUNT` -> invalidate `CANDIDATE:<accountId>`, recruiter scopes for that account, and `corpus:profiles`.
     - `DISABLE_COMPANY` -> invalidate `COMPANY:<companyId>` and `corpus:jobs`.
     - `REVOKE_MEMBERSHIP` -> invalidate `COMPANY:<companyId>:<accountId>`.
     - Startup / `LocalRevocationJournal` reconciliation replay -> trigger scoped invalidation (or epoch bump) before opening readiness!

3. **Fail-Open Behavior, Transaction Hygiene & `NFR-08` Zero-Warning Telemetry:**
   - Execute ALL Redis I/O strictly **outside** SQL write transactions (never hold PostgreSQL locks across Redis network calls; short read snapshots may read `revocation_cursor.last_sequence` before Redis I/O and verify live owning-source eligibility on hit).
   - Catch all Redis runtime/timeout/codec exceptions gracefully, fall back transparently to PostgreSQL / provider, and emit ONLY redacted `LOG.info("discovery_cache op={} status={}", ...)` telemetry (ZERO `LOG.warn`/`LOG.error`, ZERO credentials, ZERO raw queries/PII!).
   - Keep `DatabaseReadinessIndicator` (`/api/v1/ready`) unchanged so a temporary Redis outage degrades gracefully without failing readiness.

---

## 3. Required Deliverables, Tests & Governance Verifier

### Allowed Modifications
- `backend/pom.xml` (`spring-boot-starter-data-redis` + `redis-it` in `test.excludedGroups`)
- `docker-compose.yml`, `.env.example`, `.env.docker.example` (add isolated private `redis:7.4.2-alpine` service & `REDIS_*` / `CACHE_HMAC_KEY` templates while preserving all `TG-044` RabbitMQ isolation invariants!)
- `backend/src/main/resources/application.yml`, `application-test.yml` (add Redis auto-configuration exclusions & `app.cache.*` defaults; keep `application-postgres-it.yml` inheriting disabled Redis!)
- `backend/src/main/java/com/talentgraph/ai/shared/ports/DiscoveryCacheInvalidationPort.java` (new cycle-free SPI)
- `backend/src/main/java/com/talentgraph/ai/discovery/` (`cache/*`, `EmbeddingMaterializationService.java`, `EmbeddingMaterializationRepository.java`, `SemanticQueryEmbedding.java`, `KeywordSearchService.java`, `DiscoveryProjectionPort.java`)
- Minimal `DiscoveryCacheInvalidationPort` invalidation hook calls in `profiles/`, `recruitment/`, `resumes/`, `identity/` (or `LocalRevocationJournal` / `AccountModerationPort`) where `DISABLE_ACCOUNT`, `REVOKE_MEMBERSHIP`, `DISABLE_COMPANY`, `OPT_OUT_PROFILE`, `DELETE_RESUME`, `DELETE_PROFILE` commit — strictly preserving the acyclic 7-module DAG!
- `backend/src/test/java/com/talentgraph/ai/` (new unit tests + `@Tag("redis-it")` live Redis integration & cost-comparison suite)
- `.github/workflows/ci.yml` (keep `TG-045/verify.py --rabbitmq-it`; add `TG-046/verify.py --redis-it` with masked `TG_TEST_REDIS_PASSWORD` writing `redis.log`; update `NFR-08` check to cover all 4 logs: `unit.log`, `postgres.log`, `rabbitmq.log`, `redis.log`; add Trivy `TG046` Compose Rego policy alongside `TG044`)
- `docs/coordination/tasks/TG-046/` (`verify.py`, `IMPLEMENTATION-REPORT.md`, `INTERVIEW-NOTES.md`), plus handoff updates in `docs/TASK-BOARD.md` and `docs/coordination/WORKFLOW-STATUS.md`

### Strictly Immutable Baselines (`0` Changes vs `0bd66681f5844b31652d34d9b4300b68c7d04ca0`)
- **Flyway `V1`–`V9` (100% byte-identical — zero `V10`)**
- **6 frozen Phase 1 docs**, **4 Phase 1 archives**, **`TG-044/verify.py`**, **`TG-045/verify.py`**
- **`eval/`**, **`fixtures/synthetic/`**, **`docs/evaluation/EVALUATION-REPORT.md`**, **`frontend/`**, **`demo-1.json`**, **`mvp-1.json`**, **`RoutePolicy.java`**, **`IdentitySecurity.java`**, **`MatchingEngine.java`**, **`ProcessingJobScheduler.java`**, **`DatabaseReadinessIndicator.java`**

### Required Tests, Live Proofs & Cost Comparison (`USD 0.00 / USD 20.00`)
1. **Unit Tests (`mvn.cmd -o -B test`, Redis disabled):**
   - `RedisCachePropertiesTest`: boundary validation (`timeoutMs`, all TTLs `<= 900`, `maxEntryBytes`, hostname/port, strict credential validation rejecting blank/whitespace/`CHANGE_ME_*`/control/format/surrogate chars).
   - `ScopedDiscoveryCacheTest`: HMAC key opacity (zero plaintext query/email/UUID/CV text in keys or values), scope/epoch/`rev_seq`/model/dimension key separation, strict JSON codec rejecting unknown fields/trailing tokens/oversized entries/corrupt vectors, fail-open fallback on Redis exceptions/timeouts, zero `WARN`/`ERROR` logs.
   - `EmbeddingDeduplicationTest`: document & query cache hit/miss paths, vector re-validation on read, no caching of failed/`GATE_DENIED`/invalid responses, preservation of mock-only query embedding guard.
2. **Host PostgreSQL 18 ITs (`-Dgroups=postgres-it`, Redis disabled):**
   - All `122+` host PG18 ITs pass in one uninterrupted run with `0` warnings, `0` leaks, and `0` Redis connections (`V1`–`V9` intact).
3. **Live Disposable Docker Redis + PG18 ITs (`@Tag("redis-it")` via `TG-046/verify.py --redis-it`, `pgvector/pgvector:pg18` + `redis:7.4.2-alpine` + `maven:3.9-eclipse-temurin-21`, internal network, `0` host ports, `UID 1000`, `HOME=/tmp`, clean teardown verified empty):**
   - **Scoped Search & Query Embedding Caching + Redis Key Inspection:** Repeated semantic/hybrid searches hit Redis (`qemb` + `srch`); cross-authority isolation verified (Candidate B / Company B cannot hit Candidate A / Company A keys); direct live Redis `KEYS *` & `TTL` inspection proves zero plaintext queries/PII/`objectKey` in keys or values and every key has `0 < TTL <= 900`.
   - **Document Embedding Deduplication:** Repeated/cloned company job projections and unchanged profile re-materialization hit owner-scoped `demb` cache (`0` redundant provider calls), while distinct companies or different `modelSpace`/`dimensions` do not collide.
   - **Immediate Invalidation Across All 6 `TG-008` Paths:** Verify `OPT_OUT_PROFILE`, `DELETE_RESUME`, `DELETE_PROFILE`, job edit/close, `DISABLE_COMPANY`, `DISABLE_ACCOUNT`, and `REVOKE_MEMBERSHIP` immediately prevent stale search or embedding hits (`401`/`403`/excluded immediately, even if an earlier cached entry existed).
   - **Graceful Fail-Open on Redis Outage & Corrupt Payload:** Unreachable Redis endpoint and injected corrupt/oversized Redis value both fall back cleanly to PostgreSQL / mock provider (`200 OK`, `/api/v1/ready` remains `200`, `0` `WARN` logs).
   - **Fixed Repeated-Input Cost & Deduplication Comparison (`PRD >= 60%` Target):** Execute the identical deterministic repeated-input workload (cold + warm repeated semantic/hybrid queries + repeated company job projections + repeated profile re-materialization) in both uncached baseline mode (`enabled=false` or bypassed) and scoped Redis enabled mode (`enabled=true`):
     - Assert identical ranked outputs (`0` ranking drift);
     - Assert **duplicate embedding call reduction `>= 60.0%`** (`(baselineCalls - cachedCalls) / baselineCalls >= 0.60`);
     - Assert `actual_settled == USD 0.000000` in `cost_entry`;
     - Record exact measured counts (`baselineCalls`, `cachedCalls`, `reductionPct`, `cacheHits`, `cacheMisses`, modeled avoided token/USD estimate explicitly labeled **modeled / non-billed**, and actual spend `USD 0.00`) in `TG-046/IMPLEMENTATION-REPORT.md`.
4. **Governance Verifier (`docs/coordination/tasks/TG-046/verify.py` — ASCII-only):**
   - Chains **`docs/change-requests/verify_cr002.py`** directly.
   - Verifies all immutable baselines (`V1`–`V9` byte-identical, `TG-044/verify.py` & `TG-045/verify.py` untouched, 6 Phase 1 docs, 4 archives, `frontend/`, `eval/`, `fixtures/synthetic/`, protected Java files & taxonomies).
   - Verifies BOTH RabbitMQ and Redis isolation in `docker-compose.yml` and `.env*.example`, recursive full-tree YAML validation across `application.yml`, `application-test.yml`, and `application-postgres-it.yml` (enforcing Redis auto-config exclusions, `TTL <= 900`, disabled defaults, zero hardcoded credentials or dotted overrides), safe codec/no-Java-serialization/no-`LOG.warn` checks in `discovery/cache`, and `.github/workflows/ci.yml` (`--rabbitmq-it`, `--redis-it`, 4-log `NFR-08`, `TG044` + `TG046` Trivy Rego).
   - Provides `--redis-it` opt-in disposable Docker gate with race-safe `cleanup()` verifying `0` residual containers and networks, `0` host ports, `0` warnings, and `0` leaks.
5. **All Required Gates (`USD 0.00 / USD 20.00`):**
   - `mvn.cmd -o -B test` (`0` warnings, `NFR-08` PASS)
   - `mvn.cmd -o -B test -Dgroups=postgres-it -Dtest.excludedGroups=` (`0` warnings, `0` leaks, single uninterrupted run)
   - `python -I -B docs/coordination/tasks/TG-045/verify.py --rabbitmq-it` (`12/12`, verifying zero regression on RabbitMQ + Outbox)
   - `python -I -B docs/coordination/tasks/TG-046/verify.py --redis-it` (`0` host ports, `0` warnings, `0` leaks, `>= 60%` dedup reduction verified, `0` leftover containers/networks)
   - Frontend `npm.cmd run format:check` (incl. Java Prettier), `lint`, `typecheck`, `test` (`75/75`), `build`
   - `docker compose --env-file .env.docker.example config --quiet` + Trivy `0.76.2` on both Dockerfiles + `TG044` & `TG046` Compose Rego policies (`0` HIGH/CRITICAL)
   - `TG-046/verify.py`, dynamic CI latest verifier selector (resolves `TG-046/verify.py`), `verify_cr002.py`, `test_scheduler.py`, `git diff --check`, and CI-parity Gitleaks (`0` leaks).

---

## 4. Acceptance Protocol & Handoff

1. **Plan First (`AGENTS.md` L10):** Codex reads this brief, inspects target files, and presents a concise `TG-046` implementation plan (listing exact files, Redis key/TTL/invalidation design, DAG impact, and live cost-comparison workload) in [WORKFLOW-STATUS.md](../../WORKFLOW-STATUS.md) for Antigravity approval before editing code.
2. **Deliver & Verify (`v0.1.0 READY_FOR_REVIEW`):** Codex implements the approved plan, passes all gates above, records exact canonical non-Markdown `raw_digest` SHA-256 and measured cold/warm deduplication metrics in `docs/coordination/tasks/TG-046/IMPLEMENTATION-REPORT.md`, writes Vietnamese `INTERVIEW-NOTES.md`, updates `TASK-BOARD.md` (`READY_FOR_REVIEW`) and `WORKFLOW-STATUS.md` (returning execution & DB slots to Antigravity), and leaves changes uncommitted for Antigravity's independent `SEC-STD-001` audit.
3. **Commit & Next Task:** Local commit (`46/58` ACCEPTED, Phase 7 `3/8`, `M7.1` `3/4`) follows Antigravity `REVIEW_PASS`, then checkout `feature/TG-047-db-vector-index-optimization`.

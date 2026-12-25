# TalentGraph AI

Synthetic-data AI recruitment platform built as a **7-module Java 21 / Spring Boot 3.5 Modular Monolith** with a **Two-Stage CV Screening Pipeline** (deterministic CV Quality Gate followed by structured extraction and matching), PostgreSQL 18 + `pgvector` hybrid retrieval, transactional RabbitMQ outbox delivery, Redis caching and distributed rate limiting, and a React + TypeScript SPA.

AI execution defaults to local mock mode (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`) backed by an atomic PostgreSQL budget ledger capped at **USD 20.00** (recorded spend: **USD 0.00 / USD 20.00**). All fixtures, evaluations, and benchmarks use synthetic data only.

---

## Core Architecture & Engineering Controls

- **7-Module Modular Monolith (`backend/`):** `identity`, `profiles`, `recruitment`, `resumes`, `discovery`, `administration`, and `aiusage`, coordinated through a shared SPI layer (`shared`). An automated verifier enforces an acyclic module dependency graph with zero circular references and zero cross-module table writes.
- **Database & Retrieval (`PostgreSQL 18 + pgvector 0.8.7 + pg_trgm 1.6`, Flyway `V1`–`V10`):**
  - Hybrid search combines PostgreSQL Full-Text Search (`simple` configuration + `ts_rank_cd`), `pgvector` cosine distance (`<=>`), and exact-rational Reciprocal Rank Fusion (`1/(60+rank)`).
  - Forward-only `V10` adds a partial HNSW index (`embedding_vec_hnsw_1536`, `m=16, ef_construction=64`, `WHERE dimensions = 1536`) queried with `SET LOCAL hnsw.iterative_scan = strict_order` on page 1 (`after == null`), while preserving deterministic exact scans on deep cursor continuation (`after != null`).
  - Additional indexes include `(model_version, dimensions, content_hash) INCLUDE (document_id)` for embedding reuse, GIN on `search_document.canonical_skill_ids`, `gin_trgm_ops` on `lower(location)`, partial B-tree indexes on redacted audit logs, and a single-SQL `COUNT(*) FILTER (...)` pipeline screening summary aggregate.
- **Async Processing & Outbox Reliability:** Resume processing writes an atomic transactional outbox row (`V9`, `outbox_event`) in the same SQL transaction as job creation, relayed via `FOR UPDATE SKIP LOCKED` leased polling with generation fencing and bounded retry/DLQ routing on RabbitMQ `4.4.2-alpine`.
- **Caching & Embedding Deduplication:** Private ephemeral Redis `7.4.2-alpine` (`--appendonly no`, `128 MB`, `allkeys-lru`, internal network only) stores HMAC-keyed, AES-GCM-encrypted search pages and reusable embeddings, revalidating live PostgreSQL authorization, `revocation_cursor`, and eligibility on every cache hit.
- **Security Hardening:**
  - Ed25519 JWT access tokens + rotating `HttpOnly` / `SameSite=Strict` refresh cookies, Argon2id password hashing, and 3-layer authorization (Role + Resource Ownership + Company Membership).
  - Distributed atomic Lua token-bucket rate limiting in Redis (keeping `auth 10/min`, `login 5/min`, `anonymous 120/min`, `account 120/min`, `upload 3/min`) with bounded per-instance fallback (`16,384` buckets, `10m` idle expiry) during Redis outages.
  - Explicit trusted-proxy CIDR resolution (`app.security.trusted-proxies`, fail-closed empty default) parsing all `X-Forwarded-For` header values right-to-left, rejecting ambiguous or comma-separated `X-Forwarded-Proto` headers, and keeping internal `/api/v1/health` and `/api/v1/ready` exemptions strictly on direct loopback.
  - Response security headers on backend and Nginx (`X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, `Permissions-Policy`, TLS-only `Strict-Transport-Security: max-age=31536000`, strict `Content-Security-Policy: default-src 'none'` on `/api/*` and SPA CSP on `/`, deduplicated across the proxy boundary).
  - Stage 1 CV parser enforces magic-byte/extension parity, ZIP-bomb and XXE limits, bounded text/buffer/time ceilings, NFKC/zero-width normalization, and English/Vietnamese prompt-injection screening before Stage 2.

---

## Verified Measurements (Offline, Synthetic & Local Benchmark)

All metrics below were measured locally on synthetic data with `AI_PROVIDER_MODE=mock` (`USD 0.00` spend). They reflect local workstation or offline harness behavior rather than production SLAs.

### 1. Local Load Benchmark (`k6 v2.4.0`, Local Workstation)

- **Environment:** `4`-core / `8`-thread Intel i7-1185G7, `15.7 GiB` RAM, Windows + Docker Desktop (WSL2), JDK 21 (`-Xms256m -Xmx768m`), `pgvector/pgvector:pg18`, `redis:7.4.2-alpine`.
- **Dataset & Preparation:** `10,000` eligible synthetic profiles, `1,000` published/cleared jobs, `11,000` `1536`-dim unit embeddings, `200` applicants with Stage 1 screening results; `VACUUM ANALYZE` executed on all `12` tables prior to `EXPLAIN (ANALYZE, BUFFERS)` (`Index Scan using embedding_vec_hnsw_1536`) and `k6` measurement.
- **Rate-Limit Parity:** Production limits enforced live on Redis across `50` authenticated synthetic accounts (`40` candidates + `10` recruiters) via trusted loopback proxy during the ephemeral benchmark run; `application.yml` defaults remain unmodified.
- **Staged Non-Overlapping Results (`5` isolated `30s` stages after `10s` warmup; `1,723` requests, `0` HTTP `429`, `0` HTTP `5xx`, `0.00%` error rate):**

| Flow (Isolated `30s` Stage) | Target Rate | Completed | Dropped | p50 (ms) | p95 (ms) | p99 (ms) | 429 / 5xx |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `semantic_page1_hnsw` (`after == null`, HNSW, distinct uncached queries) | `8 req/s` (`480/min`) | `241` | `0` | `72.08` | `91.50` | `114.93` | `0 / 0` |
| `pipeline_screening_summary` (`COUNT(*) FILTER` over `200` applicants) | `20 req/s` (`1,200/min`) | `601` | `0` | `44.00` | `100.96` | `282.33` | `0 / 0` |
| `hybrid_page1_uncached` (FTS + HNSW `pool=100` + RRF, uncached) | `6 req/s` (`360/min`) | `181` | `0` | `122.35` | `298.81` | `459.94` | `0 / 0` |
| `hybrid_page1_cached` (warm Redis + live PG18 auth/revalidation) | `20 req/s` (`1,200/min`) | `597` | `0` | `87.72` | `300.00` | `532.50` | `0 / 0` |
| `semantic_page2_exact` (`after != null` exact scan, isolated from page 1) | `4 req/s` (`240/min`) | `103` | `19` | `362.88` | `7,879.10` | `8,519.03` | `0 / 0` |

See the full methodology, query plan, and limitations in the [Local Benchmark Report](docs/performance/TG-050-LOCAL-BENCHMARK.md).

### 2. Offline Evaluation & Live Local Cache Deduplication (Synthetic)

- **Redis Embedding Deduplication (live Docker Redis + PostgreSQL 18 synthetic workload):** Reduced mock embedding provider calls from `60` to `4` (`93.33%` reduction) with identical search rankings and `USD 0.00` spend.
- **Offline Evaluation Harness (`eval/`, held-out synthetic `10,000` profiles / `1,000` jobs / `300` CVs):**
  - Stage 1 CV Quality Gate avoided `40.00%` of modeled Stage 2 calls, blocked `14/14` held-out prompt-injection samples, and recorded `0/126` legitimate-CV false positives (two-sided 95% Clopper–Pearson upper bound `2.89%`).
  - Full offline BM25 + `eval-1` Hybrid RRF (`k=60`) reached Precision@10 `0.887500` vs. `0.081250` for the live-default mock embedding mirror (full breakdown in the [Offline Evaluation Report](docs/evaluation/EVALUATION-REPORT.md)).
- **Automated Test Suite (local execution):** `653` backend unit/MockMvc tests, `129` live PostgreSQL 18 integration tests, `12` live Docker RabbitMQ tests, `8` live Docker Redis cache tests, `5` live Docker Redis security/rate-limit tests, and `75` frontend Vitest tests.

---

## Known Architectural Trade-Offs and Limits

1. **Single PostgreSQL database shared across 7 modules:** Write ownership is separated by table per module and cross-module reads are read-only, without per-service database isolation.
2. **Runtime retrieval vs. offline evaluation algorithms:** Live runtime search uses PostgreSQL Full-Text Search (`simple` + `ts_rank_cd`), `pgvector` cosine distance, and RRF (`1/(60+rank)`). BM25 and TF-IDF retrievers run only inside the offline Python evaluation harness (`eval/`).
3. **Shared `embedding` table (`10:1` profile-to-job ratio) and `after != null` pagination:** Because profiles and jobs share one HNSW index, job-search HNSW traversal filters out non-job rows during graph walk. Deep semantic pagination (`after != null`) intentionally falls back to deterministic exact scan to avoid HNSW tie-skipping, causing CPU-bound tail latency under concurrent page-2 load (`p95 = 7,879.10 ms` at `4 req/s` on 4 cores).
4. **Fail-closed evidence highlighting on `normalizedText`:** Stage 2 extraction evidence offsets resolve against `normalizedText` Unicode code-point spans (not PDF bounding boxes); ambiguous or negated spans are rejected fail-closed.
5. **Process-level fallback state:** During a Redis outage, rate limiting falls back to per-JVM bounded in-memory buckets (`16,384` cap), and the paid-retry halt flag on uncertain provider settlement is JVM-scoped while durable `USD 20.00` budget caps and holds live in PostgreSQL.

---

## Repository Structure

```text
talentgraph-ai/
├── backend/                     Java 21 + Spring Boot 3.5.16 Modular Monolith (7 modules, Flyway V1–V10, JUnit + PG18/RabbitMQ/Redis IT)
├── frontend/                    React 18 + TypeScript 5.8 + Vite 6 + Tailwind CSS SPA (Vitest)
├── eval/                        Offline Python stdlib synthetic generator, skill taxonomy, labeled IR dataset, metrics & calibration
├── scripts/                     Local PostgreSQL init, Windows setup, and reproducible k6 benchmark harness -> scripts/README.md
├── infra/                       Nginx reverse proxy (security headers & API proxy) and Docker PostgreSQL bootstrap -> infra/README.md
├── docs/                        Architecture, ERD, API contract, security design, offline evaluation, and local benchmark reports -> docs/README.md
├── fixtures/                    Curated HMAC-signed synthetic PDF/DOCX fixtures (zero real CVs)
├── .github/workflows/           CI pipeline (formatting, governance, zero-warning NFR checks, Gitleaks, Trivy, live PG18/RabbitMQ/Redis IT)
├── docker-compose.yml           Local stack (PostgreSQL 18/pgvector, RabbitMQ 4.4.2, Redis 7.4.2, backend, Nginx SPA)
├── .env.example                 Placeholder-only local environment template (real .env is Git-ignored)
└── .env.docker.example          Placeholder-only Docker Compose environment template
```

### Documentation Entry Points

- [Documentation Portal](docs/README.md) · [System Architecture](docs/architecture/SYSTEM-ARCHITECTURE.md) · [Architecture Diagrams](docs/architecture/ARCHITECTURE-V2-DIAGRAMS.md) · [Database Design](docs/architecture/DATABASE-DESIGN.md) · [ADRs](docs/architecture/ADRS.md)
- [API Contract](docs/api/API-CONTRACT.md) · [AI Pipeline Design](docs/architecture/AI-PIPELINE-DESIGN.md) · [Security & Privacy Design](docs/security/SECURITY-PRIVACY-DESIGN.md) · [Budget Policy](docs/product/BUDGET-POLICY.md)
- [Offline Evaluation Report](docs/evaluation/EVALUATION-REPORT.md) · [Local Benchmark Report](docs/performance/TG-050-LOCAL-BENCHMARK.md) · [Infrastructure Guide](infra/README.md) · [Scripts Catalog](scripts/README.md) · [Contributing](CONTRIBUTING.md)

---

## Local Quick Start

### Local Docker Compose (`TG-015`)

With Docker Desktop running, copy `.env.docker.example` to a private git-ignored `.env.docker.local` and replace all `CHANGE_ME_LOCAL_*` placeholders with distinct local values (keep `talentgraph_app` and `talentgraph_migrator` role names and default mock AI flags):

```powershell
Copy-Item .env.docker.example .env.docker.local
docker compose --env-file .env.docker.local config --quiet
docker compose --env-file .env.docker.local up -d --build --wait
docker compose --env-file .env.docker.local ps
curl.exe -i http://127.0.0.1:5173/
curl.exe -i http://127.0.0.1:5173/api/v1/health
curl.exe -i http://127.0.0.1:5173/api/v1/ready
docker compose --env-file .env.docker.local down
```

Open `http://localhost:5173` while running. PostgreSQL 18 (`pgvector/pgvector:pg18`), RabbitMQ `4.4.2-alpine`, and Redis `7.4.2-alpine` stay on the private internal Docker network with no published host ports.

### Option 2: Native Windows PostgreSQL 18 + Java 21 + Vite

1. Bootstrap local roles and databases with `psql -X -U postgres -d postgres -f scripts/db/init-local-postgres.sql`.
2. Export `POSTGRES_PASSWORD`, `POSTGRES_ADMIN_PASSWORD`, and `JAVA_HOME` (JDK 21) in a private shell.
3. Start the backend from `backend/` with `mvn.cmd spring-boot:run`, and start the frontend from `frontend/` with `npm.cmd ci && npm.cmd run dev` (`http://localhost:5173` proxies `/api/` to `:8080`).

### Option 3: Reproduce Local `k6` Benchmark

Requires Docker, JDK 21, Maven, Python 3.12+, and `k6`:

```powershell
python -I -B scripts/benchmark/run_local_benchmark.py
```

### CI Pipeline

The [CI workflow](.github/workflows/ci.yml) runs formatting, governance/baseline verifiers, Gitleaks secret scanning, Java 21 unit and live PostgreSQL 18 / RabbitMQ / Redis integration suites with strict zero-warning log inspection, Node 22 frontend lint/typecheck/Vitest/build, and Compose + Trivy configuration checks.

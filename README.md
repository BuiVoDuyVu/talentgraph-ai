# TalentGraph AI

Synthetic-data AI recruitment MVP prototype implemented as a **7-module Java 21 / Spring Boot Modular Monolith** with a **Two-Stage CV Screening Pipeline** (`Stage 1: CV Quality Gate` -> `Stage 2: Talent Matching Engine`), keyword/semantic/hybrid retrieval, and explicit budget enforcement.

- **Accepted Roadmap Progress:** **`46/58` ACCEPTED** (`Phase 1` 10/10, `Phase 2` 7/7 + Demo #1, `Phase 3` 5/5 + Demo #2, `Phase 4` 7/7 + Demo #3, `Phase 5` 7/7 + Demo #4, `Phase 6` 7/7 Evaluation Gate, `Phase 7` 3/8 through `TG-046`).
- **Recorded Lifetime Spend:** **`USD 0.00 / USD 20.00`** (`AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`, empty `OPENAI_API_KEY`; see [budget policy](docs/product/BUDGET-POLICY.md) and [handoff status](docs/coordination/WORKFLOW-STATUS.md)).
- **Current Baseline State:** Flyway `V1`–`V9` on PostgreSQL 18 + `pgvector`, RabbitMQ `4.4.2-alpine` + transactional outbox (`V9`), private ephemeral Redis `7.4.2-alpine` scoped cache/deduplication, offline Python evaluation suite (`eval/`), and `SEC-STD-001` governance/CI checks.

---

## Known architectural trade-offs and limits

1. **Single PostgreSQL database shared across 7 modules:** All seven feature modules (`identity`, `profiles`, `recruitment`, `resumes`, `discovery`, `administration`, `aiusage`) persist to one PostgreSQL 18 database. Write ownership is separated by table per module; cross-module queries are read-only and never perform cross-table writes. No separate per-service database isolation exists in this monolith.
2. **Runtime retrieval vs. offline evaluation algorithms:** Live runtime search uses PostgreSQL Full-Text Search (`simple` text-search configuration + `ts_rank_cd`), `pgvector` cosine distance (`<=>`), and exact-rational Reciprocal Rank Fusion (`1/(60+rank)`). BM25 and TF-IDF retrievers run only inside the offline Python evaluation harness under `eval/` for benchmarking and calibration, not in the Java runtime.
3. **Fail-closed evidence highlighting on `normalizedText`:** Stage 2 extraction evidence offsets resolve against `normalizedText` Unicode code-point spans (never PDF bounding-box coordinates). Ambiguous duplicate spans or negated/masked matches are rejected fail-closed rather than guessed.
4. **Process-level paid-retry halt paired with durable DB budget gates:** The automatic paid-retry halt flag on uncertain provider settlement operates at the JVM process level (reset on process restart), while persistent budget ceilings (`USD 20.00`), reservations, and hard-stop accounting live durably in PostgreSQL (`project_budget`, `budget_envelope`, `cost_entry`).

---

## Repository structure

```text
F:\talentgraph-ai\
├── backend/                     Java 21 + Spring Boot 3.5.16 Modular Monolith (7 modules, Flyway V1–V9, JUnit & PostgreSQL/RabbitMQ/Redis IT)
├── frontend/                    React 18 + TypeScript 5.8 + Vite 6 + Tailwind CSS SPA (Figma v0.2.0, Vitest)
├── eval/                        Offline Python stdlib synthetic generator, eval-1 taxonomy, labeled dataset, IR metrics & calibration
├── docs/                        Master specs, architecture diagrams, security baselines, evaluation report, governance & task reports -> docs/README.md
│   ├── api/                     Frozen TG-006 API contract + V2.0 addendum
│   ├── architecture/            System architecture, V2.1 Mermaid catalog, ADRs, ERD, AI pipeline
│   ├── change-requests/         Versioned change requests (CR-001, CR-002) & automated verifiers
│   ├── coordination/            Agent handoff log, protocol, automation runbook, tasks/TG-XXX/, archive/
│   ├── design/                  Frozen UI/UX spec (Figma v0.2.0) + V2.0 addendum
│   ├── evaluation/              Phase 6 offline evaluation report
│   ├── product/                 PRD, MVP scope, 58-task roadmap, budget policy, acceptance log
│   ├── requirements/            SRS, V2.1 FR/NFR addendum, user stories, business rules, permission matrix
│   └── security/                Frozen security & privacy design + enterprise InfoSec standards
├── fixtures/                    Curated HMAC-signed synthetic PDF/DOCX fixtures (zero real CVs)
├── infra/                       Nginx reverse proxy & Docker PostgreSQL bootstrap -> infra/README.md
├── scripts/                     Local PostgreSQL init, Windows setup & scheduler automation -> scripts/README.md
├── .github/workflows/           CI quality, zero-warning, security, and Compose validation pipelines
├── docker-compose.yml           Local multi-container stack (PostgreSQL 18/pgvector, RabbitMQ, Redis, backend, Nginx SPA)
├── AGENTS.md                    Engineering standards & dual-agent operating agreement
├── CONTRIBUTING.md              Local branch, commit, and formatting conventions
├── .env.example                 Placeholder-only local environment template (real .env is Git-ignored)
├── .env.docker.example          Placeholder-only Docker Compose environment template
└── archive/phase1-baseline/     Pinned Phase 1 historical ZIP & TG-001 v0.2 snapshot (SHA-256 verified by CI)
```

Start browsing specifications at the **[Documentation Portal](docs/README.md)** or inspect live progress in the **[Task Board](docs/TASK-BOARD.md)** and **[Current Handoff](docs/coordination/WORKFLOW-STATUS.md)**.

---

## Engineering entry points

- **Portal & Trackers:** [Documentation Portal](docs/README.md) · [Task Board](docs/TASK-BOARD.md) · [Project Context](docs/PROJECT-CONTEXT.md) · [Interview Handbook](docs/INTERVIEW-HANDBOOK.md)
- **Infra & Scripts:** [Infrastructure Guide](infra/README.md) · [Scripts Catalog](scripts/README.md) · [Windows Setup](scripts/setup/README.md)
- **Product & Requirements:** [PRD](docs/product/PRD.md) · [CR-001](docs/change-requests/CR-001-MASTER-UPDATE-V2.0.md) · [CR-002](docs/change-requests/CR-002-ENTERPRISE-INFOSEC-USD20.md) · [SRS](docs/requirements/SRS.md) · [SRS V2.1 Addendum](docs/requirements/SRS-V2-ADDENDUM.md)
- **Architecture & Data:** [System Architecture](docs/architecture/SYSTEM-ARCHITECTURE.md) · [V2.1 Mermaid Diagrams](docs/architecture/ARCHITECTURE-V2-DIAGRAMS.md) · [Database Design](docs/architecture/DATABASE-DESIGN.md) · [AI Pipeline](docs/architecture/AI-PIPELINE-DESIGN.md) · [ADRs](docs/architecture/ADRS.md) & [ADRs V2](docs/architecture/ADRS-V2.md)
- **API, Security & UI:** [API Contract](docs/api/API-CONTRACT.md) & [V2.0 Addendum](docs/api/API-CONTRACT-V2-ADDENDUM.md) · [Security & Privacy Design](docs/security/SECURITY-PRIVACY-DESIGN.md) · [Enterprise InfoSec Coding Standard](docs/security/ENTERPRISE-INFOSEC-CODING-STANDARD.md) · [UI/UX Spec](docs/design/UI-UX-SPEC.md) & [V2.0 Addendum](docs/design/UI-UX-SPEC-V2-ADDENDUM.md)

Use synthetic fixtures exclusively. AI defaults to mock with paid dispatch disabled, and every paid experiment requires separate written Product Owner approval. See the [budget policy](docs/product/BUDGET-POLICY.md) and [contribution workflow](CONTRIBUTING.md).

---

## Local PostgreSQL 18 on Windows (`TG-014`)

Use the existing PostgreSQL 18 service with its matching `pgvector` extension. Select Java 21 through `JAVA_HOME`. In a private shell, supply `POSTGRES_ADMIN_PASSWORD` (migrator) and `POSTGRES_PASSWORD` (runtime). Bootstrap from the repository root with `psql -X -U postgres -d postgres -f scripts/db/init-local-postgres.sql`. On a previously initialized database, use the existing role passwords. Start the API from `backend/` with `mvn.cmd spring-boot:run`. From `frontend/`, run `npm.cmd ci` then `npm.cmd run dev`. Vite serves the SPA at `http://localhost:5173` and proxies API requests to port `8080`.

---

## Local Docker Compose (`TG-015`)

From the repository root with Docker Desktop's Linux engine running, create a private configuration once with `Copy-Item .env.docker.example .env.docker.local`. Replace the three password placeholders with distinct local values. Keep the supplied role names because Flyway `V5` grants runtime privileges to `talentgraph_app`. Use a fresh shell so exported host database variables do not override the Compose env file. Keep the file private and use synthetic data.

```powershell
docker compose --env-file .env.docker.local config --quiet
docker compose --env-file .env.docker.local up -d --build --wait
docker compose --env-file .env.docker.local ps
curl.exe -i http://127.0.0.1:5173/
curl.exe -i http://127.0.0.1:5173/api/v1/health
curl.exe -i http://127.0.0.1:5173/api/v1/ready
docker compose --env-file .env.docker.local down
```

While running, open `http://localhost:5173`. Expect SPA HTML and HTTP `200` with JSON status `UP` and `READY` on the two API probes. PostgreSQL 18 (`pgvector/pgvector:pg18`) uses its own volume and internal bridge (if upgrading an existing local PG16 volume, clear synthetic local volumes with `docker compose --env-file .env.docker.local down -v` before starting PG18). The Windows PostgreSQL service can keep port `5432`. Stop any host API/Vite processes on `8080`/`5173` or change `SERVER_PORT` and `FRONTEND_PORT` in the private Compose file and adjust the URLs. AI runs in mock mode with an empty provider key.

Postgres initializes roles only on a fresh data volume. Changing passwords in the env file alone does not rotate existing roles. Regular `down` retains all three volumes. For an authorized disposable review run only, `docker compose --env-file .env.docker.local down -v` deletes that project's database, private files, and journal.

---

## CI and Demo Evidence

The [CI workflow](.github/workflows/ci.yml) runs governance, formatting, zero-warning, and secret checks first, followed by Java 21 + live PostgreSQL `pgvector`, Node 22 frontend verification, and Compose + Trivy configuration checks. See [Demo #1 walkthrough](docs/coordination/tasks/TG-017/DEMO-1-EVIDENCE.md) and [Demo #2 walkthrough](docs/coordination/tasks/TG-022/DEMO-2-EVIDENCE.md) for verified synthetic role flows.

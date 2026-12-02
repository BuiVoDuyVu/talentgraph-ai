# TalentGraph AI

A synthetic-data, enterprise-oriented AI recruitment MVP prototype with a Two-Stage CV Screening Pipeline and explainable AI search. Phases 1–3 (`22/58`, including Live Demos #1–#2) and `TG-023` (`23/58`) are accepted; `CR-001` (Master Project Update V2.0) upgrades the budget cap and screening design before `TG-024`. See the [current handoff](docs/coordination/WORKFLOW-STATUS.md) and [CR-001](docs/change-requests/CR-001-MASTER-UPDATE-V2.0.md).

## Engineering entry points

The `docs/` directory contains the approved specifications and V2.0 addenda:

- [PRD](docs/product/PRD.md) & [CR-001 Master Update V2.0](docs/change-requests/CR-001-MASTER-UPDATE-V2.0.md)
- [SRS](docs/requirements/SRS.md) & [SRS V2.0 Addendum](docs/requirements/SRS-V2-ADDENDUM.md)
- [SYSTEM-ARCHITECTURE](docs/architecture/SYSTEM-ARCHITECTURE.md) & [V2.0 Mermaid Diagram Catalog](docs/architecture/ARCHITECTURE-V2-DIAGRAMS.md)
- [DATABASE-DESIGN](docs/architecture/DATABASE-DESIGN.md)
- [API-CONTRACT](docs/api/API-CONTRACT.md) & [API Contract V2.0 Addendum](docs/api/API-CONTRACT-V2-ADDENDUM.md)
- [AI-PIPELINE-DESIGN](docs/architecture/AI-PIPELINE-DESIGN.md)
- [SECURITY-PRIVACY-DESIGN](docs/security/SECURITY-PRIVACY-DESIGN.md)
- [ADRS](docs/architecture/ADRS.md) & [ADRS V2.0 Addendum](docs/architecture/ADRS-V2.md)
- [UI-UX-SPEC](docs/design/UI-UX-SPEC.md) & [UI-UX V2.0 Addendum](docs/design/UI-UX-SPEC-V2-ADDENDUM.md)

The [host inventory](docs/PROJECT-CONTEXT.md) records Java 21 through JAVA_HOME, Maven, Node.js and Git. On Windows use mvn.cmd and npm.cmd.

Use synthetic fixtures exclusively. AI defaults to mock with paid dispatch disabled. The hard lifetime ceiling is **USD 100.000000** (raised from USD 10.00 under Master Project Update V2.0; maximum limit, not a spending target; 25/50/75/90% alerts & 100% hard stop), and each paid use requires separate written approval. See the [budget policy](docs/product/BUDGET-POLICY.md) and [contribution workflow](CONTRIBUTING.md).

## Local PostgreSQL 18 on Windows (TG-014)

Use the existing PostgreSQL 18 service with its matching pgvector extension. Select Java 21 through `JAVA_HOME`. In a private shell, supply `POSTGRES_ADMIN_PASSWORD` (migrator) and `POSTGRES_PASSWORD` (runtime). Bootstrap from the repository root with `psql -X -U postgres -d postgres -f scripts/db/init-local-postgres.sql`. On a previously initialized database, use the existing role passwords. Start the API from `backend/` with `mvn.cmd spring-boot:run`. From `frontend/`, run `npm.cmd ci` then `npm.cmd run dev`. Vite serves the SPA at `http://localhost:5173` and proxies API requests to port 8080.

## Local Docker Compose (TG-015)

From the repository root with Docker Desktop's Linux engine running, create a private configuration once with `Copy-Item .env.docker.example .env.docker.local`. Replace the three password placeholders with distinct local values. Keep the supplied role names because Flyway V5 grants runtime privileges to `talentgraph_app`. Use a fresh shell so exported host database variables do not override the Compose env file. Keep the file private and use synthetic data.

```powershell
docker compose --env-file .env.docker.local config --quiet
docker compose --env-file .env.docker.local up -d --build --wait
docker compose --env-file .env.docker.local ps
curl.exe -i http://127.0.0.1:5173/
curl.exe -i http://127.0.0.1:5173/api/v1/health
curl.exe -i http://127.0.0.1:5173/api/v1/ready
docker compose --env-file .env.docker.local down
```

While running, open `http://localhost:5173`. Expect SPA HTML and HTTP 200 with JSON status `UP` and `READY` on the two API probes. PostgreSQL 16 with pgvector uses its own volume and internal bridge. The Windows PostgreSQL service can keep port 5432. Stop any host API/Vite processes on 8080/5173 or change `SERVER_PORT` and `FRONTEND_PORT` in the private Compose file and adjust the URLs. AI runs in mock mode with an empty provider key.

Postgres initializes roles only on a fresh data volume. Changing passwords in the env file alone does not rotate existing roles. If startup stalls, inspect service health and local logs privately. Regular `down` retains all three volumes. For an authorized disposable review run only, `docker compose --env-file .env.docker.local down -v` deletes that project's database, private files and journal.

## Phase 2 CI and demo gate

The [CI workflow](.github/workflows/ci.yml) runs governance and secret checks first. A passing mock-only guard releases three jobs for Java 21 and live PostgreSQL 16, Node 22 frontend verification, and Compose builds with Trivy configuration checks. The verifier requires Python 3.12+ and PyYAML 6.0.3. See the [Demo #1 walkthrough](docs/coordination/tasks/TG-017/DEMO-1-EVIDENCE.md) for the local synthetic account flow and required evidence before Phase 2 can close.

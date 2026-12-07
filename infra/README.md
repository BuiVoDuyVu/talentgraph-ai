# Infrastructure Configuration (`infra/`)

Container runtime and local bootstrap configuration used by [docker-compose.yml](../docker-compose.yml).

| Path | Responsibility |
|---|---|
| `nginx/default.conf` | Reverse proxy serving the built Vite SPA static assets and forwarding `/api/*` to the Spring Boot backend on the internal Docker bridge network. |
| `postgres/init-docker-postgres.sh` | First-boot PostgreSQL initialization script creating the `pgvector` extension, least-privilege runtime role (`talentgraph_app`), and Flyway migrator role (`talentgraph_migrator`). |

See [README.md](../README.md#local-docker-compose-tg-015) for the verified local Docker Compose startup and teardown sequence.

# TG-015 v0.3.0 — Local Docker Compose

**ACCEPTED · 2026-12-01 · Codex implementation**

Antigravity's [brief v1.0.1](TASK-BRIEF.md) covers M2.1 under standing roadmap authority. The implementation started from the TG-014 v0.2.0 acceptance checkpoint `159da2bb48fd5e3392cad35df41d6e70dfd86f3e`. The earlier review referenced the reviewed implementation commit. Dependencies TG-011 through TG-014 have technical acceptance. Accepted 15/58, Phase 2 5/7. Recorded incremental and lifetime spend USD 0.00.

## Implementation and failure behavior

- [Compose](../../../../docker-compose.yml) publishes two loopback ports on an application bridge. Only the API joins both that bridge and the isolated database network. TCP pg_isready waits for the final server, since the image uses a Unix socket during first initialization. API readiness gates the frontend.
- [Database bootstrap](../../../../infra/postgres/init-docker-postgres.sh) reads credentials privately via psql variables. One transaction installs vector, creates login roles, assigns ownership and restricts public grants. The migrator runs V1–V6. V5 owns application table grants. Persistent volumes retain state across normal shutdowns. A failed first initialization needs inspection before reuse because the entrypoint skips initialization on an existing data directory.
- [Backend image](../../../../backend/Dockerfile) runs the packaged application as talentgraph with private writable storage and journal mounts. [Frontend image](../../../../frontend/Dockerfile) uses the repository root context for the SPA and canonical [proxy configuration](../../../../infra/nginx/default.conf). Nginx runs as nginx, forwards API requests and applies response headers including on errors. No credentials are required during image builds.
- [Startup instructions](../../../../README.md) distinguish the native PostgreSQL 18 workflow from isolated Compose PostgreSQL 16. The root ignore rules restrict frontend build inputs, the backend has its own context exclusions, and the Git exception permits the placeholder template. Ports and named volumes suit one local stack. Multi-host persistence and scaling are outside M2.1.

## Round 1 findings and dispositions

The [Round 1 review](REVIEW-REPORT.md) requested two corrections on v0.1.0. Both are implemented for independent verification.

- **TG15-F-001 (MEDIUM).** The API location hides upstream Cache-Control, X-Content-Type-Options, X-Frame-Options and Referrer-Policy so Nginx supplies one value for each. The verifier checks all four directives inside that location.
- **TG15-F-002 (MEDIUM).** Nginx listens on unprivileged port 8080. Compose maps the loopback frontend port (default 5173) to 8080 and probes port 8080 inside the container. The verifier checks the listener, mapping, healthcheck and absence of service sysctls.

## Earlier verification plan for v0.1.0 and v0.2.0

From the repository root run `python -I -B docs/coordination/tasks/TG-015/verify.py`. Antigravity owns Java 21 `mvn.cmd -o test` in backend (21 expected), `npm.cmd test` in frontend (28 expected), Trivy and Gitleaks, and the live Compose run. Use an isolated disposable Compose project and private env file throughout. Verify config quietly, build and wait for all three healthy services, inspect V1–V6 and role grants, probe SPA fallback and headers plus health/ready through Nginx, then verify authorized disposable-volume cleanup. Keep expanded configuration and passwords out of evidence. Independent execution, review verdict and local Git commit are pending.

Round 1 independently passed Compose configuration validation, 21 backend tests, 28 frontend tests and the Dockerfile Trivy checks. The live stack gate awaits a refreshed Windows logon token and Docker Desktop Engine access.

## Observed static results for v0.1.0

Codex ran the isolated Python verifier from the repository root (exit 0). All six frozen and four historical digests matched, 381 local Markdown links and anchors resolved, and the credential-pattern and email scan found zero unexpected matches. All 58 board rows parsed, 14 distinct IDs were accepted, and the three TG-015 events matched. The installed JavaScript YAML parser decoded the three services and the escaped Postgres health command. A separate filesystem check resolved the build-context COPY sources. `git check-attr text eol -- infra/postgres/init-docker-postgres.sh` reported LF, and `git diff --check` exited 0. These checks cover repository inputs. Live container health, HTTP results, unit tests and vulnerability scans await Antigravity.

## Observed static results for v0.2.0

Codex ran `python -I -B docs/coordination/tasks/TG-015/verify.py` from the repository root. It exited 0. The revised Nginx and Compose checks and all five versioned events passed. All six frozen and four historical digests matched, 382 local Markdown links and anchors resolved, and the credential-pattern scan found zero unexpected matches. Board coverage was 58/58 with 14 distinct accepted tasks.

## Round 3 disposition and Round 4 handoff

Antigravity observed healthy PostgreSQL 16.16 with pgvector and a healthy Java 21 backend on v0.2.0. Flyway applied V1–V6 in 0.629s. The frontend exited when the nginx user tried to write /run/nginx.pid.

**TG15-F-003 (HIGH) — fix implemented, pending independent verification.** The runtime image now rewrites the active PID directive regardless of its original path and removes the superuser-only user directive. The build checks for the rewritten /tmp/nginx.pid directive before setting cache ownership and switching to the nginx user. A missing match stops the build. Antigravity owns the Round 4 rebuild and live Compose gates, including frontend health and HTTP probes.

## Observed static results for v0.3.0

Codex ran `python -I -B docs/coordination/tasks/TG-015/verify.py` from the repository root (exit 0). The runtime PID build guard, seven TG-015 events and existing Compose and Nginx checks passed. All six frozen and four historical digests matched, 382 local Markdown links and anchors resolved, and the credential-pattern scan returned zero matches. The board covered 58/58 tasks with 14 distinct accepted IDs.

## Delegated technical acceptance

Antigravity issued Round 4 REVIEW_PASS after all nine live Docker Compose gates passed, with zero open findings. Review commit `aa4e843e17d79954e62afe754f1785e7143fdf0a` on `feature/TG-015-docker-compose`. Codex recorded delegated technical acceptance under standing Product Owner roadmap authorization. See the [Round 4 review](REVIEW-REPORT.md) for runtime evidence.

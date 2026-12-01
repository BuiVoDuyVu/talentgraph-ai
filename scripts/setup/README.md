# TalentGraph AI — Local Prerequisites Setup Scripts

These scripts automate the Product Owner–approved (`2026-12-01`) free local toolchain setup while preserving Windows UAC, sandbox boundaries, existing PostgreSQL data, and zero-secret Git hygiene.

## What is already installed (no Administrator needed)
- **Official `pgvector v0.8.7` source** (`https://github.com/pgvector/pgvector`, verified commit `f37c13f68b57d2c3472b2214fbcff699d6d34876`) staged at `%LOCALAPPDATA%\TalentGraphAI\src\pgvector-v0.8.7`.
- **Gitleaks `8.30.1`** (MIT, `winget` SHA-256 verified) — Phase 7 (`TG-048`/`TG-054`) secret scanner.
- **Trivy `0.76.2`** (Apache-2.0, `winget` SHA-256 verified) — Phase 7 (`TG-048`/`TG-054`) vulnerability scanner.

## Safe PostgreSQL 18 superuser password reset (optional — if you need to reset `postgres`)
Run `scripts\setup\Reset-PostgresPassword.cmd` (triggers the standard Windows UAC prompt):
1. Verifies `postgresql-x64-18` service, `C:\Program Files\PostgreSQL\18\data`, and port `5432` without deleting or recreating any cluster.
2. Saves a byte-identical SHA-256-verified backup of `pg_hba.conf` to `%LOCALAPPDATA%\TalentGraphAI\backups\`.
3. Prompts twice via hidden PowerShell input (`Read-Host -AsSecureString`), temporarily enables loopback-only `trust` for `postgres`, updates the password with `scram-sha-256` via stdin, and **unconditionally restores exact original `pg_hba.conf` in `finally`** (verifying restored SHA-256 and rejecting unauthenticated login).
4. Verifies login with the new password and lists all preserved databases, then offers to chain straight into `Install-TalentGraphPrereqs.ps1` in the same Administrator window (no second UAC prompt and no password re-entry).

## Local prerequisites setup (PostgreSQL backup, `pgvector v0.8.7`, isolated DBs, `.env`, Docker Desktop, `k6`)
Run `scripts\setup\Run-Admin-Setup.cmd` (or press `Enter` at the end of `Reset-PostgresPassword.cmd`):
1. **PostgreSQL 18 cluster backup (`pg_dumpall`):** Saves a full cluster backup with user-only ACL to `%LOCALAPPDATA%\TalentGraphAI\backups\`.
2. **Official `pgvector v0.8.7` build for PostgreSQL 18.0:** Verifies commit `f37c13f68b57d2c3472b2214fbcff699d6d34876`, installs `Microsoft.VisualStudio.2022.BuildTools` (`VCTools`, official Microsoft signed installer via `winget`, `USD 0`) if `vcvars64.bat` is absent, compiles `vector.dll` via `nmake /F Makefile.win`, and installs into `C:\Program Files\PostgreSQL\18\`.
3. **Isolated TalentGraph AI databases & local `.env`:** Creates least-privilege roles (`talentgraph_migrator`, `talentgraph_app`) and isolated databases (`talentgraph_local`, `talentgraph_test`), enables `vector` + runs live cosine distance smoke test, and writes gitignored `F:\talentgraph-ai\.env` (restricted user-only ACL, `AI_PROVIDER_MODE=mock`, `AI_PAID_DISPATCH_ENABLED=false`).
4. **Docker Desktop Personal (`USD 0`, WSL2 backend) & Grafana `k6` (`USD 0`):** Installs via `winget` with SHA-256 verification.

# Repository Scripts (`scripts/`)

Operational, database bootstrap, Windows prerequisite, and local scheduler automation scripts.

| Subdirectory / File | Purpose |
|---|---|
| `automation/orchestrator.py` | Single-writer dual-agent local workflow coordinator (`status`, `tick`, `pause`, `resume`, `stop`). See [automation runbook](../docs/coordination/automation/README.md). |
| `automation/Install-Scheduler.ps1` | Registers the current-user Windows scheduled task `TalentGraph-Workflow`. |
| `automation/test_scheduler.py` | Isolated regression test suite verifying scheduler fences, backoff, crash recovery, and `TG-058` stop behavior. |
| `benchmark/run_local_benchmark.py` | Reproducible local `k6` benchmark harness (disposable PostgreSQL 18 + Redis 7.4.2, `10k/1k` synthetic seed, `VACUUM ANALYZE`, mock AI `USD 0.00`). |
| `benchmark/tg050_load_test.js` | Staged `k6` load script measuring cached/uncached Hybrid search, Page-1 HNSW Semantic search, single-SQL screening summary, and isolated Page-2 exact scan. |
| `db/init-local-postgres.sql` | Idempotent bootstrap script creating local PostgreSQL roles (`talentgraph_app`, `talentgraph_migrator`) and databases (`talentgraph_local`, `talentgraph_test`). |
| `setup/` | Windows local setup helpers (`Install-TalentGraphPrereqs.ps1`, `Reset-PostgresPassword.ps1`, `.cmd` launchers). See [setup guide](setup/README.md). |

All scripts must avoid hardcoded credentials and read local secrets strictly from private environment variables or git-ignored `.env` files.

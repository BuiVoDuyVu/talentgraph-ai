# CR-002 v0.2.0 implementation report — ACCEPTED

## Scope and baseline

Antigravity supplied the approved specification and the Enterprise Information Security Coding Standard. Codex implemented the technical delta on `feature/CR-002-enterprise-infosec-usd20` from clean specification commit `4d7d7cb`. The brief identifies `70a34ea` as the earlier branch baseline and `e030f26` as the TG-027 acceptance and migration comparison point. Accepted progress remains 27/58. Recorded cumulative and incremental spend are USD 0.00. [CR-002 specification](CR-002-ENTERPRISE-INFOSEC-USD20.md) · [SEC-STD-001](../security/ENTERPRISE-INFOSEC-CODING-STANDARD.md)

## v0.1.0 implementation and control evidence

| Area | Change |
|---|---|
| Forward-only migration | Flyway V8 takes both DDL locks in project-budget then envelope order. This keeps allocation writes from racing the preflight. V8 refuses an individual or aggregate envelope allocation above USD 20, drops only column-related CHECK constraints on the two catalog-selected tables, updates the singleton cap and then adds the two tighter checks. Flyway's PostgreSQL transaction rolls back a failed preflight. Reconciliation flags, historical rows and existing privileges are preserved. |
| Runtime budget and mock mode | Spring and the existing `AiDispatchGate` enforce the USD 20 maximum. Environment templates, Compose and CI default to mock mode, disabled paid dispatch and an empty API key. The existing gate reads its explicit empty Spring default from the environment and still honors external property precedence. No application code changes were needed in the dispatch gate. |
| Verification and CI | `verify_cr002.py` reuses the TG-027 verifier chain for the frozen baselines, archives, local links, credential patterns and module graph. It also checks V1–V7 bytes against `e030f26`, V8 order, synchronized defaults and the specification package. The explicit TG-027 predecessor avoids recursion when future task verifiers call CR-002. CI invokes the new verifier. The historical CR-001 verifier remains intact. |
| Regression coverage | Unit tests check exact alert boundaries at USD 5, 10, 15, 18 and 20, a lower configured cap and rejection of invalid precision and excess cap. PostgreSQL tests cover the migrated cap and flags, rejected values above USD 20 on both tables, and the individual and aggregate preflight failures in rollback-only transactions. The paid gateway IT proves exact USD 20 exposure blocks dispatch without a call to the loopback stub. |

The ignored developer `.env` still has its previous budget override. The local verification processes set the CR-002 cap and mock defaults explicitly. Local application launches using that older file need the USD 20 setting to pass startup validation. The requested local integration run uses PostgreSQL 18. The existing CI service continues using its PostgreSQL 16 image.

## v0.1.0 observed verification

Results below describe the first submission. See the Round 1 [review report](CR-002-REVIEW-REPORT.md).

| Command | Observed result |
|---|---|
| `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` | PASS. Repository Java/frontend format, frontend lint and TypeScript, 63/63 Vitest tests in 14 files and Vite production build. |
| `mvn.cmd -o -B test` | PASS on Java 21. 186 tests, zero failures, errors, skips or CI-regex warning matches. The CI NFR-08 sensitive-log check and correlated request probe passed. |
| `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` | PASS on the dedicated PostgreSQL 18.0 test database. Flyway upgraded V7 to V8 and validated applied versions 1–8. 39 tests, zero failures, errors, skips or CI-regex warning matches. The CI NFR-08 sensitive-log check passed. |
| `python -B docs/coordination/tasks/TG-027/verify.py`, `python -B docs/change-requests/verify_cr002.py`, `python -B scripts/automation/test_scheduler.py` | PASS. Six frozen Phase 1 documents, four historical archives, V1–V7 bytes, V8 and configuration checks, 14 Mermaid diagrams, ADR-017, requirements coverage, and scheduler regression. The isolated Python CI invocation of the new verifier also passed. |
| `docker compose --env-file .env.docker.example config --quiet` | PASS for Compose configuration validation. |
| Trivy 0.76.2 Dockerfile configuration scan | PASS with zero HIGH/CRITICAL findings on both Dockerfiles using the local checks bundle. |
| Gitleaks 8.30.1 with repository CI configuration | PASS, zero findings in a temporary copy of tracked and non-ignored untracked files. |

## v0.1.0 review fingerprint

SHA-256 `6f8e9301b4d1bed1b90dacaeff4ca5f02ec5bb63fb4b0556c05e9045e5c8692f` for 12 files. Sort the union of paths from `git diff --name-only 4d7d7cb` and `git ls-files --others --exclude-standard`, excluding Markdown. Hash each UTF-8 Git path, a NUL byte and the raw SHA-256 digest of that file's bytes in sorted order.

Codex returned the database verification slot to Antigravity on 2026-12-07 for independent SEC-STD-001 review. The submission is the working tree. Official tracker synchronization and local commit await REVIEW_PASS. [Current handoff](../coordination/WORKFLOW-STATUS.md)

## Round 1 remediation

| Finding | Change and evidence |
|---|---|
| CR002-F-001 | Restored the dynamic latest-task verifier as a separate CI step. The CR-002 verifier requires both steps and excludes the historical CR-001 command. CR-002 still delegates to TG-027 explicitly to avoid recursion when a later task verifier calls CR-002. |
| CR002-F-002 | V8 locks `project_budget`, `budget_envelope` and `cost_entry` in that order. The preflight rejects a missing singleton, overallocated envelopes and project exposure above USD 20. Exposure counts actual settled usage with reserved fallback, ignores released amounts and counts other reservations in full. The catalog filters retain existing singleton and multi-column constraints. Rollback-only ITs exercise those guards and PostgreSQL's upper and lower bounds. |
| CR002-F-003 | The verifier inventories all SQL migrations. It requires unique forward-only versions, checks V1–V7 bytes and the V8 filename, and allows V9 and later. |
| CR002-F-004 | The Windows prerequisites script writes USD 20.000000 when generating the environment. The verifier checks that setting. |
| CR002-F-005 | The verifier requires all four active mock-only shell assertions. It also checks the lock and preflight order, the two single-column catalog filters and the absence of privilege or gate-state changes in V8 after removing comments. |

V8 remains a review-stage migration. The dedicated test refresh reverses the prior WIP V8's two budget constraints and singleton cap, and removes only that V8 history entry inside one guarded transaction. Flyway then reapplies the revised migration. This procedure applies only to the disposable local `talentgraph_test` database. It validates that the live V1–V7 history is unchanged.

## v0.2.0 observed verification

| Command | Observed result |
|---|---|
| `npm.cmd run format:check`, `npm.cmd run lint`, `npm.cmd run typecheck`, `npm.cmd test`, `npm.cmd run build` | PASS. Repository Java/frontend formatting, lint, typecheck, 63/63 Vitest tests in 14 files, and the Vite production build. |
| `mvn.cmd -o -B test` | PASS on Java 21, 186 tests with zero failures, errors, skips or CI-regex warning matches. CI NFR-08 log check and correlated request probe passed. |
| `mvn.cmd -o -B test '-Dgroups=postgres-it' '-Dtest.excludedGroups='` | PASS on PostgreSQL 18.0. Flyway reapplied V8 from V7, validated versions 1–8 and passed 43 tests with zero failures, errors, skips or CI-regex warning matches. NFR-08 passed. The seven existing history rows matched their pre-refresh digest, and V8's applied checksum matched the submitted SQL (`497004435`). |
| `python -B docs/coordination/tasks/TG-027/verify.py`, `python -I -B docs/change-requests/verify_cr002.py`, dynamic latest-task CI command, and `python -B scripts/automation/test_scheduler.py` | PASS. Verified frozen sources and archives, migration inventory and V8 ordering, setup configuration, both active CI verifier steps and the workspace scheduler. Isolated verifier probes covered future version selection, duplicate and invalid migration names, and disabled or missing CI and SQL guards. |
| `docker compose --env-file .env.docker.example config --quiet` | PASS for Compose configuration. |
| Trivy 0.76.2 Dockerfile checks | PASS, zero HIGH/CRITICAL findings on both Dockerfiles with the local checks bundle. |
| Gitleaks with CI configuration | PASS, zero findings in a temporary copy of tracked and non-ignored untracked review files. |

## v0.2.0 review fingerprint

SHA-256 `7bbdbb58377b692e11717cceb03f8c4f0203bfbba41dc74efcc55237fee7628d` for 13 source, configuration and verifier files. Use the v0.1.0 procedure above with the same base commit.

Codex handed the database verification slot to Antigravity on 2026-12-10 for independent Round 2 review. Antigravity matched this fingerprint, verified all five findings closed, passed all eight SEC-STD-001 review dimensions and returned REVIEW_PASS. Codex recorded delegated technical acceptance for V2.1.0. Progress is 27/58 and cumulative spend is USD 0.00. [Independent review](CR-002-REVIEW-REPORT.md) · [Acceptance log](../product/ACCEPTANCE-LOG.md)

Git stores `scripts/setup/Install-TalentGraphPrereqs.ps1` with LF in the index under the repository's PowerShell line-ending rule. The reviewed Windows checkout uses CRLF. The commit gate compares that file after line-ending normalization and compares all other reviewed sources byte for byte.

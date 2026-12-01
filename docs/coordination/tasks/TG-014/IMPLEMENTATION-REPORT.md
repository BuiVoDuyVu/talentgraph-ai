# TG-014 implementation report

**v0.2.0 · READY_FOR_REVIEW · 2026-12-01**

Codex implemented [brief v1.2.0](TASK-BRIEF.md) on the scheduled TG-014 branch under standing scope and the owner's local PostgreSQL 18 decision. Dependencies TG-005, TG-008 and TG-011 through TG-013 are accepted. The reconciled brief resolves the earlier application, saved-job and extraction key discrepancies. The 26 ERD edges map to 27 SQL foreign keys because cleanup references resume through both a single key and a paired ownership key. The financial relationship uses its prescribed composite key.

## Artifacts and behavior

- [Flyway migrations](../../../../backend/src/main/resources/db/migration) install vector, create the model and its constraints, seed the closed USD 10 budget and revocation cursor, grant runtime access and build B-tree and partial GIN access paths. Flyway owns DDL. Hibernate schema generation is disabled. The two privileged audit paths are plain INSERT with an application-generated UUID and SELECT through the owner-backed view.
- [Local bootstrap](../../../../scripts/db/init-local-postgres.sql) targets the two dedicated local databases. After pgvector is installed, a local administrator supplies the two role passwords in the environment and runs the script using psql. Existing roles retain their credentials. Local Spring configuration reads the app and migrator settings from the project environment.
- [Database readiness](../../../../backend/src/main/java/com/talentgraph/ai/shared/health/DatabaseReadinessIndicator.java) joins the existing readiness service after JDBC auto-configuration. Connectivity or extension lookup failure returns false. The test profile excludes the database stack.
- [Live integration suite](../../../../backend/src/test/java/com/talentgraph/ai/PostgresSchemaAndFlywayIT.java) checks applied Flyway versions and checksums, catalog keys, partial GIN indexes and search, exact cosine distance, privacy checks, audit authorization and the HTTP readiness endpoint. It uses a dedicated local database and rolls back its synthetic writes. Mock JDBC tests exercise each probe outcome.

## Round 1 corrections submitted for independent review

| Finding | v0.2.0 disposition |
|---|---|
| TG14-F-001 | Restored the literal Surefire property reference. The static verifier reads the POM from disk and checks the reference and versioned handoff events. |
| TG14-F-002 | V2 allows NULL for both optional profile fields per TG-006. The experience band constraint still checks supplied values. The live fixture explicitly inserts two NULLs and asserts one row was inserted. |
| TG14-F-003 | The live suite accepts server_version_num >= 160000. It inserts a supported extraction-backed fact with valid provenance, changes only its assertion status to CONFIRMED_MISSING and requires SQLSTATE 23514. The fixture runs in a rolled-back transaction. |

In Round 1, Antigravity observed 21 passing unit/MockMvc tests and four unexpected integration errors in the default Maven run. Antigravity will rerun Maven on v0.2.0. The live gate awaits owner installation of pgvector.

## Verification and independent review

From the repository root run `python -I -B docs/coordination/tasks/TG-014/verify.py`. Static results are recorded below. From `backend/`, Antigravity runs the following with Java 21:

1. `mvn.cmd -o test` — compilation and default unit/MockMvc suite pending independent execution. The Windows sandbox has a known ct.sym ACL restriction.
2. After the owner's pgvector installation and bootstrap, use a fresh dedicated talentgraph_test with TG_TEST_DB_URL, TG_TEST_MIGRATOR_USER, TG_TEST_MIGRATOR_PASSWORD, TG_TEST_APP_USER and TG_TEST_APP_PASSWORD set privately. Run `mvn.cmd -o test -Dgroups=postgres-it -Dtest.excludedGroups=`. Record PostgreSQL version, migration results, test counts and exit status. Re-running validates existing applied migrations. No automated clean or database drop is used.

The chosen runtime preserves native PostgreSQL constraint, privilege, FTS and pgvector semantics. Exact search cost grows with eligible rows. TG-047 owns ANN benchmarking. A schema grant failure blocks migration, a missing vector dependency blocks startup or readiness, and an audit denial aborts the transaction. Service-layer authorization and locking of related business writes belong to their roadmap tasks.

Antigravity owns independent review. Acceptance remains 13/58 and recorded incremental cost is USD 0. Markdown is the handoff record.

## v0.1.0 observed static results

The repository-root verifier exited 0. All six upstream and four historical SHA-256 digests matched. All 366 detected local Markdown links and anchors resolved. The workspace scan found zero credential or personal email matches. The verifier confirmed the migration sequence, exact table set, redacted view, FK count, amount and dimension checks, and absence of ANN indexes. All 58 board statuses parsed and the acceptance log contained 13 distinct accepted tasks.

## v0.2.0 observed static results

`python -I -B docs/coordination/tasks/TG-014/verify.py` exited 0. The literal Surefire reference and all five versioned TG-014 events passed. All 366 local links resolved, all 58 board rows parsed, and the accepted count was 13.

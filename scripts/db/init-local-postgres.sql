-- Run using psql -X as the local cluster administrator, connected to postgres.
-- Supply POSTGRES_ADMIN_PASSWORD and POSTGRES_PASSWORD privately through the environment.
-- Example file placeholders: CHANGE_ME_LOCAL_MIGRATOR_PASSWORD and CHANGE_ME_LOCAL_POSTGRES_PASSWORD.
\set ON_ERROR_STOP on
\getenv migrator_password POSTGRES_ADMIN_PASSWORD
\getenv app_password POSTGRES_PASSWORD

SELECT format('CREATE ROLE talentgraph_migrator LOGIN NOINHERIT PASSWORD %L', :'migrator_password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'talentgraph_migrator') \gexec
SELECT format('CREATE ROLE talentgraph_app LOGIN NOINHERIT PASSWORD %L', :'app_password')
WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'talentgraph_app') \gexec

SELECT format('CREATE DATABASE %I OWNER talentgraph_migrator', name)
FROM (VALUES ('talentgraph_local'), ('talentgraph_test')) AS databases(name)
WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = name) \gexec
REVOKE ALL ON DATABASE talentgraph_local, talentgraph_test FROM PUBLIC;
GRANT CONNECT ON DATABASE talentgraph_local, talentgraph_test TO talentgraph_app;

\connect talentgraph_local
ALTER SCHEMA public OWNER TO talentgraph_migrator;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO talentgraph_app;
CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;

\connect talentgraph_test
ALTER SCHEMA public OWNER TO talentgraph_migrator;
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO talentgraph_app;
CREATE EXTENSION IF NOT EXISTS vector WITH SCHEMA public;

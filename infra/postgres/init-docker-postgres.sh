#!/bin/sh
# The upstream entrypoint may source non-executable init files.
(
    set -eu
    : "${POSTGRES_USER:?}" "${POSTGRES_DB:?}" "${APP_DB_USER:?}" "${APP_DB_PASSWORD:?}"
    : "${MIGRATOR_DB_USER:?}" "${MIGRATOR_DB_PASSWORD:?}"
    # V5 grants table privileges to this specific runtime role.
    [ "$APP_DB_USER" = talentgraph_app ] || { echo "V5 requires talentgraph_app" >&2; exit 1; }

    psql -v ON_ERROR_STOP=1 -X --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv db POSTGRES_DB
\getenv app APP_DB_USER
\getenv app_pw APP_DB_PASSWORD
\getenv migrator MIGRATOR_DB_USER
\getenv migrator_pw MIGRATOR_DB_PASSWORD
BEGIN;
CREATE ROLE :"migrator" LOGIN NOINHERIT PASSWORD :'migrator_pw';
CREATE ROLE :"app" LOGIN NOINHERIT PASSWORD :'app_pw';
ALTER DATABASE :"db" OWNER TO :"migrator";
REVOKE ALL ON DATABASE :"db" FROM PUBLIC;
GRANT CONNECT ON DATABASE :"db" TO :"app";
ALTER SCHEMA public OWNER TO :"migrator";
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO :"app";
CREATE EXTENSION IF NOT EXISTS vector;
COMMIT;
SQL
)

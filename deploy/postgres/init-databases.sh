#!/bin/sh
# Runs once, when the PostgreSQL volume is empty. Each service gets its own database and user,
# and no user can connect to the database of another service.
set -eu

create_database() {
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres \
        -v name="$1_db" -v owner="$1_user" -v password="$2" <<'SQL'
CREATE USER :"owner" PASSWORD :'password';
CREATE DATABASE :"name" OWNER :"owner";
REVOKE CONNECT ON DATABASE :"name" FROM PUBLIC;
SQL
}

create_database auth "$AUTH_DB_PASSWORD"
create_database exam "$EXAM_DB_PASSWORD"
create_database attempt "$ATTEMPT_DB_PASSWORD"
create_database result "$RESULT_DB_PASSWORD"

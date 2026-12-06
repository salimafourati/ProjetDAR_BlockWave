#!/bin/sh
set -eu
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
\getenv kernel_password BW_KERNEL_PASSWORD
\getenv reader_password BW_READER_PASSWORD
CREATE ROLE bw_kernel LOGIN PASSWORD :'kernel_password';
CREATE ROLE bw_reader LOGIN PASSWORD :'reader_password';
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO bw_kernel;
GRANT USAGE ON SCHEMA public TO bw_reader;
ALTER ROLE bw_reader SET default_transaction_read_only = on;
SQL

#!/bin/sh
set -eu
psql -v ON_ERROR_STOP=1 <<'SQL'
SELECT format('CREATE DATABASE %I', name)
FROM (VALUES ('identity_db'), ('inventory_db'), ('order_db')) AS databases(name)
WHERE NOT EXISTS (SELECT 1 FROM pg_database WHERE datname = name)
\gexec
SQL

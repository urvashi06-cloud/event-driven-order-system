-- order_db is created automatically via POSTGRES_DB. Each service still gets its own database
-- on the shared Postgres instance so no service can reach across into another's tables.
CREATE DATABASE inventory_db;

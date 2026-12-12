-- Runs once, on the first start of the postgres container (empty volume).
-- One PostgreSQL instance, one database per service (services must NOT read each other's databases).
-- To re-run after changes: docker compose down -v  (deletes all data!)
CREATE DATABASE identity_db;
CREATE DATABASE appointment_db;
CREATE DATABASE schedule_db;
CREATE DATABASE notification_db;

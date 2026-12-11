ALTER TABLE users ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email));
CREATE TABLE login_records (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    logged_in_at TIMESTAMP NOT NULL
);
CREATE INDEX idx_login_records_user_time ON login_records(user_id, logged_in_at DESC, id DESC);

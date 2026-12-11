CREATE TABLE users (
    id BIGSERIAL PRIMARY KEY,
    email VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    first_name VARCHAR(80) NOT NULL,
    last_name VARCHAR(80) NOT NULL,
    phone VARCHAR(32),
    role VARCHAR(16) NOT NULL CHECK (role IN ('PATIENT', 'DOCTOR', 'ADMIN')),
    specialization VARCHAR(120),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT doctor_specialization_required CHECK (role <> 'DOCTOR' OR specialization IS NOT NULL)
);
CREATE INDEX idx_users_role_active ON users(role, active);

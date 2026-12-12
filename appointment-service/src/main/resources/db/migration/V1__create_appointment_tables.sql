

CREATE TABLE appointments (
    id                   BIGSERIAL PRIMARY KEY,
    patient_id           BIGINT       NOT NULL,
    doctor_id            BIGINT       NOT NULL,
    slot_id              BIGINT       NOT NULL,
    appointment_date     TIMESTAMP    NOT NULL,
    status               VARCHAR(20)  NOT NULL,
    cancellation_reason  VARCHAR(500),

    slot_release_pending BOOLEAN      NOT NULL DEFAULT FALSE,


    active_slot_id       BIGINT,

    reminder_requested   BOOLEAN      NOT NULL DEFAULT FALSE,


    lease_until          TIMESTAMP,

    version              BIGINT       NOT NULL DEFAULT 0,
    created_at           TIMESTAMP    NOT NULL,
    updated_at           TIMESTAMP    NOT NULL,

    CONSTRAINT chk_appointment_status
        CHECK (status IN ('RESERVING', 'PENDING', 'CONFIRMED', 'CANCELLED', 'COMPLETED', 'FAILED'))
);

CREATE UNIQUE INDEX uq_appointments_active_slot ON appointments (active_slot_id);
CREATE INDEX idx_appointments_patient ON appointments (patient_id, appointment_date);
CREATE INDEX idx_appointments_doctor ON appointments (doctor_id, appointment_date);
CREATE INDEX idx_appointments_status ON appointments (status);

CREATE TABLE outbox_events (
    id              BIGSERIAL PRIMARY KEY,
    event_id        VARCHAR(64)   NOT NULL UNIQUE,
    aggregate_id    BIGINT        NOT NULL,
    event_type      VARCHAR(50)   NOT NULL,
    payload         VARCHAR(4000) NOT NULL,
    status          VARCHAR(10)   NOT NULL,
    attempts        INT           NOT NULL DEFAULT 0,
    last_error      VARCHAR(500),
    created_at      TIMESTAMP     NOT NULL,
    next_attempt_at TIMESTAMP     NOT NULL,
    sent_at         TIMESTAMP,

    CONSTRAINT chk_outbox_status CHECK (status IN ('PENDING', 'SENT', 'DEAD'))
);

CREATE INDEX idx_outbox_pending ON outbox_events (status, next_attempt_at);
CREATE INDEX idx_outbox_aggregate ON outbox_events (aggregate_id);

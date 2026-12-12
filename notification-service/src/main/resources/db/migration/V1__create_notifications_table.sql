CREATE TABLE notifications (
    id BIGSERIAL PRIMARY KEY,

    event_id VARCHAR(100) NOT NULL UNIQUE,
    appointment_id BIGINT NOT NULL,
    patient_id BIGINT NOT NULL,
    doctor_id BIGINT NOT NULL,

    event_type VARCHAR(50) NOT NULL,
    appointment_date TIMESTAMP WITHOUT TIME ZONE NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

    failure_reason TEXT,

    created_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_notification_status
        CHECK (status IN ('PENDING', 'SENT', 'FAILED'))
);

CREATE INDEX idx_notifications_patient_id
    ON notifications(patient_id);

CREATE INDEX idx_notifications_appointment_id
    ON notifications(appointment_id);

CREATE INDEX idx_notifications_status
    ON notifications(status);

CREATE INDEX idx_notifications_created_at
    ON notifications(created_at);

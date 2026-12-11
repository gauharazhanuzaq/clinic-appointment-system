-- Notification Service: typed notifications with text, read marker, optimistic locking and delivery attempt history.

ALTER TABLE notifications ADD COLUMN type                      VARCHAR(20)  NOT NULL DEFAULT 'BOOKED';
ALTER TABLE notifications ADD COLUMN message                   VARCHAR(500) NOT NULL DEFAULT '';
ALTER TABLE notifications ADD COLUMN previous_appointment_date TIMESTAMP WITHOUT TIME ZONE;
ALTER TABLE notifications ADD COLUMN attempt_count             INTEGER      NOT NULL DEFAULT 0;
ALTER TABLE notifications ADD COLUMN read_at                   TIMESTAMP WITHOUT TIME ZONE;
ALTER TABLE notifications ADD COLUMN version                   BIGINT       NOT NULL DEFAULT 0;

-- rows created by the first version of the service (only AppointmentCreated events were stored)
UPDATE notifications SET type = CASE event_type
    WHEN 'AppointmentConfirmed'   THEN 'CONFIRMED'
    WHEN 'AppointmentCancelled'   THEN 'CANCELLED'
    WHEN 'AppointmentRescheduled' THEN 'RESCHEDULED'
    WHEN 'ReminderRequested'      THEN 'REMINDER'
    ELSE 'BOOKED' END;
UPDATE notifications SET attempt_count = CASE WHEN status = 'PENDING' THEN 0 ELSE 1 END;

ALTER TABLE notifications ALTER COLUMN type DROP DEFAULT;
ALTER TABLE notifications ALTER COLUMN message DROP DEFAULT;

ALTER TABLE notifications ADD CONSTRAINT chk_notification_type
    CHECK (type IN ('BOOKED', 'CONFIRMED', 'CANCELLED', 'RESCHEDULED', 'REMINDER'));

CREATE INDEX idx_notifications_doctor_id ON notifications (doctor_id);
CREATE INDEX idx_notifications_patient_created ON notifications (patient_id, created_at DESC);

CREATE TABLE notification_attempts (
    id              BIGSERIAL PRIMARY KEY,
    notification_id BIGINT       NOT NULL REFERENCES notifications (id) ON DELETE CASCADE,
    attempt_no      INTEGER      NOT NULL,
    success         BOOLEAN      NOT NULL,
    error           VARCHAR(500),
    attempted_at    TIMESTAMP WITHOUT TIME ZONE NOT NULL,
    CONSTRAINT uq_attempt_per_notification UNIQUE (notification_id, attempt_no),
    CONSTRAINT chk_attempt_no CHECK (attempt_no >= 1)
);

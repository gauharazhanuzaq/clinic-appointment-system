-- Schedule & Room Service schema. Owner: Алинұр.
-- All times are clinic-local (see clinic.time-zone), stored without zone.

CREATE TABLE rooms (
    id          BIGSERIAL PRIMARY KEY,
    code        VARCHAR(32)  NOT NULL UNIQUE,
    name        VARCHAR(128) NOT NULL,
    floor       INTEGER,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP    NOT NULL,
    updated_at  TIMESTAMP    NOT NULL
);

CREATE TABLE schedules (
    id                     BIGSERIAL PRIMARY KEY,
    doctor_id              BIGINT    NOT NULL,
    room_id                BIGINT    NOT NULL REFERENCES rooms (id),
    work_date              DATE      NOT NULL,
    start_time             TIME      NOT NULL,
    end_time               TIME      NOT NULL,
    slot_duration_minutes  INTEGER   NOT NULL,
    created_at             TIMESTAMP NOT NULL,
    CONSTRAINT chk_schedule_time CHECK (start_time < end_time),
    CONSTRAINT chk_slot_duration CHECK (slot_duration_minutes BETWEEN 5 AND 240)
);

CREATE INDEX idx_schedules_doctor_date ON schedules (doctor_id, work_date);
CREATE INDEX idx_schedules_room_date ON schedules (room_id, work_date);

CREATE TABLE time_slots (
    id              BIGSERIAL PRIMARY KEY,
    schedule_id     BIGINT      NOT NULL REFERENCES schedules (id) ON DELETE CASCADE,
    doctor_id       BIGINT      NOT NULL,
    room_id         BIGINT      NOT NULL,
    start_at        TIMESTAMP   NOT NULL,
    end_at          TIMESTAMP   NOT NULL,
    status          VARCHAR(16) NOT NULL,
    appointment_id  BIGINT,
    reserved_at     TIMESTAMP,
    version         BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT chk_slot_time CHECK (start_at < end_at),
    CONSTRAINT chk_slot_status CHECK (status IN ('AVAILABLE', 'RESERVED')),
    CONSTRAINT chk_slot_reservation CHECK (
        (status = 'AVAILABLE' AND appointment_id IS NULL) OR
        (status = 'RESERVED' AND appointment_id IS NOT NULL))
);

CREATE INDEX idx_slots_doctor_start ON time_slots (doctor_id, start_at);
CREATE INDEX idx_slots_room_start ON time_slots (room_id, start_at);
CREATE INDEX idx_slots_schedule ON time_slots (schedule_id);
-- One appointment can hold at most one slot.
CREATE UNIQUE INDEX uq_slots_appointment ON time_slots (appointment_id);

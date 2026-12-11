-- Transactional outbox of Schedule Service: events are written in the same transaction as the state change
-- (e.g. a withdrawn schedule) and relayed to Kafka by OutboxRelay (at-least-once; consumers dedupe by event_id).
CREATE TABLE outbox_events (
    id              BIGSERIAL PRIMARY KEY,
    event_id        VARCHAR(64)    NOT NULL UNIQUE,
    aggregate_id    BIGINT         NOT NULL,
    event_type      VARCHAR(50)    NOT NULL,
    payload         VARCHAR(10000) NOT NULL,
    status          VARCHAR(10)    NOT NULL,
    attempts        INT            NOT NULL DEFAULT 0,
    last_error      VARCHAR(500),
    created_at      TIMESTAMP      NOT NULL,
    next_attempt_at TIMESTAMP      NOT NULL,
    sent_at         TIMESTAMP,
    CONSTRAINT chk_outbox_status CHECK (status IN ('PENDING', 'SENT', 'DEAD'))
);

CREATE INDEX idx_outbox_pending ON outbox_events (status, next_attempt_at);

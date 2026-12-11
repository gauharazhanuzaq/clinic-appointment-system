-- Keep the outbox aggregate linked to its owning appointment.
ALTER TABLE outbox_events
    ADD CONSTRAINT fk_outbox_appointment
    FOREIGN KEY (aggregate_id) REFERENCES appointments(id);

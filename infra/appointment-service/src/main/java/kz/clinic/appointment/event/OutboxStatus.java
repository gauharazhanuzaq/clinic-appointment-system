package kz.clinic.appointment.event;

public enum OutboxStatus {
    /** Waiting to be sent (or waiting for the next retry). */
    PENDING,
    /** Acknowledged by Kafka. */
    SENT,
    /** Gave up after max attempts. Needs a human: see GET /api/appointments/outbox/dead. */
    DEAD
}

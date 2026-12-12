package kz.clinic.schedule.event;

public enum OutboxStatus {
    /** Waiting to be sent (or waiting for the next retry). */
    PENDING,
    /** Acknowledged by Kafka. */
    SENT,
    /** Gave up after max attempts. Needs a human (see the schedule.outbox.dead.events gauge). */
    DEAD
}

package kz.clinic.appointment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code clinic.*}. Every nested value falls back to a sane default,
 * so the service also starts with an almost empty configuration.
 *
 * @param timeZone clinic local time zone (all date-times are clinic-local, see docs/event-contracts.md)
 */
@ConfigurationProperties(prefix = "clinic")
public record ClinicProperties(
        String timeZone,
        Remote identity,
        Remote schedule,
        Booking booking,
        Outbox outbox
) {

    public ClinicProperties {
        if (timeZone == null || timeZone.isBlank()) {
            timeZone = "Asia/Almaty";
        }
        if (identity == null) {
            identity = new Remote("http://identity-service:8081");
        }
        if (schedule == null) {
            schedule = new Remote("http://schedule-room-service:8083");
        }
        if (booking == null) {
            booking = new Booking(24, 2, 60);
        }
        if (outbox == null) {
            outbox = new Outbox(50, 5, 1000);
        }
    }

    /** Base URL of another service inside the Docker network. */
    public record Remote(String baseUrl) {
    }

    /**
     * @param reminderLeadHours      how long before a CONFIRMED appointment ReminderRequested is emitted
     * @param reservingTimeoutMinutes age after which a booking stuck in RESERVING is failed and compensated
     * @param leaseSeconds           upper bound of one cancel/reschedule saga on a single appointment
     */
    public record Booking(int reminderLeadHours, int reservingTimeoutMinutes, int leaseSeconds) {
        public Booking {
            if (reminderLeadHours <= 0) {
                reminderLeadHours = 24;
            }
            if (reservingTimeoutMinutes <= 0) {
                reservingTimeoutMinutes = 2;
            }
            if (leaseSeconds <= 0) {
                leaseSeconds = 60;
            }
        }
    }

    /**
     * @param batchSize    max outbox rows relayed per poll
     * @param maxAttempts  failed sends before an event is parked as DEAD
     * @param pollIntervalMs delay between polls
     */
    public record Outbox(int batchSize, int maxAttempts, long pollIntervalMs) {
        public Outbox {
            if (batchSize <= 0) {
                batchSize = 50;
            }
            if (maxAttempts <= 0) {
                maxAttempts = 5;
            }
            if (pollIntervalMs <= 0) {
                pollIntervalMs = 1000;
            }
        }
    }
}

package kz.clinic.appointment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "clinic")
public record ClinicProperties(
        String timeZone,
        Remote identity,
        Remote schedule,
        Booking booking,
        Outbox outbox,
        Resilience resilience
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
        if (resilience == null) {
            resilience = new Resilience(50, 5, 10, 10, 3, 30);
        }
    }

    public record Resilience(int failureRateThreshold, int minimumCalls, int slidingWindowSize,
                             int waitInOpenSeconds, int halfOpenCalls, int verifiedAccountTtlMinutes) {
        public Resilience {
            if (failureRateThreshold <= 0 || failureRateThreshold > 100) {
                failureRateThreshold = 50;
            }
            if (minimumCalls <= 0) {
                minimumCalls = 5;
            }
            if (slidingWindowSize <= 0) {
                slidingWindowSize = 10;
            }
            if (waitInOpenSeconds <= 0) {
                waitInOpenSeconds = 10;
            }
            if (halfOpenCalls <= 0) {
                halfOpenCalls = 3;
            }
            if (verifiedAccountTtlMinutes <= 0) {
                verifiedAccountTtlMinutes = 30;
            }
        }
    }

    public record Remote(String baseUrl) {
    }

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

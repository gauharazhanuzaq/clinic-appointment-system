package kz.clinic.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code clinic.notification.*}; every value has a default so the service starts with a minimal config.
 *
 * @param sender      {@code log} (default) or {@code failing}; picks the NotificationSender bean
 * @param maxAttempts delivery attempts per notification (first try included)
 * @param retry       background retry of FAILED notifications
 * @param kafka       consumer retry before a message goes to the dead-letter topic
 */
@ConfigurationProperties(prefix = "clinic.notification")
public record NotificationProperties(String sender, int maxAttempts, Retry retry, Kafka kafka) {

    public NotificationProperties {
        if (sender == null || sender.isBlank()) {
            sender = "log";
        }
        if (maxAttempts <= 0) {
            maxAttempts = 3;
        }
        if (retry == null) {
            retry = new Retry(true, 30_000);
        }
        if (kafka == null) {
            kafka = new Kafka(3, 1_000);
        }
    }

    /** @param intervalMs pause between two runs of the retry job */
    public record Retry(boolean enabled, long intervalMs) {
        public Retry {
            if (intervalMs <= 0) {
                intervalMs = 30_000;
            }
        }
    }

    /**
     * @param maxRetries    redeliveries of a failing record before it is published to {@code <topic>.DLT}
     * @param backoffMs     pause between redeliveries
     */
    public record Kafka(long maxRetries, long backoffMs) {
        public Kafka {
            if (maxRetries < 0) {
                maxRetries = 3;
            }
            if (backoffMs <= 0) {
                backoffMs = 1_000;
            }
        }
    }
}

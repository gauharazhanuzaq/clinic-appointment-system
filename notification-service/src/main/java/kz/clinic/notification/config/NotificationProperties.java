package kz.clinic.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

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

    public record Retry(boolean enabled, long intervalMs) {
        public Retry {
            if (intervalMs <= 0) {
                intervalMs = 30_000;
            }
        }
    }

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

package kz.clinic.notification.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import kz.clinic.notification.domain.NotificationType;
import org.springframework.stereotype.Component;

@Component
public class NotificationMetrics {

    private final MeterRegistry registry;
    private final Counter received;
    private final Counter processed;
    private final Counter duplicates;
    private final Counter invalid;
    private final Counter failed;
    private final Counter deadLettered;

    public NotificationMetrics(MeterRegistry registry) {
        this.registry = registry;
        received = Counter.builder("notification.events.received")
                .description("Appointment events received from Kafka").register(registry);
        processed = Counter.builder("notification.events.processed")
                .description("Events that created a notification").register(registry);
        duplicates = Counter.builder("notification.events.duplicates")
                .description("Duplicate events ignored (same eventId)").register(registry);
        invalid = Counter.builder("notification.events.invalid")
                .description("Malformed or unsupported events (sent to the dead-letter topic)").register(registry);
        failed = Counter.builder("notification.events.failed")
                .description("Event processing failures (the record is retried)").register(registry);
        deadLettered = Counter.builder("notification.events.dead.lettered")
                .description("Records published to the dead-letter topic").register(registry);
    }

    public void incrementReceived() {
        received.increment();
    }

    public void incrementProcessed() {
        processed.increment();
    }

    public void incrementDuplicates() {
        duplicates.increment();
    }

    public void incrementInvalid() {
        invalid.increment();
    }

    public void incrementFailed() {
        failed.increment();
    }

    public void incrementDeadLettered() {
        deadLettered.increment();
    }

    public void deliveryResult(NotificationType type, boolean success) {
        registry.counter("notification.delivery", "type", type.name(), "result", success ? "sent" : "failed").increment();
    }
}

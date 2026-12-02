
package kz.clinic.notification.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class NotificationMetrics {

    private final Counter received;
    private final Counter processed;
    private final Counter duplicates;
    private final Counter invalid;
    private final Counter unsupported;
    private final Counter failed;

    public NotificationMetrics(MeterRegistry registry) {
        received = Counter.builder("notification.events.received")
                .description("Total appointment events received")
                .register(registry);

        processed = Counter.builder("notification.events.processed")
                .description("Total events successfully processed")
                .register(registry);

        duplicates = Counter.builder("notification.events.duplicates")
                .description("Total duplicate events ignored")
                .register(registry);

        invalid = Counter.builder("notification.events.invalid")
                .description("Total invalid events")
                .register(registry);

        unsupported = Counter.builder("notification.events.unsupported")
                .description("Total unsupported event types")
                .register(registry);

        failed = Counter.builder("notification.events.failed")
                .description("Total event processing failures")
                .register(registry);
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

    public void incrementUnsupported() {
        unsupported.increment();
    }

    public void incrementFailed() {
        failed.increment();
    }
}

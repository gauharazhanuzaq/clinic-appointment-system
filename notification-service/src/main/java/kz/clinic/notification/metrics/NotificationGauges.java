package kz.clinic.notification.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import kz.clinic.notification.domain.NotificationStatus;
import kz.clinic.notification.repository.NotificationRepository;
import org.springframework.stereotype.Component;

@Component
public class NotificationGauges {

    public NotificationGauges(NotificationRepository repository, MeterRegistry registry) {
        for (NotificationStatus status : NotificationStatus.values()) {
            Gauge.builder("notification.stored", repository, r -> r.countByStatus(status))
                    .tag("status", status.name())
                    .description("Notifications in the database by status")
                    .register(registry);
        }
    }
}


package kz.clinic.notification.consumer;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;
import kz.clinic.notification.entity.Notification;
import kz.clinic.notification.event.AppointmentCreatedEvent;
import kz.clinic.notification.metrics.NotificationMetrics;
import kz.clinic.notification.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AppointmentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(AppointmentEventConsumer.class);

    private final JsonMapper jsonMapper;
    private final NotificationRepository notificationRepository;
    private final NotificationMetrics metrics;

    public AppointmentEventConsumer(
            JsonMapper jsonMapper,
            NotificationRepository notificationRepository,
            NotificationMetrics metrics) {
        this.jsonMapper = jsonMapper;
        this.notificationRepository = notificationRepository;
        this.metrics = metrics;
    }

    @KafkaListener(topics = "appointment-events", groupId = "notification-service")
    @Transactional
    public void consume(String message) {

        metrics.incrementReceived();

        log.info("Received appointment event: {}", message);

        AppointmentCreatedEvent event;

        try {
            event = jsonMapper.readValue(
                    message,
                    AppointmentCreatedEvent.class);
        } catch (JacksonException exception) {
            metrics.incrementInvalid();
            log.warn("Invalid appointment event JSON", exception);
            return;
        }

        if (!isValid(event)) {
            metrics.incrementInvalid();

            String eventId = event == null ? null : event.eventId();

            log.warn("Invalid appointment event. Event ID: {}", eventId);
            return;
        }

        if (!"AppointmentCreated".equals(event.eventType())) {
            metrics.incrementUnsupported();
            log.warn("Unsupported event type: {}", event.eventType());
            return;
        }

        try {
            if (notificationRepository.existsByEventId(event.eventId())) {
                metrics.incrementDuplicates();
                log.info("Duplicate event ignored. Event ID: {}", event.eventId());
                return;
            }

            Notification notification = new Notification(
                    event.eventId(),
                    event.appointmentId(),
                    event.patientId(),
                    event.doctorId(),
                    event.eventType(),
                    event.appointmentDate());

            notificationRepository.save(notification);

            metrics.incrementProcessed();

            log.info(
                    "Notification record created successfully. Event ID: {}",
                    event.eventId());

        } catch (RuntimeException exception) {
            metrics.incrementFailed();
            log.error(
                    "Failed to process appointment event. Event ID: {}",
                    event.eventId(),
                    exception);
            throw exception;
        }
    }

    private boolean isValid(AppointmentCreatedEvent event) {
        return event != null
                && event.eventId() != null
                && !event.eventId().isBlank()
                && event.eventType() != null
                && event.appointmentId() != null
                && event.patientId() != null
                && event.doctorId() != null
                && event.appointmentDate() != null
                && event.occurredAt() != null;
    }
}

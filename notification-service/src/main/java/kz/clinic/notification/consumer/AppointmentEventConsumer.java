package kz.clinic.notification.consumer;

import kz.clinic.common.event.AppointmentEvent;
import kz.clinic.common.event.EventTypes;
import kz.clinic.notification.metrics.NotificationMetrics;
import kz.clinic.notification.service.InvalidEventException;
import kz.clinic.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class AppointmentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(AppointmentEventConsumer.class);

    private final JsonMapper jsonMapper;
    private final NotificationService service;
    private final NotificationMetrics metrics;

    public AppointmentEventConsumer(JsonMapper jsonMapper, NotificationService service, NotificationMetrics metrics) {
        this.jsonMapper = jsonMapper;
        this.service = service;
        this.metrics = metrics;
    }

    @KafkaListener(topics = EventTypes.APPOINTMENT_EVENTS_TOPIC, groupId = "notification-service")
    public void consume(String message) {
        metrics.incrementReceived();
        log.info("Received appointment event: {}", message);

        AppointmentEvent event = parse(message);
        try {
            service.handle(event);
        } catch (InvalidEventException e) {
            metrics.incrementInvalid();
            log.warn("Invalid appointment event: {}", e.getMessage());
            throw e;
        } catch (RuntimeException e) {
            metrics.incrementFailed();
            log.error("Failed to process appointment event {}", event.eventId(), e);
            throw e;
        }
    }

    private AppointmentEvent parse(String message) {
        if (message == null || message.isBlank()) {
            metrics.incrementInvalid();
            throw new InvalidEventException("Empty message");
        }
        try {
            AppointmentEvent event = jsonMapper.readValue(message, AppointmentEvent.class);
            if (event == null) {
                metrics.incrementInvalid();
                throw new InvalidEventException("Message is not an event");
            }
            return event;
        } catch (JacksonException e) {
            metrics.incrementInvalid();
            log.warn("Malformed appointment event JSON: {}", e.getMessage());
            throw new InvalidEventException("Malformed JSON", e);
        }
    }
}

package kz.clinic.appointment.event;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import kz.clinic.appointment.service.AppointmentService;
import kz.clinic.common.event.EventTypes;
import kz.clinic.common.event.ScheduleEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
public class ScheduleEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(ScheduleEventConsumer.class);

    private final JsonMapper json;
    private final AppointmentService service;
    private final Counter received;
    private final Counter invalid;
    private final Counter cancelled;

    public ScheduleEventConsumer(JsonMapper json, AppointmentService service, MeterRegistry meters) {
        this.json = json;
        this.service = service;
        this.received = Counter.builder("appointment.schedule.events.received")
                .description("Messages read from schedule-events").register(meters);
        this.invalid = Counter.builder("appointment.schedule.events.invalid")
                .description("Unusable messages from schedule-events (sent to the dead-letter topic)").register(meters);
        this.cancelled = Counter.builder("appointment.schedule.cancelled.appointments")
                .description("Appointments cancelled because their schedule was withdrawn").register(meters);
    }

    @KafkaListener(topics = EventTypes.SCHEDULE_EVENTS_TOPIC, groupId = "${clinic.kafka.group-id:appointment-service}")
    public void consume(String message) {
        handle(message);
    }

    /** Public so that tests can drive it without a broker. Returns how many appointments were cancelled. */
    public int handle(String message) {
        received.increment();
        ScheduleEvent event = parse(message);
        log.info("Received {} {} for schedule {} ({} booked slots)", event.eventType(), event.eventId(),
                event.scheduleId(), event.reservations().size());

        int count = service.cancelForWithdrawnSchedule(event.reservations(), event.reason());
        cancelled.increment(count);
        return count;
    }

    private ScheduleEvent parse(String message) {
        if (message == null || message.isBlank()) {
            throw invalid("Empty message", null);
        }
        ScheduleEvent event;
        try {
            event = json.readValue(message, ScheduleEvent.class);
        } catch (JacksonException e) {
            throw invalid("Malformed JSON", e);
        }
        if (event == null || event.eventId() == null || event.eventId().isBlank()) {
            throw invalid("eventId is missing", null);
        }
        if (!EventTypes.SCHEDULE_CANCELLED.equals(event.eventType())) {
            throw invalid("Unknown eventType: " + event.eventType(), null);
        }
        if (event.scheduleId() == null || event.reservations() == null) {
            throw invalid("scheduleId and reservations are required", null);
        }
        for (ScheduleEvent.Reservation r : event.reservations()) {
            if (r == null || r.slotId() == null || r.appointmentId() == null) {
                throw invalid("Every reservation needs slotId and appointmentId", null);
            }
        }
        return event;
    }

    private InvalidEventException invalid(String why, Throwable cause) {
        invalid.increment();
        log.warn("Invalid schedule event: {}", why);
        return cause == null ? new InvalidEventException(why) : new InvalidEventException(why, cause);
    }
}

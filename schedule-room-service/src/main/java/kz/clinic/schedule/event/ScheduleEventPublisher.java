package kz.clinic.schedule.event;

import kz.clinic.common.event.EventTypes;
import kz.clinic.common.event.ScheduleEvent;
import kz.clinic.schedule.schedule.Schedule;
import kz.clinic.schedule.slot.TimeSlot;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Transactional outbox, write side. {@link #scheduleCancelled} must run inside the transaction that deletes the
 * schedule, so the event exists if and only if the schedule is really gone. {@link OutboxRelay} sends it to Kafka.
 */
@Service
public class ScheduleEventPublisher {

    private final OutboxRepository repo;
    private final JsonMapper json;
    private final Clock clock;

    public ScheduleEventPublisher(OutboxRepository repo, JsonMapper json, Clock clock) {
        this.repo = repo;
        this.json = json;
        this.clock = clock;
    }

    /**
     * @param reservedSlots the slots of the schedule that were booked at this moment (each holds an appointment id)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent scheduleCancelled(Schedule schedule, String reason, List<TimeSlot> reservedSlots) {
        LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
        ScheduleEvent event = new ScheduleEvent(
                "evt-" + UUID.randomUUID(),
                EventTypes.SCHEDULE_CANCELLED,
                now,
                schedule.getId(),
                schedule.getDoctorId(),
                schedule.getWorkDate(),
                reason,
                reservedSlots.stream()
                        .map(s -> new ScheduleEvent.Reservation(s.getId(), s.getAppointmentId()))
                        .toList());
        return repo.save(new OutboxEvent(event.eventId(), schedule.getId(), event.eventType(),
                json.writeValueAsString(event), now));
    }
}

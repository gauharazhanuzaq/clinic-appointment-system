package kz.clinic.appointment.event;

import kz.clinic.appointment.domain.Appointment;
import kz.clinic.common.error.NotFoundException;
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
 * Transactional outbox, write side. {@link #enqueue} must run inside the same transaction that changes the
 * appointment, so the event exists if and only if the state change is committed. OutboxRelay sends it to Kafka.
 */
@Service
public class OutboxService {

    private final OutboxRepository repo;
    private final JsonMapper json;
    private final Clock clock;

    public OutboxService(OutboxRepository repo, JsonMapper json, Clock clock) {
        this.repo = repo;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public OutboxEvent enqueue(Appointment a, String eventType, String cancellationReason, LocalDateTime previousDate) {
        LocalDateTime now = now();
        AppointmentEvent event = new AppointmentEvent(
                "evt-" + UUID.randomUUID(),
                eventType,
                now,
                a.getId(),
                a.getPatientId(),
                a.getDoctorId(),
                a.getAppointmentDate().truncatedTo(ChronoUnit.SECONDS),
                cancellationReason,
                previousDate == null ? null : previousDate.truncatedTo(ChronoUnit.SECONDS));
        return repo.save(new OutboxEvent(event.eventId(), a.getId(), eventType, json.writeValueAsString(event), now));
    }

    @Transactional(readOnly = true)
    public List<OutboxEvent> listDead() {
        return repo.findTop100ByStatusOrderByIdAsc(OutboxStatus.DEAD);
    }

    @Transactional
    public OutboxEvent requeue(Long id) {
        OutboxEvent e = repo.findById(id)
                .orElseThrow(() -> new NotFoundException("OUTBOX_EVENT_NOT_FOUND", "Outbox event " + id + " not found"));
        if (e.getStatus() == OutboxStatus.DEAD) {
            e.requeue(now());
        }
        return e;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }
}

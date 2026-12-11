package kz.clinic.common.event;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The payload of the {@code schedule-events} topic (docs/event-contracts.md, section 5).
 * Published by Schedule Service, consumed by Appointment Service. Ids are numbers, date-times are clinic-local
 * ISO 8601 without offset.
 *
 * @param eventId      unique id, idempotency key
 * @param eventType    {@link EventTypes#SCHEDULE_CANCELLED}
 * @param occurredAt   when the schedule was withdrawn
 * @param scheduleId   the withdrawn schedule (also the Kafka message key)
 * @param doctorId     owner of the schedule
 * @param workDate     the day the schedule was for
 * @param reason       why it was withdrawn (free text, optional)
 * @param reservations the slots of this schedule that were booked at that moment, with the appointment holding each
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ScheduleEvent(
        String eventId,
        String eventType,
        LocalDateTime occurredAt,
        Long scheduleId,
        Long doctorId,
        LocalDate workDate,
        String reason,
        List<Reservation> reservations
) {

    /** One booked slot: {@code appointmentId} held {@code slotId} when the schedule was withdrawn. */
    public record Reservation(Long slotId, Long appointmentId) {
    }
}

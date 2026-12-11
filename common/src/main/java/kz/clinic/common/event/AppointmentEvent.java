package kz.clinic.common.event;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

/**
 * Payload of every message in the {@code appointment-events} topic (docs/event-contracts.md, sections 3 and 4).
 * Ids are JSON numbers, date-times are clinic-local ISO 8601 without offset.
 * {@code cancellationReason} is only set for AppointmentCancelled, {@code previousAppointmentDate}
 * only for AppointmentRescheduled.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AppointmentEvent(
        String eventId,
        String eventType,
        LocalDateTime occurredAt,
        Long appointmentId,
        Long patientId,
        Long doctorId,
        LocalDateTime appointmentDate,
        String cancellationReason,
        LocalDateTime previousAppointmentDate
) {
}

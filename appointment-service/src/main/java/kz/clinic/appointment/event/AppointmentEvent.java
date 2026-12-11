package kz.clinic.appointment.event;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.LocalDateTime;

/**
 * The payload published to the {@code appointment-events} topic (docs/event-contracts.md, section 3 and 4).
 * Ids are numbers, date-times are clinic-local ISO 8601 without offset.
 * The two optional fields are only present on the event types that define them.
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

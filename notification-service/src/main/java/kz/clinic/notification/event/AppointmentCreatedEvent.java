package kz.clinic.notification.event;

import java.time.LocalDateTime;

public record AppointmentCreatedEvent(
        String eventId,
        String eventType,
        LocalDateTime occurredAt,
        Long appointmentId,
        Long patientId,
        Long doctorId,
        LocalDateTime appointmentDate
) {
}

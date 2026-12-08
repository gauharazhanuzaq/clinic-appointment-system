package kz.clinic.appointment.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import kz.clinic.appointment.domain.Appointment;
import kz.clinic.appointment.domain.AppointmentStatus;
import kz.clinic.appointment.event.OutboxEvent;

import java.time.LocalDateTime;

public final class AppointmentDtos {

    private AppointmentDtos() {
    }

    /** {@code patientId} is optional: a patient always books for themselves; an administrator must send it. */
    public record BookRequest(@NotNull @Positive Long slotId, @Positive Long patientId) {
    }

    public record CancelRequest(@Size(max = 500) String reason) {
    }

    public record RescheduleRequest(@NotNull @Positive Long newSlotId) {
    }

    public record AppointmentResponse(Long id, Long patientId, Long doctorId, Long slotId, LocalDateTime appointmentDate,
                                      AppointmentStatus status, String cancellationReason,
                                      LocalDateTime createdAt, LocalDateTime updatedAt) {

        public static AppointmentResponse from(Appointment a) {
            return new AppointmentResponse(a.getId(), a.getPatientId(), a.getDoctorId(), a.getSlotId(),
                    a.getAppointmentDate(), a.getStatus(), a.getCancellationReason(), a.getCreatedAt(), a.getUpdatedAt());
        }
    }

    public record OutboxEventResponse(Long id, String eventId, String eventType, Long appointmentId, String status,
                                      int attempts, String lastError, LocalDateTime createdAt) {

        public static OutboxEventResponse from(OutboxEvent e) {
            return new OutboxEventResponse(e.getId(), e.getEventId(), e.getEventType(), e.getAggregateId(),
                    e.getStatus().name(), e.getAttempts(), e.getLastError(), e.getCreatedAt());
        }
    }
}

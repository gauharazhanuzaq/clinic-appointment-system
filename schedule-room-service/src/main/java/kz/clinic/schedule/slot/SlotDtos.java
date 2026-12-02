package kz.clinic.schedule.slot;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.time.LocalDateTime;

public final class SlotDtos {

    private SlotDtos() {
    }

    public record SlotResponse(Long id, Long scheduleId, Long doctorId, Long roomId, LocalDateTime startAt,
                               LocalDateTime endAt, SlotStatus status, Long appointmentId) {

        public static SlotResponse from(TimeSlot t) {
            return new SlotResponse(t.getId(), t.getScheduleId(), t.getDoctorId(), t.getRoomId(), t.getStartAt(),
                    t.getEndAt(), t.getStatus(), t.getAppointmentId());
        }
    }

    /** {@code available} is true only if the slot is AVAILABLE and has not started yet. */
    public record AvailabilityResponse(Long slotId, boolean available, SlotStatus status, Long doctorId,
                                       Long roomId, LocalDateTime startAt, LocalDateTime endAt, String reason) {
    }

    /** Body of internal reserve/release calls from Appointment Service. */
    public record SlotReservationRequest(@NotNull @Positive Long appointmentId) {
    }
}

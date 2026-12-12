package kz.clinic.schedule.schedule;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

public final class ScheduleDtos {

    private ScheduleDtos() {
    }

    /**
     * Example: {"doctorId": 7, "roomId": 1, "workDate": "2026-12-10", "startTime": "09:00",
     * "endTime": "13:00", "slotDurationMinutes": 30}
     */
    public record CreateScheduleRequest(
            @NotNull @Positive Long doctorId,
            @NotNull @Positive Long roomId,
            @NotNull LocalDate workDate,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            @NotNull @Min(5) @Max(240) Integer slotDurationMinutes
    ) {
    }

    /** Example: {"reason": "Doctor is ill"}. The reason is optional and goes into the cancellation notice. */
    public record WithdrawScheduleRequest(@Size(max = 200) String reason) {
    }

    /**
     * @param affectedAppointments number of booked slots; their appointments are cancelled asynchronously
     *                             (Kafka event ScheduleCancelled), so the cancellation shows up a moment later
     */
    public record WithdrawScheduleResponse(Long scheduleId, int affectedAppointments) {
    }

    public record ScheduleResponse(Long id, Long doctorId, Long roomId, String roomCode, LocalDate workDate,
                                   LocalTime startTime, LocalTime endTime, int slotDurationMinutes,
                                   long totalSlots, long reservedSlots, LocalDateTime createdAt) {
    }
}

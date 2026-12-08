package kz.clinic.appointment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

/**
 * Response of {@code GET /internal/slots/{id}/availability} (see docs/SCHEDULE_ROOM_SERVICE.md).
 * {@code reason} is {@code RESERVED} or {@code SLOT_IN_PAST} when {@code available} is false.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record SlotAvailability(Long slotId, boolean available, String status, Long doctorId, Long roomId,
                               LocalDateTime startAt, LocalDateTime endAt, String reason) {
}

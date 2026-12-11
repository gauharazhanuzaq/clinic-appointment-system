package kz.clinic.appointment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

@JsonIgnoreProperties(ignoreUnknown = true)
public record SlotAvailability(Long slotId, boolean available, String status, Long doctorId, Long roomId,
                               LocalDateTime startAt, LocalDateTime endAt, String reason) {
}

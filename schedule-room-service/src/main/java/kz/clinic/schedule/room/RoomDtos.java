package kz.clinic.schedule.room;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public final class RoomDtos {

    private RoomDtos() {
    }

    public record RoomRequest(
            @NotBlank @Size(max = 32) String code,
            @NotBlank @Size(max = 128) String name,
            @Min(-5) @Max(100) Integer floor
    ) {
    }

    public record RoomResponse(Long id, String code, String name, Integer floor, boolean active,
                               LocalDateTime createdAt, LocalDateTime updatedAt) {

        public static RoomResponse from(Room r) {
            return new RoomResponse(r.getId(), r.getCode(), r.getName(), r.getFloor(), r.isActive(),
                    r.getCreatedAt(), r.getUpdatedAt());
        }
    }
}

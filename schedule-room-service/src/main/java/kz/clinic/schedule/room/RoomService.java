package kz.clinic.schedule.room;

import kz.clinic.common.error.ConflictException;
import kz.clinic.common.error.NotFoundException;
import kz.clinic.schedule.room.RoomDtos.RoomRequest;
import kz.clinic.schedule.schedule.ScheduleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class RoomService {

    private final RoomRepository rooms;
    private final ScheduleRepository schedules;
    private final Clock clock;

    public RoomService(RoomRepository rooms, ScheduleRepository schedules, Clock clock) {
        this.rooms = rooms;
        this.schedules = schedules;
        this.clock = clock;
    }

    @Transactional
    public Room create(RoomRequest req) {
        String code = req.code().trim();
        if (rooms.existsByCodeIgnoreCase(code)) {
            throw new ConflictException("ROOM_CODE_TAKEN", "Room with code '" + code + "' already exists");
        }
        return rooms.save(new Room(code, req.name().trim(), req.floor(), LocalDateTime.now(clock)));
    }

    @Transactional(readOnly = true)
    public List<Room> list(boolean activeOnly) {
        return activeOnly ? rooms.findByActiveTrueOrderByCodeAsc() : rooms.findAllByOrderByCodeAsc();
    }

    @Transactional(readOnly = true)
    public Room get(Long id) {
        return rooms.findById(id)
                .orElseThrow(() -> new NotFoundException("ROOM_NOT_FOUND", "Room " + id + " not found"));
    }

    @Transactional
    public Room update(Long id, RoomRequest req) {
        Room room = get(id);
        String code = req.code().trim();
        if (rooms.existsByCodeIgnoreCaseAndIdNot(code, id)) {
            throw new ConflictException("ROOM_CODE_TAKEN", "Room with code '" + code + "' already exists");
        }
        room.update(code, req.name().trim(), req.floor(), LocalDateTime.now(clock));
        return room;
    }

    /** Soft delete. Refused while the room still has schedules today or later. */
    @Transactional
    public Room deactivate(Long id) {
        Room room = get(id);
        if (schedules.existsByRoomIdAndWorkDateGreaterThanEqual(id, LocalDate.now(clock))) {
            throw new ConflictException("ROOM_HAS_UPCOMING_SCHEDULES",
                    "Room " + id + " has upcoming schedules; delete or move them first");
        }
        room.deactivate(LocalDateTime.now(clock));
        return room;
    }
}

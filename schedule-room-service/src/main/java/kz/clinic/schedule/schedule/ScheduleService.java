
package kz.clinic.schedule.schedule;

import kz.clinic.common.error.BadRequestException;
import kz.clinic.common.error.ConflictException;
import kz.clinic.common.error.NotFoundException;
import kz.clinic.schedule.doctor.DoctorDirectory;
import kz.clinic.schedule.event.ScheduleEventPublisher;
import kz.clinic.schedule.room.Room;
import kz.clinic.schedule.room.RoomService;
import kz.clinic.schedule.schedule.ScheduleDtos.CreateScheduleRequest;
import kz.clinic.schedule.schedule.ScheduleDtos.ScheduleResponse;
import kz.clinic.schedule.schedule.ScheduleDtos.WithdrawScheduleResponse;
import kz.clinic.schedule.slot.SlotStatus;
import kz.clinic.schedule.slot.TimeSlot;
import kz.clinic.schedule.slot.TimeSlotRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

@Service
public class ScheduleService {

    /** Guard against accidental huge ranges in list queries. */
    static final int MAX_RANGE_DAYS = 62;

    private final ScheduleRepository schedules;
    private final TimeSlotRepository slots;
    private final RoomService rooms;
    private final DoctorDirectory doctors;
    private final ScheduleEventPublisher events;
    private final Clock clock;

    public ScheduleService(ScheduleRepository schedules, TimeSlotRepository slots, RoomService rooms,
                           DoctorDirectory doctors, ScheduleEventPublisher events, Clock clock) {
        this.schedules = schedules;
        this.slots = slots;
        this.rooms = rooms;
        this.doctors = doctors;
        this.events = events;
        this.clock = clock;
    }

    @Transactional
    public ScheduleResponse create(CreateScheduleRequest req) {
        if (!req.startTime().isBefore(req.endTime())) {
            throw new BadRequestException("INVALID_TIME_RANGE", "startTime must be before endTime");
        }
        if (req.workDate().isBefore(LocalDate.now(clock))) {
            throw new BadRequestException("DATE_IN_PAST", "Cannot create a schedule for a past date");
        }
        long minutes = ChronoUnit.MINUTES.between(req.startTime(), req.endTime());
        if (minutes < req.slotDurationMinutes()) {
            throw new BadRequestException("SHIFT_TOO_SHORT", "Shift is shorter than one slot");
        }

        Room room = rooms.get(req.roomId());
        if (!room.isActive()) {
            throw new ConflictException("ROOM_INACTIVE", "Room " + room.getId() + " is not active");
        }
        doctors.requireDoctor(req.doctorId());

        if (schedules.doctorHasOverlap(req.doctorId(), req.workDate(), req.startTime(), req.endTime())) {
            throw new ConflictException("DOCTOR_SCHEDULE_OVERLAP",
                    "Doctor " + req.doctorId() + " already has a schedule overlapping this time");
        }
        if (schedules.roomHasOverlap(room.getId(), req.workDate(), req.startTime(), req.endTime())) {
            throw new ConflictException("ROOM_SCHEDULE_OVERLAP",
                    "Room " + room.getCode() + " is already booked for an overlapping time");
        }

        Schedule schedule = schedules.save(new Schedule(req.doctorId(), room, req.workDate(), req.startTime(),
                req.endTime(), req.slotDurationMinutes(), LocalDateTime.now(clock)));

        List<TimeSlot> generated = generateSlots(schedule);
        slots.saveAll(generated);
        return toResponse(schedule, generated.size(), 0);
    }

    /** Splits the shift into equal slots. A tail shorter than one slot is dropped. */
    static List<TimeSlot> generateSlots(Schedule s) {
        List<TimeSlot> result = new ArrayList<>();
        LocalDateTime end = s.getWorkDate().atTime(s.getEndTime());
        LocalDateTime cursor = s.getWorkDate().atTime(s.getStartTime());
        while (!cursor.plusMinutes(s.getSlotDurationMinutes()).isAfter(end)) {
            LocalDateTime next = cursor.plusMinutes(s.getSlotDurationMinutes());
            result.add(new TimeSlot(s, cursor, next));
            cursor = next;
        }
        return result;
    }

    @Transactional(readOnly = true)
    public ScheduleResponse get(Long id) {
        Schedule s = find(id);
        return toResponse(s, slots.countBySchedule_Id(id), slots.countBySchedule_IdAndStatus(id, SlotStatus.RESERVED));
    }

    @Transactional(readOnly = true)
    public List<ScheduleResponse> search(Long doctorId, Long roomId, LocalDate from, LocalDate to) {
        LocalDate f = from != null ? from : LocalDate.now(clock);
        LocalDate t = to != null ? to : f.plusDays(7);
        if (t.isBefore(f)) {
            throw new BadRequestException("INVALID_DATE_RANGE", "'to' must not be before 'from'");
        }
        if (ChronoUnit.DAYS.between(f, t) > MAX_RANGE_DAYS) {
            throw new BadRequestException("DATE_RANGE_TOO_LARGE", "Date range must be at most " + MAX_RANGE_DAYS + " days");
        }
        return schedules.search(doctorId, roomId, f, t).stream()
                .map(s -> toResponse(s, slots.countBySchedule_Id(s.getId()),
                        slots.countBySchedule_IdAndStatus(s.getId(), SlotStatus.RESERVED)))
                .toList();
    }

    /** Deletes a schedule and its slots. Refused if any slot is reserved — cancel those appointments first. */
    @Transactional
    public void delete(Long id) {
        Schedule s = find(id);
        if (slots.countBySchedule_IdAndStatus(id, SlotStatus.RESERVED) > 0) {
            throw new ConflictException("SCHEDULE_HAS_RESERVATIONS",
                    "Schedule " + id + " has reserved slots; cancel those appointments first");
        }
        slots.deleteBySchedule_Id(id);
        schedules.delete(s);
    }

    /**
     * Withdraws a schedule even if some of its slots are already booked (the doctor is ill, the room is closed).
     * In ONE transaction: the schedule and its slots are deleted and a {@code ScheduleCancelled} event listing the
     * booked slots is written to the outbox. Appointment Service consumes the event and cancels those appointments
     * (the compensation); Notification Service then tells the patients. A schedule in the past cannot be withdrawn.
     */
    @Transactional
    public WithdrawScheduleResponse withdraw(Long id, String reason) {
        Schedule s = find(id);
        if (s.getWorkDate().isBefore(LocalDate.now(clock))) {
            throw new BadRequestException("SCHEDULE_IN_PAST", "A schedule in the past cannot be withdrawn");
        }
        List<TimeSlot> reserved = slots.findBySchedule_IdAndStatusOrderByStartAt(id, SlotStatus.RESERVED);
        events.scheduleCancelled(s, reason, reserved);
        slots.deleteBySchedule_Id(id);
        schedules.delete(s);
        return new WithdrawScheduleResponse(id, reserved.size());
    }

    private Schedule find(Long id) {
        return schedules.findById(id)
                .orElseThrow(() -> new NotFoundException("SCHEDULE_NOT_FOUND", "Schedule " + id + " not found"));
    }

    private ScheduleResponse toResponse(Schedule s, long total, long reserved) {
        return new ScheduleResponse(s.getId(), s.getDoctorId(), s.getRoom().getId(), s.getRoom().getCode(),
                s.getWorkDate(), s.getStartTime(), s.getEndTime(), s.getSlotDurationMinutes(), total, reserved,
                s.getCreatedAt());
    }
}

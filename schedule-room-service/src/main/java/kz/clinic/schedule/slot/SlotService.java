package kz.clinic.schedule.slot;

import kz.clinic.common.error.BadRequestException;
import kz.clinic.common.error.ConflictException;
import kz.clinic.common.error.NotFoundException;
import kz.clinic.schedule.slot.SlotDtos.AvailabilityResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

/**
 * Slot reservation rules (contract with Appointment Service, see docs/SCHEDULE_ROOM_SERVICE.md):
 * <ul>
 *   <li>reserve is idempotent for the same appointmentId — safe to retry;</li>
 *   <li>release is idempotent — releasing an already free slot returns 200, so compensation can be retried;</li>
 *   <li>a slot that has already started cannot be reserved.</li>
 * </ul>
 */
@Service
public class SlotService {

    private static final Logger log = LoggerFactory.getLogger(SlotService.class);
    static final int MAX_RANGE_DAYS = 31;

    private final TimeSlotRepository slots;
    private final Clock clock;

    public SlotService(TimeSlotRepository slots, Clock clock) {
        this.slots = slots;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public TimeSlot get(Long id) {
        return slots.findById(id).orElseThrow(() -> notFound(id));
    }

    @Transactional(readOnly = true)
    public List<TimeSlot> search(Long doctorId, Long roomId, SlotStatus status, LocalDate from, LocalDate to) {
        LocalDate f = from != null ? from : LocalDate.now(clock);
        LocalDate t = to != null ? to : f;
        if (t.isBefore(f)) {
            throw new BadRequestException("INVALID_DATE_RANGE", "'to' must not be before 'from'");
        }
        if (ChronoUnit.DAYS.between(f, t) > MAX_RANGE_DAYS) {
            throw new BadRequestException("DATE_RANGE_TOO_LARGE", "Date range must be at most " + MAX_RANGE_DAYS + " days");
        }
        List<TimeSlot> found = slots.search(doctorId, roomId, status, f.atStartOfDay(), t.plusDays(1).atStartOfDay());
        if (status == SlotStatus.AVAILABLE) {
            LocalDateTime now = LocalDateTime.now(clock);
            return found.stream().filter(s -> s.getStartAt().isAfter(now)).toList();
        }
        return found;
    }

    @Transactional(readOnly = true)
    public AvailabilityResponse availability(Long id) {
        TimeSlot s = get(id);
        String reason = null;
        if (s.getStatus() == SlotStatus.RESERVED) {
            reason = "RESERVED";
        } else if (!s.getStartAt().isAfter(LocalDateTime.now(clock))) {
            reason = "SLOT_IN_PAST";
        }
        return new AvailabilityResponse(s.getId(), reason == null, s.getStatus(), s.getDoctorId(), s.getRoomId(),
                s.getStartAt(), s.getEndAt(), reason);
    }

    @Transactional
    public TimeSlot reserve(Long slotId, Long appointmentId) {
        TimeSlot s = slots.findByIdForUpdate(slotId).orElseThrow(() -> notFound(slotId));

        if (s.getStatus() == SlotStatus.RESERVED) {
            if (Objects.equals(s.getAppointmentId(), appointmentId)) {
                log.info("Slot {} already reserved by appointment {} (idempotent retry)", slotId, appointmentId);
                return s;
            }
            throw new ConflictException("SLOT_ALREADY_RESERVED", "Slot " + slotId + " is already reserved");
        }
        if (!s.getStartAt().isAfter(LocalDateTime.now(clock))) {
            throw new ConflictException("SLOT_IN_PAST", "Slot " + slotId + " has already started");
        }
        slots.findByAppointmentId(appointmentId).ifPresent(other -> {
            throw new ConflictException("APPOINTMENT_ALREADY_HAS_SLOT",
                    "Appointment " + appointmentId + " already holds slot " + other.getId() + "; release it first");
        });

        s.reserve(appointmentId, LocalDateTime.now(clock));
        log.info("Slot {} reserved for appointment {}", slotId, appointmentId);
        return s;
    }

    @Transactional
    public TimeSlot release(Long slotId, Long appointmentId) {
        TimeSlot s = slots.findByIdForUpdate(slotId).orElseThrow(() -> notFound(slotId));

        if (s.getStatus() == SlotStatus.AVAILABLE) {
            log.info("Slot {} already free (idempotent release for appointment {})", slotId, appointmentId);
            return s;
        }
        if (!Objects.equals(s.getAppointmentId(), appointmentId)) {
            throw new ConflictException("SLOT_RESERVED_BY_OTHER",
                    "Slot " + slotId + " is reserved by another appointment");
        }
        s.release();
        log.info("Slot {} released by appointment {}", slotId, appointmentId);
        return s;
    }

    private static NotFoundException notFound(Long id) {
        return new NotFoundException("SLOT_NOT_FOUND", "Slot " + id + " not found");
    }
}

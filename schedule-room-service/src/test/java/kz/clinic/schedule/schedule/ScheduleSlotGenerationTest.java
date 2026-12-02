package kz.clinic.schedule.schedule;

import kz.clinic.schedule.room.Room;
import kz.clinic.schedule.slot.SlotStatus;
import kz.clinic.schedule.slot.TimeSlot;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ScheduleSlotGenerationTest {

    private final Room room = new Room("101", "Therapy", 1, LocalDateTime.now());

    @Test
    void splitsShiftIntoEqualSlots() {
        Schedule s = new Schedule(7L, room, LocalDate.of(2030, 1, 10), LocalTime.of(9, 0), LocalTime.of(11, 0), 30,
                LocalDateTime.now());

        List<TimeSlot> slots = ScheduleService.generateSlots(s);

        assertThat(slots).hasSize(4);
        assertThat(slots.getFirst().getStartAt()).isEqualTo(LocalDateTime.of(2030, 1, 10, 9, 0));
        assertThat(slots.getLast().getEndAt()).isEqualTo(LocalDateTime.of(2030, 1, 10, 11, 0));
        assertThat(slots).allMatch(t -> t.getStatus() == SlotStatus.AVAILABLE && t.getDoctorId() == 7L);
    }

    @Test
    void dropsTailShorterThanOneSlot() {
        Schedule s = new Schedule(7L, room, LocalDate.of(2030, 1, 10), LocalTime.of(9, 0), LocalTime.of(10, 50), 30,
                LocalDateTime.now());

        List<TimeSlot> slots = ScheduleService.generateSlots(s);

        assertThat(slots).hasSize(3);
        assertThat(slots.getLast().getEndAt()).isEqualTo(LocalDateTime.of(2030, 1, 10, 10, 30));
    }
}

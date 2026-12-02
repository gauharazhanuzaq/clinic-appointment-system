package kz.clinic.schedule.schedule;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import kz.clinic.schedule.room.Room;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** A doctor's working shift in one room on one date. Slots are generated from it. */
@Entity
@Table(name = "schedules")
public class Schedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "doctor_id", nullable = false)
    private Long doctorId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private Room room;

    @Column(name = "work_date", nullable = false)
    private LocalDate workDate;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "slot_duration_minutes", nullable = false)
    private int slotDurationMinutes;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected Schedule() {
    }

    public Schedule(Long doctorId, Room room, LocalDate workDate, LocalTime startTime, LocalTime endTime,
                    int slotDurationMinutes, LocalDateTime now) {
        this.doctorId = doctorId;
        this.room = room;
        this.workDate = workDate;
        this.startTime = startTime;
        this.endTime = endTime;
        this.slotDurationMinutes = slotDurationMinutes;
        this.createdAt = now;
    }

    public Long getId() { return id; }
    public Long getDoctorId() { return doctorId; }
    public Room getRoom() { return room; }
    public LocalDate getWorkDate() { return workDate; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public int getSlotDurationMinutes() { return slotDurationMinutes; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}

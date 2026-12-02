package kz.clinic.schedule.slot;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import kz.clinic.schedule.schedule.Schedule;

import java.time.LocalDateTime;

@Entity
@Table(name = "time_slots")
public class TimeSlot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "schedule_id", nullable = false)
    private Schedule schedule;

    @Column(name = "doctor_id", nullable = false)
    private Long doctorId;

    @Column(name = "room_id", nullable = false)
    private Long roomId;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SlotStatus status = SlotStatus.AVAILABLE;

    @Column(name = "appointment_id")
    private Long appointmentId;

    @Column(name = "reserved_at")
    private LocalDateTime reservedAt;

    @Version
    private long version;

    protected TimeSlot() {
    }

    public TimeSlot(Schedule schedule, LocalDateTime startAt, LocalDateTime endAt) {
        this.schedule = schedule;
        this.doctorId = schedule.getDoctorId();
        this.roomId = schedule.getRoom().getId();
        this.startAt = startAt;
        this.endAt = endAt;
    }

    void reserve(Long appointmentId, LocalDateTime now) {
        this.status = SlotStatus.RESERVED;
        this.appointmentId = appointmentId;
        this.reservedAt = now;
    }

    void release() {
        this.status = SlotStatus.AVAILABLE;
        this.appointmentId = null;
        this.reservedAt = null;
    }

    public Long getId() { return id; }
    public Schedule getSchedule() { return schedule; }
    public Long getScheduleId() { return schedule.getId(); }
    public Long getDoctorId() { return doctorId; }
    public Long getRoomId() { return roomId; }
    public LocalDateTime getStartAt() { return startAt; }
    public LocalDateTime getEndAt() { return endAt; }
    public SlotStatus getStatus() { return status; }
    public Long getAppointmentId() { return appointmentId; }
    public LocalDateTime getReservedAt() { return reservedAt; }
    public long getVersion() { return version; }
}

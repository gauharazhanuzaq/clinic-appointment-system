package kz.clinic.appointment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.time.LocalDateTime;

@Entity
@Table(name = "appointments")
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "doctor_id", nullable = false)
    private Long doctorId;

    @Column(name = "slot_id", nullable = false)
    private Long slotId;

    @Column(name = "appointment_date", nullable = false)
    private LocalDateTime appointmentDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AppointmentStatus status;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "slot_release_pending", nullable = false)
    private boolean slotReleasePending;

    /** Equals slotId while the appointment is active, otherwise null (backs the "one active appointment per slot" index). */
    @Column(name = "active_slot_id")
    private Long activeSlotId;

    @Column(name = "reminder_requested", nullable = false)
    private boolean reminderRequested;

    /** Saga lease. Written only by AppointmentRepository's JPQL updates, never by entity saves. */
    @Column(name = "lease_until", insertable = false, updatable = false)
    private LocalDateTime leaseUntil;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Appointment() {
        // for JPA
    }

    /** A new booking: the row exists, the slot reservation in Schedule Service is still in flight. */
    public static Appointment reserving(Long patientId, Long doctorId, Long slotId, LocalDateTime date, LocalDateTime now) {
        Appointment a = new Appointment();
        a.patientId = patientId;
        a.doctorId = doctorId;
        a.slotId = slotId;
        a.appointmentDate = date;
        a.createdAt = now;
        a.changeStatus(AppointmentStatus.RESERVING, now);
        return a;
    }

    // ---- state transitions (callers check preconditions and throw business errors) ----

    public void markPending(LocalDateTime now) {
        changeStatus(AppointmentStatus.PENDING, now);
    }

    public void confirm(LocalDateTime now) {
        changeStatus(AppointmentStatus.CONFIRMED, now);
    }

    public void complete(LocalDateTime now) {
        changeStatus(AppointmentStatus.COMPLETED, now);
    }

    /** The booking could not be finished. {@code releasePending}: the slot may still be held and must be released later. */
    public void fail(boolean releasePending, LocalDateTime now) {
        this.slotReleasePending = releasePending;
        changeStatus(AppointmentStatus.FAILED, now);
    }

    public void cancel(String reason, boolean releasePending, LocalDateTime now) {
        this.cancellationReason = reason;
        this.slotReleasePending = releasePending;
        changeStatus(AppointmentStatus.CANCELLED, now);
    }

    public void moveTo(Long newSlotId, LocalDateTime newDate, LocalDateTime now) {
        this.slotId = newSlotId;
        this.appointmentDate = newDate;
        this.reminderRequested = false;   // the old reminder referred to the old time
        this.activeSlotId = status.isActive() ? newSlotId : null;
        this.updatedAt = now;
    }

    public void markReminderRequested(LocalDateTime now) {
        this.reminderRequested = true;
        this.updatedAt = now;
    }

    private void changeStatus(AppointmentStatus newStatus, LocalDateTime now) {
        this.status = newStatus;
        this.activeSlotId = newStatus.isActive() ? slotId : null;
        this.updatedAt = now;
    }

    // ---- getters ----

    public Long getId() {
        return id;
    }

    public Long getPatientId() {
        return patientId;
    }

    public Long getDoctorId() {
        return doctorId;
    }

    public Long getSlotId() {
        return slotId;
    }

    public LocalDateTime getAppointmentDate() {
        return appointmentDate;
    }

    public AppointmentStatus getStatus() {
        return status;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public boolean isSlotReleasePending() {
        return slotReleasePending;
    }

    public Long getActiveSlotId() {
        return activeSlotId;
    }

    public boolean isReminderRequested() {
        return reminderRequested;
    }

    public LocalDateTime getLeaseUntil() {
        return leaseUntil;
    }

    public long getVersion() {
        return version;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}

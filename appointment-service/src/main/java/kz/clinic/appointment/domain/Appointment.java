package kz.clinic.appointment.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.OneToMany;
import kz.clinic.appointment.event.OutboxEvent;
import kz.clinic.common.error.ConflictException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import jakarta.persistence.Version;

import java.time.LocalDateTime;

@Entity
@Table(name = "appointments")
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToMany(mappedBy = "appointment", fetch = jakarta.persistence.FetchType.LAZY)
    private List<OutboxEvent> events = new ArrayList<>();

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

    // ---- state transitions: the aggregate enforces its own business invariants ----

    public void markPending(LocalDateTime now) {
        requireStatus(AppointmentStatus.RESERVING, "marked as pending");
        changeStatus(AppointmentStatus.PENDING, now);
    }

    /** Returns false when already confirmed, making the operation idempotent. */
    public boolean confirm(LocalDateTime now) {
        if (status == AppointmentStatus.CONFIRMED) {
            return false;
        }
        requireStatus(AppointmentStatus.PENDING, "confirmed");
        requireNotStarted(now);
        changeStatus(AppointmentStatus.CONFIRMED, now);
        return true;
    }

    /** Returns false when already completed, making the operation idempotent. */
    public boolean complete(LocalDateTime now) {
        if (status == AppointmentStatus.COMPLETED) {
            return false;
        }
        requireStatus(AppointmentStatus.CONFIRMED, "completed");
        if (appointmentDate.isAfter(now)) {
            throw new ConflictException("APPOINTMENT_NOT_STARTED", "The appointment has not started yet");
        }
        changeStatus(AppointmentStatus.COMPLETED, now);
        return true;
    }

    /** The booking could not be finished. {@code releasePending}: the slot may still be held and must be released later. */
    public void fail(boolean releasePending, LocalDateTime now) {
        requireStatus(AppointmentStatus.RESERVING, "failed");
        this.slotReleasePending = releasePending;
        changeStatus(AppointmentStatus.FAILED, now);
    }

    public void cancel(String reason, boolean releasePending, LocalDateTime now) {
        requireModifiable("cancelled");
        requireNotStarted(now);
        this.cancellationReason = reason;
        this.slotReleasePending = releasePending;
        changeStatus(AppointmentStatus.CANCELLED, now);
    }

    public void validateCanBeRescheduled(LocalDateTime now) {
        requireModifiable("rescheduled");
        requireNotStarted(now);
    }

    public void moveTo(Long newSlotId, LocalDateTime newDate, LocalDateTime now) {
        validateCanBeRescheduled(now);
        this.slotId = newSlotId;
        this.appointmentDate = newDate;
        this.reminderRequested = false;   // the old reminder referred to the old time
        this.activeSlotId = status.isActive() ? newSlotId : null;
        this.updatedAt = now;
    }

    public boolean canRequestReminder() {
        return status == AppointmentStatus.CONFIRMED && !reminderRequested;
    }

    public void markReminderRequested(LocalDateTime now) {
        if (!canRequestReminder()) {
            throw new ConflictException("REMINDER_NOT_ALLOWED",
                    "A reminder can only be requested once for a confirmed appointment");
        }
        this.reminderRequested = true;
        this.updatedAt = now;
    }

    private void requireStatus(AppointmentStatus expected, String action) {
        if (status != expected) {
            throw new ConflictException("INVALID_STATUS_TRANSITION",
                    "An appointment in status " + status + " cannot be " + action);
        }
    }

    private void requireModifiable(String action) {
        if (!status.isModifiable()) {
            throw new ConflictException("INVALID_STATUS_TRANSITION",
                    "An appointment in status " + status + " cannot be " + action);
        }
    }

    private void requireNotStarted(LocalDateTime now) {
        if (!appointmentDate.isAfter(now)) {
            throw new ConflictException("APPOINTMENT_ALREADY_STARTED", "The appointment has already started");
        }
    }

    public List<OutboxEvent> getEvents() {
        return Collections.unmodifiableList(events);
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

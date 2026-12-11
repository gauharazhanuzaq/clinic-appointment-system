package kz.clinic.notification.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import kz.clinic.common.error.ConflictException;
import kz.clinic.common.event.AppointmentEvent;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A notification for a patient, created from one appointment event. The aggregate enforces its own rules:
 * <ul>
 *   <li>a SENT notification is final: it cannot be delivered again;</li>
 *   <li>at most {@code maxAttempts} delivery attempts, after that a FAILED notification stays FAILED;</li>
 *   <li>only a SENT notification can be marked as read.</li>
 * </ul>
 */
@Entity
@Table(name = "notifications")
public class Notification {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int MAX_TEXT = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Idempotency key: the same Kafka event never creates a second notification. */
    @Column(name = "event_id", nullable = false, unique = true, updatable = false, length = 100)
    private String eventId;

    @Column(name = "appointment_id", nullable = false, updatable = false)
    private Long appointmentId;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private Long patientId;

    @Column(name = "doctor_id", nullable = false, updatable = false)
    private Long doctorId;

    @Column(name = "event_type", nullable = false, updatable = false, length = 50)
    private String eventType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 20)
    private NotificationType type;

    @Column(nullable = false, updatable = false, length = MAX_TEXT)
    private String message;

    @Column(name = "appointment_date", nullable = false, updatable = false)
    private LocalDateTime appointmentDate;

    @Column(name = "previous_appointment_date", updatable = false)
    private LocalDateTime previousAppointmentDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationStatus status = NotificationStatus.PENDING;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "read_at")
    private LocalDateTime readAt;

    @Version
    private long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @OneToMany(mappedBy = "notification", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("attemptNo ASC")
    private List<NotificationAttempt> attempts = new ArrayList<>();

    protected Notification() {
        // for JPA
    }

    /** Builds a PENDING notification (with its text) from an appointment event. */
    public static Notification fromEvent(AppointmentEvent event, NotificationType type, LocalDateTime now) {
        Notification n = new Notification();
        n.eventId = event.eventId();
        n.appointmentId = event.appointmentId();
        n.patientId = event.patientId();
        n.doctorId = event.doctorId();
        n.eventType = event.eventType();
        n.type = type;
        n.appointmentDate = event.appointmentDate();
        n.previousAppointmentDate = event.previousAppointmentDate();
        n.message = buildMessage(type, event);
        n.status = NotificationStatus.PENDING;
        n.createdAt = now;
        n.updatedAt = now;
        return n;
    }

    // ---- behaviour ----

    /**
     * Records the result of one delivery attempt. {@code error} is only used when {@code success} is false.
     *
     * @throws ConflictException if the notification was already sent or no attempts are left
     */
    public void recordDelivery(boolean success, String error, int maxAttempts, LocalDateTime now) {
        if (status == NotificationStatus.SENT) {
            throw new ConflictException("NOTIFICATION_ALREADY_SENT", "Notification " + id + " has already been sent");
        }
        if (attemptCount >= maxAttempts) {
            throw new ConflictException("RETRY_LIMIT_REACHED",
                    "Notification " + id + " has used all " + maxAttempts + " delivery attempts");
        }
        attemptCount++;
        String reason = success ? null : truncate(error == null ? "unknown error" : error, MAX_TEXT);
        attempts.add(new NotificationAttempt(this, attemptCount, success, reason, now));
        if (success) {
            status = NotificationStatus.SENT;
            failureReason = null;
        } else {
            status = NotificationStatus.FAILED;
            failureReason = reason;
        }
        updatedAt = now;
    }

    /** Admin retry is only meaningful for a FAILED notification that still has attempts left. */
    public void requireRetryable(int maxAttempts) {
        if (status != NotificationStatus.FAILED) {
            throw new ConflictException("NOTIFICATION_NOT_FAILED",
                    "Only a FAILED notification can be retried, this one is " + status);
        }
        if (attemptCount >= maxAttempts) {
            throw new ConflictException("RETRY_LIMIT_REACHED",
                    "Notification " + id + " has used all " + maxAttempts + " delivery attempts");
        }
    }

    public boolean canBeRetried(int maxAttempts) {
        return status == NotificationStatus.FAILED && attemptCount < maxAttempts;
    }

    /** Marks the notification as read by the patient. Idempotent: returns false if it was already read. */
    public boolean markRead(LocalDateTime now) {
        if (status != NotificationStatus.SENT) {
            throw new ConflictException("NOTIFICATION_NOT_SENT", "A notification that was not delivered cannot be read");
        }
        if (readAt != null) {
            return false;
        }
        readAt = now;
        updatedAt = now;
        return true;
    }

    // ---- text ----

    private static String buildMessage(NotificationType type, AppointmentEvent e) {
        String when = e.appointmentDate().format(WHEN);
        String text = switch (type) {
            case BOOKED -> "Your appointment #" + e.appointmentId() + " with doctor " + e.doctorId()
                    + " is booked for " + when + ".";
            case CONFIRMED -> "Your appointment #" + e.appointmentId() + " on " + when + " is confirmed.";
            case CANCELLED -> "Your appointment #" + e.appointmentId() + " on " + when + " was cancelled."
                    + (e.cancellationReason() == null || e.cancellationReason().isBlank()
                    ? "" : " Reason: " + truncate(e.cancellationReason().trim(), 200));
            case RESCHEDULED -> "Your appointment #" + e.appointmentId() + " was moved from "
                    + (e.previousAppointmentDate() == null ? "an earlier time" : e.previousAppointmentDate().format(WHEN))
                    + " to " + when + ".";
            case REMINDER -> "Reminder: you have appointment #" + e.appointmentId() + " with doctor "
                    + e.doctorId() + " on " + when + ".";
        };
        return truncate(text, MAX_TEXT);
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    // ---- getters ----

    public Long getId() {
        return id;
    }

    public String getEventId() {
        return eventId;
    }

    public Long getAppointmentId() {
        return appointmentId;
    }

    public Long getPatientId() {
        return patientId;
    }

    public Long getDoctorId() {
        return doctorId;
    }

    public String getEventType() {
        return eventType;
    }

    public NotificationType getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }

    public LocalDateTime getAppointmentDate() {
        return appointmentDate;
    }

    public LocalDateTime getPreviousAppointmentDate() {
        return previousAppointmentDate;
    }

    public NotificationStatus getStatus() {
        return status;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public LocalDateTime getReadAt() {
        return readAt;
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

    /** Loads the attempt history (lazy). Only call inside a transaction. */
    public List<NotificationAttempt> getAttempts() {
        return Collections.unmodifiableList(attempts);
    }
}

package kz.clinic.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/** One delivery attempt of a notification (the "many" side of Notification 1 - N NotificationAttempt). */
@Entity
@Table(name = "notification_attempts")
public class NotificationAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "notification_id", nullable = false, updatable = false)
    private Notification notification;

    @Column(name = "attempt_no", nullable = false, updatable = false)
    private int attemptNo;

    @Column(nullable = false, updatable = false)
    private boolean success;

    @Column(length = 500, updatable = false)
    private String error;

    @Column(name = "attempted_at", nullable = false, updatable = false)
    private LocalDateTime attemptedAt;

    protected NotificationAttempt() {
        // for JPA
    }

    NotificationAttempt(Notification notification, int attemptNo, boolean success, String error, LocalDateTime attemptedAt) {
        this.notification = notification;
        this.attemptNo = attemptNo;
        this.success = success;
        this.error = error;
        this.attemptedAt = attemptedAt;
    }

    public Long getId() {
        return id;
    }

    public int getAttemptNo() {
        return attemptNo;
    }

    public boolean isSuccess() {
        return success;
    }

    public String getError() {
        return error;
    }

    public LocalDateTime getAttemptedAt() {
        return attemptedAt;
    }
}

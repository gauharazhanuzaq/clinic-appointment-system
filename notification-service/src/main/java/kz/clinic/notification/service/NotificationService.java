package kz.clinic.notification.service;

import kz.clinic.common.error.NotFoundException;
import kz.clinic.common.event.AppointmentEvent;
import kz.clinic.notification.config.NotificationProperties;
import kz.clinic.notification.delivery.NotificationSender;
import kz.clinic.notification.domain.Notification;
import kz.clinic.notification.domain.NotificationStatus;
import kz.clinic.notification.domain.NotificationType;
import kz.clinic.notification.metrics.NotificationMetrics;
import kz.clinic.notification.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Application layer: turns appointment events into notifications and delivers them.
 *
 * <p>A failed <i>delivery</i> is not a failed <i>message</i>: the event was understood, so the Kafka offset moves on
 * and the notification is stored as FAILED (with its attempt history). It is retried by {@link #retryFailed()} or by an
 * administrator. Only an unusable <i>message</i> ({@link InvalidEventException}) goes to the dead-letter topic.
 */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository repository;
    private final NotificationSender sender;
    private final NotificationMetrics metrics;
    private final NotificationProperties props;
    private final Clock clock;

    public NotificationService(NotificationRepository repository, NotificationSender sender,
                               NotificationMetrics metrics, NotificationProperties props, Clock clock) {
        this.repository = repository;
        this.sender = sender;
        this.metrics = metrics;
        this.props = props;
        this.clock = clock;
    }

    /**
     * Handles one event. Idempotent: a second delivery of the same {@code eventId} changes nothing.
     *
     * @throws InvalidEventException if the event is incomplete or of an unknown type
     */
    @Transactional
    public void handle(AppointmentEvent event) {
        NotificationType type = validate(event);

        if (repository.existsByEventId(event.eventId())) {
            metrics.incrementDuplicates();
            log.info("Duplicate event ignored. Event ID: {}", event.eventId());
            return;
        }

        Notification notification = Notification.fromEvent(event, type, now());
        repository.saveAndFlush(notification);
        deliver(notification);
        metrics.incrementProcessed();
        log.info("Notification {} created for event {} ({}, status {})",
                notification.getId(), event.eventId(), type, notification.getStatus());
    }

    /** Administrator retry of one FAILED notification. */
    @Transactional
    public Notification retry(Long id) {
        Notification notification = repository.findById(id)
                .orElseThrow(() -> new NotFoundException("NOTIFICATION_NOT_FOUND", "Notification " + id + " not found"));
        notification.requireRetryable(props.maxAttempts());
        deliver(notification);
        return notification;
    }

    /** Background job: one more attempt for every FAILED notification that still has attempts left. */
    @Transactional
    public int retryFailed() {
        List<Notification> due = repository.findTop50ByStatusAndAttemptCountLessThanOrderByIdAsc(
                NotificationStatus.FAILED, props.maxAttempts());
        for (Notification notification : due) {
            deliver(notification);
        }
        return due.size();
    }

    private void deliver(Notification notification) {
        boolean success = true;
        String error = null;
        try {
            sender.send(notification);
        } catch (RuntimeException e) {
            success = false;
            error = e.getClass().getSimpleName() + ": " + e.getMessage();
            log.warn("Delivery of notification {} failed: {}", notification.getId(), error);
        }
        notification.recordDelivery(success, error, props.maxAttempts(), now());
        metrics.deliveryResult(notification.getType(), success);
    }

    private NotificationType validate(AppointmentEvent e) {
        if (e == null) {
            throw new InvalidEventException("Empty event");
        }
        if (e.eventId() == null || e.eventId().isBlank()) {
            throw new InvalidEventException("eventId is missing");
        }
        if (e.eventType() == null || e.occurredAt() == null || e.appointmentId() == null
                || e.patientId() == null || e.doctorId() == null || e.appointmentDate() == null) {
            throw new InvalidEventException("Event " + e.eventId() + " is missing required fields");
        }
        NotificationType type = NotificationType.fromEventType(e.eventType())
                .orElseThrow(() -> new InvalidEventException("Unsupported event type: " + e.eventType()));
        if (type == NotificationType.RESCHEDULED && e.previousAppointmentDate() == null) {
            throw new InvalidEventException("Event " + e.eventId() + " (AppointmentRescheduled) has no previousAppointmentDate");
        }
        return type;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}

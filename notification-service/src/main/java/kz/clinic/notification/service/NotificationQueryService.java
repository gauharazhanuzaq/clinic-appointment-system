
package kz.clinic.notification.service;

import kz.clinic.common.error.ForbiddenException;
import kz.clinic.common.error.NotFoundException;
import kz.clinic.common.security.CurrentUser;
import kz.clinic.notification.domain.Notification;
import kz.clinic.notification.domain.NotificationAttempt;
import kz.clinic.notification.domain.NotificationStatus;
import kz.clinic.notification.domain.NotificationType;
import kz.clinic.notification.repository.NotificationAttemptRepository;
import kz.clinic.notification.repository.NotificationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import static kz.clinic.notification.repository.NotificationSpecifications.createdBefore;
import static kz.clinic.notification.repository.NotificationSpecifications.createdFrom;
import static kz.clinic.notification.repository.NotificationSpecifications.forAppointment;
import static kz.clinic.notification.repository.NotificationSpecifications.forDoctor;
import static kz.clinic.notification.repository.NotificationSpecifications.forPatient;
import static kz.clinic.notification.repository.NotificationSpecifications.ofType;
import static kz.clinic.notification.repository.NotificationSpecifications.withStatus;

@Service
public class NotificationQueryService {

    public static final int MAX_PAGE_SIZE = 100;

    private final NotificationRepository notifications;
    private final NotificationAttemptRepository attempts;
    private final Clock clock;

    public NotificationQueryService(
            NotificationRepository notifications,
            NotificationAttemptRepository attempts,
            Clock clock) {
        this.notifications = notifications;
        this.attempts = attempts;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<Notification> search(
            CurrentUser actor,
            Long patientId,
            Long doctorId,
            Long appointmentId,
            NotificationStatus status,
            NotificationType type,
            LocalDateTime from,
            LocalDateTime to,
            int page,
            int size) {

        if (!actor.hasRole("ADMIN")) {
            if (actor.hasRole("PATIENT")) {
                requireSelf(actor, patientId,
                        "You can only list your own notifications");
                patientId = actor.id();
            } else if (actor.hasRole("DOCTOR")) {
                requireSelf(actor, doctorId,
                        "You can only list notifications about your own appointments");
                doctorId = actor.id();
            } else {
                throw new ForbiddenException(
                        "ROLE_NOT_ALLOWED",
                        "Your role cannot list notifications");
            }
        }

        // Exclude absent optional filters before composing the specification.
        List<Specification<Notification>> filters = Stream.of(
                        forPatient(patientId),
                        forDoctor(doctorId),
                        forAppointment(appointmentId),
                        withStatus(status),
                        ofType(type),
                        createdFrom(from),
                        createdBefore(to))
                .filter(Objects::nonNull)
                .toList();

        Specification<Notification> spec = Specification.allOf(filters);

        PageRequest pageable = PageRequest.of(
                Math.max(0, page),
                Math.max(1, Math.min(size, MAX_PAGE_SIZE)),
                Sort.by(Sort.Direction.DESC, "createdAt")
                        .and(Sort.by(Sort.Direction.DESC, "id")));

        return notifications.findAll(spec, pageable);
    }

    @Transactional(readOnly = true)
    public Notification get(CurrentUser actor, Long id) {
        Notification notification = load(id);
        requireParticipant(actor, notification);
        return notification;
    }

    @Transactional(readOnly = true)
    public List<NotificationAttempt> attempts(CurrentUser actor, Long id) {
        requireParticipant(actor, load(id));
        return attempts.findByNotification_IdOrderByAttemptNoAsc(id);
    }

    @Transactional
    public Notification markRead(CurrentUser actor, Long id) {
        Notification notification = load(id);

        if (!actor.hasRole("ADMIN")
                && !(actor.hasRole("PATIENT")
                && actor.id().equals(notification.getPatientId()))) {
            throw new ForbiddenException(
                    "RESOURCE_NOT_OWNED",
                    "Only the addressee can mark a notification as read");
        }

        notification.markRead(LocalDateTime.now(clock));
        return notification;
    }

    @Transactional(readOnly = true)
    public Map<NotificationStatus, Long> summary(CurrentUser actor) {
        requireAdmin(actor);

        Map<NotificationStatus, Long> result =
                new EnumMap<>(NotificationStatus.class);

        for (NotificationStatus status : NotificationStatus.values()) {
            result.put(status, 0L);
        }

        notifications.countGroupedByStatus()
                .forEach(row -> result.put(row.getStatus(), row.getTotal()));

        return result;
    }

    public void requireAdmin(CurrentUser actor) {
        if (!actor.hasRole("ADMIN")) {
            throw new ForbiddenException(
                    "ADMIN_ONLY",
                    "Only administrators can do this");
        }
    }

    private Notification load(Long id) {
        return notifications.findById(id)
                .orElseThrow(() -> new NotFoundException(
                        "NOTIFICATION_NOT_FOUND",
                        "Notification " + id + " not found"));
    }

    private static void requireParticipant(CurrentUser actor, Notification n) {
        if (actor.hasRole("ADMIN")
                || (actor.hasRole("PATIENT")
                && actor.id().equals(n.getPatientId()))
                || (actor.hasRole("DOCTOR")
                && actor.id().equals(n.getDoctorId()))) {
            return;
        }

        throw new ForbiddenException(
                "RESOURCE_NOT_OWNED",
                "You do not have permission to access this notification");
    }

    private static void requireSelf(
            CurrentUser actor,
            Long requestedId,
            String message) {

        if (requestedId != null && !requestedId.equals(actor.id())) {
            throw new ForbiddenException("RESOURCE_NOT_OWNED", message);
        }
    }
}

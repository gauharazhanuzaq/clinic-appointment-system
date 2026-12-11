package kz.clinic.notification.web;

import kz.clinic.notification.domain.Notification;
import kz.clinic.notification.domain.NotificationAttempt;
import kz.clinic.notification.domain.NotificationStatus;
import kz.clinic.notification.domain.NotificationType;
import org.springframework.data.domain.Page;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** Request/response shapes of the public API. Entities never leave the service. */
public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record NotificationResponse(Long id, String eventId, Long appointmentId, Long patientId, Long doctorId,
                                       NotificationType type, NotificationStatus status, String message,
                                       LocalDateTime appointmentDate, LocalDateTime previousAppointmentDate,
                                       int attemptCount, String failureReason, LocalDateTime readAt,
                                       LocalDateTime createdAt, LocalDateTime updatedAt) {

        public static NotificationResponse from(Notification n) {
            return new NotificationResponse(n.getId(), n.getEventId(), n.getAppointmentId(), n.getPatientId(),
                    n.getDoctorId(), n.getType(), n.getStatus(), n.getMessage(), n.getAppointmentDate(),
                    n.getPreviousAppointmentDate(), n.getAttemptCount(), n.getFailureReason(), n.getReadAt(),
                    n.getCreatedAt(), n.getUpdatedAt());
        }
    }

    public record AttemptResponse(int attemptNo, boolean success, String error, LocalDateTime attemptedAt) {

        public static AttemptResponse from(NotificationAttempt a) {
            return new AttemptResponse(a.getAttemptNo(), a.isSuccess(), a.getError(), a.getAttemptedAt());
        }
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

        public static <E, T> PageResponse<T> from(Page<E> page, java.util.function.Function<E, T> mapper) {
            return new PageResponse<>(page.getContent().stream().map(mapper).toList(), page.getNumber(),
                    page.getSize(), page.getTotalElements(), page.getTotalPages());
        }
    }

    public record SummaryResponse(long pending, long sent, long failed) {

        public static SummaryResponse from(Map<NotificationStatus, Long> counts) {
            return new SummaryResponse(counts.getOrDefault(NotificationStatus.PENDING, 0L),
                    counts.getOrDefault(NotificationStatus.SENT, 0L),
                    counts.getOrDefault(NotificationStatus.FAILED, 0L));
        }
    }
}

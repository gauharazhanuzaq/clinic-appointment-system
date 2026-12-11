package kz.clinic.notification.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import kz.clinic.common.security.CurrentUser;
import kz.clinic.notification.domain.NotificationStatus;
import kz.clinic.notification.domain.NotificationType;
import kz.clinic.notification.service.NotificationQueryService;
import kz.clinic.notification.service.NotificationService;
import kz.clinic.notification.web.NotificationDtos.AttemptResponse;
import kz.clinic.notification.web.NotificationDtos.NotificationResponse;
import kz.clinic.notification.web.NotificationDtos.PageResponse;
import kz.clinic.notification.web.NotificationDtos.SummaryResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Public API (through the gateway). The caller's identity comes from the JWT that the shared security filter verified;
 * ownership is checked in {@link NotificationQueryService}.
 */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationQueryService queries;
    private final NotificationService notifications;

    public NotificationController(NotificationQueryService queries, NotificationService notifications) {
        this.queries = queries;
        this.notifications = notifications;
    }

    @Operation(summary = "Search notifications (paged, filtered)",
            description = "A patient sees only their own notifications, a doctor only those about their own appointments.")
    @GetMapping
    public PageResponse<NotificationResponse> search(
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) Long appointmentId,
            @RequestParam(required = false) NotificationStatus status,
            @RequestParam(required = false) NotificationType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return PageResponse.from(
                queries.search(CurrentUser.from(request), patientId, doctorId, appointmentId, status, type, from, to, page, size),
                NotificationResponse::from);
    }

    /** Admin only. Declared before {@code /{id}} for readability; Spring prefers the literal path anyway. */
    @Operation(summary = "Number of notifications per status (admin only)")
    @GetMapping("/summary")
    public SummaryResponse summary(HttpServletRequest request) {
        return SummaryResponse.from(queries.summary(CurrentUser.from(request)));
    }

    @Operation(summary = "One notification")
    @GetMapping("/{id}")
    public NotificationResponse get(@PathVariable Long id, HttpServletRequest request) {
        return NotificationResponse.from(queries.get(CurrentUser.from(request), id));
    }

    @Operation(summary = "Delivery attempts of a notification, oldest first")
    @GetMapping("/{id}/attempts")
    public List<AttemptResponse> attempts(@PathVariable Long id, HttpServletRequest request) {
        return queries.attempts(CurrentUser.from(request), id).stream().map(AttemptResponse::from).toList();
    }

    @Operation(summary = "Mark a delivered notification as read (addressee or admin). Idempotent.")
    @PatchMapping("/{id}/read")
    public NotificationResponse markRead(@PathVariable Long id, HttpServletRequest request) {
        return NotificationResponse.from(queries.markRead(CurrentUser.from(request), id));
    }

    @Operation(summary = "Retry the delivery of a FAILED notification (admin only)",
            description = "409 if the notification is not FAILED or has used all its delivery attempts.")
    @PostMapping("/{id}/retry")
    public NotificationResponse retry(@PathVariable Long id, HttpServletRequest request) {
        queries.requireAdmin(CurrentUser.from(request));
        return NotificationResponse.from(notifications.retry(id));
    }
}

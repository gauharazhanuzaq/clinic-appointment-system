package kz.clinic.appointment.web;

import jakarta.servlet.http.HttpServletRequest;
import kz.clinic.appointment.event.OutboxService;
import kz.clinic.appointment.web.AppointmentDtos.OutboxEventResponse;
import kz.clinic.common.error.ForbiddenException;
import kz.clinic.common.security.CurrentUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Dead-letter handling for events THIS service failed to publish. ADMIN only. */
@RestController
@RequestMapping("/api/appointments/outbox")
public class OutboxAdminController {

    private final OutboxService outbox;

    public OutboxAdminController(OutboxService outbox) {
        this.outbox = outbox;
    }

    @GetMapping("/dead")
    public List<OutboxEventResponse> dead(HttpServletRequest request) {
        requireAdmin(request);
        return outbox.listDead().stream().map(OutboxEventResponse::from).toList();
    }

    /** Puts a DEAD event back into the queue once the cause (e.g. broker outage) is fixed. */
    @PatchMapping("/{id}/requeue")
    public OutboxEventResponse requeue(@PathVariable Long id, HttpServletRequest request) {
        requireAdmin(request);
        return OutboxEventResponse.from(outbox.requeue(id));
    }

    private static void requireAdmin(HttpServletRequest request) {
        if (!CurrentUser.from(request).hasRole("ADMIN")) {
            throw new ForbiddenException("ADMIN_ONLY", "Only administrators can manage failed events");
        }
    }
}

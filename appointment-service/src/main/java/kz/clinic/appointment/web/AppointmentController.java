package kz.clinic.appointment.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import kz.clinic.appointment.domain.AppointmentStatus;
import kz.clinic.appointment.service.AppointmentQueryService;
import kz.clinic.appointment.service.AppointmentService;
import kz.clinic.appointment.web.AppointmentDtos.AppointmentResponse;
import kz.clinic.appointment.web.AppointmentDtos.BookRequest;
import kz.clinic.appointment.web.AppointmentDtos.CancelRequest;
import kz.clinic.appointment.web.AppointmentDtos.RescheduleRequest;
import kz.clinic.common.security.CurrentUser;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Public API (through the gateway). Identity comes from the gateway-verified X-User-Id / X-User-Roles headers
 * and ownership is checked here against the real owner of each appointment (docs/IDENTITY_SERVICE_MIRAS.md).
 *
 * <p>State changes use PATCH on purpose: the gateway lets only PATIENT/ADMIN use POST on /api/appointments
 * (creating), while PATCH is open to PATIENT, DOCTOR and ADMIN, which is what confirm/cancel/reschedule need.
 */
@RestController
@RequestMapping("/api/appointments")
public class AppointmentController {

    private final AppointmentService service;
    private final AppointmentQueryService queries;

    public AppointmentController(AppointmentService service, AppointmentQueryService queries) {
        this.service = service;
        this.queries = queries;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AppointmentResponse book(@Valid @RequestBody BookRequest body, HttpServletRequest request) {
        return AppointmentResponse.from(service.book(CurrentUser.from(request), body.slotId(), body.patientId()));
    }

    @GetMapping("/{id}")
    public AppointmentResponse get(@PathVariable Long id, HttpServletRequest request) {
        return AppointmentResponse.from(service.get(CurrentUser.from(request), id));
    }

    @GetMapping
    public List<AppointmentResponse> list(
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) AppointmentStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return queries.search(CurrentUser.from(request), patientId, doctorId, status, from, to, page, size)
                .stream().map(AppointmentResponse::from).toList();
    }

    /** Doctor of the appointment or admin: PENDING -> CONFIRMED. Idempotent. */
    @PatchMapping("/{id}/confirm")
    public AppointmentResponse confirm(@PathVariable Long id, HttpServletRequest request) {
        return AppointmentResponse.from(service.confirm(CurrentUser.from(request), id));
    }

    /** Patient, doctor of the appointment or admin. Body is optional: {"reason": "..."}. */
    @PatchMapping("/{id}/cancel")
    public AppointmentResponse cancel(@PathVariable Long id, @Valid @RequestBody(required = false) CancelRequest body,
                                      HttpServletRequest request) {
        String reason = body == null ? null : body.reason();
        return AppointmentResponse.from(service.cancel(CurrentUser.from(request), id, reason));
    }

    /** Patient, doctor of the appointment or admin. Same doctor only. */
    @PatchMapping("/{id}/reschedule")
    public AppointmentResponse reschedule(@PathVariable Long id, @Valid @RequestBody RescheduleRequest body,
                                          HttpServletRequest request) {
        return AppointmentResponse.from(service.reschedule(CurrentUser.from(request), id, body.newSlotId()));
    }

    /** Doctor of the appointment or admin: CONFIRMED -> COMPLETED after the start time. */
    @PatchMapping("/{id}/complete")
    public AppointmentResponse complete(@PathVariable Long id, HttpServletRequest request) {
        return AppointmentResponse.from(service.complete(CurrentUser.from(request), id));
    }
}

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
import kz.clinic.common.web.Locations;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping({"/api/v1/appointments", "/api/appointments"})
public class AppointmentController {

    private final AppointmentService service;
    private final AppointmentQueryService queries;

    public AppointmentController(AppointmentService service, AppointmentQueryService queries) {
        this.service = service;
        this.queries = queries;
    }

    @PostMapping
    public ResponseEntity<AppointmentResponse> book(@Valid @RequestBody BookRequest body, HttpServletRequest request) {
        AppointmentResponse created = AppointmentResponse.from(
                service.book(CurrentUser.from(request), body.slotId(), body.patientId()));
        return ResponseEntity.created(Locations.of(request, created.id())).body(created);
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

    @PatchMapping("/{id}/confirm")
    public AppointmentResponse confirm(@PathVariable Long id, HttpServletRequest request) {
        return AppointmentResponse.from(service.confirm(CurrentUser.from(request), id));
    }

    @PatchMapping("/{id}/cancel")
    public AppointmentResponse cancel(@PathVariable Long id, @Valid @RequestBody(required = false) CancelRequest body,
                                      HttpServletRequest request) {
        String reason = body == null ? null : body.reason();
        return AppointmentResponse.from(service.cancel(CurrentUser.from(request), id, reason));
    }


    @PatchMapping("/{id}/reschedule")
    public AppointmentResponse reschedule(@PathVariable Long id, @Valid @RequestBody RescheduleRequest body,
                                          HttpServletRequest request) {
        return AppointmentResponse.from(service.reschedule(CurrentUser.from(request), id, body.newSlotId()));
    }

    @PatchMapping("/{id}/complete")
    public AppointmentResponse complete(@PathVariable Long id, HttpServletRequest request) {
        return AppointmentResponse.from(service.complete(CurrentUser.from(request), id));
    }
}

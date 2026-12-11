package kz.clinic.schedule.schedule;

import jakarta.validation.Valid;
import kz.clinic.schedule.schedule.ScheduleDtos.CreateScheduleRequest;
import kz.clinic.schedule.schedule.ScheduleDtos.ScheduleResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {

    private final ScheduleService service;

    public ScheduleController(ScheduleService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ScheduleResponse create(@Valid @RequestBody CreateScheduleRequest req, jakarta.servlet.http.HttpServletRequest request) {
        kz.clinic.common.security.CurrentUser.from(request).requireSelfOrAnyRole(req.doctorId(), "ADMIN");
        return service.create(req);
    }

    @GetMapping
    public List<ScheduleResponse> search(
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, jakarta.servlet.http.HttpServletRequest request) {
        var actor=kz.clinic.common.security.CurrentUser.from(request);
        if(!actor.hasRole("ADMIN")) {if(doctorId!=null) actor.requireSelfOrAnyRole(doctorId,"ADMIN"); doctorId=actor.id();}
        return service.search(doctorId, roomId, from, to);
    }

    @GetMapping("/{id}")
    public ScheduleResponse get(@PathVariable Long id, jakarta.servlet.http.HttpServletRequest request) {
        var result=service.get(id);
        kz.clinic.common.security.CurrentUser.from(request).requireSelfOrAnyRole(result.doctorId(),"ADMIN");
        return result;
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, jakarta.servlet.http.HttpServletRequest request) {
        kz.clinic.common.security.CurrentUser.from(request).requireSelfOrAnyRole(service.get(id).doctorId(),"ADMIN");
        service.delete(id);
    }
}

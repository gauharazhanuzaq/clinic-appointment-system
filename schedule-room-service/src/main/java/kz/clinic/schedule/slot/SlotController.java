package kz.clinic.schedule.slot;

import kz.clinic.schedule.slot.SlotDtos.AvailabilityResponse;
import kz.clinic.schedule.slot.SlotDtos.SlotResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Public, read-only slot API (exposed through the gateway). */
@RestController
@RequestMapping({"/api/v1/slots", "/api/slots"})
public class SlotController {

    private final SlotService service;

    public SlotController(SlotService service) {
        this.service = service;
    }

    @GetMapping
    public List<SlotResponse> search(
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) SlotStatus status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.search(doctorId, roomId, status, from, to).stream().map(SlotResponse::from).toList();
    }

    @GetMapping("/{id}")
    public SlotResponse get(@PathVariable Long id) {
        return SlotResponse.from(service.get(id));
    }

    @GetMapping("/{id}/availability")
    public AvailabilityResponse availability(@PathVariable Long id) {
        return service.availability(id);
    }
}

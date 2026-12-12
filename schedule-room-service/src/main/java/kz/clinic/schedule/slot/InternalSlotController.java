package kz.clinic.schedule.slot;

import jakarta.validation.Valid;
import kz.clinic.schedule.slot.SlotDtos.AvailabilityResponse;
import kz.clinic.schedule.slot.SlotDtos.SlotReservationRequest;
import kz.clinic.schedule.slot.SlotDtos.SlotResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service API for Appointment Service. NOT routed by the API gateway (only /api/** is),
 * so clients cannot reserve slots directly — they must go through the booking flow.
 */
@RestController
@RequestMapping("/internal/slots")
public class InternalSlotController {

    private final SlotService service;

    public InternalSlotController(SlotService service) {
        this.service = service;
    }

    @GetMapping("/{id}/availability")
    public AvailabilityResponse availability(@PathVariable Long id) {
        return service.availability(id);
    }

    @PostMapping("/{id}/reserve")
    public SlotResponse reserve(@PathVariable Long id, @Valid @RequestBody SlotReservationRequest req) {
        return SlotResponse.from(service.reserve(id, req.appointmentId()));
    }

    @PostMapping("/{id}/release")
    public SlotResponse release(@PathVariable Long id, @Valid @RequestBody SlotReservationRequest req) {
        return SlotResponse.from(service.release(id, req.appointmentId()));
    }
}

package kz.clinic.identity.user;

import kz.clinic.identity.user.UserDtos.AccountCheck;
import org.springframework.web.bind.annotation.*;

/** Internal service-to-service directory endpoint consumed by Schedule Room Service. */
@RestController
@org.springframework.security.access.prepost.PreAuthorize("hasRole('SERVICE')")
@RequestMapping("/internal/doctors")
public class DoctorInternalController {
    private final IdentityService service;
    public DoctorInternalController(IdentityService service){this.service=service;}
    @GetMapping("/{id}") public AccountCheck getDoctor(@PathVariable Long id){return AccountCheck.from(service.getDoctor(id));}
}

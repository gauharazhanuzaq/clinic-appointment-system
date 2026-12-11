package kz.clinic.identity.user;

import kz.clinic.identity.user.UserDtos.UserResponse;
import org.springframework.web.bind.annotation.*;

/** Internal service-to-service directory endpoint consumed by Schedule Room Service. */
@RestController
@RequestMapping("/internal/doctors")
public class DoctorInternalController {
    private final IdentityService service;
    public DoctorInternalController(IdentityService service){this.service=service;}
    @GetMapping("/{id}") public UserResponse getDoctor(@PathVariable Long id){return service.getDoctor(id);}
}

package kz.clinic.identity.user;
import kz.clinic.identity.user.UserDtos.AccountCheck;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/internal/patients")
@PreAuthorize("hasRole('SERVICE')")
public class PatientInternalController {
    private final IdentityService service;
    public PatientInternalController(IdentityService service){this.service=service;}
    @GetMapping("/{id}") public AccountCheck getPatient(@PathVariable Long id){return AccountCheck.from(service.getPatient(id));}
}

package kz.clinic.identity.user;

import jakarta.validation.Valid;
import kz.clinic.identity.user.UserDtos.AuthResponse;
import kz.clinic.identity.user.UserDtos.RegisterRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/patients")
public class PatientController {
    private final IdentityService service;
    public PatientController(IdentityService service) { this.service = service; }
    @PostMapping("/register") @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) { return service.registerPatient(request); }
}

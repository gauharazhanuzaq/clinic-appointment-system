package kz.clinic.identity.user;

import jakarta.validation.Valid;
import kz.clinic.identity.user.UserDtos.AuthResponse;
import kz.clinic.identity.user.UserDtos.RegisterRequest;
import org.springframework.http.ResponseEntity;
import java.net.URI;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/v1/patients", "/api/patients"})
public class PatientController {
    private final IdentityService service;
    public PatientController(IdentityService service) { this.service = service; }
    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        AuthResponse result=service.registerPatient(request);
        return ResponseEntity.created(URI.create("/api/v1/users/"+result.user().id())).body(result);
    }
}

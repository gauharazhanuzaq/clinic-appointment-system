package kz.clinic.identity.user;

import jakarta.validation.Valid;
import kz.clinic.identity.user.UserDtos.AuthResponse;
import kz.clinic.identity.user.UserDtos.DoctorRegisterRequest;
import org.springframework.http.ResponseEntity;
import java.net.URI;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/v1/doctors", "/api/doctors"})
public class DoctorController {
    private final IdentityService service;
    public DoctorController(IdentityService service) { this.service = service; }
    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody DoctorRegisterRequest request) {
        AuthResponse result=service.registerDoctor(request);
        return ResponseEntity.created(URI.create("/api/v1/users/"+result.user().id())).body(result);
    }
}

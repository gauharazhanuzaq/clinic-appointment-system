package kz.clinic.identity.user;

import jakarta.validation.Valid;
import kz.clinic.identity.user.UserDtos.*;
import org.springframework.http.ResponseEntity;
import java.net.URI;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping({"/api/v1/auth", "/api/auth"})
public class AuthController {
    private final IdentityService service;
    public AuthController(IdentityService service){this.service=service;}
    @PostMapping("/register/patient")
    public ResponseEntity<AuthResponse> registerPatient(@Valid @RequestBody RegisterRequest request) {
        AuthResponse result=service.registerPatient(request);
        return ResponseEntity.created(URI.create("/api/v1/users/"+result.user().id())).body(result);
    }
    @PostMapping("/register/doctor")
    public ResponseEntity<AuthResponse> registerDoctor(@Valid @RequestBody DoctorRegisterRequest request) {
        AuthResponse result=service.registerDoctor(request);
        return ResponseEntity.created(URI.create("/api/v1/users/"+result.user().id())).body(result);
    }
    @PostMapping("/login") public AuthResponse login(@Valid @RequestBody LoginRequest request){return service.login(request);}
}

package kz.clinic.identity.user;

import jakarta.validation.Valid;
import kz.clinic.identity.user.UserDtos.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final IdentityService service;
    public AuthController(IdentityService service){this.service=service;}
    @PostMapping("/register/patient") @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse registerPatient(@Valid @RequestBody RegisterRequest request){return service.registerPatient(request);}
    @PostMapping("/register/doctor") @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse registerDoctor(@Valid @RequestBody DoctorRegisterRequest request){return service.registerDoctor(request);}
    @PostMapping("/login") public AuthResponse login(@Valid @RequestBody LoginRequest request){return service.login(request);}
}

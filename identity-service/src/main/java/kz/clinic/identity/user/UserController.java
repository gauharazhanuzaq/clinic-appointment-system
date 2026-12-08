package kz.clinic.identity.user;

import kz.clinic.identity.user.UserDtos.UserResponse;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final IdentityService service;
    public UserController(IdentityService service){this.service=service;}
    @GetMapping("/{id}") public UserResponse getById(@PathVariable Long id){return service.getUser(id);}
}

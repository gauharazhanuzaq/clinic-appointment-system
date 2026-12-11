package kz.clinic.identity.user;
import jakarta.validation.constraints.*;
import kz.clinic.identity.user.UserDtos.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
@RestController
@io.swagger.v3.oas.annotations.security.SecurityRequirement(name="bearerAuth")
@RequestMapping({"/api/v1/users", "/api/users"})
public class UserController {
    private final IdentityService service;
    public UserController(IdentityService service){this.service=service;}
    @GetMapping("/{id}") @PreAuthorize("hasRole('ADMIN') or authentication.name == #id.toString()")
    public UserResponse getById(@PathVariable Long id){return service.getUser(id);}
    @GetMapping @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<UserResponse> search(@RequestParam(required=false) UserRole role,
        @RequestParam(required=false) Boolean active, @RequestParam(required=false) @Size(max=254) String q,
        @RequestParam(defaultValue="0") @Min(0) int page, @RequestParam(defaultValue="20") @Min(1) @Max(100) int size) {
        return service.search(role,active,q,page,size);
    }
    @GetMapping("/{id}/logins") @PreAuthorize("hasRole('ADMIN') or authentication.name == #id.toString()")
    public PageResponse<LoginResponse> history(@PathVariable Long id, @RequestParam(defaultValue="0") @Min(0) int page,
        @RequestParam(defaultValue="20") @Min(1) @Max(100) int size){return service.history(id,page,size);}
}

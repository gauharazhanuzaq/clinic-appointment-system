package kz.clinic.identity.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class UserDtos {
    private UserDtos() {}
    public record RegisterRequest(@NotBlank @Email @Size(max=254) String email,
                                  @NotBlank @Size(min=8,max=72) String password,
                                  @NotBlank @Size(max=80) String firstName,
                                  @NotBlank @Size(max=80) String lastName,
                                  @Size(max=32) String phone) {}
    public record DoctorRegisterRequest(@NotBlank @Email @Size(max=254) String email,
                                        @NotBlank @Size(min=8,max=72) String password,
                                        @NotBlank @Size(max=80) String firstName,
                                        @NotBlank @Size(max=80) String lastName,
                                        @Size(max=32) String phone,
                                        @NotBlank @Size(max=120) String specialization) {}
    public record LoginRequest(@NotBlank @Email @Size(max=254) String email, @NotBlank @Size(max=72) String password) {}
    public record UserResponse(Long id, String email, String firstName, String lastName, String phone,
                               UserRole role, String specialization, boolean active) {
        public static UserResponse from(UserAccount u) { return new UserResponse(u.getId(),u.getEmail(),u.getFirstName(),u.getLastName(),u.getPhone(),u.getRole(),u.getSpecialization(),u.isActive()); }
    }
    public record AccountCheck(Long id, UserRole role, boolean active) {
        static AccountCheck from(UserResponse u){return new AccountCheck(u.id(),u.role(),u.active());}
    }
    public record LoginResponse(Long id, java.time.LocalDateTime loggedInAt) {
        static LoginResponse from(LoginRecord r) { return new LoginResponse(r.getId(),r.getLoggedInAt()); }
    }
    public record PageResponse<T>(java.util.List<T> content, int page, int size, long totalElements, int totalPages) {
        static <T> PageResponse<T> from(org.springframework.data.domain.Page<T> p) {
            return new PageResponse<>(p.getContent(),p.getNumber(),p.getSize(),p.getTotalElements(),p.getTotalPages());
        }
    }
    public record AuthResponse(String accessToken, String tokenType, long expiresInSeconds, UserResponse user) {}
}

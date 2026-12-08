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
    public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {}
    public record UserResponse(Long id, String email, String firstName, String lastName, String phone,
                               UserRole role, String specialization, boolean active) {
        public static UserResponse from(UserAccount u) { return new UserResponse(u.getId(),u.getEmail(),u.getFirstName(),u.getLastName(),u.getPhone(),u.getRole(),u.getSpecialization(),u.isActive()); }
    }
    public record AuthResponse(String accessToken, String tokenType, long expiresInSeconds, UserResponse user) {}
}

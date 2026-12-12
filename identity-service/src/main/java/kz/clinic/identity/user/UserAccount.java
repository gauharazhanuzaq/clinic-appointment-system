package kz.clinic.identity.user;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "users")
public class UserAccount {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(nullable = false, unique = true, length = 254) private String email;
    @Column(name = "password_hash", nullable = false, length = 100) private String passwordHash;
    @Column(name = "first_name", nullable = false, length = 80) private String firstName;
    @Column(name = "last_name", nullable = false, length = 80) private String lastName;
    @Column(length = 32) private String phone;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 16) private UserRole role;
    @Column(length = 120) private String specialization;
    @Column(nullable = false) private boolean active = true;
    @Column(name = "created_at", nullable = false) private LocalDateTime createdAt;
    @Column(name = "updated_at", nullable = false) private LocalDateTime updatedAt;

    @Version @Column(nullable=false) private long version;
    @OneToMany(mappedBy="user", cascade=CascadeType.ALL, orphanRemoval=true)
    private java.util.List<LoginRecord> loginRecords = new java.util.ArrayList<>();
    protected UserAccount() {}
    public UserAccount(String email, String passwordHash, String firstName, String lastName, String phone, UserRole role, String specialization) {
        if (role == null || (role == UserRole.DOCTOR && (specialization == null || specialization.isBlank())))
            throw new kz.clinic.common.error.BadRequestException("SPECIALIZATION_REQUIRED", "Doctors require a specialization");
        this.email=email; this.passwordHash=passwordHash; this.firstName=firstName; this.lastName=lastName;
        this.phone=phone; this.role=role; this.specialization=specialization;
        this.createdAt=LocalDateTime.now(); this.updatedAt=this.createdAt;
    }
    @PreUpdate void touch() { updatedAt=LocalDateTime.now(); }
    public Long getId(){return id;} public String getEmail(){return email;} public String getPasswordHash(){return passwordHash;}
    public String getFirstName(){return firstName;} public String getLastName(){return lastName;} public String getPhone(){return phone;}
    public UserRole getRole(){return role;} public String getSpecialization(){return specialization;} public boolean isActive(){return active;}
    public LocalDateTime getCreatedAt(){return createdAt;} public LocalDateTime getUpdatedAt(){return updatedAt;}
    public LoginRecord recordLogin() {
        if (!active) throw new kz.clinic.common.error.UnauthorizedException("INVALID_CREDENTIALS", "Email or password is incorrect");
        return new LoginRecord(this);
    }
    public void deactivate(){active=false;}
}

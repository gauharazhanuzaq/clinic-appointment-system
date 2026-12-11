package kz.clinic.identity.user;
import kz.clinic.identity.security.JwtService;
import kz.clinic.identity.user.UserDtos.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.*;
@Testcontainers
@SpringBootTest(properties={"clinic.security.admin-email=admin@integration.test","clinic.security.admin-password=integration-test-password"})
@ActiveProfiles("test")
class IdentityPostgresTest {
    @Container static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",postgres::getJdbcUrl); r.add("spring.datasource.username",postgres::getUsername); r.add("spring.datasource.password",postgres::getPassword);
    }
    @Autowired IdentityService service;
    @Autowired UserRepository users;
    @Autowired JwtService jwt;
    @Test void flywayRegistrationLoginHistoryAndSearch() {
        var registered=service.registerPatient(new RegisterRequest("unique-patient@example.org","password123","Patient","Test",null));
        Long id=registered.user().id();
        var login=service.login(new LoginRequest("unique-patient@example.org","password123"));
        assertThat(jwt.verify(login.accessToken()).id()).isEqualTo(id);
        assertThat(users.findById(id).orElseThrow().getPasswordHash()).isNotEqualTo("password123");
        assertThat(service.history(id,0,10).totalElements()).isEqualTo(1);
        assertThat(service.search(UserRole.PATIENT,true,"unique-patient",0,1).content()).extracting(UserResponse::id).containsExactly(id);
        assertThat(service.getPatient(id).active()).isTrue();
    }
    @Test void bootstrapAdminCanLogIn() {
        var login=service.login(new LoginRequest("admin@integration.test","integration-test-password"));
        assertThat(jwt.verify(login.accessToken()).roles()).containsExactly("ADMIN");
    }
}

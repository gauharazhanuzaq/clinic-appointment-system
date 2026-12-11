package kz.clinic.identity.user;
import kz.clinic.common.error.*;
import kz.clinic.identity.security.JwtService;
import kz.clinic.identity.user.UserDtos.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
@ExtendWith(MockitoExtension.class)
class IdentityServiceTest {
    @Mock UserRepository users;
    @Mock LoginRecordRepository logins;
    @Mock PasswordEncoder passwords;
    @Mock JwtService jwt;
    @Mock IdentityMetrics metrics;
    @InjectMocks IdentityService service;
    @Test void patientRegistrationHashesPasswordAndNormalizesEmail() {
        when(passwords.encode("password123")).thenReturn("hash");
        when(users.saveAndFlush(any(UserAccount.class))).thenAnswer(i->i.getArgument(0));
        var result=service.registerPatient(new RegisterRequest("P@Example.org","password123","P","Test",null));
        var captor=ArgumentCaptor.forClass(UserAccount.class);
        verify(users).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getPasswordHash()).isEqualTo("hash");
        assertThat(result.user().email()).isEqualTo("p@example.org");
        assertThat(result.user().role()).isEqualTo(UserRole.PATIENT);
    }
    @Test void duplicateEmailIsConflict() {
        when(users.existsByEmailIgnoreCase("p@example.org")).thenReturn(true);
        assertThatThrownBy(()->service.registerPatient(new RegisterRequest("P@example.org","password123","P","Test",null))).isInstanceOf(ConflictException.class);
        verifyNoInteractions(passwords);
    }
    @Test void successfulLoginWritesHistory() {
        var user=new UserAccount("p@example.org","hash","P","Test",null,UserRole.PATIENT,null);
        when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
        when(passwords.matches("password123","hash")).thenReturn(true);
        when(jwt.issue(user)).thenReturn("jwt");
        assertThat(service.login(new LoginRequest(user.getEmail(),"password123")).accessToken()).isEqualTo("jwt");
        verify(logins).save(any(LoginRecord.class));
    }
    @Test void badPasswordDoesNotWriteHistory() {
        var user=new UserAccount("p@example.org","hash","P","Test",null,UserRole.PATIENT,null);
        when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
        assertThatThrownBy(()->service.login(new LoginRequest(user.getEmail(),"wrong"))).isInstanceOf(UnauthorizedException.class);
        verifyNoInteractions(logins,jwt);
    }
    @Test void inactiveOrWrongRolePatientReturns404() {
        assertThatThrownBy(()->service.getPatient(42L)).isInstanceOf(NotFoundException.class);
        verify(users).findByIdAndRoleAndActiveTrue(42L,UserRole.PATIENT);
    }
}

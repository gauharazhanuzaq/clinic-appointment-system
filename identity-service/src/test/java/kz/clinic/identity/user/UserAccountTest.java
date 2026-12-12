package kz.clinic.identity.user;
import kz.clinic.common.error.BadRequestException;
import kz.clinic.common.error.UnauthorizedException;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class UserAccountTest {
    @Test void doctorNeedsSpecialization() {
        assertThatThrownBy(() -> new UserAccount("d@test.org","hash","D","D",null,UserRole.DOCTOR," "))
            .isInstanceOf(BadRequestException.class);
    }
    @Test void inactiveAccountCannotRecordLogin() {
        var user=new UserAccount("p@test.org","hash","P","P",null,UserRole.PATIENT,null);
        user.deactivate();
        assertThatThrownBy(user::recordLogin).isInstanceOf(UnauthorizedException.class);
    }
    @Test void activeAccountCanRecordLogin() {
        var user=new UserAccount("p@test.org","hash","P","P",null,UserRole.PATIENT,null);
        assertThat(user.recordLogin().getLoggedInAt()).isNotNull();
    }
}

package kz.clinic.identity.security;
import kz.clinic.common.security.JwtTokens;
import org.junit.jupiter.api.Test;
import io.jsonwebtoken.JwtException;
import static org.assertj.core.api.Assertions.*;
class JwtTokensTest {
    private final JwtTokens jwt=new JwtTokens("test-only-jwt-secret-12345678901234567890");
    @Test void expiredTokenIsRejected(){assertThatThrownBy(()->jwt.verify(jwt.issue(7,"x@test.org","PATIENT",-10))).isInstanceOf(JwtException.class);}
    @Test void wrongSigningKeyIsRejected(){var other=new JwtTokens("different-test-key-123456789012345678901");assertThatThrownBy(()->other.verify(jwt.issue(7,"x@test.org","PATIENT",60))).isInstanceOf(JwtException.class);}
}

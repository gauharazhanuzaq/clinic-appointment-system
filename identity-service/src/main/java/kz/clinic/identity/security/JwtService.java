package kz.clinic.identity.security;
import kz.clinic.common.security.CurrentUser;
import kz.clinic.common.security.JwtTokens;
import kz.clinic.identity.user.UserAccount;
import org.springframework.stereotype.Service;
@Service
public class JwtService {
    private final JwtTokens tokens;
    private final long seconds;
    public JwtService(IdentityProperties props) {
        tokens = new JwtTokens(props.jwtSecret()); seconds = Math.multiplyExact(props.accessTokenMinutes(), 60);
    }
    public String issue(UserAccount user) { return tokens.issue(user.getId(), user.getEmail(), user.getRole().name(), seconds); }
    public CurrentUser verify(String token) { return tokens.verify(token); }
    public long expiresInSeconds() { return seconds; }
}

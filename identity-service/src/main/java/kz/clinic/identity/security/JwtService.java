package kz.clinic.identity.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import kz.clinic.identity.user.UserAccount;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;

@Service
public class JwtService {
    private final SecretKey key;
    private final long ttlMinutes;
    public JwtService(@Value("${clinic.security.jwt-secret}") String secret,
                      @Value("${clinic.security.access-token-minutes:60}") long ttlMinutes) {
        if (secret.getBytes(StandardCharsets.UTF_8).length < 32) throw new IllegalArgumentException("JWT_SECRET must contain at least 32 bytes");
        this.key=Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)); this.ttlMinutes=ttlMinutes;
    }
    public String issue(UserAccount user) {
        Instant now=Instant.now(); Instant expires=now.plus(ttlMinutes, ChronoUnit.MINUTES);
        return Jwts.builder().subject(user.getId().toString()).claim("email",user.getEmail())
                .claim("roles", List.of(user.getRole().name())).issuedAt(Date.from(now)).expiration(Date.from(expires))
                .signWith(key).compact();
    }
    public long expiresInSeconds(){return ttlMinutes*60;}
}

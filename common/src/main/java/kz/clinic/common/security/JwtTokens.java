package kz.clinic.common.security;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.Claims;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

public final class JwtTokens {
    private final javax.crypto.SecretKey key;
    public JwtTokens(String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) throw new IllegalArgumentException("JWT_SECRET must be at least 32 bytes");
        key = new SecretKeySpec(bytes, "HmacSHA256");
    }
    public String issue(long id, String email, String role, long seconds) {
        Instant now = Instant.now();
        return Jwts.builder().subject(Long.toString(id)).claim("email", email)
                .claim("roles", List.of(role)).issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(seconds))).signWith(key, Jwts.SIG.HS256).compact();
    }
    public CurrentUser verify(String token) {
        var jwt = Jwts.parser().verifyWith(key).build().parseSignedClaims(token);
        Claims claims = jwt.getPayload();
        if (!"HS256".equals(jwt.getHeader().getAlgorithm()) || claims.getExpiration() == null)
            throw new IllegalArgumentException("Invalid token algorithm or expiry");
        long id = Long.parseLong(claims.getSubject());
        Object raw = claims.get("roles");
        if (id <= 0 || !(raw instanceof List<?> roles) || roles.size() != 1
                || !(roles.getFirst() instanceof String role) || !Set.of("PATIENT", "DOCTOR", "ADMIN").contains(role))
            throw new IllegalArgumentException("Invalid identity claims");
        return new CurrentUser(id, Set.of(role));
    }
    public static boolean internalMatches(String header, String secret) {
        return secret != null && secret.length() >= 32 && header != null && header.startsWith("Bearer ")
            && java.security.MessageDigest.isEqual(header.substring(7).getBytes(StandardCharsets.UTF_8), secret.getBytes(StandardCharsets.UTF_8));
    }
}

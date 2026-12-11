package kz.clinic.identity.security;
import org.springframework.boot.context.properties.ConfigurationProperties;
@ConfigurationProperties("clinic.security")
public record IdentityProperties(String jwtSecret, long accessTokenMinutes, String internalToken,
                                 String corsOrigin, String adminEmail, String adminPassword) {
    public IdentityProperties {
        if (accessTokenMinutes <= 0) throw new IllegalArgumentException("Token TTL must be positive");
        if (internalToken == null || internalToken.length() < 32 || internalToken.equals(jwtSecret))
            throw new IllegalArgumentException("INTERNAL_API_TOKEN must be distinct and at least 32 characters");
    }
}

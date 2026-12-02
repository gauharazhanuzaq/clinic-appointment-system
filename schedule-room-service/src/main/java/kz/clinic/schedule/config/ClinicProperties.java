package kz.clinic.schedule.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param timeZone   clinic local time zone; all slot times are stored as local date-times in this zone
 * @param identity   connection to Identity Service for doctor validation
 */
@ConfigurationProperties(prefix = "clinic")
public record ClinicProperties(String timeZone, Identity identity) {

    public ClinicProperties {
        if (timeZone == null || timeZone.isBlank()) {
            timeZone = "Asia/Almaty";
        }
        if (identity == null) {
            identity = new Identity(false, "http://identity-service:8081");
        }
    }

    /**
     * @param doctorValidationEnabled when false, doctorId is accepted as-is (useful until Identity Service exposes its endpoint)
     * @param baseUrl                 Identity Service base URL
     */
    public record Identity(boolean doctorValidationEnabled, String baseUrl) {
    }
}

package kz.clinic.appointment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import kz.clinic.appointment.config.ClinicProperties;
import kz.clinic.common.error.BadRequestException;
import kz.clinic.common.error.ServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;

/**
 * Validates patient and doctor accounts in Identity Service.
 *
 * <ul>
 *   <li>Doctor: {@code GET /internal/doctors/{id}} (only active doctors are returned).</li>
 *   <li>Patient: Identity Service has no internal patient endpoint yet, so {@code GET /api/users/{id}} is called
 *       directly on the service (not via the gateway) and role/active are checked here.
 *       Proposal for Мирас: add {@code GET /internal/patients/{id}} and switch this one line.</li>
 * </ul>
 * 404 = the account does not exist (400 for the caller). Anything else = Identity Service unavailable (503).
 */
@Component
public class IdentityClient {

    private static final Logger log = LoggerFactory.getLogger(IdentityClient.class);

    private final RestClient client;

    public IdentityClient(ClinicProperties props, RestClient.Builder builder) {
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(2));
        rf.setReadTimeout(Duration.ofSeconds(3));
        this.client = builder.baseUrl(props.identity().baseUrl()).requestFactory(rf).build();
    }

    public void requireDoctor(Long doctorId) {
        try {
            client.get().uri("/internal/doctors/{id}", doctorId).retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            throw new BadRequestException("DOCTOR_NOT_FOUND", "Doctor " + doctorId + " does not exist");
        } catch (RestClientException e) {
            log.warn("Doctor check for {} failed: {}", doctorId, e.getMessage());
            throw unavailable();
        }
    }

    public void requirePatient(Long patientId) {
        UserInfo user;
        try {
            user = client.get().uri("/api/users/{id}", patientId).retrieve().body(UserInfo.class);
        } catch (HttpClientErrorException.NotFound e) {
            throw new BadRequestException("PATIENT_NOT_FOUND", "Patient " + patientId + " does not exist");
        } catch (RestClientException e) {
            log.warn("Patient check for {} failed: {}", patientId, e.getMessage());
            throw unavailable();
        }
        if (user == null || !"PATIENT".equals(user.role()) || !user.active()) {
            throw new BadRequestException("PATIENT_NOT_FOUND", "Patient " + patientId + " does not exist or is inactive");
        }
    }

    private static ServiceUnavailableException unavailable() {
        return new ServiceUnavailableException("IDENTITY_UNAVAILABLE", "Cannot verify account: Identity Service unavailable");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record UserInfo(Long id, String role, boolean active) {
    }
}

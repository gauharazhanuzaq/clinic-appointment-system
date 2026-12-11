package kz.clinic.appointment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import kz.clinic.appointment.config.ClinicProperties;
import kz.clinic.common.error.BadRequestException;
import kz.clinic.common.error.ServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Validates patient and doctor accounts in Identity Service.
 *
 * <ul>
 *   <li>Doctor: {@code GET /internal/doctors/{id}} (only active doctors are returned).</li>
 *   <li>Patient: {@code GET /internal/patients/{id}} (only active patients are returned).</li>
 * </ul>
 * Both calls are sent with the internal bearer token ({@code INTERNAL_API_TOKEN}), see {@link InternalRestClients}.
 * 404 = the account does not exist (400 for the caller). Anything else (including 401/403 from a wrong token)
 * = Identity Service unavailable (503), the real reason is in the log.
 */
@Component
public class IdentityClient {

    private static final Logger log = LoggerFactory.getLogger(IdentityClient.class);

    private final RestClient client;

    public IdentityClient(ClinicProperties props, RestClient.Builder builder,
                          @Value("${INTERNAL_API_TOKEN}") String internalToken) {
        this.client = InternalRestClients.create(builder, props.identity().baseUrl(), internalToken);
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
            user = client.get().uri("/internal/patients/{id}", patientId).retrieve().body(UserInfo.class);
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

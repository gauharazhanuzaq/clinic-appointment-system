package kz.clinic.appointment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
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

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class IdentityClient {

    private static final Logger log = LoggerFactory.getLogger(IdentityClient.class);

    private final RestClient client;
    private final CircuitBreaker breaker;
    private final Clock clock;
    private final Duration verifiedTtl;
    private final Map<String, Instant> verified = new ConcurrentHashMap<>();

    public IdentityClient(ClinicProperties props, RestClient.Builder builder,
                          @Value("${INTERNAL_API_TOKEN}") String internalToken,
                          CircuitBreakerRegistry breakers, Clock clock) {
        this.client = InternalRestClients.create(builder, props.identity().baseUrl(), internalToken);
        this.clock = clock;
        this.verifiedTtl = Duration.ofMinutes(props.resilience().verifiedAccountTtlMinutes());
        this.breaker = breakers.circuitBreaker("identity");
        this.breaker.getEventPublisher().onStateTransition(
                e -> log.warn("Circuit breaker 'identity': {}", e.getStateTransition()));
    }

    public void requireDoctor(Long doctorId) {
        guarded("DOCTOR", doctorId, () -> checkDoctor(doctorId));
    }

    public void requirePatient(Long patientId) {
        guarded("PATIENT", patientId, () -> checkPatient(patientId));
    }

    private void guarded(String role, Long id, Runnable check) {
        String key = role + ":" + id;
        try {
            breaker.executeRunnable(check);
            verified.put(key, clock.instant());
        } catch (CallNotPermittedException | ServiceUnavailableException e) {
            if (recentlyVerified(key)) {
                log.warn("Identity Service unavailable ({}): accepting {} {} verified earlier",
                        e instanceof CallNotPermittedException ? "circuit open" : e.getMessage(), role, id);
                return;
            }
            throw unavailable();
        }
    }

    private boolean recentlyVerified(String key) {
        Instant at = verified.get(key);
        if (at == null) {
            return false;
        }
        if (at.plus(verifiedTtl).isBefore(clock.instant())) {
            verified.remove(key);
            return false;
        }
        return true;
    }

    private void checkDoctor(Long doctorId) {
        try {
            client.get().uri("/internal/doctors/{id}", doctorId).retrieve().toBodilessEntity();
        } catch (HttpClientErrorException.NotFound e) {
            verified.remove("DOCTOR:" + doctorId);
            throw new BadRequestException("DOCTOR_NOT_FOUND", "Doctor " + doctorId + " does not exist");
        } catch (RestClientException e) {
            log.warn("Doctor check for {} failed: {}", doctorId, e.getMessage());
            throw unavailable();
        }
    }

    private void checkPatient(Long patientId) {
        UserInfo user;
        try {
            user = client.get().uri("/internal/patients/{id}", patientId).retrieve().body(UserInfo.class);
        } catch (HttpClientErrorException.NotFound e) {
            verified.remove("PATIENT:" + patientId);
            throw new BadRequestException("PATIENT_NOT_FOUND", "Patient " + patientId + " does not exist");
        } catch (RestClientException e) {
            log.warn("Patient check for {} failed: {}", patientId, e.getMessage());
            throw unavailable();
        }
        if (user == null || !"PATIENT".equals(user.role()) || !user.active()) {
            verified.remove("PATIENT:" + patientId);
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

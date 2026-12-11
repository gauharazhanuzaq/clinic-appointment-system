package kz.clinic.schedule.doctor;

import kz.clinic.common.error.BadRequestException;
import kz.clinic.common.error.ServiceUnavailableException;
import kz.clinic.schedule.config.ClinicProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class DoctorDirectoryConfig {

    private static final Logger log = LoggerFactory.getLogger(DoctorDirectoryConfig.class);

    /**
     * Calls {@code GET {identity}/internal/doctors/{id}}: 200 = doctor exists, 404 = no such doctor.
     * This endpoint is implemented in Identity and requires the internal bearer credential.
     * Disabled by default (clinic.identity.doctor-validation-enabled=false) so this service works standalone.
     */
    @Bean
    public DoctorDirectory doctorDirectory(ClinicProperties props, RestClient.Builder builder, @org.springframework.beans.factory.annotation.Value("${INTERNAL_API_TOKEN}") String internalToken) {
        if (!props.identity().doctorValidationEnabled()) {
            log.warn("Doctor validation against Identity Service is DISABLED — any doctorId is accepted");
            return doctorId -> { };
        }
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(2));
        rf.setReadTimeout(Duration.ofSeconds(3));
        RestClient client = builder.baseUrl(props.identity().baseUrl()).defaultHeader("Authorization", "Bearer " + internalToken).requestFactory(rf).build();
        return doctorId -> {
            try {
                client.get().uri("/internal/doctors/{id}", doctorId).retrieve().toBodilessEntity();
            } catch (HttpClientErrorException.NotFound e) {
                throw new BadRequestException("DOCTOR_NOT_FOUND", "Doctor " + doctorId + " does not exist");
            } catch (org.springframework.web.client.RestClientException e) {
                log.warn("Doctor check for {} failed: {}", doctorId, e.getMessage());
                throw new ServiceUnavailableException("IDENTITY_UNAVAILABLE",
                        "Cannot verify doctor: Identity Service unavailable");
            }
        };
    }
}

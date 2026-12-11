package kz.clinic.appointment.client;

import kz.clinic.appointment.config.ClinicProperties;
import kz.clinic.common.error.BadRequestException;
import kz.clinic.common.error.ConflictException;
import kz.clinic.common.error.NotFoundException;
import kz.clinic.common.error.ServiceUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.json.JsonMapper;

import java.util.function.Supplier;

/**
 * Calls the internal API of Schedule &amp; Room Service (docs/SCHEDULE_ROOM_SERVICE.md).
 *
 * <p>Error model (this matters for the saga):
 * <ul>
 *   <li>{@link ConflictException} / {@link NotFoundException} / {@link BadRequestException}: Schedule Service answered
 *       and <b>definitely refused</b>, nothing changed there.</li>
 *   <li>{@link ServiceUnavailableException}: timeout, connection error or 5xx. The outcome is <b>unknown</b>
 *       (the reservation may or may not have been applied), so callers must compensate.</li>
 * </ul>
 * Reserve and release are idempotent on the Schedule side, so every call here is safe to retry.
 * Every call is sent with the internal bearer token, see {@link InternalRestClients}.
 */
@Component
public class ScheduleClient {

    private static final Logger log = LoggerFactory.getLogger(ScheduleClient.class);

    private final RestClient client;
    private final JsonMapper json;

    public ScheduleClient(ClinicProperties props, RestClient.Builder builder, JsonMapper json,
                          @Value("${INTERNAL_API_TOKEN}") String internalToken) {
        this.client = InternalRestClients.create(builder, props.schedule().baseUrl(), internalToken);
        this.json = json;
    }

    public SlotAvailability availability(Long slotId) {
        return call(() -> client.get()
                .uri("/internal/slots/{id}/availability", slotId)
                .retrieve()
                .body(SlotAvailability.class));
    }

    /** Reserves the slot for the appointment. Repeating the call with the same appointmentId is safe. */
    public void reserve(Long slotId, Long appointmentId) {
        call(() -> client.post()
                .uri("/internal/slots/{id}/reserve", slotId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new ReservationBody(appointmentId))
                .retrieve()
                .toBodilessEntity());
    }

    /**
     * Releases the slot. Idempotent. If the slot is gone or already belongs to someone else there is nothing
     * for us to release, so that is treated as success (important for compensation that is retried).
     */
    public void release(Long slotId, Long appointmentId) {
        try {
            call(() -> client.post()
                    .uri("/internal/slots/{id}/release", slotId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new ReservationBody(appointmentId))
                    .retrieve()
                    .toBodilessEntity());
        } catch (NotFoundException e) {
            log.info("Release of slot {} skipped: slot no longer exists", slotId);
        } catch (ConflictException e) {
            if ("SLOT_RESERVED_BY_OTHER".equals(e.getCode())) {
                log.info("Release of slot {} skipped: it is held by another appointment", slotId);
            } else {
                throw e;
            }
        }
    }

    private <T> T call(Supplier<T> action) {
        try {
            return action.get();
        } catch (HttpStatusCodeException e) {
            throw translate(e);
        } catch (RestClientException e) {
            log.warn("Schedule Service call failed: {}", e.getMessage());
            throw new ServiceUnavailableException("SCHEDULE_UNAVAILABLE", "Schedule Service is unavailable");
        }
    }

    private RuntimeException translate(HttpStatusCodeException e) {
        RemoteError err = RemoteErrors.parse(json, e);
        HttpStatus status = HttpStatus.resolve(e.getStatusCode().value());
        if (status == HttpStatus.NOT_FOUND) {
            return new NotFoundException(RemoteErrors.codeOr(err, "SLOT_NOT_FOUND"),
                    RemoteErrors.messageOr(err, "Slot not found"));
        }
        if (status == HttpStatus.CONFLICT) {
            return new ConflictException(RemoteErrors.codeOr(err, "SLOT_CONFLICT"),
                    RemoteErrors.messageOr(err, "Slot conflict"));
        }
        if (status == HttpStatus.UNAUTHORIZED || status == HttpStatus.FORBIDDEN) {
            // Our own credential was refused: a configuration problem, not a business answer about the slot.
            log.error("Schedule Service rejected the internal token ({}): check INTERNAL_API_TOKEN", e.getStatusCode());
            return new ServiceUnavailableException("SCHEDULE_UNAVAILABLE", "Schedule Service is unavailable");
        }
        if (e.getStatusCode().is5xxServerError()) {
            log.warn("Schedule Service answered {}", e.getStatusCode());
            return new ServiceUnavailableException("SCHEDULE_UNAVAILABLE", "Schedule Service is unavailable");
        }
        return new BadRequestException(RemoteErrors.codeOr(err, "SCHEDULE_REQUEST_REJECTED"),
                RemoteErrors.messageOr(err, "Schedule Service rejected the request"));
    }

    private record ReservationBody(Long appointmentId) {
    }
}

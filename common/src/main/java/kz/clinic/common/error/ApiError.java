package kz.clinic.common.error;

import java.time.Instant;
import java.util.List;

/**
 * The one error body every service returns. Clients (and the gateway) can rely on this shape.
 *
 * @param timestamp when the error happened (UTC)
 * @param status    HTTP status code
 * @param error     machine-readable code, e.g. SLOT_ALREADY_RESERVED
 * @param message   human-readable message
 * @param path      request path
 * @param details   field-level validation errors, empty otherwise
 */
public record ApiError(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        List<FieldViolation> details
) {
    public record FieldViolation(String field, String message) {
    }
}

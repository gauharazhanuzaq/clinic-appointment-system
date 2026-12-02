package kz.clinic.common.error;

/** Maps to HTTP 403. */
public class ForbiddenException extends ClinicException {

    public ForbiddenException(String message) {
        super("FORBIDDEN", message);
    }

    public ForbiddenException(String code, String message) {
        super(code, message);
    }
}

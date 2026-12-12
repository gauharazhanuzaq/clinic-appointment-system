package kz.clinic.common.error;

/** Maps to HTTP 400. */
public class BadRequestException extends ClinicException {

    public BadRequestException(String message) {
        super("BAD_REQUEST", message);
    }

    public BadRequestException(String code, String message) {
        super(code, message);
    }
}

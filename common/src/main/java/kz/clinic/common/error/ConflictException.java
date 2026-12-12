package kz.clinic.common.error;

/** Maps to HTTP 409. */
public class ConflictException extends ClinicException {

    public ConflictException(String message) {
        super("CONFLICT", message);
    }

    public ConflictException(String code, String message) {
        super(code, message);
    }
}

package kz.clinic.common.error;

/** Maps to HTTP 404. */
public class NotFoundException extends ClinicException {

    public NotFoundException(String message) {
        super("NOT_FOUND", message);
    }

    public NotFoundException(String code, String message) {
        super(code, message);
    }
}

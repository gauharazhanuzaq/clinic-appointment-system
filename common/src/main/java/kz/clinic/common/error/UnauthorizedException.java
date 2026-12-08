package kz.clinic.common.error;

/** Maps to HTTP 401. */
public class UnauthorizedException extends ClinicException {
    public UnauthorizedException(String code, String message) { super(code, message); }
}

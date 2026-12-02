package kz.clinic.common.error;

/**
 * Base class for business errors. Each subclass maps to one HTTP status in {@link kz.clinic.common.web.GlobalExceptionHandler}.
 * {@code code} is a stable machine-readable value (UPPER_SNAKE_CASE) that other services may switch on.
 */
public abstract class ClinicException extends RuntimeException {

    private final String code;

    protected ClinicException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}

package kz.clinic.common.error;

/** Maps to HTTP 503: a downstream service needed for this request is unreachable. */
public class ServiceUnavailableException extends ClinicException {

    public ServiceUnavailableException(String code, String message) {
        super(code, message);
    }
}

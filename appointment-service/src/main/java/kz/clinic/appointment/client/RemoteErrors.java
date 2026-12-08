package kz.clinic.appointment.client;

import org.springframework.web.client.HttpStatusCodeException;
import tools.jackson.databind.json.JsonMapper;

/** Helper for reading the error code out of a failed REST call to another service. */
final class RemoteErrors {

    private RemoteErrors() {
    }

    static RemoteError parse(JsonMapper json, HttpStatusCodeException e) {
        try {
            String raw = e.getResponseBodyAsString();
            if (raw == null || raw.isBlank()) {
                return RemoteError.empty();
            }
            RemoteError parsed = json.readValue(raw, RemoteError.class);
            return parsed == null ? RemoteError.empty() : parsed;
        } catch (RuntimeException ex) {
            return RemoteError.empty();
        }
    }

    static String codeOr(RemoteError error, String fallback) {
        return error.error() == null || error.error().isBlank() ? fallback : error.error();
    }

    static String messageOr(RemoteError error, String fallback) {
        return error.message() == null || error.message().isBlank() ? fallback : error.message();
    }
}

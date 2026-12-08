package kz.clinic.appointment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** The shared error body of every service (kz.clinic.common.error.ApiError); only the fields we need. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteError(String error, String message) {

    public static RemoteError empty() {
        return new RemoteError(null, null);
    }
}

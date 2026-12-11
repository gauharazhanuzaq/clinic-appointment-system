package kz.clinic.appointment.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RemoteError(String error, String message) {

    public static RemoteError empty() {
        return new RemoteError(null, null);
    }
}

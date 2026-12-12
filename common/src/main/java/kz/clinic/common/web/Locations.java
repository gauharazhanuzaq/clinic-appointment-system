package kz.clinic.common.web;

import jakarta.servlet.http.HttpServletRequest;

import java.net.URI;

/**
 * Builds the {@code Location} header of a 201 Created answer: the URL of the collection the client posted to plus
 * the id of the new resource, e.g. {@code POST /api/v1/appointments} -> {@code /api/v1/appointments/42}.
 * The URI is relative on purpose: behind the gateway the service does not know the public host name.
 */
public final class Locations {

    private Locations() {
    }

    public static URI of(HttpServletRequest request, Object id) {
        String path = request.getRequestURI();
        if (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return URI.create(path + "/" + id);
    }
}

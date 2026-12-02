package kz.clinic.common.web;

/**
 * Header names shared across services. The gateway sets the X-User-* headers after validating the JWT
 * (owner of that filter: Мирас). Downstream services must not trust these headers from anything except the gateway.
 */
public final class Headers {

    public static final String CORRELATION_ID = "X-Correlation-Id";
    public static final String USER_ID = "X-User-Id";
    public static final String USER_ROLES = "X-User-Roles";

    private Headers() {
    }
}

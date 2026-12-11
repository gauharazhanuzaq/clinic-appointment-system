# ADR-0005: JWT checked at the gateway and again in each service; internal token for `/internal`

Status: Accepted

## Context
Clients log in at Identity and call other services through the gateway. A service must not trust an `X-User-Id` header just because it exists, and services call each other without a user.

## Decision
* Identity issues an HS256 **JWT** with the user id and exactly one role (`PATIENT`, `DOCTOR` or `ADMIN`).
* The **gateway** verifies the token, applies the role rules, removes any `X-User-*` headers sent by the client and adds a correlation id.
* **Each service** runs `DownstreamSecurityFilter` (module `common`, enabled by `clinic.security.downstream-enabled`). It verifies the same JWT again and builds `X-User-Id` / `X-User-Roles` from the token itself. A request that bypasses the gateway (for example from another container) is still refused.
* Ownership (a patient sees only their own appointments) is checked in service code.
* **Service-to-service** calls use `/internal/**` with a static `INTERNAL_API_TOKEN`. The gateway does not route `/internal`, and the token must be at least 32 characters and different from the JWT secret. Both secrets come from the environment (`.env`), never from the repository.
* Errors are always JSON in the shared `ApiError` format with 401 (no or bad token) or 403 (known user, not allowed).

## Alternatives considered
* **Trust the gateway only:** simple, but one misconfigured port exposes every service.
* **OAuth2 resource server with Spring Security in each service:** the standard answer, but heavier; our own filter is about 60 lines in one shared module and is easy to test.
* **mTLS between services:** the strongest, but certificate management is out of scope.
* **Asymmetric JWT (RS256):** services would need only the public key. We use one shared secret for simplicity; a service that knows the secret could also issue tokens.

## Consequences
* (+) Defence in depth; the rules are tested without a database (`AppointmentSecurityTest`, `NotificationControllerTest`).
* (−) The gateway and the filter both contain the role rules; they must be kept in sync. The shared secret must be rotated in every service at once.
* (−) A stolen JWT works until it expires; there is no revocation list.

# Identity Service — Мирас

## Implemented scope
- Patient and doctor registration with server-assigned roles.
- Email/password login; passwords are stored as BCrypt hashes.
- Signed JWT access tokens with subject (user id), email, roles, issued-at and expiration claims.
- User profile lookup and an internal doctor directory endpoint.
- API Gateway JWT validation, removal of client-supplied identity headers (existing CorrelationIdFilter), and trusted `X-User-Id` / `X-User-Roles` propagation.
- Role checks and basic resource-owner checks at the gateway.
- `CurrentUser` helper in `common` for downstream services to enforce resource ownership at the service layer.

## Public API
- `POST /api/patients/register`
- `POST /api/doctors/register`
- (Compatibility aliases) `POST /api/auth/register/patient` and `POST /api/auth/register/doctor`
- `POST /api/auth/login`
- `GET /api/users/{id}` (self or ADMIN at gateway)
- `GET /internal/doctors/{id}` (service-to-service; not routed by gateway)

All public API calls go through `http://localhost:8080`. Registration/login are public; protected routes require `Authorization: Bearer <accessToken>`.

## Database
Flyway migration `identity-service/src/main/resources/db/migration/V1__create_identity_tables.sql` creates `users`. JPA uses `ddl-auto: validate`.

## Configuration
`JWT_SECRET` must be at least 32 UTF-8 bytes and must be identical in Identity Service and API Gateway. `JWT_ACCESS_TOKEN_MINUTES` controls token lifetime.

## Important integration note
The gateway performs edge authentication/role checks and injects trusted identity headers. This is not a substitute for checking ownership inside each business service. Appointment/notification/schedule controllers must call `CurrentUser.from(request)` and enforce ownership against the actual resource owner before returning or changing a resource. Internal endpoints remain outside the public gateway routes.

## Downstream ownership integration

Business services receive the gateway-verified `X-User-Id` and `X-User-Roles` headers. They must check the actual database resource owner (not assume a URL resource id is a user id). Example in a servlet controller/service:

```java
CurrentUser actor = CurrentUser.from(request);
Appointment appointment = appointmentService.get(id);
actor.requireSelfOrAnyRole(appointment.getPatientId(), "DOCTOR", "ADMIN");
```

Use `actor.hasRole("DOCTOR")` / `actor.hasRole("ADMIN")` for role-only operations. The shared helper is in `common/src/main/java/kz/clinic/common/security/CurrentUser.java`. The gateway strips any client-provided identity headers before it adds claims from the verified JWT.

`ADMIN` is a supported role but cannot be self-assigned through public registration. Provision administrator accounts through a controlled database/administrative process.

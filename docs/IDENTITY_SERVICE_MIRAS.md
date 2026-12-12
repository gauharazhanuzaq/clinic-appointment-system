# Identity Service — Мирас / Security Lead

## Run

Copy `.env.example` to `.env`, replace JWT_SECRET and INTERNAL_API_TOKEN with two different random values (at least 32 characters) and set ADMIN_EMAIL / ADMIN_PASSWORD. The values in `.env.example` are local placeholders, NOT production secrets. ADMIN_PASSWORD is at least 12 characters and at most 72 UTF-8 bytes. Never commit `.env`. For a standalone IDE launch export DB_URL, DB_USER, DB_PASSWORD, JWT_SECRET, INTERNAL_API_TOKEN (plus optional ADMIN_*). Profiles: dev (default), docker, test. For Docker use `docker compose up -d --build`. Do not reset existing database volumes to apply migrations; Flyway applies V2 automatically. Existing emails differing only by case would require deduplication before V2.

## Public API (via gateway, port 8080)

| Method | Path | Authorization | Status |
|---|---|---|---|
| POST | /api/v1/auth/register/patient | public | 201 + Location |
| POST | /api/v1/auth/register/doctor | public | 201 + Location |
| POST | /api/v1/auth/login | public | 200 |
| GET | /api/v1/users/{id} | self or ADMIN | 200 |
| GET | /api/v1/users?role=PATIENT&active=true&q=ali&page=0&size=20 | ADMIN | 200 |
| GET | /api/v1/users/{id}/logins?page=0&size=20 | self or ADMIN | 200 |

Legacy unversioned Identity routes remain compatible, including `/api/patients/register` and `/api/doctors/register`. Search is case-insensitive (email, first or last name), optional role/active filters, page starts at zero, size 1–100. Response contains content, page, size, totalElements and totalPages. No password hashes are serialized. Login history is added on successful password login only, not registration.

`ADMIN` is provisioned idempotently on startup from ADMIN_EMAIL / ADMIN_PASSWORD using BCrypt. No public registration can create ADMIN, and an existing non-admin account is never promoted automatically. Changing the env password does not rotate an existing administrator password. Public doctor registration is retained from the original contract; production credential verification would need a separate approval workflow.

## Internal API (not routed by gateway)

GET /internal/doctors/{id} and GET /internal/patients/{id} accept `Authorization: Bearer <INTERNAL_API_TOKEN>` and return only id, role and active for active accounts with the required role. Missing/wrong credentials fail; a valid user JWT does not grant internal access. The internal credential is distinct from the HS256 signing key. Appointment IdentityClient and Schedule DoctorDirectory send this credential; Appointment patient validation no longer calls `/api/users/{id}`. Appointment ScheduleClient sends the credential to internal slot endpoints. The shared credential is scoped to this demo network; a production system should use separate per-service credentials and TLS.

## JWT / security

Access tokens use HS256, numeric subject, email, one of PATIENT/DOCTOR/ADMIN, expiry. Identity verifies JWT with a stateless Spring Security chain and method-level `@PreAuthorize`. Gateway verifies signature and expiry, rejects missing token for business API, strips forged identity headers, forwards the Authorization header, and supports versioned identity routes. A shared servlet filter in common independently validates JWT in Appointment, Schedule and Notification, and reconstructs trusted identity headers; it authenticates internal calls separately. Appointment keeps existing resource ownership rules; Schedule controller checks actual doctor owner. Gateway CORS and Identity CORS use one configurable origin. User access tokens remain valid until their configured TTL; there is no revocation/refresh mechanism in this mandatory implementation.

## Persistence and tests

- `UserAccount` 1:N `LoginRecord` (`login_records.user_id` FK), indexed login history, optimistic version on users. V1 unchanged; V2 adds version, case-insensitive unique email index, and login history table. Admin bootstrap intentionally uses env rather than a hard-coded password/seed SQL.
- Unit tests: domain invariants, BCrypt invocation, duplicate email, login and lookup; JWT expiry/wrong signing key.
- `@WebMvcTest`: register/validation, 401, 403, self, ADMIN search, internal service token.
- Testcontainers: PostgreSQL with Flyway, real registration/login/history/search and admin provisioning.

```bash
mvn -pl identity-service -am test
mvn -pl identity-service -am verify
mvn verify
```

Docker must be running for the PostgreSQL integration test. `http/identity.http` has a manual gateway scenario. Health readiness includes db, metrics at `/actuator/prometheus` (`clinic_identity_logins_success_total`), structured identity logs and a common correlation-id filter. Prometheus server/scrape configuration and aggregated gateway Swagger are still team/platform deliverables.

## Verification limits

This patch was prepared against the supplied source tree; no Maven build, Docker run or actual HTTP response was executed in the editing environment. Original parent POM uses Spring Boot 4.2.0 / Spring Cloud 2026.0.0, whereas the course requires Spring Boot 3.x. A coordinated team migration is necessary if the instructor requires 3.x; do not change the parent version alone. Appointment had a missing package declaration and commented-out datasource/Kafka settings; these were corrected to unblock the integration. Other team infrastructure issues remain (e.g. no Prometheus service). See `IDENTITY_REQUIREMENTS_AUDIT.md` for the checklist. No Git commits or tags were fabricated. Review and understand the changes before committing them, as the course requires authorship and live defence.

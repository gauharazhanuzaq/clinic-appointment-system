# clinic-appointment-system

Microservices system for clinic appointments. Team, roles and the domain are in [TEAM.md](TEAM.md).

## Quick start

Requirements: Docker (with Compose). Java 21 and Maven 3.9 are only needed for building outside Docker.

```bash
cp .env.example .env           # edit local credentials before starting
docker compose up -d --build   # first run takes a few minutes
docker compose ps              # wait until everything is "healthy"
```

API entry point: http://localhost:8080 (versioned paths `/api/v1/...`). See `http/identity.http` for login and authenticated requests.

Swagger UI for **all** services: http://localhost:8080/swagger-ui.html. Pick a service in the top-right list; press *Authorize* and paste the `accessToken` from `POST /api/v1/auth/login`.

Metrics: http://localhost:9090 (Prometheus, *Status → Targets* must show every service as UP). Kafka UI (optional): `docker compose --profile tools up -d`, http://localhost:8090.

## Demo data

On the first start every service fills its database with demo data (repeatable Flyway migrations in
`src/main/resources/db/seed/`; the `test` profile does not load them). The ids match across services.
The ADMIN account is created from `ADMIN_EMAIL` / `ADMIN_PASSWORD` in `.env`.

All demo users have the password **`Demo12345!`** (local demo only).

| id | Email | Role | Notes |
|---|---|---|---|
| 1000 | aruzhan.patient@clinic.demo | PATIENT | appointments 9001, 9002 (2030), 9008 (completed) |
| 1001 | daniyar.patient@clinic.demo | PATIENT | 9003 (tomorrow, confirmed), 9006 (completed) |
| 1002 | madina.patient@clinic.demo | PATIENT | 9004 (pending), 9007 (cancelled) |
| 1003 | yerlan.patient@clinic.demo | PATIENT | 9005 (in 3 days, confirmed) |
| 1004 | inactive.patient@clinic.demo | PATIENT | inactive account (login refused) |
| 2000 | asel.doctor@clinic.demo | DOCTOR | General Practitioner, room R-101 |
| 2001 | nurlan.doctor@clinic.demo | DOCTOR | Cardiologist, room R-102 |
| 2002 | dana.doctor@clinic.demo | DOCTOR | Pediatrician, room R-201 |
| 2003 | timur.doctor@clinic.demo | DOCTOR | Neurologist, room R-202 |
| 2004 | gulnara.doctor@clinic.demo | DOCTOR | Dermatologist, no schedules yet |

Schedules: doctors 2000–2003 work 09:00–13:00 (30-minute slots) for the next 5 days and one day last week;
doctor 2000 also on 2030-01-10/11. Dates are relative to the day the database was created, so there are
always free slots to book. To reset all data: `docker compose down -v`.

## Docs

Design and decisions (start here for the defence):

- [docs/architecture.md](docs/architecture.md): components, data ownership, Kafka topics, security, resilience, deployment.
- [docs/flow.md](docs/flow.md): booking, cancellation and the schedule-withdrawn compensation, as sequence diagrams, plus the demo script.
- [docs/adr/](docs/adr/README.md): architecture decision records (database per service, Kafka, outbox, saga, JWT, Resilience4j, API versioning, consumer retry and DLT).
- [docs/event-contracts.md](docs/event-contracts.md): every event, field by field.

Per service:

- [docs/APPOINTMENT_SERVICE.md](docs/APPOINTMENT_SERVICE.md): Appointment Service, saga, outbox, circuit breaker.
- [docs/NOTIFICATION_SERVICE.md](docs/NOTIFICATION_SERVICE.md): Notification Service, delivery attempts, retry, dead letters.
- [docs/PLATFORM.md](docs/PLATFORM.md): Java/Spring/Maven versions, module structure, ports, Docker network, Kafka and DB conventions. **Read before adding code.**
- [docs/SCHEDULE_ROOM_SERVICE.md](docs/SCHEDULE_ROOM_SERVICE.md): Schedule & Room Service API, including the internal reserve/release contract.
- [docs/IDENTITY_SERVICE_MIRAS.md](docs/IDENTITY_SERVICE_MIRAS.md): Identity Service, JWT, roles, gateway authentication and ownership integration.

## Build & test

```bash
mvn clean verify
```

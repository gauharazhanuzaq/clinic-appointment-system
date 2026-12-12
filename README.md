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

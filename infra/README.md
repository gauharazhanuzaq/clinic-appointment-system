# clinic-appointment-system

Microservices system for clinic appointments. Team, roles and the domain are in [TEAM.md](TEAM.md).

## Quick start

Requirements: Docker (with Compose). Java 21 and Maven 3.9 are only needed for building outside Docker.

```bash
docker compose up -d --build   # first run takes a few minutes
docker compose ps              # wait until everything is "healthy"
```

API entry point: http://localhost:8080. For example, `GET http://localhost:8080/api/rooms`.

## Docs

- [docs/PLATFORM.md](docs/PLATFORM.md): Java/Spring/Maven versions, module structure, ports, Docker network, Kafka and DB conventions. **Read before adding code.**
- [docs/SCHEDULE_ROOM_SERVICE.md](docs/SCHEDULE_ROOM_SERVICE.md): Schedule & Room Service API, including the internal reserve/release contract.
- [docs/APPOINTMENT_SERVICE.md](docs/APPOINTMENT_SERVICE.md): Appointment Service API, statuses, booking saga and compensation, Kafka events (outbox), dead letters.
- [docs/IDENTITY_SERVICE_MIRAS.md](docs/IDENTITY_SERVICE_MIRAS.md): Identity Service, JWT, roles, gateway authentication and ownership integration.

## Build & test

```bash
mvn clean verify
```

# clinic-appointment-system

Microservices system for clinic appointments. Team, roles and the domain are in [TEAM.md](TEAM.md).

## Quick start

Requirements: Docker (with Compose). Java 21 and Maven 3.9 are only needed for building outside Docker.

```bash
cp .env.example .env           # edit local credentials before starting
docker compose up -d --build   # first run takes a few minutes
docker compose ps              # wait until everything is "healthy"
```

API entry point: http://localhost:8080. See `http/identity.http` for login and authenticated requests.

Metrics: http://localhost:9090 (Prometheus, *Status → Targets* must show every service as UP). Kafka UI (optional): `docker compose --profile tools up -d`, http://localhost:8090.

## Docs

- [docs/PLATFORM.md](docs/PLATFORM.md): Java/Spring/Maven versions, module structure, ports, Docker network, Kafka and DB conventions. **Read before adding code.**
- [docs/SCHEDULE_ROOM_SERVICE.md](docs/SCHEDULE_ROOM_SERVICE.md): Schedule & Room Service API, including the internal reserve/release contract.
- [docs/IDENTITY_SERVICE_MIRAS.md](docs/IDENTITY_SERVICE_MIRAS.md): Identity Service, JWT, roles, gateway authentication and ownership integration.

## Build & test

```bash
mvn clean verify
```

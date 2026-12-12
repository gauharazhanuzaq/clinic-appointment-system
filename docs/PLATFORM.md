# Platform decisions (Java, Spring, Maven, Kafka, Docker)

Owner: **Алинұр (C — Platform Lead)**. To change anything here, open a PR and tag Алинұр.
Decisions taken on 2026-12-02.

## 1. Versions

| What | Version | Why |
|---|---|---|
| Java | **21** (LTS) | Installed on most machines; supported by Spring Boot 4. Docker images use `eclipse-temurin:21`. |
| Spring Boot | **4.2.0** | Current release. Set once in the root `pom.xml` (`<parent>`). |
| Spring Cloud | **2026.0.0** | The release train built for Boot 4.2 (used for the Gateway). |
| Maven | 3.9.x | Any 3.9 works. Docker builds use `maven:3.9-eclipse-temurin-21`. |
| PostgreSQL | 17 (`postgres:17-alpine`) | |
| Kafka | 4.3.2 (`apache/kafka:4.3.2`), KRaft mode (no ZooKeeper) | |
| springdoc-openapi | 3.2.1 | Swagger UI at `/swagger-ui.html` |

**Spring Boot 4 vs. old tutorials (Boot 3).** Most online examples are for Boot 3. Watch for these differences:
- The web starter is `spring-boot-starter-webmvc`. The old `spring-boot-starter-web` still works but is deprecated.
- Flyway needs `spring-boot-starter-flyway` plus `org.flywaydb:flyway-database-postgresql`.
- Kafka starter: `spring-boot-starter-kafka`.
- Test slices need their own test starters. For `@WebMvcTest` / `@AutoConfigureMockMvc`, add `spring-boot-starter-webmvc-test`; the package is `org.springframework.boot.webmvc.test.autoconfigure`. For `@DataJpaTest`, add `spring-boot-starter-data-jpa-test`.
- Jackson 3 is the default (`tools.jackson.*` packages).
- Gateway: the starter is `spring-cloud-starter-gateway-server-webflux` and routes live under `spring.cloud.gateway.server.webflux.routes`.

## 2. Maven structure

```
pom.xml                  parent: Boot parent, Spring Cloud BOM, versions, module list
common/                  shared library (NOT a Spring Boot app)
api-gateway/             Spring Cloud Gateway (WebFlux)
identity-service/        Мирас
appointment-service/     Әмина
schedule-room-service/   Алинұр
notification-service/    Гауһар
```

Rules:
- `groupId` is `kz.clinic`. Java packages are `kz.clinic.<service>`, e.g. `kz.clinic.appointment`.
- **Never put a `<version>` on a Spring/Spring Cloud dependency.** The parent manages them. If something isn't managed, add the version to the parent's `<properties>` and `<dependencyManagement>`.
- Depend on common with:
  ```xml
  <dependency><groupId>kz.clinic</groupId><artifactId>common</artifactId></dependency>
  ```
- Build everything: `mvn clean verify`. Build one service: `mvn -pl schedule-room-service -am package`.

### What is in `common`
- `ApiError`: the single error JSON shape for all services:
  ```json
  {"timestamp":"...","status":404,"error":"ROOM_NOT_FOUND","message":"Room 9 not found","path":"/api/rooms/9","details":[]}
  ```
- Exceptions and their HTTP status: `NotFoundException` (404), `BadRequestException` (400), `ConflictException` (409), `ForbiddenException` (403), `ServiceUnavailableException` (503). Throw them with a stable UPPER_SNAKE_CASE code: `new ConflictException("SLOT_ALREADY_RESERVED", "...")`.
- `GlobalExceptionHandler` registers itself automatically in every servlet service that depends on `common`. It covers validation errors (400 `VALIDATION_FAILED` with field details), malformed JSON, and unknown paths. **Do not write your own `@RestControllerAdvice` for these cases.**
- `Headers`: shared header names (`X-Correlation-Id`, `X-User-Id`, `X-User-Roles`).

Keep `common` small. Put only code that two or more services really share. Kafka event classes for the contracts (owner: Әмина) can go in `kz.clinic.common.event` if she decides so.

## 3. Ports and network

| Component | Port in Docker network | Host port | Gateway paths |
|---|---|---|---|
| api-gateway | 8080 | **8080** (public entry point) | — |
| identity-service | 8081 | 127.0.0.1:8081 | `/api/v1/auth|users|patients|doctors/**` (and the same without `/v1`) |
| appointment-service | 8082 | 127.0.0.1:8082 | `/api/v1/appointments/**` (and `/api/appointments/**`) |
| schedule-room-service | 8083 | 127.0.0.1:8083 | `/api/v1/rooms|schedules|slots/**` (and the same without `/v1`) |
| notification-service | 8084 | 127.0.0.1:8084 | `/api/v1/notifications/**` (and `/api/notifications/**`) |
| postgres | 5432 | 127.0.0.1:5432 | — |
| kafka | 9092 (internal) | 127.0.0.1:**9094** | — |
| kafka-ui (optional) | 8080 | 127.0.0.1:8090 | — |
| prometheus | 9090 | 127.0.0.1:9090 | — (scrapes `/actuator/prometheus` of every service, config: `infra/prometheus/prometheus.yml`) |

- Docker network: **`clinic-net`**. Inside it, services reach each other by name, e.g. `http://schedule-room-service:8083`.
- **Versioning:** the public API lives under `/api/v1`; the old `/api/...` paths are kept as an alias (docs/adr/0007-api-versioning.md). `/internal/**` is not versioned.
- **Swagger:** one UI for all services at `http://localhost:8080/swagger-ui.html`; the gateway re-publishes each service's OpenAPI document under `/docs/<service>/v3/api-docs`.
- Need a new path prefix? Add it in `api-gateway/src/main/resources/application.yml` (PR to Алинұр).
- **Public vs internal API.**
  - `/api/**`: public. Routed by the gateway; the JWT filter applies here.
  - `/internal/**`: service-to-service only. The gateway does **not** route it, so clients can't call it. Use this prefix for calls like reserve/release slot or validate doctor.
- The gateway removes any `X-User-Id` / `X-User-Roles` headers sent by clients, so a client can't spoof them. It also adds an `X-Correlation-Id` if the request doesn't have one. **Мирас's JWT filter** goes into `api-gateway` (package `kz.clinic.gateway.security`). After validating the token, it sets `X-User-Id` and `X-User-Roles` for the services downstream.

## 4. Database

- One PostgreSQL container, **one database per service**: `identity_db`, `appointment_db`, `schedule_db`, `notification_db`. These are created by `infra/postgres/init-databases.sql`. A service must never read another service's database; use REST or Kafka instead.
- User/password: `clinic` / `clinic` (local dev only; override with `.env`, see `.env.example`).
- Schema is managed by **Flyway** (`src/main/resources/db/migration/V1__....sql`) with `spring.jpa.hibernate.ddl-auto: validate`. Don't use `update`/`create`.
- Docker Compose passes `DB_URL`, `DB_USER`, `DB_PASSWORD` to every service.
- The init script runs only on the first start. If you add a database, run `docker compose down -v`. **This deletes all data.**

## 5. Kafka configuration

Topic names, event schemas, dead-letter topics and compensation are owned by **Әмина**. The platform part:

- Broker address:
  - **`kafka:9092`** for containers. Docker Compose passes it as the `KAFKA_BOOTSTRAP_SERVERS` env var.
  - **`localhost:9094`** for a service you run from your IDE.
- Spring config:
  ```yaml
  spring:
    kafka:
      bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS:localhost:9094}
  ```
- **Auto topic creation is OFF.** Each topic is declared once, as a `NewTopic` bean in the producing service. Spring's `KafkaAdmin` creates it on startup:
  ```java
  @Bean NewTopic appointmentEvents() { return TopicBuilder.name("appointment-events").partitions(3).replicas(1).build(); }
  ```
- Single broker, so the replication factor is always **1**. Default partitions: 3.
- Kafka data is not persisted. `docker compose down` clears all topics (fine for dev).
- Kafka UI: `docker compose --profile tools up -d`, then open http://localhost:8090.

## 6. Docker

- Every service has its own `Dockerfile` (multi-stage: Maven build, then a JRE-only image that runs as a non-root user).
- **The build context is the repo root.** For example, `docker build -f schedule-room-service/Dockerfile .`
- Containers are limited to 512 MB of memory, with the JVM heap at 75% of that. Time zone is `Asia/Almaty`.
- Each service needs Actuator with `/actuator/health/readiness` exposed (the skeletons already have it). Docker Compose healthchecks use it, and `depends_on` waits for them.

### Run it
```bash
docker compose up -d --build          # first build takes several minutes (downloads Maven deps)
docker compose ps                     # all should be "healthy"
docker compose logs -f schedule-room-service
docker compose down
```

### Run one service from the IDE, the rest in Docker
```bash
docker compose up -d postgres kafka
```
Then run your service from the IDE. Defaults in `application.yml` point to `localhost:5432` and `localhost:9094`.

## 7. Conventions summary

- Ids are `Long` (BIGINT) across services, e.g. `doctorId`, `patientId`, `appointmentId`. *Мирас: please confirm user ids are `Long`.*
- Time: clinic-local `LocalDateTime` in ISO format (`2026-12-03T09:00:00`), zone `Asia/Almaty`.
- JSON fields: camelCase. Error codes: UPPER_SNAKE_CASE.

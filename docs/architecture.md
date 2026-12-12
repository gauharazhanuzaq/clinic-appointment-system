# Architecture

How the system is built, who owns which data, and how the services talk to each other.
The *why* behind each choice is in [docs/adr/](adr/README.md); step-by-step scenarios are in [flow.md](flow.md).

Diagrams are Mermaid: GitHub and most IDEs render them.

## 1. Components

```mermaid
flowchart LR
    client([Client / Swagger UI])

    subgraph edge[Edge]
        gw["api-gateway :8080<br/>JWT check, role rules,<br/>routing, one Swagger UI"]
    end

    subgraph svc[Services]
        idn["identity-service :8081<br/>users, login, JWT"]
        apt["appointment-service :8082<br/>booking saga, outbox"]
        sch["schedule-room-service :8083<br/>rooms, schedules, slots, outbox"]
        ntf["notification-service :8084<br/>notifications, delivery"]
    end

    kafka[("Kafka<br/>appointment-events<br/>schedule-events<br/>+ .DLT topics")]

    subgraph data["PostgreSQL (one database per service)"]
        db1[(identity_db)]
        db2[(appointment_db)]
        db3[(schedule_db)]
        db4[(notification_db)]
    end

    prom[Prometheus :9090]

    client -->|HTTPS /api/v1/**| gw
    gw --> idn
    gw --> apt
    gw --> sch
    gw --> ntf

    apt -. "REST /internal (queries + reserve/release)" .-> sch
    apt -. "REST /internal (queries)" .-> idn

    apt == "AppointmentCreated / Confirmed / Cancelled / Rescheduled / ReminderRequested" ==> kafka
    sch == "ScheduleCancelled" ==> kafka
    kafka == appointment-events ==> ntf
    kafka == schedule-events ==> apt

    idn --- db1
    apt --- db2
    sch --- db3
    ntf --- db4

    prom -. scrapes /actuator/prometheus .-> gw
    prom -.-> idn
    prom -.-> apt
    prom -.-> sch
    prom -.-> ntf
```

Legend: a thin dotted arrow is a synchronous REST call, a thick arrow is an asynchronous Kafka event.

| Component | Port | Owns | Talks to |
|---|---|---|---|
| api-gateway | 8080 (the only public port) | nothing | all four services |
| identity-service | 8081 | `identity_db`: users (patients, doctors, admins), login history | – (called by others) |
| appointment-service | 8082 | `appointment_db`: appointments, outbox | Schedule and Identity (REST), Kafka |
| schedule-room-service | 8083 | `schedule_db`: rooms, schedules, slots, outbox | Kafka |
| notification-service | 8084 | `notification_db`: notifications, delivery attempts (`notification_attempts`) | Kafka |
| postgres | 5432 | the four databases | – |
| kafka | 9092 (in Docker), 9094 (from the host) | topics | – |
| prometheus | 9090 | metrics | scrapes every service |

## 2. Rule: events change state, REST only reads (and reserves)

| Kind of call | How | Examples |
|---|---|---|
| A fact that happened and others must react to | **Kafka event** | appointment booked / cancelled, schedule withdrawn |
| A question that needs an answer now | **REST** on `/internal/**` | "is this slot free?", "does this doctor exist?" |
| A slot hold needed *during* a booking | **REST** `reserve` / `release`, idempotent, with compensation | see [flow.md](flow.md), section 1 |

Notification Service is a pure consumer: nobody calls it to "send" something. A service never reads another service's database.

## 3. Data ownership

| Database | Tables | Written by |
|---|---|---|
| `identity_db` | `users`, `login_records` | identity-service |
| `appointment_db` | `appointments`, `outbox_events` | appointment-service |
| `schedule_db` | `rooms`, `schedules`, `time_slots`, `outbox_events` | schedule-room-service |
| `notification_db` | `notifications`, `notification_attempts` | notification-service |

Tables refer to other services' data **by id only** (for example `appointments.slot_id`, `appointments.doctor_id`): there are no cross-database foreign keys, and the id is checked through REST when the appointment is created.
Schema changes go through Flyway migrations (`V1__...sql`, `V2__...sql`); Hibernate only validates (`ddl-auto: validate`).

## 4. Kafka topics and event types

| Topic | Producer | Consumer (group) | Key | Event types | Dead-letter topic |
|---|---|---|---|---|---|
| `appointment-events` | Appointment (via outbox) | Notification (`notification-service`) | `appointmentId` | `AppointmentCreated`, `AppointmentConfirmed`, `AppointmentCancelled`, `AppointmentRescheduled`, `ReminderRequested` | `appointment-events.DLT` |
| `schedule-events` | Schedule (via outbox) | Appointment (`appointment-service`) | `scheduleId` | `ScheduleCancelled` | `schedule-events.DLT` |

* Event classes live in the `common` module (`kz.clinic.common.event`), so producer and consumer compile against the same type. Field-by-field contract: [event-contracts.md](event-contracts.md).
* The message key is the aggregate id: all events of one appointment (or one schedule) go to one partition and are processed in order.
* Delivery is **at least once**. Consumers are idempotent (Notification dedupes by `eventId`; Appointment skips appointments that are already cancelled or moved).
* Every consumer has an error handler with a retry policy and a dead-letter topic: a malformed message goes to `.DLT` at once, a transient failure is retried (3 times, 1 s apart by default) and then goes to `.DLT`.

## 5. Security

```mermaid
sequenceDiagram
    participant C as Client
    participant G as api-gateway
    participant A as appointment-service
    participant S as schedule-room-service

    C->>G: POST /api/v1/auth/login
    G-->>C: JWT (HS256, 1 role)
    C->>G: POST /api/v1/appointments (Bearer JWT)
    G->>G: verify signature and expiry,<br/>apply role rules, drop client X-User-* headers
    G->>A: same request + X-User-Id, X-User-Roles, X-Correlation-Id
    A->>A: DownstreamSecurityFilter verifies the JWT again<br/>and derives X-User-* from it
    A->>S: GET /internal/slots/100/availability<br/>(Bearer INTERNAL_API_TOKEN, no user)
    S->>S: only the internal token is accepted on /internal/**
```

| Layer | What it checks | Failure |
|---|---|---|
| Gateway `JwtAuthenticationFilter` | token present, signature, expiry; role rules (rooms and schedules: DOCTOR/ADMIN; `POST /appointments`: PATIENT/ADMIN) | 401 / 403 |
| Service `DownstreamSecurityFilter` (module `common`) | the same checks again, so a request that bypasses the gateway is still refused; the identity headers are rebuilt from the token | 401 / 403 |
| Service code | ownership: a patient sees only their own appointments, a doctor only theirs; admin-only endpoints | 403 |
| `/internal/**` | static token `INTERNAL_API_TOKEN` (never equal to the JWT secret, at least 32 characters); the gateway does not route `/internal` | 401 |

All errors share one JSON format (`ApiError`: `timestamp`, `status`, `error` code, `message`, `path`, `details`).
`/api/v1/**` and the old `/api/**` paths follow the same rules ([ADR-0007](adr/0007-api-versioning.md)).

## 6. Resilience

```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> OPEN: failure rate >= 50% (min. 5 calls, window 10)
    OPEN --> HALF_OPEN: after 10 s
    HALF_OPEN --> CLOSED: 3 probe calls succeed
    HALF_OPEN --> OPEN: a probe call fails
```

| Call | Timeout | Breaker | Fallback |
|---|---|---|---|
| Appointment → Schedule (`availability`, `reserve`) | connect 2 s, read 3 s | `schedule` | 503 `SCHEDULE_CIRCUIT_OPEN` at once; the booking is `FAILED`, nothing to release |
| Appointment → Schedule (`release`) | same | `schedule` | the cancellation stays saved, `slot_release_pending` makes a background job release the slot later |
| Appointment → Identity (doctor / patient check) | same | `identity` | an account verified in the last 30 minutes is still accepted, otherwise 503 `IDENTITY_UNAVAILABLE` |
| Kafka send (outbox relay) | producer `acks=all` | – | retry with exponential backoff, then status `DEAD` and an admin endpoint to requeue |

Only timeouts, refused connections and 5xx open the circuit; a business answer (404, 409) never does ([ADR-0006](adr/0006-resilience4j.md)).

## 7. Observability

* Every service exposes `/actuator/health` (liveness and readiness, used by the Docker healthchecks) and `/actuator/prometheus`.
* Prometheus scrapes all five targets every 15 s (`infra/prometheus/prometheus.yml`).
* Custom metrics: the outbox (`appointment.outbox.dead.events`, pending count), the `schedule-events` consumer counters, Resilience4j breakers (`resilience4j_circuitbreaker_state`, `..._failure_rate`, `..._calls_seconds_count`).
* The gateway creates an `X-Correlation-Id` (if the client sent none) and passes it on, including in REST calls between services; it is in every log line as `correlationId` (MDC).

## 8. Deployment (Docker Compose)

```mermaid
flowchart TB
    pg[postgres<br/>healthcheck: pg_isready] --> idn[identity-service]
    pg --> apt[appointment-service]
    pg --> sch[schedule-room-service]
    pg --> ntf[notification-service]
    k[kafka<br/>healthcheck: broker API] --> apt
    k --> sch
    k --> ntf
    idn --> gw[api-gateway]
    apt --> gw
    sch --> gw
    ntf --> gw
    gw --> prom[prometheus]
```

An arrow means `depends_on: condition: service_healthy`. `docker compose up -d --build` starts the whole system; only port 8080 (and Prometheus on 9090) is meant for the user. Kafka UI is optional (`--profile tools`).

## 9. API surface (through the gateway, `http://localhost:8080`)

| Prefix | Service | Roles |
|---|---|---|
| `/api/v1/auth`, `/users`, `/patients`, `/doctors` | identity | login/register public, the rest by role |
| `/api/v1/appointments` | appointment | PATIENT/ADMIN create; PATIENT, DOCTOR, ADMIN read and change their own |
| `/api/v1/rooms`, `/schedules` | schedule | DOCTOR, ADMIN |
| `/api/v1/slots` | schedule | any authenticated user (read only) |
| `/api/v1/notifications` | notification | owner; ADMIN can retry |

Swagger UI for all services: `http://localhost:8080/swagger-ui.html` (choose the service in the top-right list, press *Authorize* and paste the token from `/api/v1/auth/login`).
The old paths without `/v1` still work and are marked as legacy in [ADR-0007](adr/0007-api-versioning.md).

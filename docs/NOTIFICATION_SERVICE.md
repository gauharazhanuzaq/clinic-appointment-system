# Notification Service

Owner: **Гауһар (D — Quality Lead)**. Port 8084, database `notification_db`, gateway path `/api/v1/notifications/**`.

## What it does

Consumes every event of the `appointment-events` topic (all 5 types of [event-contracts.md](event-contracts.md)), stores a
**notification** with its text, "delivers" it through a `NotificationSender` and keeps the history of delivery **attempts**.

```
appointment-events --> AppointmentEventConsumer --> NotificationService --> NotificationSender (log | failing)
                           | invalid message                 |
                           v                                 v
                  appointment-events.DLT        notifications + notification_attempts (PostgreSQL)
```

| Event | Notification type |
|---|---|
| AppointmentCreated | BOOKED |
| AppointmentConfirmed | CONFIRMED |
| AppointmentCancelled | CANCELLED (text contains the reason) |
| AppointmentRescheduled | RESCHEDULED (text contains old and new time) |
| ReminderRequested | REMINDER |

## Rules (enforced in the `Notification` aggregate, covered by `NotificationTest`)

- Status flow: `PENDING -> SENT`, `PENDING -> FAILED -> (retry) -> SENT | FAILED`. A `SENT` notification is final.
- At most `clinic.notification.max-attempts` (default 3) delivery attempts; then it stays `FAILED`.
- Only a `SENT` notification can be marked as read (idempotent).
- Idempotency: `eventId` is unique, so a redelivered Kafka message never creates a second notification.

## Kafka error handling

| Case | What happens |
|---|---|
| Malformed JSON, missing field, unknown event type | `InvalidEventException`: **no retry**, record goes to `appointment-events.DLT` at once |
| Technical failure (e.g. database down) | retried `max-retries` times (default 3, 1 s apart), then goes to the DLT |
| Delivery to the patient fails | the **message is fine**: notification is stored as `FAILED` with an attempt record; retried by a background job every 30 s and by `POST .../retry` |

## REST API (all need a JWT; patient sees only own notifications, doctor only those of own appointments)

| Method and path | Who | Description |
|---|---|---|
| `GET /api/v1/notifications` | any role | paged search: `patientId, doctorId, appointmentId, status, type, from, to, page, size` |
| `GET /api/v1/notifications/{id}` | owner, doctor, admin | one notification |
| `GET /api/v1/notifications/{id}/attempts` | owner, doctor, admin | delivery attempts, oldest first |
| `PATCH /api/v1/notifications/{id}/read` | addressee, admin | mark as read |
| `POST /api/v1/notifications/{id}/retry` | admin | retry a FAILED notification (409 if not FAILED or no attempts left) |
| `GET /api/v1/notifications/summary` | admin | counts per status |

Swagger UI: `http://localhost:8084/swagger-ui.html` (direct port, for debugging).

## Demo of the failure paths

- **Delivery failure:** set `NOTIFICATION_SENDER=failing` in `.env`, `docker compose up -d --build notification-service`, create an
  appointment. The notification becomes `FAILED`, `GET .../attempts` shows 1, 2, 3 failed attempts (the retry job adds them), then
  `POST .../retry` answers 409 `RETRY_LIMIT_REACHED`. Switch back to `log` for normal operation.
- **Dead-letter topic:** send a malformed message and read the DLT:
  ```bash
  docker compose exec kafka /opt/kafka/bin/kafka-console-producer.sh --bootstrap-server localhost:9092 --topic appointment-events
  > this is not json
  docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server localhost:9092 \
      --topic appointment-events.DLT --from-beginning --max-messages 1
  ```
  (or `docker compose --profile tools up -d` and look at Kafka UI on http://localhost:8090).

## Metrics (Prometheus, `/actuator/prometheus`)

`notification_events_received_total`, `_processed_total`, `_duplicates_total`, `_invalid_total`, `_failed_total`,
`_dead_lettered_total`; **business metric** `notification_delivery_total{type,result}`; gauge `notification_stored{status}`.

## Layout

`web` (controller, DTOs) -> `service` (NotificationService, NotificationQueryService, retry job) -> `domain` (Notification,
NotificationAttempt, rules) -> `repository` (Spring Data). `consumer` is the Kafka entry point, `delivery` holds the sender
implementations (two conditional beans selected by `clinic.notification.sender`).

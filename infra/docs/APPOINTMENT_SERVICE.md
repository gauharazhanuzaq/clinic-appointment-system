# Appointment Service — Әмина

Owner: **Әмина (B — Integration Lead)**. Port 8082. Database `appointment_db`. Swagger UI: http://localhost:8082/swagger-ui.html

Service ownership: create / cancel / reschedule appointments, appointment statuses, the booking flow.
Cross-cutting ownership: Kafka topics and event contracts, business flow and compensation, dead-letter handling.

## Statuses

```
RESERVING --slot reserved--> PENDING --doctor/admin confirms--> CONFIRMED --visit done--> COMPLETED
    |                           |                                   |
    +--reserve failed--> FAILED +-------------cancel---------------+--> CANCELLED
```

| Status | Meaning | Occupies the slot |
|---|---|---|
| `RESERVING` | Internal. The row exists, the slot reservation call is in flight. Never visible for long. | yes |
| `PENDING` | Booked, slot reserved, waiting for the doctor to confirm. | yes |
| `CONFIRMED` | Confirmed by the doctor (or an admin). | yes |
| `COMPLETED` | The visit took place. | no |
| `CANCELLED` | Cancelled (by patient, doctor, admin, or automatically when a reschedule lost its slot). | no |
| `FAILED` | The booking could not be completed. No `AppointmentCreated` was ever published. | no |

Rule enforced by the database: **at most one active appointment per slot** (unique index on `active_slot_id`, which equals `slot_id` while active and is `NULL` otherwise). A patient also cannot have two active appointments at the same time (`PATIENT_TIME_CONFLICT`).

## Public API (through the gateway, `http://localhost:8080`)

| Method | Path | Who | Description |
|---|---|---|---|
| POST | `/api/appointments` | PATIENT (self), ADMIN | `{"slotId":100}` (admin also sends `"patientId":7`) → 201. Doctor and patient are derived from the slot / the token. |
| GET | `/api/appointments/{id}` | the patient, the doctor of the appointment, ADMIN | one appointment |
| GET | `/api/appointments?patientId=&doctorId=&status=&from=&to=&page=0&size=20` | any role | **scoped to the caller**: a patient sees their own, a doctor sees their own, ADMIN sees all. Asking for someone else's → 403. `from`/`to` are ISO local date-times (`2026-12-15T09:00:00`), `to` is exclusive. Newest first, `size` ≤ 100. |
| PATCH | `/api/appointments/{id}/confirm` | doctor of the appointment, ADMIN | PENDING → CONFIRMED. Idempotent. |
| PATCH | `/api/appointments/{id}/cancel` | patient, doctor of the appointment, ADMIN | optional body `{"reason":"..."}`. PENDING/CONFIRMED → CANCELLED. |
| PATCH | `/api/appointments/{id}/reschedule` | patient, doctor of the appointment, ADMIN | `{"newSlotId":101}`. Same doctor only. |
| PATCH | `/api/appointments/{id}/complete` | doctor of the appointment, ADMIN | CONFIRMED → COMPLETED, only after the start time. No event. |
| GET | `/api/appointments/outbox/dead` | ADMIN | events this service failed to publish (see "Dead letters") |
| PATCH | `/api/appointments/outbox/{id}/requeue` | ADMIN | put a dead event back into the queue |

**Why PATCH for state changes.** The gateway filter (Мирас) lets only PATIENT/ADMIN use `POST` on `/api/appointments` (it means "create"), while `PATCH` is open to PATIENT, DOCTOR and ADMIN. Confirm by a doctor needs that.

Ownership is checked in the service against the real owner of the appointment (`CurrentUser.from(request)`), as described in `docs/IDENTITY_SERVICE_MIRAS.md`.

### Error codes

| Status | Code | When |
|---|---|---|
| 400 | `VALIDATION_FAILED` | bad body |
| 400 | `PATIENT_ID_REQUIRED` | admin booked without `patientId` |
| 400 | `DOCTOR_NOT_FOUND` / `PATIENT_NOT_FOUND` | Identity Service says the account does not exist (or is inactive) |
| 400 | `SAME_SLOT` | reschedule to the slot it already has |
| 403 | `RESOURCE_NOT_OWNED`, `ROLE_NOT_ALLOWED`, `ADMIN_ONLY`, `IDENTITY_CONTEXT_MISSING` | ownership / role |
| 404 | `APPOINTMENT_NOT_FOUND`, `SLOT_NOT_FOUND` | |
| 409 | `SLOT_NOT_AVAILABLE`, `SLOT_IN_PAST`, `SLOT_ALREADY_RESERVED`, `SLOT_ALREADY_BOOKED` | the slot cannot be taken |
| 409 | `PATIENT_TIME_CONFLICT` | the patient has another active appointment at that time |
| 409 | `INVALID_STATUS_TRANSITION` | e.g. cancelling a CANCELLED appointment |
| 409 | `APPOINTMENT_ALREADY_STARTED`, `APPOINTMENT_NOT_STARTED` | time rules |
| 409 | `DIFFERENT_DOCTOR` | reschedule to another doctor's slot |
| 409 | `APPOINTMENT_BUSY` | another cancel/reschedule on this appointment is running; retry in a moment |
| 409 | `CONCURRENT_MODIFICATION` | optimistic lock: someone changed the row at the same time; retry |
| 409 | `RESCHEDULE_FAILED_SLOT_LOST` | see "Reschedule" below |
| 503 | `SCHEDULE_UNAVAILABLE`, `IDENTITY_UNAVAILABLE` | a dependency did not answer |

## Business flows and compensation

Booking, cancelling and rescheduling call Schedule Service over HTTP. A DB transaction is **never** held open during such a call: each flow is a sequence of short transactions with the HTTP calls in between (a *saga*), and every step has a compensation.

**How the Schedule Service answer is interpreted** (`ScheduleClient`):

| Answer | Meaning | What we do |
|---|---|---|
| 409 / 404 / 400 | definitely refused, nothing changed there | nothing to undo |
| timeout, connection error, 5xx | **outcome unknown** — the reservation may have been applied | compensate: release the slot (idempotent) |

### Book
1. Check the slot (`availability`), the doctor (`/internal/doctors/{id}`), the patient (`/api/users/{id}`).
2. tx: insert the appointment as `RESERVING` (unique index guards double booking).
3. HTTP: `reserve(slotId, appointmentId)`.
   - refused → tx: `FAILED`, no release needed, error returned to the client;
   - unknown outcome → tx: `FAILED` + `slot_release_pending = true`; a background job releases the slot after ≥ 15 s (so a late-arriving reserve cannot land after the release);
4. tx: `PENDING` + `AppointmentCreated` written to the outbox.

If the service dies between 2 and 4 the row stays `RESERVING`; the maintenance job fails it after `clinic.booking.reserving-timeout-minutes` (2) and releases the slot.

### Cancel
tx: `CANCELLED` + `AppointmentCancelled` + `slot_release_pending = true` → HTTP `release` → on success the flag is cleared. If Schedule Service is down the cancellation still succeeds (the patient is not blocked) and the maintenance job releases the slot later.

### Reschedule — decision on the open question from `SCHEDULE_ROOM_SERVICE.md`
**Decision: release the old slot first, re-reserve it as compensation. No `/move` endpoint for now.** That needs no change in Schedule Service. Order:

1. validate everything possible *before* touching slots (appointment modifiable and not started, new slot available, same doctor, no patient time conflict);
2. `release(old)` → `reserve(new)`;
3. tx: move the appointment + `AppointmentRescheduled` (with `previousAppointmentDate`) in the outbox.

Compensation: `reserve(new)` fails → `reserve(old)` again → the appointment is unchanged and the client gets the original error. If `reserve(old)` fails too (someone took the old slot in the tiny window) → the appointment is `CANCELLED` with reason `RESCHEDULE_FAILED_SLOT_LOST`, `AppointmentCancelled` is published, and the client gets 409 `RESCHEDULE_FAILED_SLOT_LOST`. If step 3 fails (DB), both slots are put back.

*Known limitation:* a crash of the service between `release(old)` and the end of step 3 leaves the appointment pointing at a free slot. A single atomic `POST /internal/slots/{id}/move` in Schedule Service would remove that window; if we want it, Алинұр adds it and only `doReschedule` changes.

### Locking
Cancel and reschedule take a short **lease** on the appointment (`lease_until`, 60 s) so two sagas never interleave on one appointment (`APPOINTMENT_BUSY` otherwise). All other changes use optimistic locking (`@Version`, `CONCURRENT_MODIFICATION`).

### Reminders
Every 30 s the maintenance job emits **`ReminderRequested`** once for each `CONFIRMED` appointment that starts within the next `clinic.booking.reminder-lead-hours` (24) hours. Rescheduling resets the flag, so the patient gets a reminder for the new time.

## Kafka

Topic `appointment-events` (3 partitions, 1 replica), declared here as a `NewTopic` bean. Dead-letter topic `appointment-events.DLT` (3 partitions) is declared here too, for the consumer's `DeadLetterPublishingRecoverer` (Spring publishes to the **same partition number**, so the DLT needs at least as many partitions as the main topic).

Message: key = `appointmentId` (all events of one appointment go to one partition → ordered), value = JSON as in `docs/event-contracts.md`.

| Event | Published when |
|---|---|
| `AppointmentCreated` | booking succeeded (status `PENDING`) |
| `AppointmentConfirmed` | doctor/admin confirmed |
| `AppointmentCancelled` | cancelled; `cancellationReason` present if given |
| `AppointmentRescheduled` | moved to another slot; `previousAppointmentDate` always present |
| `ReminderRequested` | reminder due (see above) |

### Transactional outbox (no lost, no phantom events)
The event is inserted into `outbox_events` **in the same DB transaction** as the state change. `OutboxRelay` sends pending rows to Kafka (`acks=all`, idempotent producer) and marks them `SENT`. So an event exists if and only if the change was committed, even if Kafka is down at that moment.

Delivery is **at-least-once**: a crash after Kafka acked but before the row was marked `SENT` re-sends the event. Consumers must dedupe by `eventId` (already agreed in the contract, section 7). When one event of an appointment cannot be sent, its later events wait, so they never overtake it.

### Dead letters (producer side)
A failed send is retried with exponential backoff (2, 4, 8 … s, max 5 min). After `clinic.outbox.max-attempts` (5) the row becomes `DEAD`: logged at ERROR, counted in the metric `appointment.outbox.dead.events` (alert on > 0), and listed at `GET /api/appointments/outbox/dead`. After the cause is fixed, an admin requeues it with `PATCH /api/appointments/outbox/{id}/requeue`.

The consumer side (invalid or unprocessable messages) is Гауһар's: retry, then `appointment-events.DLT`.

## Calls to other services

| Target | Call | Used for |
|---|---|---|
| Identity | `GET /internal/doctors/{id}` | doctor exists and is active (404 → 400 `DOCTOR_NOT_FOUND`) |
| Identity | `GET /api/users/{id}` (direct to `identity-service:8081`, not via the gateway) | patient exists, role `PATIENT`, active. **Proposal for Мирас:** add `GET /internal/patients/{id}`; then only `IdentityClient.requirePatient` changes. |
| Schedule | `GET /internal/slots/{id}/availability` | slot free, in the future; gives `doctorId` and `startAt` |
| Schedule | `POST /internal/slots/{id}/reserve` / `release` | body `{"appointmentId": 55}`; idempotent |

Timeouts: connect 2 s, read 3 s.

## Configuration

| Env var | Default | |
|---|---|---|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | `jdbc:postgresql://localhost:5432/appointment_db`, `clinic` | passed by Docker Compose |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9094` | passed by Docker Compose |
| `IDENTITY_SERVICE_URL` | `http://localhost:8081` | passed by Docker Compose |
| `SCHEDULE_ROOM_SERVICE_URL` | `http://localhost:8083` | passed by Docker Compose |
| `CLINIC_TIME_ZONE` | `Asia/Almaty` | |

Other knobs are under `clinic.*` in `application.yml` (reminder lead time, reserving timeout, outbox retry).

## Tests

`mvn -pl appointment-service -am verify` — a real Spring context on H2 (PostgreSQL mode) with the real Flyway migration; Identity, Schedule and Kafka are mocked. Covered: successful booking and event payload, every compensation branch (refused / unknown outcome / stale RESERVING), double booking, ownership, cancel with Schedule down, reschedule with and without a lost slot, reminders, outbox retry / DEAD / requeue / ordering, HTTP-level ownership and error format.

## Known limitations

- Several instances run the maintenance and relay jobs at the same time; this is safe (optimistic locking, idempotent release, consumers dedupe) but wasteful. `SELECT … FOR UPDATE SKIP LOCKED` would remove the duplicates.
- The Kafka integration (a real broker) is covered by Гауһар's Testcontainers setup once it is shared; here the producer is mocked.

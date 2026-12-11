# Business flows

Three scenarios across the services: booking an appointment, cancelling it, and the compensation when a doctor's schedule is withdrawn.
Components and rules: [architecture.md](architecture.md). Event fields: [event-contracts.md](event-contracts.md).

## 1. Booking an appointment (REST + saga + Kafka)

Services involved: Appointment, Schedule, Identity (checks), Notification (reaction).

```mermaid
sequenceDiagram
    autonumber
    actor P as Patient
    participant G as api-gateway
    participant A as appointment-service
    participant I as identity-service
    participant S as schedule-room-service
    participant K as Kafka
    participant N as notification-service

    P->>G: POST /api/v1/appointments {slotId}
    G->>A: JWT verified, X-User-* added
    A->>S: GET /internal/slots/{id}/availability
    S-->>A: free, doctorId, startAt
    A->>I: GET /internal/doctors/{id}, /internal/patients/{id}
    I-->>A: exist and active
    Note over A: tx 1: appointment RESERVING<br/>(unique index = no double booking)
    A->>S: POST /internal/slots/{id}/reserve {appointmentId}
    alt Schedule refused (409, 404, 400)
        Note over A: tx: FAILED, nothing to release
        A-->>P: 409 / 404 / 400
    else outcome unknown (timeout, 5xx, circuit open)
        Note over A: tx: FAILED + slot_release_pending<br/>a background job releases the slot later
        A-->>P: 503
    else reserved
        Note over A: tx 2: status PENDING<br/>+ AppointmentCreated into outbox_events (same tx)
        A-->>P: 201 Created, Location /api/v1/appointments/{id}
    end
    A-)K: OutboxRelay publishes AppointmentCreated<br/>(topic appointment-events, key = appointmentId)
    K-)N: consume
    Note over N: save notification once per eventId,<br/>deliver, record each attempt
```

Why this shape:

* No database transaction is open during an HTTP call (steps 6 to 9 are separate short transactions), so a slow Schedule Service cannot hold database connections.
* The `RESERVING` row exists before `reserve`, so Appointment always knows which slot it might have taken. If Appointment crashes in between, a maintenance job fails the row after 2 minutes and releases the slot.
* The event is written together with the state change (outbox), so it can neither be lost nor describe something that was rolled back ([ADR-0003](adr/0003-transactional-outbox.md)).

## 2. Cancelling an appointment

```mermaid
sequenceDiagram
    autonumber
    actor U as Patient / doctor
    participant A as appointment-service
    participant S as schedule-room-service
    participant K as Kafka
    participant N as notification-service

    U->>A: PATCH /api/v1/appointments/{id}/cancel {reason?}
    Note over A: take a 60 s lease on the appointment<br/>tx: CANCELLED + AppointmentCancelled in outbox<br/>+ slot_release_pending = true
    A->>S: POST /internal/slots/{slotId}/release
    alt Schedule answers
        Note over A: clear slot_release_pending
    else Schedule is down
        Note over A: the cancellation stays valid,<br/>a job retries the release later
    end
    A-->>U: 200 CANCELLED
    A-)K: AppointmentCancelled
    K-)N: notify the patient
```

The patient is never blocked by a Schedule Service outage: the cancellation is saved first and the slot is released afterwards (the compensation is "eventually release").

## 3. Compensation: a doctor withdraws the schedule (Kafka, three services)

This is the business process with a compensating action: Schedule → Kafka → Appointment → Kafka → Notification.

```mermaid
sequenceDiagram
    autonumber
    actor D as Doctor / admin
    participant S as schedule-room-service
    participant K as Kafka
    participant A as appointment-service
    participant N as notification-service

    D->>S: POST /api/v1/schedules/{id}/withdraw {reason}
    Note over S: tx: delete schedule and its slots<br/>+ ScheduleCancelled (with the booked<br/>slotId / appointmentId pairs) into outbox_events
    S-->>D: 200 {scheduleId, affectedAppointments}
    S-)K: schedule-events (key = scheduleId)
    K-)A: ScheduleEventConsumer
    loop each reservation
        Note over A: lease + tx: appointment CANCELLED,<br/>reason SCHEDULE_CANCELLED: text<br/>+ AppointmentCancelled in outbox<br/>(skip if already cancelled or moved)
    end
    A-)K: appointment-events: AppointmentCancelled (one per appointment)
    K-)N: notification type CANCELLED for each patient
```

**Why a compensation:** the schedule is deleted in Schedule's own transaction and cannot be rolled back from outside. The bookings that depended on it are cancelled afterwards, and each cancellation is announced to the patient. The system becomes consistent eventually, and no service writes into another service's database.

### Failure paths

```mermaid
flowchart TD
    M[message on schedule-events] --> V{valid?}
    V -- "malformed JSON, wrong eventType,<br/>missing fields" --> DLT1[schedule-events.DLT at once<br/>no retry]
    V -- yes --> H[cancel appointments]
    H -- ok --> OK[offset committed]
    H -- "transient error<br/>(database, lease busy)" --> R[retry 3 times, 1 s apart]
    R -- ok --> OK
    R -- still failing --> DLT2[schedule-events.DLT<br/>same partition number]
```

| What goes wrong | What happens |
|---|---|
| Kafka is down when the doctor withdraws the schedule | The event stays `PENDING` in Schedule's `outbox_events` and is sent when Kafka returns; the doctor already got the answer. |
| The same event arrives twice (at-least-once) | Appointments that are already `CANCELLED` or moved to another slot are skipped. |
| Appointment is busy with another saga on that appointment | The lease conflict is treated as transient: the message is retried. |
| A message can never be processed | It goes to `schedule-events.DLT`; the counter `appointment.schedule.events.invalid` grows; look at it in Kafka UI (`docker compose --profile tools up -d`). |
| Notification cannot deliver | The attempt is recorded in `notification_attempts`; the notification is retried up to `NOTIFICATION_MAX_ATTEMPTS`, then marked failed; an admin can retry it (`POST /api/v1/notifications/{id}/retry`). |

## 4. Appointment status machine

```mermaid
stateDiagram-v2
    [*] --> RESERVING: book
    RESERVING --> PENDING: slot reserved
    RESERVING --> FAILED: Schedule refused or unknown
    PENDING --> CONFIRMED: doctor confirms
    PENDING --> CANCELLED: cancel, schedule withdrawn
    CONFIRMED --> CANCELLED: cancel, schedule withdrawn
    CONFIRMED --> COMPLETED: after the start time
    PENDING --> PENDING: reschedule (same doctor)
    CONFIRMED --> CONFIRMED: reschedule (same doctor)
    COMPLETED --> [*]
    CANCELLED --> [*]
    FAILED --> [*]
```

Rescheduling keeps the status; if the new slot cannot be reserved and the old one is lost, the appointment becomes `CANCELLED` with reason `RESCHEDULE_FAILED_SLOT_LOST` (see [APPOINTMENT_SERVICE.md](APPOINTMENT_SERVICE.md)).

## 5. Demo script for the defence

1. `docker compose up -d --build`, wait for `healthy`, open `http://localhost:8080/swagger-ui.html`.
2. Register and log in as a patient and as a doctor (`http/identity.http`); the doctor creates a room and a schedule.
3. The patient books a slot: 201 with a `Location` header; the notification appears in `GET /api/v1/notifications`.
4. The doctor withdraws the schedule (`http/schedule-withdraw.http`): the appointment becomes `CANCELLED` with reason `SCHEDULE_CANCELLED`, a second notification appears.
5. Failure path 1: `docker compose stop schedule-room-service`, book a few times: first 503 `SCHEDULE_UNAVAILABLE`, then an immediate 503 `SCHEDULE_CIRCUIT_OPEN`; `start` it again and the circuit closes.
6. Failure path 2: send a malformed message to `schedule-events` in Kafka UI and show it in `schedule-events.DLT`.
7. Show `http://localhost:9090/targets`: every service is UP.

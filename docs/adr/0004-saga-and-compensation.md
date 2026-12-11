# ADR-0004: Saga with compensation instead of distributed transactions

Status: Accepted

## Context
Booking touches two databases (Appointment stores the appointment, Schedule holds the slot). There is no shared transaction between services ([ADR-0001](0001-database-per-service.md)), so a half-finished booking must be repaired by the services themselves.

## Decision
Business processes are sequences of **short local transactions**. A database transaction is never held open across a network call. Each step has a compensating action.

**Booking (REST, orchestrated by Appointment):** save the appointment as `RESERVING` → `reserve` the slot in Schedule → `PENDING` + event. If Schedule clearly refuses (409, 404, 400) the booking is `FAILED`, nothing to undo. If the outcome is unknown (timeout, 5xx), the booking is `FAILED` with `slot_release_pending`, and a job releases the slot after at least 15 s, so a late `reserve` cannot land after the `release`. Cancel and reschedule take a short lease on the appointment so two sagas do not interleave. Calls are idempotent.

**Schedule withdrawn (Kafka, choreographed):** Schedule deletes the schedule and publishes `ScheduleCancelled` with the booked `slotId`/`appointmentId` pairs. Appointment consumes it and cancels each appointment (reason `SCHEDULE_CANCELLED`), publishing `AppointmentCancelled`; Notification informs the patients.

## Alternatives considered
* **Two-phase commit / XA:** not supported by Kafka and it ties services together.
* **Orchestrator service (Camunda, Temporal):** powerful, but a new component and a new concept to learn for a small flow.
* **Booking by event only (no REST reserve):** a patient would get "accepted" and learn about a lost race later; the synchronous reserve gives an immediate 409.
* **Withdrawal by REST (Schedule calls Appointment):** Schedule would have to know about Appointment and wait for it.

## Consequences
* (+) No locks across services; a crash at any step leaves a state that a job or a message repairs (a stale `RESERVING` row is failed after 2 minutes and its slot released).
* (+) The cancellation is saved even when Schedule is down; the slot is released later.
* (−) Intermediate states are visible (`RESERVING`, `slot_release_pending`) and need background jobs.
* (−) Known gap: a crash between `release(old)` and the end of a reschedule leaves the appointment pointing to a free slot. A single atomic `move` endpoint in Schedule would close it (see `docs/APPOINTMENT_SERVICE.md`).

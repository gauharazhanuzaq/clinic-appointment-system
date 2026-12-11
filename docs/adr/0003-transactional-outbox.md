# ADR-0003: Transactional outbox for publishing events

Status: Accepted

## Context
A service must change its database **and** publish an event. Doing both directly is a dual write: if the database commits and Kafka is down the event is lost; if the event is sent first and the commit fails, the event announces something that never happened.

## Decision
Appointment and Schedule write the event into an `outbox_events` table **in the same database transaction** as the state change. A background `OutboxRelay` reads `PENDING` rows in order, sends them with an idempotent producer (`acks=all`) and marks them `SENT`.

* A failed send is retried with exponential backoff (2, 4, 8 … seconds, at most 5 minutes). After `clinic.outbox.max-attempts` (5) the row is `DEAD`: logged at ERROR, counted in the gauge `appointment.outbox.dead.events`, listed at `GET /api/v1/appointments/outbox/dead`, and an admin can requeue it with `PATCH .../{id}/requeue`.
* When one event of an appointment cannot be sent, its later events wait, so they never overtake it.
* The relay can be switched off with `clinic.outbox.enabled=false` (used in tests).

## Alternatives considered
* **Publish inside the transaction (`KafkaTemplate.send` in the service method):** the dual-write problem above.
* **Kafka transactions:** they cover only Kafka, not the PostgreSQL commit.
* **CDC with Debezium:** the cleanest, but adds another component to run and explain; too heavy for this project.

## Consequences
* (+) An event exists if and only if the change was committed; a Kafka outage only delays events.
* (−) At-least-once delivery: after a crash between "Kafka acked" and "marked SENT" an event is sent twice. Consumers dedupe by `eventId`.
* (−) A little latency (the relay polls) and one more table to clean up in a real deployment.

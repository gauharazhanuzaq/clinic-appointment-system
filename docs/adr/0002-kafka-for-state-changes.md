# ADR-0002: State changes travel as Kafka events, REST is for queries

Status: Accepted

## Context
When an appointment is booked or cancelled, other services must react (a patient must be notified; a withdrawn schedule must cancel appointments). If Appointment called Notification over REST, a Notification outage would break booking, and every new reaction would need a code change in Appointment.

## Decision
* Anything that **happened** is published as an event to Kafka: `appointment-events` (Appointment → Notification) and `schedule-events` (Schedule → Appointment). Five appointment event types and one schedule event type, defined once in the `common` module (`kz.clinic.common.event`).
* REST is used for **questions that need an answer now** (`GET /internal/slots/{id}/availability`, `GET /internal/doctors/{id}`) and for the short slot hold during booking (`reserve` / `release`, see ADR-0004).
* The message **key is the aggregate id** (`appointmentId`, `scheduleId`), so all events of one appointment are in one partition and are consumed in order.
* Topics are created by the producing service (`NewTopic` beans), with 3 partitions and replication factor 1 (single broker). Each topic has a `.DLT` topic with the same number of partitions.

## Alternatives considered
* **REST everywhere:** the simplest to debug, but it couples availability (A is down if B is down) and needs retries written by hand.
* **A separate topic per event type:** more topics to manage; ordering between `Created` and `Cancelled` of one appointment would be lost because they would be in different topics.
* **Key = patientId:** would order a patient's events, but we need order per appointment.

## Consequences
* (+) Notification can be down or slow without affecting booking; new consumers need no change in the producer.
* (+) Per-aggregate ordering without a global lock.
* (−) Eventual consistency: the notification appears a moment after the booking.
* (−) Delivery is at least once, so consumers must be idempotent ([ADR-0008](0008-consumer-retry-and-dlt.md)).
* (−) Event classes are shared in `common`; a change to a field is a change for every service. The rules are in `docs/event-contracts.md`, section 10.

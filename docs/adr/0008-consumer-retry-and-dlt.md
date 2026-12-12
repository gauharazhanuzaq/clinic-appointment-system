# ADR-0008: Retry, then dead-letter topic on every consumer; idempotent handlers

Status: Accepted

## Context
Kafka redelivers a message until the listener succeeds. A message that can never be processed (broken JSON) would block its partition forever; a transient failure (database restarting) should be retried, not dropped. Delivery is at least once, so the same event can also arrive twice.

## Decision
Every `@KafkaListener` (Notification on `appointment-events`, Appointment on `schedule-events`) has a `DefaultErrorHandler` with a `DeadLetterPublishingRecoverer` to `<topic>.DLT`:

* **Unusable message** (`InvalidEventException`: bad JSON, wrong `eventType`, missing required fields): **not retried**, dead-lettered at once.
* **Transient failure:** retried with a fixed backoff (default 3 retries, 1 s apart; `clinic.kafka.max-retries`, `clinic.kafka.backoff-ms`), then dead-lettered to the same partition number of the `.DLT` topic (so the DLT has the same 3 partitions).
* **Idempotent handlers:** Notification stores each `eventId` once and ignores duplicates; Appointment skips appointments that are already cancelled or moved.
* Counters show what happens (`appointment.schedule.events.received/invalid/cancelled.appointments`).

## Alternatives considered
* **Retry forever:** one poison message stops the partition.
* **Log and skip:** the message is lost silently.
* **Non-blocking retry topics (`@RetryableTopic`):** better throughput and no head-of-line blocking, but more topics and harder to explain; with our volume, in-place retry is enough.

## Consequences
* (+) A bad message cannot block the partition and is kept for inspection (Kafka UI) and manual replay.
* (+) Duplicates are harmless.
* (−) A transient failure blocks that partition for the retry time (about 3 s).
* (−) Nobody reads the `.DLT` topics automatically yet; replaying a dead letter is a manual step.

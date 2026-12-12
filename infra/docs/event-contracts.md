# Event Contracts

## 1. Purpose

This document defines the Kafka event contracts used for asynchronous communication between microservices in the Clinic Appointment Management System.

All team members must follow these contracts to ensure consistency in event names, topic names, and message payloads.

## 2. Event Communication

The system uses Apache Kafka for asynchronous communication between microservices.

| Producer | Consumer | Purpose |
|---|---|---|
| Appointment Service | Notification Service | Deliver appointment-related events for notification processing |

**Kafka Topic:** `appointment-events`

**Message Format:** JSON

## 3. Common Event Structure

All appointment events use the following common structure:

```json
{
  "eventId": "evt-001",
  "eventType": "AppointmentCreated",
  "occurredAt": "2026-12-10T09:00:00",
  "appointmentId": 101,
  "patientId": 201,
  "doctorId": 301,
  "appointmentDate": "2026-12-15T10:00:00"
}
```

### Field Description

| Field | Type | Description |
|---|---|---|
| `eventId` | String | Unique event identifier. Used as an idempotency key. |
| `eventType` | String | Event name. |
| `occurredAt` | LocalDateTime (ISO 8601) | Date and time when the event was created. |
| `appointmentId` | Long | Appointment identifier. |
| `patientId` | Long | Patient identifier. |
| `doctorId` | Long | Doctor identifier. |
| `appointmentDate` | LocalDateTime (ISO 8601) | Appointment date and time. |

### Date and Time Format

All date-time fields use the ISO 8601 format without a UTC offset or `Z` suffix.

Example: `2026-12-15T10:00:00`

The application uses the `Asia/Almaty` time zone. Date-time values are interpreted as clinic-local time.

### Identifier Rules

- `eventId` is a String and must be unique.
- `appointmentId`, `patientId`, and `doctorId` are Long values.
- Numeric identifiers must be sent as JSON numbers, not strings.
- All services must use the same identifier types.

## 4. Event Definitions

### 4.1 AppointmentCreated

**Description:** Triggered when a new appointment is successfully created.

| Property | Value |
|---|---|
| Producer | Appointment Service |
| Consumer | Notification Service |
| Topic | `appointment-events` |

**Expected behavior:**

1. Appointment Service publishes the event after successfully creating an appointment.
2. Notification Service consumes the event.
3. Notification Service creates a notification record with status `PENDING`.

### 4.2 AppointmentConfirmed

**Description:** Triggered when an appointment is confirmed.

| Property | Value |
|---|---|
| Producer | Appointment Service |
| Consumer | Notification Service |
| Topic | `appointment-events` |

**Expected behavior:**

- Notification Service creates an appointment confirmation notification.

### 4.3 AppointmentCancelled

**Description:** Triggered when an appointment is cancelled.

| Property | Value |
|---|---|
| Producer | Appointment Service |
| Consumer | Notification Service |
| Topic | `appointment-events` |

Additional field:

| Field | Type | Required | Description |
|---|---|---|---|
| `cancellationReason` | String | No | Reason for appointment cancellation. |

**Expected behavior:**

- Notification Service creates a cancellation notification.

### 4.4 AppointmentRescheduled

**Description:** Triggered when an appointment date or time is changed.

| Property | Value |
|---|---|
| Producer | Appointment Service |
| Consumer | Notification Service |
| Topic | `appointment-events` |

Additional field:

| Field | Type | Required | Description |
|---|---|---|---|
| `previousAppointmentDate` | LocalDateTime (ISO 8601) | Yes | Previous appointment date and time. |

**Expected behavior:**

- Notification Service informs the patient about the updated appointment date and time.

### 4.5 ReminderRequested

**Description:** Triggered when an appointment reminder needs to be processed.

| Property | Value |
|---|---|
| Producer | Appointment Service |
| Consumer | Notification Service |
| Topic | `appointment-events` |

**Expected behavior:**

- Notification Service creates a reminder notification.
- The reminder scheduling mechanism will be defined during implementation.

## 5. Notification Processing

Notification Service consumes appointment events and creates notification records.

### Notification Statuses

| Status | Description |
|---|---|
| `PENDING` | Notification received and waiting for processing. |
| `SENT` | Notification successfully processed or sent. |
| `FAILED` | Notification delivery or processing failed. |

For the Walking Skeleton, actual email or SMS delivery is not required. The service can save a notification record and log successful event processing.

## 6. Error Handling

Notification Service must follow these rules:

- Invalid messages must not crash the consumer.
- Processing errors must be logged.
- Failed messages should be retried.
- Messages that cannot be processed after retries should be sent to a Dead Letter Topic (DLT).
- Retry count and DLT configuration will be agreed during implementation.

## 7. Duplicate Event Handling

Kafka may deliver the same event more than once.

Notification Service should use `eventId` as an idempotency key to prevent duplicate notification records.

If an event with the same `eventId` has already been processed, it should not create another notification record.

## 8. Walking Skeleton Integration

For the first integration milestone, only one event is required:

**`AppointmentCreated`**

### Event Flow

1. A patient creates an appointment.
2. Appointment Service saves the appointment.
3. Appointment Service publishes `AppointmentCreated` to `appointment-events`.
4. Notification Service consumes the event.
5. Notification Service creates a notification record.
6. The processing result is logged.

**Expected Result:** Successful asynchronous communication between Appointment Service and Notification Service through Kafka.

## 9. Team Responsibilities

| Team Member | Role | Responsibility |
|---|---|---|
| Мирас | Security Lead | Identity Service, JWT and authorization |
| Әмина | Integration Lead | Appointment Service, Kafka Producer and event publishing |
| Алинұр | Platform Lead | Kafka infrastructure and Docker Compose configuration |
| Гауһар | Quality Lead | Notification Service, Kafka Consumer, event processing and notification records |

## 10. Contract Change Rules

- Event names must remain consistent across producers and consumers.
- Field names and data types must not be changed without discussion.
- Payload changes must be agreed upon by the producer and consumer owners.
- New events must be documented before implementation.
- All services must use the same Kafka topic and compatible JSON structures.
- All date-time values must follow the `Asia/Almaty` local-time convention.
- All appointment, patient, and doctor identifiers must use the `Long` type.

## 11. Producer Notes (Appointment Service, Әмина)

Details: [APPOINTMENT_SERVICE.md](APPOINTMENT_SERVICE.md).

- **Key and ordering.** The Kafka message key is the `appointmentId`, so all events of one appointment land in one partition and keep their order.
- **At-least-once.** Events are written to a transactional outbox and relayed to Kafka. The same event can be delivered twice. Consumers must dedupe by `eventId` (section 7).
- **Optional fields appear only when defined.** `cancellationReason` only on `AppointmentCancelled` (and only if given), `previousAppointmentDate` always on `AppointmentRescheduled`. Other events do not contain these keys at all (they are omitted, not `null`). **Consumers must ignore unknown fields.**
- **`AppointmentCreated` vs `AppointmentConfirmed`.** `AppointmentCreated` is published when the booking succeeds (status `PENDING`); `AppointmentConfirmed` when the doctor confirms.
- **`ReminderRequested`.** Published once, `reminder-lead-hours` (24 h) before a `CONFIRMED` appointment. It is *the moment to remind*, not a request to schedule something: the Notification Service creates the reminder notification right away. After a reschedule a new one is published for the new time.
- **Dead-letter topic.** `appointment-events.DLT` (3 partitions, declared by Appointment Service). A consumer using Spring Kafka's `DeadLetterPublishingRecoverer` publishes there by default. Producer-side failures (events that could not be sent to Kafka) stay in the outbox as `DEAD` and are handled through the admin endpoints.
- **Cancelled by the system.** A reschedule that lost both slots publishes `AppointmentCancelled` with `cancellationReason = "RESCHEDULE_FAILED_SLOT_LOST"`.

---

**Contract Status:** Proposed — pending team approval.

**Initial Implementation:** `AppointmentCreated`

**Implemented by the producer:** all five events (`AppointmentCreated`, `AppointmentConfirmed`, `AppointmentCancelled`, `AppointmentRescheduled`, `ReminderRequested`).

**Main Kafka Topic:** `appointment-events`

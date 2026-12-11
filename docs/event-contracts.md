# Event Contracts

## 1. Purpose

This document defines the Kafka event contracts used for asynchronous communication between microservices in the Clinic Appointment Management System.

All team members must follow these contracts to ensure consistency in event names, topic names, and message payloads.

## 2. Event Communication

The system uses Apache Kafka for asynchronous communication between microservices.

| Producer | Consumer | Purpose |
|---|---|---|
| Appointment Service | Notification Service | Deliver appointment-related events for notification processing |
| Schedule Service | Appointment Service | A schedule was withdrawn: cancel the appointments that held its slots (section 11) |

**Kafka Topics:** `appointment-events` (Appointment → Notification), `schedule-events` (Schedule → Appointment).
Each has a dead-letter topic: `appointment-events.DLT`, `schedule-events.DLT`.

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
- Agreed configuration: an invalid message (malformed JSON, missing field, unknown `eventType`) goes to `appointment-events.DLT` immediately; a technical failure is retried 3 times, 1 second apart, and then goes to the DLT. Details: [NOTIFICATION_SERVICE.md](NOTIFICATION_SERVICE.md).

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

## 11. Schedule Events (topic `schedule-events`)

| Property | Value |
|---|---|
| Producer | Schedule Service (transactional outbox, at-least-once) |
| Consumer | Appointment Service (group `appointment-service`) |
| Topic | `schedule-events` (3 partitions), dead-letter topic `schedule-events.DLT` |
| Message key | `scheduleId` (all events of one schedule stay in order) |
| Java classes | `kz.clinic.common.event.ScheduleEvent`, `EventTypes` (module `common`) |

### 11.1 ScheduleCancelled

**Description:** A doctor or an admin withdrew a schedule that may already have bookings. The schedule and its slots no longer exist.

```json
{
  "eventId": "evt-6f1c...",
  "eventType": "ScheduleCancelled",
  "occurredAt": "2026-12-10T09:00:00",
  "scheduleId": 55,
  "doctorId": 301,
  "workDate": "2026-12-15",
  "reason": "Doctor is ill",
  "reservations": [
    { "slotId": 701, "appointmentId": 101 },
    { "slotId": 702, "appointmentId": 102 }
  ]
}
```

| Field | Type | Required | Description |
|---|---|---|---|
| `eventId` | String | Yes | Unique id (idempotency key). |
| `eventType` | String | Yes | `ScheduleCancelled`. |
| `occurredAt` | LocalDateTime | Yes | When the schedule was withdrawn (clinic-local, no offset). |
| `scheduleId` | Long | Yes | The withdrawn schedule; also the message key. |
| `doctorId` | Long | Yes | Owner of the schedule. |
| `workDate` | LocalDate | Yes | The day of the schedule. |
| `reason` | String | No | Free text, max 200 characters. |
| `reservations` | Array | Yes | Booked slots at that moment. May be empty. Each item: `slotId` (Long) and `appointmentId` (Long), both required. |

**Expected behavior (compensation):**

1. Appointment Service cancels every listed appointment that is still `PENDING` or `CONFIRMED` and still holds that slot,
   with `cancellationReason` = `SCHEDULE_CANCELLED` (plus `: <reason>` when given).
2. For each of them it writes an `AppointmentCancelled` event (section 4.3) to its outbox → Notification Service informs the patient.
3. Appointments that are already cancelled, completed or moved to another slot are skipped (idempotent).

### 11.2 Errors

* An unusable message (malformed JSON, `eventType` other than `ScheduleCancelled`, missing `eventId`, `scheduleId`, `reservations`, or an item without `slotId`/`appointmentId`) is **not retried**: it goes to `schedule-events.DLT` at once.
* A transient failure is retried 3 times, 1 second apart (`clinic.kafka.max-retries`, `clinic.kafka.backoff-ms`), then the message goes to `schedule-events.DLT` (same partition number).

## 10. Contract Change Rules

- Event names must remain consistent across producers and consumers.
- Field names and data types must not be changed without discussion.
- Payload changes must be agreed upon by the producer and consumer owners.
- New events must be documented before implementation.
- All services must use the same Kafka topic and compatible JSON structures.
- All date-time values must follow the `Asia/Almaty` local-time convention.
- All appointment, patient, and doctor identifiers must use the `Long` type.

---

**Contract Status:** Proposed — pending team approval.

**Initial Implementation:** `AppointmentCreated`

**Kafka Topics:** `appointment-events`, `schedule-events`

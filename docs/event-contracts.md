Event Contracts

1. Purpose

This document defines the Kafka event contracts used for communication between microservices in the Clinic Appointment Management System.

All team members must follow these contracts when implementing event producers and consumers.

The goal is to ensure consistent communication between services and avoid mismatches in event names, topic names, and payload structures.

2. Event Communication

Kafka is used for asynchronous communication between microservices.

Producer	Consumer	Purpose
Appointment Service	Notification Service	Send appointment-related notifications

Kafka topic: appointment-events

Message format: JSON

3. Common Event Structure

All appointment events must follow a common structure.

{
  "eventId": "evt-001",
  "eventType": "AppointmentCreated",
  "occurredAt": "2026-12-10T09:00:00Z",
  "appointmentId": "apt-001",
  "patientId": "pat-001",
  "doctorId": "doc-001",
  "appointmentDate": "2026-12-15T10:00:00Z"
}

Common fields

Field	Type	Description
eventId	String	Unique event identifier
eventType	String	Name of the event
occurredAt	String (ISO 8601)	Time when the event occurred
appointmentId	String	Unique appointment identifier
patientId	String	Patient identifier
doctorId	String	Doctor identifier
appointmentDate	String (ISO 8601)	Appointment date and time

All fields in the common structure are required for the events defined below.

4. Event Definitions

4.1 AppointmentCreated

Purpose: Sent when a new appointment is successfully created.

* Producer: Appointment Service
* Consumer: Notification Service
* Topic: appointment-events

Example:

{
  "eventId": "evt-001",
  "eventType": "AppointmentCreated",
  "occurredAt": "2026-12-10T09:00:00Z",
  "appointmentId": "apt-001",
  "patientId": "pat-001",
  "doctorId": "doc-001",
  "appointmentDate": "2026-12-15T10:00:00Z"
}

Expected consumer behavior:

* Receive the event.
* Process the appointment information.
* Create a notification record.
* Set notification status to PENDING.

4.2 AppointmentConfirmed

Purpose: Sent when an appointment is confirmed.

* Producer: Appointment Service
* Consumer: Notification Service
* Topic: appointment-events

Payload: Common Event Structure.

Expected consumer behavior:

* Create an appointment confirmation notification.

4.3 AppointmentCancelled

Purpose: Sent when an appointment is cancelled.

* Producer: Appointment Service
* Consumer: Notification Service
* Topic: appointment-events

Additional field:

Field	Type	Description
cancellationReason	String	Reason for cancellation; optional

Expected consumer behavior:

* Create an appointment cancellation notification.

4.4 AppointmentRescheduled

Purpose: Sent when an appointment date or time is changed.

* Producer: Appointment Service
* Consumer: Notification Service
* Topic: appointment-events

Additional fields:

Field	Type	Description
previousAppointmentDate	String (ISO 8601)	Previous appointment date and time

Expected consumer behavior:

* Inform the patient about the updated appointment date and time.

4.5 ReminderRequested

Purpose: Sent when a reminder needs to be sent before an appointment.

* Producer: Appointment Service
* Consumer: Notification Service
* Topic: appointment-events

Payload: Common Event Structure.

Expected consumer behavior:

* Create a reminder notification.

The reminder scheduling mechanism will be defined during implementation.

5. Notification Processing Rules

Notification Service must:

1. Consume events from appointment-events.
2. Identify the event using eventType.
3. Process the event according to its type.
4. Create a notification record.
5. Store the notification status.

Notification statuses:

Status	Description
PENDING	Notification received and waiting to be processed
SENT	Notification successfully processed/sent
FAILED	Notification processing failed

For the Walking Skeleton, actual SMS or email delivery is not required. The service can create a notification record and log successful processing.

6. Error Handling

* Invalid messages must not crash the consumer.
* Failed message processing should be logged.
* The consumer should support retrying failed messages.
* Messages that cannot be processed after retries should be sent to a Dead Letter Topic (DLT).
* The exact retry count and DLT configuration will be agreed during integration.

7. Event Processing and Duplicate Messages

Kafka may deliver the same event more than once.

Notification Service should use eventId to identify duplicate events and avoid creating duplicate notification records.

8. Walking Skeleton Requirements

For the first working integration, only one event is required:

AppointmentCreated

Expected flow:

1. A patient creates an appointment.
2. Appointment Service saves the appointment.
3. Appointment Service publishes AppointmentCreated to appointment-events.
4. Notification Service consumes the event.
5. Notification Service creates a notification record.
6. The processing result is logged.

This demonstrates successful asynchronous communication between two microservices.

9. Team Responsibilities

Team Member	Responsibility
Әмина — Appointment Service	Implement Kafka Producer and publish events according to this document
Гауһар — Notification Service	Implement Kafka Consumer and process events according to this document
Алинұр — Platform Lead	Configure Kafka infrastructure in Docker Compose
Мирас — Security Lead	Ensure event processing follows the system’s security requirements where applicable

10. Contract Change Rules

To avoid integration problems:

* Event names and field names must not be changed without notifying the team.
* Changes to event payloads must be discussed by the producer and consumer owners.
* New events must be documented before implementation.
* All services must use the same topic name and compatible payload structures.

Important: This document is the team’s proposed shared contract. The Appointment Service and Notification Service owners must review and agree on it before implementation. Once agreed, it becomes the reference for both services.

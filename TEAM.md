# TEAM.md

## 1. Team Members and Roles

| Member | Role | Owned Service |
|---|---|---|
| Мирас | A — Security Lead | Identity Service |
| Әмина | B — Integration Lead | Appointment Service |
| Алинұр | C — Platform Lead | Schedule & Room Service |
| Гауһар | D — Quality Lead | Notification Service |

## 2. Chosen Domain

**Domain:** Clinic Appointment Management System

**Description:**

A microservices-based system for managing clinic appointments. Patients can find doctors, view available schedules, book appointments, cancel or reschedule visits, and receive notifications and reminders.

## 3. Service Ownership and Cross-Cutting Responsibilities

### A — Мирас: Identity Service
**Service ownership:**
- Patient and doctor registration.
- User authentication.
- User roles and permissions.
- JWT token management.

**Cross-cutting ownership:**
- JWT issuing and validation.
- API Gateway authentication filter.
- Role-based access control.
- Ownership rules across all services.

### B — Әмина: Appointment Service
**Service ownership:**
- Create appointments.
- Cancel appointments.
- Reschedule appointments.
- Manage appointment statuses.
- Coordinate the appointment booking process.

**Cross-cutting ownership:**
- Kafka topics and event contracts.
- Business flow and compensation.
- Dead-letter handling.

### C — Алинұр: Schedule & Room Service
**Service ownership:**
- Manage doctor schedules.
- Manage clinic rooms.
- Define available appointment slots.
- Check schedule availability.
- Reserve and release time slots.

**Cross-cutting ownership:**
- Maven parent and common module.
- API Gateway.
- Dockerfiles.
- Docker Compose.

### D — Гауһар: Notification Service
**Service ownership:**
- Send appointment confirmations.
- Send cancellation notifications.
- Send rescheduling notifications.
- Send appointment reminders.
- Manage notification history and delivery statuses.

**Cross-cutting ownership:**
- Test setup with Testcontainers.
- Actuator and Prometheus metrics.
- Logging format.

## 4. Context Map

The system consists of four microservices:

1. **Identity Service** — manages patients, doctors, authentication and authorization.
2. **Appointment Service** — manages the appointment lifecycle and booking process.
3. **Schedule & Room Service** — manages doctor schedules, available time slots and clinic rooms.
4. **Notification Service** — manages appointment notifications and reminders.

The API Gateway provides a single entry point for client requests. Services communicate through REST APIs and Apache Kafka events.

## 5. Kafka Events

| Event | Producer | Consumer | Description |
|---|---|---|---|
| AppointmentCreated | Appointment Service | Notification Service | A new appointment has been created. |
| AppointmentCancelled | Appointment Service | Notification Service | An appointment has been cancelled. |
| AppointmentRescheduled | Appointment Service | Notification Service | An appointment has been rescheduled. |
| AppointmentConfirmed | Appointment Service | Notification Service | An appointment has been confirmed. |
| ReminderRequested | Appointment Service | Notification Service | An appointment reminder must be scheduled. |

## 6. REST Calls Between Services

| Source Service | Target Service | Purpose |
|---|---|---|
| Appointment Service | Identity Service | Validate patient and doctor accounts. |
| Appointment Service | Schedule & Room Service | Check available appointment slots. |
| Appointment Service | Schedule & Room Service | Reserve or release appointment slots. |
| Schedule & Room Service | Identity Service | Validate doctor information. |
| API Gateway | Identity Service | Validate JWT tokens. |

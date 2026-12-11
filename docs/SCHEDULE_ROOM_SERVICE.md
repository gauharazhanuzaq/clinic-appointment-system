# Schedule & Room Service — API contract

Owner: **Алинұр**. Port 8083. Database `schedule_db`. Swagger UI: http://localhost:8083/swagger-ui.html

## Model

- **Room**: a clinic room (`code` is unique, e.g. "101"). Deleting a room only deactivates it (soft delete).
- **Schedule**: one doctor's shift in one room on one date, e.g. 09:00–13:00 in slots of 30 min. Creating a schedule generates its **slots**.
- **Time slot**: `AVAILABLE` or `RESERVED`. A reserved slot holds an `appointmentId`.

Rules:
- A doctor can't have two overlapping schedules on the same date, and a room can't be booked twice for overlapping time. Back-to-back is fine (09–12 and 12–13).
- Slot length is 5–240 min. If the shift doesn't divide evenly, the leftover tail is dropped (09:00–10:50 with 30 min gives 3 slots).
- A schedule can't be created for a past date. A slot that has already started can't be reserved.
- A schedule with reserved slots can't be deleted. A room with schedules today or later can't be deactivated.
- One appointment holds at most one slot.

## Public API (through the gateway, `http://localhost:8080`)

| Method | Path | Description |
|---|---|---|
| POST | `/api/rooms` | `{"code":"101","name":"Therapy","floor":1}` → 201 |
| GET | `/api/rooms?activeOnly=true` | list rooms |
| GET | `/api/rooms/{id}` | one room |
| PUT | `/api/rooms/{id}` | update (same body as POST) |
| DELETE | `/api/rooms/{id}` | deactivate → 200 with the room |
| POST | `/api/schedules` | `{"doctorId":7,"roomId":1,"workDate":"2026-12-10","startTime":"09:00","endTime":"13:00","slotDurationMinutes":30}` → 201, includes `totalSlots` |
| GET | `/api/schedules?doctorId=&roomId=&from=&to=` | default range: today … +7 days, max 62 days |
| GET | `/api/schedules/{id}` | one schedule with `totalSlots`, `reservedSlots` |
| DELETE | `/api/schedules/{id}` | 204; 409 `SCHEDULE_HAS_RESERVATIONS` if any slot is reserved |
| GET | `/api/slots?doctorId=&roomId=&status=AVAILABLE&from=&to=` | default range: today only, max 31 days. `status=AVAILABLE` hides slots that have already started |
| GET | `/api/slots/{id}` | one slot |
| GET | `/api/slots/{id}/availability` | `{"slotId":1,"available":true,"status":"AVAILABLE",...,"reason":null}`. `reason` is `RESERVED` or `SLOT_IN_PAST` |

Role checks (who may create rooms or schedules) are not enforced yet. They come with Мирас's RBAC through `X-User-Roles`.

## Internal API (for Appointment Service — Әмина)

Call it directly at `http://schedule-room-service:8083`. The gateway does not route it.

| Method | Path | Body | Result |
|---|---|---|---|
| GET | `/internal/slots/{id}/availability` | — | same as the public one |
| POST | `/internal/slots/{id}/reserve` | `{"appointmentId": 55}` | 200 + slot |
| POST | `/internal/slots/{id}/release` | `{"appointmentId": 55}` | 200 + slot |

**Guarantees for the booking flow and compensation:**
- **reserve is idempotent.** Repeating it with the same `appointmentId` returns 200, so retries are safe.
- **release is idempotent.** Releasing a slot that is already free returns 200, so compensation can be retried safely.
- **Concurrency:** reserve and release lock the slot row (`SELECT … FOR UPDATE`). If two appointments race for one slot, exactly one gets 200; the other gets 409.

Error codes (HTTP status, then `error`):

| Status | Code | When |
|---|---|---|
| 404 | `SLOT_NOT_FOUND` | no slot with that id |
| 409 | `SLOT_ALREADY_RESERVED` | another appointment holds the slot |
| 409 | `SLOT_IN_PAST` | the slot has already started |
| 409 | `APPOINTMENT_ALREADY_HAS_SLOT` | this appointment already holds another slot; release it first, e.g. when rescheduling |
| 409 | `SLOT_RESERVED_BY_OTHER` | release called with the wrong `appointmentId` |

**Rescheduling, suggested order:**
1. Reserve the new slot.
2. Update the appointment.
3. Release the old slot.

The rule "one appointment, one slot" means step 1 is refused while the old slot is still held. Two options:
- release the old slot first, and re-reserve it as compensation if step 1 fails; or
- tell Алинұр and we add a `/internal/slots/{id}/move` endpoint. ← **Әмина to decide.**

## Calls to Identity Service (Мирас)

With `DOCTOR_VALIDATION_ENABLED=true`, creating a schedule calls `GET http://identity-service:8081/internal/doctors/{doctorId}` with `Authorization: Bearer <INTERNAL_API_TOKEN>`:
- 200: the doctor exists.
- 404: rejected with 400 `DOCTOR_NOT_FOUND`.
- Timeout or error: 503 `IDENTITY_UNAVAILABLE`.

This endpoint is a **proposal**. Until Мирас confirms and implements it, validation is off by default and any `doctorId` is accepted.

## Known limitations

- Two schedules created at exactly the same moment could both pass the overlap check (no DB-level exclusion constraint). This is acceptable for the project. Fix later if needed with a PostgreSQL `EXCLUDE` constraint.
- Tests run on H2 (PostgreSQL mode) with the real Flyway migrations. They can be moved to Testcontainers once Гауһар's shared test setup is in place.

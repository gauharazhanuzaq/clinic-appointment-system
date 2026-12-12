-- Demo rooms, schedules and slots (dev/docker only: db/seed is not on the Flyway path in the test profile).
-- Repeatable and idempotent. Doctor ids come from identity-service seed (2000-2003).
-- Dates are relative to the day the database is created, so there are always free future slots to book.
--
-- Id scheme (the appointment-service seed relies on it):
--   schedule id = 100 + (doctor_id - 2000) * 20 + (day_offset + 10)    e.g. doctor 2001, tomorrow -> 131
--   slot id     = schedule_id * 100 + slot_index                       slot_index 0 = 09:00, 1 = 09:30, ... 7 = 12:30
--   schedules 1 and 2 (2030-01-10 / 2030-01-11) match the notification-service demo rows for appointments 9001/9002.

INSERT INTO rooms (id, code, name, floor, active, created_at, updated_at) VALUES
 (1, 'R-101', 'General practice',   1, TRUE,  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 (2, 'R-102', 'Cardiology',         1, TRUE,  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 (3, 'R-201', 'Pediatrics',         2, TRUE,  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 (4, 'R-202', 'Neurology',          2, TRUE,  CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),
 (5, 'R-301', 'Procedure room',     3, FALSE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;

-- Fixed-date schedules for doctor 2000 (room 1).
INSERT INTO schedules (id, doctor_id, room_id, work_date, start_time, end_time, slot_duration_minutes, created_at) VALUES
 (1, 2000, 1, DATE '2030-01-10', TIME '09:00', TIME '13:00', 30, CURRENT_TIMESTAMP),
 (2, 2000, 1, DATE '2030-01-11', TIME '09:00', TIME '13:00', 30, CURRENT_TIMESTAMP)
ON CONFLICT DO NOTHING;

-- Doctors 2000-2003, each in their own room (1-4): one past day (-7) and the next 5 days.
INSERT INTO schedules (id, doctor_id, room_id, work_date, start_time, end_time, slot_duration_minutes, created_at)
SELECT 100 + (d.doctor_id - 2000) * 20 + (o.day_offset + 10),
       d.doctor_id, d.room_id, CURRENT_DATE + o.day_offset,
       TIME '09:00', TIME '13:00', 30,
       CURRENT_TIMESTAMP - INTERVAL '14 days'
FROM (VALUES (2000, 1), (2001, 2), (2002, 3), (2003, 4)) AS d(doctor_id, room_id)
CROSS JOIN (VALUES (-7), (1), (2), (3), (4), (5)) AS o(day_offset)
ON CONFLICT DO NOTHING;

-- 8 slots of 30 minutes per schedule, all AVAILABLE first.
INSERT INTO time_slots (id, schedule_id, doctor_id, room_id, start_at, end_at, status, appointment_id, reserved_at, version)
SELECT s.id * 100 + g.i, s.id, s.doctor_id, s.room_id,
       s.work_date + s.start_time + g.i * INTERVAL '30 minutes',
       s.work_date + s.start_time + (g.i + 1) * INTERVAL '30 minutes',
       'AVAILABLE', NULL, NULL, 0
FROM schedules s CROSS JOIN generate_series(0, 7) AS g(i)
WHERE s.id IN (1, 2) OR s.id BETWEEN 100 AND 199
ON CONFLICT DO NOTHING;

-- Slots held by the demo appointments (see appointment-service seed).
UPDATE time_slots t
SET status = 'RESERVED', appointment_id = r.appointment_id, reserved_at = t.start_at - INTERVAL '3 days'
FROM (VALUES (102, 9001), (204, 9002), (13102, 9003), (15204, 9004),
             (11300, 9005), (16301, 9006), (14303, 9008)) AS r(slot_id, appointment_id)
WHERE t.id = r.slot_id AND t.status = 'AVAILABLE'
  AND NOT EXISTS (SELECT 1 FROM time_slots x WHERE x.appointment_id = r.appointment_id);

SELECT setval('rooms_id_seq',      GREATEST((SELECT MAX(id) FROM rooms), 1));
SELECT setval('schedules_id_seq',  GREATEST((SELECT MAX(id) FROM schedules), 1));
SELECT setval('time_slots_id_seq', GREATEST((SELECT MAX(id) FROM time_slots), 1));

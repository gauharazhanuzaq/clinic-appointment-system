-- Demo appointments (dev/docker only: db/seed is not on the Flyway path in the test profile).
-- Repeatable and idempotent. Patient/doctor ids come from identity-service seed, slot ids from
-- schedule-room-service seed (slot id = schedule_id * 100 + index, 09:00 + 30 min * index).
-- Active appointments (PENDING/CONFIRMED) hold their slot in active_slot_id; finished ones do not.

INSERT INTO appointments (id, patient_id, doctor_id, slot_id, appointment_date, status, cancellation_reason,
                          slot_release_pending, active_slot_id, reminder_requested, lease_until, version,
                          created_at, updated_at)
VALUES
 -- fixed dates, match the notification-service demo rows
 (9001, 1000, 2000,   102, TIMESTAMP '2030-01-10 10:00', 'CONFIRMED', NULL, FALSE,   102, FALSE, NULL, 0,
        CURRENT_TIMESTAMP - INTERVAL '10 days', CURRENT_TIMESTAMP - INTERVAL '10 days'),
 (9002, 1000, 2000,   204, TIMESTAMP '2030-01-11 11:00', 'CONFIRMED', NULL, FALSE,   204, TRUE,  NULL, 0,
        CURRENT_TIMESTAMP - INTERVAL '10 days', CURRENT_TIMESTAMP - INTERVAL '10 days'),
 -- relative to today
 (9003, 1001, 2001, 13102, CURRENT_DATE + 1 + TIME '10:00', 'CONFIRMED', NULL, FALSE, 13102, FALSE, NULL, 0,
        CURRENT_TIMESTAMP - INTERVAL '3 days', CURRENT_TIMESTAMP - INTERVAL '3 days'),
 (9004, 1002, 2002, 15204, CURRENT_DATE + 2 + TIME '11:00', 'PENDING',   NULL, FALSE, 15204, FALSE, NULL, 0,
        CURRENT_TIMESTAMP - INTERVAL '1 day',  CURRENT_TIMESTAMP - INTERVAL '1 day'),
 (9005, 1003, 2000, 11300, CURRENT_DATE + 3 + TIME '09:00', 'CONFIRMED', NULL, FALSE, 11300, FALSE, NULL, 0,
        CURRENT_TIMESTAMP - INTERVAL '2 days', CURRENT_TIMESTAMP - INTERVAL '2 days'),
 (9006, 1001, 2003, 16301, CURRENT_DATE - 7 + TIME '09:30', 'COMPLETED', NULL, FALSE, NULL, TRUE, NULL, 0,
        CURRENT_TIMESTAMP - INTERVAL '12 days', CURRENT_TIMESTAMP - INTERVAL '7 days'),
 (9007, 1002, 2001, 13106, CURRENT_DATE + 1 + TIME '12:00', 'CANCELLED', 'Patient request: feeling better', FALSE, NULL, FALSE, NULL, 1,
        CURRENT_TIMESTAMP - INTERVAL '5 days', CURRENT_TIMESTAMP - INTERVAL '4 days'),
 (9008, 1000, 2002, 14303, CURRENT_DATE - 7 + TIME '10:30', 'COMPLETED', NULL, FALSE, NULL, TRUE, NULL, 0,
        CURRENT_TIMESTAMP - INTERVAL '12 days', CURRENT_TIMESTAMP - INTERVAL '7 days')
ON CONFLICT DO NOTHING;

SELECT setval('appointments_id_seq', GREATEST((SELECT MAX(id) FROM appointments), 1));

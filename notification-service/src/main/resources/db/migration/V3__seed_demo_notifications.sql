-- Demo data (separate from the schema on purpose). Event ids start with 'seed-' so they never clash with real events.
-- Patient 1000 / doctor 2000 do not have to exist in Identity Service: ids are only references.
INSERT INTO notifications (event_id, appointment_id, patient_id, doctor_id, event_type, type, message,
                           appointment_date, status, attempt_count, created_at, updated_at)
VALUES
 ('seed-evt-001', 9001, 1000, 2000, 'AppointmentCreated', 'BOOKED',
  'Your appointment #9001 with doctor 2000 is booked for 2030-01-10 10:00.',
  '2030-01-10 10:00:00', 'SENT', 1, '2026-12-01 09:00:00', '2026-12-01 09:00:00'),
 ('seed-evt-002', 9001, 1000, 2000, 'AppointmentConfirmed', 'CONFIRMED',
  'Your appointment #9001 on 2030-01-10 10:00 is confirmed.',
  '2030-01-10 10:00:00', 'SENT', 1, '2026-12-01 09:05:00', '2026-12-01 09:05:00'),
 ('seed-evt-003', 9002, 1000, 2000, 'ReminderRequested', 'REMINDER',
  'Reminder: you have appointment #9002 with doctor 2000 on 2030-01-11 11:00.',
  '2030-01-11 11:00:00', 'FAILED', 3, '2026-12-01 09:10:00', '2026-12-01 09:10:00');

-- seed-evt-001/002: delivered on the first attempt
INSERT INTO notification_attempts (notification_id, attempt_no, success, error, attempted_at)
SELECT id, 1, TRUE, NULL, created_at FROM notifications WHERE event_id IN ('seed-evt-001', 'seed-evt-002');

-- seed-evt-003: all 3 attempts failed (the retry limit is reached, so it stays FAILED)
INSERT INTO notification_attempts (notification_id, attempt_no, success, error, attempted_at)
SELECT n.id, g.no, FALSE, 'Seed: simulated delivery failure', n.created_at + (g.no * INTERVAL '1 minute')
FROM notifications n CROSS JOIN generate_series(1, 3) AS g(no) WHERE n.event_id = 'seed-evt-003';

UPDATE notifications SET failure_reason = 'Seed: simulated delivery failure' WHERE event_id = 'seed-evt-003';

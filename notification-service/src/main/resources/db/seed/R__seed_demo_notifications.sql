-- Notifications for the demo appointments 9003-9008 (dev/docker only: db/seed is not on the Flyway path
-- in the test profile). 9001/9002 are covered by V3__seed_demo_notifications.sql. Repeatable and idempotent.

INSERT INTO notifications (event_id, appointment_id, patient_id, doctor_id, event_type, type, message,
                           appointment_date, previous_appointment_date, status, attempt_count, created_at, updated_at)
SELECT v.event_id, v.appointment_id, v.patient_id, v.doctor_id, v.event_type, v.type,
       replace(v.message, '{date}', to_char(v.appointment_date, 'YYYY-MM-DD HH24:MI')),
       v.appointment_date, NULL, 'SENT', 1, v.created_at, v.created_at
FROM (VALUES
 ('seed-evt-101', 9003, 1001, 2001, 'AppointmentCreated',   'BOOKED',
  'Your appointment #9003 with doctor 2001 is booked for {date}.',
  CURRENT_DATE + 1 + TIME '10:00', CURRENT_TIMESTAMP - INTERVAL '3 days'),
 ('seed-evt-102', 9003, 1001, 2001, 'AppointmentConfirmed', 'CONFIRMED',
  'Your appointment #9003 on {date} is confirmed.',
  CURRENT_DATE + 1 + TIME '10:00', CURRENT_TIMESTAMP - INTERVAL '3 days' + INTERVAL '5 minutes'),
 ('seed-evt-103', 9004, 1002, 2002, 'AppointmentCreated',   'BOOKED',
  'Your appointment #9004 with doctor 2002 is booked for {date}.',
  CURRENT_DATE + 2 + TIME '11:00', CURRENT_TIMESTAMP - INTERVAL '1 day'),
 ('seed-evt-104', 9005, 1003, 2000, 'AppointmentCreated',   'BOOKED',
  'Your appointment #9005 with doctor 2000 is booked for {date}.',
  CURRENT_DATE + 3 + TIME '09:00', CURRENT_TIMESTAMP - INTERVAL '2 days'),
 ('seed-evt-105', 9005, 1003, 2000, 'AppointmentConfirmed', 'CONFIRMED',
  'Your appointment #9005 on {date} is confirmed.',
  CURRENT_DATE + 3 + TIME '09:00', CURRENT_TIMESTAMP - INTERVAL '2 days' + INTERVAL '5 minutes'),
 ('seed-evt-106', 9006, 1001, 2003, 'AppointmentCreated',   'BOOKED',
  'Your appointment #9006 with doctor 2003 is booked for {date}.',
  CURRENT_DATE - 7 + TIME '09:30', CURRENT_TIMESTAMP - INTERVAL '12 days'),
 ('seed-evt-107', 9006, 1001, 2003, 'ReminderRequested',    'REMINDER',
  'Reminder: you have appointment #9006 with doctor 2003 on {date}.',
  CURRENT_DATE - 7 + TIME '09:30', CURRENT_TIMESTAMP - INTERVAL '8 days'),
 ('seed-evt-108', 9007, 1002, 2001, 'AppointmentCreated',   'BOOKED',
  'Your appointment #9007 with doctor 2001 is booked for {date}.',
  CURRENT_DATE + 1 + TIME '12:00', CURRENT_TIMESTAMP - INTERVAL '5 days'),
 ('seed-evt-109', 9007, 1002, 2001, 'AppointmentCancelled', 'CANCELLED',
  'Your appointment #9007 on {date} has been cancelled. Reason: Patient request: feeling better.',
  CURRENT_DATE + 1 + TIME '12:00', CURRENT_TIMESTAMP - INTERVAL '4 days'),
 ('seed-evt-110', 9008, 1000, 2002, 'AppointmentCreated',   'BOOKED',
  'Your appointment #9008 with doctor 2002 is booked for {date}.',
  CURRENT_DATE - 7 + TIME '10:30', CURRENT_TIMESTAMP - INTERVAL '12 days')
) AS v(event_id, appointment_id, patient_id, doctor_id, event_type, type, message, appointment_date, created_at)
ON CONFLICT (event_id) DO NOTHING;

-- One successful delivery attempt for each of them.
INSERT INTO notification_attempts (notification_id, attempt_no, success, error, attempted_at)
SELECT n.id, 1, TRUE, NULL, n.created_at
FROM notifications n
WHERE n.event_id LIKE 'seed-evt-1__'
ON CONFLICT DO NOTHING;

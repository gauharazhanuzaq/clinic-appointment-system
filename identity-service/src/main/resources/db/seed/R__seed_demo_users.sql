-- Demo users (dev/docker only: db/seed is not on the Flyway path in the test profile).
-- Repeatable and idempotent: re-running it never duplicates or overwrites rows.
-- Every demo user has the password  Demo12345!  (BCrypt, cost 10).
-- IDs are fixed so that the other services' seed data can refer to them:
--   patients 1000-1004, doctors 2000-2004. The ADMIN is created by AdminBootstrap from ADMIN_EMAIL/ADMIN_PASSWORD.

INSERT INTO users (id, email, password_hash, first_name, last_name, phone, role, specialization, active, created_at, updated_at)
VALUES
 (1000, 'aruzhan.patient@clinic.demo', '$2a$10$PRVNZSd2XN8u87/5n65F7.yoOBXWFLrl/0ruRIArZYJKHIn7DW6N6', 'Aruzhan', 'Sadykova',  '+77011000000', 'PATIENT', NULL, TRUE,  CURRENT_TIMESTAMP - INTERVAL '30 days', CURRENT_TIMESTAMP - INTERVAL '30 days'),
 (1001, 'daniyar.patient@clinic.demo', '$2a$10$PRVNZSd2XN8u87/5n65F7.yoOBXWFLrl/0ruRIArZYJKHIn7DW6N6', 'Daniyar', 'Abenov',    '+77011000001', 'PATIENT', NULL, TRUE,  CURRENT_TIMESTAMP - INTERVAL '25 days', CURRENT_TIMESTAMP - INTERVAL '25 days'),
 (1002, 'madina.patient@clinic.demo',  '$2a$10$PRVNZSd2XN8u87/5n65F7.yoOBXWFLrl/0ruRIArZYJKHIn7DW6N6', 'Madina',  'Nurlanova', '+77011000002', 'PATIENT', NULL, TRUE,  CURRENT_TIMESTAMP - INTERVAL '20 days', CURRENT_TIMESTAMP - INTERVAL '20 days'),
 (1003, 'yerlan.patient@clinic.demo',  '$2a$10$PRVNZSd2XN8u87/5n65F7.yoOBXWFLrl/0ruRIArZYJKHIn7DW6N6', 'Yerlan',  'Omarov',    '+77011000003', 'PATIENT', NULL, TRUE,  CURRENT_TIMESTAMP - INTERVAL '15 days', CURRENT_TIMESTAMP - INTERVAL '15 days'),
 (1004, 'inactive.patient@clinic.demo','$2a$10$PRVNZSd2XN8u87/5n65F7.yoOBXWFLrl/0ruRIArZYJKHIn7DW6N6', 'Saule',   'Kassymova', '+77011000004', 'PATIENT', NULL, FALSE, CURRENT_TIMESTAMP - INTERVAL '60 days', CURRENT_TIMESTAMP - INTERVAL '10 days'),
 (2000, 'asel.doctor@clinic.demo',     '$2a$10$PRVNZSd2XN8u87/5n65F7.yoOBXWFLrl/0ruRIArZYJKHIn7DW6N6', 'Asel',    'Zhumabekova','+77012000000', 'DOCTOR', 'General Practitioner', TRUE, CURRENT_TIMESTAMP - INTERVAL '90 days', CURRENT_TIMESTAMP - INTERVAL '90 days'),
 (2001, 'nurlan.doctor@clinic.demo',   '$2a$10$PRVNZSd2XN8u87/5n65F7.yoOBXWFLrl/0ruRIArZYJKHIn7DW6N6', 'Nurlan',  'Tokayev',   '+77012000001', 'DOCTOR', 'Cardiologist',         TRUE, CURRENT_TIMESTAMP - INTERVAL '90 days', CURRENT_TIMESTAMP - INTERVAL '90 days'),
 (2002, 'dana.doctor@clinic.demo',     '$2a$10$PRVNZSd2XN8u87/5n65F7.yoOBXWFLrl/0ruRIArZYJKHIn7DW6N6', 'Dana',    'Seitkali',  '+77012000002', 'DOCTOR', 'Pediatrician',         TRUE, CURRENT_TIMESTAMP - INTERVAL '90 days', CURRENT_TIMESTAMP - INTERVAL '90 days'),
 (2003, 'timur.doctor@clinic.demo',    '$2a$10$PRVNZSd2XN8u87/5n65F7.yoOBXWFLrl/0ruRIArZYJKHIn7DW6N6', 'Timur',   'Akhmetov',  '+77012000003', 'DOCTOR', 'Neurologist',          TRUE, CURRENT_TIMESTAMP - INTERVAL '90 days', CURRENT_TIMESTAMP - INTERVAL '90 days'),
 (2004, 'gulnara.doctor@clinic.demo',  '$2a$10$PRVNZSd2XN8u87/5n65F7.yoOBXWFLrl/0ruRIArZYJKHIn7DW6N6', 'Gulnara', 'Iskakova',  '+77012000004', 'DOCTOR', 'Dermatologist',        TRUE, CURRENT_TIMESTAMP - INTERVAL '90 days', CURRENT_TIMESTAMP - INTERVAL '90 days')
ON CONFLICT DO NOTHING;

-- A little login history for the /users/{id}/logins endpoint.
INSERT INTO login_records (user_id, logged_in_at)
SELECT u.id, CURRENT_TIMESTAMP - (g.n * INTERVAL '1 day')
FROM users u CROSS JOIN generate_series(1, 3) AS g(n)
WHERE u.id IN (1000, 1001, 2000)
  AND NOT EXISTS (SELECT 1 FROM login_records r WHERE r.user_id = u.id);

-- Explicit ids bypass the sequence: move it past them so registrations (and the admin) do not collide.
SELECT setval('users_id_seq', GREATEST((SELECT MAX(id) FROM users), 2004));

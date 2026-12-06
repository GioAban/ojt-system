-- Batch 16, AFTER the first start. Read-only. Compare with the numbers of batch16-before.sql.

-- 1) No registration waits any more; the retired ones are REJECTED with retired_at (no new status value).
SELECT status, COUNT(*) AS n, SUM(retired_at IS NOT NULL) AS retired FROM student_registrations GROUP BY status;
--    expected: no EMAIL_PENDING / PENDING; retired = the waiting count of before-1

-- 2) Open links: 0
SELECT COUNT(*) AS open_links FROM enrollment_links WHERE is_open = 1;

-- 3) Records created from registrations (= new_records of before-2) and the notifications sent
SELECT COUNT(*) AS records_from_registrations FROM students
WHERE record_source = 'REGISTRATION' AND account_state = 'NOT_REGISTERED' AND created_at >= NOW() - INTERVAL 1 DAY;
SELECT coordinator_id, title, message FROM coordinator_notifications
WHERE type = 'REGISTRATION_RETIRED' AND created_at >= NOW() - INTERVAL 1 DAY;

-- 4) Email backfill ran once; confirmed = will_be_confirmed of before-4
SELECT name, applied_at, detail FROM app_migrations WHERE name = 'batch16-email-evidence';
SELECT SUM(email_verified_at IS NOT NULL) AS confirmed,
       SUM(TRIM(COALESCE(email, '')) <> '' AND email_verified_at IS NULL) AS unconfirmed_with_email
FROM students;

-- 5) Account states: only NOT_REGISTERED and REGISTERED until the first import (then also IMPORTED); nobody disabled yet
SELECT account_state, COUNT(*) AS n, SUM(disabled_at IS NOT NULL) AS disabled FROM students GROUP BY account_state;

-- 6) Baseline per semester again: same as before-6, plus the records of 3
SELECT semester_id, COUNT(*) AS students, SUM(COALESCE(is_archived, 0)) AS archived,
       SUM(account_state = 'REGISTERED') AS registered, SUM(account_state = 'NOT_REGISTERED') AS not_registered
FROM students GROUP BY semester_id ORDER BY semester_id;

-- 7) New columns and table exist
SELECT COUNT(*) AS new_student_columns FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'students'
  AND column_name IN ('default_password_expires_at', 'setup_completed_at', 'record_import_id',
                      'disabled_at', 'disabled_by', 'disabled_reason', 'email_verified_at',
                      'ojt_subject_code', 'other_contacts');
SELECT COUNT(*) AS events_table FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name = 'student_account_events';
--    expected: 9 and 1

-- 8) Course code untouched: compare with before-7 (same coordinators, values and counts, plus the records of 3)
SELECT c.id AS coordinator_id, u.email AS coordinator, TRIM(s.subject_code) AS course_code, COUNT(*) AS students
FROM students s
JOIN coordinators c ON c.id = s.coordinator_id
JOIN users u ON u.id = c.user_id
GROUP BY c.id, u.email, TRIM(s.subject_code)
ORDER BY c.id, course_code;

-- 9) Subject code: right after the deploy with = 0 and without = all (before-8). Run again after the first import
--    or bulk "Change course code / subject code / year": with = the students given a subject code.
SELECT COUNT(*) AS students_total,
       SUM(TRIM(COALESCE(ojt_subject_code, '')) <> '') AS with_subject_code,
       SUM(TRIM(COALESCE(ojt_subject_code, '')) = '') AS without_subject_code
FROM students;

-- 10) Extra contact numbers: 0 right after the deploy (students.contact stays the primary number)
SELECT SUM(TRIM(COALESCE(other_contacts, '')) <> '') AS with_extra_numbers FROM students;

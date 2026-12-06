-- Batch 16, BEFORE the push. Read-only; runs on the old version (no Batch 16 columns needed).
-- Write the numbers down: batch16-after.sql is compared with them.

-- 1) Registrations still waiting, per coordinator. Best: 0 (coordinators verify or reject them on the old version).
--    Whatever is left is handled once at the first start (RegistrationRetirement, see 2).
SELECT r.coordinator_id, u.email AS coordinator, r.status, COUNT(*) AS waiting
FROM student_registrations r
JOIN coordinators c ON c.id = r.coordinator_id
JOIN users u ON u.id = c.user_id
WHERE r.status IN ('EMAIL_PENDING', 'PENDING')
GROUP BY r.coordinator_id, u.email, r.status;

-- 2) Dry run of RegistrationRetirement: what the first start will do with the waiting ones, per coordinator.
--    new_records = Not registered records it creates (each coordinator gets one notification with this number);
--    kept_on_record = already linked to a record; skipped = that Student ID is already in the semester.
SELECT r.coordinator_id,
       SUM(CASE WHEN r.link_student_id IS NOT NULL AND EXISTS (SELECT 1 FROM students x WHERE x.id = r.link_student_id)
                THEN 1 ELSE 0 END) AS kept_on_record,
       SUM(CASE WHEN NOT (r.link_student_id IS NOT NULL AND EXISTS (SELECT 1 FROM students x WHERE x.id = r.link_student_id))
                 AND (r.semester_id IS NULL OR TRIM(COALESCE(r.student_number, '')) = ''
                      OR EXISTS (SELECT 1 FROM students x WHERE LOWER(x.student_number) = LOWER(TRIM(r.student_number))
                                 AND x.semester_id = r.semester_id))
                THEN 1 ELSE 0 END) AS skipped,
       SUM(CASE WHEN NOT (r.link_student_id IS NOT NULL AND EXISTS (SELECT 1 FROM students x WHERE x.id = r.link_student_id))
                 AND NOT (r.semester_id IS NULL OR TRIM(COALESCE(r.student_number, '')) = ''
                      OR EXISTS (SELECT 1 FROM students x WHERE LOWER(x.student_number) = LOWER(TRIM(r.student_number))
                                 AND x.semester_id = r.semester_id))
                THEN 1 ELSE 0 END) AS new_records
FROM student_registrations r
WHERE r.status IN ('EMAIL_PENDING', 'PENDING')
GROUP BY r.coordinator_id;

-- 3) Open registration links (they stop working at the deploy).
SELECT coordinator_id, COUNT(*) AS open_links FROM enrollment_links WHERE is_open = 1 GROUP BY coordinator_id;

-- 4) Email confirmation backfill (evidence only), BEFORE count.
--    will_be_confirmed = students the first start marks as confirmed (same rule as EmailEvidence.SQL).
--    stay_unconfirmed = the rest with an email (typed by a coordinator, or verified by the coordinator by hand):
--    they can't use Forgot password until they confirm their email (or their coordinator resets the password).
SELECT
  SUM(TRIM(COALESCE(s.email, '')) <> '') AS with_email,
  SUM(TRIM(COALESCE(s.email, '')) <> '' AND (
        s.google_sub IS NOT NULL
     OR EXISTS (SELECT 1 FROM student_registrations r WHERE r.student_id = s.id AND r.status = 'VERIFIED'
                AND LOWER(TRIM(r.email)) = LOWER(TRIM(s.email))
                AND ((r.email_verified_at IS NOT NULL AND r.manually_verified_at IS NULL) OR r.auth_provider = 'GOOGLE'))
     OR EXISTS (SELECT 1 FROM email_tokens t WHERE t.subject_type = 'STUDENT' AND t.subject_id = s.id
                AND t.purpose = 'CHANGE_EMAIL' AND t.used_at IS NOT NULL
                AND LOWER(TRIM(t.email)) = LOWER(TRIM(s.email))))) AS will_be_confirmed
FROM students s;

-- 5) Accounts that will see the setup page on their next sign-in (old temporary passwords; no expiry for these).
SELECT COUNT(*) AS setup_on_next_sign_in FROM students WHERE must_change_password = 1 AND COALESCE(is_archived, 0) = 0;

-- 6) Baseline per semester (compare after the deploy: only + the new_records of 2).
SELECT semester_id, COUNT(*) AS students, SUM(COALESCE(is_archived, 0)) AS archived,
       SUM(account_state = 'REGISTERED') AS registered, SUM(account_state = 'NOT_REGISTERED') AS not_registered
FROM students GROUP BY semester_id ORDER BY semester_id;

-- 7) Course code: the old students.subject_code values, per coordinator (written down only; nothing rewrites them).
--    From Batch 16 this column is shown as "Course code". New or edited values are upper-case; old ones stay as they are.
SELECT c.id AS coordinator_id, u.email AS coordinator, TRIM(s.subject_code) AS course_code, COUNT(*) AS students
FROM students s
JOIN coordinators c ON c.id = s.coordinator_id
JOIN users u ON u.id = c.user_id
GROUP BY c.id, u.email, TRIM(s.subject_code)
ORDER BY c.id, course_code;

-- 8) Subject code: the column students.ojt_subject_code does not exist yet, so every student is "without".
--    Expected after the deploy (after-9): with = 0, without = all students, until a coordinator imports a list
--    or uses "Change course code / subject code / year".
SELECT COUNT(*) AS students_total, 0 AS with_subject_code, COUNT(*) AS without_subject_code FROM students;

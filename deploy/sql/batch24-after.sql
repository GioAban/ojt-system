-- Batch 24, AFTER the push, once the app has started. Read-only. Compare with the numbers from batch24-before.sql.

-- 1) The new table exists, with its 13 columns (13 rows expected), and it is empty (0) until a director resets a semester.
SELECT column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'semester_resets'
ORDER BY ordinal_position;
SELECT COUNT(*) AS resets FROM semester_resets;

-- 2) The archived semesters and their counts are unchanged (same rows as batch24-before.sql 1).
SELECT s.id AS semester_id, s.semester AS semester_name, s.is_default,
       (SELECT COUNT(*) FROM students st WHERE st.semester_id = s.id) AS students,
       (SELECT COUNT(*) FROM students st WHERE st.semester_id = s.id AND COALESCE(st.is_archived, 0) = 0) AS students_not_archived,
       (SELECT COUNT(*) FROM companies c WHERE c.semester_id = s.id) AS companies,
       (SELECT COUNT(*) FROM departments d JOIN companies c ON c.id = d.company_id WHERE c.semester_id = s.id) AS departments,
       (SELECT COUNT(*) FROM document_requirements r WHERE r.semester_id = s.id) AS requirements
FROM semesters s
WHERE s.is_archived = 1
ORDER BY s.id;

-- 3) Coordinator types unchanged (same as batch24-before.sql 3).
SELECT c.type, COUNT(*) AS coordinators FROM coordinators c GROUP BY c.type ORDER BY c.type;

-- 4) The Dashboard numbers (same as batch24-before.sql 5, apart from work done since).
SELECT (SELECT COUNT(*) FROM coordinators c JOIN users u ON u.id = c.user_id WHERE COALESCE(u.is_archived, 0) = 0) AS coordinators,
       (SELECT COUNT(*) FROM students) AS students,
       (SELECT COUNT(*) FROM companies) AS companies,
       (SELECT COUNT(*) FROM departments) AS departments;

-- 5) Later, any time: every reset so far, newest first. FILES_PENDING = some stored files are left to delete
--    (Semesters page -> Try again). INTERRUPTED = the server restarted during a reset; nothing was deleted by it.
--    A RUNNING row older than 5 minutes no longer blocks the semester, and it is marked INTERRUPTED at the next start.
SELECT id, semester_id, semester_name, director_name, status, started_at, finished_at, files_total, files_failed
FROM semester_resets ORDER BY id DESC;

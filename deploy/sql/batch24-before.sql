-- Batch 24, BEFORE the push. Read-only; runs on the Batch 23 version. Write the numbers down:
-- batch24-after.sql is compared with them. Uses only tables and columns that exist before Batch 24.

-- 1) EVERY archived semester, with how much it holds. After the push these become READ-ONLY for coordinators
--    and students (they can still view and export). Show this list to the director before the push: a semester that
--    must stay editable has to be unarchived (Semesters page -> Unarchive) BEFORE or right after the push.
SELECT s.id AS semester_id, s.semester AS semester_name, s.is_default,
       (SELECT COUNT(*) FROM students st WHERE st.semester_id = s.id) AS students,
       (SELECT COUNT(*) FROM students st WHERE st.semester_id = s.id AND COALESCE(st.is_archived, 0) = 0) AS students_not_archived,
       (SELECT COUNT(*) FROM companies c WHERE c.semester_id = s.id) AS companies,
       (SELECT COUNT(*) FROM departments d JOIN companies c ON c.id = d.company_id WHERE c.semester_id = s.id) AS departments,
       (SELECT COUNT(*) FROM document_requirements r WHERE r.semester_id = s.id) AS requirements
FROM semesters s
WHERE s.is_archived = 1
ORDER BY s.id;

-- 2) An archived semester that is also the default (expected 0 rows: the Semesters page never allowed it).
SELECT id, semester FROM semesters WHERE is_archived = 1 AND is_default = 1;

-- 3) Coordinator "type" today. After the push there is one kind of coordinator; ADMIN becomes
--    "Can rename, merge and delete skills" = on, STAFF = off. Nothing in the database changes.
SELECT c.type, COUNT(*) AS coordinators FROM coordinators c GROUP BY c.type ORDER BY c.type;

-- 4) Semester names that are not "<1st Semester|2nd Semester|Midyear> YYYY-YYYY". They keep their name; the edit form
--    opens them as "Other". Nothing changes in the database. (Informational.)
SELECT id, semester FROM semesters
WHERE semester NOT REGEXP '^(1st Semester|2nd Semester|Midyear) [0-9]{4}-[0-9]{4}$'
ORDER BY id;

-- 5) The director's new Dashboard numbers (compare with the Dashboard after the push and with batch24-after.sql 4).
--    Coordinators = active accounts; students, companies and departments = all records, archived included.
SELECT (SELECT COUNT(*) FROM coordinators c JOIN users u ON u.id = c.user_id WHERE COALESCE(u.is_archived, 0) = 0) AS coordinators,
       (SELECT COUNT(*) FROM students) AS students,
       (SELECT COUNT(*) FROM companies) AS companies,
       (SELECT COUNT(*) FROM departments) AS departments;

-- 6) The new table does not exist yet (expected 0).
SELECT COUNT(*) AS semester_resets_exists FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name = 'semester_resets';

-- Batch 30, AFTER the push, once the app has started. Read-only.
-- Counts only: no names are shown.

-- 1) Hibernate added the switch to coordinators: TINYINT(1), NOT NULL, default 0 (= students may unsubmit).
SELECT column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'coordinators' AND column_name = 'student_unsubmit_locked';

-- 2) Every coordinator starts with the switch off (0). Expect: locked = 0.
SELECT COUNT(*) AS coordinators, SUM(student_unsubmit_locked = 1) AS locked FROM coordinators;

-- 3) Hibernate created the history table, with its index (student_id, scope, ref_id).
SELECT table_name, table_rows FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name = 'submission_events';
SELECT index_name, GROUP_CONCAT(column_name ORDER BY seq_in_index) AS columns
FROM information_schema.statistics
WHERE table_schema = DATABASE() AND table_name = 'submission_events' GROUP BY index_name;

-- 4) Nothing else changed: the same numbers as before-2 (statuses, hours and ratings are not rewritten).
SELECT 'DTR months with hours, not Checked' AS what, COUNT(*) AS item_rows, COALESCE(SUM(hours), 0) AS hours
FROM signed_dtrs WHERE hours IS NOT NULL AND LOWER(status) <> 'checked'
UNION ALL
SELECT 'DTR months with hours, Checked', COUNT(*), COALESCE(SUM(hours), 0)
FROM signed_dtrs WHERE hours IS NOT NULL AND LOWER(status) = 'checked'
UNION ALL
SELECT 'Weekly reports rated, not Checked', COUNT(*), NULL
FROM signed_weekly_reports WHERE supervisor_evaluation IS NOT NULL AND LOWER(status) <> 'checked'
UNION ALL
SELECT 'Weekly reports rated, Checked', COUNT(*), NULL
FROM signed_weekly_reports WHERE supervisor_evaluation IS NOT NULL AND LOWER(status) = 'checked';

-- 5) Any time later: how students use it (per action), how many take-backs were of Checked work, and coordinators
--    who turned the switch on.
SELECT action, COUNT(*) AS events, SUM(was_checked) AS of_checked_work FROM submission_events GROUP BY action;
SELECT COUNT(*) AS coordinators_who_turned_unsubmit_off FROM coordinators WHERE student_unsubmit_locked = 1;

-- Batch 30, BEFORE the push (on the live database, with the old version still running). Read-only.
-- Counts only: no names are shown.

-- 1) The new table and column don't exist yet (0 rows each). If rows show up, an earlier test of Batch 30 ran here:
--    stop and ask.
SELECT table_name FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name = 'submission_events';
SELECT column_name FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'coordinators' AND column_name = 'student_unsubmit_locked';

-- 2) What the Progress fix (Q4) will change. Today a DTR with hours, or a weekly report with a rating, counts as
--    done in the student's Progress and shows as Checked on the period page, whatever its status. After Batch 30
--    only Checked ones count. The "not Checked" rows below are the ones that stop counting: write these numbers down
--    for "Tell coordinators" (P1).
SELECT 'DTR months with hours, not Checked (stop counting)' AS what, COUNT(*) AS item_rows,
       COUNT(DISTINCT student_id) AS students, COALESCE(SUM(hours), 0) AS hours
FROM signed_dtrs WHERE hours IS NOT NULL AND LOWER(status) <> 'checked'
UNION ALL
SELECT 'DTR months with hours, Checked (no change)', COUNT(*), COUNT(DISTINCT student_id), COALESCE(SUM(hours), 0)
FROM signed_dtrs WHERE hours IS NOT NULL AND LOWER(status) = 'checked'
UNION ALL
SELECT 'Weekly reports rated, not Checked (stop counting)', COUNT(*), COUNT(DISTINCT student_id), NULL
FROM signed_weekly_reports WHERE supervisor_evaluation IS NOT NULL AND LOWER(status) <> 'checked'
UNION ALL
SELECT 'Weekly reports rated, Checked (no change)', COUNT(*), COUNT(DISTINCT student_id), NULL
FROM signed_weekly_reports WHERE supervisor_evaluation IS NOT NULL AND LOWER(status) = 'checked';

-- 3) Per coordinator: how many students' Progress changes (only coordinators with a change are listed).
SELECT s.coordinator_id, COUNT(DISTINCT x.student_id) AS students_whose_progress_changes
FROM (SELECT student_id FROM signed_dtrs WHERE hours IS NOT NULL AND LOWER(status) <> 'checked'
      UNION SELECT student_id FROM signed_weekly_reports
            WHERE supervisor_evaluation IS NOT NULL AND LOWER(status) <> 'checked') x
JOIN students s ON s.id = x.student_id
GROUP BY s.coordinator_id ORDER BY s.coordinator_id;

-- 4) The stored rendered hours already follow "Checked DTRs only" (they don't change). Expect 0; if not 0, write it
--    down: the first coordinator change to one of those students' DTRs recomputes it (Batch 30 uses one function).
SELECT COUNT(*) AS students_whose_stored_total_differs
FROM students s
WHERE COALESCE(s.rendered_hours, 0) <> COALESCE((SELECT SUM(d.hours) FROM signed_dtrs d
                                                  WHERE d.student_id = s.id AND LOWER(d.status) = 'checked'), 0);

-- Batch 31, BEFORE the push (on the live database, with the old version still running). Read-only.
-- Counts only: no file names or titles are shown.

-- 1) The two new tables don't exist yet (0 rows). If rows show up, an earlier test of Batch 31 ran here: stop and ask.
SELECT table_name
FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name IN ('period_materials', 'pending_file_deletions');

-- 2) Weekly report periods and DTR months today, and how many have the old single "template" file.
--    Write these down: after-3 must show the same numbers (the template column is not changed).
SELECT 'weekly report periods' AS what, COUNT(*) AS total_rows,
       SUM(template IS NOT NULL AND TRIM(template) <> '') AS with_template
FROM monthly_weekly_reports
UNION ALL
SELECT 'DTR months', COUNT(*), SUM(template IS NOT NULL AND TRIM(template) <> '')
FROM monthly_dtrs;

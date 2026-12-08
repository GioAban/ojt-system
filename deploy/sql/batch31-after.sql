-- Batch 31, AFTER the push, once the app has started. Read-only.
-- Counts only: no file names or titles are shown.

-- 1) Hibernate created the two new tables (2 rows).
SELECT table_name, table_rows
FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name IN ('period_materials', 'pending_file_deletions')
ORDER BY table_name;

-- 2) period_materials points at a weekly report period OR a DTR month (2 foreign keys, both columns NULL-able).
SELECT column_name, referenced_table_name
FROM information_schema.key_column_usage
WHERE table_schema = DATABASE() AND table_name = 'period_materials' AND referenced_table_name IS NOT NULL
ORDER BY column_name;
SELECT column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'period_materials'
  AND column_name IN ('monthly_weekly_report_id', 'monthly_dtr_id', 'title', 'category')
ORDER BY column_name;

-- 3) Nothing else changed: the same numbers as before-2.
SELECT 'weekly report periods' AS what, COUNT(*) AS total_rows,
       SUM(template IS NOT NULL AND TRIM(template) <> '') AS with_template
FROM monthly_weekly_reports
UNION ALL
SELECT 'DTR months', COUNT(*), SUM(template IS NOT NULL AND TRIM(template) <> '')
FROM monthly_dtrs;

-- 4) Any time later: files per kind, rows that point at both or neither period (must be 0),
--    and files still waiting to be deleted (normally 0; the hourly retry clears them).
SELECT category, COUNT(*) AS files, ROUND(SUM(size_bytes) / 1048576, 1) AS total_mb
FROM period_materials GROUP BY category ORDER BY category;
SELECT COUNT(*) AS bad_links
FROM period_materials
WHERE (monthly_weekly_report_id IS NULL) = (monthly_dtr_id IS NULL);
SELECT COUNT(*) AS waiting, MAX(attempts) AS most_attempts, MIN(created_at) AS oldest
FROM pending_file_deletions;

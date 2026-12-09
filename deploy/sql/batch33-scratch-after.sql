-- Batch 33 (scratch cleanup), AFTER the run script and phase 3, with the backend started again. Read-only.
-- Counts only: no emails, no names.

SET SESSION group_concat_max_len = 1000000;

-- 1) The kept accounts and tables. directors = before-1 (expected 1); app_migrations = before-1 + 1;
--    privacy_notice_settings, company_natures and staff_events_director_kept = before-1.
SELECT (SELECT COUNT(*) FROM directors) AS directors,
       (SELECT COUNT(*) FROM app_migrations) AS app_migrations,
       (SELECT COUNT(*) FROM privacy_notice_settings) AS privacy_notice_settings,
       (SELECT COUNT(*) FROM company_natures) AS company_natures,
       (SELECT COUNT(*) FROM staff_account_events WHERE account_type = 'DIRECTOR') AS staff_events_director_kept,
       (SELECT COUNT(*) FROM staff_account_events WHERE account_type <> 'DIRECTOR') AS staff_events_user;
SELECT name, applied_at, detail FROM app_migrations WHERE name = 'batch33-scratch';

-- 2) Every table: row_count must be 0 where verdict = empty. A table the started backend fills by itself would show
--    here (expected: none; with no semesters or coordinators nothing is created).
SET @b33_sql = (
  SELECT GROUP_CONCAT(CONCAT(
           'SELECT ''', t.table_name, ''' AS table_name, ',
           CASE WHEN t.table_name IN ('directors', 'app_migrations', 'privacy_notice_settings', 'company_natures')
                  THEN '''keep'''
                WHEN t.table_name = 'staff_account_events' THEN '''keep DIRECTOR rows'''
                ELSE '''empty''' END,
           ' AS verdict, COUNT(*) AS row_count FROM `', t.table_name, '`')
         ORDER BY t.table_name SEPARATOR ' UNION ALL ')
  FROM information_schema.tables t
  WHERE t.table_schema = DATABASE() AND t.table_type = 'BASE TABLE');
SET @b33_sql = CONCAT('SELECT * FROM (', @b33_sql, ') x ORDER BY (verdict = ''empty'' AND row_count > 0) DESC, table_name');
PREPARE b33_counts FROM @b33_sql;
EXECUTE b33_counts;
DEALLOCATE PREPARE b33_counts;

-- 3) Summary: tables that should be empty but aren't (expected 0), and the schema is whole (65 tables, 70 keys).
SET @b33_sql = (
  SELECT CONCAT('SELECT (', GROUP_CONCAT(CONCAT('(SELECT COUNT(*) > 0 FROM `', t.table_name, '`)') SEPARATOR ' + '),
                ') AS not_empty_tables')
  FROM information_schema.tables t
  WHERE t.table_schema = DATABASE() AND t.table_type = 'BASE TABLE'
    AND t.table_name NOT IN ('directors', 'app_migrations', 'privacy_notice_settings', 'company_natures',
                             'staff_account_events'));
PREPARE b33_counts FROM @b33_sql;
EXECUTE b33_counts;
DEALLOCATE PREPARE b33_counts;
SELECT (SELECT COUNT(*) FROM information_schema.tables
        WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE') AS tables,
       (SELECT COUNT(*) FROM information_schema.key_column_usage
        WHERE table_schema = DATABASE() AND referenced_table_name IS NOT NULL) AS foreign_keys,
       (SELECT COUNT(*) FROM information_schema.routines
        WHERE routine_schema = DATABASE() AND routine_name = 'b33_scratch') AS b33_procedure_left;

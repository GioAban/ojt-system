-- Batch 33 (scratch cleanup), RUN. Deletes everything except the director, app_migrations, privacy_notice_settings,
-- company_natures and the director's rows of staff_account_events. NO UNDO except the backups of Part T, phase 0.
--
-- It does nothing unless two values are set first, in the same mysql session (deploy-day-checklist.md, Part T, T4):
--   SET @b33_directors = <directors from before-1>, @b33_confirm = 'SCRATCH';
-- Without them (or with other values) it refuses and changes nothing.
--
-- How it works:
--   * prints every table's row count (BEFORE), creates the procedure b33_scratch, calls it, drops it, and prints the
--     counts again (AFTER);
--   * b33_scratch checks the guards first, then deletes child -> parent in ONE transaction (no FOREIGN_KEY_CHECKS=0);
--   * on any error, a guard or a database error, its handler rolls back and returns result = REFUSED with the
--     reason. It never ends with a client error, so the DROP PROCEDURE below always runs;
--   * counts only, no emails or names. No string comparison between two tables (only literals and ids), so the
--     mixed collations of live (Batch 34 rule) don't matter here.

SET SESSION group_concat_max_len = 1000000;
SET @b33_count_sql = (
  SELECT GROUP_CONCAT(CONCAT('SELECT ''', t.table_name, ''' AS table_name, COUNT(*) AS row_count FROM `', t.table_name, '`')
         ORDER BY t.table_name SEPARATOR ' UNION ALL ')
  FROM information_schema.tables t
  WHERE t.table_schema = DATABASE() AND t.table_type = 'BASE TABLE');

SELECT 'BEFORE' AS step, @b33_directors AS directors_given, @b33_confirm AS confirm_given;
PREPARE b33_counts FROM @b33_count_sql;
EXECUTE b33_counts;
DEALLOCATE PREPARE b33_counts;

DROP PROCEDURE IF EXISTS b33_scratch;

DELIMITER $$
CREATE PROCEDURE b33_scratch(IN p_directors INT, IN p_confirm VARCHAR(20))
BEGIN
  DECLARE v_errno INT DEFAULT 0;
  DECLARE v_msg TEXT;
  DECLARE n BIGINT DEFAULT 0;
  DECLARE v_deleted BIGINT DEFAULT 0;
  DECLARE v_migrations BIGINT DEFAULT 0;
  DECLARE v_privacy BIGINT DEFAULT 0;
  DECLARE v_natures BIGINT DEFAULT 0;
  DECLARE v_director_events BIGINT DEFAULT 0;

  DECLARE EXIT HANDLER FOR SQLEXCEPTION
  BEGIN
    GET DIAGNOSTICS CONDITION 1 v_errno = MYSQL_ERRNO, v_msg = MESSAGE_TEXT;
    ROLLBACK;
    SELECT 'REFUSED' AS result, v_errno AS error_code, v_msg AS reason, 'Nothing was changed (rolled back).' AS note;
  END;

  -- G1: the confirm word, exactly (binary: case matters)
  IF p_confirm IS NULL OR CAST(p_confirm AS BINARY) <> CAST('SCRATCH' AS BINARY) THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'G1: set @b33_confirm = ''SCRATCH'' (exactly) first.';
  END IF;

  -- G2: the right database: the director count given = the real one (before-1), at least 1
  SELECT COUNT(*) INTO n FROM directors;
  IF p_directors IS NULL OR p_directors < 1 OR n <> p_directors THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'G2: @b33_directors must equal the number of directors (before-1).';
  END IF;

  -- G3: never twice (after the rebuild, running it again would wipe the new data)
  SELECT COUNT(*) INTO n FROM app_migrations WHERE name = 'batch33-scratch';
  IF n > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'G3: already done once (app_migrations has batch33-scratch).';
  END IF;

  -- G4: only the tables this script knows
  SELECT COUNT(*) INTO n FROM information_schema.tables t
  WHERE t.table_schema = DATABASE() AND t.table_type = 'BASE TABLE'
    AND t.table_name NOT IN (
      'announcement_files', 'announcements', 'app_migrations', 'cms_daily_time_records', 'cms_weekly_reports',
      'colleges', 'companies', 'company_applications', 'company_natures', 'company_request_links', 'company_requests',
      'company_skill', 'coordinator_notifications', 'coordinator_report_audits', 'coordinator_report_drafts',
      'coordinator_report_signatories', 'coordinator_saved_reports', 'coordinators', 'department_moa_files',
      'departments', 'directors', 'document_requirement_attachments', 'document_requirement_files',
      'document_requirements', 'dtr_drafts', 'email_tokens', 'enrollment_links', 'enrollment_requests',
      'evaluation_criteria', 'evaluations', 'google_registration_tickets', 'issues_and_concerns', 'monthly_dtrs',
      'monthly_weekly_reports', 'pending_file_deletions', 'period_materials', 'placement_date_changes',
      'privacy_notice_settings', 'private_document_messages', 'programs', 'required_hours_changes',
      'requirement_audience_changes', 'requirement_materials', 'requirement_submission_items', 'semester_resets',
      'semesters', 'signed_dtrs', 'signed_evaluation_criteria_scores', 'signed_evaluations', 'signed_weekly_reports',
      'skills', 'staff_account_events', 'student_account_events', 'student_department_history',
      'student_hte_requests', 'student_notification_state', 'student_notifications', 'student_registrations',
      'student_skill', 'students', 'submission_comments', 'submission_events', 'submission_files', 'users',
      'weekly_report_drafts', 'b16_rollback_lock');
  IF n > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'G4: unknown table(s) in this database (before-3). Ask first.';
  END IF;

  -- G5: every semester Reset finished, files included (a FILES_PENDING list would be forgotten)
  SELECT COUNT(*) INTO n FROM semester_resets WHERE status IN ('RUNNING', 'FILES_PENDING');
  IF n > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'G5: a semester reset is RUNNING or FILES_PENDING. Press Try again first.';
  END IF;

  -- G6: no file is still referenced by a row (the Resets delete them with their files: S3 and the volume)
  SELECT (SELECT COUNT(*) FROM submission_files WHERE TRIM(COALESCE(path, '')) <> '')
       + (SELECT COUNT(*) FROM requirement_submission_items WHERE TRIM(COALESCE(path, '')) <> '')
       + (SELECT COUNT(*) FROM document_requirement_attachments WHERE TRIM(COALESCE(file_path, '')) <> '')
       + (SELECT COUNT(*) FROM signed_dtrs WHERE TRIM(COALESCE(file_path, '')) <> '')
       + (SELECT COUNT(*) FROM signed_weekly_reports WHERE TRIM(COALESCE(file_path, '')) <> '')
       + (SELECT COUNT(*) FROM signed_evaluations WHERE TRIM(COALESCE(signed_file, '')) <> '')
       + (SELECT COUNT(*) FROM announcement_files WHERE TRIM(COALESCE(file_path, '')) <> '')
       + (SELECT COUNT(*) FROM requirement_materials WHERE TRIM(COALESCE(stored_name, '')) <> '')
       + (SELECT COUNT(*) FROM period_materials WHERE TRIM(COALESCE(stored_name, '')) <> '')
       + (SELECT COUNT(*) FROM pending_file_deletions WHERE TRIM(COALESCE(stored_path, '')) <> '')
       + (SELECT COUNT(*) FROM document_requirement_files WHERE TRIM(COALESCE(file_path, '')) <> '')
       + (SELECT COUNT(*) FROM department_moa_files WHERE TRIM(COALESCE(stored_path, '')) <> '')
       + (SELECT COUNT(*) FROM students WHERE TRIM(COALESCE(image, '')) <> '')
       + (SELECT COUNT(*) FROM companies WHERE TRIM(COALESCE(logo, '')) <> '')
       + (SELECT COUNT(*) FROM departments WHERE TRIM(COALESCE(signed_moa, '')) <> '')
       + (SELECT COUNT(*) FROM departments WHERE TRIM(COALESCE(supervisor_photo, '')) <> '')
       + (SELECT COUNT(*) FROM colleges WHERE TRIM(COALESCE(logo, '')) <> '')
    INTO n;
  IF n > 0 THEN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'G6: files are still referenced (before-5). Reset every semester and remove college logos first.';
  END IF;

  SELECT COUNT(*) INTO v_migrations FROM app_migrations;
  SELECT COUNT(*) INTO v_privacy FROM privacy_notice_settings;
  SELECT COUNT(*) INTO v_natures FROM company_natures;
  SELECT COUNT(*) INTO v_director_events FROM staff_account_events WHERE account_type = 'DIRECTOR';

  START TRANSACTION;

  -- requirements, evaluations, submissions
  DELETE FROM requirement_submission_items;        SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM signed_evaluation_criteria_scores;   SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM signed_evaluations;                  SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM evaluation_criteria;                 SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM document_requirement_attachments;    SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM document_requirement_files;          SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM requirement_materials;               SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM requirement_audience_changes;        SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM evaluations;                         SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM document_requirements;               SET v_deleted = v_deleted + ROW_COUNT();
  -- DTR and weekly
  DELETE FROM period_materials;                    SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM cms_daily_time_records;              SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM signed_dtrs;                         SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM dtr_drafts;                          SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM cms_weekly_reports;                  SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM signed_weekly_reports;               SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM weekly_report_drafts;                SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM monthly_dtrs;                        SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM monthly_weekly_reports;              SET v_deleted = v_deleted + ROW_COUNT();
  -- announcements, registration
  DELETE FROM announcement_files;                  SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM announcements;                       SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM google_registration_tickets;         SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM student_registrations;               SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM enrollment_requests;                 SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM enrollment_links;                    SET v_deleted = v_deleted + ROW_COUNT();
  -- companies, skills, placements
  DELETE FROM company_requests;                    SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM company_applications;                SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM student_hte_requests;                SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM company_skill;                       SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM student_skill;                       SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM skills;                              SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM department_moa_files;                SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM student_department_history;          SET v_deleted = v_deleted + ROW_COUNT();
  -- everything else about students
  DELETE FROM submission_events;                   SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM submission_files;                    SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM submission_comments;                 SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM private_document_messages;           SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM student_account_events;              SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM student_notifications;               SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM student_notification_state;          SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM coordinator_notifications;           SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM required_hours_changes;              SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM placement_date_changes;              SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM issues_and_concerns;                 SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM students;                            SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM departments;                         SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM companies;                           SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM company_request_links;               SET v_deleted = v_deleted + ROW_COUNT();
  -- coordinator-level rows, tokens, audit, resets
  DELETE FROM coordinator_saved_reports;           SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM coordinator_report_drafts;           SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM coordinator_report_audits;           SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM coordinator_report_signatories;      SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM email_tokens;                        SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM staff_account_events WHERE account_type <> 'DIRECTOR'; SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM pending_file_deletions;              SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM semester_resets;                     SET v_deleted = v_deleted + ROW_COUNT();
  -- accounts and structure (directors stay: colleges point at them, nothing points from them)
  DELETE FROM coordinators;                        SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM users;                               SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM programs;                            SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM colleges;                            SET v_deleted = v_deleted + ROW_COUNT();
  DELETE FROM semesters;                           SET v_deleted = v_deleted + ROW_COUNT();
  -- Batch 16 rollback lock, only if the table exists (it refers to students that are gone)
  IF EXISTS (SELECT 1 FROM information_schema.tables
             WHERE table_schema = DATABASE() AND table_name = 'b16_rollback_lock') THEN
    DELETE FROM b16_rollback_lock;                 SET v_deleted = v_deleted + ROW_COUNT();
  END IF;

  -- The kept rows are exactly as they were (else: roll back)
  SELECT COUNT(*) INTO n FROM directors;
  IF n <> p_directors THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'K1: directors changed.'; END IF;
  SELECT COUNT(*) INTO n FROM app_migrations;
  IF n <> v_migrations THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'K2: app_migrations changed.'; END IF;
  SELECT COUNT(*) INTO n FROM privacy_notice_settings;
  IF n <> v_privacy THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'K3: privacy_notice_settings changed.'; END IF;
  SELECT COUNT(*) INTO n FROM company_natures;
  IF n <> v_natures THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'K4: company_natures changed.'; END IF;
  SELECT COUNT(*) INTO n FROM staff_account_events WHERE account_type = 'DIRECTOR';
  IF n <> v_director_events THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'K5: director events changed.'; END IF;

  -- The record (and G3 for any later run)
  INSERT INTO app_migrations (name, applied_at, detail)
  VALUES ('batch33-scratch', NOW(6), CONCAT(v_deleted, ' rows deleted; kept the director(s), app_migrations, ',
          'privacy_notice_settings, company_natures'));

  COMMIT;
  SELECT 'DONE' AS result, v_deleted AS rows_deleted, p_directors AS directors_kept,
         'Phase 3 next: the uploads volume and S3 leftovers.' AS note;
END$$
DELIMITER ;

CALL b33_scratch(@b33_directors, @b33_confirm);
DROP PROCEDURE IF EXISTS b33_scratch;

SELECT 'AFTER' AS step;
PREPARE b33_counts FROM @b33_count_sql;
EXECUTE b33_counts;
DEALLOCATE PREPARE b33_counts;
SELECT COUNT(*) AS b33_procedure_left FROM information_schema.routines
WHERE routine_schema = DATABASE() AND routine_name = 'b33_scratch';

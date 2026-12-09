-- Batch 33 (scratch cleanup), BEFORE: the dry run. Read-only. Run it twice:
--   (a) before phase 1 (to see what the Resets will delete), and
--   (b) after phase 1, right before the run script (send this output for review: the STOP line in Part T).
-- Counts and ids only: no emails, no names. The only text shown is table, column and status names.
-- Live is mixed: tables created since the RDS dump are utf8mb4_unicode_ci, older ones utf8mb4_0900_ai_ci. Every
-- comparison of string values from two different sources below has an explicit COLLATE on both sides (Batch 34 rule).

SET SESSION group_concat_max_len = 1000000;

-- 1) The accounts that stay, and the kept tables.
--    directors = the number to pass to the run script (expected 1). app_migrations must never go down.
SELECT (SELECT COUNT(*) FROM directors) AS directors,
       (SELECT COUNT(*) FROM app_migrations) AS app_migrations,
       (SELECT COUNT(*) FROM privacy_notice_settings) AS privacy_notice_settings,
       (SELECT COUNT(*) FROM company_natures) AS company_natures,
       (SELECT COUNT(*) FROM staff_account_events WHERE account_type = 'DIRECTOR') AS staff_events_director_kept,
       (SELECT COUNT(*) FROM staff_account_events WHERE account_type <> 'DIRECTOR') AS staff_events_user_deleted,
       (SELECT COUNT(*) FROM app_migrations WHERE name = 'batch33-scratch') AS scratch_already_done;
SELECT role_as AS users_role, COUNT(*) AS users FROM users GROUP BY role_as;

-- 2) Every table, exact row count, and what the run script does with it.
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
PREPARE b33_counts FROM @b33_sql;
EXECUTE b33_counts;
DEALLOCATE PREPARE b33_counts;

-- 3) Tables the run script doesn't know (expected: no rows; if any, STOP and ask).
SELECT t.table_name AS unknown_table
FROM information_schema.tables t
WHERE t.table_schema = DATABASE() AND t.table_type = 'BASE TABLE'
  AND t.table_name NOT IN (
    'announcement_files', 'announcements', 'app_migrations', 'cms_daily_time_records', 'cms_weekly_reports', 'colleges',
    'companies', 'company_applications', 'company_natures', 'company_request_links', 'company_requests', 'company_skill',
    'coordinator_notifications', 'coordinator_report_audits', 'coordinator_report_drafts',
    'coordinator_report_signatories', 'coordinator_saved_reports', 'coordinators', 'department_moa_files', 'departments',
    'directors', 'document_requirement_attachments', 'document_requirement_files', 'document_requirements', 'dtr_drafts',
    'email_tokens', 'enrollment_links', 'enrollment_requests', 'evaluation_criteria', 'evaluations',
    'google_registration_tickets', 'issues_and_concerns', 'monthly_dtrs', 'monthly_weekly_reports',
    'pending_file_deletions', 'period_materials', 'placement_date_changes', 'privacy_notice_settings',
    'private_document_messages', 'programs', 'required_hours_changes', 'requirement_audience_changes',
    'requirement_materials', 'requirement_submission_items', 'semester_resets', 'semesters', 'signed_dtrs',
    'signed_evaluation_criteria_scores', 'signed_evaluations', 'signed_weekly_reports', 'skills', 'staff_account_events',
    'student_account_events', 'student_department_history', 'student_hte_requests', 'student_notification_state',
    'student_notifications', 'student_registrations', 'student_skill', 'students', 'submission_comments',
    'submission_events', 'submission_files', 'users', 'weekly_report_drafts', 'b16_rollback_lock');

-- 4) Per semester (ids only): what each Reset will delete. After phase 1 every number is 0, except built_in_requirements
--    (the Reset recreates the empty Midterm/Final evaluation requirements; the run script deletes them).
SELECT s.id AS semester_id, s.is_default + 0 AS is_default, s.is_archived + 0 AS is_archived,
       (SELECT COUNT(*) FROM students x WHERE x.semester_id = s.id) AS students,
       (SELECT COUNT(*) FROM companies x WHERE x.semester_id = s.id) AS companies,
       (SELECT COUNT(*) FROM departments d JOIN companies c ON c.id = d.company_id WHERE c.semester_id = s.id) AS departments,
       (SELECT COUNT(*) FROM document_requirements x WHERE x.semester_id = s.id AND x.system_key IS NULL) AS requirements,
       (SELECT COUNT(*) FROM document_requirements x WHERE x.semester_id = s.id AND x.system_key IS NOT NULL) AS built_in_requirements,
       (SELECT COUNT(*) FROM document_requirement_attachments a JOIN document_requirements r ON r.id = a.document_requirement_id
         WHERE r.semester_id = s.id) AS submissions,
       (SELECT COUNT(*) FROM monthly_dtrs x WHERE x.semester_id = s.id) AS dtr_months,
       (SELECT COUNT(*) FROM monthly_weekly_reports x WHERE x.semester_id = s.id) AS weekly_periods,
       (SELECT COUNT(*) FROM announcements x WHERE x.semester_id = s.id) AS announcements
FROM semesters s ORDER BY s.id;

-- 5) Files still referenced by a row. The run script refuses while any of the first 16 is above 0 (the Resets delete
--    them with their files). colleges.logo: Remove logo in the app. users.photo (legacy): the volume wipe of phase 3.
--    in_s3 = values under submissions/ (S3).
SELECT 'submission_files.path' AS file_column, COUNT(*) AS files, COALESCE(SUM(path LIKE 'submissions/%'), 0) AS in_s3
  FROM submission_files WHERE TRIM(COALESCE(path, '')) <> ''
UNION ALL SELECT 'requirement_submission_items.path', COUNT(*), COALESCE(SUM(path LIKE 'submissions/%'), 0)
  FROM requirement_submission_items WHERE TRIM(COALESCE(path, '')) <> ''
UNION ALL SELECT 'document_requirement_attachments.file_path', COUNT(*), COALESCE(SUM(file_path LIKE 'submissions/%'), 0)
  FROM document_requirement_attachments WHERE TRIM(COALESCE(file_path, '')) <> ''
UNION ALL SELECT 'signed_dtrs.file_path', COUNT(*), COALESCE(SUM(file_path LIKE 'submissions/%'), 0)
  FROM signed_dtrs WHERE TRIM(COALESCE(file_path, '')) <> ''
UNION ALL SELECT 'signed_weekly_reports.file_path', COUNT(*), COALESCE(SUM(file_path LIKE 'submissions/%'), 0)
  FROM signed_weekly_reports WHERE TRIM(COALESCE(file_path, '')) <> ''
UNION ALL SELECT 'signed_evaluations.signed_file', COUNT(*), COALESCE(SUM(signed_file LIKE 'submissions/%'), 0)
  FROM signed_evaluations WHERE TRIM(COALESCE(signed_file, '')) <> ''
UNION ALL SELECT 'announcement_files.file_path', COUNT(*), COALESCE(SUM(file_path LIKE 'submissions/%'), 0)
  FROM announcement_files WHERE TRIM(COALESCE(file_path, '')) <> ''
UNION ALL SELECT 'requirement_materials.stored_name', COUNT(*), COALESCE(SUM(stored_name LIKE 'submissions/%'), 0)
  FROM requirement_materials WHERE TRIM(COALESCE(stored_name, '')) <> ''
UNION ALL SELECT 'period_materials.stored_name', COUNT(*), COALESCE(SUM(stored_name LIKE 'submissions/%'), 0)
  FROM period_materials WHERE TRIM(COALESCE(stored_name, '')) <> ''
UNION ALL SELECT 'pending_file_deletions.stored_path', COUNT(*), COALESCE(SUM(stored_path LIKE 'submissions/%'), 0)
  FROM pending_file_deletions WHERE TRIM(COALESCE(stored_path, '')) <> ''
UNION ALL SELECT 'document_requirement_files.file_path', COUNT(*), COALESCE(SUM(file_path LIKE 'submissions/%'), 0)
  FROM document_requirement_files WHERE TRIM(COALESCE(file_path, '')) <> ''
UNION ALL SELECT 'department_moa_files.stored_path', COUNT(*), COALESCE(SUM(stored_path LIKE 'submissions/%'), 0)
  FROM department_moa_files WHERE TRIM(COALESCE(stored_path, '')) <> ''
UNION ALL SELECT 'students.image', COUNT(*), COALESCE(SUM(image LIKE 'submissions/%'), 0)
  FROM students WHERE TRIM(COALESCE(image, '')) <> ''
UNION ALL SELECT 'companies.logo', COUNT(*), COALESCE(SUM(logo LIKE 'submissions/%'), 0)
  FROM companies WHERE TRIM(COALESCE(logo, '')) <> ''
UNION ALL SELECT 'departments.signed_moa', COUNT(*), COALESCE(SUM(signed_moa LIKE 'submissions/%'), 0)
  FROM departments WHERE TRIM(COALESCE(signed_moa, '')) <> ''
UNION ALL SELECT 'departments.supervisor_photo', COUNT(*), COALESCE(SUM(supervisor_photo LIKE 'submissions/%'), 0)
  FROM departments WHERE TRIM(COALESCE(supervisor_photo, '')) <> ''
UNION ALL SELECT 'colleges.logo (Remove logo in the app)', COUNT(*), COALESCE(SUM(logo LIKE 'submissions/%'), 0)
  FROM colleges WHERE TRIM(COALESCE(logo, '')) <> ''
UNION ALL SELECT 'users.photo (legacy; volume wipe)', COUNT(*), COALESCE(SUM(photo LIKE 'submissions/%'), 0)
  FROM users WHERE TRIM(COALESCE(photo, '')) <> '';

-- 6) Semester resets by status. The run script refuses while any is RUNNING or FILES_PENDING ("Try again" first).
SELECT status AS reset_status, COUNT(*) AS resets FROM semester_resets GROUP BY status;

-- 7) Foreign keys: expected 70, and no pair outside the known list (if unknown_fk shows rows, STOP and ask).
SELECT COUNT(*) AS foreign_keys FROM information_schema.key_column_usage
WHERE table_schema = DATABASE() AND referenced_table_name IS NOT NULL;
SELECT CONCAT(k.table_name, '.', k.column_name, '>', k.referenced_table_name) AS unknown_fk
FROM information_schema.key_column_usage k
WHERE k.table_schema = DATABASE() AND k.referenced_table_name IS NOT NULL
  AND CONVERT(CONCAT(k.table_name, '.', k.column_name, '>', k.referenced_table_name) USING utf8mb4) COLLATE utf8mb4_bin
      NOT IN (SELECT j.fk COLLATE utf8mb4_bin FROM JSON_TABLE('[
        "announcement_files.announcement_id>announcements", "programs.college_id>colleges",
        "company_requests.existing_company_id>companies", "company_skill.company_id>companies",
        "departments.company_id>companies", "companies.nature_id>company_natures",
        "announcements.coordinator_id>coordinators", "companies.coordinator_id>coordinators",
        "company_request_links.coordinator_id>coordinators", "company_requests.coordinator_id>coordinators",
        "document_requirements.coordinator_id>coordinators", "enrollment_links.coordinator_id>coordinators",
        "enrollment_requests.coordinator_id>coordinators", "evaluations.coordinator_id>coordinators",
        "issues_and_concerns.coordinator_id>coordinators", "monthly_dtrs.coordinator_id>coordinators",
        "monthly_weekly_reports.coordinator_id>coordinators", "student_registrations.coordinator_id>coordinators",
        "students.coordinator_id>coordinators", "department_moa_files.department_id>departments",
        "student_department_history.department_id>departments", "student_hte_requests.department_id>departments",
        "students.department_id>departments", "colleges.director_id>directors",
        "requirement_submission_items.attachment_id>document_requirement_attachments",
        "document_requirement_attachments.document_requirement_id>document_requirements",
        "document_requirement_files.document_requirement_id>document_requirements",
        "evaluations.document_requirement_id>document_requirements",
        "requirement_materials.requirement_id>document_requirements", "student_registrations.link_id>enrollment_links",
        "signed_evaluation_criteria_scores.evaluation_criteria_id>evaluation_criteria",
        "evaluation_criteria.evaluation_id>evaluations", "signed_evaluations.evaluation_id>evaluations",
        "cms_daily_time_records.monthly_dtr_id>monthly_dtrs", "period_materials.monthly_dtr_id>monthly_dtrs",
        "signed_dtrs.monthly_dtr_id>monthly_dtrs", "cms_weekly_reports.monthly_weekly_report_id>monthly_weekly_reports",
        "period_materials.monthly_weekly_report_id>monthly_weekly_reports",
        "signed_weekly_reports.monthly_weekly_report_id>monthly_weekly_reports", "coordinators.program_id>programs",
        "announcements.semester_id>semesters", "companies.semester_id>semesters",
        "company_request_links.semester_id>semesters", "company_requests.semester_id>semesters",
        "document_requirements.semester_id>semesters", "enrollment_links.semester_id>semesters",
        "enrollment_requests.semester_id>semesters", "evaluations.semester_id>semesters",
        "issues_and_concerns.semester_id>semesters", "monthly_dtrs.semester_id>semesters",
        "monthly_weekly_reports.semester_id>semesters", "student_hte_requests.semester_id>semesters",
        "student_registrations.semester_id>semesters", "students.semester_id>semesters",
        "signed_evaluation_criteria_scores.signed_evaluation_id>signed_evaluations", "company_skill.skill_id>skills",
        "student_skill.skill_id>skills", "cms_daily_time_records.student_id>students",
        "cms_weekly_reports.student_id>students", "company_requests.student_id>students",
        "document_requirement_attachments.student_id>students", "enrollment_requests.student_id>students",
        "signed_dtrs.student_id>students", "signed_evaluations.student_id>students",
        "signed_weekly_reports.student_id>students", "student_department_history.student_id>students",
        "student_hte_requests.student_id>students", "student_skill.student_id>students",
        "submission_events.student_id>students", "coordinators.user_id>users"]',
        '$[*]' COLUMNS (fk VARCHAR(200) CHARACTER SET utf8mb4 PATH '$')) j);

-- 8) Rebuild check: user accounts whose email equals a director's (a coordinator can't be created with that email
--    later). Two tables, so COLLATE on both sides. Expected 0.
SELECT COUNT(*) AS user_emails_equal_to_a_director
FROM users u JOIN directors d
  ON LOWER(TRIM(u.email)) COLLATE utf8mb4_0900_ai_ci = LOWER(TRIM(d.email)) COLLATE utf8mb4_0900_ai_ci;

-- 9) The run script's procedure is not there (0).
SELECT COUNT(*) AS b33_procedure FROM information_schema.routines
WHERE routine_schema = DATABASE() AND routine_name = 'b33_scratch';

-- Batch 28, AFTER the push, once the app has started. Read-only.

-- 1) The start-up step ran once (1 row). detail is "contact_number: NOT NULL -> NULL; imsup_position: NOT NULL -> NULL"
--    on the first start ("already NULL" for a column that was nullable before).
SELECT name, applied_at, detail FROM app_migrations WHERE name = 'b28-company-optional-contacts';

-- 2) All four columns now say YES. column_type, character_set_name and collation_name equal before-1.
--    imsup_fullname still says NO (the supervisor's name stays required).
SELECT column_name, column_type, is_nullable, character_set_name, collation_name
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'companies'
  AND column_name IN ('contact_number', 'imsup_fullname', 'imsup_position', 'imsup_contact_number', 'imsup_email')
ORDER BY column_name;

-- 3) Nothing else changed: the same counts as before-2 and before-3 (until someone saves a company).
SELECT (SELECT COUNT(*) FROM companies) AS companies,
       (SELECT COUNT(*) FROM departments) AS departments,
       (SELECT COUNT(*) FROM company_requests) AS legacy_company_requests;
SELECT SUM(contact_number IS NULL) AS contact_null, SUM(TRIM(contact_number) = '') AS contact_empty,
       SUM(imsup_position IS NULL) AS position_null, SUM(TRIM(imsup_position) = '') AS position_empty,
       SUM(imsup_contact_number IS NULL) AS sup_contact_null, SUM(TRIM(imsup_contact_number) = '') AS sup_contact_empty,
       SUM(imsup_email IS NULL) AS sup_email_null, SUM(TRIM(imsup_email) = '') AS sup_email_empty
FROM companies;

-- 4) Later, any time (also before a rollback): the companies with a missing value, by semester.
SELECT id, name, semester_id,
       contact_number IS NULL OR TRIM(contact_number) = '' AS no_company_contact,
       imsup_position IS NULL OR TRIM(imsup_position) = '' AS no_position,
       imsup_contact_number IS NULL OR TRIM(imsup_contact_number) = '' AS no_supervisor_contact,
       imsup_email IS NULL OR TRIM(imsup_email) = '' AS no_supervisor_email
FROM companies
WHERE contact_number IS NULL OR TRIM(contact_number) = '' OR imsup_position IS NULL OR TRIM(imsup_position) = ''
   OR imsup_contact_number IS NULL OR TRIM(imsup_contact_number) = '' OR imsup_email IS NULL OR TRIM(imsup_email) = ''
ORDER BY semester_id, name;

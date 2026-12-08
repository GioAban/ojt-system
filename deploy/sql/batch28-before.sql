-- Batch 28, BEFORE the push. Read-only: run it on the server, keep the output, and compare with batch28-after.sql.
-- Batch 28 makes the company contact number and the immediate supervisor's position, contact number and email
-- optional. Two columns are NOT NULL today; a one-time start-up step makes them NULL-able (recorded in app_migrations
-- as 'b28-company-optional-contacts'). Nothing else in the schema changes and no data is rewritten.

-- 1) The column definitions today. Expected: contact_number and imsup_position say NO (NOT NULL);
--    imsup_contact_number and imsup_email already say YES. Note column_type, character_set_name and collation_name:
--    the start-up step keeps them exactly the same.
SELECT column_name, column_type, is_nullable, character_set_name, collation_name
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'companies'
  AND column_name IN ('contact_number', 'imsup_fullname', 'imsup_position', 'imsup_contact_number', 'imsup_email')
ORDER BY column_name;

-- 2) Row counts (the ALTER is in place on MySQL 8.4; with a few hundred rows it takes well under a second).
SELECT (SELECT COUNT(*) FROM companies) AS companies,
       (SELECT COUNT(*) FROM departments) AS departments,
       (SELECT COUNT(*) FROM company_requests) AS legacy_company_requests;

-- 3) Values that are blank today (stored as '' by older saves). They are left as they are (Q4) and already show
--    as blank; after the push, new blanks are stored as NULL.
SELECT SUM(contact_number IS NULL) AS contact_null, SUM(TRIM(contact_number) = '') AS contact_empty,
       SUM(imsup_position IS NULL) AS position_null, SUM(TRIM(imsup_position) = '') AS position_empty,
       SUM(imsup_contact_number IS NULL) AS sup_contact_null, SUM(TRIM(imsup_contact_number) = '') AS sup_contact_empty,
       SUM(imsup_email IS NULL) AS sup_email_null, SUM(TRIM(imsup_email) = '') AS sup_email_empty
FROM companies;

-- 4) The start-up step has not run yet (0 expected).
SELECT COUNT(*) AS batch28_step_done FROM app_migrations WHERE name = 'b28-company-optional-contacts';

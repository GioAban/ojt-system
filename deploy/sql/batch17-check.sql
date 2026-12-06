-- Batch 17 (department not required when the company has no departments). Read-only.
-- Run it BEFORE the push and AFTER it; write the numbers down. No schema change: every number in 1-3 may only grow
-- when coordinators place students in companies without departments, and 4 must be the same before and after.

-- 1) Companies without a real department (not archived, approved, not "N/A"), and whether they already have an N/A.
--    has_na = 0: the first Deploy / Assign company to it asks "How many students can this company take?" (prefilled 5).
SELECT c.semester_id, c.coordinator_id, COUNT(*) AS companies_without_departments,
       SUM(EXISTS (SELECT 1 FROM departments n WHERE n.company_id = c.id
                   AND (n.name IS NULL OR TRIM(n.name) = '' OR UPPER(TRIM(n.name)) = 'N/A'))) AS has_na
FROM companies c
WHERE COALESCE(c.is_archived, 0) = 0
  AND NOT EXISTS (SELECT 1 FROM departments d WHERE d.company_id = c.id
                  AND COALESCE(d.is_archived, 0) = 0
                  AND (d.status IS NULL OR LOWER(TRIM(d.status)) = 'approved')
                  AND NOT (d.name IS NULL OR TRIM(d.name) = '' OR UPPER(TRIM(d.name)) = 'N/A'))
GROUP BY c.semester_id, c.coordinator_id;

-- 2) Students placed in a company only (on its N/A), per kind of company.
--    no_department_yet = the company has real departments now: screens show "No department yet" (amber),
--    Company information has a "No department yet" filter to assign them.
SELECT CASE WHEN EXISTS (SELECT 1 FROM departments d WHERE d.company_id = n.company_id
                         AND COALESCE(d.is_archived, 0) = 0
                         AND (d.status IS NULL OR LOWER(TRIM(d.status)) = 'approved')
                         AND NOT (d.name IS NULL OR TRIM(d.name) = '' OR UPPER(TRIM(d.name)) = 'N/A'))
            THEN 'no_department_yet' ELSE 'company_only' END AS kind,
       COUNT(*) AS students
FROM students s
JOIN departments n ON n.id = s.department_id
WHERE n.name IS NULL OR TRIM(n.name) = '' OR UPPER(TRIM(n.name)) = 'N/A'
GROUP BY kind;

-- 3) N/A departments (the hidden "company only" department), all and archived.
SELECT COUNT(*) AS na_departments, SUM(COALESCE(is_archived, 0) = 1) AS archived
FROM departments WHERE name IS NULL OR TRIM(name) = '' OR UPPER(TRIM(name)) = 'N/A';

-- 4) Same before and after (0 on a clean database): Deployed students without a company. Batch 17 never
--    clears a department; a non-zero number is older data (see Batch 11).
SELECT COUNT(*) AS deployed_without_company
FROM students WHERE LOWER(TRIM(status)) = 'deployed' AND department_id IS NULL;

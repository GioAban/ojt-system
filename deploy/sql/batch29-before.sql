-- Batch 29, BEFORE the push (on the live database, with the old version still running). Read-only.
-- Counts and lengths only: no address text is shown.

-- 1) The new columns don't exist yet (0 rows). If rows show up, an earlier test of Batch 29 ran here: stop and ask.
SELECT table_name, column_name
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name IN ('companies', 'students') AND column_name LIKE 'addr\_%';

-- 2) How many addresses there are today, and how long they are (all of them will show the "Update address" nudge).
SELECT 'companies' AS what, COUNT(*) AS total_rows,
       SUM(address IS NOT NULL AND TRIM(address) <> '') AS with_address,
       MAX(CHAR_LENGTH(address)) AS longest, ROUND(AVG(CHAR_LENGTH(address))) AS average,
       SUM(location IS NOT NULL AND TRIM(location) <> '') AS with_location
FROM companies
UNION ALL
SELECT 'students', COUNT(*),
       SUM(address IS NOT NULL AND TRIM(address) <> ''),
       MAX(CHAR_LENGTH(address)), ROUND(AVG(CHAR_LENGTH(address))), NULL
FROM students;

-- 3) The address columns' type stays as it is (compare with after-2).
SELECT table_name, column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name IN ('companies', 'students') AND column_name IN ('address', 'location')
ORDER BY table_name, column_name;

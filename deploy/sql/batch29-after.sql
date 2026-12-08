-- Batch 29, AFTER the push, once the app has started. Read-only.
-- Counts and lengths only: no address text is shown.

-- 1) Hibernate added 8 NULL-able columns to each table (16 rows, all is_nullable = YES).
SELECT table_name, column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name IN ('companies', 'students') AND column_name LIKE 'addr\_%'
ORDER BY table_name, ordinal_position;

-- 2) The old columns didn't change: same type and nullability as before-3.
SELECT table_name, column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name IN ('companies', 'students') AND column_name IN ('address', 'location')
ORDER BY table_name, column_name;

-- 3) Nothing was rewritten: the counts and lengths equal before-2, and structured = 0 until someone saves an address.
SELECT 'companies' AS what, COUNT(*) AS total_rows,
       SUM(address IS NOT NULL AND TRIM(address) <> '') AS with_address,
       MAX(CHAR_LENGTH(address)) AS longest, ROUND(AVG(CHAR_LENGTH(address))) AS average,
       SUM(addr_city_code IS NOT NULL) AS structured
FROM companies
UNION ALL
SELECT 'students', COUNT(*),
       SUM(address IS NOT NULL AND TRIM(address) <> ''),
       MAX(CHAR_LENGTH(address)), ROUND(AVG(CHAR_LENGTH(address))),
       SUM(addr_city_code IS NOT NULL)
FROM students;

-- 4) Later, any time (also before and after a rollback): structured rows whose address text no longer contains the
--    saved province (changed by an older version or a report). The app shows these as old text with the nudge.
--    Expect 0 while only this version runs.
SELECT 'companies' AS what, SUM(addr_city_code IS NOT NULL) AS structured,
       SUM(addr_city_code IS NOT NULL AND address NOT LIKE CONCAT('%', addr_province, '%')) AS no_longer_matching
FROM companies
UNION ALL
SELECT 'students', SUM(addr_city_code IS NOT NULL),
       SUM(addr_city_code IS NOT NULL AND address NOT LIKE CONCAT('%', addr_province, '%'))
FROM students;

-- 5) Typed barangays ("My barangay isn't listed"): candidates for the next update of the place list.
SELECT 'companies' AS what, SUM(addr_city_code IS NOT NULL AND addr_barangay_code IS NULL) AS typed_barangay FROM companies
UNION ALL
SELECT 'students', SUM(addr_city_code IS NOT NULL AND addr_barangay_code IS NULL) FROM students;

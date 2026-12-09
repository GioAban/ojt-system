-- Batch 34, BEFORE the push (on the live database, with a8d28af still running). Read-only.
-- Counts and ids only: no emails or names are shown.
-- Live MySQL runs with collation-server utf8mb4_unicode_ci: tables created since the RDS dump are unicode_ci,
-- the older ones utf8mb4_0900_ai_ci. Comparisons of string columns across two tables below use an explicit COLLATE.

-- 1) The database default collation (expected utf8mb4_unicode_ci: new tables get it).
SELECT default_character_set_name, default_collation_name
FROM information_schema.schemata WHERE schema_name = DATABASE();

-- 2) Tables per collation (expected 41 utf8mb4_0900_ai_ci, 24 utf8mb4_unicode_ci).
SELECT table_collation, COUNT(*) AS tables
FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'
GROUP BY table_collation;

-- 3) The step has never run (0 rows): every start so far failed before writing it.
SELECT name, applied_at, detail FROM app_migrations WHERE name = 'batch16-email-evidence';

-- 4) What the first start will confirm (the same rule as EmailEvidence.SQL in Batch 34). Write these numbers down:
--    will_be_confirmed = N (expected 0 or 1). It is never more than unconfirmed_with_email.
SELECT
  SUM(TRIM(COALESCE(s.email, '')) <> '' AND s.email_verified_at IS NULL) AS unconfirmed_with_email,
  SUM(TRIM(COALESCE(s.email, '')) <> '' AND s.email_verified_at IS NULL AND s.google_sub IS NOT NULL) AS by_google_linked,
  SUM(TRIM(COALESCE(s.email, '')) <> '' AND s.email_verified_at IS NULL AND EXISTS (
        SELECT 1 FROM student_registrations r WHERE r.student_id = s.id AND r.status = 'VERIFIED'
          AND LOWER(TRIM(r.email)) COLLATE utf8mb4_0900_ai_ci = LOWER(TRIM(s.email)) COLLATE utf8mb4_0900_ai_ci
          AND ((r.email_verified_at IS NOT NULL AND r.manually_verified_at IS NULL) OR r.auth_provider = 'GOOGLE')))
    AS by_registration,
  SUM(TRIM(COALESCE(s.email, '')) <> '' AND s.email_verified_at IS NULL AND EXISTS (
        SELECT 1 FROM email_tokens t WHERE t.subject_type = 'STUDENT' AND t.subject_id = s.id
          AND t.purpose = 'CHANGE_EMAIL' AND t.used_at IS NOT NULL
          AND LOWER(TRIM(t.email)) COLLATE utf8mb4_0900_ai_ci = LOWER(TRIM(s.email)) COLLATE utf8mb4_0900_ai_ci))
    AS by_email_change,
  SUM(TRIM(COALESCE(s.email, '')) <> '' AND s.email_verified_at IS NULL AND (
        s.google_sub IS NOT NULL
     OR EXISTS (SELECT 1 FROM student_registrations r WHERE r.student_id = s.id AND r.status = 'VERIFIED'
          AND LOWER(TRIM(r.email)) COLLATE utf8mb4_0900_ai_ci = LOWER(TRIM(s.email)) COLLATE utf8mb4_0900_ai_ci
          AND ((r.email_verified_at IS NOT NULL AND r.manually_verified_at IS NULL) OR r.auth_provider = 'GOOGLE'))
     OR EXISTS (SELECT 1 FROM email_tokens t WHERE t.subject_type = 'STUDENT' AND t.subject_id = s.id
          AND t.purpose = 'CHANGE_EMAIL' AND t.used_at IS NOT NULL
          AND LOWER(TRIM(t.email)) COLLATE utf8mb4_0900_ai_ci = LOWER(TRIM(s.email)) COLLATE utf8mb4_0900_ai_ci)))
    AS will_be_confirmed,
  SUM(email_verified_at IS NOT NULL) AS confirmed_now
FROM students s;

-- 5) The ids that will be confirmed (keep this list with the numbers of 4; there is no undo script).
SELECT s.id FROM students s
WHERE s.email_verified_at IS NULL AND TRIM(COALESCE(s.email, '')) <> '' AND (
      s.google_sub IS NOT NULL
   OR EXISTS (SELECT 1 FROM student_registrations r WHERE r.student_id = s.id AND r.status = 'VERIFIED'
        AND LOWER(TRIM(r.email)) COLLATE utf8mb4_0900_ai_ci = LOWER(TRIM(s.email)) COLLATE utf8mb4_0900_ai_ci
        AND ((r.email_verified_at IS NOT NULL AND r.manually_verified_at IS NULL) OR r.auth_provider = 'GOOGLE'))
   OR EXISTS (SELECT 1 FROM email_tokens t WHERE t.subject_type = 'STUDENT' AND t.subject_id = s.id
        AND t.purpose = 'CHANGE_EMAIL' AND t.used_at IS NOT NULL
        AND LOWER(TRIM(t.email)) COLLATE utf8mb4_0900_ai_ci = LOWER(TRIM(s.email)) COLLATE utf8mb4_0900_ai_ci))
ORDER BY s.id;

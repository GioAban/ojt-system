-- Batch 34, AFTER the push, once the app has started. Read-only.
-- Counts only: no emails or names are shown.

-- 1) The step ran once: exactly 1 row, detail "<N> student emails marked confirmed from evidence",
--    N = will_be_confirmed of before-4 (expected 0 or 1). The backend log has the same N:
--    "Email evidence: N student emails marked confirmed." and no "Email evidence backfill failed".
SELECT name, applied_at, detail FROM app_migrations WHERE name = 'batch16-email-evidence';

-- 2) confirmed = before-4 confirmed_now + N; unconfirmed_with_email = before-4 unconfirmed_with_email - N.
SELECT SUM(email_verified_at IS NOT NULL) AS confirmed,
       SUM(TRIM(COALESCE(email, '')) <> '' AND email_verified_at IS NULL) AS unconfirmed_with_email
FROM students;

-- 3) Nothing else changed: the collations are as in before-2 (no table was converted).
SELECT table_collation, COUNT(*) AS tables
FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'
GROUP BY table_collation;

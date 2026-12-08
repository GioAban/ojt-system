-- Batch 27, AFTER the push, once the app has started. Read-only. Every change in this batch is additive.

-- 1) The two new coordinator columns exist and are empty until a coordinator saves their Profile (2 rows expected:
--    contact_numbers varchar(1300) YES, position varchar(100) YES).
SELECT column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'coordinators' AND column_name IN ('contact_numbers', 'position')
ORDER BY column_name;

-- 2) The new director column exists (1 row: password_changed_at datetime(6) YES). Every value is NULL until a director
--    changes their password in Profile, so every existing director sign-in keeps working (0 expected right after deploy).
SELECT column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'directors' AND column_name = 'password_changed_at';
SELECT COUNT(*) AS directors_with_a_change FROM directors WHERE password_changed_at IS NOT NULL;

-- 3) The new audit table exists (8 columns) and is empty (0) until someone edits a profile or a coordinator.
SELECT column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'staff_account_events'
ORDER BY ordinal_position;
SELECT COUNT(*) AS staff_account_events FROM staff_account_events;

-- 4) Nothing else changed: the same numbers as before the push.
SELECT (SELECT COUNT(*) FROM directors) AS directors,
       (SELECT COUNT(*) FROM coordinators) AS coordinators,
       (SELECT COUNT(*) FROM users) AS users,
       (SELECT COUNT(*) FROM users WHERE password_changed_at IS NOT NULL) AS users_with_a_password_change;

-- 5) Later, any time: the last 50 account events, newest first. detail never holds a password or a token;
--    for contact numbers it says only "changed".
SELECT id, account_type, account_id, actor_type, actor_id, type, detail, created_at
FROM staff_account_events ORDER BY id DESC LIMIT 50;

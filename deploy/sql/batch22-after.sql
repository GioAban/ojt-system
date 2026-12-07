-- Batch 22, AFTER the stage B push, once the app has started (the backfill runs at start). Read-only.
-- Compare with the numbers from batch22-before.sql.

-- 1) The new columns exist (8 rows expected).
SELECT column_name, column_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'students'
  AND column_name IN ('verify_after_setup', 'verified_at', 'verified_by', 'verification_method',
                      'verify_link_sent_at', 'verify_link_problem', 'verify_link_problem_at', 'verify_epoch')
ORDER BY column_name;

-- 2) Settings unchanged: the same coordinators and modes as batch22-before.sql 1.
SELECT c.id AS coordinator_id, u.email AS coordinator, c.registration_verification AS mode
FROM coordinators c JOIN users u ON u.id = c.user_id
ORDER BY c.registration_verification, c.id;

-- 3) Account states. Right after the deploy nobody is waiting yet (VERIFY_EMAIL / AWAITING_APPROVAL = 0);
--    every other count equals batch22-before.sql 3, apart from Batch 16's own changes (see batch16-after.sql).
SELECT COALESCE(account_state, '(null)') AS account_state, COUNT(*) AS students
FROM students GROUP BY account_state ORDER BY account_state;

-- 4) The backfill ran: no IMPORTED row is left with verify_after_setup NULL (expected 0),
--    and the split per coordinator equals batch22-before.sql 2.
SELECT COUNT(*) AS imported_not_backfilled FROM students
WHERE account_state = 'IMPORTED' AND verify_after_setup IS NULL;
SELECT coordinator_id, SUM(verify_after_setup = 1) AS verify_after_setup, SUM(verify_after_setup = 0) AS no_verification
FROM students WHERE account_state = 'IMPORTED' GROUP BY coordinator_id;

-- 5) Later, any time: who is waiting, per coordinator, and links that couldn't be sent in the last day.
--    Before a rollback, this is also the list to keep (deploy-day checklist, Part H rollback).
SELECT coordinator_id, account_state, COUNT(*) AS waiting,
       SUM(verify_link_problem = 'NOT_SENT') AS link_not_sent,
       SUM(verify_link_problem = 'NOT_ME') AS reported_not_me
FROM students
WHERE account_state IN ('VERIFY_EMAIL', 'AWAITING_APPROVAL')
GROUP BY coordinator_id, account_state;

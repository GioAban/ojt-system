-- Batch 16 rollback lock: run BEFORE the old version starts again (deploy-day checklist, Batch 16 rollback). Safe to run twice.
-- The old version ignores disabled_at and the 30-day expiry, and treats IMPORTED + email as REGISTERED.
-- Batch 22: Batch 14/15 code also treats VERIFY_EMAIL / AWAITING_APPROVAL + email as REGISTERED (unknown state),
-- so students waiting for verification are locked too (reason WAITING).
CREATE TABLE IF NOT EXISTS b16_rollback_lock (
  student_id BIGINT PRIMARY KEY,
  account_state VARCHAR(20) NULL,
  reason VARCHAR(20) NOT NULL,
  locked_at DATETIME NOT NULL,
  restored_at DATETIME NULL
);
-- Rows from an earlier rollback that was already restored are history: start fresh for them
DELETE FROM b16_rollback_lock WHERE restored_at IS NOT NULL;
INSERT IGNORE INTO b16_rollback_lock (student_id, account_state, reason, locked_at)
SELECT id, account_state,
       CASE WHEN disabled_at IS NOT NULL THEN 'DISABLED'
            WHEN account_state = 'IMPORTED' THEN 'IMPORTED'
            WHEN account_state IN ('VERIFY_EMAIL', 'AWAITING_APPROVAL') THEN 'WAITING'
            ELSE 'EXPIRED' END,
       NOW()
FROM students
WHERE disabled_at IS NOT NULL
   OR account_state = 'IMPORTED'
   OR account_state IN ('VERIFY_EMAIL', 'AWAITING_APPROVAL')
   OR (must_change_password = 1 AND default_password_expires_at IS NOT NULL AND default_password_expires_at < NOW());
UPDATE students s JOIN b16_rollback_lock l ON l.student_id = s.id
SET s.account_state = 'NOT_REGISTERED'
WHERE l.restored_at IS NULL;
SELECT reason, COUNT(*) AS locked FROM b16_rollback_lock WHERE restored_at IS NULL GROUP BY reason;

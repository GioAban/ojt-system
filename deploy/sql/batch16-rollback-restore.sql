-- Batch 16 restore: run AFTER Batch 16 is deployed again.
-- Only rows still NOT_REGISTERED go back (a login given on the old version in the meantime is kept).
UPDATE students s JOIN b16_rollback_lock l ON l.student_id = s.id
SET s.account_state = l.account_state
WHERE l.restored_at IS NULL AND s.account_state = 'NOT_REGISTERED';
UPDATE b16_rollback_lock SET restored_at = NOW() WHERE restored_at IS NULL;
SELECT COUNT(*) AS restored FROM b16_rollback_lock WHERE restored_at >= NOW() - INTERVAL 1 MINUTE;

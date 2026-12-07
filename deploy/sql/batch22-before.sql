-- Batch 22, BEFORE the stage B push (Batches 16 to 22 together). Read-only; runs on the stage A version (Batches 14+15).
-- Write the numbers down: batch22-after.sql is compared with them. Uses only columns that exist on stage A.

-- 1) How each coordinator will verify students after setup. The value carries over as it is:
--    EMAIL = "Verify by email" (default), MANUAL = "I verify my students".
--    approval_links > 0 means the coordinator used EMAIL + "Also require my approval" on an enrollment link.
--    Those carry over as EMAIL: tell them, or they can switch in Settings (two taps).
SELECT c.id AS coordinator_id, u.email AS coordinator, c.registration_verification AS mode,
       COALESCE(SUM(l.require_approval = 1), 0) AS approval_links
FROM coordinators c
JOIN users u ON u.id = c.user_id
LEFT JOIN enrollment_links l ON l.coordinator_id = c.id
GROUP BY c.id, u.email, c.registration_verification
ORDER BY c.registration_verification, c.id;

-- 2) Dry run of the first-start backfill (VerifyAfterSetupBackfill), per coordinator:
--    verify_after_setup = imported students who will go through verification after they set up;
--    no_verification = other IMPORTED rows (given a login by hand). The event table doesn't exist yet on stage A,
--    so every IMPORTED row from an import counts as verify_after_setup here (the same as the backfill will do).
SELECT s.coordinator_id,
       SUM(s.record_source = 'IMPORT') AS verify_after_setup,
       SUM(COALESCE(s.record_source, '') <> 'IMPORT') AS no_verification
FROM students s
WHERE s.account_state = 'IMPORTED'
GROUP BY s.coordinator_id;

-- 3) Account states today (the sum is the student count; compare with batch22-after.sql 3).
SELECT COALESCE(account_state, '(null)') AS account_state, COUNT(*) AS students
FROM students GROUP BY account_state ORDER BY account_state;

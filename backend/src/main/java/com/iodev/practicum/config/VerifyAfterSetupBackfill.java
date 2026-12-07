package com.iodev.practicum.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Batch 22 (Q2): ang mga IMPORTED na nandito na bago ang Batch 22 (NULL ang verify_after_setup). Galing sa import at
 * hindi pa ni-reset o binigyan ng login pagkatapos = 1 (kailangang ma-verify pagkatapos ng setup); ang iba = 0.
 * NULL lang ang ginagalaw, kaya isang beses lang ito may ginagawa. Kapag pumalya, uulitin sa susunod na start; habang
 * NULL, walang verification (ang dating gawi).
 */
@Component
public class VerifyAfterSetupBackfill implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(VerifyAfterSetupBackfill.class);

    private final JdbcTemplate jdbc;

    public VerifyAfterSetupBackfill(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int yes = jdbc.update("UPDATE students s SET s.verify_after_setup = 1"
                    + " WHERE s.verify_after_setup IS NULL AND s.account_state = 'IMPORTED' AND s.record_source = 'IMPORT'"
                    + " AND NOT EXISTS (SELECT 1 FROM student_account_events e WHERE e.student_id = s.id"
                    + " AND e.type IN ('PASSWORD_RESET', 'LOGIN_GIVEN'))");
            int no = jdbc.update("UPDATE students SET verify_after_setup = 0"
                    + " WHERE verify_after_setup IS NULL AND account_state = 'IMPORTED'");
            if (yes + no > 0) {
                log.info("Verification after setup: {} imported students will be verified after setup, {} will not.", yes, no);
            }
        } catch (RuntimeException e) {
            log.error("Verification-after-setup backfill failed. Will retry on the next start.", e);
        }
    }
}

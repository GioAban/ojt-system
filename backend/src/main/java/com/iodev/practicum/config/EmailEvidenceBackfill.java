package com.iodev.practicum.config;

import com.iodev.practicum.service.EmailEvidence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Batch 16: sa unang pag-start lang, ang backfill ng napatunayang email (tingnan ang EmailEvidence) */
@Component
public class EmailEvidenceBackfill implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(EmailEvidenceBackfill.class);

    private final EmailEvidence service;

    public EmailEvidenceBackfill(EmailEvidence service) {
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int n = service.backfillOnce();
            if (n >= 0) log.info("Email evidence: {} student emails marked confirmed.", n);
        } catch (RuntimeException e) {
            log.error("Email evidence backfill failed. Will retry on the next start.", e);
        }
    }
}

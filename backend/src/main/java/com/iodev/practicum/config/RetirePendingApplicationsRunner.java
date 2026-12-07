package com.iodev.practicum.config;

import com.iodev.practicum.service.RetirePendingApplications;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Batch 19: sa unang pag-start lang, isinasara ang naiwang PENDING na application (RetirePendingApplications) */
@Component
public class RetirePendingApplicationsRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RetirePendingApplicationsRunner.class);

    private final RetirePendingApplications service;

    public RetirePendingApplicationsRunner(RetirePendingApplications service) {
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            RetirePendingApplications.Outcome o = service.runOnce();
            if (o.retired() >= 0) {
                log.info("Retired {} pending applications for {} coordinators.", o.retired(), o.coordinators());
            }
        } catch (RuntimeException e) {
            log.error("Retiring pending applications failed. Will retry on the next start.", e);
        }
    }
}

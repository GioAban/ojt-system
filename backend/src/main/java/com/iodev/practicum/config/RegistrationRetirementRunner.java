package com.iodev.practicum.config;

import com.iodev.practicum.service.RegistrationRetirement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Batch 16: sa pag-start, isinasara ang naiwang self-registration (RegistrationRetirement). Ligtas ulitin; kapag
 * pumalya, itatala lang at uulitin sa susunod na start (hindi pinipigilan ang app).
 */
@Component
public class RegistrationRetirementRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RegistrationRetirementRunner.class);

    private final RegistrationRetirement retirement;

    public RegistrationRetirementRunner(RegistrationRetirement retirement) {
        this.retirement = retirement;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            retirement.run();
        } catch (RuntimeException e) {
            log.error("Registration retirement failed. Will retry on the next start.", e);
        }
    }
}

package com.iodev.practicum.config;

import com.iodev.practicum.service.CompanyOptionalNature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Batch 35: sa unang pag-start lang, tinitiyak na NULL-able ang companies.nature_id (CompanyOptionalNature).
 * Kapag pumalya, tuloy pa rin ang app; susubukan ulit sa susunod na start.
 */
@Component
public class CompanyOptionalNatureRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CompanyOptionalNatureRunner.class);

    private final CompanyOptionalNature service;

    public CompanyOptionalNatureRunner(CompanyOptionalNature service) {
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            String detail = service.runOnce();
            if (detail != null) log.info("Company optional nature: {}", detail);
        } catch (RuntimeException e) {
            log.error("Making the company nature optional failed. Will retry on the next start. "
                    + "Until then a company without a nature of business cannot be saved.", e);
        }
    }
}

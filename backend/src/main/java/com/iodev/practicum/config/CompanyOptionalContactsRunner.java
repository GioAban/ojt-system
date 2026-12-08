package com.iodev.practicum.config;

import com.iodev.practicum.service.CompanyOptionalContacts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Batch 28: sa unang pag-start lang, ginagawang NULL-able ang companies.contact_number at companies.imsup_position
 * (CompanyOptionalContacts). Kapag pumalya, tuloy pa rin ang app; susubukan ulit sa susunod na start.
 */
@Component
public class CompanyOptionalContactsRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CompanyOptionalContactsRunner.class);

    private final CompanyOptionalContacts service;

    public CompanyOptionalContactsRunner(CompanyOptionalContacts service) {
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            String detail = service.runOnce();
            if (detail != null) log.info("Company optional contacts: {}", detail);
        } catch (RuntimeException e) {
            log.error("Making the company contact columns optional failed. Will retry on the next start. "
                    + "Until then a company without a contact number or supervisor position cannot be saved.", e);
        }
    }
}

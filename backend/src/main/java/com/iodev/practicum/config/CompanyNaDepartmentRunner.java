package com.iodev.practicum.config;

import com.iodev.practicum.service.CompanyNaDepartmentBackfill;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Batch 37: sa unang pag-start lang, binibigyan ng N/A na department ang mga company na wala pang kahit isa
 * (CompanyNaDepartmentBackfill). Kapag pumalya, tuloy pa rin ang app; susubukan ulit sa susunod na start.
 * Naka-off sa mga test (app.company-na-backfill.enabled=false), para hindi nito galawin ang database na gamit ng test.
 */
@Component
@ConditionalOnProperty(name = "app.company-na-backfill.enabled", havingValue = "true", matchIfMissing = true)
public class CompanyNaDepartmentRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CompanyNaDepartmentRunner.class);

    private final CompanyNaDepartmentBackfill service;

    public CompanyNaDepartmentRunner(CompanyNaDepartmentBackfill service) {
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            String detail = service.runOnce();
            if (detail != null) log.info("Company N/A department: {}", detail);
        } catch (RuntimeException e) {
            log.error("Giving companies without a department an N/A department failed. Will retry on the next start. "
                    + "Until then those companies show \"No departments yet\".", e);
        }
    }
}

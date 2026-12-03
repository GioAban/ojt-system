package com.iodev.practicum.config;

import com.iodev.practicum.service.RequiredHoursService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Batch 13: sa pag-start, pinupunan ang walang required hours ng sa program ng coordinator at minamarkahan ang may
 * halaga na ("program" kapag pareho sa program, kung hindi ay "custom"). Hindi kailanman pinapalitan ang umiiral na
 * halaga. Idempotent; kapag pumalya, itatala lang at uulitin sa susunod na start.
 */
@Component
public class RequiredHoursBackfill implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(RequiredHoursBackfill.class);

    private final RequiredHoursService service;

    public RequiredHoursBackfill(RequiredHoursService service) {
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            RequiredHoursService.BackfillResult r = service.backfill();
            if (r.filled() + r.markedProgram() + r.markedCustom() > 0) {
                log.info("Required hours: filled {} from the program, marked {} as program and {} as custom.",
                        r.filled(), r.markedProgram(), r.markedCustom());
            }
        } catch (RuntimeException e) {
            log.error("Required hours could not be filled. Will retry on the next start.", e);
        }
    }
}

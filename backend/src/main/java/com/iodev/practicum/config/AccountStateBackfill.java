package com.iodev.practicum.config;

import com.iodev.practicum.service.AccountStates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Batch 14: sa pag-start, binibigyan ng account state ang mga student na wala pa (NULL lang): may email = REGISTERED,
 * wala = NOT_REGISTERED (ang dating tuntunin ng "may account"). Hindi pinapalitan ang may state na. Kapag pumalya,
 * itatala lang at uulitin sa susunod na start; habang NULL, pareho ang tuntunin sa code (Student.effectiveAccountState).
 */
@Component
public class AccountStateBackfill implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AccountStateBackfill.class);

    private final AccountStates service;

    public AccountStateBackfill(AccountStates service) {
        this.service = service;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            AccountStates.BackfillResult r = service.backfill();
            if (r.registered() + r.notRegistered() > 0) {
                log.info("Account state: {} students marked Registered, {} marked Not registered.",
                        r.registered(), r.notRegistered());
            }
        } catch (RuntimeException e) {
            log.error("Account state backfill failed. Will retry on the next start.", e);
        }
    }
}

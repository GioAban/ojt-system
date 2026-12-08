package com.iodev.practicum.config;

import com.iodev.practicum.service.SemesterResetService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Batch 24: sa bawat start, ang naiwang RUNNING na reset (hal. naputol ng restart) ay INTERRUPTED. Iisang
 * transaction ang pagbura, kaya walang nabura sa ganitong reset; hindi na rin ito humaharang sa semester.
 */
@Component
public class SemesterResetStartup implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(SemesterResetStartup.class);
    private final SemesterResetService resets;

    public SemesterResetStartup(SemesterResetService resets) {
        this.resets = resets;
    }

    @Override
    public void run(ApplicationArguments args) {
        int n = resets.releaseInterrupted();
        if (n > 0) log.warn("Marked {} unfinished semester reset(s) as INTERRUPTED (nothing was deleted by them).", n);
    }
}

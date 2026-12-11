package com.iodev.practicum.service;

import com.iodev.practicum.model.PendingFileDeletion;
import com.iodev.practicum.repository.PendingFileDeletionRepository;
import com.iodev.practicum.storage.FileStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.sql.Timestamp;
import java.util.List;

/**
 * Batch 31: bawat oras, sinusubukang burahin ulit ang mga file sa pending_file_deletions. Maliit at puwedeng ulitin:
 * ang wala nang file ay itinuturing na tapos (deleteIfExists), hanggang 100 row bawat takbo, at isang linya lang sa
 * log kapag may ginawa. Walang bagong dependency (gamit ang @EnableScheduling ng BackgroundConfig).
 */
@Service
public class PendingFileCleanup {

    private static final Logger log = LoggerFactory.getLogger(PendingFileCleanup.class);
    static final int BATCH = 100;

    private final PendingFileDeletionRepository repository;
    private final FileStorageService storage;
    private final RequirementStorage requirementStorage;

    public PendingFileCleanup(PendingFileDeletionRepository repository, FileStorageService storage,
                              RequirementStorage requirementStorage) {
        this.repository = repository;
        this.storage = storage;
        this.requirementStorage = requirementStorage;
    }

    @Scheduled(initialDelay = 7 * 60_000, fixedDelay = 60 * 60_000)
    public void hourly() {
        try {
            run();
        } catch (RuntimeException e) {
            log.warn("Pending file cleanup failed: {}", e.toString());
        }
    }

    /** @return [nabura, naiwan] */
    @Transactional
    public int[] run() {
        return process(repository.findAllByOrderByIdAsc(PageRequest.of(0, BATCH)));
    }

    /** Batch 38: ang mismong pagbura ng mga row na ito (hiwalay para masubukan ng test ang sarili niyang mga row lang) */
    int[] process(List<PendingFileDeletion> rows) {
        if (rows.isEmpty()) return new int[] {0, 0};
        int done = 0;
        int left = 0;
        Timestamp now = new Timestamp(System.currentTimeMillis());
        for (PendingFileDeletion p : rows) {
            try {
                // Batch 38: ang student-photos/ (at submissions/) ay nasa RequirementStorage (S3), ang iba ay sa uploads/
                if (RequirementStorage.holds(p.getStoredPath())) requirementStorage.deleteStrict(p.getStoredPath());
                else storage.deleteStrict(p.getStoredPath());
                repository.delete(p);
                done++;
            } catch (IOException | RuntimeException e) {
                p.setAttempts(p.getAttempts() + 1);
                p.setLastAttemptAt(now);
                p.setError(PeriodMaterialService.shortError(e));
                left++;
            }
        }
        log.info("Pending file cleanup: {} deleted, {} still waiting.", done, left);
        return new int[] {done, left};
    }
}

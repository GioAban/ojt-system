package com.iodev.practicum.service;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.PendingFileDeletion;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentAccountEvent;
import com.iodev.practicum.repository.PendingFileDeletionRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Batch 38: ang opsyonal na profile photo ng student. Nasa RequirementStorage (S3, prefix student-photos/; o
 * STORAGE_LOCAL_DIR) at hindi kailanman may public o presigned na link: ini-stream ng app sa student mismo at sa
 * sariling coordinator lang. Ang pinapalitan o tinatanggal na file ay binubura PAGKATAPOS ng commit; kapag pumalya,
 * napupunta sa pending_file_deletions at susubukan ulit bawat oras (PendingFileCleanup).
 * Ang log at ang Account history ay may mga id lang (walang pangalan, email o file key).
 */
@Service
public class StudentPhotoService {

    private static final Logger log = LoggerFactory.getLogger(StudentPhotoService.class);
    static final String SOURCE = "student-photo";
    /** Bawat student: pag-upload at pag-alis, 10 bawat oras */
    public static final int PER_HOUR = 10;
    public static final String TOO_MANY = "You've changed your photo a lot in a short time. Try again later.";
    public static final String NO_STORAGE = "Photo storage isn't set up yet. Please tell your coordinator.";

    @PersistenceContext private EntityManager em;
    private final RequirementStorage storage;
    private final PendingFileDeletionRepository pending;
    private final AccountEvents accountEvents;
    private final RateLimiter limiter;
    private final TransactionTemplate tx;

    public StudentPhotoService(RequirementStorage storage, PendingFileDeletionRepository pending, AccountEvents accountEvents,
                               RateLimiter limiter, PlatformTransactionManager txm) {
        this.storage = storage;
        this.pending = pending;
        this.accountEvents = accountEvents;
        this.limiter = limiter;
        this.tx = new TransactionTemplate(txm);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Ang "version" para sa ?v= at ETag; null kapag walang photo */
    public static String version(Student s) {
        if (s == null || s.getPhotoKey() == null || s.getPhotoKey().isBlank() || s.getPhotoUpdatedAt() == null) return null;
        return Long.toString(s.getPhotoUpdatedAt().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), 36);
    }

    /** Ang student mismo ang nag-upload. @return ang bagong version */
    public String set(Long studentId, byte[] upload, String ip) {
        if (!limiter.allow("student-photo:" + studentId, PER_HOUR, 60 * 60_000L)) throw new ActionException(429, TOO_MANY);
        if (!storage.configured()) throw new ActionException(503, NO_STORAGE);
        byte[] jpeg = StudentPhotoImages.toProfileJpeg(upload);

        Long semesterId = tx.execute(st -> {
            Student s = em.find(Student.class, studentId);
            return s == null || s.getSemester() == null ? null : s.getSemester().getId();
        });
        String key = RequirementStorage.PHOTO_PREFIX + (semesterId == null ? "none" : semesterId) + "/" + studentId + "/"
                + UUID.randomUUID() + ".jpg";
        try (InputStream in = new ByteArrayInputStream(jpeg)) {
            storage.put(key, in, jpeg.length, "image/jpeg");
        } catch (IOException e) {
            throw new IllegalStateException("Couldn't store the photo.", e);
        }

        String[] old = new String[1];
        Student saved;
        try {
            saved = tx.execute(st -> {
                Student s = em.find(Student.class, studentId, LockModeType.PESSIMISTIC_WRITE);
                if (s == null) throw new ActionException(404, "Student account not found.");
                old[0] = s.getPhotoKey();
                s.setPhotoKey(key);
                s.setPhotoUpdatedAt(LocalDateTime.now());
                accountEvents.byStudent(s, StudentAccountEvent.PHOTO_SET, null, ip);
                return s;
            });
        } catch (RuntimeException e) {
            storage.delete(key); // hindi naitala: walang maiiwang file
            throw e;
        }
        log.info("Student photo set: student {}", studentId);
        deleteLater(old[0], semesterId);
        return version(saved);
    }

    /** Ang student mismo ang nag-alis. Walang photo = walang ginagawa. */
    public void removeOwn(Long studentId, String ip) {
        if (!limiter.allow("student-photo:" + studentId, PER_HOUR, 60 * 60_000L)) throw new ActionException(429, TOO_MANY);
        remove(studentId, null, ip);
    }

    /** Inaalis ng coordinator (hal. hindi angkop na photo). Hindi kailanman nag-a-upload para sa student. */
    public void removeByCoordinator(Long studentId, Coordinator by) {
        if (!limiter.allow("coordinator-photo-remove:" + by.getId(), 60, 60 * 60_000L)) {
            throw new ActionException(429, "You've removed a lot of photos in a short time. Try again later.");
        }
        remove(studentId, by, null);
    }

    private void remove(Long studentId, Coordinator by, String ip) {
        Long[] semesterId = new Long[1];
        String old = tx.execute(st -> {
            Student s = em.find(Student.class, studentId, LockModeType.PESSIMISTIC_WRITE);
            if (s == null) throw new ActionException(404, "Student account not found.");
            String key = s.getPhotoKey();
            if (key == null || key.isBlank()) return null;
            semesterId[0] = s.getSemester() == null ? null : s.getSemester().getId();
            s.setPhotoKey(null);
            s.setPhotoUpdatedAt(LocalDateTime.now());
            if (by == null) accountEvents.byStudent(s, StudentAccountEvent.PHOTO_REMOVED, null, ip);
            else accountEvents.byCoordinator(s, StudentAccountEvent.PHOTO_REMOVED_BY_COORDINATOR, by, null, null);
            return key;
        });
        if (old == null) return;
        if (by == null) log.info("Student photo removed: student {}", studentId);
        else log.info("Student photo removed: student {} by coordinator {}", studentId, by.getId());
        deleteLater(old, semesterId[0]);
    }

    /** Ang lumang file, pagkatapos ng commit; kapag pumalya, sa pending_file_deletions (susubukan ulit bawat oras) */
    private void deleteLater(String key, Long semesterId) {
        if (key == null || key.isBlank()) return;
        try {
            storage.deleteStrict(key);
        } catch (IOException | RuntimeException e) {
            PendingFileDeletion p = new PendingFileDeletion();
            p.setStoredPath(key);
            p.setSource(SOURCE);
            p.setSemesterId(semesterId);
            p.setError(PeriodMaterialService.shortError(e));
            pending.save(p);
            log.warn("Old student photo could not be deleted yet; it will be retried (pending {}).", p.getId());
        }
    }

    /** Ang naka-save na JPEG; null kapag wala */
    public byte[] read(Student s) {
        if (s.getPhotoKey() == null || s.getPhotoKey().isBlank()) return null;
        try (InputStream in = storage.open(s.getPhotoKey()).stream()) {
            return in.readAllBytes();
        } catch (IOException | RuntimeException e) {
            log.warn("Student photo could not be read: student {}", s.getId());
            return null;
        }
    }
}

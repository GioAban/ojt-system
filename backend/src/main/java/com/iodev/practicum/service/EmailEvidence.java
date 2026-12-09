package com.iodev.practicum.service;

import com.iodev.practicum.model.AppMigration;
import com.iodev.practicum.repository.AppMigrationRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Batch 16: isang beses, minamarkahang napatunayan (email_verified_at) ang email ng student KUNG may patunay lang:
 * (1) nag-register siya sa link at siya mismo ang nagbukas ng verification link (hindi ang mano-manong pag-verify ng
 * coordinator) gamit ang parehong email, o Google ang ginamit sa pag-register; (2) may naka-link na Google;
 * (3) pinalitan niya ang email gamit ang confirm link (Batch 11) at ito pa rin ang email niya.
 * Ang email na itinype ng coordinator (Add student, Create account, Edit) ay nananatiling hindi napatunayan.
 */
@Service
public class EmailEvidence {

    public static final String MIGRATION = "batch16-email-evidence";

    @PersistenceContext private EntityManager em;
    private final AppMigrationRepository migrations;

    public EmailEvidence(AppMigrationRepository migrations) {
        this.migrations = migrations;
    }

    /** Bilang ng minarkahan; -1 kapag nagawa na dati (hindi na inuulit) */
    @Transactional
    public int backfillOnce() {
        if (migrations.existsById(MIGRATION)) return -1;
        int n = em.createNativeQuery(SQL).executeUpdate();
        migrations.save(new AppMigration(MIGRATION, n + " student emails marked confirmed from evidence"));
        return n;
    }

    /**
     * Batch 34: sa live, utf8mb4_unicode_ci ang student_registrations at email_tokens (ginawa pagkatapos ng RDS dump)
     * pero utf8mb4_0900_ai_ci ang students, kaya error 1267 ang "=" ng dalawang column. May tahasang COLLATE sa
     * magkabilang panig: pareho ang resulta sa dati (0900_ai_ci rin ang dalawa sa local), anuman ang collation ng table.
     */
    static final String EMAIL_COLLATION = " COLLATE utf8mb4_0900_ai_ci";

    /** Ang mismong SQL (nasa deploy checklist din) */
    public static final String SQL =
            "UPDATE students s SET s.email_verified_at = COALESCE(s.registered_at, s.created_at, NOW()) "
            + "WHERE s.email_verified_at IS NULL AND s.email IS NOT NULL AND TRIM(s.email) <> '' AND ("
            + " s.google_sub IS NOT NULL"
            + " OR EXISTS (SELECT 1 FROM student_registrations r WHERE r.student_id = s.id AND r.status = 'VERIFIED'"
            + "   AND LOWER(TRIM(r.email))" + EMAIL_COLLATION + " = LOWER(TRIM(s.email))" + EMAIL_COLLATION
            + "   AND ((r.email_verified_at IS NOT NULL AND r.manually_verified_at IS NULL) OR r.auth_provider = 'GOOGLE'))"
            + " OR EXISTS (SELECT 1 FROM email_tokens t WHERE t.subject_type = 'STUDENT' AND t.subject_id = s.id"
            + "   AND t.purpose = 'CHANGE_EMAIL' AND t.used_at IS NOT NULL"
            + "   AND LOWER(TRIM(t.email))" + EMAIL_COLLATION + " = LOWER(TRIM(s.email))" + EMAIL_COLLATION + "))";
}

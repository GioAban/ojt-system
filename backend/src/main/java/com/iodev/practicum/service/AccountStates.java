package com.iodev.practicum.service;

import com.iodev.practicum.model.Student;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Batch 14: ang account state ng student (NOT_REGISTERED o REGISTERED).
 * Ang backfill ay para lang sa row na wala pang state (NULL), gamit ang mismong tuntunin ng "may account" bago ang
 * Batch 14: may email = REGISTERED, wala = NOT_REGISTERED. Walang ibang column na ginagalaw; idempotent.
 * Walang mawawalan ng access: ang student na walang email ay hindi makaka-login kahit noon pa (email, Student ID at
 * reset ay pare-parehong nangangailangan ng email).
 */
@Service
public class AccountStates {

    public record BackfillResult(int registered, int notRegistered) {}

    @PersistenceContext private EntityManager em;

    @Transactional
    public BackfillResult backfill() {
        int registered = em.createNativeQuery(
                "UPDATE students SET account_state = :s WHERE account_state IS NULL "
                        + "AND email IS NOT NULL AND TRIM(email) <> ''")
                .setParameter("s", Student.REGISTERED).executeUpdate();
        int notRegistered = em.createNativeQuery(
                "UPDATE students SET account_state = :s WHERE account_state IS NULL "
                        + "AND (email IS NULL OR TRIM(email) = '')")
                .setParameter("s", Student.NOT_REGISTERED).executeUpdate();
        return new BackfillResult(registered, notRegistered);
    }
}

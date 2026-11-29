package com.iodev.practicum.service;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ang 7-araw na paglilinis: hindi binubura ang naghihintay ng coordinator na mano-mano ang pag-verify, at binibigyan
 * ng bagong 7 araw ang kakalipat lang sa email. Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class RegistrationCleanupTest {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentRegistrationRepository registrations;

    @Test
    void cleanupSkipsManualModeAndGivesASwitchSevenFreshDays() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Cleanup Test " + t.tag);
        Coordinator email = t.coordinator("email");
        Coordinator manual = t.coordinator("manual");
        manual.setRegistrationVerification(Coordinator.VERIFY_MANUAL);
        Coordinator switched = t.coordinator("switched");
        switched.setRegistrationVerificationChangedAt(LocalDateTime.now().minusDays(2)); // bumalik sa email 2 araw na

        StudentRegistration oldEmail = t.registration(email, sem, StudentRegistration.EMAIL_PENDING);
        StudentRegistration newEmail = t.registration(email, sem, StudentRegistration.EMAIL_PENDING);
        StudentRegistration oldManual = t.registration(manual, sem, StudentRegistration.EMAIL_PENDING);
        StudentRegistration oldSwitched = t.registration(switched, sem, StudentRegistration.EMAIL_PENDING);
        StudentRegistration oldPending = t.registration(email, sem, StudentRegistration.PENDING);
        t.age(oldEmail, 10);
        t.age(oldManual, 30);
        t.age(oldSwitched, 10);
        t.age(oldPending, 10);
        em.flush();
        em.clear();

        registrations.deleteUnverifiedBefore(LocalDateTime.now().minusDays(7));
        em.clear();

        assertFalse(registrations.existsById(oldEmail.getId()), "old unverified (email mode) is removed");
        assertTrue(registrations.existsById(newEmail.getId()), "recent one stays");
        assertTrue(registrations.existsById(oldManual.getId()), "manual mode is never auto-deleted");
        assertTrue(registrations.existsById(oldSwitched.getId()), "a switch back to email gives 7 fresh days");
        assertTrue(registrations.existsById(oldPending.getId()), "verified email (Needs approval) is not touched");
    }
}

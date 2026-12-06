package com.iodev.practicum.service;

import com.iodev.practicum.controller.EnrollmentRetiredController;
import com.iodev.practicum.model.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 16: ang naiwang self-registration sa araw ng deploy: naghihintay → Not registered na record (o naiiwan ang
 * record na iuugnay), REJECTED + retired_at, sarado ang link, may abiso, ligtas ulitin; /api/enroll/** = 410.
 */
@SpringBootTest
@Transactional
class Batch16RetirementTest {

    @PersistenceContext private EntityManager em;
    @Autowired private RegistrationRetirement retirement;
    @Autowired private EnrollmentRetiredController retired;

    @Test
    void waitingRegistrationsBecomeRecordsAndNothingIsDeleted() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Ret " + t.tag);
        Coordinator c = t.coordinator("ret");
        Coordinator other = t.coordinator("ret-o");

        StudentRegistration waiting = t.registration(c, sem, StudentRegistration.EMAIL_PENDING);
        StudentRegistration approval = t.registration(c, sem, StudentRegistration.PENDING);
        // Kinuha na ng iba ang email: walang email ang record
        String taken = approval.getEmail();
        t.student(other, sem, "RET-X-" + t.tag, "For Approval", null).setEmail(taken);
        // May record na sa parehong Student ID sa semester: laktaw
        StudentRegistration duplicate = t.registration(c, sem, StudentRegistration.PENDING);
        t.student(c, sem, duplicate.getStudentNumber(), "For Approval", null);
        // May record na iuugnay: naiiwan ang record
        Student linkedRecord = t.student(c, sem, "RET-L-" + t.tag, "For Approval", null);
        StudentRegistration linking = t.registration(c, sem, StudentRegistration.PENDING);
        linking.setLinkStudentId(linkedRecord.getId());
        // Kasaysayan: hindi ginagalaw
        StudentRegistration verified = t.registration(c, sem, StudentRegistration.VERIFIED);

        EnrollmentLink link = new EnrollmentLink();
        link.setCoordinator(c);
        link.setSemester(sem);
        link.setToken("ret-" + UUID.randomUUID());
        link.setOpen(true);
        link.setDueDate(LocalDate.now().plusDays(10));
        em.persist(link);
        em.flush();
        long before = count("select count(r) from StudentRegistration r");

        RegistrationRetirement.Outcome out = retirement.run();
        assertTrue(out.records() >= 2 && out.linked() >= 1 && out.skipped() >= 1 && out.linksClosed() >= 1, out.toString());
        em.flush();
        em.clear();

        Student fromWaiting = only(waiting.getStudentNumber(), sem);
        assertEquals(Student.NOT_REGISTERED, fromWaiting.getAccountState());
        assertEquals(Student.SOURCE_REGISTRATION, fromWaiting.getRecordSource());
        assertEquals(waiting.getEmail(), fromWaiting.getEmail());
        assertFalse(Boolean.TRUE.equals(fromWaiting.getMustChangePassword()), "no temporary password from a registration");
        assertNull(only(approval.getStudentNumber(), sem).getEmail(), "email only when the one-email rule allows it");
        assertEquals(1, em.createQuery("select count(s) from Student s where s.studentNumber = :n and s.semester.id = :s", Long.class)
                .setParameter("n", duplicate.getStudentNumber()).setParameter("s", sem.getId()).getSingleResult());

        for (StudentRegistration r : List.of(waiting, approval, duplicate, linking)) {
            StudentRegistration now = em.find(StudentRegistration.class, r.getId());
            assertEquals(StudentRegistration.REJECTED, now.getStatus(), "no new status value: rollback stays safe");
            assertNotNull(now.getRetiredAt());
        }
        assertEquals(linkedRecord.getId(), em.find(StudentRegistration.class, linking.getId()).getStudentId());
        assertEquals(StudentRegistration.VERIFIED, em.find(StudentRegistration.class, verified.getId()).getStatus());
        assertNull(em.find(StudentRegistration.class, verified.getId()).getRetiredAt());
        assertFalse(em.find(EnrollmentLink.class, link.getId()).isOpen());
        assertEquals(before, count("select count(r) from StudentRegistration r"), "nothing deleted");

        // Abiso: ang bilang at ang susunod na gagawin
        CoordinatorNotification n = em.createQuery("select n from CoordinatorNotification n where n.coordinatorId = :c "
                        + "and n.type = 'REGISTRATION_RETIRED'", CoordinatorNotification.class)
                .setParameter("c", c.getId()).getSingleResult();
        assertTrue(n.getMessage().startsWith("2 people who registered with your link are now Not registered records in Students."),
                n.getMessage());
        assertTrue(n.getMessage().contains("Give login") && n.getMessage().contains("Reset password"));

        // Ligtas ulitin: walang bagong record
        long students = count("select count(s) from Student s");
        retirement.run();
        em.flush();
        assertEquals(students, count("select count(s) from Student s"));
    }

    @Test
    void oldRegistrationCallsGetA410() {
        var res = retired.gone();
        assertEquals(410, res.getStatusCode().value());
        assertTrue(res.getBody().startsWith("Registration is now done by your coordinator."));
    }

    private long count(String jpql) {
        return em.createQuery(jpql, Long.class).getSingleResult();
    }

    private Student only(String number, Semester sem) {
        return em.createQuery("select s from Student s where s.studentNumber = :n and s.semester.id = :s", Student.class)
                .setParameter("n", number).setParameter("s", sem.getId()).getSingleResult();
    }
}

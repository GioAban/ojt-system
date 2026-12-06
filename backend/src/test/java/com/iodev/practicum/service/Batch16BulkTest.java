package com.iodev.practicum.service;

import com.iodev.practicum.controller.StudentBulkController;
import com.iodev.practicum.dto.StudentManagementDtos;
import com.iodev.practicum.model.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Batch 16: bulk sa Students list: bawat id ay may sagot, hindi pinapangalanan ang student ng iba, hanggang 500. */
@SpringBootTest
@Transactional
class Batch16BulkTest {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentBulkController bulk;

    private static Authentication as(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    private static StudentManagementDtos.BulkRequest ids(Long... ids) {
        return new StudentManagementDtos.BulkRequest(List.of(ids), null, null, null, null);
    }

    private StudentManagementDtos.BulkResult run(String action, StudentManagementDtos.BulkRequest r, Coordinator c) {
        ResponseEntity<?> res = bulk.bulk(action, r, as(c));
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        return (StudentManagementDtos.BulkResult) res.getBody();
    }

    private static StudentManagementDtos.BulkItem item(StudentManagementDtos.BulkResult r, Long id) {
        return r.results().stream().filter(i -> id.equals(i.id())).findFirst().orElseThrow();
    }

    @Test
    void everyIdGetsAnAnswerAndAnotherCoordinatorsStudentIsNeverNamed() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Bulk " + t.tag);
        Coordinator mine = t.coordinator("bulk-a");
        Coordinator other = t.coordinator("bulk-b");
        Student a = t.student(mine, sem, "16B-A-" + t.tag, "For Approval", null);
        Student b = t.student(mine, sem, "16B-B-" + t.tag, "For Approval", null);
        Student theirs = t.student(other, sem, "16B-X-" + t.tag, "For Approval", null);
        em.flush();

        StudentManagementDtos.BulkResult first = run("disable", new StudentManagementDtos.BulkRequest(List.of(a.getId(), theirs.getId()), "Left the class", null, null, null), mine);
        assertEquals(1, first.done());
        assertEquals(Student.DISABLED, item(first, a.getId()).status());
        StudentManagementDtos.BulkItem foreign = item(first, theirs.getId());
        assertFalse(foreign.ok());
        assertNull(foreign.name(), "never the other coordinator's student name");
        assertEquals("Not your student.", foreign.reason());
        em.flush();
        em.refresh(theirs);
        assertNull(theirs.getDisabledAt());

        // Ang naka-disable na ay Skipped, hindi error; ang iba ay nagagawa pa rin
        StudentManagementDtos.BulkResult again = run("disable", ids(a.getId(), b.getId()), mine);
        assertEquals(1, again.done());
        assertEquals("Skipped: already disabled.", item(again, a.getId()).reason());
        assertTrue(item(again, b.getId()).ok());
        assertTrue(again.problems().isEmpty(), "a skip is not a problem");

        // Iisang bulkId sa parehong batch
        List<?> bulkIds = em.createQuery("select distinct e.bulkId from StudentAccountEvent e where e.studentId in :ids and e.type = 'DISABLED'")
                .setParameter("ids", List.of(a.getId(), b.getId())).getResultList();
        assertEquals(2, bulkIds.size(), "one bulk id per run (two runs)");

        StudentManagementDtos.BulkResult enabled = run("enable", ids(a.getId(), b.getId()), mine);
        assertEquals(2, enabled.done());
    }

    @Test
    void changeFieldsUsesTheSameChecksAsEdit() {
        TestData t = new TestData(em);
        Semester sem = t.semester("BulkF " + t.tag);
        Coordinator mine = t.coordinator("bulk-f");
        Student a = t.student(mine, sem, "16B-F-" + t.tag, "For Approval", null);
        em.flush();

        StudentManagementDtos.BulkResult r = run("fields", new StudentManagementDtos.BulkRequest(List.of(a.getId()), null, "bsit", "c223-c224", "4th Year"), mine);
        assertEquals(1, r.done());
        em.flush();
        em.refresh(a);
        assertEquals("BSIT", a.getSubjectCode(), "Course code upper-cased");
        assertEquals("C223-C224", a.getOjtSubjectCode(), "Subject code upper-cased");

        StudentManagementDtos.BulkResult same = run("fields", new StudentManagementDtos.BulkRequest(List.of(a.getId()), null, "BSIT", "C223-C224", null), mine);
        assertEquals("Skipped: already the same.", item(same, a.getId()).reason());

        ResponseEntity<?> empty = bulk.bulk("fields", new StudentManagementDtos.BulkRequest(List.of(a.getId()), null, " ", null, null), as(mine));
        assertEquals(400, empty.getStatusCode().value());
        ResponseEntity<?> badSubject = bulk.bulk("fields", new StudentManagementDtos.BulkRequest(List.of(a.getId()), null, null, "C223#", null), as(mine));
        assertEquals(400, badSubject.getStatusCode().value());
        ResponseEntity<?> badCourse = bulk.bulk("fields", new StudentManagementDtos.BulkRequest(List.of(a.getId()), null, "BS*IT", null, null), as(mine));
        assertEquals(400, badCourse.getStatusCode().value());
    }

    @Test
    void onlyTheFirst500AreProcessed() {
        TestData t = new TestData(em);
        Coordinator mine = t.coordinator("bulk-cap");
        List<Long> many = new ArrayList<>();
        for (long i = 1; i <= StudentBulkController.MAX + 1; i++) many.add(-i);
        StudentManagementDtos.BulkResult r = run("enable", new StudentManagementDtos.BulkRequest(many, null, null, null, null), mine);
        assertEquals(StudentBulkController.MAX + 1, r.results().size());
        assertEquals("Student not found.", item(r, -1L).reason());
        assertEquals("Not processed (max 500 at a time). Run it again for the rest.",
                item(r, -(long) (StudentBulkController.MAX + 1)).reason());
        assertEquals(0, r.done());
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.config.CompanyHistoryBackfill;
import com.iodev.practicum.model.*;
import com.iodev.practicum.repository.StudentDepartmentHistoryRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Kasaysayan ng company: hindi pinapalitan ang luma, may kung sino at bakit, at ang backfill ay hindi nag-iimbento ng
 * petsa (may tandang "hindi alam" kapag walang deployed_at). Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class CompanyHistoryTest {

    @PersistenceContext private EntityManager em;
    @Autowired private PlacementService placement;
    @Autowired private PlacementHistory placementHistory;
    @Autowired private StudentDepartmentHistoryRepository history;
    @Autowired private CompanyHistoryService companyHistory;
    @Autowired private CompanyHistoryBackfill backfill;

    @Test
    void transferKeepsTheOldPeriodWithWhoAndWhy() {
        TestData t = new TestData(em);
        Semester sem = t.semester("History Test " + t.tag);
        Coordinator c = t.coordinator("hist");
        Department first = t.department(t.company(c, sem, "First Co " + t.tag), "IT");
        Department second = t.department(t.company(c, sem, "Second Co " + t.tag), "HR");
        Student s = t.student(c, sem, "H-" + t.tag, "Approved", null);
        em.flush();

        placement.assign(c, s, first.getId(), PlacementHistory.ASSIGN, null);
        placement.assign(c, s, second.getId(), PlacementHistory.ASSIGN, "  Company closed   the IT office ");
        em.flush();

        List<StudentDepartmentHistory> rows = history.findByStudentIdOrderByStartedAtDescIdDesc(s.getId());
        assertEquals(2, rows.size());
        StudentDepartmentHistory now = rows.get(0), before = rows.get(1);
        assertNull(now.getEndedAt());
        assertEquals("Second Co " + t.tag, now.getCompanyName());
        assertEquals("Company closed the IT office", now.getReason());
        assertEquals(c.getUser().getId(), now.getChangedByUserId());
        assertEquals("transferred", now.getType());
        assertNotNull(before.getEndedAt());
        assertEquals(PlacementHistory.TRANSFERRED, before.getEndReason());
        assertEquals("First Co " + t.tag, before.getCompanyName());

        // Ang read side: pinakabago ang una, may pangalan ng gumawa
        List<CompanyHistoryService.Period> periods = companyHistory.history(s.getId());
        assertEquals("Second Co " + t.tag, periods.getFirst().company());
        assertEquals("Coordinator hist", periods.getFirst().changedBy());
        assertFalse(periods.getFirst().startEstimated());

        // Pag-alis ng company at pagtapos
        placementHistory.end(s, new Timestamp(System.currentTimeMillis()), PlacementHistory.UNASSIGNED);
        em.flush();
        assertTrue(history.findByStudentIdAndEndedAtIsNull(s.getId()).isEmpty());
    }

    @Test
    void reasonLongerThan300IsRefused() {
        assertThrows(ActionException.class, () -> PlacementHistory.cleanReason("x".repeat(301)));
        assertNull(PlacementHistory.cleanReason("   "));
    }

    @Test
    void backfillNeverInventsDates() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Backfill Test " + t.tag);
        Coordinator c = t.coordinator("bf");
        Department dept = t.department(t.company(c, sem, "Backfill Co " + t.tag), "IT");
        Department other = t.department(t.company(c, sem, "Old Co " + t.tag), "IT");

        Student unknown = t.student(c, sem, "B1-" + t.tag, "Deployed", dept);          // walang deployed_at
        Student known = t.student(c, sem, "B2-" + t.tag, "Deployed", dept);
        LocalDateTime deployed = LocalDateTime.of(2026, 3, 2, 8, 0);
        known.setDeployedAt(deployed);
        Student done = t.student(c, sem, "B3-" + t.tag, "Completed", dept);
        done.setDeployedAt(deployed);
        done.setCompletedDate("2026-05-30");
        // Naiwan ng dating "Accept & deploy": bukas na row ng ibang department
        Student stale = t.student(c, sem, "B4-" + t.tag, "Deployed", dept);
        stale.setDeployedAt(deployed);
        em.flush();
        StudentDepartmentHistory old = new StudentDepartmentHistory();
        old.setStudent(stale);
        old.setDepartment(other);
        old.setStartedAt(Timestamp.valueOf(LocalDateTime.of(2026, 2, 1, 8, 0)));
        em.persist(old);
        em.flush();

        backfill.backfill();
        em.flush();
        em.clear();

        StudentDepartmentHistory u = only(unknown);
        assertTrue(u.isStartEstimated(), "unknown start is flagged");
        assertEquals("backfill", u.getSource());
        assertNull(u.getChangedByUserId());
        assertNull(u.getReason());
        assertEquals("Backfill Co " + t.tag, u.getCompanyName());

        StudentDepartmentHistory k = only(known);
        assertFalse(k.isStartEstimated());
        assertEquals(deployed, k.getStartedAt().toLocalDateTime());
        assertNull(k.getEndedAt());

        StudentDepartmentHistory d = only(done);
        assertEquals(LocalDate.of(2026, 5, 30), d.getEndedAt().toLocalDateTime().toLocalDate());
        assertEquals(PlacementHistory.COMPLETED, d.getEndReason());

        List<StudentDepartmentHistory> staleRows = history.findByStudentIdOrderByStartedAtDescIdDesc(stale.getId());
        assertEquals(2, staleRows.size());
        assertNull(staleRows.get(0).getEndedAt());
        assertEquals(deployed, staleRows.get(1).getEndedAt().toLocalDateTime()); // isinara sa alam na petsa ng deploy
        assertEquals(PlacementHistory.TRANSFERRED, staleRows.get(1).getEndReason());

        // Idempotent: walang bagong row sa pangalawang takbo
        int[] again = backfill.backfill();
        assertEquals(0, again[1]);
        assertEquals(0, again[2]);
    }

    private StudentDepartmentHistory only(Student s) {
        List<StudentDepartmentHistory> rows = history.findByStudentIdOrderByStartedAtDescIdDesc(s.getId());
        assertEquals(1, rows.size());
        return rows.getFirst();
    }
}

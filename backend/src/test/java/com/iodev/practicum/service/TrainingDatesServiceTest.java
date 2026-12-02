package com.iodev.practicum.service;

import com.iodev.practicum.controller.BulkController;
import com.iodev.practicum.controller.CompanyInfoController;
import com.iodev.practicum.controller.CoordinatorStudentController;
import com.iodev.practicum.controller.DtrTrackingController;
import com.iodev.practicum.dto.CompanyInfoDtos.CompanyInfoEdit;
import com.iodev.practicum.model.*;
import com.iodev.practicum.repository.PlacementDateChangeRepository;
import com.iodev.practicum.repository.StudentDepartmentHistoryRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 11: iisang sumusulat ng petsa ng training. end >= start, kopya sa kasalukuyang panahon ng kasaysayan,
 * talaan sa placement_date_changes, at lahat ng endpoint ay dumadaan dito. Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class TrainingDatesServiceTest {

    @PersistenceContext private EntityManager em;
    @Autowired private TrainingDatesService trainingDates;
    @Autowired private PlacementService placement;
    @Autowired private StudentDepartmentHistoryRepository history;
    @Autowired private PlacementDateChangeRepository changes;
    @Autowired private CoordinatorStudentController studentController;
    @Autowired private CompanyInfoController companyInfoController;
    @Autowired private DtrTrackingController dtrController;
    @Autowired private BulkController bulk;

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    @Test
    void endBeforeStartIsRejectedAndNothingIsWritten() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Dates " + t.tag);
        Coordinator c = t.coordinator("dat");
        Student s = t.student(c, sem, "DT-" + t.tag, "Approved", null);
        em.flush();

        ActionException e = assertThrows(ActionException.class,
                () -> trainingDates.checkPeriod(c, s, "2026-03-10", "2026-03-01", null));
        assertEquals(400, e.getStatus());
        assertEquals(TrainingDatesService.END_BEFORE_START, e.getMessage());
        assertNull(s.getStartTrainingDate());
        assertTrue(changes.findByStudentIdOrderByIdDesc(s.getId()).isEmpty());

        // Sa pamamagitan ng endpoint ng Tracking
        var res = studentController.updateTrainingPeriod(s.getId(),
                new CoordinatorStudentController.TrainingPeriodRequest("2026-03-10", "2026-03-01", null), auth(c));
        assertEquals(400, res.getStatusCode().value());
    }

    @Test
    void currentPeriodGetsTheDatesAndOldPeriodsAreNotTouched() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Snapshot " + t.tag);
        Coordinator c = t.coordinator("snp");
        Department first = t.department(t.company(c, sem, "First " + t.tag), "IT");
        Department second = t.department(t.company(c, sem, "Second " + t.tag), "HR");
        Student s = t.student(c, sem, "SN-" + t.tag, "Approved", null);
        em.flush();

        placement.assign(c, s, first.getId(), PlacementHistory.ASSIGN, null);
        em.flush();
        trainingDates.checkPeriod(c, s, "2026-02-03", "2026-04-30", "Started late").run();
        em.flush();
        placement.assign(c, s, second.getId(), PlacementHistory.ASSIGN, "Transfer");
        em.flush();
        trainingDates.checkPeriod(c, s, "2026-05-04", "2026-06-30", null).run();
        em.flush();

        List<StudentDepartmentHistory> rows = history.findByStudentIdOrderByStartedAtDescIdDesc(s.getId());
        StudentDepartmentHistory now = rows.get(0), before = rows.get(1);
        assertEquals(LocalDate.of(2026, 5, 4), now.getTrainingStart());
        assertEquals(LocalDate.of(2026, 6, 30), now.getTrainingEnd());
        // Hindi binago ang saradong panahon
        assertEquals(LocalDate.of(2026, 2, 3), before.getTrainingStart());
        assertEquals(LocalDate.of(2026, 4, 30), before.getTrainingEnd());

        List<PlacementDateChange> log = changes.findByStudentIdOrderByIdDesc(s.getId());
        assertEquals(4, log.size());
        PlacementDateChange firstStart = log.get(log.size() - 1);
        assertEquals(PlacementDateChange.START, firstStart.getField());
        assertNull(firstStart.getOldValue());
        assertEquals("2026-02-03", firstStart.getNewValue());
        assertEquals("Started late", firstStart.getReason());
        assertEquals(before.getId(), firstStart.getHistoryId());
        assertEquals(c.getUser().getId(), firstStart.getChangedByUserId());
    }

    @Test
    void unchangedDatesWriteNothing() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Same " + t.tag);
        Coordinator c = t.coordinator("sam");
        Student s = t.student(c, sem, "SM-" + t.tag, "Approved", null);
        s.setStartTrainingDate("2026-02-03 00:00:00");
        em.flush();
        assertTrue(trainingDates.checkStart(c, s, "2026-02-03", null).unchanged());
    }

    /** Lahat ng endpoint na nagtatakda ng simula ay may talaan (iisang service) at sumusunod sa end >= start */
    @Test
    void everyEndpointGoesThroughTheService() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Writers " + t.tag);
        Coordinator c = t.coordinator("wrt");
        Department d = t.department(t.company(c, sem, "Writers Co " + t.tag), "IT");
        Student s = t.student(c, sem, "WR-" + t.tag, "Deployed", d);
        s.setEndTrainingDate(LocalDate.of(2026, 3, 31));
        em.flush();

        // Company info (start date)
        assertEquals(200, companyInfoController.editStartDate(s.getId(), new CompanyInfoEdit(null, "2026-02-01"), auth(c))
                .getStatusCode().value());
        // DTR panel (start date)
        assertEquals(200, dtrController.setStartDate(
                new com.iodev.practicum.dto.SectionTrackingDtos.DtrStartDateRequest(s.getId(), "2026-02-02"), auth(c)).getStatusCode().value());
        // Bulk (start date)
        bulk.startDate(new BulkController.BulkStartDateRequest(List.of(s.getId()), "2026-02-04"), auth(c));
        assertEquals("2026-02-04", s.getStartTrainingDate());
        // Tracking (period)
        assertEquals(200, studentController.updateTrainingPeriod(s.getId(),
                new CoordinatorStudentController.TrainingPeriodRequest("2026-02-05", "2026-03-31", null), auth(c))
                .getStatusCode().value());
        em.flush();
        assertEquals(4, changes.findByStudentIdOrderByIdDesc(s.getId()).size());

        // Pagkatapos ng katapusan: tinatanggihan sa lahat
        assertEquals(400, companyInfoController.editStartDate(s.getId(), new CompanyInfoEdit(null, "2026-04-15"), auth(c))
                .getStatusCode().value());
        assertEquals(400, dtrController.setStartDate(
                new com.iodev.practicum.dto.SectionTrackingDtos.DtrStartDateRequest(s.getId(), "2026-04-15"), auth(c)).getStatusCode().value());
        bulk.startDate(new BulkController.BulkStartDateRequest(List.of(s.getId()), "2026-04-15"), auth(c));
        assertEquals("2026-02-05", s.getStartTrainingDate());
    }

    @Test
    void anotherCoordinatorCantChangeDates() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Foreign " + t.tag);
        Coordinator mine = t.coordinator("fm");
        Coordinator theirs = t.coordinator("ft");
        Student s = t.student(theirs, sem, "FR-" + t.tag, "Approved", null);
        em.flush();
        assertEquals(403, studentController.updateTrainingPeriod(s.getId(),
                new CoordinatorStudentController.TrainingPeriodRequest("2026-02-05", null, null), auth(mine))
                .getStatusCode().value());
        assertNull(s.getStartTrainingDate());
    }
}

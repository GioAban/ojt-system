package com.iodev.practicum.service;

import com.iodev.practicum.controller.CoordinatorDashboardController;
import com.iodev.practicum.controller.ProgramController;
import com.iodev.practicum.controller.RequiredHoursController;
import com.iodev.practicum.dto.AnalyticsDtos.Kpis;
import com.iodev.practicum.dto.DashboardDtos.Dashboard;
import com.iodev.practicum.dto.ProgramRequest;
import com.iodev.practicum.model.*;
import com.iodev.practicum.repository.RequiredHoursChangeRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 13: required hours mula sa program ng coordinator. Bagong student, backfill na hindi pinapalitan ang may
 * halaga, pagbabago ng program na ang sumusunod lang sa program ang nagbabago, custom at reset ng coordinator (isa
 * at marami), saklaw, tala, at na pareho pa rin ang Dashboard at Analytics. Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class RequiredHoursServiceTest {

    @PersistenceContext private EntityManager em;
    @Autowired private RequiredHoursService service;
    @Autowired private RequiredHoursController controller;
    @Autowired private ProgramController programs;
    @Autowired private RegistrationService registrations;
    @Autowired private RequiredHoursChangeRepository changes;
    @Autowired private CoordinatorDashboardController dashboard;
    @Autowired private AnalyticsService analytics;

    private static final BigDecimal H300 = new BigDecimal("300.00");

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    private static Authentication director() {
        return new UsernamePasswordAuthenticationToken("dir@test.local", null, List.of());
    }

    private TestData data() {
        TestData t = new TestData(em);
        t.program.setTrainingDuration(H300);
        em.flush();
        return t;
    }

    private Student fresh(Student s) {
        em.flush();
        em.refresh(s);
        return s;
    }

    private static void same(String expected, BigDecimal actual) {
        assertNotNull(actual);
        assertEquals(0, new BigDecimal(expected).compareTo(actual), "expected " + expected + " but was " + actual);
    }

    @Test
    void newStudentGetsTheProgramHoursFromRegistration() {
        TestData t = data();
        Semester sem = t.semester("New " + t.tag);
        Coordinator c = t.coordinator("new");
        StudentRegistration r = t.registration(c, sem, StudentRegistration.PENDING);
        Student s = registrations.createAccount(r);
        same("300", s.getTrainingDuration());
        assertEquals("program", s.getTrainingDurationSource());

        // Walang required hours ang program: walang inimbentong halaga
        t.program.setTrainingDuration(null);
        Student none = new Student();
        none.setCoordinator(c);
        service.applyProgramDefault(none);
        assertNull(none.getTrainingDuration());
        assertNull(none.getTrainingDurationSource());
    }

    @Test
    void backfillFillsOnlyEmptyValuesAndNeverChangesAnEnteredOne() {
        TestData t = data();
        Semester sem = t.semester("Fill " + t.tag);
        Coordinator c = t.coordinator("fil");
        Department d = t.department(t.company(c, sem, "Alpha " + t.tag), "IT");
        Student empty = t.student(c, sem, "F1-" + t.tag, "Deployed", d);
        empty.setTrainingDuration(null);
        Student equal = t.student(c, sem, "F2-" + t.tag, "Deployed", d);
        equal.setTrainingDuration(H300);
        Student entered = t.student(c, sem, "F3-" + t.tag, "Deployed", d);   // 486 (TestData)
        Student marked = t.student(c, sem, "F4-" + t.tag, "Deployed", d);
        marked.setTrainingDuration(new BigDecimal("250"));
        marked.setTrainingDurationSource("program");                          // may source na: hindi ginagalaw
        em.flush();

        service.backfill();

        same("300", fresh(empty).getTrainingDuration());
        assertEquals("program", empty.getTrainingDurationSource());
        same("300", fresh(equal).getTrainingDuration());
        assertEquals("program", equal.getTrainingDurationSource());
        same("486", fresh(entered).getTrainingDuration());
        assertEquals("custom", entered.getTrainingDurationSource());
        same("250", fresh(marked).getTrainingDuration());
        assertEquals("program", marked.getTrainingDurationSource());

        // Idempotent: walang nagbabago sa ikalawang takbo para sa mga ito
        service.backfill();
        same("486", fresh(entered).getTrainingDuration());
    }

    @Test
    void programChangeUpdatesOnlyStudentsWhoFollowTheProgramInSemestersNotArchived() {
        TestData t = data();
        Semester sem = t.semester("Prog " + t.tag);
        Semester old = t.semester("Old " + t.tag);
        old.setIsArchived(true);
        Coordinator c = t.coordinator("prg");
        Coordinator other = t.coordinator("pr2");          // parehong program, ibang coordinator
        Department d = t.department(t.company(c, sem, "Alpha " + t.tag), "IT");
        Student follows = t.student(c, sem, "G1-" + t.tag, "Deployed", d);
        follows.setTrainingDuration(H300);
        follows.setTrainingDurationSource("program");
        Student custom = t.student(c, sem, "G2-" + t.tag, "Deployed", d);
        custom.setTrainingDurationSource("custom");                             // 486
        Student pastSemester = t.student(c, old, "G3-" + t.tag, "Completed", null);
        pastSemester.setTrainingDuration(H300);
        pastSemester.setTrainingDurationSource("program");
        Student otherCoordinator = t.student(other, sem, "G4-" + t.tag, "Deployed", null);
        otherCoordinator.setTrainingDuration(H300);
        otherCoordinator.setTrainingDurationSource("program");
        em.flush();

        Map<String, Object> body = new HashMap<>();
        body.put("hours", 320);
        RequiredHoursService.Impact impact =
                (RequiredHoursService.Impact) programs.requiredHoursImpact(t.program.getId(), body).getBody();
        assertNotNull(impact);
        assertEquals(2, impact.students());        // follows + otherCoordinator (hindi ang naka-archive)
        assertEquals(1, impact.custom());
        assertEquals(2, impact.coordinators());

        ProgramRequest req = new ProgramRequest();
        req.setCollegeId(t.program.getCollege().getId());
        req.setName(t.program.getName());
        req.setAbbreviation(t.program.getAbbreviation());
        req.setProgramHead(t.program.getProgramHead());
        req.setTrainingDuration(new BigDecimal("320"));
        assertEquals(200, programs.update(t.program.getId(), req, director()).getStatusCode().value());

        same("320", fresh(follows).getTrainingDuration());
        same("320", fresh(otherCoordinator).getTrainingDuration());
        same("486", fresh(custom).getTrainingDuration());
        same("300", fresh(pastSemester).getTrainingDuration());

        RequiredHoursChange log = changes.findFirstByProgramIdAndKindOrderByIdDesc(t.program.getId(), "program").orElseThrow();
        same("300", log.getOldHours());
        same("320", log.getNewHours());
        assertEquals(2, log.getStudentsUpdated());
        assertEquals("dir@test.local", log.getChangedByEmail());
    }

    @Test
    void coordinatorSetsCustomHoursForOwnStudentsOnlyAndCanResetThem() {
        TestData t = data();
        Semester sem = t.semester("Cust " + t.tag);
        Coordinator c = t.coordinator("cus");
        Coordinator other = t.coordinator("cu2");
        Student mine = t.student(c, sem, "C1-" + t.tag, "Deployed", null);
        mine.setTrainingDuration(H300);
        mine.setTrainingDurationSource("program");
        Student mine2 = t.student(c, sem, "C2-" + t.tag, "Deployed", null);
        Student theirs = t.student(other, sem, "C3-" + t.tag, "Deployed", null);
        em.flush();

        // Isa: custom, may tala (sino, luma, bago)
        ResponseEntity<?> res = controller.setOne(mine.getId(), Map.of("hours", 486, "previous", 300), auth(c));
        assertEquals(200, res.getStatusCode().value());
        same("486", fresh(mine).getTrainingDuration());
        assertEquals("custom", mine.getTrainingDurationSource());
        RequiredHoursChange log = changes.findByStudentIdOrderByIdDesc(mine.getId()).getFirst();
        assertEquals("student", log.getKind());
        same("300", log.getOldHours());
        same("486", log.getNewHours());
        assertEquals(c.getUser().getEmail(), log.getChangedByEmail());

        // Nakita ng user ang lumang halaga: 409 STALE na may kasalukuyang halaga
        ResponseEntity<?> stale = controller.setOne(mine.getId(), Map.of("hours", 500, "previous", 300), auth(c));
        assertEquals(409, stale.getStatusCode().value());
        assertEquals("STALE", ((Map<?, ?>) stale.getBody()).get("code"));
        assertEquals("486", ((Map<?, ?>) stale.getBody()).get("current"));

        // Ibalik sa program (hours = null)
        Map<String, Object> reset = new HashMap<>();
        reset.put("hours", null);
        assertEquals(200, controller.setOne(mine.getId(), reset, auth(c)).getStatusCode().value());
        same("300", fresh(mine).getTrainingDuration());
        assertEquals("program", mine.getTrainingDurationSource());

        // Hindi sa kanya
        assertEquals(403, controller.setOne(theirs.getId(), Map.of("hours", 400), auth(c)).getStatusCode().value());

        // Marami: ang sa iba ay nilalaktawan, hindi binabago
        var bulk = (RequiredHoursService.BulkResult) controller.setMany(
                Map.of("studentIds", List.of(mine.getId(), mine2.getId(), theirs.getId()), "hours", 450), auth(c)).getBody();
        assertNotNull(bulk);
        assertEquals(2, bulk.updated());
        assertEquals(1, bulk.skipped());
        same("450", fresh(mine2).getTrainingDuration());
        same("486", fresh(theirs).getTrainingDuration());

        // Hindi wastong halaga
        assertEquals(400, controller.setOne(mine.getId(), Map.of("hours", 0), auth(c)).getStatusCode().value());
        assertEquals(400, controller.setOne(mine.getId(), Map.of("hours", 5001), auth(c)).getStatusCode().value());
        assertEquals(400, controller.setOne(mine.getId(), Map.of("hours", "12.345"), auth(c)).getStatusCode().value());
    }

    @Test
    void dashboardAndAnalyticsUseTheSameRequiredHoursAfterTheBackfill() {
        TestData t = data();
        Semester sem = t.semester("Agree " + t.tag);
        Coordinator c = t.coordinator("agr");
        Department d = t.department(t.company(c, sem, "Alpha " + t.tag), "IT");
        Student a = t.student(c, sem, "A1-" + t.tag, "Deployed", d);
        a.setTrainingDuration(null);
        a.setRenderedHours(new BigDecimal("150"));
        Student b = t.student(c, sem, "A2-" + t.tag, "Deployed", d);
        b.setTrainingDuration(null);
        b.setRenderedHours(new BigDecimal("60"));
        em.flush();

        Dashboard before = (Dashboard) dashboard.dashboard(sem.getId(), auth(c)).getBody();
        assertNotNull(before);
        assertEquals(2, before.hours().studentsWithoutDuration());

        service.backfill();
        em.flush();
        em.clear();

        Dashboard after = (Dashboard) dashboard.dashboard(sem.getId(), auth(c)).getBody();
        assertNotNull(after);
        assertEquals(0, after.hours().studentsWithoutDuration());
        same("600", after.hours().required());     // 300 × 2
        same("210", after.hours().rendered());     // 150 + 60

        Kpis k = analytics.overview(AnalyticsService.Scope.semester(c.getId(), sem.getId())).kpis();
        assertEquals(0, k.noRequiredHours());
        assertEquals(2, k.hoursBase());
        // Analytics: karaniwan ng bawat isa (50% at 20%) = 35%
        assertEquals(35.0, k.hoursAvgPct(), 0.1);
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.controller.CompanyManagementController;
import com.iodev.practicum.controller.CoordinatorDashboardController;
import com.iodev.practicum.controller.CoordinatorTodoController;
import com.iodev.practicum.dto.AnalyticsDtos.Activity;
import com.iodev.practicum.dto.AnalyticsDtos.Companies;
import com.iodev.practicum.dto.AnalyticsDtos.Kpis;
import com.iodev.practicum.dto.AnalyticsDtos.Stack;
import com.iodev.practicum.dto.AnalyticsDtos.TrendRow;
import com.iodev.practicum.dto.CompanyManagementDtos.CompaniesResponse;
import com.iodev.practicum.dto.CompanyManagementDtos.CompanyItem;
import com.iodev.practicum.dto.DashboardDtos.Dashboard;
import com.iodev.practicum.model.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 12: mga bilang na inayos para tumugma sa label at sa ibang page.
 * Dashboard hours (Checked lang, hindi lalampas sa 100%), placement rate (÷ Approved o higit pa),
 * students per company (Deployed + Completed, gaya ng Companies), weekly reports na inaasahan ayon sa simula ng
 * training, at ang "Waiting for checking" na walang naka-archive na buwan o linggo. Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class MetricFixesTest {

    @PersistenceContext private EntityManager em;
    @Autowired private CoordinatorDashboardController dashboard;
    @Autowired private CoordinatorTodoController todo;
    @Autowired private CompanyManagementController companies;
    @Autowired private AnalyticsService analytics;

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    private long insert(String sql, Object... args) {
        var q = em.createNativeQuery(sql);
        for (int i = 0; i < args.length; i++) q.setParameter(i + 1, args[i]);
        q.executeUpdate();
        return ((Number) em.createNativeQuery("SELECT LAST_INSERT_ID()").getSingleResult()).longValue();
    }

    private long dtrMonth(Coordinator c, Semester sem, String month, boolean archived) {
        return insert("INSERT INTO monthly_dtrs (coordinator_id, semester_id, month, is_archived, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, NOW(), NOW())", c.getId(), sem.getId(), month, archived ? 1 : 0);
    }

    private void signedDtr(long month, Student s, String status, int hours) {
        insert("INSERT INTO signed_dtrs (monthly_dtr_id, student_id, status, hours, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, NOW(), NOW())", month, s.getId(), status, hours);
    }

    private long week(Coordinator c, Semester sem, String from, String to, boolean archived) {
        return insert("INSERT INTO monthly_weekly_reports (coordinator_id, semester_id, month_from, month_to, is_archived, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, NOW(), NOW())", c.getId(), sem.getId(), from, to, archived);
    }

    private void signedWeek(long week, Student s, String status) {
        insert("INSERT INTO signed_weekly_reports (monthly_weekly_report_id, student_id, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, NOW(), NOW())", week, s.getId(), status);
    }

    @Test
    void dashboardHoursCountOnlyCheckedDtrsAndNeverPassRequired() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Hours " + t.tag);
        Coordinator c = t.coordinator("hrs");
        Company co = t.company(c, sem, "Alpha " + t.tag);
        Department d = t.department(co, "IT");
        Student a = t.student(c, sem, "H1-" + t.tag, "Deployed", d);
        Student b = t.student(c, sem, "H2-" + t.tag, "Deployed", d);
        Student noDuration = t.student(c, sem, "H3-" + t.tag, "Deployed", d);
        noDuration.setTrainingDuration(null);
        // rendered_hours = kabuuan ng Checked DTR (ito ang isinusulat ng DtrTrackingController at ReviewController)
        a.setRenderedHours(new BigDecimal("120"));
        b.setRenderedHours(new BigDecimal("600"));      // lampas sa 486: 486 lang ang bibilangin
        noDuration.setRenderedHours(new BigDecimal("200"));
        em.flush();
        long feb = dtrMonth(c, sem, "February", false);
        signedDtr(feb, a, "Checked", 120);
        signedDtr(feb, a, "For Checking", 80);         // hindi pa na-check: dati ay kasama
        em.flush();

        Dashboard body = (Dashboard) dashboard.dashboard(sem.getId(), auth(c)).getBody();
        assertNotNull(body);
        assertEquals(0, new BigDecimal("606").compareTo(body.hours().rendered()));   // 120 + min(600, 486)
        assertEquals(0, new BigDecimal("972").compareTo(body.hours().required()));   // 486 × 2, walang duration ay labas
        assertEquals(1, body.hours().studentsWithoutDuration());
        assertTrue(body.hours().rendered().compareTo(body.hours().required()) <= 0);
    }

    @Test
    void placementRateDividesByApprovedOrHigher() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Place " + t.tag);
        Coordinator c = t.coordinator("plc");
        Company co = t.company(c, sem, "Alpha " + t.tag);
        Department d = t.department(co, "IT");
        t.student(c, sem, "P1-" + t.tag, "Deployed", d);
        t.student(c, sem, "P2-" + t.tag, "Completed", d);
        t.student(c, sem, "P3-" + t.tag, "Approved", null);
        t.student(c, sem, "P4-" + t.tag, "For Approval", null);
        t.student(c, sem, "P5-" + t.tag, "", null);
        em.flush();

        AnalyticsService.Scope scope = AnalyticsService.Scope.semester(c.getId(), sem.getId());
        Kpis k = analytics.overview(scope).kpis();
        assertEquals(5, k.students());
        assertEquals(2, k.placed());
        assertEquals(3, k.approvedOrHigher());
        TrendRow row = analytics.trends(scope).rows().getFirst();
        assertEquals(3, row.approvedOrHigher());
        assertEquals(66.7, row.placementPct(), 0.1);   // 2 ÷ 3, dati 2 ÷ 5 = 40%
        assertEquals(20.0, row.completionPct(), 0.1);  // completion ay ÷ lahat pa rin
    }

    @Test
    void studentsPerCompanyMatchesCompaniesDeployed() {
        TestData t = new TestData(em);
        Semester sem = t.semester("PerCo " + t.tag);
        Coordinator c = t.coordinator("pco");
        Company alpha = t.company(c, sem, "Alpha " + t.tag);
        Department d = t.department(alpha, "IT");
        t.student(c, sem, "Q1-" + t.tag, "Deployed", d);
        t.student(c, sem, "Q2-" + t.tag, "Completed", d);
        t.student(c, sem, "Q3-" + t.tag, "Approved", d);   // naka-assign pero hindi pa deployed: hindi bilang
        em.flush();

        Companies per = analytics.companies(AnalyticsService.Scope.semester(c.getId(), sem.getId()));
        assertEquals(1, per.perCompany().size());
        assertEquals(2, (long) per.perCompany().getFirst().value());
        CompaniesResponse list = (CompaniesResponse) companies.list(sem.getId(), auth(c)).getBody();
        assertNotNull(list);
        long deployed = list.companies().stream().mapToLong(CompanyItem::deployed).sum();
        assertEquals(deployed, (long) per.perCompany().getFirst().value());
    }

    @Test
    void weeklyExpectedCountsOnlyStudentsWhoHadStartedTraining() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Weeks " + t.tag);
        Coordinator c = t.coordinator("wks");
        Company co = t.company(c, sem, "Alpha " + t.tag);
        Department d = t.department(co, "IT");
        Student early = t.student(c, sem, "W1-" + t.tag, "Deployed", d);
        early.setStartTrainingDate("2026-02-02");
        Student late = t.student(c, sem, "W2-" + t.tag, "Deployed", d);
        late.setStartTrainingDate("2026-03-16");
        Student noDate = t.student(c, sem, "W3-" + t.tag, "Deployed", d);   // walang petsa: kasama, gaya ng dati
        em.flush();
        long feb = week(c, sem, "2026-02-02", "2026-02-06", false);
        long mar = week(c, sem, "2026-03-16", "2026-03-20", false);
        signedWeek(feb, early, "Checked");
        signedWeek(mar, late, "For Checking");
        em.flush();

        Activity act = analytics.activity(c.getId(), sem.getId(), true, false);
        Stack first = act.weekly().getFirst();
        Stack second = act.weekly().get(1);
        assertEquals(1.0, first.values().get("checked"));
        assertEquals(1.0, first.values().get("missing"));    // noDate lang; ang "late" ay hindi pa nagsisimula
        assertEquals(1.0, second.values().get("forChecking"));
        assertEquals(2.0, second.values().get("missing"));   // early at noDate
        assertNotNull(noDate.getId());
    }

    @Test
    void waitingForCheckingLeavesOutArchivedMonthsAndWeeks() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Todo " + t.tag);
        Coordinator c = t.coordinator("tdo");
        Company co = t.company(c, sem, "Alpha " + t.tag);
        Department d = t.department(co, "IT");
        Student s = t.student(c, sem, "T1-" + t.tag, "Deployed", d);
        em.flush();
        signedDtr(dtrMonth(c, sem, "February", false), s, "For Checking", 100);
        signedDtr(dtrMonth(c, sem, "January", true), s, "For Checking", 40);
        signedWeek(week(c, sem, "2026-02-02", "2026-02-06", false), s, "For Checking");
        signedWeek(week(c, sem, "2026-01-26", "2026-01-30", true), s, "For Checking");
        em.flush();

        CoordinatorTodoController.Todo body = (CoordinatorTodoController.Todo) todo.todo(sem.getId(), auth(c)).getBody();
        assertNotNull(body);
        assertEquals(2, body.forChecking());   // 1 DTR + 1 weekly; ang naka-archive ay hindi
    }
}

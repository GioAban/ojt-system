package com.iodev.practicum.service;

import com.iodev.practicum.controller.BulkController;
import com.iodev.practicum.controller.CompanyDeploymentsController;
import com.iodev.practicum.controller.CompanyManagementController;
import com.iodev.practicum.controller.CoordinatorDashboardController;
import com.iodev.practicum.controller.CoordinatorStudentController;
import com.iodev.practicum.dto.CompanyManagementDtos.CompaniesResponse;
import com.iodev.practicum.dto.CompanyManagementDtos.CompanyDeployments;
import com.iodev.practicum.dto.CompanyManagementDtos.CompanyItem;
import com.iodev.practicum.dto.CompanyManagementDtos.DeployRequest;
import com.iodev.practicum.dto.CompanyManagementDtos.DeployableStudent;
import com.iodev.practicum.dto.CompanyManagementDtos.RemoveRequest;
import com.iodev.practicum.dto.DashboardDtos.Count;
import com.iodev.practicum.dto.DashboardDtos.Dashboard;
import com.iodev.practicum.model.*;
import com.iodev.practicum.repository.StudentDepartmentHistoryRepository;
import com.iodev.practicum.service.CompanyInfoListService.Filter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 11: Companies → Deployed students (deploy, remove) at iisang bilang ng "deployed" sa Companies,
 * Company information, Analytics at Dashboard. Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class CompanyDeploymentsTest {

    @PersistenceContext private EntityManager em;
    @Autowired private CompanyDeploymentsController deployments;
    @Autowired private CompanyManagementController companies;
    @Autowired private CoordinatorStudentController studentController;
    @Autowired private CoordinatorDashboardController dashboard;
    @Autowired private BulkController bulk;
    @Autowired private CompanyInfoListService companyInfo;
    @Autowired private AnalyticsService analytics;
    @Autowired private StudentDepartmentHistoryRepository history;
    @Autowired private PlacementService placement;

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    @Test
    void deployWritesHistoryAndRemoveGoesBackToApprovedWithReason() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Deploy " + t.tag);
        Coordinator c = t.coordinator("dep");
        Company co = t.company(c, sem, "Armada " + t.tag);
        Department admin = t.department(co, "Admin");
        Student s = t.student(c, sem, "D1-" + t.tag, "Approved", null);
        em.flush();

        ResponseEntity<?> res = deployments.deploy(co.getId(),
                new DeployRequest(s.getId(), admin.getId(), "2026-02-03T08:00", "2026-02-03", null), auth(c));
        assertEquals(200, res.getStatusCode().value());
        assertEquals("Deployed", s.getStatus());
        assertEquals(admin.getId(), s.getDepartment().getId());
        assertNotNull(s.getDeployedAt());
        em.flush();

        List<StudentDepartmentHistory> rows = history.findByStudentIdOrderByStartedAtDescIdDesc(s.getId());
        assertEquals(1, rows.size());
        assertEquals(PlacementHistory.COMPANY, rows.getFirst().getSource());
        assertNull(rows.getFirst().getEndedAt());
        assertEquals(java.time.LocalDate.of(2026, 2, 3), rows.getFirst().getTrainingStart());

        res = deployments.remove(co.getId(), s.getId(), new RemoveRequest("  Company closed the office "), auth(c));
        assertEquals(200, res.getStatusCode().value());
        assertEquals("Approved", s.getStatus());
        assertNull(s.getDepartment());
        em.flush();
        StudentDepartmentHistory closed = history.findByStudentIdOrderByStartedAtDescIdDesc(s.getId()).getFirst();
        assertNotNull(closed.getEndedAt());
        assertEquals(PlacementHistory.UNASSIGNED, closed.getEndReason());
        assertEquals("Company closed the office", closed.getEndNote());
    }

    @Test
    void deployRules() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Rules " + t.tag);
        Coordinator c = t.coordinator("rul");
        Company co = t.company(c, sem, "Full Co " + t.tag);
        Department d = t.department(co, "IT");
        d.setSlots(1);
        Department other = t.department(t.company(c, sem, "Other " + t.tag), "HR");
        Student first = t.student(c, sem, "R1-" + t.tag, "Approved", null);
        Student second = t.student(c, sem, "R2-" + t.tag, "Approved", null);
        Student pending = t.student(c, sem, "R3-" + t.tag, "For Approval", null);
        Student done = t.student(c, sem, "R4-" + t.tag, "Completed", other);
        em.flush();

        assertEquals(200, deployments.deploy(co.getId(), new DeployRequest(first.getId(), d.getId(), null, null, null),
                auth(c)).getStatusCode().value());
        // Walang slot
        assertEquals(409, deployments.deploy(co.getId(), new DeployRequest(second.getId(), d.getId(), null, null, null),
                auth(c)).getStatusCode().value());
        // Department ng ibang company
        assertEquals(400, deployments.deploy(co.getId(), new DeployRequest(second.getId(), other.getId(), null, null, null),
                auth(c)).getStatusCode().value());
        // Hindi pa approved
        assertEquals(409, deployments.deploy(co.getId(), new DeployRequest(pending.getId(), d.getId(), null, null, null),
                auth(c)).getStatusCode().value());
        // Completed: hindi inaalis
        assertEquals(409, deployments.remove(other.getCompany().getId(), done.getId(), null, auth(c))
                .getStatusCode().value());
        assertEquals("Completed", done.getStatus());
    }

    @Test
    void otherCoordinatorsCompaniesAndStudentsAreHidden() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Scope " + t.tag);
        Coordinator mine = t.coordinator("me");
        Coordinator theirs = t.coordinator("them");
        Company myCo = t.company(mine, sem, "Mine " + t.tag);
        Department myDept = t.department(myCo, "IT");
        Company theirCo = t.company(theirs, sem, "Theirs " + t.tag);
        Department theirDept = t.department(theirCo, "IT");
        Student theirStudent = t.student(theirs, sem, "T1-" + t.tag, "Approved", null);
        Student theirDeployed = t.student(theirs, sem, "T2-" + t.tag, "Deployed", theirDept);
        em.flush();

        // Company ng iba: 404 sa lahat ng endpoint
        assertEquals(404, deployments.list(theirCo.getId(), auth(mine)).getStatusCode().value());
        assertEquals(404, deployments.deployable(theirCo.getId(), null, true, auth(mine)).getStatusCode().value());
        assertEquals(404, deployments.deploy(theirCo.getId(),
                new DeployRequest(theirStudent.getId(), theirDept.getId(), null, null, null), auth(mine)).getStatusCode().value());
        assertEquals(404, deployments.remove(theirCo.getId(), theirDeployed.getId(), null, auth(mine))
                .getStatusCode().value());
        // Student ng iba sa sarili kong company: 403
        assertEquals(403, deployments.deploy(myCo.getId(),
                new DeployRequest(theirStudent.getId(), myDept.getId(), null, null, null), auth(mine)).getStatusCode().value());
        assertEquals(403, deployments.remove(myCo.getId(), theirDeployed.getId(), null, auth(mine))
                .getStatusCode().value());
        // Hindi lumalabas sa listahan ng puwedeng i-deploy
        @SuppressWarnings("unchecked")
        List<DeployableStudent> options = (List<DeployableStudent>) deployments
                .deployable(myCo.getId(), null, true, auth(mine)).getBody();
        assertTrue(options.stream().noneMatch(o -> o.studentId().equals(theirStudent.getId())));
        assertEquals("Deployed", theirDeployed.getStatus());
        // Compliance ng student ng iba
        assertEquals(403, studentController.compliance(theirDeployed.getId(), auth(mine)).getStatusCode().value());
    }

    /** Walang paraan para maiwan ang student na Deployed pero walang company */
    @Test
    void noStudentIsLeftDeployedWithoutACompany() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Invariant " + t.tag);
        Coordinator c = t.coordinator("inv");
        Department d = t.department(t.company(c, sem, "Inv Co " + t.tag), "IT");
        Student single = t.student(c, sem, "I1-" + t.tag, "Deployed", d);
        Student bulkOne = t.student(c, sem, "I2-" + t.tag, "Deployed", d);
        Student completed = t.student(c, sem, "I3-" + t.tag, "Completed", d);
        Student orphan = t.student(c, sem, "I4-" + t.tag, "Completed", null);
        em.flush();

        // Ang lumang "Remove company" (iisang student)
        assertEquals(200, studentController.removeDepartment(single.getId(), auth(c)).getStatusCode().value());
        assertEquals("Approved", single.getStatus());
        // Bulk: ang Deployed ay Approved, ang Completed ay nilaktawan (may company pa)
        bulk.removeDepartment(new BulkController.BulkIdsRequest(List.of(bulkOne.getId(), completed.getId())), auth(c));
        assertEquals("Approved", bulkOne.getStatus());
        assertNull(bulkOne.getDepartment());
        assertEquals("Completed", completed.getStatus());
        assertNotNull(completed.getDepartment());
        // Revert ng Completed na walang company: Approved, hindi Deployed
        studentController.revertCompletion(orphan.getId(), auth(c));
        assertEquals("Approved", orphan.getStatus());
        em.flush();

        Long bad = ((Number) em.createNativeQuery("SELECT COUNT(*) FROM students s WHERE s.coordinator_id = :c "
                        + "AND LOWER(TRIM(s.status)) = 'deployed' AND s.department_id IS NULL")
                .setParameter("c", c.getId()).getSingleResult()).longValue();
        assertEquals(0, bad);
    }

    /** Companies (Deployed students), Company information, Analytics at Dashboard: iisang bilang */
    @Test
    void deployedCountsAgreeAcrossPages() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Counts " + t.tag);
        Coordinator c = t.coordinator("cnt");
        Company a = t.company(c, sem, "Alpha " + t.tag);
        Department a1 = t.department(a, "Admin");
        Department a2 = t.department(a, "IT");
        Company b = t.company(c, sem, "Beta " + t.tag);
        Department b1 = t.department(b, "N/A");
        t.student(c, sem, "C1-" + t.tag, "Deployed", a1);
        t.student(c, sem, "C2-" + t.tag, "Deployed", a2);
        t.student(c, sem, "C3-" + t.tag, "Completed", a1);
        t.student(c, sem, "C4-" + t.tag, "Deployed", b1);
        t.student(c, sem, "C5-" + t.tag, "Approved", b1);      // assigned, hindi pa deployed: hindi bilang
        t.student(c, sem, "C6-" + t.tag, "Approved", null);
        t.student(c, sem, "C7-" + t.tag, "For Approval", null);
        Student archived = t.student(c, sem, "C8-" + t.tag, "Deployed", a1);
        archived.setIsArchived(true);                           // naka-archive: hindi bilang kahit saan
        Student removed = t.student(c, sem, "C9-" + t.tag, "Deployed", b1);
        em.flush();
        // Inalis gamit ang bagong tuntunin: Approved, kaya hindi na bilang
        deployments.remove(b.getId(), removed.getId(), null, auth(c));
        em.flush();

        CompaniesResponse list = (CompaniesResponse) companies.list(sem.getId(), auth(c)).getBody();
        long companiesTotal = list.companies().stream().mapToLong(CompanyItem::deployed).sum();
        Map<String, Long> byName = new java.util.HashMap<>();
        for (CompanyItem i : list.companies()) byName.put(i.name(), i.deployed());

        long infoTotal = companyInfo.page(c.getId(), sem.getId(),
                new Filter(null, null, null, null, null, null, null), 0, 10).total();
        long analyticsPlaced = analytics.overview(AnalyticsService.Scope.semester(c.getId(), sem.getId())).kpis().placed();
        Dashboard dash = (Dashboard) dashboard.dashboard(sem.getId(), auth(c)).getBody();
        long dashboardDeployed = dash.status().stream()
                .filter(x -> x.label().equals("Deployed") || x.label().equals("Completed"))
                .mapToLong(Count::count).sum();
        CompanyDeployments alpha = (CompanyDeployments) deployments.list(a.getId(), auth(c)).getBody();

        assertEquals(4, companiesTotal);
        assertEquals(3, byName.get("Alpha " + t.tag));
        assertEquals(1, byName.get("Beta " + t.tag));
        assertEquals(3, alpha.deployed().size());
        assertEquals(companiesTotal, infoTotal);
        assertEquals(companiesTotal, analyticsPlaced);
        assertEquals(companiesTotal, dashboardDeployed);
    }

    @Test
    void transferKeepsBothPeriods() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Transfer " + t.tag);
        Coordinator c = t.coordinator("trf");
        Department first = t.department(t.company(c, sem, "First " + t.tag), "IT");
        Company second = t.company(c, sem, "Second " + t.tag);
        Department secondDept = t.department(second, "HR");
        Student s = t.student(c, sem, "TR-" + t.tag, "Approved", null);
        em.flush();
        placement.assign(c, s, first.getId(), PlacementHistory.ASSIGN, null);
        s.setStatus("Deployed");
        em.flush();

        assertEquals(200, deployments.deploy(second.getId(),
                new DeployRequest(s.getId(), secondDept.getId(), null, null, "Better fit"), auth(c)).getStatusCode().value());
        em.flush();
        List<StudentDepartmentHistory> rows = history.findByStudentIdOrderByStartedAtDescIdDesc(s.getId());
        assertEquals(2, rows.size());
        assertNull(rows.get(0).getEndedAt());
        assertEquals("Better fit", rows.get(0).getReason());
        assertEquals(PlacementHistory.TRANSFERRED, rows.get(1).getEndReason());
    }
}

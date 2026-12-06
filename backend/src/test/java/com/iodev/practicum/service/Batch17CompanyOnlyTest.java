package com.iodev.practicum.service;

import com.iodev.practicum.controller.BulkController;
import com.iodev.practicum.controller.CompanyDeploymentsController;
import com.iodev.practicum.controller.CompanyManagementController;
import com.iodev.practicum.controller.CoordinatorApplicationsController;
import com.iodev.practicum.controller.CoordinatorDashboardController;
import com.iodev.practicum.controller.CoordinatorStudentController;
import com.iodev.practicum.controller.StudentCompanyController;
import com.iodev.practicum.controller.StudentProfileController;
import com.iodev.practicum.dto.CompanyManagementDtos.CompaniesResponse;
import com.iodev.practicum.dto.CompanyManagementDtos.CompanyDeployments;
import com.iodev.practicum.dto.CompanyManagementDtos.CompanyItem;
import com.iodev.practicum.dto.CompanyManagementDtos.DeployRequest;
import com.iodev.practicum.dto.CompanyOptionResponse;
import com.iodev.practicum.dto.DashboardDtos.Count;
import com.iodev.practicum.dto.DashboardDtos.Dashboard;
import com.iodev.practicum.dto.DepartmentAssignRequest;
import com.iodev.practicum.dto.ReportDtos.ApplyChange;
import com.iodev.practicum.dto.ReportDtos.ApplyPreview;
import com.iodev.practicum.model.*;
import com.iodev.practicum.repository.CompanyApplicationRepository;
import com.iodev.practicum.repository.StudentDepartmentHistoryRepository;
import com.iodev.practicum.service.CompanyInfoListService.Filter;
import com.iodev.practicum.service.CompanyInfoListService.Row;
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

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 17: hindi kailangan ang department kapag walang department ang company. Ang student ay nasa nakatagong
 * "N/A" (company lang); "No department yet" kapag nagkaroon ng department ang company. Totoong MySQL, naka-rollback.
 * Puro gawa-gawang datos (TestData).
 */
@SpringBootTest
@Transactional
class Batch17CompanyOnlyTest {

    @PersistenceContext private EntityManager em;
    @Autowired private CompanyDeploymentsController deployments;
    @Autowired private CompanyManagementController companies;
    @Autowired private CoordinatorStudentController studentController;
    @Autowired private CoordinatorDashboardController dashboard;
    @Autowired private CoordinatorApplicationsController applications;
    @Autowired private StudentCompanyController studentCompany;
    @Autowired private StudentProfileController studentProfile;
    @Autowired private BulkController bulk;
    @Autowired private CompanyInfoListService companyInfo;
    @Autowired private AnalyticsService analytics;
    @Autowired private ReportWriteBackService writeBack;
    @Autowired private CompanyDepartments companyDepartments;
    @Autowired private StudentDepartmentHistoryRepository history;
    @Autowired private CompanyApplicationRepository applicationRepository;

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    private static Authentication auth(Student s) {
        return new UsernamePasswordAuthenticationToken(s.getEmail(), null, List.of());
    }

    private static int status(ResponseEntity<?> r) {
        return r.getStatusCode().value();
    }

    private long placeholders(Company co) {
        return ((Number) em.createNativeQuery("SELECT COUNT(*) FROM departments WHERE company_id = :c AND name = 'N/A'")
                .setParameter("c", co.getId()).getSingleResult()).longValue();
    }

    private Department departmentOf(StudentDepartmentHistory h) {
        return h.getDepartment();
    }

    private static Filter filter(Long companyId, Long departmentId) {
        return new Filter(null, companyId, departmentId, null, null, null, null, null);
    }

    @Test
    void deployToCompanyWithoutDepartmentsCreatesTheCompanySlotsOnceAndReusesThem() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B17 create " + t.tag);
        Coordinator c = t.coordinator("b17a");
        Company co = t.company(c, sem, "Solo Co " + t.tag);
        Student first = t.student(c, sem, "B17A1-" + t.tag, "Approved", null);
        Student second = t.student(c, sem, "B17A2-" + t.tag, "Approved", null);
        em.flush();

        CompanyDeployments before = (CompanyDeployments) deployments.list(co.getId(), auth(c)).getBody();
        assertFalse(before.hasDepartments());
        assertFalse(before.companySlots().exists());
        assertTrue(before.departments().isEmpty());

        // Walang slots: hindi gumagawa, malinaw na mensahe (hindi tahimik)
        ResponseEntity<?> res = deployments.deploy(co.getId(),
                new DeployRequest(first.getId(), null, null, null, null, null), auth(c));
        assertEquals(409, status(res));
        assertEquals(CompanyDepartments.NO_FREE_SLOTS, res.getBody());
        assertEquals(400, status(deployments.deploy(co.getId(),
                new DeployRequest(first.getId(), null, null, null, null, 0), auth(c))));
        assertEquals(0, placeholders(co));

        // Ang slots mula sa dialog (5): ginagawa ang N/A at doon inilalagay
        assertEquals(200, status(deployments.deploy(co.getId(),
                new DeployRequest(first.getId(), null, null, null, null, 5), auth(c))));
        assertEquals("Deployed", first.getStatus());
        assertTrue(CompanyDepartments.isPlaceholder(first.getDepartment()));
        assertEquals(5, first.getDepartment().getSlots());
        em.flush();

        // Ang pangalawa: ginagamit ang parehong N/A (hindi na itinatanong ang slots)
        assertEquals(200, status(deployments.deploy(co.getId(),
                new DeployRequest(second.getId(), null, null, null, null, null), auth(c))));
        em.flush();
        assertEquals(1, placeholders(co));
        assertEquals(first.getDepartment().getId(), second.getDepartment().getId());

        CompanyDeployments after = (CompanyDeployments) deployments.list(co.getId(), auth(c)).getBody();
        assertTrue(after.companySlots().exists());
        assertEquals(5, after.companySlots().slots());
        assertEquals(2, after.companySlots().filled());
        // Sa screen: "—" (null), hindi "N/A"
        assertNull(after.deployed().getFirst().departmentName());
        assertEquals(1, history.findByStudentIdOrderByStartedAtDescIdDesc(first.getId()).size());
    }

    @Test
    void fullOrArchivedCompanySlotsSayIncreaseTheSlotsInEditCompany() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B17 full " + t.tag);
        Coordinator c = t.coordinator("b17b");
        Company co = t.company(c, sem, "Small Co " + t.tag);
        Department na = t.department(co, "N/A");
        na.setSlots(1);
        t.student(c, sem, "B17B1-" + t.tag, "Deployed", na);
        Student waiting = t.student(c, sem, "B17B2-" + t.tag, "Approved", null);
        em.flush();

        ResponseEntity<?> full = deployments.deploy(co.getId(),
                new DeployRequest(waiting.getId(), null, null, null, null, 3), auth(c));
        assertEquals(409, status(full));
        assertEquals(CompanyDepartments.NO_FREE_SLOTS, full.getBody());

        na.setIsArchived(true);
        na.setSlots(10);
        em.flush();
        ResponseEntity<?> archived = deployments.deploy(co.getId(),
                new DeployRequest(waiting.getId(), null, null, null, null, 3), auth(c));
        assertEquals(409, status(archived));
        assertEquals(CompanyDepartments.NO_FREE_SLOTS, archived.getBody());
        // Hindi gumawa ng pangalawang N/A
        assertEquals(1, placeholders(co));
        assertTrue(companyDepartments.companySlots(co.getId()).archived());
    }

    @Test
    void companyWithDepartmentsStillRequiresOne() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B17 choose " + t.tag);
        Coordinator c = t.coordinator("b17c");
        Company co = t.company(c, sem, "Big Co " + t.tag);
        Department it = t.department(co, "IT");
        Department na = t.department(co, "N/A");
        Student s = t.student(c, sem, "B17C1-" + t.tag, "Approved", null);
        em.flush();

        CompanyDeployments list = (CompanyDeployments) deployments.list(co.getId(), auth(c)).getBody();
        assertTrue(list.hasDepartments());
        assertNull(list.companySlots());
        assertEquals(List.of(it.getId()), list.departments().stream().map(d -> d.id()).toList());

        ResponseEntity<?> none = deployments.deploy(co.getId(),
                new DeployRequest(s.getId(), null, null, null, null, 5), auth(c));
        assertEquals(400, status(none));
        assertEquals(CompanyDepartments.CHOOSE, none.getBody());
        // Ang N/A ay hindi na puwedeng piliin kapag may department na
        ResponseEntity<?> placeholder = deployments.deploy(co.getId(),
                new DeployRequest(s.getId(), na.getId(), null, null, null, null), auth(c));
        assertEquals(400, status(placeholder));
        assertEquals(CompanyDepartments.CHOOSE, placeholder.getBody());
        assertEquals(200, status(deployments.deploy(co.getId(),
                new DeployRequest(s.getId(), it.getId(), null, null, null, null), auth(c))));
        assertEquals(it.getId(), s.getDepartment().getId());
    }

    @Test
    void movesBothWaysAndNoDepartmentYet() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B17 move " + t.tag);
        Coordinator c = t.coordinator("b17d");
        Company grows = t.company(c, sem, "Grows " + t.tag);
        Department growsNa = t.department(grows, "N/A");
        Company solo = t.company(c, sem, "Solo " + t.tag);
        Student s = t.student(c, sem, "B17D1-" + t.tag, "Deployed", growsNa);
        em.flush();

        // Company lang: "—" sa Company information
        Row before = companyInfo.page(c.getId(), sem.getId(), filter(null, null), 0, 10).rows().getFirst();
        assertNull(before.departmentName());

        // Nagkaroon ng department ang company: "No department yet" at may filter
        Department it = t.department(grows, "IT");
        em.flush();
        CompanyInfoListService.Page page = companyInfo.page(c.getId(), sem.getId(), filter(null, null), 0, 10);
        assertEquals(CompanyDepartments.NO_DEPARTMENT_YET, page.rows().getFirst().departmentName());
        assertTrue(companyInfo.filters(c.getId(), sem.getId()).departments().stream()
                .anyMatch(d -> d.id() == CompanyDepartments.NO_DEPARTMENT_YET_FILTER));
        assertEquals(1, companyInfo.page(c.getId(), sem.getId(),
                filter(grows.getId(), CompanyDepartments.NO_DEPARTMENT_YET_FILTER), 0, 10).total());

        // Assign a department sa parehong company
        assertEquals(200, status(deployments.deploy(grows.getId(),
                new DeployRequest(s.getId(), it.getId(), null, null, "Has a department now", null), auth(c))));
        em.flush();
        assertEquals(0, companyInfo.page(c.getId(), sem.getId(),
                filter(grows.getId(), CompanyDepartments.NO_DEPARTMENT_YET_FILTER), 0, 10).total());
        assertEquals("IT", companyInfo.page(c.getId(), sem.getId(), filter(null, null), 0, 10)
                .rows().getFirst().departmentName());

        // Lipat sa company na walang department (Tracking: Assign company, single)
        DepartmentAssignRequest move = new DepartmentAssignRequest();
        move.setCompanyId(solo.getId());
        move.setSlots(2);
        move.setReason("Moved");
        assertEquals(200, status(studentController.assignDepartment(s.getId(), move, auth(c))));
        em.flush();
        assertEquals(solo.getId(), s.getDepartment().getCompany().getId());
        assertTrue(CompanyDepartments.isPlaceholder(s.getDepartment()));
        // Dalawang panahon sa kasaysayan: IT, at ang bagong company (ang unang N/A ay inilagay ng TestData nang walang kasaysayan)
        List<StudentDepartmentHistory> rows = history.findByStudentIdOrderByStartedAtDescIdDesc(s.getId());
        assertEquals(2, rows.size());
        assertTrue(CompanyDepartments.isPlaceholder(departmentOf(rows.getFirst())));
        assertEquals(1, rows.stream().filter(r -> r.getEndedAt() == null).count());

        // Ang Assign company options: company lang, may slots
        @SuppressWarnings("unchecked")
        List<CompanyOptionResponse> options = (List<CompanyOptionResponse>) studentController
                .companyOptions(s.getId(), auth(c)).getBody();
        CompanyOptionResponse soloOption = options.stream().filter(o -> o.id().equals(solo.getId())).findFirst().orElseThrow();
        assertFalse(soloOption.hasDepartments());
        assertEquals(2, soloOption.companySlots().slots());
        CompanyOptionResponse growsOption = options.stream().filter(o -> o.id().equals(grows.getId())).findFirst().orElseThrow();
        assertTrue(growsOption.hasDepartments());
        assertTrue(growsOption.departments().stream().noneMatch(d -> "N/A".equals(d.name())));
    }

    @Test
    void bulkAssignToCompanyOnlyAndNothingIsLeftWhenItDoesNotFit() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B17 bulk " + t.tag);
        Coordinator c = t.coordinator("b17e");
        Company co = t.company(c, sem, "Bulk Co " + t.tag);
        Company tiny = t.company(c, sem, "Tiny Co " + t.tag);
        Student a = t.student(c, sem, "B17E1-" + t.tag, "Approved", null);
        Student b = t.student(c, sem, "B17E2-" + t.tag, "Approved", null);
        em.flush();

        assertEquals(200, status(bulk.assignDepartment(new BulkController.BulkDepartmentRequest(
                List.of(a.getId(), b.getId()), null, null, null, co.getId(), 4), auth(c))));
        em.flush();
        assertTrue(CompanyDepartments.isPlaceholder(a.getDepartment()));
        assertEquals(a.getDepartment().getId(), b.getDepartment().getId());
        assertEquals(1, placeholders(co));

        // Hindi kasya (1 slot, 2 student): walang nababago
        ResponseEntity<?> tooMany = bulk.assignDepartment(new BulkController.BulkDepartmentRequest(
                List.of(a.getId(), b.getId()), null, null, null, tiny.getId(), 1), auth(c));
        assertEquals(409, status(tooMany));
        assertTrue(String.valueOf(tooMany.getBody()).contains("Increase the slots in Edit company"));
        assertEquals(co.getId(), a.getDepartment().getCompany().getId());
    }

    @Test
    void reportApplyToSystemAcceptsCompanyOnly() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B17 report " + t.tag);
        Coordinator c = t.coordinator("b17f");
        Company withSlots = t.company(c, sem, "Has Slots " + t.tag);
        t.department(withSlots, "N/A");
        Company without = t.company(c, sem, "No Slots " + t.tag);
        Student s = t.student(c, sem, "B17F1-" + t.tag, "Approved", null);
        em.flush();
        CoordinatorSavedReport report = new CoordinatorSavedReport();
        report.setCoordinatorId(c.getId());
        report.setSemesterId(sem.getId());

        ApplyPreview ok = writeBack.preview(c, report, List.of(new ApplyChange("k1", "student", s.getId(), "assignment",
                ReportWriteBackService.COMPANY_ONLY + withSlots.getId(), "", null)));
        assertTrue(ok.ok(), String.valueOf(ok.rows()));
        // "Has Slots", walang " – N/A"
        assertEquals("Has Slots " + t.tag, ok.rows().getFirst().newValue());

        ApplyPreview none = writeBack.preview(c, report, List.of(new ApplyChange("k2", "student", s.getId(), "assignment",
                ReportWriteBackService.COMPANY_ONLY + without.getId(), "", null)));
        assertFalse(none.ok());
        assertEquals(CompanyDepartments.NO_FREE_SLOTS, none.rows().getFirst().problem());
        // Hindi gumagawa ng N/A ang report
        assertEquals(0, placeholders(without));
    }

    @Test
    void studentAppliesToCompanyOnlyAndCoordinatorAccepts() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B17 apply " + t.tag);
        Coordinator c = t.coordinator("b17g");
        Company co = t.company(c, sem, "Apply Co " + t.tag);
        Department na = t.department(co, "N/A");
        Company empty = t.company(c, sem, "Empty Co " + t.tag);
        Student s = t.student(c, sem, "B17G1-" + t.tag, "Approved", null);
        em.flush();

        var list = (com.iodev.practicum.dto.StudentProfileDtos.CompaniesResponse) studentProfile.companies(auth(s)).getBody();
        var entry = list.companies().stream().filter(e -> e.id().equals(co.getId())).findFirst().orElseThrow();
        assertEquals(List.of(na.getId()), entry.departments().stream().map(d -> d.id()).toList());
        // Walang slots pa: ipinapakita pa rin (walang department na mapipili), hindi nawawala nang tahimik
        var emptyEntry = list.companies().stream().filter(e -> e.id().equals(empty.getId())).findFirst().orElseThrow();
        assertTrue(emptyEntry.departments().isEmpty());

        assertEquals(200, status(studentCompany.apply(new StudentCompanyController.ApplyBody(na.getId()), auth(s))));
        em.flush();
        CompanyApplication app = applicationRepository.findByStudentIdOrderByCreatedAtDesc(s.getId()).getFirst();
        assertEquals(200, status(applications.accept(app.getId(), null, auth(c))));
        em.flush();
        assertEquals("Deployed", s.getStatus());
        assertEquals(na.getId(), s.getDepartment().getId());
    }

    @Test
    void exportsAndPrintedFormsKeepTheirValues() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B17 export " + t.tag);
        Coordinator c = t.coordinator("b17h");
        Company co = t.company(c, sem, "Print Co " + t.tag);
        Department na = t.department(co, "N/A");
        Student s = t.student(c, sem, "B17H1-" + t.tag, "Deployed", na);
        em.flush();

        Row row = companyInfo.page(c.getId(), sem.getId(), filter(null, null), 0, 10).rows().getFirst();
        // Company information Excel: blangko ang Department, company lang sa "Company - Department"
        assertNull(row.departmentName());
        assertEquals("Print Co " + t.tag, CompanyInfoExportService.companyName(row));
        // Ang database at ang mga form na pini-print (Annex D, DTR): "N/A" pa rin
        assertEquals("N/A", s.getDepartment().getName());
        assertEquals("N/A", SupervisorResolver.departmentLabel(s.getDepartment().getName()));
    }

    /** Companies, Company information, Analytics at Dashboard: iisang bilang, kasama ang company lang */
    @Test
    void countsAgreeWithCompanyOnlyPlacements() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B17 counts " + t.tag);
        Coordinator c = t.coordinator("b17i");
        Company real = t.company(c, sem, "Real " + t.tag);
        Department it = t.department(real, "IT");
        Department leftOver = t.department(real, "N/A");
        Company solo = t.company(c, sem, "Solo " + t.tag);
        t.student(c, sem, "B17I1-" + t.tag, "Deployed", it);
        t.student(c, sem, "B17I2-" + t.tag, "Deployed", leftOver);   // No department yet
        t.student(c, sem, "B17I3-" + t.tag, "Completed", it);
        Student viaDialog = t.student(c, sem, "B17I4-" + t.tag, "Approved", null);
        t.student(c, sem, "B17I5-" + t.tag, "Approved", null);
        em.flush();
        assertEquals(200, status(deployments.deploy(solo.getId(),
                new DeployRequest(viaDialog.getId(), null, null, null, null, 5), auth(c))));
        em.flush();

        CompaniesResponse list = (CompaniesResponse) companies.list(sem.getId(), auth(c)).getBody();
        long companiesTotal = list.companies().stream().mapToLong(CompanyItem::deployed).sum();
        long infoTotal = companyInfo.page(c.getId(), sem.getId(), filter(null, null), 0, 10).total();
        long analyticsPlaced = analytics.overview(AnalyticsService.Scope.semester(c.getId(), sem.getId())).kpis().placed();
        Dashboard dash = (Dashboard) dashboard.dashboard(sem.getId(), auth(c)).getBody();
        long dashboardDeployed = dash.status().stream()
                .filter(x -> x.label().equals("Deployed") || x.label().equals("Completed"))
                .mapToLong(Count::count).sum();

        assertEquals(4, companiesTotal);
        assertEquals(companiesTotal, infoTotal);
        assertEquals(companiesTotal, analyticsPlaced);
        assertEquals(companiesTotal, dashboardDeployed);
    }
}

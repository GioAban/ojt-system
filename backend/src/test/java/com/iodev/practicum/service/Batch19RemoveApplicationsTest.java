package com.iodev.practicum.service;

import com.iodev.practicum.controller.CompanyManagementController;
import com.iodev.practicum.controller.CompanyRequestController;
import com.iodev.practicum.controller.CoordinatorApplicationsController;
import com.iodev.practicum.controller.CoordinatorDashboardController;
import com.iodev.practicum.controller.CoordinatorTodoController;
import com.iodev.practicum.controller.StudentCompanyController;
import com.iodev.practicum.controller.StudentManagementController;
import com.iodev.practicum.controller.StudentProfileController;
import com.iodev.practicum.controller.StudentProgressController;
import com.iodev.practicum.model.*;
import com.iodev.practicum.repository.AppMigrationRepository;
import com.iodev.practicum.repository.CompanyApplicationRepository;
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
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 19: inalis ang pag-apply ng student sa company. Ang lumang endpoint ay 410, ang naiwang PENDING ay
 * nagiging RETIRED (isang beses, may abiso sa coordinator), at walang numerong nagbabago. Gawa-gawang datos lang.
 */
@SpringBootTest
@Transactional
class Batch19RemoveApplicationsTest {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentCompanyController studentCompany;
    @Autowired private StudentProfileController studentProfile;
    @Autowired private CoordinatorApplicationsController coordinatorApplications;
    @Autowired private CompanyApplicationRepository applications;
    @Autowired private AppMigrationRepository migrations;
    @Autowired private RetirePendingApplications retire;
    @Autowired private DeploymentService deployment;
    @Autowired private CoordinatorDashboardController dashboard;
    @Autowired private CoordinatorTodoController todo;
    @Autowired private CompanyManagementController companies;
    @Autowired private StudentManagementController students;
    @Autowired private StudentProgressController progress;
    @Autowired private CompanyInfoListService companyInfo;
    @Autowired private AnalyticsService analytics;
    @Autowired private AnalyticsExportService analyticsExport;
    @Autowired private CompanyRequestController requests;

    private final JsonMapper json = JsonMapper.builder().build();

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    private static Authentication auth(Student s) {
        return new UsernamePasswordAuthenticationToken(s.getEmail(), null, List.of());
    }

    /** Placed, hindi placed, company lang, Completed, at mga application sa bawat status */
    private record World(TestData t, Semester sem, Coordinator c, Coordinator other, Department it, Department na,
                         List<Student> all, Student waiting, Student waiting2, Student otherWaiting,
                         List<CompanyApplication> apps) {}

    private World world(String name) {
        TestData t = new TestData(em);
        Semester sem = t.semester("B19 " + name + " " + t.tag);
        Coordinator c = t.coordinator("b19" + name);
        Coordinator other = t.coordinator("b19o" + name);
        Company acme = t.company(c, sem, "Acme " + t.tag);
        Department it = t.department(acme, "IT");
        Department hr = t.department(acme, "HR");
        Company solo = t.company(c, sem, "Solo " + t.tag);
        Department na = t.department(solo, "N/A");
        Company otherCo = t.company(other, sem, "Other " + t.tag);
        Department otherDept = t.department(otherCo, "Ops");

        List<Student> all = new ArrayList<>();
        all.add(t.student(c, sem, "B19A-" + t.tag, "Deployed", it));
        all.add(t.student(c, sem, "B19B-" + t.tag, "Completed", hr));
        all.add(t.student(c, sem, "B19C-" + t.tag, "Deployed", na));
        Student waiting = t.student(c, sem, "B19D-" + t.tag, "Approved", null);
        Student waiting2 = t.student(c, sem, "B19E-" + t.tag, "Approved", null);
        all.add(waiting);
        all.add(waiting2);
        all.add(t.student(c, sem, "B19F-" + t.tag, "For Approval", null));
        Student otherWaiting = t.student(other, sem, "B19G-" + t.tag, "Approved", null);
        em.flush();

        List<CompanyApplication> apps = new ArrayList<>();
        apps.add(app(waiting, it, CompanyApplication.PENDING));
        apps.add(app(waiting, na, CompanyApplication.PENDING));
        apps.add(app(waiting2, hr, CompanyApplication.PENDING));
        apps.add(app(waiting2, it, CompanyApplication.DECLINED));
        apps.add(app(all.get(0), it, CompanyApplication.ACCEPTED));
        apps.add(app(all.get(1), it, CompanyApplication.CANCELLED));
        apps.add(app(otherWaiting, otherDept, CompanyApplication.PENDING));
        em.flush();
        return new World(t, sem, c, other, it, na, all, waiting, waiting2, otherWaiting, apps);
    }

    private CompanyApplication app(Student s, Department d, String status) {
        CompanyApplication a = new CompanyApplication(s.getId(), d.getId());
        a.setStatus(status);
        return applications.save(a);
    }

    /** Para masubok ang isang-beses na trabaho: inaalis ang tala (ibinabalik ng rollback ng test) */
    private RetirePendingApplications.Outcome retireNow() {
        migrations.deleteById(RetirePendingApplications.MIGRATION);
        em.flush();
        RetirePendingApplications.Outcome o = retire.runOnce();
        em.flush();
        em.clear();
        return o;
    }

    private String status(CompanyApplication a) {
        return applications.findById(a.getId()).orElseThrow().getStatus();
    }

    private long notifications(Coordinator c, String type) {
        return ((Number) em.createNativeQuery(
                        "SELECT COUNT(*) FROM coordinator_notifications WHERE coordinator_id = :c AND type = :t")
                .setParameter("c", c.getId()).setParameter("t", type).getSingleResult()).longValue();
    }

    // ---------------------------------------------------------------------
    // 410 sa mga lumang endpoint
    // ---------------------------------------------------------------------

    @Test
    void oldStudentEndpointsAnswerGoneAndWriteNothing() {
        World w = world("s410");
        long before = applications.count();
        List<ResponseEntity<?>> answers = List.of(
                studentProfile.companies(),
                studentCompany.overview(),
                studentCompany.apply(),
                studentCompany.cancel(w.apps().getFirst().getId()));
        for (ResponseEntity<?> r : answers) {
            assertEquals(410, r.getStatusCode().value());
            assertEquals("Applying is now done by your coordinator.", r.getBody());
        }
        em.flush();
        assertEquals(before, applications.count());
        assertEquals(CompanyApplication.PENDING, status(w.apps().getFirst()));
        assertNull(w.waiting().getDepartment());
    }

    @Test
    void oldCoordinatorEndpointsAnswerGoneAndDeployNobody() {
        World w = world("c410");
        Long id = w.apps().getFirst().getId();
        List<ResponseEntity<?>> answers = List.of(
                coordinatorApplications.list(),
                coordinatorApplications.pendingCount(),
                coordinatorApplications.accept(id),
                coordinatorApplications.decline(id));
        for (ResponseEntity<?> r : answers) {
            assertEquals(410, r.getStatusCode().value());
            assertEquals(ApplicationsRemoved.COORDINATOR_MESSAGE, r.getBody());
        }
        em.flush();
        em.clear();
        assertEquals(CompanyApplication.PENDING, status(w.apps().getFirst()));
        Student s = em.find(Student.class, w.waiting().getId());
        assertEquals("Approved", s.getStatus());
        assertNull(s.getDepartment());
    }

    // ---------------------------------------------------------------------
    // Ang isang-beses na pagsasara (RETIRED)
    // ---------------------------------------------------------------------

    @Test
    void retireClosesOnlyPendingDeletesNothingAndPlacesNobody() {
        World w = world("ret");
        long rows = applications.count();
        RetirePendingApplications.Outcome o = retireNow();
        assertTrue(o.retired() >= 4, "at least the 4 pending rows of this test");

        assertEquals(rows, applications.count(), "nothing deleted");
        List<String> expected = List.of(CompanyApplication.RETIRED, CompanyApplication.RETIRED, CompanyApplication.RETIRED,
                CompanyApplication.DECLINED, CompanyApplication.ACCEPTED, CompanyApplication.CANCELLED,
                CompanyApplication.RETIRED);
        assertEquals(expected, w.apps().stream().map(this::status).toList());
        CompanyApplication closed = applications.findById(w.apps().getFirst().getId()).orElseThrow();
        assertNotNull(closed.getReviewedAt());
        assertEquals(RetirePendingApplications.REASON, closed.getDeclineReason());
        // Walang na-deploy, walang nabago sa student
        for (Student s : List.of(w.waiting(), w.waiting2(), w.otherWaiting())) {
            Student now = em.find(Student.class, s.getId());
            assertEquals("Approved", now.getStatus());
            assertNull(now.getDepartment());
        }
        assertEquals(0, applications.findByStatusOrderByIdAsc(CompanyApplication.PENDING).size());
        assertTrue(migrations.existsById(RetirePendingApplications.MIGRATION));
    }

    @Test
    void eachCoordinatorGetsOneNotificationWithTheirOwnCountAndStudentsGetNone() {
        World w = world("note");
        long studentNotes = ((Number) em.createNativeQuery("SELECT COUNT(*) FROM student_notifications").getSingleResult()).longValue();
        retireNow();

        assertEquals(1, notifications(w.c(), RetirePendingApplications.TYPE));
        assertEquals(1, notifications(w.other(), RetirePendingApplications.TYPE));
        String mine = (String) em.createNativeQuery("SELECT message FROM coordinator_notifications WHERE coordinator_id = :c AND type = :t")
                .setParameter("c", w.c().getId()).setParameter("t", RetirePendingApplications.TYPE).getSingleResult();
        String theirs = (String) em.createNativeQuery("SELECT message FROM coordinator_notifications WHERE coordinator_id = :c AND type = :t")
                .setParameter("c", w.other().getId()).setParameter("t", RetirePendingApplications.TYPE).getSingleResult();
        assertTrue(mine.startsWith("3 pending applications were closed"), mine);
        assertTrue(mine.contains("Nobody was placed"));
        assertTrue(theirs.startsWith("1 pending application was closed"), theirs);
        String link = (String) em.createNativeQuery("SELECT link FROM coordinator_notifications WHERE coordinator_id = :c AND type = :t")
                .setParameter("c", w.c().getId()).setParameter("t", RetirePendingApplications.TYPE).getSingleResult();
        assertEquals("/coordinator/students?placement=unplaced", link);
        assertEquals(studentNotes,
                ((Number) em.createNativeQuery("SELECT COUNT(*) FROM student_notifications").getSingleResult()).longValue());
    }

    @Test
    void retireRunsOnlyOnce() {
        World w = world("once");
        retireNow();
        // Bagong PENDING pagkatapos (hal. galing sa lumang bersyon): hindi na ginagalaw sa susunod na start
        CompanyApplication late = app(w.waiting(), w.it(), CompanyApplication.PENDING);
        em.flush();
        RetirePendingApplications.Outcome again = retire.runOnce();
        assertEquals(-1, again.retired());
        em.flush();
        em.clear();
        assertEquals(CompanyApplication.PENDING, status(late));
        assertEquals(1, notifications(w.c(), RetirePendingApplications.TYPE), "no second notification");
    }

    // ---------------------------------------------------------------------
    // Walang numerong nagbabago
    // ---------------------------------------------------------------------

    /** Lahat ng numerong nakikita ng coordinator at ng student, bilang JSON */
    private Map<String, String> snapshot(World w) {
        Long cid = w.c().getId();
        Long sid = w.sem().getId();
        AnalyticsService.Scope sc = AnalyticsService.Scope.semester(cid, sid);
        Map<String, Object> parts = new LinkedHashMap<>();
        parts.put("dashboard", dashboard.dashboard(sid, auth(w.c())).getBody());
        parts.put("todo", todo.todo(sid, auth(w.c())).getBody());
        parts.put("analytics.overview", analytics.overview(sc));
        parts.put("analytics.requirements", analytics.requirements(sc));
        parts.put("analytics.hours", analytics.hours(sc));
        parts.put("analytics.evaluations", analytics.evaluations(sc));
        parts.put("analytics.companies", analytics.companies(sc));
        parts.put("analytics.trends", analytics.trends(sc));
        parts.put("analytics.activity", analytics.activity(cid, sid, true));
        parts.put("students", students.list(sid, auth(w.c())).getBody());
        parts.put("companies (slots, filled, deployed)", companies.list(sid, auth(w.c())).getBody());
        parts.put("company information", companyInfo.page(cid, sid,
                new Filter(null, null, null, null, "all", null, null, null), 0, 50));
        for (Student s : w.all()) {
            StudentProgressController.Me me = (StudentProgressController.Me) progress.me(auth(s)).getBody();
            assertNotNull(me);
            // Ang porsiyento at ang bilang ng requirement (hindi ang timeline)
            parts.put("progress " + s.getStudentNumber(), Map.of("overall", me.overall(), "categories", me.categories()));
        }
        Map<String, String> out = new LinkedHashMap<>();
        // Ang oras ng paggawa (generatedAt) lang ang inaalis: iba-iba sa bawat tawag
        parts.forEach((k, v) -> out.put(k, json.writeValueAsString(v)
                .replaceAll("\"generatedAt\":\"[^\"]*\"", "\"generatedAt\":\"-\"")));
        return out;
    }

    @Test
    void everyNumberIsTheSameBeforeAndAfterAndWithoutApplications() {
        World w = world("eq");
        em.flush();
        em.clear();
        Map<String, String> before = snapshot(w);

        retireNow();
        Map<String, String> afterRetire = snapshot(w);
        for (String k : before.keySet()) assertEquals(before.get(k), afterRetire.get(k), k);

        // Kahit walang application row: pareho pa rin (walang numerong bumibilang sa kanila)
        em.createNativeQuery("DELETE FROM company_applications WHERE student_id IN (:ids)")
                .setParameter("ids", w.apps().stream().map(CompanyApplication::getStudentId).distinct().toList())
                .executeUpdate();
        em.flush();
        em.clear();
        Map<String, String> without = snapshot(w);
        for (String k : before.keySet()) assertEquals(before.get(k), without.get(k), k);

        // Mga inaasahang halaga (para hindi pumasa ang test kapag parehong mali)
        AnalyticsService.Scope sc = AnalyticsService.Scope.semester(w.c().getId(), w.sem().getId());
        assertEquals(3, analytics.overview(sc).kpis().placed());
        assertTrue(analytics.activity(w.c().getId(), w.sem().getId(), true).applications().isEmpty());
        assertEquals(0, ((CoordinatorTodoController.Todo) todo.todo(w.sem().getId(), auth(w.c())).getBody()).pendingApplications());
    }

    @Test
    void progressPercentAndRequirementCountsDoNotDependOnTheJourneyStep() {
        World w = world("prog");
        em.flush();
        em.clear();
        for (Student s : w.all()) {
            StudentProgressController.Me me = (StudentProgressController.Me) progress.me(auth(s)).getBody();
            assertNotNull(me);
            // Ang overall ay galing sa mga category lang (iisang formula sa Students, Tracking at Analytics)
            assertEquals(StudentProgressService.overall(me.categories()), me.overall());
            assertEquals(7, me.journey().size());
            assertTrue(me.journey().stream().noneMatch(st -> st.key().equals("applied")));
        }
        StudentProgressController.Me waiting = (StudentProgressController.Me) progress.me(auth(w.waiting())).getBody();
        assertEquals("Your coordinator will assign your company.", waiting.journey().get(2).detail());
    }

    @Test
    void deployStillWorksAndSlotsCountOnlyPlacedStudents() {
        World w = world("dep");
        retireNow();
        Student s = em.find(Student.class, w.waiting().getId());
        Department it = em.find(Department.class, w.it().getId());
        Coordinator c = em.find(Coordinator.class, w.c().getId());
        // 1 sa IT bago mag-deploy; ang mga RETIRED/PENDING ay hindi nakareserba
        assertEquals(1L, em.createNativeQuery("SELECT COUNT(*) FROM students WHERE department_id = :d")
                .setParameter("d", it.getId()).getSingleResult() instanceof Number n ? n.longValue() : -1);
        deployment.deploy(c, s, it.getCompany().getId(), it.getId(), null, null, null);
        em.flush();
        em.clear();
        Student now = em.find(Student.class, w.waiting().getId());
        assertEquals("Deployed", now.getStatus());
        assertEquals(it.getId(), now.getDepartment().getId());
    }

    // ---------------------------------------------------------------------
    // Ibang bahagi
    // ---------------------------------------------------------------------

    @Test
    void analyticsExportHasNoApplicationsSheet() throws Exception {
        World w = world("xls");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        AnalyticsExportService.Result r = analyticsExport.writeWorkbook(
                AnalyticsService.Scope.semester(w.c().getId(), w.sem().getId()), "Test", out);
        assertFalse(r.rows().containsKey("Applications"));
        try (var wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new java.io.ByteArrayInputStream(out.toByteArray()))) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) assertNotEquals("Applications", wb.getSheetName(i));
        }
    }

    @Test
    void approvedCompanyRequestNoLongerTellsTheStudentToApply() {
        World w = world("req");
        Company acme = em.find(Department.class, w.it().getId()).getCompany();
        Department asked = w.t().department(acme, "Design");
        asked.setStatus("pending");
        asked.setRequestedByStudentId(w.waiting().getId());
        em.flush();

        assertEquals(200, requests.approve(asked.getId(), auth(w.c())).getStatusCode().value());
        em.flush();
        String message = (String) em.createNativeQuery(
                        "SELECT message FROM student_notifications WHERE student_id = :s AND type = 'COMPANY_REQUEST_APPROVED'")
                .setParameter("s", w.waiting().getId()).getSingleResult();
        assertTrue(message.endsWith("is now in the list. Your coordinator can place you there."), message);
        assertFalse(message.toLowerCase().contains("apply"));
        assertFalse(StatusNotifier.APPROVED_MESSAGE.toLowerCase().contains("apply"));
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.dto.AnalyticsDtos.*;
import com.iodev.practicum.dto.DashboardDtos;
import com.iodev.practicum.model.*;
import com.iodev.practicum.service.AnalyticsService.Scope;
import com.iodev.practicum.util.SchoolYears;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Analytics sa totoong MySQL (native SQL): tamang bilang sa bawat saklaw (semester, school year, All time), at walang
 * nakikita ang isang coordinator sa datos ng iba. Nasa transaction na ibinabalik (rollback) pagkatapos ng bawat test.
 */
@SpringBootTest
@Transactional
class AnalyticsServiceTest {

    @Autowired private AnalyticsService analytics;
    @Autowired private SubmissionTimeliness timeliness;
    @Autowired private com.iodev.practicum.repository.StudentRepository studentRepository;
    @PersistenceContext private EntityManager em;

    private String year;
    private Semester sem, sem2, odd;
    private Coordinator a, b;
    private Company companyA, companyA2, companyB;
    private Student a1, a2;
    private DocumentRequirement reqA;

    @BeforeEach
    void seed() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        // Taon na hindi magagamit ng totoong datos
        int y = 2100 + (int) (Math.random() * 800);
        year = y + "-" + (y + 1);
        Director director = new Director();
        director.setFullname("Test Director");
        director.setEmail("dir-" + tag + "@test.local");
        director.setPassword("x");
        em.persist(director);
        College college = new College();
        college.setDirector(director);
        college.setName("Test College " + tag);
        college.setAbbreviation("T" + tag);
        college.setDean("Dean");
        college.setIsArchived(false);
        em.persist(college);
        Program program = new Program();
        program.setCollege(college);
        program.setName("Test Program " + tag);
        program.setAbbreviation("P" + tag);
        program.setProgramHead("Head");
        program.setIsArchived(false);
        em.persist(program);
        sem = semester("First Semester, " + year);
        sem2 = semester("Second Semester, " + year);
        odd = semester("Summer Test " + tag); // walang taon sa pangalan

        a = coordinator(program, "a-" + tag);
        b = coordinator(program, "b-" + tag);
        companyA = company(a, sem, "Alpha " + tag);
        companyA2 = company(a, sem2, "Alpha " + tag); // parehong company, ibang semester (ibang id)
        // Ibang coordinator, parehong pangalan: hindi dapat mapasama sa akin
        companyB = company(b, sem, "Alpha " + tag);
        Department deptA = department(companyA);
        Department deptA2 = department(companyA2);
        Department deptB = department(companyB);

        a1 = student(a, sem, "X", "Deployed", deptA, "300", "486");
        a2 = student(a, sem, "X", "Completed", deptA, "486", "486");
        student(a, sem, "Y", "", null, "0", null);
        Student archived = student(a, sem, "Y", "Deployed", deptA, "10", "486");
        archived.setIsArchived(true);
        student(a, sem2, "X", "Completed", deptA2, "486", "486");
        student(a, odd, "Z", "Approved", null, "0", "486");
        student(b, sem, "Z", "Deployed", deptB, "100", "486");
        student(b, sem, "Z", "Approved", deptB, "0", "486");

        reqA = new DocumentRequirement();
        reqA.setCoordinator(a);
        reqA.setSemester(sem);
        reqA.setTitle("Resume " + tag);
        reqA.setType("pre");
        reqA.setIsArchived(false);
        reqA.setDueDate(Timestamp.valueOf(LocalDateTime.now().plusDays(1)));
        em.persist(reqA);
        attachment(reqA, a1, "Checked");
        attachment(reqA, a2, "For Checking");
        upload(a1, reqA.getId());
        upload(a2, reqA.getId());
        em.flush();
        // Huling upload ni a2: lampas na sa due date
        em.createNativeQuery("UPDATE submission_files SET created_at = :t WHERE student_id = :s")
                .setParameter("t", Timestamp.valueOf(LocalDateTime.now().plusDays(3)))
                .setParameter("s", a2.getId()).executeUpdate();

        registration(a, sem, "VERIFIED", a1.getId(), true);
        registration(a, sem, "EMAIL_PENDING", null, false);
        registration(a, sem2, "VERIFIED", null, false);
        em.flush();
    }

    private Scope semester(Coordinator c, Semester s) {
        return analytics.scope(c.getId(), "semester", null, s.getId(), null, null);
    }

    @Test
    void overviewCountsOnlyMyActiveStudents() {
        Overview o = analytics.overview(semester(a, sem));
        assertEquals(3, o.kpis().students()); // ang naka-archive ay hindi kasama
        assertEquals(2, o.kpis().placed());
        assertEquals(1, o.kpis().completed());
        assertEquals(1, value(o.byStatus(), "For Approval"));
        assertEquals(2, value(o.bySection(), "X"));
        assertEquals(1, value(o.bySection(), "Y"));
        // a1 300/486, a2 486/486 -> karaniwan (61.7% + 100%) / 2; a3 walang training duration
        assertEquals(2, o.kpis().hoursBase());
        assertEquals(1, o.kpis().noRequiredHours());
        assertEquals(80.9, o.kpis().hoursAvgPct(), 0.1);
        assertEquals(1, o.kpis().reqChecked());
        assertEquals(3, o.kpis().reqExpected());
        assertEquals("semester", o.scope().kind());
    }

    @Test
    void anotherCoordinatorSeesNothingOfMine() {
        Overview other = analytics.overview(semester(b, sem));
        assertEquals(2, other.kpis().students());
        assertEquals(0, other.kpis().reqExpected());
        // Kahit gamitin ang company ko, wala siyang makikita
        Overview leak = analytics.overview(analytics.scope(b.getId(), "semester", null, sem.getId(), null, companyA.getId()));
        assertEquals(0, leak.kpis().students());
        assertTrue(analytics.requirements(semester(b, sem)).timeliness().isEmpty());
        Activity act = analytics.activity(b.getId(), sem.getId(), true);
        // Batch 16: Account status ng b: ang 2 niyang student lang
        assertEquals(2.0, act.accountStatus().stream().mapToDouble(x -> x.value()).sum());
        assertTrue(act.perRequirement().isEmpty());
        Filters f = analytics.filters(semester(b, sem));
        assertTrue(f.companies().stream().noneMatch(c -> c.id().equals(companyA.getId())));
        // Sa All time, ang mga semester ko lang ang kasama ng b ay ang kanya
        Scope all = analytics.scope(b.getId(), "all", null, null, null, null);
        assertEquals(List.of(sem.getId()), all.semesterIds());
        assertEquals(2, analytics.overview(all).kpis().students());
    }

    @Test
    void filtersNarrowEveryCount() {
        Overview x = analytics.overview(analytics.scope(a.getId(), "semester", null, sem.getId(), "X", null));
        assertEquals(2, x.kpis().students());
        assertNull(x.kpis().previousStudents()); // walang "vs previous" kapag may filter
        Overview inCompany = analytics.overview(analytics.scope(a.getId(), "semester", null, sem.getId(), null, companyA.getId()));
        assertEquals(2, inCompany.kpis().students());
    }

    @Test
    void schoolYearsComeFromTheSemesterNameAndUnparsedOnesAreKept() {
        Scopes s = analytics.scopes(a.getId());
        SchoolYearOption y = s.schoolYears().stream().filter(o -> o.key().equals(year)).findFirst().orElseThrow();
        assertEquals(2, y.semesterIds().size());
        assertTrue(y.semesterIds().containsAll(List.of(sem.getId(), sem2.getId())));
        SchoolYearOption none = s.schoolYears().stream().filter(o -> o.key().equals(SchoolYears.UNSPECIFIED)).findFirst().orElseThrow();
        assertEquals("Unspecified school year", none.label());
        assertEquals(List.of(odd.getId()), none.semesterIds());
        // Ang walang taon ay nasa dulo
        assertEquals(SchoolYears.UNSPECIFIED, s.schoolYears().getLast().key());
        assertEquals(3, s.semesters().size());
    }

    @Test
    void yearAndAllTimeScopesAddUpMySemestersOnly() {
        Scope yr = analytics.scope(a.getId(), "year", year, null, null, null);
        assertEquals(2, yr.semesterIds().size());
        Overview oy = analytics.overview(yr);
        assertEquals(4, oy.kpis().students()); // 3 sa sem + 1 sa sem2
        assertEquals(2, oy.kpis().completed());
        assertNull(oy.kpis().previousStudents());
        assertEquals(2, oy.kpis().semesters());

        Scope all = analytics.scope(a.getId(), "all", null, null, null, null);
        Overview oa = analytics.overview(all);
        assertEquals(5, oa.kpis().students()); // kasama ang semester na walang taon
        assertEquals(3, oa.kpis().semesters());
        assertEquals("All time", oa.scope().label());

        Scope unspecified = analytics.scope(a.getId(), "year", SchoolYears.UNSPECIFIED, null, null, null);
        assertEquals(1, analytics.overview(unspecified).kpis().students());
    }

    @Test
    void companyFilterMatchesByNameAcrossSemestersButNeverAnotherCoordinator() {
        Overview mine = analytics.overview(analytics.scope(a.getId(), "year", year, null, null, companyA.getId()));
        assertEquals(3, mine.kpis().students()); // a1, a2 (sem) + 1 sa sem2; hindi ang 2 ng b na "Alpha" din
        Companies c = analytics.companies(analytics.scope(a.getId(), "all", null, null, null, null));
        assertEquals(1, c.perCompany().size()); // iisang "Alpha" kahit dalawang semester
        assertEquals(3, c.perCompany().getFirst().value());
        // Ang company id ko sa b: walang makikita
        assertEquals(0, analytics.overview(analytics.scope(b.getId(), "all", null, null, null, companyA2.getId())).kpis().students());
    }

    @Test
    void trendsHaveOneRowPerSemester() {
        Trends t = analytics.trends(analytics.scope(a.getId(), "all", null, null, null, null));
        assertEquals(3, t.rows().size());
        TrendRow first = t.rows().stream().filter(r -> r.semesterId().equals(sem.getId())).findFirst().orElseThrow();
        assertEquals(3, first.students());
        assertEquals(2, first.placed());
        // Batch 12: deployed o completed ÷ Approved o higit pa (ang For Approval ay hindi kasama sa hinahatian)
        assertEquals(2, first.approvedOrHigher());
        assertEquals(100.0, first.placementPct(), 0.1);
        assertEquals(1, first.companies());
        TrendRow second = t.rows().stream().filter(r -> r.semesterId().equals(sem2.getId())).findFirst().orElseThrow();
        assertEquals(100.0, second.completionPct(), 0.1);
        assertEquals(year, second.schoolYear());
    }

    @Test
    void onTimeVsLateUsesTheDashboardDefinition() throws Exception {
        Requirements r = analytics.requirements(semester(a, sem));
        Stack row = r.timeliness().stream().filter(s -> s.label().equals(reqA.getTitle())).findFirst().orElseThrow();
        assertEquals(1.0, row.values().get("onTime"));   // a1: Checked, huling upload bago ang due date
        assertEquals(1.0, row.values().get("late"));     // a2: huling upload lampas sa due date
        assertEquals(1.0, row.values().get("notYetDue")); // a3: wala pa, hindi pa due
        assertEquals(0.0, row.values().get("missing"));

        // Parehong bilang ng Dashboard (Submissions overview)
        List<Student> students = studentRepository.findForTracking(a.getId(), sem.getId());
        Method m = Class.forName("com.iodev.practicum.controller.CoordinatorDashboardController")
                .getDeclaredMethod("submissions", List.class);
        m.setAccessible(true);
        DashboardDtos.Submissions dash = (DashboardDtos.Submissions) m.invoke(null,
                timeliness.items(a.getId(), sem.getId(), students));
        assertEquals(dash.requirements().onTime(), r.requirements().onTime());
        assertEquals(dash.requirements().late(), r.requirements().late());
        assertEquals(dash.requirements().missing(), r.requirements().missing());
        assertEquals(dash.requirements().notYetDue(), r.requirements().notYetDue());
    }

    @Test
    void activityHasTheSemesterWork() {
        Activity act = analytics.activity(a.getId(), sem.getId(), true);
        Stack row = act.perRequirement().stream().filter(s -> s.label().equals(reqA.getTitle())).findFirst().orElseThrow();
        assertEquals(1.0, row.values().get("checked"));
        assertEquals(1.0, row.values().get("forChecking"));
        assertEquals(1.0, row.values().get("missing"));
        assertEquals(List.of("Requirements", "Weekly reports", "DTR", "Evaluations"), act.heatmap().rows());
        long uploads = act.heatmap().cells().getFirst().stream().mapToLong(Long::longValue).sum();
        assertEquals(2, uploads);
        // Batch 16: Account status: lahat ng student ng semester (kasama ang archived), at ang registrations sa
        // fixture ay walang epekto sa anumang bilang
        long all = em.createQuery("select count(s) from Student s where s.coordinator.id = :c and s.semester.id = :s", Long.class)
                .setParameter("c", a.getId()).setParameter("s", sem.getId()).getSingleResult();
        assertEquals((double) all, act.accountStatus().stream().mapToDouble(x -> x.value()).sum());
        assertEquals(List.of("Not registered", "Imported, first login pending", "Temporary password", "Password expired",
                "Waiting for email verification", "Waiting for your verification",
                "Registered", "Disabled", "Archived"), act.accountStatus().stream().map(x -> x.label()).toList());
    }

    @Test
    void hoursBuckets() {
        Hours h = analytics.hours(semester(a, sem));
        assertEquals(1, value(h.progressBuckets(), "50-74%"));
        assertEquals(1, value(h.progressBuckets(), "100%"));
        assertEquals(1, value(h.progressBuckets(), "No required hours"));
    }

    // ---------------------------------------------------------------------

    private static double value(List<Slice> slices, String label) {
        return slices.stream().filter(s -> s.label().equals(label)).mapToDouble(Slice::value).sum();
    }

    private Semester semester(String name) {
        Semester s = new Semester();
        s.setSemester(name);
        s.setIsDefault(false);
        s.setIsArchived(false);
        em.persist(s);
        return s;
    }

    private Coordinator coordinator(Program program, String tag) {
        User u = new User();
        u.setFullname("Coordinator " + tag);
        u.setEmail(tag + "@test.local");
        u.setPassword("x");
        u.setRoleAs(Role.COORDINATOR);
        u.setIsArchived(false);
        em.persist(u);
        Coordinator c = new Coordinator();
        c.setUser(u);
        c.setProgram(program);
        c.setType(CoordinatorType.STAFF);
        c.setEmployeeNumber("E-" + tag);
        em.persist(c);
        return c;
    }

    private Company company(Coordinator c, Semester s, String name) {
        Company co = new Company();
        co.setCoordinator(c);
        co.setSemester(s);
        co.setName(name);
        co.setAddress("Address");
        co.setContactNumber("0900");
        co.setImsupFullname("Supervisor");
        co.setImsupPosition("Manager");
        co.setIsArchived(false);
        em.persist(co);
        return co;
    }

    private Department department(Company co) {
        Department d = new Department();
        d.setCompany(co);
        d.setName("IT");
        d.setSlots(5);
        d.setStatus("Active");
        d.setIsArchived(false);
        em.persist(d);
        return d;
    }

    private Student student(Coordinator c, Semester s, String section, String status, Department d, String rendered,
                            String required) {
        Student st = new Student();
        st.setCoordinator(c);
        st.setSemester(s);
        st.setSubjectCode(section);
        st.setOjtSubjectCode(section); // Batch 16: ang mga grupo ay ayon sa Subject code
        st.setStudentNumber("S-" + UUID.randomUUID().toString().substring(0, 8));
        st.setFirstname("Juan");
        st.setLastname("Cruz");
        st.setGender("Male");
        st.setStatus(status);
        st.setDepartment(d);
        st.setRenderedHours(new BigDecimal(rendered));
        st.setTrainingDuration(required == null ? null : new BigDecimal(required));
        st.setPassword("x");
        st.setIsArchived(false);
        st.setIsVerified(true);
        st.setMustChangePassword(false);
        em.persist(st);
        return st;
    }

    private void attachment(DocumentRequirement r, Student s, String status) {
        DocumentRequirementAttachment att = new DocumentRequirementAttachment();
        att.setDocumentRequirement(r);
        att.setStudent(s);
        att.setStatus(status);
        em.persist(att);
    }

    private void upload(Student s, Long refId) {
        SubmissionFile f = new SubmissionFile();
        f.setStudentId(s.getId());
        f.setScope("requirement");
        f.setRefId(refId);
        f.setKind("FILE");
        f.setName("file.pdf");
        f.setPath("x/file.pdf");
        em.persist(f);
    }

    private void registration(Coordinator c, Semester s, String status, Long studentId, boolean manual) {
        StudentRegistration r = new StudentRegistration();
        r.setCoordinator(c);
        r.setSemester(s);
        r.setStudentNumber("R-" + UUID.randomUUID().toString().substring(0, 8));
        r.setLastname("Reyes");
        r.setFirstname("Ana");
        r.setGender("Female");
        r.setCourse("BSIT 4A");
        r.setEmail(UUID.randomUUID() + "@test.local");
        r.setPasswordHash("x");
        r.setStatus(status);
        r.setStudentId(studentId);
        if (manual) r.setManuallyVerifiedAt(LocalDateTime.now());
        em.persist(r);
    }
}

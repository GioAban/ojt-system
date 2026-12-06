package com.iodev.practicum.service;

import com.iodev.practicum.controller.StudentManagementController;
import com.iodev.practicum.controller.StudentProfileController;
import com.iodev.practicum.dto.ReportDtos.Data;
import com.iodev.practicum.dto.ReportDtos.StudentRow;
import com.iodev.practicum.dto.StudentManagementDtos.StudentCreateRequest;
import com.iodev.practicum.dto.StudentManagementDtos.StudentCreated;
import com.iodev.practicum.dto.StudentProfileDtos.HomeResponse;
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

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 15: ang bagong student ay nasa datos ng mga report (kahit Not registered o walang company), tama pa rin ang
 * saklaw (coordinator at semester), ang bilang para sa Company information, at ang pangalan ng coordinator sa Home.
 * Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class Batch15Test {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentManagementController management;
    @Autowired private StudentProfileController studentProfile;
    @Autowired private ReportSourceService reports;
    @Autowired private CompanyInfoListService companyInfo;

    private static Authentication auth(String email) {
        return new UsernamePasswordAuthenticationToken(email, null, List.of());
    }

    private record Setup(TestData t, Semester sem, Coordinator c, Department dept) {}

    private Setup setup(String name) {
        TestData t = new TestData(em);
        Semester sem = t.semester("B15 " + name + " " + t.tag);
        Coordinator c = t.coordinator(name);
        Company co = t.company(c, sem, "B15 Co " + t.tag);
        Department d = t.department(co, "IT");
        em.flush();
        return new Setup(t, sem, c, d);
    }

    /** "+ Add student": record = Not registered; login = may email at password */
    private Student add(Setup s, String number, String account, String email) {
        StudentCreateRequest r = new StudentCreateRequest(s.sem().getId(), number, "Newlast", "Newfirst", null,
                "Female", "4th Year", "BSIT 4A", email, null, null, account, true);
        ResponseEntity<?> res = management.create(r, auth(s.c().getUser().getEmail()));
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        em.flush();
        return em.find(Student.class, ((StudentCreated) res.getBody()).row().id());
    }

    private static Set<Long> ids(Data d) {
        return d.students().stream().map(StudentRow::id).collect(Collectors.toSet());
    }

    @Test
    void aJustAddedStudentIsInTheReportDataWhetherRegisteredOrNot() {
        Setup s = setup("src");
        Student placed = s.t().student(s.c(), s.sem(), "B15-P-" + s.t().tag, "Deployed", s.dept());
        Student record = add(s, "B15-R-" + s.t().tag, "record", null);
        Student login = add(s, "B15-L-" + s.t().tag, "login", "b15-login-" + s.t().tag + "@test.local");
        assertEquals(Student.NOT_REGISTERED, record.getAccountState());
        // Batch 16: ang "Create a login now" ay pansamantalang password (setup sa unang sign in)
        assertEquals(Student.IMPORTED, login.getAccountState());

        Data d = reports.data(s.c(), s.sem().getId());
        assertEquals(Set.of(placed.getId(), record.getId(), login.getId()), ids(d));
        // Walang company: kasama pa rin, blangko ang company (sa Annex D: "No HTE yet")
        StudentRow r = d.students().stream().filter(x -> x.id().equals(record.getId())).findFirst().orElseThrow();
        assertNull(r.companyId());
        assertNull(r.departmentId());
        // Pareho sa mga listahan (lists)
        assertEquals(3, reports.lists(s.c(), s.sem().getId()).students().size());
    }

    @Test
    void scopingHoldsAndArchivedStudentsAreCountedNotListed() {
        Setup s = setup("scope");
        Student mine = s.t().student(s.c(), s.sem(), "B15-M-" + s.t().tag, "Approved", null);
        Student archived = s.t().student(s.c(), s.sem(), "B15-A-" + s.t().tag, "Approved", null);
        archived.setIsArchived(true);
        Coordinator other = s.t().coordinator("other");
        Student theirs = s.t().student(other, s.sem(), "B15-O-" + s.t().tag, "Approved", null);
        Semester otherSem = s.t().semester("B15 other " + s.t().tag);
        Student elsewhere = s.t().student(s.c(), otherSem, "B15-E-" + s.t().tag, "Approved", null);
        em.flush();

        Data d = reports.data(s.c(), s.sem().getId());
        assertEquals(Set.of(mine.getId()), ids(d));
        assertEquals(1, d.archivedCount());
        assertFalse(ids(d).contains(theirs.getId()));
        assertFalse(ids(d).contains(elsewhere.getId()));
        assertEquals(1, reports.data(other, s.sem().getId()).students().size());
    }

    @Test
    void companyInformationSaysWhoIsNotShown() {
        Setup s = setup("info");
        s.t().student(s.c(), s.sem(), "B15-D-" + s.t().tag, "Deployed", s.dept());
        s.t().student(s.c(), s.sem(), "B15-AP-" + s.t().tag, "Approved", s.dept());
        add(s, "B15-N-" + s.t().tag, "record", null);
        Coordinator other = s.t().coordinator("other2");
        s.t().student(other, s.sem(), "B15-X-" + s.t().tag, "Approved", null);
        em.flush();

        CompanyInfoListService.Filter all = new CompanyInfoListService.Filter(null, null, null, null, null, null, null);
        CompanyInfoListService.Page page = companyInfo.page(s.c().getId(), s.sem().getId(), all, 0, 10);
        assertEquals(1, page.total(), "default: Deployed + Completed only");
        assertEquals(1, page.unplacedCount(), "the new student has no company yet");
        assertEquals(1, page.hiddenByStatus(), "the Approved student with a company is hidden by the Status filter");

        CompanyInfoListService.Filter everyone = new CompanyInfoListService.Filter(null, null, null, null, "all", null, null);
        CompanyInfoListService.Page shown = companyInfo.page(s.c().getId(), s.sem().getId(), everyone, 0, 10);
        assertEquals(2, shown.total());
        assertEquals(0, shown.hiddenByStatus());
        assertEquals(1, shown.unplacedCount());
    }

    @Test
    void homeShowsTheCoordinatorsName() {
        Setup s = setup("home");
        Student st = s.t().student(s.c(), s.sem(), "B15-H-" + s.t().tag, "Approved", null);
        em.flush();
        ResponseEntity<?> res = studentProfile.requirements(auth(st.getEmail()));
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        HomeResponse home = (HomeResponse) res.getBody();
        assertNotNull(home);
        assertEquals(s.c().getUser().getFullname().trim(), home.coordinatorName());
        assertEquals(s.sem().getSemester(), home.semester());

        // Walang coordinator: null (sa Home: "No coordinator yet", hindi error)
        Student none = new Student();
        assertNull(StudentProfileController.coordinatorName(none));
        none.setCoordinator(new Coordinator());
        assertNull(StudentProfileController.coordinatorName(none));
    }
}

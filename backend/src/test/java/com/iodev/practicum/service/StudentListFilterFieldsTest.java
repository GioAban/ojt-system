package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.util.EvaluationAccess;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Filter ng Subject code at Sex at birth sa mga listahan ng student ng coordinator: bawat list response ay may
 * ojtSubjectCode at gender (dagdag lang; walang ibang nagbago). GAWA-GAWANG datos lang (tag sf-…) sa sariling
 * semester ng test; binubura ng TestPurge pagkatapos.
 */
@SpringBootTest
@AutoConfigureMockMvc
class StudentListFilterFieldsTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;

    private final JsonMapper json = JsonMapper.builder().build();
    private TestData t;
    private Coordinator c;
    private Semester sem;
    private Student female;
    private Student male;
    private Student blank;
    private DocumentRequirement pre;
    private DocumentRequirement midterm;
    private MonthlyWeeklyReport week;
    private MonthlyDtr month;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            c = t.coordinator("sf");
            sem = t.semester("SF Filters " + t.tag);
            Department d = t.department(t.company(c, sem, "SF Company"), "IT");
            female = t.student(c, sem, "2099-sf-1-" + t.tag, "Deployed", d);
            female.setGender("Female");
            female.setOjtSubjectCode("C223-C224");
            male = t.student(c, sem, "2099-sf-2-" + t.tag, "Deployed", d);
            male.setGender("Male");
            male.setOjtSubjectCode("C225");
            // Walang Subject code, at blangko ang Sex at birth (NOT NULL ang column, pero puwedeng walang laman)
            blank = t.student(c, sem, "2099-sf-3-" + t.tag, "Deployed", d);
            blank.setGender("");
            blank.setOjtSubjectCode(null);
            pre = requirement("SF Medical certificate", null, "pre");
            midterm = requirement("Midterm Evaluation", EvaluationAccess.MIDTERM, EvaluationAccess.TYPE);
            week = new MonthlyWeeklyReport();
            week.setCoordinator(c);
            week.setSemester(sem);
            week.setMonthFrom(Date.valueOf(LocalDate.of(2099, 3, 2)));
            week.setMonthTo(Date.valueOf(LocalDate.of(2099, 3, 7)));
            week.setIsArchived(false);
            em.persist(week);
            month = new MonthlyDtr();
            month.setCoordinator(c);
            month.setSemester(sem);
            month.setMonth("March 2099");
            em.persist(month);
        });
    }

    @AfterEach
    void cleanUp() {
        TestPurge.purge(jdbc, List.of(sem.getId()), List.of(c.getId()), List.of(c.getUser().getId()),
                t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id = ?", t.program.getCollege().getDirector().getId());
    }

    @Test
    void everyStudentListCarriesTheSubjectCodeAndSexAtBirth() throws Exception {
        Long s = sem.getId();
        Map<String, String> lists = new LinkedHashMap<>();
        // Tracking (grid at phone cards) at ang mga sub-view nito
        lists.put("/api/coordinator/tracking?semesterId=" + s + "&type=pre", "students");
        lists.put("/api/coordinator/tracking/evaluation?semesterId=" + s + "&key=" + EvaluationAccess.MIDTERM, "students");
        lists.put("/api/coordinator/review/weekly?semesterId=" + s, "students");
        lists.put("/api/coordinator/review/dtr?semesterId=" + s, "students");
        // Students (Student Management): dati nang mayroon, sinusuri pa rin
        lists.put("/api/coordinator/student-management?semesterId=" + s, "students");
        // Student work: Initial/Pre/Post at mga evaluation (iisang endpoint), Weekly report at DTR
        lists.put("/api/coordinator/requirements/" + pre.getId() + "/submissions", "students");
        lists.put("/api/coordinator/requirements/" + midterm.getId() + "/submissions", "students");
        lists.put("/api/coordinator/requirements/weekly/" + week.getId() + "/submissions", "students");
        lists.put("/api/coordinator/requirements/dtr/" + month.getId() + "/submissions", "students");

        for (Map.Entry<String, String> e : lists.entrySet()) {
            String url = e.getKey();
            JsonNode students = body(ok(send(get(url), tok(c)))).get(e.getValue());
            assertNotNull(students, url);
            JsonNode f = row(students, female, url);
            assertEquals("C223-C224", f.get("ojtSubjectCode").asString(), url);
            assertEquals("Female", f.get("gender").asString(), url);
            JsonNode m = row(students, male, url);
            assertEquals("C225", m.get("ojtSubjectCode").asString(), url);
            assertEquals("Male", m.get("gender").asString(), url);
            // Walang laman: naroon ang field (ang "No subject code" / "Not set" sa filter)
            JsonNode b = row(students, blank, url);
            assertTrue(b.has("ojtSubjectCode") && b.get("ojtSubjectCode").isNull(), url + ": no subject code");
            assertTrue(b.has("gender"), url + ": sex at birth field");
            assertEquals("", b.get("gender").asString(), url + ": blank sex at birth");
            // Lahat ng student ay naroon pa rin (walang filter sa server)
            assertEquals(3, students.size(), url);
        }
    }

    // ---------------------------------------------------------------- helpers

    private DocumentRequirement requirement(String title, String key, String type) {
        DocumentRequirement r = new DocumentRequirement();
        r.setCoordinator(c);
        r.setSemester(sem);
        r.setTitle(title);
        r.setType(type);
        r.setSystemKey(key);
        r.setIsArchived(false);
        r.setCreatedAt(new Timestamp(System.currentTimeMillis()));
        em.persist(r);
        return r;
    }

    private static JsonNode row(JsonNode students, Student s, String url) {
        for (JsonNode r : students) {
            JsonNode id = r.has("studentId") ? r.get("studentId") : r.get("id");
            if (id != null && id.asLong() == s.getId()) return r;
        }
        throw new AssertionError(url + ": student " + s.getId() + " is not in the list");
    }

    private MvcResult ok(MvcResult r) throws Exception {
        assertEquals(200, code(r), text(r));
        return r;
    }

    private String tok(Coordinator x) { return jwt.generateToken(x.getUser().getEmail()); }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer) throws Exception {
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        return mvc.perform(req).andReturn();
    }

    private static int code(MvcResult r) { return r.getResponse().getStatus(); }
    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(StandardCharsets.UTF_8); }
    private JsonNode body(MvcResult r) throws Exception { return json.readTree(text(r)); }
}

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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Ang avatar sa review ng ipinasa ng student: ang mga review response ay may photoVersion (null kapag walang photo),
 * at ang photo mismo ay sa dating endpoint pa rin (sariling coordinator lang). GAWA-GAWANG datos lang (tag pm-…)
 * sa sariling semester ng test; binubura ng TestPurge pagkatapos.
 */
@SpringBootTest
@AutoConfigureMockMvc
class StudentPhotoReviewTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private RequirementStorage storage;

    private final JsonMapper json = JsonMapper.builder().build();
    private TestData t;
    private Director director;
    private Coordinator c;
    private Coordinator otherC;
    private Semester sem;
    private Student withPhoto;
    private Student noPhoto;
    private DocumentRequirement pre;
    private DocumentRequirement midterm;
    private MonthlyWeeklyReport week;
    private MonthlyDtr month;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            director = new Director();
            director.setFullname("Director " + t.tag);
            director.setEmail("pm-dir-" + t.tag + "@test.local");
            director.setPassword("x");
            em.persist(director);
            c = t.coordinator("pm");
            otherC = t.coordinator("pmo");
            sem = t.semester("PM Photo " + t.tag);
            Department d = t.department(t.company(c, sem, "PM Company"), "IT");
            withPhoto = registered(t.student(c, sem, "2099-pm-1-" + t.tag, "Deployed", d));
            noPhoto = registered(t.student(c, sem, "2099-pm-2-" + t.tag, "Deployed", d));
            pre = requirement("PM Medical certificate", null, "pre");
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
    void cleanUp() throws Exception {
        List<String> keys = jdbc.queryForList("select photo_key from students where semester_id = ? and photo_key is not null",
                String.class, sem.getId());
        keys.addAll(jdbc.queryForList("select stored_path from pending_file_deletions where semester_id = ?", String.class, sem.getId()));
        jdbc.update("delete from pending_file_deletions where semester_id = ?", sem.getId());
        TestPurge.purge(jdbc, List.of(sem.getId()), List.of(c.getId(), otherC.getId()),
                List.of(c.getUser().getId(), otherC.getUser().getId()), t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id in (?, ?)", director.getId(), t.program.getCollege().getDirector().getId());
        for (String k : keys) storage.delete(k);
        Path folder = Path.of(System.getenv().getOrDefault("STORAGE_LOCAL_DIR", "uploads/requirements"),
                "student-photos", String.valueOf(sem.getId()));
        if (Files.isDirectory(folder)) {
            try (var walk = Files.walk(folder)) {
                for (Path x : walk.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(x);
            }
        }
    }

    @Test
    void everyReviewResponseCarriesThePhotoVersionOnly() throws Exception {
        MvcResult up = mvc.perform(multipart("/api/student/profile/photo")
                .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", Batch38PhotoImagesTest.jpeg(400, 400)))
                .header("Authorization", "Bearer " + tok(withPhoto))).andReturn();
        assertEquals(200, code(up), text(up));
        String version = StudentPhotoService.version(reload(withPhoto));
        assertNotNull(version);
        assertEquals(body(up).get("photoVersion").asString(), version);

        // Ang listahan ng ipinasa: Initial, Pre-deployment, Post-deployment at ang mga evaluation (iisang endpoint),
        // ang Weekly report at ang DTR
        for (String url : List.of(
                "/api/coordinator/requirements/" + pre.getId() + "/submissions",
                "/api/coordinator/requirements/" + midterm.getId() + "/submissions",
                "/api/coordinator/requirements/weekly/" + week.getId() + "/submissions",
                "/api/coordinator/requirements/dtr/" + month.getId() + "/submissions")) {
            JsonNode students = body(ok(send(get(url), tok(c)))).get("students");
            assertEquals(version, row(students, withPhoto).get("photoVersion").asString(), url);
            JsonNode none = row(students, noPhoto);
            assertTrue(none.has("photoVersion") && none.get("photoVersion").isNull(), url + ": null when there is no photo");
        }

        // "View work" sa Tracking: weekly, DTR at requirement (kasama ang evaluation)
        for (Map.Entry<String, Long> item : List.of(Map.entry("weekly", week.getId()), Map.entry("dtr", month.getId()),
                Map.entry("requirement", pre.getId()), Map.entry("requirement", midterm.getId()))) {
            String url = "/api/coordinator/review/cell?kind=" + item.getKey() + "&itemId=" + item.getValue() + "&studentId=";
            assertEquals(version, body(ok(send(get(url + withPhoto.getId()), tok(c)))).get("photoVersion").asString(), url);
            JsonNode none = body(ok(send(get(url + noPhoto.getId()), tok(c))));
            assertTrue(none.has("photoVersion") && none.get("photoVersion").isNull(), url);
        }

        // Version lang: walang link o key ng photo sa mga sagot
        for (String url : List.of("/api/coordinator/requirements/" + pre.getId() + "/submissions",
                "/api/coordinator/review/cell?kind=requirement&itemId=" + pre.getId() + "&studentId=" + withPhoto.getId())) {
            String out = text(send(get(url), tok(c)));
            assertFalse(out.contains("student-photos/") || out.contains("/photo"), out);
        }
    }

    @Test
    void thePhotoItselfIsStillOnlyForTheirOwnCoordinator() throws Exception {
        MvcResult up = mvc.perform(multipart("/api/student/profile/photo")
                .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", Batch38PhotoImagesTest.jpeg(400, 400)))
                .header("Authorization", "Bearer " + tok(withPhoto))).andReturn();
        assertEquals(200, code(up), text(up));
        String url = "/api/coordinator/student-management/" + withPhoto.getId() + "/photo";

        assertEquals(200, code(send(get(url), tok(c))), "own coordinator");
        assertEquals(404, code(send(get(url), tok(otherC))), "another coordinator: as if it didn't exist");
        assertEquals(403, code(send(get(url), dirTok())), "director: no access");
        int anon = code(send(get(url), null));
        assertTrue(anon == 401 || anon == 403, "anonymous: " + anon);
        assertEquals(404, code(send(get("/api/coordinator/student-management/" + noPhoto.getId() + "/photo"), tok(c))),
                "no photo: nothing to fetch");
        // Hindi rin nakikita ng ibang coordinator ang mga review response ng student na ito
        int cell = code(send(get("/api/coordinator/review/cell?kind=requirement&itemId=" + pre.getId()
                + "&studentId=" + withPhoto.getId()), tok(otherC)));
        assertTrue(cell == 403 || cell == 404, "another coordinator, View work: " + cell);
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

    private Student registered(Student s) {
        s.setTemporaryPassword(null);
        s.setAccountState(Student.REGISTERED);
        s.setSetupCompletedAt(LocalDateTime.now().minusDays(2));
        s.setEmailVerifiedAt(LocalDateTime.now().minusDays(2));
        s.setMustChangePassword(false);
        return s;
    }

    private Student reload(Student s) {
        return tx.execute(x -> em.find(Student.class, s.getId()));
    }

    private static JsonNode row(JsonNode students, Student s) {
        for (JsonNode r : students) if (r.get("studentId").asLong() == s.getId()) return r;
        throw new AssertionError("student " + s.getId() + " is not in the list");
    }

    private MvcResult ok(MvcResult r) throws Exception {
        assertEquals(200, code(r), text(r));
        return r;
    }

    private String tok(Student s) { return jwt.generateToken(s.getEmail()); }
    private String tok(Coordinator x) { return jwt.generateToken(x.getUser().getEmail()); }
    private String dirTok() { return jwt.generateToken(director.getEmail()); }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer) throws Exception {
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        return mvc.perform(req).andReturn();
    }

    private static int code(MvcResult r) { return r.getResponse().getStatus(); }
    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(StandardCharsets.UTF_8); }
    private JsonNode body(MvcResult r) throws Exception { return json.readTree(text(r)); }
}

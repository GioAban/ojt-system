package com.iodev.practicum.service;

import com.iodev.practicum.config.ArchivedSemesterGateProbe;
import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.util.DefaultPassword;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 24: ang naka-archive na semester ay read-only. Totoong HTTP (buong filter chain) at totoong commit: ang bantay
 * ay gumagana sa flush ng commit, kaya HINDI naka-rollback ang test na ito. Gawa-gawang datos lang (tag b24a-…),
 * binubura ng TestPurge pagkatapos ng bawat test (mga id na ginawa ng test lang).
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch24ArchiveTest {

    @PersistenceContext private EntityManager em;
    @Autowired private EntityManagerFactory emf;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private PasswordEncoder encoder;
    @Autowired private EmailTokenService tokens;
    @Autowired private PrivacySettings privacy;

    private final JsonMapper json = JsonMapper.builder().build();
    private static final AtomicInteger IP = new AtomicInteger(1);
    private static final String OWN = "my-own-pass-24";

    // Ang mundo ng bawat test (naka-commit)
    private TestData t;
    private Director director;
    private Coordinator c;
    private Semester arch;
    private Semester active;
    private Company company;
    private Department dept;
    private Student st;        // registered, may sariling password
    private Student imported;  // may default password pa (unang setup)
    private Student waiting;   // tapos ang setup, naghihintay ng verify link
    private Student activeSt;  // nasa ibang semester (hindi naka-archive)
    private DocumentRequirement req;
    private Announcement ann;
    private CoordinatorSavedReport saved;
    private CompanyRequestLink link;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            director = new Director();
            director.setFullname("Director " + t.tag);
            director.setEmail("b24a-dir-" + t.tag + "@test.local");
            director.setPassword("x");
            em.persist(director);
            c = t.coordinator("b24a");
            arch = t.semester("B24A Archived " + t.tag);
            active = t.semester("B24A Active " + t.tag);
            company = t.company(c, arch, "B24A Company");
            dept = t.department(company, "IT");
            st = registered(t.student(c, arch, "2099-24A-1-" + t.tag, "Pending", null));
            imported = t.student(c, arch, "2099-24A-2-" + t.tag, "Pending", null);
            imported.setFirstname("Maria");
            imported.setLastname("Santos");
            imported.setTemporaryPassword(null);
            imported.setAccountState(Student.IMPORTED);
            imported.setMustChangePassword(true);
            imported.setPassword(encoder.encode(DefaultPassword.of(imported)));
            imported.setDefaultPasswordExpiresAt(LocalDateTime.now().plusDays(30));
            waiting = t.student(c, arch, "2099-24A-3-" + t.tag, "Pending", null);
            waiting.setTemporaryPassword(null);
            waiting.setAccountState(Student.VERIFY_EMAIL);
            waiting.setVerifyAfterSetup(true);
            waiting.setPassword(encoder.encode(OWN));
            waiting.setSetupCompletedAt(LocalDateTime.now().minusHours(2));
            waiting.setRegisteredAt(null);
            activeSt = registered(t.student(c, active, "2099-24A-4-" + t.tag, "Pending", null));

            req = new DocumentRequirement();
            req.setSemester(arch);
            req.setCoordinator(c);
            req.setTitle("B24A Requirement");
            req.setType("document");
            em.persist(req);
            DocumentRequirementAttachment a = new DocumentRequirementAttachment();
            a.setDocumentRequirement(req);
            a.setStudent(st);
            em.persist(a);
            ann = new Announcement();
            ann.setCoordinator(c);
            ann.setSemester(arch);
            ann.setTitle("B24A Announcement");
            ann.setMessage("Made-up announcement");
            em.persist(ann);
            saved = new CoordinatorSavedReport();
            saved.setCoordinatorId(c.getId());
            saved.setSemesterId(arch.getId());
            saved.setReportType("LIST");
            saved.setTitle("B24A Saved");
            saved.setContent("{}");
            saved.setClientUpdatedAt(1L);
            em.persist(saved);
            link = new CompanyRequestLink();
            link.setCoordinator(c);
            link.setSemester(arch);
            link.setToken("b24a-" + t.tag);
            em.persist(link);
            arch.setIsArchived(true);
        });
    }

    @AfterEach
    void cleanUp() {
        TestPurge.purge(jdbc, List.of(arch.getId(), active.getId()), List.of(c.getId()), List.of(c.getUser().getId()),
                t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id in (?, ?)", director.getId(), t.program.getCollege().getDirector().getId());
    }

    private Student registered(Student s) {
        s.setTemporaryPassword(null);
        s.setAccountState(Student.REGISTERED);
        s.setPassword(encoder.encode(OWN));
        s.setSetupCompletedAt(LocalDateTime.now().minusDays(2));
        s.setEmailVerifiedAt(LocalDateTime.now().minusDays(2));
        return s;
    }

    // ================================================================== coordinator: every write area is blocked

    @Test
    void everyCoordinatorWriteInAnArchivedSemesterIsRefusedAndNothingChanges() throws Exception {
        String before = snapshot();
        Map<String, MvcResult> calls = new LinkedHashMap<>();
        calls.put("edit student", send(patch(STU + st.getId()), coord(), Map.of("field", "contact", "value", "09179998888")));
        calls.put("archive student", send(patch(STU + st.getId() + "/archive?archived=true"), coord(), null));
        calls.put("add student", send(post("/api/coordinator/student-management"), coord(), Map.of("semesterId", arch.getId(), "studentNumber", "2099-24A-9-" + t.tag,
                "lastname", "Reyes", "firstname", "Ana", "gender", "Female", "attested", true)));
        calls.put("place student", send(post("/api/coordinator/bulk/department"), coord(),
                Map.of("studentIds", List.of(st.getId()), "departmentId", dept.getId())));
        calls.put("placement status", send(post("/api/coordinator/bulk/placement-status"), coord(),
                Map.of("studentIds", List.of(st.getId()), "status", "APPROVED")));
        calls.put("new requirement", send(post("/api/coordinator/requirements"), coord(),
                Map.of("semesterId", arch.getId(), "title", "New", "type", "initial")));
        calls.put("requirement comment", send(post("/api/coordinator/requirements/" + req.getId() + "/submissions/"
                + st.getId() + "/comments"), coord(), Map.of("message", "Please fix the file.")));
        calls.put("edit company", send(patch("/api/coordinator/companies/" + company.getId() + "/archive"), coord(), null));
        calls.put("add company", send(post("/api/coordinator/companies"), coord(), Map.of("semesterId", arch.getId(),
                "name", "B24A New Co", "address", "Somewhere")));
        calls.put("edit department", send(patch("/api/coordinator/companies/departments/" + dept.getId() + "/archive"), coord(), null));
        calls.put("new DTR month", send(post("/api/coordinator/tracking/dtr/months"), coord(),
                Map.of("semesterId", arch.getId(), "month", "January")));
        calls.put("new weekly period", send(post("/api/coordinator/tracking/weekly/periods"), coord(),
                Map.of("semesterId", arch.getId(), "dateFrom", "2091-01-01", "dateTo", "2091-01-07")));
        calls.put("delete announcement", send(delete("/api/coordinator/announcements/" + ann.getId()), coord(), null));
        calls.put("delete saved report", send(delete("/api/coordinator/reports/saved/" + saved.getId()), coord(), null));

        for (Map.Entry<String, MvcResult> e : calls.entrySet()) {
            assertEquals(409, code(e.getValue()), e.getKey() + " -> " + text(e.getValue()));
            assertEquals(SemesterArchivedException.CODE, body(e.getValue()).path("code").asString(), e.getKey());
        }

        // bulk na hindi account action: bawat row ay may malinaw na dahilan, walang nabago
        JsonNode bulk = ok(send(post(STU + "bulk/archive"), coord(), Map.of("ids", List.of(st.getId()))));
        assertEquals(0, bulk.get("done").asInt(), bulk.toString());
        assertTrue(bulk.toString().contains("This semester is archived."), bulk.toString());

        assertEquals(before, snapshot(), "no row of the archived semester changed");
    }

    @Test
    void readingAndExportingStillWork() throws Exception {
        assertEquals(200, code(send(get("/api/coordinator/student-management?semesterId=" + arch.getId()), coord(), null)));
        assertEquals(200, code(send(get("/api/coordinator/companies?semesterId=" + arch.getId()), coord(), null)));
        assertEquals(200, code(send(get("/api/coordinator/announcements?semesterId=" + arch.getId()), coord(), null)));
        assertEquals(200, code(send(get("/api/coordinator/reports/source?semesterId=" + arch.getId()), coord(), null)));
        MvcResult export = send(post(STU + "export"), coord(), Map.of("semesterId", arch.getId()));
        assertNotEquals(409, code(export), "an export is a read: " + text(export));

        JsonNode me = body(send(get("/api/student/me"), jwt.generateToken(st.getEmail()), null));
        assertTrue(me.get("semesterArchived").asBoolean());
        JsonNode other = body(send(get("/api/student/me"), jwt.generateToken(activeSt.getEmail()), null));
        assertFalse(other.get("semesterArchived").asBoolean());
    }

    // ================================================================== coordinator: account actions stay allowed

    @Test
    void theCoordinatorAccountActionsStillWorkOneByOneAndInBulk() throws Exception {
        assertEquals(200, code(send(post(STU + st.getId() + "/disable"), coord(), Map.of("reason", "Test"))), "disable");
        assertEquals(200, code(send(post(STU + st.getId() + "/enable"), coord(), null)), "enable");
        MvcResult reset = send(post(STU + st.getId() + "/reset-password"), coord(), null);
        assertEquals(200, code(reset), "reset password: " + text(reset));

        for (String action : List.of("reset-password", "disable", "enable")) {
            JsonNode r = ok(send(post(STU + "bulk/" + action), coord(), Map.of("ids", List.of(activeSt.getId(), st.getId()),
                    "reason", "Test")));
            assertEquals(2, r.get("done").asInt(), action + ": " + r);
        }
        JsonNode v = ok(send(post(STU + "bulk/verify"), coord(), Map.of("ids", List.of(waiting.getId()))));
        assertEquals(1, v.get("done").asInt(), "bulk verify: " + v);
        assertEquals(200, code(send(post("/api/coordinator/notifications/read"), coord(), Map.of())));
    }

    // ================================================================== student

    @Test
    void aStudentInAnArchivedSemesterCanOnlyDoAccountThings() throws Exception {
        String tok = jwt.generateToken(st.getEmail());
        for (var req : List.of(put("/api/student/skills"), put("/api/student/profile/complete"),
                post("/api/student/work/requirement/" + req.getId() + "/links"),
                put("/api/student/dtr-draft/1"), put("/api/student/weekly-draft/1"),
                put("/api/student/evaluations/1"))) {
            MvcResult r = send(req, tok, Map.of("skills", List.of("Excel")));
            assertEquals(409, code(r), r.getRequest().getRequestURI() + " -> " + text(r));
            assertEquals(SemesterArchivedException.CODE, body(r).get("code").asString());
            assertTrue(body(r).get("message").asString().contains("view and download"));
        }
        // a student of another (active) semester is not affected
        assertNotEquals(409, code(send(put("/api/student/skills"), jwt.generateToken(activeSt.getEmail()),
                Map.of("skills", List.of("Excel")))));

        // account flows (Batch 16–22) still work
        assertEquals(200, code(send(post("/api/student/privacy/acknowledge"), tok, null)), "privacy acknowledgement");
        assertEquals(200, code(send(post("/api/student/notifications/read"), tok, null)), "notifications read");
        MvcResult change = send(post("/api/student/change-password"), tok,
                Map.of("currentPassword", OWN, "newPassword", "new-own-pass-24"));
        assertEquals(200, code(change), "change password: " + text(change));
    }

    @Test
    void firstSetupVerifyLinkAndForgotPasswordWorkInAnArchivedSemester() throws Exception {
        // unang setup (default password → setup token → Finish setup)
        MvcResult l = send(post("/api/auth/student/login"), null,
                Map.of("email", imported.getStudentNumber(), "password", DefaultPassword.of(imported)));
        assertEquals(200, code(l), text(l));
        Map<String, Object> setup = new LinkedHashMap<>();
        setup.put("newPassword", OWN);
        setup.put("confirmPassword", OWN);
        setup.put("email", "b24a-setup-" + t.tag + "@test.local");
        setup.put("privacyAccepted", true);
        setup.put("privacyVersion", privacy.getNoticeVersion());
        MvcResult done = send(post("/api/auth/student/setup"), body(l).get("setupToken").asString(), setup);
        assertEquals(200, code(done), "first setup: " + text(done));

        // verify link (VERIFY_SETUP)
        String raw = tx.execute(x -> tokens.issue(EmailToken.VERIFY_SETUP, EmailToken.STUDENT, waiting.getId(),
                waiting.getEmail(), StudentVerificationService.LINK_VALID));
        MvcResult confirm = send(post("/api/public/account-verify/confirm"), null, Map.of("token", raw));
        assertEquals(200, code(confirm), "verify link: " + text(confirm));
        assertEquals(Student.REGISTERED, jdbc.queryForObject("select account_state from students where id = ?",
                String.class, waiting.getId()));

        // forgot password, then reset with the link
        assertEquals(200, code(send(post("/api/auth/password/forgot"), null, Map.of("email", st.getEmail()))));
        String resetRaw = tx.execute(x -> tokens.issue(EmailToken.PASSWORD_RESET, EmailToken.STUDENT, st.getId(),
                st.getEmail(), java.time.Duration.ofHours(1)));
        MvcResult reset = send(post("/api/auth/password/reset"), null,
                Map.of("token", resetRaw, "password", "reset-own-pass-24", "confirmPassword", "reset-own-pass-24"));
        assertEquals(200, code(reset), "reset password: " + text(reset));
    }

    // ================================================================== public link, unarchive, system jobs

    @Test
    void theCompanyRequestLinkIsClosed() throws Exception {
        JsonNode info = body(send(get("/api/public/company-requests/info?token=" + link.getToken()), null, null));
        assertEquals("closed", info.get("status").asString());
        MvcResult submit = send(post("/api/public/company-requests/submit"), null,
                Map.of("token", link.getToken(), "name", "X"));
        assertTrue(code(submit) == 410 || code(submit) == 409, text(submit));
    }

    @Test
    void afterUnarchiveTheSameWritesWorkAgain() throws Exception {
        MvcResult un = send(patch("/api/semesters/" + arch.getId() + "/restore"), jwt.generateToken(director.getEmail()), null);
        assertEquals(200, code(un), text(un));
        MvcResult edit = send(patch(STU + st.getId()), coord(), Map.of("field", "contact", "value", "09179998888"));
        assertEquals(200, code(edit), text(edit));
        assertEquals(200, code(send(delete("/api/coordinator/announcements/" + ann.getId()), coord(), null)));
        assertNotEquals(409, code(send(put("/api/student/skills"), jwt.generateToken(st.getEmail()),
                Map.of("skills", List.of("Excel")))));
    }

    @Test
    void systemWritesOutsideARequestAreNotBlocked() {
        assertFalse(ArchivedSemesterGuard.active());
        tx.executeWithoutResult(s -> {
            Student x = em.find(Student.class, st.getId());
            x.setAddress("set by a job " + t.tag);
        });
        assertEquals("set by a job " + t.tag,
                jdbc.queryForObject("select address from students where id = ?", String.class, st.getId()));
        // at ang bantay mismo, kapag naka-on, humaharang
        ArchivedSemesterGuard.begin();
        try {
            assertThrows(SemesterArchivedException.class, () -> ArchivedSemesterGuard.checkSemester(arch.getId()));
            assertDoesNotThrow(() -> ArchivedSemesterGuard.checkSemester(active.getId()));
        } finally {
            ArchivedSemesterGuard.end();
        }
    }

    // ================================================================== completeness

    /** Mga entity na account o notification lang (pinapayagan sa naka-archive na semester) o hindi pag-aari ng semester */
    private static final Set<String> NOT_GUARDED = Set.of("StudentAccountEvent", "StudentNotification",
            "StudentNotificationState", "CoordinatorNotification", "EmailToken", "CoordinatorReportSignatories",
            "Semester", "Coordinator", "User", "Director", "College", "Program", "Skill", "CompanyNature",
            "AppMigration", "PrivacyNoticeSetting", "SemesterReset",
            // Batch 31: talaan ng paglilinis ng file; dapat gumana kahit naka-archive ang semester
            "PendingFileDeletion");

    private static final Set<String> LINKS = Set.of("semester", "semesterId", "student", "studentId", "company",
            "companyId", "department", "departmentId", "documentRequirement", "requirement", "requirementId",
            "evaluation", "evaluationCriteria", "signedEvaluation", "monthlyDtr", "monthlyDtrId", "monthlyWeeklyReport",
            "monthlyWeeklyReportId", "announcement", "link", "fileId");

    @Test
    void everySemesterOwnedEntityHasTheGuard() {
        List<String> missing = new ArrayList<>();
        for (EntityType<?> e : emf.getMetamodel().getEntities()) {
            Class<?> type = e.getJavaType();
            if (NOT_GUARDED.contains(type.getSimpleName())) continue;
            boolean owned = e.getAttributes().stream().map(Attribute::getName).anyMatch(LINKS::contains);
            if (!owned) continue;
            jakarta.persistence.EntityListeners l = type.getAnnotation(jakarta.persistence.EntityListeners.class);
            boolean guarded = l != null && Arrays.asList(l.value()).contains(ArchivedSemesterGuard.class);
            if (!guarded) missing.add(type.getSimpleName());
        }
        assertEquals(List.of(), missing, "add @EntityListeners(ArchivedSemesterGuard.class) or list it in NOT_GUARDED");
    }

    @Test
    void theAllowListCoversTheAccountFlowsOnly() {
        for (String ok : List.of("/api/student/privacy/acknowledge", "/api/student/change-password",
                "/api/student/password/set", "/api/student/notifications/read", "/api/student/profile/email",
                "/api/student/profile/email/confirm", STU + "5/disable", STU + "5/enable", STU + "5/reset-password",
                STU + "5/password", STU + "5/create-account", STU + "5/reset-account", STU + "5/verify",
                STU + "5/verify-link", STU + "5/verify-email", STU + "bulk/reset-password", STU + "bulk/disable",
                STU + "bulk/enable", STU + "bulk/verify", STU + "bulk/resend-link", "/api/coordinator/notifications/read")) {
            assertTrue(ArchivedSemesterGateProbe.allowed(ok), ok);
        }
        for (String no : List.of(STU + "5", STU + "5/archive", STU + "bulk/archive", STU + "bulk/unarchive",
                STU + "bulk/fields", "/api/student/skills", "/api/student/profile/complete", "/api/coordinator/bulk/status")) {
            assertFalse(ArchivedSemesterGateProbe.allowed(no), no);
        }
    }

    // ================================================================== helpers

    private static final String STU = "/api/coordinator/student-management/";

    private String coord() {
        return jwt.generateToken(c.getUser().getEmail());
    }

    /** Ang laman ng naka-archive na semester (para makitang walang nagbago) */
    private String snapshot() {
        return String.join("|",
                jdbc.queryForList("select concat_ws(',', id, contact, status, is_archived, department_id) from students "
                        + "where semester_id = ? order by id", String.class, arch.getId()).toString(),
                jdbc.queryForList("select concat_ws(',', id, is_archived) from companies where semester_id = ? order by id",
                        String.class, arch.getId()).toString(),
                jdbc.queryForList("select concat_ws(',', d.id, d.is_archived) from departments d join companies c "
                        + "on c.id = d.company_id where c.semester_id = ? order by d.id", String.class, arch.getId()).toString(),
                String.valueOf(count("document_requirements")), String.valueOf(count("announcements")),
                String.valueOf(count("monthly_dtrs")), String.valueOf(count("monthly_weekly_reports")),
                String.valueOf(count("coordinator_saved_reports")),
                String.valueOf(jdbc.queryForObject("select count(*) from private_document_messages", Long.class)));
    }

    private long count(String table) {
        return jdbc.queryForObject("select count(*) from " + table + " where semester_id = ?", Long.class, arch.getId());
    }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        String ip = "10.24." + (IP.get() / 250) + "." + (IP.getAndIncrement() % 250);
        req.with(r -> { r.setRemoteAddr(ip); return r; });
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req).andReturn();
    }

    private JsonNode ok(MvcResult r) throws Exception {
        assertEquals(200, code(r), r.getRequest().getRequestURI() + " -> " + text(r) + " " + r.getResolvedException());
        return body(r);
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(text(r));
    }

    private static int code(MvcResult r) { return r.getResponse().getStatus(); }
    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(); }
}

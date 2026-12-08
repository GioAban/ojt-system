package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.storage.FileStorageService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 24: "Reset data" ng isang semester. GAWA-GAWANG datos lang (tag b24r-…) sa sariling mga semester ng test;
 * totoong HTTP at totoong commit (ang mga file ay binubura pagkatapos ng commit), kaya binubura ng TestPurge ang
 * lahat ng ginawa ng test pagkatapos. Hindi kailanman pinapatakbo sa database na may totoong datos.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch24ResetTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private RequirementStorage requirementStorage;
    @Autowired private FileStorageService fileStorage;
    @Autowired private SemesterResetService service;

    private final JsonMapper json = JsonMapper.builder().build();
    private static final AtomicInteger IP = new AtomicInteger(1);

    private TestData t;
    private Director director;
    private Coordinator c;
    private Semester target;   // ang ire-reset
    private Semester other;    // hindi dapat magalaw
    private Student st;
    private Student otherSt;
    private Department dept;
    private Department otherDept;
    private DocumentRequirement req;
    private String submissionKey;
    private String announcementFile;
    private final List<Path> madeFiles = new ArrayList<>();
    private String periodFile;
    private String pendingFile;

    @BeforeEach
    void setUp() throws Exception {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            director = new Director();
            director.setFullname("Director " + t.tag);
            director.setEmail("b24r-dir-" + t.tag + "@test.local");
            director.setPassword("x");
            em.persist(director);
            c = t.coordinator("b24r");
            target = t.semester("B24R Target " + t.tag);
            other = t.semester("B24R Other " + t.tag);

            Company co = t.company(c, target, "B24R Company");
            dept = t.department(co, "IT");
            st = registered(t.student(c, target, "2099-24R-1-" + t.tag, "Deployed", dept));
            Company otherCo = t.company(c, other, "B24R Other Company");
            otherDept = t.department(otherCo, "HR");
            otherSt = registered(t.student(c, other, "2099-24R-2-" + t.tag, "Deployed", otherDept));

            req = new DocumentRequirement();
            req.setSemester(target);
            req.setCoordinator(c);
            req.setTitle("B24R Requirement");
            req.setType("document");
            em.persist(req);
            DocumentRequirementAttachment a = new DocumentRequirementAttachment();
            a.setDocumentRequirement(req);
            a.setStudent(st);
            em.persist(a);
            DocumentRequirement otherReq = new DocumentRequirement();
            otherReq.setSemester(other);
            otherReq.setCoordinator(c);
            otherReq.setTitle("B24R Other Requirement");
            otherReq.setType("document");
            em.persist(otherReq);

            for (Semester sem : List.of(target, other)) {
                Announcement ann = new Announcement();
                ann.setCoordinator(c);
                ann.setSemester(sem);
                ann.setTitle("B24R Announcement");
                ann.setMessage("Made-up announcement");
                em.persist(ann);
                CoordinatorSavedReport saved = new CoordinatorSavedReport();
                saved.setCoordinatorId(c.getId());
                saved.setSemesterId(sem.getId());
                saved.setReportType("LIST");
                saved.setTitle("B24R Saved");
                saved.setContent("{}");
                saved.setClientUpdatedAt(1L);
                em.persist(saved);
            }
        });

        // Mga totoong file (gawa-gawa): isang submission sa requirement storage at isang announcement file
        submissionKey = "submissions/" + st.getId() + "/req-" + req.getId() + "/b24r-" + t.tag + ".txt";
        byte[] bytes = "made-up file".getBytes(StandardCharsets.UTF_8);
        requirementStorage.put(submissionKey, new ByteArrayInputStream(bytes), bytes.length, "text/plain");
        announcementFile = "b24r-" + t.tag + ".txt";
        Path ap = fileStorage.resolve(announcementFile);
        Files.createDirectories(ap.getParent());
        Files.write(ap, bytes);
        madeFiles.add(ap);

        Long annId = jdbc.queryForObject("select id from announcements where semester_id = ?", Long.class, target.getId());
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("insert into submission_files (created_at, kind, name, path, ref_id, scope, student_id, size_bytes) "
                + "values (?, 'FILE', 'b24r.txt', ?, ?, 'req', ?, 12)", now, submissionKey, req.getId(), st.getId());
        jdbc.update("insert into announcement_files (file_path, announcement_id, original_name) values (?, ?, 'b24r.txt')",
                announcementFile, annId);
        for (Student x : List.of(st, otherSt)) {
            jdbc.update("insert into student_account_events (actor_student, created_at, student_id, type, coordinator_id) "
                    + "values (0, ?, ?, 'B24R', ?)", now, x.getId(), c.getId());
            jdbc.update("insert into student_notifications (created_at, student_id, title, type) values (?, ?, 'B24R', 'B24R')",
                    now, x.getId());
        }
        for (Semester sem : List.of(target, other)) {
            jdbc.update("insert into monthly_dtrs (is_archived, month, coordinator_id, semester_id) values (0, 'January', ?, ?)",
                    c.getId(), sem.getId());
            jdbc.update("insert into coordinator_report_audits (actor_name, affected_count, coordinator_id, created_at, field, report_id, "
                    + "semester_id, target_id, target_label, target_type) values ('B24R', 1, ?, ?, 'x', 0, ?, 1, 'x', 'STUDENT')",
                    c.getId(), now, sem.getId());
        }
        Long md = jdbc.queryForObject("select id from monthly_dtrs where semester_id = ?", Long.class, target.getId());
        jdbc.update("insert into signed_dtrs (status, monthly_dtr_id, student_id) values ('Assigned', ?, ?)", md, st.getId());

        // Batch 31: isang file ng coordinator sa DTR month at isang file na naghihintay mabura (gawa-gawa)
        periodFile = "periods/dtr/" + md + "/b24r-" + t.tag + ".txt";
        Path pf = fileStorage.resolve(periodFile);
        Files.createDirectories(pf.getParent());
        Files.write(pf, bytes);
        madeFiles.add(pf);
        madeFiles.add(pf.getParent());
        jdbc.update("insert into period_materials (monthly_dtr_id, category, name, stored_name, created_at, updated_at) "
                + "values (?, 'DTR_FORM', 'b24r.txt', ?, ?, ?)", md, periodFile, now, now);
        pendingFile = "b24r-pending-" + t.tag + ".txt";
        Path pp = fileStorage.resolve(pendingFile);
        Files.write(pp, bytes);
        madeFiles.add(pp);
        jdbc.update("insert into pending_file_deletions (stored_path, source, semester_id, attempts, created_at) "
                + "values (?, 'period_materials', ?, 1, ?)", pendingFile, target.getId(), now);
        // Batch 30: isang linya ng kasaysayan ng turn in / unsubmit
        jdbc.update("insert into submission_events (student_id, scope, ref_id, action, previous_status, was_checked, created_at) "
                + "values (?, 'dtr', ?, 'UNSUBMITTED', 'CHECKED', 1, ?)", st.getId(), md, now);
    }

    @AfterEach
    void cleanUp() throws Exception {
        TestPurge.purge(jdbc, List.of(target.getId(), other.getId()), List.of(c.getId()), List.of(c.getUser().getId()),
                t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id in (?, ?)", director.getId(), t.program.getCollege().getDirector().getId());
        requirementStorage.delete(submissionKey);
        // ang mga walang lamang folder ng submission ng test (submissions/<student id>/…)
        Path folder = Path.of(System.getenv().getOrDefault("STORAGE_LOCAL_DIR", "uploads/requirements"), "submissions",
                String.valueOf(st.getId()));
        if (Files.isDirectory(folder)) {
            try (var walk = Files.walk(folder)) {
                for (Path x : walk.sorted(Comparator.reverseOrder()).toList()) {
                    if (Files.isDirectory(x)) Files.deleteIfExists(x);
                }
            }
        }
        for (Path p : madeFiles) {
            if (Files.isDirectory(p)) {
                try (var in = Files.list(p)) { for (Path x : in.toList()) Files.deleteIfExists(x); }
            }
            Files.deleteIfExists(p);
        }
    }

    // ================================================================== the reset itself

    @Test
    void resetDeletesOnlyThatSemesterAndKeepsTheAuditRow() throws Exception {
        String otherBefore = snapshot(other.getId());
        long coordinators = jdbc.queryForObject("select count(*) from coordinators", Long.class);
        long semesters = jdbc.queryForObject("select count(*) from semesters", Long.class);

        JsonNode preview = ok(send(get(DIR + target.getId() + "/reset-preview"), dir(), null));
        assertEquals(1, preview.get("studentsWithFiles").asInt(), preview.toString());
        assertTrue(preview.get("files").asInt() >= 2, preview.toString());
        assertEquals(1, countOf(preview, "Students (and their accounts)"), preview.toString());

        JsonNode r = ok(send(post(DIR + target.getId() + "/reset"), dir(), Map.of("confirm", "RESET")));
        assertEquals(SemesterReset.DONE, r.get("status").asString(), r.toString());
        assertEquals(0, r.get("filesFailed").asInt());

        // wala nang laman ang semester (maliban sa mga built-in na requirement na ginawa ulit, walang laman)
        assertEquals(0, rows("students", target.getId()));
        assertEquals(0, rows("companies", target.getId()));
        assertEquals(0, rows("announcements", target.getId()));
        assertEquals(0, rows("monthly_dtrs", target.getId()));
        assertEquals(0, rows("coordinator_saved_reports", target.getId()));
        assertEquals(0, rows("coordinator_report_audits", target.getId()));
        assertEquals(0L, jdbc.queryForObject("select count(*) from document_requirements where semester_id = ? "
                + "and system_key is null", Long.class, target.getId()), "only built-in requirements are re-created");
        assertEquals(0L, jdbc.queryForObject("select count(*) from document_requirement_attachments a join "
                + "document_requirements r on r.id = a.document_requirement_id where r.semester_id = ?", Long.class, target.getId()));
        for (String table : List.of("student_account_events", "student_notifications", "submission_files", "signed_dtrs")) {
            assertEquals(0L, jdbc.queryForObject("select count(*) from " + table + " where student_id = ?", Long.class,
                    st.getId()), table);
        }
        assertEquals(0L, jdbc.queryForObject("select count(*) from departments where id = ?", Long.class, dept.getId()));

        // ang ibang semester, ang semester mismo at ang mga coordinator: hindi nagalaw
        assertEquals(otherBefore, snapshot(other.getId()));
        assertEquals(coordinators, jdbc.queryForObject("select count(*) from coordinators", Long.class));
        assertEquals(semesters, jdbc.queryForObject("select count(*) from semesters", Long.class));

        // nabura ang mga file
        assertFalse(Files.exists(fileStorage.resolve(announcementFile)), "announcement file deleted");
        assertFalse(Files.exists(fileStorage.resolve(periodFile)), "period file deleted");
        assertFalse(Files.exists(fileStorage.resolve(pendingFile)), "pending file deleted");
        assertEquals(0L, jdbc.queryForObject("select count(*) from period_materials where stored_name = ?", Long.class, periodFile));
        assertEquals(0L, jdbc.queryForObject("select count(*) from pending_file_deletions where semester_id = ?", Long.class,
                target.getId()));
        assertEquals(0L, jdbc.queryForObject("select count(*) from submission_events where student_id = ?", Long.class,
                st.getId()), "the unsubmit history is cleared with the semester");
        assertThrows(Exception.class, () -> requirementStorage.open(submissionKey).stream().close(), "submission file deleted");

        // ang audit row ay nananatili
        Map<String, Object> audit = jdbc.queryForMap("select * from semester_resets where id = ?", r.get("resetId").asLong());
        assertEquals("DONE", audit.get("status"));
        assertEquals(target.getSemester(), audit.get("semester_name"));
        assertEquals(director.getFullname(), audit.get("director_name"));
        assertNotNull(audit.get("finished_at"));
        assertTrue(String.valueOf(audit.get("counts")).contains("\"students\":1"), String.valueOf(audit.get("counts")));

        // ang mga built-in na ginawa ulit ay hindi binibilang na "buburahin" (walang laman)
        assertTrue(jdbc.queryForObject("select count(*) from document_requirements where semester_id = ?", Long.class,
                target.getId()) > 0, "built-in requirements re-created");
        JsonNode after = ok(send(get(DIR + target.getId() + "/reset-preview"), dir(), null));
        assertEquals(0, countOf(after, "Requirements"), after.toString());
        assertEquals(0, countOf(after, "Evaluations"), after.toString());
        assertEquals(1, countOf(preview, "Requirements"), preview.toString());

        // ang student na binura: ACCOUNT_GONE sa susunod na request
        MvcResult me = send(get("/api/student/me"), jwt.generateToken(st.getEmail()), null);
        assertEquals(401, code(me));
        assertEquals("ACCOUNT_GONE", body(me).path("code").asString());
    }

    @Test
    void onlyADirectorCanResetAndTheWordMustBeExactlyReset() throws Exception {
        String before = snapshot(target.getId());
        assertEquals(403, code(send(post(DIR + target.getId() + "/reset"), jwt.generateToken(c.getUser().getEmail()),
                Map.of("confirm", "RESET"))), "coordinator");
        assertEquals(403, code(send(post(DIR + target.getId() + "/reset"), jwt.generateToken(st.getEmail()),
                Map.of("confirm", "RESET"))), "student");
        assertTrue(code(send(post(DIR + target.getId() + "/reset"), null, Map.of("confirm", "RESET"))) >= 401, "anonymous");
        assertEquals(403, code(send(get(DIR + target.getId() + "/reset-preview"), jwt.generateToken(c.getUser().getEmail()), null)));

        for (Object word : Arrays.asList("reset", " RESET", "RESET ", "Reset", "", "DELETE")) {
            MvcResult r = send(post(DIR + target.getId() + "/reset"), dir(), Map.of("confirm", word));
            assertEquals(400, code(r), "'" + word + "' -> " + text(r));
        }
        assertEquals(400, code(send(post(DIR + target.getId() + "/reset"), dir(), Map.of())), "no word");
        assertEquals(before, snapshot(target.getId()), "nothing was deleted");
        assertEquals(0L, jdbc.queryForObject("select count(*) from semester_resets where semester_id = ?", Long.class,
                target.getId()), "a refused reset leaves no audit row");
    }

    @Test
    void aStudentOfAnotherSemesterPlacedHereStopsTheResetAndNothingIsDeleted() throws Exception {
        jdbc.update("update students set department_id = ? where id = ?", dept.getId(), otherSt.getId());
        String before = snapshot(target.getId());
        MvcResult r = send(post(DIR + target.getId() + "/reset"), dir(), Map.of("confirm", "RESET"));
        assertEquals(409, code(r), text(r));
        assertTrue(text(r).contains("Nothing was deleted"), text(r));
        assertEquals(before, snapshot(target.getId()));
        assertEquals("FAILED", jdbc.queryForObject("select status from semester_resets where semester_id = ?",
                String.class, target.getId()));
        assertFalse(service.isResetting(target.getId()), "a failed reset does not keep the semester locked");
    }

    // ================================================================== files

    @Test
    void aFileThatCannotBeDeletedIsKeptForTryAgain() throws Exception {
        // isang folder na may laman: hindi mabubura bilang file (gawa-gawang pagkabigo)
        String stuck = "b24r-stuck-" + t.tag;
        Path dirPath = fileStorage.resolve(stuck);
        Files.createDirectories(dirPath);
        Path inside = dirPath.resolve("inside.txt");
        Files.writeString(inside, "x");
        madeFiles.add(dirPath);
        Long annId = jdbc.queryForObject("select id from announcements where semester_id = ?", Long.class, target.getId());
        jdbc.update("insert into announcement_files (file_path, announcement_id, original_name) values (?, ?, 'stuck')",
                stuck, annId);

        JsonNode r = ok(send(post(DIR + target.getId() + "/reset"), dir(), Map.of("confirm", "RESET")));
        assertEquals(SemesterReset.FILES_PENDING, r.get("status").asString(), r.toString());
        assertEquals(1, r.get("filesFailed").asInt());
        long id = r.get("resetId").asLong();
        assertEquals(stuck, jdbc.queryForObject("select pending_files from semester_resets where id = ?", String.class, id));
        assertEquals(0, rows("students", target.getId()), "the database part is done even when a file is left");
        assertFalse(service.isResetting(target.getId()), "files pending does not lock the semester");

        JsonNode list = ok(send(get(DIR + "resets"), dir(), null));
        assertTrue(list.toString().contains("FILES_PENDING"), list.toString());

        Files.delete(inside);
        JsonNode again = ok(send(post(DIR + "resets/" + id + "/retry-files"), dir(), null));
        assertEquals(SemesterReset.DONE, again.get("status").asString(), again.toString());
        assertFalse(Files.exists(dirPath));
        assertNull(jdbc.queryForObject("select pending_files from semester_resets where id = ?", String.class, id));
        assertEquals(409, code(send(post(DIR + "resets/" + id + "/retry-files"), dir(), null)), "nothing left to retry");
    }

    // ================================================================== the lock

    @Test
    void aRunningResetBlocksASecondResetAndWritesButAnOldOneDoesNot() throws Exception {
        jdbc.update("insert into semester_resets (semester_id, semester_name, started_at, status) values (?, 'x', ?, 'RUNNING')",
                target.getId(), LocalDateTime.now().minusSeconds(10));
        assertTrue(service.isResetting(target.getId()));
        MvcResult second = send(post(DIR + target.getId() + "/reset"), dir(), Map.of("confirm", "RESET"));
        assertEquals(409, code(second), text(second));

        MvcResult write = send(patch("/api/coordinator/student-management/" + st.getId()), jwt.generateToken(c.getUser().getEmail()),
                Map.of("field", "contact", "value", "09179998888"));
        assertEquals(409, code(write), text(write));
        assertEquals(SemesterResetService.RESETTING_CODE, body(write).path("code").asString());
        // ang ibang semester ay hindi naaapektuhan
        assertNotEquals(409, code(send(patch("/api/coordinator/student-management/" + otherSt.getId()),
                jwt.generateToken(c.getUser().getEmail()), Map.of("field", "contact", "value", "09179998888"))));

        // isang RUNNING na naiwan ng restart (luma): hindi na humaharang
        jdbc.update("update semester_resets set started_at = ? where semester_id = ?",
                LocalDateTime.now().minus(SemesterResetService.LOCK_FRESH).minusMinutes(1), target.getId());
        assertFalse(service.isResetting(target.getId()));
        JsonNode r = ok(send(post(DIR + target.getId() + "/reset"), dir(), Map.of("confirm", "RESET")));
        assertEquals(SemesterReset.DONE, r.get("status").asString());
    }

    @Test
    void startupMarksALeftoverRunningResetInterrupted() {
        jdbc.update("insert into semester_resets (semester_id, semester_name, started_at, status) values (?, 'x', ?, 'RUNNING')",
                target.getId(), LocalDateTime.now());
        assertTrue(service.isResetting(target.getId()));
        assertTrue(service.releaseInterrupted() >= 1);
        assertFalse(service.isResetting(target.getId()));
        assertEquals("INTERRUPTED", jdbc.queryForObject("select status from semester_resets where semester_id = ?",
                String.class, target.getId()));
    }

    // ================================================================== ACCOUNT_GONE

    @Test
    void accountGoneIsOnlyForAStudentSessionWhoseRowIsGone() throws Exception {
        String goneEmail = "b24r-gone-" + t.tag + "@test.local";
        // student session token, walang row: 401 ACCOUNT_GONE
        MvcResult gone = send(get("/api/student/me"), jwt.generateToken(goneEmail), null);
        assertEquals(401, code(gone));
        assertEquals("ACCOUNT_GONE", gone.getResponse().getHeader("X-Auth-Error"));

        // ang student na umiiral: gumagana pa
        assertEquals(200, code(send(get("/api/student/me"), jwt.generateToken(st.getEmail()), null)));
        // umiiral pero hindi makaka-sign in (disabled): hindi ACCOUNT_GONE
        jdbc.update("update students set disabled_at = ? where id = ?", LocalDateTime.now(), st.getId());
        MvcResult disabled = send(get("/api/student/me"), jwt.generateToken(st.getEmail()), null);
        assertNotEquals("ACCOUNT_GONE", disabled.getResponse().getHeader("X-Auth-Error"));

        // setup token at waiting (verify) token: hindi session, hindi apektado
        for (String token : List.of(jwt.generateSetupToken(999_999_999L, 60_000), jwt.generateWaitingToken(999_999_999L, 0, 60_000))) {
            MvcResult r = send(get("/api/student/me"), token, null);
            assertNotEquals("ACCOUNT_GONE", r.getResponse().getHeader("X-Auth-Error"));
        }
        // coordinator at director na token ng email na wala: gaya ng dati (hindi ACCOUNT_GONE)
        for (String path : List.of("/api/coordinator/notifications", "/api/director/summary", "/api/semesters")) {
            MvcResult r = send(get(path), jwt.generateToken(goneEmail), null);
            assertNotEquals("ACCOUNT_GONE", r.getResponse().getHeader("X-Auth-Error"), path);
        }
        // ang tunay na coordinator at director: gumagana
        assertEquals(200, code(send(get("/api/director/summary"), dir(), null)));
    }

    // ================================================================== completeness

    /**
     * Mga table na tumuturo (foreign key, o column na *_id) sa semesters, students, companies, departments,
     * document_requirements o evaluations pero SADYANG hindi binubura ng reset.
     */
    private static final Map<String, String> KEEP = new LinkedHashMap<>();
    static {
        KEEP.put("semesters", "the semester itself stays (only its contents are deleted)");
        KEEP.put("semester_resets", "the reset audit; no foreign key, keeps the semester name");
    }

    /** Mga column na tanda na pag-aari ng isa sa mga ugat */
    private static final List<String> OWNER_COLUMNS = List.of("semester_id", "student_id", "company_id", "department_id",
            "document_requirement_id", "requirement_id", "evaluation_id");

    @Test
    void everyTableThatPointsAtASemesterOwnedRowIsResetOrKept() {
        Set<String> reset = new HashSet<>();
        SemesterResetService.TARGETS.forEach(x -> reset.add(x.table()));

        // 1) ang mga foreign key mula sa mga ugat, paakyat (anak ng anak)
        Set<String> seen = new LinkedHashSet<>(List.of("semesters", "students", "companies", "departments",
                "document_requirements", "evaluations"));
        Deque<String> queue = new ArrayDeque<>(seen);
        while (!queue.isEmpty()) {
            String parent = queue.poll();
            if (KEEP.containsKey(parent) && !parent.equals("semesters")) continue;
            for (String child : jdbc.queryForList("select distinct table_name from information_schema.key_column_usage "
                    + "where table_schema = database() and referenced_table_name = ?", String.class, parent)) {
                if (seen.add(child)) queue.add(child);
            }
        }
        // 2) at ang mga column na *_id ng mga ugat kahit walang foreign key
        for (String col : OWNER_COLUMNS) {
            seen.addAll(jdbc.queryForList("select distinct table_name from information_schema.columns "
                    + "where table_schema = database() and column_name = ?", String.class, col));
        }
        // ang mga lookup na tinuturo lang ng ugat (hal. coordinators) ay hindi kasama dahil anak lang ang hinahanap

        List<String> missing = seen.stream().filter(x -> !reset.contains(x) && !KEEP.containsKey(x)).sorted().toList();
        assertEquals(List.of(), missing, "add each table to SemesterResetService.TARGETS or to KEEP with a reason");
        List<String> both = reset.stream().filter(KEEP::containsKey).toList();
        assertEquals(List.of(), both, "a table cannot be both reset and kept");
        List<String> unknown = reset.stream().filter(x -> jdbc.queryForObject("select count(*) from information_schema.tables "
                + "where table_schema = database() and table_name = ?", Long.class, x) == 0).toList();
        assertEquals(List.of(), unknown, "every reset table exists");
    }

    // ================================================================== helpers

    private static final String DIR = "/api/director/semesters/";

    private Student registered(Student s) {
        s.setTemporaryPassword(null);
        s.setAccountState(Student.REGISTERED);
        s.setSetupCompletedAt(LocalDateTime.now().minusDays(2));
        s.setEmailVerifiedAt(LocalDateTime.now().minusDays(2));
        return s;
    }

    private String dir() {
        return jwt.generateToken(director.getEmail());
    }

    private long rows(String table, Long semesterId) {
        return jdbc.queryForObject("select count(*) from " + table + " where semester_id = ?", Long.class, semesterId);
    }

    private static int countOf(JsonNode preview, String label) {
        for (JsonNode n : preview.get("counts")) if (label.equals(n.get("label").asString())) return n.get("count").asInt();
        return -1;
    }

    /** Ang laman ng isang semester (para makitang walang nagbago) */
    private String snapshot(Long semesterId) {
        List<String> parts = new ArrayList<>();
        for (String table : List.of("students", "companies", "document_requirements", "announcements", "monthly_dtrs",
                "coordinator_saved_reports", "coordinator_report_audits")) {
            parts.add(table + "=" + jdbc.queryForList("select id from " + table + " where semester_id = ? order by id",
                    Long.class, semesterId));
        }
        parts.add("departments=" + jdbc.queryForList("select d.id from departments d join companies c on c.id = d.company_id "
                + "where c.semester_id = ? order by d.id", Long.class, semesterId));
        parts.add("events=" + jdbc.queryForList("select e.id from student_account_events e join students s on s.id = e.student_id "
                + "where s.semester_id = ? order by e.id", Long.class, semesterId));
        parts.add("attachments=" + jdbc.queryForList("select a.id from document_requirement_attachments a join "
                + "document_requirements r on r.id = a.document_requirement_id where r.semester_id = ? order by a.id",
                Long.class, semesterId));
        return String.join("|", parts);
    }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        String ip = "10.25." + (IP.get() / 250) + "." + (IP.getAndIncrement() % 250);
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

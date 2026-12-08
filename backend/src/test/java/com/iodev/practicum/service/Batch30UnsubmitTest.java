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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 30: pagbawi (unsubmit) at muling pagpasa ng student, kasama ang Checked na, at ang setting ng coordinator na
 * "Don't allow students to unsubmit". Totoong HTTP (buong filter chain) at totoong commit. Gawa-gawang datos lang
 * (tag b30-…); binubura ng TestPurge ang lahat ng ginawa ng test.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch30UnsubmitTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private PasswordEncoder encoder;
    @Autowired private StatusSwap statusSwap;
    @Autowired private SubmissionTimeliness timeliness;
    @Autowired private StudentProgressService progress;
    @Autowired private com.iodev.practicum.repository.StudentRepository studentRepository;

    private final JsonMapper json = JsonMapper.builder().build();
    private static final AtomicInteger IP = new AtomicInteger(1);

    private TestData t;
    private Coordinator c;
    private Coordinator other;
    private Semester sem;
    private Student ana;         // Deployed, sa coordinator na ito
    private Student otherStudent; // sa ibang coordinator
    private DocumentRequirement req;
    private DocumentRequirement midterm;
    private MonthlyWeeklyReport week1;
    private MonthlyWeeklyReport week2;
    private MonthlyWeeklyReport week3;
    private MonthlyWeeklyReport otherWeek;
    private MonthlyDtr march;
    private MonthlyDtr april;
    private MonthlyDtr may;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            c = t.coordinator("b30a");
            other = t.coordinator("b30b");
            sem = t.semester("B30 Semester " + t.tag);
            Company co = t.company(c, sem, "B30 Company");
            Department d = t.department(co, "IT");
            ana = registered(t.student(c, sem, "2099-30-1-" + t.tag, "Deployed", d));
            ana.setRenderedHours(BigDecimal.ZERO);
            ana.setOpenMidtermEvaluation(true);
            otherStudent = registered(t.student(other, sem, "2099-30-2-" + t.tag, "Deployed", d));
            req = requirement(c, "B30 Medical certificate", null, "pre");
            midterm = requirement(c, "Midterm Evaluation", EvaluationAccess.MIDTERM, EvaluationAccess.TYPE);
            week1 = week(c, LocalDate.of(2099, 3, 2));
            week2 = week(c, LocalDate.of(2099, 3, 9));
            week3 = week(c, LocalDate.of(2099, 3, 16));
            otherWeek = week(other, LocalDate.of(2099, 3, 2));
            march = month(c, "March 2099");
            april = month(c, "April 2099");
            may = month(c, "May 2099");
        });
    }

    private DocumentRequirement requirement(Coordinator owner, String title, String key, String type) {
        DocumentRequirement r = new DocumentRequirement();
        r.setCoordinator(owner);
        r.setSemester(sem);
        r.setTitle(title);
        r.setType(type);
        r.setSystemKey(key);
        r.setIsArchived(false);
        r.setCreatedAt(new Timestamp(System.currentTimeMillis()));
        em.persist(r);
        return r;
    }

    private MonthlyWeeklyReport week(Coordinator owner, LocalDate from) {
        MonthlyWeeklyReport w = new MonthlyWeeklyReport();
        w.setCoordinator(owner);
        w.setSemester(sem);
        w.setMonthFrom(Date.valueOf(from));
        w.setMonthTo(Date.valueOf(from.plusDays(5)));
        w.setIsArchived(false);
        em.persist(w);
        return w;
    }

    private MonthlyDtr month(Coordinator owner, String name) {
        MonthlyDtr m = new MonthlyDtr();
        m.setCoordinator(owner);
        m.setSemester(sem);
        m.setMonth(name);
        em.persist(m);
        return m;
    }

    private Student registered(Student s) {
        s.setTemporaryPassword(null);
        s.setAccountState(Student.REGISTERED);
        s.setPassword(encoder.encode("b30-own-pass"));
        s.setSetupCompletedAt(LocalDateTime.now().minusDays(2));
        s.setEmailVerifiedAt(LocalDateTime.now().minusDays(2));
        return s;
    }

    @AfterEach
    void cleanUp() {
        TestPurge.purge(jdbc, List.of(sem.getId()), List.of(c.getId(), other.getId()),
                List.of(c.getUser().getId(), other.getUser().getId()), t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id = ?", t.program.getCollege().getDirector().getId());
    }

    // ================================================================== each kind

    @Test
    void aRequirementCanBeTakenBackWhenTurnedInAndWhenCheckedAndKeepsItsFiles() throws Exception {
        String base = S + "requirement/" + req.getId();
        ok(send(post(base + "/links"), stu(ana), Map.of("url", "https://example.com/b30-medical", "name", "Medical")));
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));

        // For Checking -> Assigned; ang link ay nananatili
        JsonNode d = ok(send(post(base + "/unsubmit"), stu(ana), null));
        assertEquals("Assigned", d.get("status").asString());
        assertEquals(1, d.get("items").size());
        assertTrue(d.get("canEdit").asBoolean());

        // muling pagpasa, tapos Checked ng coordinator, tapos binawi ulit
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));
        ok(send(patch("/api/coordinator/tracking/status"), coord(c),
                Map.of("studentId", ana.getId(), "requirementId", req.getId(), "status", "CHECKED")));
        JsonNode checked = ok(send(get(base), stu(ana), null));
        assertTrue(checked.get("canUnsubmit").asBoolean(), "a Checked item can be taken back when the setting is off");
        assertEquals(1, progressDone("pre"));

        d = ok(send(post(base + "/unsubmit"), stu(ana), null));
        assertEquals("Assigned", d.get("status").asString());
        assertEquals(1, d.get("items").size());
        assertEquals(0, progressDone("pre"), "progress counts Checked only, so it drops at once");

        List<String> lines = new ArrayList<>();
        d.get("history").forEach(l -> lines.add(l.get("label").asString()));
        assertEquals(List.of("Turned in", "Unsubmitted", "Resubmitted", "Unsubmitted (was Checked)"), lines);

        // ang coordinator ay may parehong kasaysayan
        JsonNode h = ok(send(get("/api/coordinator/submission-history?scope=requirement&refId=" + req.getId()
                + "&studentId=" + ana.getId()), coord(c), null));
        assertEquals(4, h.size());
        assertEquals(404, code(send(get("/api/coordinator/submission-history?scope=requirement&refId=" + req.getId()
                + "&studentId=" + ana.getId()), coord(other), null)));

        // hindi pa naipapasa: walang babawiin
        assertEquals(400, code(send(post(base + "/unsubmit"), stu(ana), null)));
    }

    @Test
    void aCheckedWeeklyReportLosesItsRatingWhichStaysInTheHistory() throws Exception {
        String base = S + "weekly/" + week1.getId();
        ok(send(post(base + "/links"), stu(ana), Map.of("url", "https://example.com/b30-week")));
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));
        ok(send(patch("/api/coordinator/review/cell"), coord(c), Map.of("kind", "weekly", "studentId", ana.getId(),
                "itemId", week1.getId(), "status", "CHECKED", "rating", "VERY_GOOD")));
        assertEquals(1, progressDone("weekly"));
        assertEquals("CHECKED", periodStatus("weekly", week1.getId()));

        JsonNode d = ok(send(post(base + "/unsubmit"), stu(ana), null));
        assertEquals("Assigned", d.get("status").asString());
        assertNull(jdbc.queryForObject("select supervisor_evaluation from signed_weekly_reports where student_id = ? "
                + "and monthly_weekly_report_id = ?", Integer.class, ana.getId(), week1.getId()));
        assertEquals(3, jdbc.queryForObject("select previous_rating from submission_events where student_id = ? "
                + "and action = 'UNSUBMITTED'", Integer.class, ana.getId()));
        assertEquals(0, progressDone("weekly"));
        assertEquals("ASSIGNED", periodStatus("weekly", week1.getId()));

        // muling pagpasa: For Checking (hindi Checked) hanggang i-check ulit
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));
        assertEquals("FOR_CHECKING", periodStatus("weekly", week1.getId()));
        assertEquals(0, progressDone("weekly"));
    }

    @Test
    void anEvaluationCanBeTakenBackOnlyWhileItCanBeTurnedInAgain() throws Exception {
        String base = S + "requirement/" + midterm.getId();
        evaluationStatus("Checked");
        JsonNode open = ok(send(get(base), stu(ana), null));
        assertTrue(open.get("canUnsubmit").asBoolean());

        // sarado ang evaluation: ang Checked ay hindi binabawi (hindi na ito maipapasa ulit)
        jdbc.update("update students set open_midterm_evaluation = 0 where id = ?", ana.getId());
        assertFalse(ok(send(get(base), stu(ana), null)).get("canUnsubmit").asBoolean());
        MvcResult closed = send(post(base + "/unsubmit"), stu(ana), null);
        assertEquals(409, code(closed));
        assertEquals(StudentWorkService.CLOSED_CHECKED_MESSAGE, text(closed));
        assertEquals("Checked", evaluationStatusNow());

        // bukas ulit: puwede
        jdbc.update("update students set open_midterm_evaluation = 1 where id = ?", ana.getId());
        assertEquals("Assigned", ok(send(post(base + "/unsubmit"), stu(ana), null)).get("status").asString());

        // For Checking ay puwede ring bawiin
        evaluationStatus("For Checking");
        assertEquals("Assigned", ok(send(post(base + "/unsubmit"), stu(ana), null)).get("status").asString());
    }

    // ================================================================== rendered hours (one function)

    @Test
    void renderedHoursAreRecomputedFromCheckedDtrsOnly() throws Exception {
        turnInDtr(march, "40");
        turnInDtr(april, "50");
        turnInDtr(may, "60");
        // ang oras na inilagay ng student ay hindi pa binibilang (For Checking)
        assertEquals(0, rendered().compareTo(BigDecimal.ZERO));
        assertEquals("FOR_CHECKING", periodStatus("dtr", march.getId()), "a turned-in DTR is not Checked yet");
        assertEquals(0, progressDone("dtr"));

        checkDtr(march, "40");
        checkDtr(april, "50");
        checkDtr(may, "60");
        assertEquals(0, rendered().compareTo(new BigDecimal("150")));
        assertEquals(150, progressDone("dtr"));

        // binawi ang Abril: 100 na lang
        ok(send(post(S + "dtr/" + april.getId() + "/unsubmit"), stu(ana), null));
        assertEquals(0, rendered().compareTo(new BigDecimal("100")));
        assertEquals(100, progressDone("dtr"));
        assertEquals(0, new BigDecimal("50").compareTo(jdbc.queryForObject("select previous_hours from submission_events "
                + "where student_id = ? and action = 'UNSUBMITTED'", BigDecimal.class, ana.getId())));

        // muling pagpasa: hindi pa binibilang hangga't hindi chine-check
        turnInDtr(april, "55");
        assertEquals(0, rendered().compareTo(new BigDecimal("100")));
        checkDtr(april, "55");
        assertEquals(0, rendered().compareTo(new BigDecimal("155")));

        // ang pagbalik ng coordinator (Invalid) ay kinukuwenta rin mula sa simula
        ok(send(patch("/api/coordinator/review/cell"), coord(c), Map.of("kind", "dtr", "studentId", ana.getId(),
                "itemId", may.getId(), "status", "INVALID")));
        assertEquals(0, rendered().compareTo(new BigDecimal("95")));
    }

    // ================================================================== the setting

    @Test
    void theSettingTurnsUnsubmitOffOnTheServerAndTheCoordinatorCanStillReturnIt() throws Exception {
        String base = S + "requirement/" + req.getId();
        ok(send(post(base + "/links"), stu(ana), Map.of("url", "https://example.com/b30-locked")));
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));

        assertFalse(ok(send(get("/api/coordinator/settings"), coord(c), null)).get("unsubmitLocked").asBoolean(),
                "the default is off");
        JsonNode set = ok(send(put("/api/coordinator/settings"), coord(c), Map.of("unsubmitLocked", true))).get("settings");
        assertTrue(set.get("unsubmitLocked").asBoolean());
        assertTrue(set.get("weeklyEditor").asBoolean(), "the other switches are untouched");
        assertFalse(ok(send(get("/api/student/features"), stu(ana), null)).get("unsubmit").asBoolean());

        JsonNode d = ok(send(get(base), stu(ana), null));
        assertFalse(d.get("canUnsubmit").asBoolean());
        assertEquals(StudentWorkService.UNSUBMIT_OFF_MESSAGE, d.get("unsubmitBlocked").asString());
        MvcResult refused = send(post(base + "/unsubmit"), stu(ana), null);
        assertEquals(403, code(refused));
        assertEquals(StudentWorkService.UNSUBMIT_OFF_MESSAGE, text(refused));
        assertEquals("For Checking", attachmentStatus());
        assertEquals(0L, events("UNSUBMITTED"));

        // ang coordinator ay puwede pa ring magbalik (Invalid): makakapag-edit at makakapasa ulit ang student
        ok(send(patch("/api/coordinator/tracking/status"), coord(c),
                Map.of("studentId", ana.getId(), "requirementId", req.getId(), "status", "INVALID")));
        assertTrue(ok(send(get(base), stu(ana), null)).get("canEdit").asBoolean());
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));

        // ang ibang coordinator ay hindi apektado
        assertTrue(ok(send(get("/api/student/features"), stu(otherStudent), null)).get("unsubmit").asBoolean());

        // OFF ulit: puwede na
        ok(send(put("/api/coordinator/settings"), coord(c), Map.of("unsubmitLocked", false)));
        assertFalse(ok(send(get(base), stu(ana), null)).hasNonNull("unsubmitBlocked"));
        assertEquals("Assigned", ok(send(post(base + "/unsubmit"), stu(ana), null)).get("status").asString());
    }

    // ================================================================== archive, ownership

    @Test
    void anArchivedSemesterRefusesUnsubmitAndResubmit() throws Exception {
        String base = S + "requirement/" + req.getId();
        ok(send(post(base + "/links"), stu(ana), Map.of("url", "https://example.com/b30-arch")));
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));
        jdbc.update("update semesters set is_archived = 1 where id = ?", sem.getId());

        for (MvcResult r : List.of(send(post(base + "/unsubmit"), stu(ana), null),
                send(post(base + "/turn-in"), stu(ana), Map.of()))) {
            assertEquals(409, code(r), text(r));
            assertEquals(SemesterArchivedException.CODE, body(r).get("code").asString());
        }
        assertEquals("For Checking", attachmentStatus());
    }

    @Test
    void anotherStudentsItemIsNotFound() throws Exception {
        assertEquals(404, code(send(post(S + "weekly/" + otherWeek.getId() + "/unsubmit"), stu(ana), null)));
        assertEquals(404, code(send(post(S + "requirement/" + req.getId() + "/unsubmit"), stu(otherStudent), null)));
    }

    // ================================================================== race

    @Test
    void whenTheStatusChangedUnderneathOnlyOneWinsAndTheLoserGets409() throws Exception {
        turnInDtr(march, "40");
        // ang student ay nag-unsubmit; ang coordinator ay may lumang pahina (nakikita pa ang For Checking)
        ok(send(post(S + "dtr/" + march.getId() + "/unsubmit"), stu(ana), null));
        MvcResult stale = send(patch("/api/coordinator/review/cell"), coord(c), Map.of("kind", "dtr",
                "studentId", ana.getId(), "itemId", march.getId(), "status", "CHECKED", "hours", 40,
                "expected", "FOR_CHECKING"));
        assertEquals(409, code(stale), text(stale));
        assertEquals(StatusChangedException.CODE, body(stale).get("code").asString());
        assertEquals(0, rendered().compareTo(BigDecimal.ZERO), "nothing was counted");
        assertEquals("Assigned", dtrStatus(march));

        // pareho sa requirement (Tracking)
        String base = S + "requirement/" + req.getId();
        ok(send(post(base + "/links"), stu(ana), Map.of("url", "https://example.com/b30-race")));
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));
        ok(send(post(base + "/unsubmit"), stu(ana), null));
        MvcResult staleReq = send(patch("/api/coordinator/tracking/status"), coord(c), Map.of("studentId", ana.getId(),
                "requirementId", req.getId(), "status", "CHECKED", "expected", "FOR_CHECKING"));
        assertEquals(409, code(staleReq));
        assertEquals("Assigned", attachmentStatus());

        // ang mismong kondisyonal na pagpalit: ang may lumang batayan ay talo at walang nababago
        Long recordId = jdbc.queryForObject("select id from signed_dtrs where student_id = ? and monthly_dtr_id = ?",
                Long.class, ana.getId(), march.getId());
        assertThrows(StatusChangedException.class, () -> statusSwap.swap(StudentWorkService.DTR, recordId,
                "For Checking", "Checked", false, StatusSwap.COORDINATOR_LOST));
        assertEquals("Assigned", dtrStatus(march));
    }

    @Test
    void simultaneousUnsubmitAndCheckNeverDoubleCount() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        int[] outcome = new int[3]; // [student 409, coordinator 409, both 200]
        try {
            for (int round = 0; round < 6; round++) {
                turnInDtr(march, "40");
                CountDownLatch go = new CountDownLatch(1);
                Future<MvcResult> student = pool.submit(() -> { go.await(); return send(post(S + "dtr/" + march.getId()
                        + "/unsubmit"), stu(ana), null); });
                Future<MvcResult> coordinator = pool.submit(() -> { go.await(); return send(patch("/api/coordinator/review/cell"),
                        coord(c), Map.of("kind", "dtr", "studentId", ana.getId(), "itemId", march.getId(),
                                "status", "CHECKED", "hours", 40, "expected", "FOR_CHECKING")); });
                go.countDown();
                MvcResult s = student.get();
                MvcResult k = coordinator.get();
                for (MvcResult r : List.of(s, k)) {
                    assertTrue(code(r) == 200 || code(r) == 409, code(r) + " " + text(r));
                    if (code(r) == 409) assertEquals(StatusChangedException.CODE, body(r).get("code").asString());
                }
                if (code(s) == 409) outcome[0]++;
                else if (code(k) == 409) outcome[1]++;
                else outcome[2]++;
                // laging tugma: ang rendered hours ay ang kabuuan ng Checked lang
                String now = dtrStatus(march);
                BigDecimal expected = "Checked".equals(now) ? new BigDecimal("40") : BigDecimal.ZERO;
                assertEquals(0, rendered().compareTo(expected), "round " + round + ": " + now);
                // ihanda ang susunod na round
                if (!"Assigned".equals(now)) {
                    ok(send(patch("/api/coordinator/review/cell"), coord(c), Map.of("kind", "dtr", "studentId", ana.getId(),
                            "itemId", march.getId(), "status", "ASSIGNED")));
                }
            }
        } finally {
            pool.shutdownNow();
        }
        System.out.println("B30 race: student lost " + outcome[0] + ", coordinator lost " + outcome[1]
                + ", one after the other " + outcome[2]);
    }

    // ================================================================== notifications

    @Test
    void quickUnsubmitsMakeOneNotificationThatSaysWhenOneWasChecked() throws Exception {
        for (MonthlyWeeklyReport w : List.of(week1, week2, week3)) {
            ok(send(post(S + "weekly/" + w.getId() + "/links"), stu(ana), Map.of("url", "https://example.com/b30-" + w.getId())));
            ok(send(post(S + "weekly/" + w.getId() + "/turn-in"), stu(ana), Map.of()));
        }
        ok(send(patch("/api/coordinator/review/cell"), coord(c), Map.of("kind", "weekly", "studentId", ana.getId(),
                "itemId", week2.getId(), "status", "CHECKED", "rating", "GOOD")));
        assertEquals(3L, unread("turned_in"));

        ok(send(post(S + "weekly/" + week1.getId() + "/unsubmit"), stu(ana), null));
        List<Map<String, Object>> first = notes();
        assertEquals(1, first.size());
        assertEquals(SubmissionHistory.TYPE, first.get(0).get("type"));
        assertTrue(((String) first.get(0).get("title")).startsWith("Juan Cruz unsubmitted Week of"), first.toString());

        ok(send(post(S + "weekly/" + week2.getId() + "/unsubmit"), stu(ana), null));
        ok(send(post(S + "weekly/" + week3.getId() + "/unsubmit"), stu(ana), null));
        List<Map<String, Object>> all = notes();
        assertEquals(1, all.size(), "three quick unsubmits make one notification");
        assertEquals(SubmissionHistory.TYPE_CHECKED, all.get(0).get("type"));
        assertEquals("Juan Cruz unsubmitted 3 weekly reports", all.get(0).get("title"));
        assertTrue(((String) all.get(0).get("message")).startsWith("1 of them was already Checked"), all.toString());
        // ang luma na "turned in" ng mga binawi ay nabasa na (hindi na nakaabang)
        assertEquals(0L, unread("turned_in"));

        // muling pagpasa: ang karaniwang "turned in"
        ok(send(post(S + "weekly/" + week2.getId() + "/turn-in"), stu(ana), Map.of()));
        assertEquals(1L, unread("turned_in"));

        // isang Checked na binawi lang (bagong abiso pagkalipas ng 10 minuto): sinasabi na Checked ito
        jdbc.update("update coordinator_notifications set created_at = ? where coordinator_id = ? and type like 'unsubmitted%'",
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(11)), c.getId());
        ok(send(patch("/api/coordinator/review/cell"), coord(c), Map.of("kind", "weekly", "studentId", ana.getId(),
                "itemId", week2.getId(), "status", "CHECKED", "rating", "GOOD")));
        ok(send(post(S + "weekly/" + week2.getId() + "/unsubmit"), stu(ana), null));
        List<Map<String, Object>> later = notes();
        assertEquals(2, later.size());
        assertEquals(SubmissionHistory.TYPE_CHECKED, later.get(0).get("type"));
        assertTrue(((String) later.get(0).get("title")).endsWith("(it was Checked)"), later.toString());
    }

    // ================================================================== lateness, period files

    @Test
    void latenessUsesTheFirstTurnInNotTheResubmit() throws Exception {
        String base = S + "requirement/" + req.getId();
        ok(send(post(base + "/links"), stu(ana), Map.of("url", "https://example.com/b30-late")));
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));
        ok(send(post(base + "/unsubmit"), stu(ana), null));
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));
        // ang unang pagpasa ay bago ang due date; ang muling pagpasa ay pagkatapos
        Timestamp due = Timestamp.valueOf(LocalDateTime.now().minusDays(1));
        jdbc.update("update document_requirements set due_date = ? where id = ?", due, req.getId());
        jdbc.update("update submission_events set created_at = ? where student_id = ? and action = 'TURNED_IN'",
                Timestamp.valueOf(LocalDateTime.now().minusDays(3)), ana.getId());
        jdbc.update("update submission_files set created_at = ? where student_id = ?", Timestamp.valueOf(LocalDateTime.now()),
                ana.getId());

        SubmissionTimeliness.Item item = timelinessOf(req.getId());
        assertEquals(1, item.onTime());
        assertEquals(0, item.late());

        // kung ang unang pagpasa mismo ay huli, Late
        jdbc.update("update submission_events set created_at = ? where student_id = ? and action = 'TURNED_IN'",
                Timestamp.valueOf(LocalDateTime.now()), ana.getId());
        assertEquals(1, timelinessOf(req.getId()).late());
    }

    @Test
    void theCoordinatorsPeriodFilesDoNotChangeWhenAStudentUnsubmitsOrResubmits() throws Exception {
        jdbc.update("insert into period_materials (monthly_weekly_report_id, title, category, name, stored_name, "
                + "content_type, size_bytes, created_at, updated_at) values (?, 'B30 form', 'WEEKLY_REPORT_FORM', "
                + "'b30-form.pdf', 'periods/weekly/b30/x.pdf', 'application/pdf', 10, now(), now())", week1.getId());
        List<Map<String, Object>> before = jdbc.queryForList("select * from period_materials where monthly_weekly_report_id = ?",
                week1.getId());

        String base = S + "weekly/" + week1.getId();
        ok(send(post(base + "/links"), stu(ana), Map.of("url", "https://example.com/b30-pf")));
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));
        ok(send(patch("/api/coordinator/review/cell"), coord(c), Map.of("kind", "weekly", "studentId", ana.getId(),
                "itemId", week1.getId(), "status", "CHECKED", "rating", "GOOD")));
        JsonNode d = ok(send(post(base + "/unsubmit"), stu(ana), null));
        assertEquals(1, d.get("materials").size());
        ok(send(post(base + "/turn-in"), stu(ana), Map.of()));

        assertEquals(before, jdbc.queryForList("select * from period_materials where monthly_weekly_report_id = ?",
                week1.getId()));
    }

    // ================================================================== helpers

    private static final String S = "/api/student/work/";

    private void turnInDtr(MonthlyDtr m, String hours) throws Exception {
        String base = S + "dtr/" + m.getId();
        JsonNode d = ok(send(get(base), stu(ana), null));
        if (d.get("items").isEmpty()) {
            ok(send(post(base + "/links"), stu(ana), Map.of("url", "https://example.com/b30-dtr-" + m.getId())));
        }
        ok(send(post(base + "/turn-in"), stu(ana), Map.of("hours", new BigDecimal(hours))));
    }

    private void checkDtr(MonthlyDtr m, String hours) throws Exception {
        ok(send(patch("/api/coordinator/review/cell"), coord(c), Map.of("kind", "dtr", "studentId", ana.getId(),
                "itemId", m.getId(), "status", "CHECKED", "hours", new BigDecimal(hours), "expected", "FOR_CHECKING")));
    }

    private BigDecimal rendered() {
        return jdbc.queryForObject("select rendered_hours from students where id = ?", BigDecimal.class, ana.getId());
    }

    /** Ang bilang ng "done" sa Progress (requirements = Checked, weekly = rated, dtr = oras) */
    private int progressDone(String category) {
        return tx.execute(s -> {
            Student fresh = studentRepository.findById(ana.getId()).orElseThrow();
            StudentProgressService.Snapshot snap = progress.load(c.getId(), sem.getId(), List.of(fresh));
            return progress.categories(fresh, snap, false).stream().filter(x -> x.key().equals(category))
                    .findFirst().orElseThrow().done();
        });
    }

    private String periodStatus(String kind, Long id) throws Exception {
        JsonNode rows = ok(send(get("/api/coordinator/requirements/" + kind + "/" + id + "/submissions"), coord(c), null))
                .get("students");
        for (JsonNode r : rows) if (r.get("studentId").asLong() == ana.getId()) return r.get("status").asString();
        return null;
    }

    private SubmissionTimeliness.Item timelinessOf(Long requirementId) {
        return tx.execute(s -> {
            Student fresh = studentRepository.findById(ana.getId()).orElseThrow();
            return timeliness.items(c.getId(), sem.getId(), List.of(fresh)).stream()
                    .filter(i -> i.kind().equals(SubmissionTimeliness.REQUIREMENT) && i.refId().equals(requirementId))
                    .findFirst().orElseThrow();
        });
    }

    private void evaluationStatus(String status) {
        jdbc.update("delete from document_requirement_attachments where student_id = ? and document_requirement_id = ?",
                ana.getId(), midterm.getId());
        jdbc.update("insert into document_requirement_attachments (student_id, document_requirement_id, status, created_at, "
                + "updated_at) values (?, ?, ?, now(), now())", ana.getId(), midterm.getId(), status);
    }

    private String evaluationStatusNow() {
        return jdbc.queryForObject("select status from document_requirement_attachments where student_id = ? "
                + "and document_requirement_id = ?", String.class, ana.getId(), midterm.getId());
    }

    private String attachmentStatus() {
        return jdbc.queryForObject("select status from document_requirement_attachments where student_id = ? "
                + "and document_requirement_id = ?", String.class, ana.getId(), req.getId());
    }

    private String dtrStatus(MonthlyDtr m) {
        return jdbc.queryForObject("select status from signed_dtrs where student_id = ? and monthly_dtr_id = ?",
                String.class, ana.getId(), m.getId());
    }

    private long events(String action) {
        return jdbc.queryForObject("select count(*) from submission_events where student_id = ? and action = ?",
                Long.class, ana.getId(), action);
    }

    private long unread(String type) {
        return jdbc.queryForObject("select count(*) from coordinator_notifications where coordinator_id = ? and type = ? "
                + "and read_at is null", Long.class, c.getId(), type);
    }

    private List<Map<String, Object>> notes() {
        return jdbc.queryForList("select type, title, message from coordinator_notifications where coordinator_id = ? "
                + "and type like 'unsubmitted%' order by id desc", c.getId());
    }

    private String coord(Coordinator x) { return jwt.generateToken(x.getUser().getEmail()); }
    private String stu(Student s) { return jwt.generateToken(s.getEmail()); }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        String ip = "10.30." + (IP.get() / 250) + "." + (IP.getAndIncrement() % 250);
        req.with(r -> { r.setRemoteAddr(ip); return r; });
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req).andReturn();
    }

    private JsonNode ok(MvcResult r) throws Exception {
        assertEquals(200, code(r), r.getRequest().getRequestURI() + " -> " + text(r) + " " + r.getResolvedException());
        return body(r);
    }

    private JsonNode body(MvcResult r) throws Exception { return json.readTree(text(r)); }
    private static int code(MvcResult r) { return r.getResponse().getStatus(); }
    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(); }
}

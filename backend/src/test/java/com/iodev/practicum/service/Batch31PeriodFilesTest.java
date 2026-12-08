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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 31: mga file ng coordinator sa weekly report period at DTR month. Totoong HTTP (buong filter chain) at
 * totoong commit (ang bantay ng naka-archive na semester ay gumagana sa commit). Gawa-gawang datos at file lang
 * (tag b31-…); binubura ng TestPurge at ng cleanUp ang mga row at file na ginawa ng test.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch31PeriodFilesTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private PasswordEncoder encoder;
    @Autowired private FileStorageService storage;
    @Autowired private PendingFileCleanup cleanup;

    private final JsonMapper json = JsonMapper.builder().build();
    private static final AtomicInteger IP = new AtomicInteger(1);

    private TestData t;
    private Coordinator c;
    private Coordinator other;
    private Semester sem;
    private Student deployed;     // sa coordinator na ito, Deployed
    private Student pending;      // sa coordinator na ito, hindi pa deployed
    private Student otherStudent; // sa ibang coordinator, Deployed
    private MonthlyWeeklyReport week;
    private MonthlyDtr month;
    private MonthlyWeeklyReport otherWeek;
    private final List<Path> madeFiles = new ArrayList<>();

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            c = t.coordinator("b31a");
            other = t.coordinator("b31b");
            sem = t.semester("B31 Semester " + t.tag);
            Company co = t.company(c, sem, "B31 Company");
            Department d = t.department(co, "IT");
            deployed = registered(t.student(c, sem, "2099-31-1-" + t.tag, "Deployed", d));
            pending = registered(t.student(c, sem, "2099-31-2-" + t.tag, "Pending", null));
            otherStudent = registered(t.student(other, sem, "2099-31-3-" + t.tag, "Deployed", d));
            week = week(c, LocalDate.of(2099, 3, 2));
            otherWeek = week(other, LocalDate.of(2099, 3, 2));
            month = new MonthlyDtr();
            month.setCoordinator(c);
            month.setSemester(sem);
            month.setMonth("March 2099");
            em.persist(month);
        });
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

    private Student registered(Student s) {
        s.setTemporaryPassword(null);
        s.setAccountState(Student.REGISTERED);
        s.setPassword(encoder.encode("b31-own-pass"));
        s.setSetupCompletedAt(LocalDateTime.now().minusDays(2));
        s.setEmailVerifiedAt(LocalDateTime.now().minusDays(2));
        return s;
    }

    @AfterEach
    void cleanUp() throws Exception {
        // ang mga file na na-save ng test (nasa periods/<type>/<id>/)
        for (String stored : jdbc.queryForList("select stored_name from period_materials where monthly_weekly_report_id in (?, ?) "
                + "or monthly_dtr_id = ?", String.class, week.getId(), otherWeek.getId(), month.getId())) {
            storage.delete(stored);
        }
        jdbc.update("delete from pending_file_deletions where semester_id = ?", sem.getId());
        // ang mga walang lamang folder ng test
        for (String dir : List.of("periods/weekly/" + week.getId(), "periods/weekly/" + otherWeek.getId(),
                "periods/dtr/" + month.getId())) {
            Path p = storage.resolve(dir);
            if (p != null && Files.isDirectory(p)) madeFiles.add(p);
        }
        for (Path p : madeFiles) {
            if (Files.isDirectory(p)) {
                try (var list = Files.list(p)) { for (Path x : list.toList()) Files.deleteIfExists(x); }
            }
            Files.deleteIfExists(p);
        }
        TestPurge.purge(jdbc, List.of(sem.getId()), List.of(c.getId(), other.getId()),
                List.of(c.getUser().getId(), other.getUser().getId()), t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id = ?", t.program.getCollege().getDirector().getId());
    }

    // ================================================================== upload, list, edit, download

    @Test
    void theCoordinatorUploadsSeveralFilesAndOnlyStudentsWhoSeeThePeriodCanDownloadThem() throws Exception {
        String base = W + week.getId() + "/materials";
        JsonNode up = ok(upload(base, coord(c), List.of(
                pdf("Sample weekly report form.pdf", "weekly form"),
                pdf("Sample DTR form.pdf", "dtr form"),
                file("notes.docx", "docx")),
                "[{\"title\":\"Weekly report form\",\"category\":\"WEEKLY_REPORT_FORM\"},"
                        + "{\"title\":\"\",\"category\":\"DTR_FORM\"},{\"category\":\"OTHER\"}]"));
        assertEquals(3, up.size());
        assertEquals("Weekly report form", up.get(0).get("title").asString());
        assertTrue(up.get(1).get("title").isNull(), "an empty title is stored as null");
        assertEquals("DTR_FORM", up.get(1).get("category").asString());

        JsonNode list = ok(send(get(base), coord(c), null));
        assertEquals(3, list.get("items").size());
        assertEquals(20, list.get("maxFiles").asInt());
        assertTrue(list.get("template").isNull());
        long firstId = list.get("items").get(0).get("id").asLong();

        // ang coordinator ay nakakabukas ng file
        MvcResult f = send(get(base + "/" + firstId + "/file"), coord(c), null);
        assertEquals(200, code(f));
        assertEquals("weekly form", f.getResponse().getContentAsString());

        // palitan ang title at uri
        JsonNode edited = ok(send(patch(base + "/" + firstId), coord(c),
                Map.of("title", "  Weekly   report form (v2) ", "category", "OTHER")));
        assertEquals("Weekly report form (v2)", edited.get("title").asString());
        assertEquals("OTHER", edited.get("category").asString());

        // ang student ng coordinator na ito na Deployed: nakikita at nada-download
        JsonNode detail = ok(send(get(S + "weekly/" + week.getId()), stu(deployed), null));
        assertEquals(3, detail.get("materials").size(), detail.toString());
        assertEquals("Weekly report form (v2)", detail.get("materials").get(0).get("title").asString());
        MvcResult sf = send(get(S + "weekly/" + week.getId() + "/materials/" + firstId + "/file"), stu(deployed), null);
        assertEquals(200, code(sf));
        assertEquals("weekly form", sf.getResponse().getContentAsString());

        // hindi pa deployed, student ng ibang coordinator: hindi nakikita ang period (404)
        assertEquals(404, code(send(get(S + "weekly/" + week.getId()), stu(pending), null)));
        assertEquals(404, code(send(get(S + "weekly/" + week.getId() + "/materials/" + firstId + "/file"), stu(pending), null)));
        assertEquals(404, code(send(get(S + "weekly/" + week.getId() + "/materials/" + firstId + "/file"), stu(otherStudent), null)));
        // ang id ng file ay hindi magagamit sa ibang period o sa DTR
        assertEquals(404, code(send(get(S + "weekly/" + otherWeek.getId() + "/materials/" + firstId + "/file"), stu(otherStudent), null)));
        assertEquals(404, code(send(get(S + "dtr/" + month.getId() + "/materials/" + firstId + "/file"), stu(deployed), null)));
        // ibang coordinator: 403; walang login: tinatanggihan
        assertEquals(403, code(send(get(base), coord(other), null)));
        assertEquals(403, code(send(get(base + "/" + firstId + "/file"), coord(other), null)));
        int anon = code(send(get(base + "/" + firstId + "/file"), null, null));
        assertTrue(anon == 401 || anon == 403, "anonymous: " + anon);
        int anonStudent = code(send(get(S + "weekly/" + week.getId() + "/materials/" + firstId + "/file"), null, null));
        assertTrue(anonStudent == 401 || anonStudent == 403, "anonymous student path: " + anonStudent);

        // DTR month: default na uri ay DTR form; nakikita ng student
        String dtrBase = D + month.getId() + "/materials";
        JsonNode dtr = ok(upload(dtrBase, coord(c), List.of(pdf("Blank DTR.pdf", "dtr")), null));
        assertEquals("DTR_FORM", dtr.get(0).get("category").asString());
        JsonNode dtrDetail = ok(send(get(S + "dtr/" + month.getId()), stu(deployed), null));
        assertEquals(1, dtrDetail.get("materials").size());
    }

    @Test
    void theSameTypesSizeAndCountLimitsAsRequirementAttachments() throws Exception {
        String base = W + week.getId() + "/materials";
        MvcResult exe = upload(base, coord(c), List.of(file("setup.exe", "x")), null);
        assertEquals(400, code(exe));
        assertTrue(text(exe).contains("\"setup.exe\" isn't an allowed file type"), text(exe));

        MvcResult big = upload(base, coord(c), List.of(new MockMultipartFile("files", "big.pdf", "application/pdf",
                new byte[(int) FileStorageService.MAX_FILE_BYTES + 1])), null);
        assertEquals(400, code(big));
        assertTrue(text(big).contains("\"big.pdf\" is larger than 20 MB"), text(big));

        List<MockMultipartFile> eleven = new ArrayList<>();
        for (int i = 0; i < 11; i++) eleven.add(pdf("f" + i + ".pdf", "x"));
        assertTrue(text(upload(base, coord(c), eleven, null)).contains("up to 10 files at a time"));

        MvcResult badKind = upload(base, coord(c), List.of(pdf("a.pdf", "x")), "[{\"category\":\"PHOTO\"}]");
        assertEquals(400, code(badKind));
        assertTrue(text(badKind).contains("\"a.pdf\": Choose the kind of file."), text(badKind));
        MvcResult angle = upload(base, coord(c), List.of(pdf("a.pdf", "x")), "[{\"title\":\"<b>form</b>\"}]");
        assertEquals(400, code(angle));
        assertTrue(text(angle).contains("Don't use < or >"), text(angle));
        MvcResult longTitle = upload(base, coord(c), List.of(pdf("a.pdf", "x")), "[{\"title\":\"" + "x".repeat(121) + "\"}]");
        assertTrue(text(longTitle).contains("max 120"), text(longTitle));
        assertEquals(0, rows(), "nothing is saved when one file is refused");

        // hanggang 20 sa isang period
        for (int round = 0; round < 2; round++) {
            List<MockMultipartFile> ten = new ArrayList<>();
            for (int i = 0; i < 10; i++) ten.add(pdf("r" + round + "-" + i + ".pdf", "x"));
            ok(upload(base, coord(c), ten, null));
        }
        MvcResult more = upload(base, coord(c), List.of(pdf("21.pdf", "x")), null);
        assertEquals(400, code(more));
        assertTrue(text(more).contains("up to 20 files"), text(more));
        assertEquals(20, rows());
    }

    @Test
    void creatingAPeriodWithoutFilesWorksAsBeforeAndTheOldTemplateStillShows() throws Exception {
        MvcResult created = send(post("/api/coordinator/tracking/weekly/periods"), coord(c),
                Map.of("semesterId", sem.getId(), "dateFrom", "2099-04-06", "dateTo", "2099-04-11"));
        assertEquals(200, code(created), text(created));
        long id = body(created).get("id").asLong();
        JsonNode list = ok(send(get(W + id + "/materials"), coord(c), null));
        assertEquals(0, list.get("items").size());
        JsonNode detail = ok(send(get(S + "weekly/" + id), stu(deployed), null));
        assertEquals(0, detail.get("materials").size());

        // ang lumang "template" ng period ay hindi ginalaw: nasa listahan ng coordinator at sa page ng student
        jdbc.update("update monthly_weekly_reports set template = ? where id = ?", "templates/b31-old-form.pdf", week.getId());
        JsonNode withTemplate = ok(send(get(W + week.getId() + "/materials"), coord(c), null));
        assertEquals("b31-old-form.pdf", withTemplate.get("template").get("name").asString());
        JsonNode studentView = ok(send(get(S + "weekly/" + week.getId()), stu(deployed), null));
        assertEquals("b31-old-form.pdf", studentView.get("templateName").asString());
        jdbc.update("delete from monthly_weekly_reports where id = ?", id);
    }

    // ================================================================== delete and the hourly retry

    @Test
    void deleteRemovesTheRowAndTheFileAndAStuckFileIsRetriedHourly() throws Exception {
        String base = W + week.getId() + "/materials";
        JsonNode up = ok(upload(base, coord(c), List.of(pdf("one.pdf", "1"), pdf("two.pdf", "2")), null));
        long one = up.get(0).get("id").asLong();
        long two = up.get(1).get("id").asLong();
        String oneStored = jdbc.queryForObject("select stored_name from period_materials where id = ?", String.class, one);
        Path onePath = storage.resolve(oneStored);
        assertTrue(Files.isRegularFile(onePath));

        JsonNode del = ok(send(delete(base + "/" + one), coord(c), null));
        assertTrue(del.get("fileDeleted").asBoolean());
        assertFalse(Files.exists(onePath), "the stored file is deleted");
        assertEquals(1, rows());
        assertEquals(404, code(send(delete(base + "/" + one), coord(c), null)));
        assertEquals(403, code(send(delete(base + "/" + two), coord(other), null)));

        // gawa-gawang pagkabigo: palitan ang file ng folder na may laman (hindi mabubura bilang file)
        String twoStored = jdbc.queryForObject("select stored_name from period_materials where id = ?", String.class, two);
        Path twoPath = storage.resolve(twoStored);
        Files.delete(twoPath);
        Files.createDirectories(twoPath);
        Path inside = twoPath.resolve("inside.txt");
        Files.writeString(inside, "x");
        madeFiles.add(twoPath);

        JsonNode stuck = ok(send(delete(base + "/" + two), coord(c), null));
        assertFalse(stuck.get("fileDeleted").asBoolean());
        assertEquals(0, rows(), "the row is removed even when the file stays");
        assertEquals(twoStored, jdbc.queryForObject("select stored_path from pending_file_deletions where semester_id = ?",
                String.class, sem.getId()));

        int[] first = cleanup.run();
        assertEquals(1, first[1], "still stuck");
        assertEquals(1, jdbc.queryForObject("select attempts from pending_file_deletions where semester_id = ?",
                Integer.class, sem.getId()));
        Files.delete(inside);
        cleanup.run();
        assertEquals(0, jdbc.queryForObject("select count(*) from pending_file_deletions where semester_id = ?",
                Long.class, sem.getId()));
        assertFalse(Files.exists(twoPath));
        // idempotent: wala nang gagawin
        assertArrayEquals(new int[] {0, 0}, onlyMine(cleanup.run()));
    }

    /** Ang ibang row sa pending_file_deletions (kung mayroon sa DB) ay hindi bahagi ng test na ito */
    private int[] onlyMine(int[] r) {
        long left = jdbc.queryForObject("select count(*) from pending_file_deletions where semester_id = ?", Long.class, sem.getId());
        return new int[] {0, (int) left};
    }

    // ================================================================== archived semester

    @Test
    void anArchivedSemesterIsReadOnlyButFilesCanStillBeDownloaded() throws Exception {
        String base = W + week.getId() + "/materials";
        JsonNode up = ok(upload(base, coord(c), List.of(pdf("kept.pdf", "kept")), null));
        long id = up.get(0).get("id").asLong();
        jdbc.update("update semesters set is_archived = 1 where id = ?", sem.getId());

        for (MvcResult r : List.of(
                upload(base, coord(c), List.of(pdf("new.pdf", "x")), null),
                send(patch(base + "/" + id), coord(c), Map.of("title", "Changed")),
                send(delete(base + "/" + id), coord(c), null))) {
            assertEquals(409, code(r), r.getRequest().getRequestURI() + " -> " + text(r));
            assertEquals(SemesterArchivedException.CODE, body(r).get("code").asString());
        }
        assertEquals(1, rows());
        assertNull(jdbc.queryForObject("select title from period_materials where id = ?", String.class, id));

        assertEquals("kept", send(get(base + "/" + id + "/file"), coord(c), null).getResponse().getContentAsString());
        assertEquals(1, ok(send(get(S + "weekly/" + week.getId()), stu(deployed), null)).get("materials").size());
        assertEquals("kept", send(get(S + "weekly/" + week.getId() + "/materials/" + id + "/file"), stu(deployed), null)
                .getResponse().getContentAsString());
    }

    // ================================================================== helpers

    private static final String W = "/api/coordinator/requirements/weekly/";
    private static final String D = "/api/coordinator/requirements/dtr/";
    private static final String S = "/api/student/work/";

    private long rows() {
        return jdbc.queryForObject("select count(*) from period_materials where monthly_weekly_report_id = ?", Long.class, week.getId());
    }

    private String coord(Coordinator x) { return jwt.generateToken(x.getUser().getEmail()); }
    private String stu(Student s) { return jwt.generateToken(s.getEmail()); }

    private static MockMultipartFile pdf(String name, String content) {
        return new MockMultipartFile("files", name, "application/pdf", content.getBytes(StandardCharsets.UTF_8));
    }

    private static MockMultipartFile file(String name, String content) {
        return new MockMultipartFile("files", name, "application/octet-stream", content.getBytes(StandardCharsets.UTF_8));
    }

    private MvcResult upload(String url, String bearer, List<MockMultipartFile> files, String meta) throws Exception {
        MockMultipartHttpServletRequestBuilder req = multipart(url);
        files.forEach(req::file);
        if (meta != null) req.param("meta", meta);
        return send(req, bearer, null);
    }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        String ip = "10.31." + (IP.get() / 250) + "." + (IP.getAndIncrement() % 250);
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

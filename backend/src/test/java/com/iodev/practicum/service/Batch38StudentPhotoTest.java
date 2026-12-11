package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.repository.PendingFileDeletionRepository;
import com.iodev.practicum.security.JwtUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 38: ang profile photo ng student, sa totoong HTTP at totoong commit, sa local storage (STORAGE_LOCAL_DIR).
 * GAWA-GAWANG datos lang (tag b38-…) sa sariling semester ng test; binubura ng TestPurge pagkatapos.
 * Ang S3 ay nasa Batch38PhotoS3Test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class Batch38StudentPhotoTest {

    static final String OWN = "/api/student/profile/photo";

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private RequirementStorage storage;
    @Autowired private PendingFileCleanup cleanup;
    @Autowired private PendingFileDeletionRepository pendingRepo;

    private final JsonMapper json = JsonMapper.builder().build();
    private TestData t;
    private Director director;
    private Coordinator c;
    private Coordinator otherC;
    private Semester sem;
    private Student st;
    private Student other;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            director = new Director();
            director.setFullname("Director " + t.tag);
            director.setEmail("b38-dir-" + t.tag + "@test.local");
            director.setPassword("x");
            em.persist(director);
            c = t.coordinator("b38");
            otherC = t.coordinator("b38o");
            sem = t.semester("B38 Photo " + t.tag);
            st = registered(t.student(c, sem, "2099-38-1-" + t.tag, "Pending", null));
            other = registered(t.student(otherC, sem, "2099-38-2-" + t.tag, "Pending", null));
        });
    }

    @AfterEach
    void cleanUp() throws Exception {
        jdbc.update("update semesters set is_archived = 0 where id = ?", sem.getId());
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

    // ------------------------------------------------------------------ tests

    @Test
    void uploadGivesA512JpegWithoutExifOnlyThroughTheApp(CapturedOutput output) throws Exception {
        JsonNode profileBefore = body(send(get("/api/student/profile"), tok(st)));
        assertTrue(profileBefore.has("photoVersion") && profileBefore.get("photoVersion").isNull(), "additive: null when none");
        assertEquals(404, code(send(get(OWN), tok(st))), "no photo yet");

        MvcResult up = upload(st, Batch38PhotoImagesTest.jpegWithExifAndGps(1024, 1024));
        assertEquals(200, code(up), text(up));
        String version = body(up).get("photoVersion").asString();
        assertNotNull(version);

        MvcResult got = send(get(OWN), tok(st));
        assertEquals(200, code(got));
        assertEquals("image/jpeg", got.getResponse().getContentType());
        assertTrue(got.getResponse().getHeader("Cache-Control").contains("private"), got.getResponse().getHeader("Cache-Control"));
        assertEquals("\"" + version + "\"", got.getResponse().getHeader("ETag"));
        assertEquals("nosniff", got.getResponse().getHeader("X-Content-Type-Options"));
        byte[] jpeg = got.getResponse().getContentAsByteArray();
        assertEquals(512, ImageIO.read(new ByteArrayInputStream(jpeg)).getWidth());
        assertFalse(Batch38PhotoImagesTest.contains(jpeg, "Exif"));
        assertFalse(Batch38PhotoImagesTest.contains(jpeg, "GPS-16.0335N"));

        // Same version → 304 (walang laman)
        MvcResult cached = mvc.perform(get(OWN).header("Authorization", "Bearer " + tok(st)).header("If-None-Match", "\"" + version + "\"")).andReturn();
        assertEquals(304, code(cached));

        // Ang key: student-photos/<semester>/<student>/<uuid>.jpg; ang profile ay may version
        String key = keyOf(st);
        assertTrue(key.matches("student-photos/" + sem.getId() + "/" + st.getId() + "/[0-9a-f-]{36}\\.jpg"), key);
        assertEquals(version, body(send(get("/api/student/profile"), tok(st))).get("photoVersion").asString());

        // Audit: id lang; walang pangalan, email o key sa log
        assertEquals(1, events(st, StudentAccountEvent.PHOTO_SET));
        assertTrue(output.getOut().contains("Student photo set: student " + st.getId()));
        assertNoPersonalData(output);
    }

    @Test
    void replaceDeletesTheOldFileAndRemoveDeletesTheFile() throws Exception {
        assertEquals(200, code(upload(st, Batch38PhotoImagesTest.jpeg(600, 600))));
        String first = keyOf(st);
        assertTrue(exists(first));

        assertEquals(200, code(upload(st, Batch38PhotoImagesTest.image("png", 300, 300, java.awt.image.BufferedImage.TYPE_INT_RGB))));
        String second = keyOf(st);
        assertNotEquals(first, second);
        assertFalse(exists(first), "old file deleted after the commit");
        assertTrue(exists(second));

        MvcResult removed = send(delete(OWN), tok(st));
        assertEquals(200, code(removed), text(removed));
        assertTrue(body(removed).get("photoVersion").isNull());
        assertNull(keyOf(st));
        assertFalse(exists(second), "file deleted");
        assertEquals(404, code(send(get(OWN), tok(st))));
        assertEquals(1, events(st, StudentAccountEvent.PHOTO_REMOVED));
        // Wala nang photo: ang pag-alis ulit ay walang ginagawa
        assertEquals(200, code(send(delete(OWN), tok(st))));
        assertEquals(1, events(st, StudentAccountEvent.PHOTO_REMOVED));
    }

    @Test
    void refusedUploadsStoreNothing() throws Exception {
        MvcResult text = mvc.perform(multipart(OWN).file(new MockMultipartFile("file", "photo.jpg", "image/jpeg",
                "not really a photo".getBytes(StandardCharsets.UTF_8))).header("Authorization", "Bearer " + tok(st))).andReturn();
        assertEquals(400, code(text));
        assertTrue(text(text).contains(StudentPhotoImages.NOT_A_PHOTO), text(text));
        MvcResult small = upload(st, Batch38PhotoImagesTest.jpeg(64, 64));
        assertEquals(400, code(small));
        assertTrue(text(small).contains(StudentPhotoImages.TOO_SMALL), text(small));
        byte[] big = new byte[StudentPhotoImages.MAX_BYTES + 10];
        System.arraycopy(Batch38PhotoImagesTest.jpeg(300, 300), 0, big, 0, 3);
        MvcResult tooBig = upload(st, big);
        assertEquals(400, code(tooBig));
        assertTrue(text(tooBig).contains("5 MB"), text(tooBig));
        assertNull(keyOf(st));
        assertEquals(0, events(st, StudentAccountEvent.PHOTO_SET));
    }

    @Test
    void onlyTheStudentAndTheirOwnCoordinatorCanSeeIt() throws Exception {
        assertEquals(200, code(upload(st, Batch38PhotoImagesTest.jpeg(400, 400))));
        String url = "/api/coordinator/student-management/" + st.getId() + "/photo";

        MvcResult mine = send(get(url), tok(c));
        assertEquals(200, code(mine));
        assertEquals("image/jpeg", mine.getResponse().getContentType());
        JsonNode detail = body(send(get("/api/coordinator/student-management/" + st.getId()), tok(c)));
        assertEquals(StudentPhotoService.version(reload(st)), detail.get("photoVersion").asString());

        assertEquals(404, code(send(get(url), tok(otherC))), "another coordinator: as if it didn't exist");
        assertEquals(404, code(send(delete(url), tok(otherC))));
        assertEquals(404, code(send(get("/api/coordinator/student-management/999999999/photo"), tok(c))));
        assertEquals(403, code(send(get(url), dirTok())), "director: no access");
        assertEquals(403, code(send(get(url), tok(other))), "another student");
        int anon = code(send(get(url), null));
        assertTrue(anon == 401 || anon == 403, "anonymous: " + anon);
        int anonOwn = code(send(get(OWN), null));
        assertTrue(anonOwn == 401 || anonOwn == 403, "anonymous: " + anonOwn);
        // Ang ibang student ay nakikita lang ang sarili niya (wala siyang photo)
        assertEquals(404, code(send(get(OWN), tok(other))));
        // Walang public na daan
        assertTrue(code(send(get("/api/public/student-photos/" + st.getId()), null)) >= 400);
    }

    @Test
    void theCoordinatorCanRemoveAnInappropriatePhoto(CapturedOutput output) throws Exception {
        assertEquals(200, code(upload(st, Batch38PhotoImagesTest.jpeg(400, 400))));
        String key = keyOf(st);
        MvcResult r = send(delete("/api/coordinator/student-management/" + st.getId() + "/photo"), tok(c));
        assertEquals(200, code(r), text(r));
        assertNull(keyOf(st));
        assertFalse(exists(key));
        assertEquals(1, events(st, StudentAccountEvent.PHOTO_REMOVED_BY_COORDINATOR));
        Long actor = jdbc.queryForObject("select actor_user_id from student_account_events where student_id = ? and type = ?",
                Long.class, st.getId(), StudentAccountEvent.PHOTO_REMOVED_BY_COORDINATOR);
        assertEquals(c.getUser().getId(), actor);
        assertTrue(output.getOut().contains("Student photo removed: student " + st.getId() + " by coordinator " + c.getId()));
        assertNoPersonalData(output);
    }

    @Test
    void archivedSemesterIsReadOnly() throws Exception {
        assertEquals(200, code(upload(st, Batch38PhotoImagesTest.jpeg(400, 400))));
        String key = keyOf(st);
        jdbc.update("update semesters set is_archived = 1 where id = ?", sem.getId());

        assertEquals(409, code(upload(st, Batch38PhotoImagesTest.jpeg(400, 400))));
        assertEquals(409, code(send(delete(OWN), tok(st))));
        assertEquals(409, code(send(delete("/api/coordinator/student-management/" + st.getId() + "/photo"), tok(c))));
        assertEquals(key, keyOf(st), "unchanged");
        assertTrue(exists(key), "file kept");
        // Ang pagtingin ay puwede pa rin
        assertEquals(200, code(send(get(OWN), tok(st))));
        assertEquals(200, code(send(get("/api/coordinator/student-management/" + st.getId() + "/photo"), tok(c))));
    }

    @Test
    void aStudentWhoMustChangeTheirPasswordCantUploadYet() throws Exception {
        jdbc.update("update students set must_change_password = 1 where id = ?", st.getId());
        assertEquals(403, code(upload(st, Batch38PhotoImagesTest.jpeg(400, 400))));
        assertNull(keyOf(st));
    }

    @Test
    void tenChangesAnHourThenTooMany() throws Exception {
        byte[] photo = Batch38PhotoImagesTest.jpeg(200, 200);
        for (int i = 0; i < StudentPhotoService.PER_HOUR; i++) assertEquals(200, code(upload(st, photo)), "change " + (i + 1));
        MvcResult r = upload(st, photo);
        assertEquals(429, code(r));
        assertTrue(text(r).contains(StudentPhotoService.TOO_MANY), text(r));
        assertEquals(429, code(send(delete(OWN), tok(st))), "removing counts too");
        assertEquals(StudentPhotoService.PER_HOUR, events(st, StudentAccountEvent.PHOTO_SET));
    }

    @Test
    void anOldFileThatCantBeDeletedIsRetriedByTheHourlyJob() throws Exception {
        assertEquals(200, code(upload(st, Batch38PhotoImagesTest.jpeg(400, 400))));
        String old = keyOf(st);
        // Gawing hindi mabura ang lumang file: isang folder na may laman sa parehong path
        Path p = Path.of(System.getenv().getOrDefault("STORAGE_LOCAL_DIR", "uploads/requirements")).resolve(old);
        Files.delete(p);
        Files.createDirectories(p);
        Files.writeString(p.resolve("blocker.txt"), "x");

        assertEquals(200, code(upload(st, Batch38PhotoImagesTest.jpeg(400, 400))), "the new photo is still saved");
        assertNotEquals(old, keyOf(st));
        List<PendingFileDeletion> rows = pendingRepo.findAll().stream()
                .filter(x -> sem.getId().equals(x.getSemesterId())).toList();
        assertEquals(1, rows.size());
        assertEquals(old, rows.get(0).getStoredPath());
        assertEquals("student-photo", rows.get(0).getSource());

        // Hindi pa rin mabura: naiiwan, may attempt
        assertArrayEquals(new int[] {0, 1}, process(rows.get(0).getId()));
        // Naalis ang hadlang: nabura sa RequirementStorage (hindi sa uploads/ ng FileStorageService)
        Files.delete(p.resolve("blocker.txt"));
        assertArrayEquals(new int[] {1, 0}, process(rows.get(0).getId()));
        assertFalse(Files.exists(p));
        assertEquals(0, jdbc.queryForObject("select count(*) from pending_file_deletions where semester_id = ?", Long.class, sem.getId()));
    }

    // ---------------------------------------------------------------- helpers

    private int[] process(Long pendingId) {
        return tx.execute(s -> cleanup.process(List.of(pendingRepo.findById(pendingId).orElseThrow())));
    }

    private void assertNoPersonalData(CapturedOutput output) {
        String out = output.getOut();
        for (String line : out.split("\\R")) {
            if (!line.contains("Student photo")) continue;
            assertFalse(line.contains(st.getEmail()) || line.contains("Juan") || line.contains("Cruz")
                    || line.contains("student-photos/"), "ids only: " + line);
        }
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

    private String keyOf(Student s) {
        return jdbc.queryForObject("select photo_key from students where id = ?", String.class, s.getId());
    }

    private boolean exists(String key) {
        return Files.isRegularFile(Path.of(System.getenv().getOrDefault("STORAGE_LOCAL_DIR", "uploads/requirements")).resolve(key));
    }

    private long events(Student s, String type) {
        return jdbc.queryForObject("select count(*) from student_account_events where student_id = ? and type = ?",
                Long.class, s.getId(), type);
    }

    private MvcResult upload(Student s, byte[] bytes) throws Exception {
        return mvc.perform(multipart(OWN).file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", bytes))
                .header("Authorization", "Bearer " + tok(s))).andReturn();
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

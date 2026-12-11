package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.repository.PendingFileDeletionRepository;
import com.iodev.practicum.security.JwtUtil;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.AbortableInputStream;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 38: ang profile photo kapag S3 ang storage (gaya ng live). Ang RequirementStorage ay pansamantalang inililipat
 * sa S3 mode na may pekeng S3Client (walang network, walang AWS): itinatala ang bawat put, get at delete. Sinusuri
 * ang bagong routing: ang reset ng semester at ang oras-oras na PendingFileCleanup ay nagbubura ng student-photos/ sa
 * S3, hindi sa uploads/ ng FileStorageService. Ibinabalik ang tunay na setting pagkatapos ng bawat test.
 * GAWA-GAWANG datos lang (tag b38s-…); binubura ng TestPurge pagkatapos.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch38PhotoS3Test {

    static final String BUCKET = "b38-made-up-bucket";

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private RequirementStorage storage;
    @Autowired private PendingFileCleanup cleanup;
    @Autowired private PendingFileDeletionRepository pendingRepo;
    @Autowired private com.iodev.practicum.storage.FileStorageService fileStorage;

    /** Ang "bucket": key → laman; at ang mga tawag, sa ayos */
    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private final List<String> calls = Collections.synchronizedList(new ArrayList<>());
    private Object realBucket;
    private Object realLocalDir;
    private Object realClient;

    private TestData t;
    private Director director;
    private Coordinator c;
    private Semester sem;
    private Student st;

    @BeforeEach
    void setUp() {
        realBucket = ReflectionTestUtils.getField(storage, "bucket");
        realLocalDir = ReflectionTestUtils.getField(storage, "localDir");
        realClient = ReflectionTestUtils.getField(storage, "client");
        ReflectionTestUtils.setField(storage, "bucket", BUCKET);
        ReflectionTestUtils.setField(storage, "localDir", "");
        ReflectionTestUtils.setField(storage, "client", fakeS3());

        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            director = new Director();
            director.setFullname("Director " + t.tag);
            director.setEmail("b38s-dir-" + t.tag + "@test.local");
            director.setPassword("x");
            em.persist(director);
            c = t.coordinator("b38s");
            sem = t.semester("B38 S3 " + t.tag);
            st = t.student(c, sem, "2099-38S-1-" + t.tag, "Pending", null);
            st.setTemporaryPassword(null);
            st.setAccountState(Student.REGISTERED);
            st.setSetupCompletedAt(LocalDateTime.now().minusDays(2));
            st.setEmailVerifiedAt(LocalDateTime.now().minusDays(2));
            st.setMustChangePassword(false);
        });
    }

    @AfterEach
    void restore() {
        ReflectionTestUtils.setField(storage, "bucket", realBucket);
        ReflectionTestUtils.setField(storage, "localDir", realLocalDir);
        ReflectionTestUtils.setField(storage, "client", realClient);
        jdbc.update("delete from pending_file_deletions where semester_id = ?", sem.getId());
        TestPurge.purge(jdbc, List.of(sem.getId()), List.of(c.getId()), List.of(c.getUser().getId()),
                t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id in (?, ?)", director.getId(), t.program.getCollege().getDirector().getId());
    }

    @Test
    void uploadReplaceAndServeGoThroughS3() throws Exception {
        assertEquals(200, code(upload()));
        String first = keyOf();
        assertTrue(first.startsWith("student-photos/" + sem.getId() + "/" + st.getId() + "/"), first);
        assertTrue(calls.contains("put " + first + " image/jpeg"), calls.toString());

        MvcResult got = mvc.perform(get("/api/student/profile/photo").header("Authorization", "Bearer " + tok())).andReturn();
        assertEquals(200, got.getResponse().getStatus());
        assertArrayEquals(objects.get(first), got.getResponse().getContentAsByteArray(), "streamed by the app from S3");
        assertTrue(calls.contains("get " + first));

        assertEquals(200, code(upload()));
        String second = keyOf();
        assertTrue(calls.contains("delete " + first), "old photo deleted on S3: " + calls);
        assertFalse(objects.containsKey(first));
        assertTrue(objects.containsKey(second));

        assertEquals(200, mvc.perform(delete("/api/student/profile/photo").header("Authorization", "Bearer " + tok()))
                .andReturn().getResponse().getStatus());
        assertTrue(calls.contains("delete " + second));
        assertTrue(objects.isEmpty());
        assertTrue(calls.stream().noneMatch(x -> x.startsWith("presign")), "never a presigned link");
    }

    @Test
    void semesterResetDeletesThePhotoOnS3() throws Exception {
        assertEquals(200, code(upload()));
        String key = keyOf();
        assertTrue(objects.containsKey(key));

        MvcResult preview = mvc.perform(get("/api/director/semesters/" + sem.getId() + "/reset-preview")
                .header("Authorization", "Bearer " + dirTok())).andReturn();
        assertTrue(text(preview).contains("\"files\":1"), text(preview));

        MvcResult r = mvc.perform(post("/api/director/semesters/" + sem.getId() + "/reset")
                .header("Authorization", "Bearer " + dirTok()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"confirm\":\"RESET\"}")).andReturn();
        assertEquals(200, r.getResponse().getStatus(), text(r));
        assertTrue(text(r).contains("\"filesFailed\":0"), text(r));
        assertTrue(calls.contains("delete " + key), "deleted on S3, not in uploads/: " + calls);
        assertFalse(objects.containsKey(key));
        assertEquals(0, jdbc.queryForObject("select count(*) from students where semester_id = ?", Long.class, sem.getId()));
    }

    @Test
    void hourlyRetryDeletesPhotosOnS3AndOtherFilesLocally() throws Exception {
        String photo = "student-photos/" + sem.getId() + "/" + st.getId() + "/b38s-" + t.tag + ".jpg";
        objects.put(photo, new byte[] {1, 2, 3});
        String local = "b38s-" + t.tag + ".txt";
        Path localFile = fileStorage.resolve(local);
        Files.createDirectories(localFile.getParent());
        Files.writeString(localFile, "made-up");
        Long photoRow = pending(photo);
        Long localRow = pending(local);

        int[] r = tx.execute(s -> cleanup.process(List.of(pendingRepo.findById(photoRow).orElseThrow(),
                pendingRepo.findById(localRow).orElseThrow())));
        assertArrayEquals(new int[] {2, 0}, r);
        assertTrue(calls.contains("delete " + photo), "photo deleted on S3: " + calls);
        assertFalse(objects.containsKey(photo));
        assertFalse(calls.contains("delete " + local), "a local file never goes to S3");
        assertFalse(Files.exists(localFile), "local file deleted by FileStorageService");
        assertEquals(0, jdbc.queryForObject("select count(*) from pending_file_deletions where semester_id = ?", Long.class, sem.getId()));
    }

    @Test
    void anS3FailureIsKeptForTheNextHour() throws Exception {
        String photo = "student-photos/" + sem.getId() + "/" + st.getId() + "/fail-" + t.tag + ".jpg";
        objects.put(photo, new byte[] {1});
        Long row = pending(photo);
        failDeletes = true;
        int[] r = tx.execute(s -> cleanup.process(List.of(pendingRepo.findById(row).orElseThrow())));
        assertArrayEquals(new int[] {0, 1}, r);
        assertEquals(1, jdbc.queryForObject("select attempts from pending_file_deletions where id = ?", Integer.class, row));
        failDeletes = false;
        assertArrayEquals(new int[] {1, 0}, tx.execute(s -> cleanup.process(List.of(pendingRepo.findById(row).orElseThrow()))));
        assertFalse(objects.containsKey(photo));
    }

    // ---------------------------------------------------------------- helpers

    private volatile boolean failDeletes;

    /** Pekeng S3Client: interface proxy na itinatala ang put, get at delete (walang network) */
    private S3Client fakeS3() {
        return (S3Client) Proxy.newProxyInstance(S3Client.class.getClassLoader(), new Class<?>[] {S3Client.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if (name.equals("putObject") && args.length == 2 && args[0] instanceof PutObjectRequest req
                            && args[1] instanceof RequestBody body) {
                        byte[] bytes;
                        try (var in = body.contentStreamProvider().newStream()) { bytes = in.readAllBytes(); }
                        assertEquals(BUCKET, req.bucket());
                        objects.put(req.key(), bytes);
                        calls.add("put " + req.key() + " " + req.contentType());
                        return PutObjectResponse.builder().build();
                    }
                    if (name.equals("getObject") && args.length == 1 && args[0] instanceof GetObjectRequest req) {
                        byte[] bytes = objects.get(req.key());
                        calls.add("get " + req.key());
                        if (bytes == null) throw NoSuchKeyException.builder().message("made-up: no such key").build();
                        return new ResponseInputStream<>(GetObjectResponse.builder().contentLength((long) bytes.length).build(),
                                AbortableInputStream.create(new ByteArrayInputStream(bytes)));
                    }
                    if (name.equals("deleteObject") && args.length == 1 && args[0] instanceof DeleteObjectRequest req) {
                        if (failDeletes) throw S3Exception.builder().message("made-up S3 outage").statusCode(503).build();
                        assertEquals(BUCKET, req.bucket());
                        objects.remove(req.key());
                        calls.add("delete " + req.key());
                        return DeleteObjectResponse.builder().build();
                    }
                    if (name.equals("close")) return null;
                    if (name.equals("serviceName")) return "s3";
                    if (name.equals("toString")) return "FakeS3";
                    if (name.equals("hashCode")) return System.identityHashCode(proxy);
                    if (name.equals("equals")) return proxy == args[0];
                    calls.add("unexpected " + name);
                    throw new UnsupportedOperationException("FakeS3: " + name);
                });
    }

    private Long pending(String path) {
        PendingFileDeletion p = new PendingFileDeletion();
        p.setStoredPath(path);
        p.setSource("student-photo");
        p.setSemesterId(sem.getId());
        return pendingRepo.save(p).getId();
    }

    private MvcResult upload() throws Exception {
        return mvc.perform(multipart("/api/student/profile/photo").file(new MockMultipartFile("file", "photo.jpg", "image/jpeg",
                Batch38PhotoImagesTest.jpeg(400, 400))).header("Authorization", "Bearer " + tok())).andReturn();
    }

    private String keyOf() {
        return jdbc.queryForObject("select photo_key from students where id = ?", String.class, st.getId());
    }

    private String tok() { return jwt.generateToken(st.getEmail()); }
    private String dirTok() { return jwt.generateToken(director.getEmail()); }
    private static int code(MvcResult r) { return r.getResponse().getStatus(); }
    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(StandardCharsets.UTF_8); }
}

package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 23: ang Privacy contact na itinatakda ng director. Sa totoong HTTP (buong filter chain), totoong MySQL,
 * naka-rollback. Ang context ay may lumang PRIVACY_DPO_* (gaya ng lumang .env): dapat hindi pinapansin.
 */
@SpringBootTest(properties = {
        "PRIVACY_DPO_NAME=Old Env Name",
        "PRIVACY_DPO_EMAIL=old-env@test.local",
        "PRIVACY_RETENTION=old env retention"
})
@AutoConfigureMockMvc
@Transactional
class Batch23PrivacyContactTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private PrivacySettings settings;

    private final JsonMapper json = JsonMapper.builder().build();
    private static final String URL = "/api/director/settings/privacy";

    private TestData t;
    private Director director;

    @BeforeEach
    void setUp() {
        t = new TestData(em);
        director = new Director();
        director.setFullname("Director " + t.tag);
        director.setEmail("b23dir-" + t.tag + "@test.local");
        director.setPassword("x");
        em.persist(director);
        // Walang laman ang table sa loob ng test na ito (naka-rollback)
        em.createQuery("delete from PrivacyNoticeSetting").executeUpdate();
        em.flush();
    }

    // ------------------------------------------------------------------ who can do what

    @Test
    void onlyADirectorCanReadOrChangeIt() throws Exception {
        assertEquals(200, code(send(get(URL), dir(), null)));
        assertEquals(200, code(send(put(URL), dir(), Map.of("email", "privacy@test.local"))));
        assertEquals(200, code(send(post(URL + "/clear-contact"), dir(), null)));

        Coordinator staff = t.coordinator("b23staff");
        Coordinator admin = t.coordinator("b23admin");
        admin.setType(CoordinatorType.ADMIN);
        Semester sem = t.semester("B23 Sem");
        Student student = t.student(staff, sem, "2099-B23-01", "Pending", null);
        em.flush();

        Map<String, String> others = new LinkedHashMap<>();
        others.put("coordinator", jwt.generateToken(staff.getUser().getEmail()));
        others.put("coordinator of type Admin", jwt.generateToken(admin.getUser().getEmail()));
        others.put("student", jwt.generateToken(student.getEmail()));
        int rowsBefore = rows();
        for (var e : others.entrySet()) {
            assertEquals(403, code(send(get(URL), e.getValue(), null)), e.getKey() + " GET");
            assertEquals(403, code(send(put(URL), e.getValue(), Map.of("email", "x@test.local"))), e.getKey() + " PUT");
            assertEquals(403, code(send(post(URL + "/clear-contact"), e.getValue(), null)), e.getKey() + " clear");
        }
        for (int c : List.of(code(send(get(URL), null, null)), code(send(put(URL), null, Map.of("email", "x@test.local"))),
                code(send(post(URL + "/clear-contact"), null, null)))) {
            assertTrue(c == 401 || c == 403, "anonymous gets " + c);
        }
        assertEquals(rowsBefore, rows(), "nothing saved by anyone but the director");
    }

    // ------------------------------------------------------------------ public endpoint

    @Test
    void emptyTableMeansNoContactAndTheDefaultRetention() throws Exception {
        JsonNode p = publicInfo();
        assertTrue(p.get("contact").isNull());
        assertEquals(PrivacyNoticeService.DEFAULT_RETENTION, p.get("retention").asString());
        assertEquals("2026-12", p.get("version").asString());
        assertEquals(settings.getNoticeVersion(), p.get("version").asString());
        String raw = text(send(get("/api/public/privacy"), null, null));
        for (String bad : List.of("TO BE FILLED", "DPO", "Old Env", "old-env", "old env")) {
            assertFalse(raw.contains(bad), "public answer must not contain " + bad + ": " + raw);
        }
    }

    @Test
    void publicAnswerHasOnlyTheContactFields() throws Exception {
        send(put(URL), dir(), Map.of("name", "Ana Cruz", "position", "Records Office", "email", "privacy@test.local",
                "phone", "+63 917 000 0000"));
        JsonNode p = publicInfo();
        assertEquals(Set.of("contact", "retention", "version"), keys(p));
        assertEquals(Set.of("name", "position", "email", "phone"), keys(p.get("contact")));
        assertEquals("Ana Cruz", p.get("contact").get("name").asString());
        assertEquals("Records Office", p.get("contact").get("position").asString());
        assertEquals("privacy@test.local", p.get("contact").get("email").asString());
        assertEquals("+63 917 000 0000", p.get("contact").get("phone").asString());
        String raw = text(send(get("/api/public/privacy"), null, null));
        assertFalse(raw.contains(director.getEmail()), "no director account email");
        assertFalse(raw.contains(director.getFullname()), "no director name");
        assertFalse(raw.contains("changed"), "no change history");
    }

    // ------------------------------------------------------------------ validation

    @Test
    void validationRules() throws Exception {
        assertField(Map.of("phone", "0917 000 0000"), "email");
        assertField(Map.of("name", "Ana Cruz"), "email");
        assertField(Map.of("position", "Records Office"), "email");
        assertField(Map.of("email", "not-an-email"), "email");
        assertField(Map.of("email", "a@b"), "email");
        assertField(Map.of("email", "x".repeat(250) + "@t.lo"), "email");
        assertField(Map.of("email", "ok@test.local", "name", "n".repeat(121)), "name");
        assertField(Map.of("email", "ok@test.local", "position", "p".repeat(121)), "position");
        assertField(Map.of("email", "ok@test.local", "phone", "1".repeat(41)), "phone");
        assertField(Map.of("email", "ok@test.local", "phone", "call me"), "phone");
        assertField(Map.of("retention", "r".repeat(301)), "retention");
        assertField(Map.of("email", "ok@test.local", "name", "<b>Ana</b>"), "name");
        assertField(Map.of("retention", "five\nyears"), "retention");
        assertEquals(0, rows(), "nothing saved when invalid");

        // Puro espasyo = walang laman (walang contact, default na retention)
        assertEquals(200, code(send(put(URL), dir(), Map.of("name", "   ", "email", "  ", "phone", " ", "retention", "  "))));
        JsonNode p = publicInfo();
        assertTrue(p.get("contact").isNull());
        assertEquals(PrivacyNoticeService.DEFAULT_RETENTION, p.get("retention").asString());

        // Hanggang sa limit ay tinatanggap; tinatanggal ang espasyo sa gilid
        assertEquals(200, code(send(put(URL), dir(), Map.of("name", " " + "n".repeat(120) + " ", "email", " ok@test.local ",
                "retention", "r".repeat(300)))));
        assertEquals("ok@test.local", publicInfo().get("contact").get("email").asString());
    }

    // ------------------------------------------------------------------ saves, history, clear

    @Test
    void savesAreLoggedAndClearKeepsTheRetention() throws Exception {
        JsonNode saved = body(send(put(URL), dir(), Map.of("name", "Ana Cruz", "email", "privacy@test.local",
                "retention", "five (5) years after you graduate")));
        assertEquals("privacy@test.local", saved.get("contact").get("email").asString());
        assertEquals(director.getFullname(), saved.get("changedBy").asString());
        assertFalse(saved.get("retentionIsDefault").asBoolean());
        assertEquals(1, rows());
        PrivacyNoticeSetting r = em.createQuery("from PrivacyNoticeSetting order by id desc", PrivacyNoticeSetting.class)
                .setMaxResults(1).getSingleResult();
        assertEquals(PrivacyNoticeSetting.SAVED, r.getAction());
        assertEquals(director.getId(), r.getChangedByDirectorId());
        assertNotNull(r.getChangedAt());

        JsonNode p = publicInfo();
        assertEquals("Ana Cruz", p.get("contact").get("name").asString());
        assertTrue(p.get("contact").get("position").isNull());
        assertEquals("five (5) years after you graduate", p.get("retention").asString());

        JsonNode cleared = body(send(post(URL + "/clear-contact"), dir(), null));
        assertTrue(cleared.get("contact").isNull());
        assertEquals(2, rows());
        assertEquals(List.of("CONTACT_CLEARED", "SAVED"),
                java.util.stream.StreamSupport.stream(cleared.get("history").spliterator(), false).map(h -> h.get("action").asString()).toList());
        p = publicInfo();
        assertTrue(p.get("contact").isNull());
        assertEquals("five (5) years after you graduate", p.get("retention").asString(), "clear keeps the retention");

        // GET ng director: kasalukuyan + kasaysayan
        JsonNode view = body(send(get(URL), dir(), null));
        assertEquals(PrivacyNoticeService.DEFAULT_RETENTION, view.get("defaultRetention").asString());
        assertEquals(2, view.get("history").size());
        assertEquals(120, view.get("limits").get("name").asInt());
    }

    @Test
    void theNoticeVersionDoesNotChange() throws Exception {
        send(put(URL), dir(), Map.of("email", "privacy@test.local"));
        assertEquals("2026-12", publicInfo().get("version").asString());
        assertFalse(settings.needsAcknowledgement("2026-12"), "students who acknowledged 2026-12 are not asked again");
    }

    // ------------------------------------------------------------------ helpers

    private void assertField(Map<String, String> input, String field) throws Exception {
        MvcResult r = send(put(URL), dir(), input);
        assertEquals(400, code(r), input + " -> " + text(r));
        assertTrue(body(r).get("fieldErrors").has(field), input + " should flag " + field + ": " + text(r));
    }

    private String dir() {
        return jwt.generateToken(director.getEmail());
    }

    private JsonNode publicInfo() throws Exception {
        MvcResult r = send(get("/api/public/privacy"), null, null);
        assertEquals(200, code(r));
        return body(r);
    }

    private int rows() {
        em.flush();
        return ((Number) em.createQuery("select count(p) from PrivacyNoticeSetting p").getSingleResult()).intValue();
    }

    private static Set<String> keys(JsonNode n) {
        Set<String> out = new TreeSet<>();
        n.propertyNames().forEach(out::add);
        return out;
    }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req).andReturn();
    }

    private static int code(MvcResult r) { return r.getResponse().getStatus(); }

    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(); }

    private JsonNode body(MvcResult r) throws Exception { return json.readTree(text(r)); }
}

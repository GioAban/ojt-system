package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 21 (bug report): sa totoong HTTP (buong security filter chain, totoong JWT), ang Female-only na requirement
 * ay hindi dapat lumabas o tanggapin sa KAHIT ANONG student endpoint ng lalaking student, sa bawat anyo ng gender na
 * naka-save (Male/MALE/M/ male ). Ang coordinator ang gumagawa nito sa HTTP din (POST at PUT), gaya ng form.
 * Gawa-gawang datos lang; naka-rollback lahat.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Batch21StudentHttpTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;

    private final JsonMapper json = JsonMapper.builder().build();

    private static final List<String> MALE_VALUES = List.of("Male", "MALE", "male", "M", "m", " Male ");
    private static final List<String> FEMALE_VALUES = List.of("Female", "FEMALE", "female", "F", "f", " Female ");

    private record World(TestData t, Semester sem, Coordinator c, Map<String, Student> males,
                         Map<String, Student> females, Student noGender, Student otherGender) {}

    private World world() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B21H " + t.tag);
        Coordinator c = t.coordinator("b21h");
        Company co = t.company(c, sem, "B21H Company " + t.tag);
        Department d = t.department(co, "Ops");
        Map<String, Student> males = new LinkedHashMap<>();
        Map<String, Student> females = new LinkedHashMap<>();
        int i = 0;
        for (String g : MALE_VALUES) males.put(g, student(t, c, sem, d, "B21HM" + (i++), g));
        for (String g : FEMALE_VALUES) females.put(g, student(t, c, sem, d, "B21HF" + (i++), g));
        Student none = student(t, c, sem, d, "B21HN", "");
        Student other = student(t, c, sem, d, "B21HO", "Prefer not to say");
        em.flush();
        return new World(t, sem, c, males, females, none, other);
    }

    private static Student student(TestData t, Coordinator c, Semester sem, Department d, String n, String gender) {
        Student s = t.student(c, sem, n + "-" + t.tag, "Deployed", d);
        s.setGender(gender);
        return s;
    }

    private String bearer(String email) {
        return "Bearer " + jwt.generateToken(email);
    }

    private MvcResult call(AbstractMockHttpServletRequestBuilder<?> req, String email) throws Exception {
        return mvc.perform(req.header("Authorization", bearer(email))).andReturn();
    }

    /** Gumagawa ng requirement sa HTTP gaya ng form (POST /api/coordinator/requirements) */
    private long createViaHttp(World w, String title, String appliesTo) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("instructions", "Made-up instructions.");
        body.put("dueDate", null);
        if (appliesTo != null) body.put("appliesTo", appliesTo);
        body.put("semesterId", w.sem().getId());
        body.put("type", "initial");
        MvcResult r = call(post("/api/coordinator/requirements").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)), w.c().getUser().getEmail());
        assertEquals(200, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        JsonNode saved = json.readTree(r.getResponse().getContentAsString());
        // Ang sagot ay may appliesTo: ito ang tinitingnan ng form para makitang na-save talaga
        assertEquals(appliesTo == null ? "ALL" : appliesTo, saved.get("appliesTo").asString());
        em.flush();
        em.clear();
        return saved.get("id").asLong();
    }

    /**
     * Bawat student endpoint na may kinalaman sa requirement. Ibinabalik ang mga endpoint na NAGBALIK o TUMANGGAP
     * pa rin nito (dapat walang laman para sa student na hindi ito para sa kanya).
     */
    private List<String> leaks(Student s, long reqId, String title) throws Exception {
        return leaks(s, reqId, title, true);
    }

    private List<String> leaks(Student s, long reqId, String title, boolean withUpload) throws Exception {
        String email = s.getEmail();
        String base = "/api/student/work/requirement/" + reqId;
        List<String> leaks = new ArrayList<>();

        // Mga listahan at widget: walang id o pamagat
        for (String path : List.of("/api/student/requirements", "/api/student/notifications",
                "/api/student/progress/me", "/api/student/progress/class", "/api/student/profile", "/api/student/me")) {
            MvcResult r = call(get(path), email);
            assertEquals(200, r.getResponse().getStatus(), path + " " + r.getResponse().getContentAsString());
            String body = r.getResponse().getContentAsString();
            if (body.contains(title) || body.contains("/student/work/requirement/" + reqId)
                    || body.contains("\"id\":" + reqId + ",")) leaks.add("GET " + path);
        }

        // Progress: ang Initial ay walang requirement na bibilangin para sa kanya
        JsonNode me = json.readTree(call(get("/api/student/progress/me"), email).getResponse().getContentAsString());
        for (JsonNode cat : me.get("categories")) {
            if (cat.get("key").asString().toLowerCase().contains("initial") && cat.get("total").asInt() != 0) {
                leaks.add("GET /api/student/progress/me (Initial total " + cat.get("total").asInt() + ")");
            }
        }

        // Detalye, upload at iba pang aksyon: 404
        Map<String, AbstractMockHttpServletRequestBuilder<?>> actions = new LinkedHashMap<>();
        actions.put("GET " + base, get(base));
        if (withUpload) {
            actions.put("POST " + base + "/files", multipart(base + "/files")
                    .file(new MockMultipartFile("file", "made-up.txt", "text/plain", "made up".getBytes())));
        }
        actions.put("POST " + base + "/links", post(base + "/links").contentType(MediaType.APPLICATION_JSON)
                .content("{\"url\":\"https://example.test/made-up\"}"));
        actions.put("POST " + base + "/turn-in", post(base + "/turn-in"));
        actions.put("POST " + base + "/unsubmit", post(base + "/unsubmit"));
        actions.put("DELETE " + base + "/items/1", delete(base + "/items/1"));
        actions.put("GET " + base + "/template/file", get(base + "/template/file"));
        actions.put("GET " + base + "/materials/1/file", get(base + "/materials/1/file"));
        actions.put("GET " + base + "/comments", get(base + "/comments"));
        actions.put("POST " + base + "/comments", post(base + "/comments").contentType(MediaType.APPLICATION_JSON)
                .content("{\"body\":\"made-up comment\"}"));
        actions.put("GET /api/student/evaluations/" + reqId, get("/api/student/evaluations/" + reqId));
        for (Map.Entry<String, AbstractMockHttpServletRequestBuilder<?>> a : actions.entrySet()) {
            int status = call(a.getValue(), email).getResponse().getStatus();
            if (status != 404) leaks.add(a.getKey() + " -> " + status);
        }
        return leaks;
    }

    private boolean onHome(Student s, long reqId) throws Exception {
        JsonNode home = json.readTree(call(get("/api/student/requirements"), s.getEmail()).getResponse().getContentAsString());
        for (JsonNode card : home.get("items")) {
            if ("requirement".equals(card.get("scope").asString()) && card.get("id").asLong() == reqId) return true;
        }
        return false;
    }

    /** Kontrol: sa Everyone na requirement, nahuhuli ng leaks() ang bawat endpoint (kaya may saysay ang "walang laman") */
    @Test
    void detectorFindsAnEveryoneRequirementOnEveryEndpoint() throws Exception {
        World w = world();
        String title = "Made-up everyone check " + w.t().tag;
        long id = createViaHttp(w, title, null);
        List<String> found = leaks(w.males().get("Male"), id, title, false);
        for (String expected : List.of("GET /api/student/requirements", "GET /api/student/notifications",
                "GET /api/student/progress/me (Initial total 1)")) {
            assertTrue(found.contains(expected), expected + " not detected in " + found);
        }
        String base = "/api/student/work/requirement/" + id;
        // (walang /files dito: sa Everyone ay talagang magsusulat ito ng file sa disk)
        for (String action : List.of("GET " + base + " ", "POST " + base + "/links",
                "POST " + base + "/turn-in", "GET " + base + "/comments", "POST " + base + "/comments")) {
            assertTrue(found.stream().anyMatch(f -> f.startsWith(action.trim() + " ->")), action + " not detected in " + found);
        }
    }

    @Test
    void femaleOnlyCreatedOverHttpIsHiddenFromEveryMaleSpellingOnEveryStudentEndpoint() throws Exception {
        World w = world();
        String title = "Made-up female-only check " + w.t().tag;
        long id = createViaHttp(w, title, "FEMALE");

        for (Map.Entry<String, Student> m : w.males().entrySet()) {
            assertEquals(List.of(), leaks(m.getValue(), id, title), "male gender '" + m.getKey() + "'");
        }
        // Walang gender, o ibang halaga: Everyone lang
        assertEquals(List.of(), leaks(w.noGender(), id, title), "no gender");
        assertEquals(List.of(), leaks(w.otherGender(), id, title), "other gender");

        // Ang babae (bawat anyo) ay nakikita at nabubuksan ito, at may abiso
        for (Map.Entry<String, Student> f : w.females().entrySet()) {
            Student s = f.getValue();
            assertTrue(onHome(s, id), "female gender '" + f.getKey() + "' should see it");
            assertEquals(200, call(get("/api/student/work/requirement/" + id), s.getEmail()).getResponse().getStatus());
            assertTrue(call(get("/api/student/notifications"), s.getEmail()).getResponse().getContentAsString()
                    .contains(title), "female gender '" + f.getKey() + "' notification");
        }
    }

    @Test
    void maleOnlyIsHiddenFromEveryFemaleSpelling() throws Exception {
        World w = world();
        String title = "Made-up male-only check " + w.t().tag;
        long id = createViaHttp(w, title, "MALE");
        for (Map.Entry<String, Student> f : w.females().entrySet()) {
            assertEquals(List.of(), leaks(f.getValue(), id, title), "female gender '" + f.getKey() + "'");
        }
        for (Student m : w.males().values()) assertTrue(onHome(m, id));
    }

    @Test
    void changedToFemaleOnlyOverHttpIsHiddenFromMaleStudentsThatHadIt() throws Exception {
        World w = world();
        String title = "Made-up changed check " + w.t().tag;
        long id = createViaHttp(w, title, null);
        Student male = w.males().get("Male");
        assertTrue(onHome(male, id), "Everyone first");

        // PUT gaya ng Edit sa form
        MvcResult r = call(put("/api/coordinator/requirements/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"" + title + "\",\"instructions\":\"x\",\"dueDate\":null,\"appliesTo\":\"FEMALE\"}"),
                w.c().getUser().getEmail());
        assertEquals(200, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        assertEquals("FEMALE", json.readTree(r.getResponse().getContentAsString()).get("appliesTo").asString());
        em.flush();
        em.clear();

        assertEquals(List.of(), leaks(male, id, title));
        assertTrue(onHome(w.females().get("Female"), id));
    }
}

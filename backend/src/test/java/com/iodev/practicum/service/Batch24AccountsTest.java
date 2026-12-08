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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 24: iisang uri ng coordinator (ang lumang ADMIN = pahintulot sa shared skills list lang) at ang Dashboard
 * ng director. Totoong HTTP at MySQL, naka-rollback, gawa-gawang datos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Batch24AccountsTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private PasswordEncoder encoder;

    private final JsonMapper json = JsonMapper.builder().build();
    private TestData t;
    private Director director;

    @BeforeEach
    void setUp() {
        t = new TestData(em);
        director = new Director();
        director.setFullname("Director " + t.tag);
        director.setEmail("b24acc-" + t.tag + "@test.local");
        director.setPassword("x");
        em.persist(director);
        em.flush();
    }

    // ------------------------------------------------------------------ coordinator form

    @Test
    void theSkillsBoxIsStoredInTheExistingTypeColumn() throws Exception {
        JsonNode on = body(send(post("/api/coordinators"), dir(), form("b24on", true)));
        JsonNode off = body(send(post("/api/coordinators"), dir(), form("b24off", false)));
        JsonNode none = body(send(post("/api/coordinators"), dir(), form("b24none", null)));

        assertEquals(CoordinatorType.ADMIN, typeOf(on));
        assertEquals(CoordinatorType.STAFF, typeOf(off));
        assertEquals(CoordinatorType.STAFF, typeOf(none), "a new coordinator without the box is STAFF");
        assertTrue(on.get("canEditSkills").asBoolean());
        assertFalse(off.get("canEditSkills").asBoolean());
        assertNull(on.get("type"), "no Admin/Staff type in the answer");
    }

    @Test
    void editingWithoutTheBoxKeepsAnExistingAdminAndStaffAsTheyAre() throws Exception {
        Coordinator admin = t.coordinator("b24adm");
        admin.setType(CoordinatorType.ADMIN);
        Coordinator staff = t.coordinator("b24stf");
        em.flush();

        for (Coordinator c : new Coordinator[]{admin, staff}) {
            CoordinatorType before = c.getType();
            Map<String, Object> f = form("x", null);
            f.put("fullname", "Renamed " + t.tag);
            f.put("email", c.getUser().getEmail());
            f.put("employeeNumber", c.getEmployeeNumber());
            MvcResult r = send(put("/api/coordinators/" + c.getId()), dir(), f);
            assertEquals(200, code(r), text(r));
            em.flush();
            em.clear();
            assertEquals(before, em.find(Coordinator.class, c.getId()).getType());
        }
        // Lumang client na nagpapadala pa ng type: tinatanggap pa rin
        Map<String, Object> legacy = form("x", null);
        legacy.put("type", "ADMIN");
        legacy.put("email", staff.getUser().getEmail());
        legacy.put("employeeNumber", staff.getEmployeeNumber());
        assertEquals(200, code(send(put("/api/coordinators/" + staff.getId()), dir(), legacy)));
        em.flush();
        em.clear();
        assertEquals(CoordinatorType.ADMIN, em.find(Coordinator.class, staff.getId()).getType());
    }

    @Test
    void onlyCoordinatorsWithThePermissionCanChangeTheSharedSkillsList() throws Exception {
        Coordinator admin = t.coordinator("b24skA");
        admin.setType(CoordinatorType.ADMIN);
        Coordinator staff = t.coordinator("b24skS");
        em.flush();

        assertTrue(body(send(get("/api/coordinator/skills"), tok(admin), null)).get("canManage").asBoolean());
        assertFalse(body(send(get("/api/coordinator/skills"), tok(staff), null)).get("canManage").asBoolean());

        MvcResult refused = send(delete("/api/coordinator/skills/987654321"), tok(staff), null);
        assertEquals(403, code(refused));
        assertFalse(text(refused).toLowerCase().contains("admin"), "no Admin wording: " + text(refused));
        assertNotEquals(403, code(send(delete("/api/coordinator/skills/987654321"), tok(admin), null)));
    }

    @Test
    void theLoginAnswerHasNoCoordinatorType() throws Exception {
        Coordinator c = t.coordinator("b24login");
        c.setType(CoordinatorType.ADMIN);
        c.getUser().setPassword(encoder.encode("Login-pass-24"));
        em.flush();
        MvcResult r = send(post("/api/auth/login"), null,
                Map.of("email", c.getUser().getEmail(), "password", "Login-pass-24"));
        assertEquals(200, code(r), text(r));
        JsonNode b = body(r);
        assertTrue(b.get("coordinatorType") == null || b.get("coordinatorType").isNull());
        assertEquals("COORDINATOR", b.get("role").asString());
    }

    @Test
    void newCommentsAreNeverSentAsStaff() throws Exception {
        Path main = Path.of("src/main/java");
        try (Stream<Path> files = Files.walk(main)) {
            files.filter(p -> p.toString().endsWith("Controller.java")).forEach(p -> {
                try {
                    String s = Files.readString(p);
                    assertFalse(s.contains("MessageSenderType.COORDINATOR_STAFF"), p.toString());
                    // CoordinatorController lang ang nag-iimbak ng checkbox bilang ADMIN; walang ibang tumitingin
                    if (!p.endsWith("CoordinatorController.java")) {
                        assertFalse(s.contains("CoordinatorType.ADMIN"), "no Admin checks left in " + p);
                    }
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }
    }

    // ------------------------------------------------------------------ director Dashboard

    @Test
    void theSummaryCountsEverySemesterAndOnlyActiveCoordinators() throws Exception {
        JsonNode before = body(send(get("/api/director/summary"), dir(), null));

        Coordinator c = t.coordinator("b24sum");
        Coordinator gone = t.coordinator("b24gone");
        gone.getUser().setIsArchived(true);
        Semester active = t.semester("B24 Sum A " + t.tag);
        Semester archived = t.semester("B24 Sum B " + t.tag);
        archived.setIsArchived(true);
        Company co1 = t.company(c, active, "Co A");
        Company co2 = t.company(c, archived, "Co A");
        co2.setIsArchived(true);
        Department d1 = t.department(co1, "IT");
        t.department(co2, "IT");
        t.student(c, active, "2099-B24-S1", "Deployed", d1);
        Student old = t.student(c, archived, "2099-B24-S2", "Pending", null);
        old.setIsArchived(true);
        em.flush();

        JsonNode after = body(send(get("/api/director/summary"), dir(), null));
        assertEquals(1, after.get("coordinators").asLong() - before.get("coordinators").asLong());
        assertEquals(2, after.get("students").asLong() - before.get("students").asLong());
        assertEquals(2, after.get("companies").asLong() - before.get("companies").asLong());
        assertEquals(2, after.get("departments").asLong() - before.get("departments").asLong());
    }

    @Test
    void theSummaryIsForTheDirectorOnly() throws Exception {
        Coordinator c = t.coordinator("b24sumc");
        Semester s = t.semester("B24 Sum C " + t.tag);
        Student st = t.student(c, s, "2099-B24-S3", "Pending", null);
        em.flush();
        assertEquals(403, code(send(get("/api/director/summary"), tok(c), null)));
        assertEquals(403, code(send(get("/api/director/summary"), jwt.generateToken(st.getEmail()), null)));
        assertTrue(code(send(get("/api/director/summary"), null, null)) >= 401);
    }

    // ------------------------------------------------------------------ helpers

    private Map<String, Object> form(String name, Boolean canEditSkills) {
        Map<String, Object> f = new HashMap<>();
        f.put("fullname", "Coordinator " + name);
        f.put("email", name + "-" + t.tag + "@test.local");
        f.put("employeeNumber", "E24-" + name + "-" + t.tag);
        f.put("programId", t.program.getId());
        f.put("password", "Strong-pass-24");
        if (canEditSkills != null) f.put("canEditSkills", canEditSkills);
        return f;
    }

    private CoordinatorType typeOf(JsonNode created) {
        em.flush();
        em.clear();
        return em.find(Coordinator.class, created.get("id").asLong()).getType();
    }

    private String dir() { return jwt.generateToken(director.getEmail()); }
    private String tok(Coordinator c) { return jwt.generateToken(c.getUser().getEmail()); }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req).andReturn();
    }

    private JsonNode body(MvcResult r) throws Exception {
        assertEquals(200, code(r), text(r));
        return json.readTree(text(r));
    }

    private static int code(MvcResult r) { return r.getResponse().getStatus(); }
    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(); }
}

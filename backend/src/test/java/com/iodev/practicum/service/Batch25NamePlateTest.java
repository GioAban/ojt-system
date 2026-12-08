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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Batch 25: ang name plate sa Profile ng student. Ang program (buong pangalan) at college ay galing sa program
 * ng coordinator; read-only, walang bagong column. Totoong HTTP at MySQL, naka-rollback, gawa-gawang datos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Batch25NamePlateTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;

    private final JsonMapper json = JsonMapper.builder().build();
    private TestData t;
    private Semester sem;

    @BeforeEach
    void setUp() {
        t = new TestData(em);
        sem = t.semester("B25 Sem " + t.tag);
    }

    private JsonNode profile(Student s) throws Exception {
        MvcResult r = mvc.perform(get("/api/student/profile")
                .header("Authorization", "Bearer " + jwt.generateToken(s.getEmail()))).andReturn();
        assertEquals(200, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        return json.readTree(r.getResponse().getContentAsString());
    }

    @Test
    void theProfileCarriesTheCoordinatorsProgramAndCollege() throws Exception {
        t.program.setName("  Bachelor of Science in   Information Technology ");
        t.program.getCollege().setName("College of Information and Technology Education");
        Coordinator c = t.coordinator("b25c");
        Student s = t.student(c, sem, "2099-B25-01", "Pending", null);
        em.flush();

        JsonNode plate = profile(s).get("plate");
        assertEquals("Bachelor of Science in Information Technology", plate.get("programName").asString());
        assertEquals("College of Information and Technology Education", plate.get("collegeName").asString());
    }

    @Test
    void aMissingProgramOrCollegeNameIsNullNeverAnEmptyString() throws Exception {
        t.program.setName("   ");
        t.program.getCollege().setName("");
        Coordinator c = t.coordinator("b25e");
        Student s = t.student(c, sem, "2099-B25-02", "Pending", null);
        em.flush();

        JsonNode plate = profile(s).get("plate");
        assertTrue(plate.get("programName").isNull());
        assertTrue(plate.get("collegeName").isNull());
    }

    @Test
    void eachStudentGetsTheirOwnCoordinatorsProgram() throws Exception {
        Coordinator mine = t.coordinator("b25m");
        // Ibang coordinator sa ibang program at college
        TestData other = new TestData(em);
        other.program.setName("Bachelor of Science in Nursing");
        Coordinator theirs = other.coordinator("b25o");
        Student a = t.student(mine, sem, "2099-B25-03", "Pending", null);
        Student b = other.student(theirs, sem, "2099-B25-04", "Pending", null);
        em.flush();

        assertEquals(t.program.getName(), profile(a).get("plate").get("programName").asString());
        assertEquals("Bachelor of Science in Nursing", profile(b).get("plate").get("programName").asString());
        assertEquals(other.program.getCollege().getName(), profile(b).get("plate").get("collegeName").asString());
        // Walang bagong pinapalitan: ang plate ay hindi tinatanggap sa pag-edit
        assertEquals(a.getStudentNumber(), profile(a).get("studentNumber").asString());
    }

    @Test
    void anonymousAndCoordinatorsCannotReadAStudentProfile() throws Exception {
        Coordinator c = t.coordinator("b25x");
        em.flush();
        // Walang token: tinatanggihan (403 sa app na ito, gaya ng ibang /api/student/**)
        int anon = mvc.perform(get("/api/student/profile")).andReturn().getResponse().getStatus();
        assertTrue(anon == 401 || anon == 403, "anonymous got " + anon);
        assertEquals(403, mvc.perform(get("/api/student/profile")
                .header("Authorization", "Bearer " + jwt.generateToken(c.getUser().getEmail())))
                .andReturn().getResponse().getStatus());
    }
}

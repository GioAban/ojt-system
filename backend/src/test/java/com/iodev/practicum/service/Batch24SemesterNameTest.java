package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.util.SchoolYears;
import com.iodev.practicum.util.SemesterNames;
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
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/** Batch 24: ang "Other" na pangalan ng semester. Totoong HTTP at MySQL, naka-rollback, gawa-gawang datos. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Batch24SemesterNameTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private ReportSourceService reports;

    private final JsonMapper json = JsonMapper.builder().build();
    private TestData t;
    private Director director;
    // Malayong taon, para hindi tumama sa totoong semester sa lokal na database
    private static final int Y = 2091;

    @BeforeEach
    void setUp() {
        t = new TestData(em);
        director = new Director();
        director.setFullname("Director " + t.tag);
        director.setEmail("b24dir-" + t.tag + "@test.local");
        director.setPassword("x");
        em.persist(director);
        em.flush();
    }

    @Test
    void anOtherNameIsSavedTrimmedWithTheSchoolYear() throws Exception {
        MvcResult r = save(post("/api/semesters"), "  Summer   Intensive " + Y + "-" + (Y + 1) + " ");
        assertEquals(200, code(r), text(r));
        assertEquals("Summer Intensive " + Y + "-" + (Y + 1), json.readTree(text(r)).get("semester").asString());
    }

    @Test
    void badOtherNamesAreRefusedWithAMessage() throws Exception {
        String sy = " " + Y + "-" + (Y + 1);
        for (String bad : List.of("", "A", "x".repeat(41), "<b>Bold</b>", "Summer 2024-2025", "Other", "OTHER",
                "Term;drop", "Summer" + " " + Y + "-" + (Y + 2))) {
            String name = bad.equals("Summer" + " " + Y + "-" + (Y + 2)) ? bad : bad + sy;
            MvcResult r = save(post("/api/semesters"), name);
            assertEquals(400, code(r), name + " -> " + text(r));
            assertFalse(text(r).isBlank());
        }
        // Isang standard term na isinulat bilang Other: ginagawang standard, hindi tinatanggihan
        MvcResult std = save(post("/api/semesters"), "1st semester" + sy);
        assertEquals(200, code(std), text(std));
        assertEquals("1st Semester" + sy, json.readTree(text(std)).get("semester").asString());
    }

    @Test
    void theSameNameInTheSameYearIsADuplicateInAnyCase() throws Exception {
        assertEquals(200, code(save(post("/api/semesters"), "Summer Intensive " + Y + "-" + (Y + 1))));
        assertEquals(409, code(save(post("/api/semesters"), "summer INTENSIVE " + Y + "-" + (Y + 1))));
        assertEquals(200, code(save(post("/api/semesters"), "Summer Intensive " + (Y + 1) + "-" + (Y + 2))),
                "the same text in another year is allowed");
    }

    @Test
    void editingKeepsTheRules() throws Exception {
        long id = json.readTree(text(save(post("/api/semesters"), "Bridging Term " + Y + "-" + (Y + 1))))
                .get("id").asLong();
        assertEquals(400, code(save(put("/api/semesters/" + id), "<x> " + Y + "-" + (Y + 1))));
        MvcResult ok = save(put("/api/semesters/" + id), "Bridging Term II " + Y + "-" + (Y + 1));
        assertEquals(200, code(ok), text(ok));
        assertEquals("Bridging Term II " + Y + "-" + (Y + 1), em.find(Semester.class, id).getSemester());
    }

    @Test
    void onlyADirectorCanAddASemester() throws Exception {
        Coordinator c = t.coordinator("b24name");
        em.flush();
        MvcResult r = send(post("/api/semesters"), jwt.generateToken(c.getUser().getEmail()),
                Map.of("semester", "Summer Intensive " + Y + "-" + (Y + 1)));
        assertEquals(403, code(r));
    }

    @Test
    void analyticsAndTheAnnexFormsReadAnOtherName() {
        String name = "Summer Intensive " + Y + "-" + (Y + 1);
        assertEquals(Y + "-" + (Y + 1), SchoolYears.of(name));
        assertEquals("SY " + Y + "–" + (Y + 1), SchoolYears.label(SchoolYears.key(name)));

        Coordinator c = t.coordinator("b24annex");
        Semester s = t.semester(name);
        em.flush();
        com.iodev.practicum.dto.ReportDtos.Context ctx = reports.context(c, s);
        assertEquals("Summer Intensive", ctx.term());
        assertEquals(Y + "-" + (Y + 1), ctx.schoolYear());
        assertEquals(name, ctx.semesterName());
    }

    @Test
    void theRulesMatchTheForm() {
        assertNull(SemesterNames.otherError("Summer Intensive"));
        assertNull(SemesterNames.otherError("Term (A) & B / C - D's."));
        assertNull(SemesterNames.otherError("Ñ".repeat(2)));
        assertNotNull(SemesterNames.otherError("x".repeat(41)));
        assertNotNull(SemesterNames.otherError("midyear"));
        assertTrue(SemesterNames.check("Midyear " + Y + "-" + (Y + 1)).ok());
    }

    private MvcResult save(AbstractMockHttpServletRequestBuilder<?> req, String name) throws Exception {
        return send(req, jwt.generateToken(director.getEmail()), Map.of("semester", name));
    }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req).andReturn();
    }

    private static int code(MvcResult r) { return r.getResponse().getStatus(); }
    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(); }
}

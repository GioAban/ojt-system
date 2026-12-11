package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Batch 35: pag-save ng company import. Sinusuri ulit ng server ang bawat row (hindi pinagkakatiwalaan ang browser).
 * Totoong HTTP at totoong commit; gawa-gawang datos lang, binubura ng TestPurge.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch35CompanyImportCommitTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;

    private final JsonMapper json = JsonMapper.builder().build();
    private TestData t;
    private Coordinator c, other;
    private Semester sem;
    private Long archivedNatureId;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            c = t.coordinator("b35c");
            other = t.coordinator("b35c-other");
            sem = t.semester("B35C " + t.tag);
        });
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("update semesters set is_archived = 0 where id = ?", sem.getId());
        TestPurge.purge(jdbc, List.of(sem.getId()), List.of(c.getId(), other.getId()),
                List.of(c.getUser().getId(), other.getUser().getId()),
                t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id = ?", t.program.getCollege().getDirector().getId());
        if (archivedNatureId != null) jdbc.update("delete from company_natures where id = ?", archivedNatureId);
    }

    @Test
    void aRowBecomesACompanyOnlyCompanyWithATypedAddress() throws Exception {
        JsonNode r = commit("imp-1", row(2, "SAN ISIDRO AGRI-FEEDS TRADING"));
        assertEquals(1, r.get("created").intValue());
        JsonNode item = r.get("results").get(0);
        assertEquals("CREATED", item.get("result").stringValue());
        Map<String, Object> co = company("SAN ISIDRO AGRI-FEEDS TRADING");
        assertEquals(c.getId(), ((Number) co.get("coordinator_id")).longValue());
        assertEquals(sem.getId(), ((Number) co.get("semester_id")).longValue());
        assertEquals("Poblacion, San Isidro", co.get("address"));
        assertNull(co.get("addr_city_code"), "typed address: no parts");
        assertNull(co.get("location"));
        assertNull(co.get("nature_id"));
        assertEquals("Pedro Penduko", co.get("imsup_fullname"));
        assertEquals("Manager", co.get("imsup_position"));
        assertEquals("imp-1", co.get("import_id"));
        assertEquals(Boolean.FALSE, co.get("is_archived"));
        assertNull(co.get("request_status"));
        // Batch 37: laging may N/A na department (approved, 0 slots), para mababago agad ang MOA, files at slots
        assertEquals(1, departments(co));
        Map<String, Object> na = jdbc.queryForMap("select * from departments where company_id = ?", co.get("id"));
        assertEquals("N/A", na.get("name"));
        assertEquals(0, ((Number) na.get("slots")).intValue());
        assertEquals("approved", na.get("status"));
        assertEquals(Boolean.FALSE, na.get("is_archived"));

        // Sa listahan: "No slots yet" at "Update address" (walang addressParts)
        JsonNode list = ok(mvc.perform(get("/api/coordinator/companies?semesterId=" + sem.getId()).header("Authorization", bearer())).andReturn());
        JsonNode mine = list.get("companies").get(0);
        assertEquals(0, mine.get("slots").intValue());
        assertTrue(mine.get("addressParts") == null || mine.get("addressParts").isNull());
    }

    @Test
    void slotsCreateTheNADepartmentLikeAddCompanyNo() throws Exception {
        Map<String, Object> x = row(2, "Malaya Bakeshop");
        x.put("slots", "4");
        commit("imp-2", x);
        Map<String, Object> d = jdbc.queryForMap("select d.name, d.slots, d.status, d.is_archived from departments d "
                + "join companies co on co.id = d.company_id where co.semester_id = ? and co.name = ?", sem.getId(), "Malaya Bakeshop");
        assertEquals("N/A", d.get("name"));
        assertEquals(4, ((Number) d.get("slots")).intValue());
        assertEquals("approved", d.get("status"));
    }

    @Test
    void theNatureAndOptionalContactsAreSaved() throws Exception {
        long business = jdbc.queryForObject("select min(id) from company_natures where lower(name) <> 'other' and is_archived = 0", Long.class);
        long otherNature = jdbc.queryForObject("select min(id) from company_natures where lower(name) = 'other'", Long.class);
        Map<String, Object> a = row(2, "Liwayway Store");
        a.put("natureId", business);
        a.put("contactNumber", "(075) 000 0000");
        a.put("supervisorContact", "0917 000 0000");
        a.put("supervisorEmail", "Ana@Example.TEST");
        Map<String, Object> b = row(3, "Hiraya Inn");
        b.put("natureId", otherNature);
        b.put("natureOther", " Hospitality ");
        JsonNode r = commit("imp-3", a, b);
        assertEquals(2, r.get("created").intValue(), r.toString());
        Map<String, Object> la = company("Liwayway Store");
        assertEquals(business, ((Number) la.get("nature_id")).longValue());
        assertEquals("(075) 000 0000", la.get("contact_number"));
        assertEquals("0917 000 0000", la.get("imsup_contact_number"));
        assertEquals("ana@example.test", la.get("imsup_email"));
        assertEquals("Hospitality", company("Hiraya Inn").get("nature_other"));
    }

    @Test
    void theServerChecksEveryRowAgainAndDoesNotTrustTheBrowser() throws Exception {
        Map<String, Object> noSup = row(2, "Tala Trading");
        noSup.put("supervisorName", "N/A");
        Map<String, Object> office = row(3, "Dalisay Eatery");
        office.put("supervisorName", "HR Department");
        Map<String, Object> two = row(4, "Bayani Builders / Lakan Steel");
        Map<String, Object> slots = row(5, "Kalinaw Cafe");
        slots.put("slots", "600");
        JsonNode r = commit("imp-4", noSup, office, two, slots);
        assertEquals(0, r.get("created").intValue());
        assertEquals(4, r.get("failed").intValue());
        assertEquals("Enter the immediate supervisor's name.", r.get("results").get(0).get("reason").stringValue());
        assertTrue(r.get("results").get(1).get("reason").stringValue().contains("office"));
        assertTrue(r.get("results").get(2).get("reason").stringValue().contains("Two companies"));
        assertEquals(0, count());

        office.put("keepSupervisor", true);
        two.put("keepName", true);
        assertEquals(2, commit("imp-4b", office, two).get("created").intValue());
    }

    @Test
    void anExistingNameFailsAndASimilarOneNeedsAllowSimilar() throws Exception {
        tx.executeWithoutResult(s -> t.company(em.find(Coordinator.class, c.getId()), em.find(Semester.class, sem.getId()), "Bituin Motors"));
        JsonNode r = commit("imp-5", row(2, "BITUIN MOTORS"), row(3, "Bituin Motors Inc"));
        assertEquals("FAILED", r.get("results").get(0).get("result").stringValue());
        assertEquals("Already in your list: Bituin Motors.", r.get("results").get(0).get("reason").stringValue());
        assertEquals("FAILED", r.get("results").get(1).get("result").stringValue(), "similar: skipped unless allowed");

        Map<String, Object> similar = row(3, "Bituin Motors Inc");
        similar.put("allowSimilar", true);
        Map<String, Object> exact = row(2, "BITUIN MOTORS");
        exact.put("allowSimilar", true);
        r = commit("imp-5b", exact, similar);
        assertEquals("FAILED", r.get("results").get(0).get("result").stringValue(), "the exact name never");
        assertEquals("CREATED", r.get("results").get(1).get("result").stringValue());
        assertEquals(2, count());
    }

    @Test
    void sameKeyTwiceInOneRequestCreatesOnlyTheFirst() throws Exception {
        JsonNode r = commit("imp-6", row(2, "Sta. Niña Hall"), row(3, "STA NINA HALL"));
        assertEquals(1, r.get("created").intValue());
        assertEquals("FAILED", r.get("results").get(1).get("result").stringValue());
        assertEquals(1, count());
    }

    @Test
    void aRetriedChunkIsSkippedAsAlreadyImported() throws Exception {
        commit("imp-7", row(2, "Tala Trading"), row(3, "Malaya Bakeshop"));
        JsonNode again = commit("imp-7", row(2, "Tala Trading"), row(3, "Malaya Bakeshop"));
        assertEquals(0, again.get("created").intValue());
        assertEquals(2, again.get("skipped").intValue());
        assertEquals("Already imported.", again.get("results").get(0).get("reason").stringValue());
        assertEquals(2, count());
    }

    @Test
    void onlyFiftyRowsArePerRequest() throws Exception {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < 51; i++) rows.add(row(i + 2, "Tala Branch " + (i + 1) + " Trading"));
        JsonNode r = commit("imp-8", rows.toArray(Map[]::new));
        assertEquals(50, r.get("created").intValue());
        assertEquals(1, r.get("failed").intValue());
        assertEquals("Not processed (max 50 per request).", r.get("results").get(50).get("reason").stringValue());
    }

    @Test
    void anArchivedNatureIsRefused() throws Exception {
        archivedNatureId = tx.execute(s -> {
            CompanyNature n = new CompanyNature();
            n.setName("B35C Archived " + t.tag);
            n.setIsArchived(true);
            em.persist(n);
            return n.getId();
        });
        Map<String, Object> x = row(2, "Tala Trading");
        x.put("natureId", archivedNatureId);
        JsonNode r = commit("imp-9", x);
        assertEquals("FAILED", r.get("results").get(0).get("result").stringValue());
        assertEquals(0, count());
    }

    @Test
    void anArchivedSemesterIsRefusedWith409() throws Exception {
        jdbc.update("update semesters set is_archived = 1 where id = ?", sem.getId());
        MvcResult r = send("imp-10", List.of(row(2, "Tala Trading")));
        assertEquals(409, r.getResponse().getStatus(), r.getResponse().getContentAsString());
        assertEquals(0, count());
    }

    @Test
    void anotherCoordinatorsCompaniesAreNotDuplicatesAndStayTheirs() throws Exception {
        tx.executeWithoutResult(s -> t.company(em.find(Coordinator.class, other.getId()), em.find(Semester.class, sem.getId()), "Tala Trading"));
        JsonNode r = commit("imp-11", row(2, "Tala Trading"));
        assertEquals(1, r.get("created").intValue());
        assertEquals(1, jdbc.queryForObject("select count(*) from companies where semester_id = ? and coordinator_id = ?",
                Integer.class, sem.getId(), other.getId()));
    }

    @Test
    void onlyACoordinatorCanImport() throws Exception {
        MvcResult anonymous = mvc.perform(post("/api/coordinator/companies/import/commit")
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andReturn();
        assertTrue(anonymous.getResponse().getStatus() == 401 || anonymous.getResponse().getStatus() == 403);
        MvcResult noSemester = mvc.perform(post("/api/coordinator/companies/import/commit").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).content("{\"rows\":[]}")).andReturn();
        assertEquals(400, noSemester.getResponse().getStatus());
    }

    // ---------------------------------------------------------------- helpers

    private Map<String, Object> row(int line, String name) {
        Map<String, Object> r = new HashMap<>();
        r.put("line", line);
        r.put("name", name);
        r.put("address", "Poblacion, San Isidro");
        r.put("supervisorName", "Pedro Penduko");
        r.put("supervisorPosition", "Manager");
        return r;
    }

    @SafeVarargs
    private JsonNode commit(String importId, Map<String, Object>... rows) throws Exception {
        return ok(send(importId, Arrays.asList(rows)));
    }

    private MvcResult send(String importId, List<Map<String, Object>> rows) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("semesterId", sem.getId());
        body.put("importId", importId);
        body.put("rows", rows);
        return mvc.perform(post("/api/coordinator/companies/import/commit").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andReturn();
    }

    private JsonNode ok(MvcResult r) throws Exception {
        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertEquals(200, r.getResponse().getStatus(), body);
        return json.readTree(body);
    }

    private Map<String, Object> company(String name) {
        return jdbc.queryForMap("select * from companies where semester_id = ? and coordinator_id = ? and name = ?",
                sem.getId(), c.getId(), name);
    }

    private int departments(Map<String, Object> company) {
        return jdbc.queryForObject("select count(*) from departments where company_id = ?", Integer.class, company.get("id"));
    }

    private int count() {
        return jdbc.queryForObject("select count(*) from companies where semester_id = ? and coordinator_id = ?",
                Integer.class, sem.getId(), c.getId());
    }

    private String bearer() {
        return "Bearer " + jwt.generateToken(c.getUser().getEmail());
    }
}

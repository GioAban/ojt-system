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
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 28: opsyonal ang contact number ng company at ang posisyon, contact number at email ng immediate supervisor.
 * Totoong HTTP at totoong commit. Gawa-gawang datos lang (tag b28-…), binubura ng TestPurge pagkatapos ng bawat test.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch28OptionalContactsTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private CompanyOptionalContacts migration;

    private final JsonMapper json = JsonMapper.builder().build();
    private static final AtomicInteger IP = new AtomicInteger(1);
    private static final List<String> OPTIONAL = List.of("companyContactNumber", "contactPosition", "contactNumber", "contactEmail");

    private TestData t;
    private Coordinator c;
    private Semester sem;
    private CompanyRequestLink link;
    private long natureId;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            c = t.coordinator("b28");
            sem = t.semester("B28 " + t.tag);
            link = new CompanyRequestLink();
            link.setCoordinator(c);
            link.setSemester(sem);
            link.setToken("b28-" + t.tag);
            em.persist(link);
        });
        natureId = jdbc.queryForObject("select min(id) from company_natures where lower(name) <> 'other'", Long.class);
    }

    @AfterEach
    void cleanUp() {
        TestPurge.purge(jdbc, List.of(sem.getId()), List.of(c.getId()), List.of(c.getUser().getId()),
                t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id = ?", t.program.getCollege().getDirector().getId());
    }

    // ================================================================== the columns (start-up step)

    @Test
    void theStartUpStepMadeTheTwoColumnsNullableAndRecordedIt() {
        for (String col : CompanyOptionalContacts.COLUMNS) {
            assertEquals("YES", jdbc.queryForObject("select is_nullable from information_schema.columns where "
                    + "table_schema = database() and table_name = 'companies' and column_name = ?", String.class, col), col);
        }
        assertEquals(1, jdbc.queryForObject("select count(*) from app_migrations where name = ?", Integer.class,
                CompanyOptionalContacts.MIGRATION));
        assertNull(migration.runOnce(), "a second run does nothing");
    }

    @Test
    void relaxKeepsTheTypeCharsetAndCollationAndIsSafeToRepeat() {
        String table = "b28_scratch_" + t.tag.replaceAll("[^a-z0-9]", "");
        jdbc.execute("create table " + table + " (id int primary key, a varchar(40) character set utf8mb4 "
                + "collate utf8mb4_bin not null, b varchar(20) null)");
        try {
            jdbc.update("insert into " + table + " values (1, 'kept', null)");
            assertEquals("NOT NULL -> NULL", migration.relax(table, "a"));
            Map<String, Object> col = jdbc.queryForMap("select is_nullable, column_type, character_set_name, collation_name "
                    + "from information_schema.columns where table_schema = database() and table_name = ? and column_name = 'a'", table);
            assertEquals("YES", col.get("IS_NULLABLE"));
            assertEquals("varchar(40)", String.valueOf(col.get("COLUMN_TYPE")).toLowerCase());
            assertEquals("utf8mb4", col.get("CHARACTER_SET_NAME"));
            assertEquals("utf8mb4_bin", col.get("COLLATION_NAME"));
            assertEquals("kept", jdbc.queryForObject("select a from " + table + " where id = 1", String.class));
            assertEquals("already NULL", migration.relax(table, "a"));
            assertEquals("already NULL", migration.relax(table, "b"));
            assertEquals("missing", migration.relax(table, "nope"));
            assertThrows(IllegalArgumentException.class, () -> migration.relax(table, "a; drop table x"));
        } finally {
            jdbc.execute("drop table if exists " + table);
        }
    }

    // ================================================================== public link form

    @Test
    void thePublicFormAcceptsEachOptionalFieldLeftOutAndAllOfThem() throws Exception {
        for (String left : OPTIONAL) {
            Map<String, Object> b = publicForm("B28 Without " + left);
            b.put(left, "   ");
            ok(send(post("/api/public/company-requests/submit"), null, b));
        }
        Map<String, Object> none = publicForm("B28 Without all");
        OPTIONAL.forEach(none::remove);
        ok(send(post("/api/public/company-requests/submit"), null, none));

        for (String left : OPTIONAL) {
            Map<String, Object> row = companyRow("B28 Without " + left);
            String column = switch (left) {
                case "companyContactNumber" -> "contact_number";
                case "contactPosition" -> "imsup_position";
                case "contactNumber" -> "imsup_contact_number";
                default -> "imsup_email";
            };
            assertNull(row.get(column), left + " is stored as NULL, not \"\"");
        }
        Map<String, Object> all = companyRow("B28 Without all");
        for (String col : List.of("contact_number", "imsup_position", "imsup_contact_number", "imsup_email")) {
            assertNull(all.get(col), col);
        }
        assertEquals("Ana Cruz", all.get("imsup_fullname"));
    }

    @Test
    void givenValuesAreStillCheckedAndTheNameIsStillRequired() throws Exception {
        Map<String, String> bad = new LinkedHashMap<>();
        bad.put("contactEmail", "not-an-email");
        bad.put("contactPosition", "Head <b>");
        bad.put("contactNumber", "0917 > 1");
        bad.put("companyContactNumber", "x".repeat(256));
        bad.put("contactFullname", "  ");
        for (Map.Entry<String, String> e : bad.entrySet()) {
            Map<String, Object> b = publicForm("B28 Bad " + e.getKey());
            b.put(e.getKey(), e.getValue());
            MvcResult r = send(post("/api/public/company-requests/submit"), null, b);
            assertEquals(400, code(r), e.getKey() + " -> " + text(r));
            // ang mga key ng error ng supervisor ay contactName / contactPosition / contactContactNumber / contactEmail
            String key = switch (e.getKey()) {
                case "contactNumber" -> "contactContactNumber";
                case "contactFullname" -> "contactName";
                default -> e.getKey();
            };
            assertTrue(body(r).get("fieldErrors").has(key), text(r));
        }
        Map<String, Object> longPosition = publicForm("B28 Long position");
        longPosition.put("contactPosition", "p".repeat(256));
        assertEquals(400, code(send(post("/api/public/company-requests/submit"), null, longPosition)));
        assertEquals(0, jdbc.queryForObject("select count(*) from companies where semester_id = ?", Integer.class, sem.getId()));
    }

    @Test
    void approvalWorksWithoutThemAndTheNotificationHasNoNull() throws Exception {
        Map<String, Object> b = publicForm("B28 Approve me");
        OPTIONAL.forEach(b::remove);
        ok(send(post("/api/public/company-requests/submit"), null, b));
        String message = jdbc.queryForObject("select message from coordinator_notifications where coordinator_id = ? "
                + "order by id desc limit 1", String.class, c.getId());
        assertEquals("B28 Approve me. Immediate supervisor: Ana Cruz", message);

        long id = ((Number) companyRow("B28 Approve me").get("id")).longValue();
        ok(send(post("/api/coordinator/company-requests/link-requests/" + id + "/approve"), coord(), null));
        Map<String, Object> row = companyRow("B28 Approve me");
        assertEquals("approved", row.get("request_status"));
        assertNull(row.get("contact_number"));
        assertNull(row.get("imsup_email"));
    }

    // ================================================================== coordinator Add / Edit company

    @Test
    void theCoordinatorCanAddAndEditACompanyWithoutThem() throws Exception {
        Map<String, Object> add = coordinatorForm("B28 Coordinator company");
        add.put("contactNumber", " ");
        add.put("supervisorPosition", "");
        ok(send(post("/api/coordinator/companies"), coord(), add));
        Map<String, Object> row = companyRow("B28 Coordinator company");
        for (String col : List.of("contact_number", "imsup_position", "imsup_contact_number", "imsup_email")) {
            assertNull(row.get(col), col);
        }
        long id = ((Number) row.get("id")).longValue();

        Map<String, Object> edit = coordinatorForm("B28 Coordinator company");
        edit.put("supervisorEmail", "Sup@Example.TEST");
        edit.put("contactNumber", "(075) 123 4567");
        ok(send(put("/api/coordinator/companies/" + id), coord(), edit));
        row = companyRow("B28 Coordinator company");
        assertEquals("sup@example.test", row.get("imsup_email"));
        assertEquals("(075) 123 4567", row.get("contact_number"));

        edit.put("supervisorEmail", "nope");
        MvcResult r = send(put("/api/coordinator/companies/" + id), coord(), edit);
        assertEquals(400, code(r), text(r));
        assertTrue(body(r).get("fieldErrors").has("supervisorEmail"), text(r));
        edit.put("supervisorEmail", "");
        edit.put("supervisorName", "");
        r = send(put("/api/coordinator/companies/" + id), coord(), edit);
        assertEquals(400, code(r), text(r));
        assertTrue(body(r).get("fieldErrors").has("supervisorName"), text(r));
    }

    // ================================================================== inline edits

    @Test
    void theInlineEditsCanClearTheValuesButStillCheckThem() throws Exception {
        ok(send(post("/api/coordinator/companies"), coord(), coordinatorFormFull("B28 Inline")));
        long id = ((Number) companyRow("B28 Inline").get("id")).longValue();
        String info = "/api/coordinator/tracking/company-info/company/" + id;

        ok(send(patch(info), coord(), Map.of("field", "contactNumber", "value", "  ")));
        ok(send(patch(info + "/supervisor"), coord(), Map.of("field", "supervisorPosition", "value", "")));
        ok(send(patch("/api/coordinator/companies/listing/cell"), coord(),
                Map.of("target", "companySupervisor", "id", id, "field", "supervisorContactNumber", "value", "")));
        ok(send(patch("/api/coordinator/companies/listing/cell"), coord(),
                Map.of("target", "companySupervisor", "id", id, "field", "supervisorEmail", "value", "   ")));
        Map<String, Object> row = companyRow("B28 Inline");
        for (String col : List.of("contact_number", "imsup_position", "imsup_contact_number", "imsup_email")) {
            assertNull(row.get(col), col);
        }

        assertEquals(400, code(send(patch("/api/coordinator/companies/listing/cell"), coord(),
                Map.of("target", "companySupervisor", "id", id, "field", "supervisorEmail", "value", "bad@"))));
        assertEquals(400, code(send(patch(info), coord(), Map.of("field", "contactNumber", "value", "<0917>"))));
        assertEquals(400, code(send(patch(info + "/supervisor"), coord(), Map.of("field", "supervisorPosition", "value", "a>b"))));
        assertEquals(400, code(send(patch(info + "/supervisor"), coord(), Map.of("field", "supervisorName", "value", ""))));
        assertNull(companyRow("B28 Inline").get("imsup_email"));
    }

    // ================================================================== exports

    @Test
    void exportsShowABlankCellNotNull() throws Exception {
        Map<String, Object> b = publicForm("B28 Export");
        OPTIONAL.forEach(b::remove);
        ok(send(post("/api/public/company-requests/submit"), null, b));
        long id = ((Number) companyRow("B28 Export").get("id")).longValue();
        ok(send(post("/api/coordinator/company-requests/link-requests/" + id + "/approve"), coord(), null));

        MvcResult list = send(get("/api/coordinator/companies/listing/export.csv?semesterId=" + sem.getId()
                + "&columns=company,contact,supervisor,position,supervisorContact,supervisorEmail"), coord(), null);
        assertEquals(200, code(list), text(list));
        String csv = text(list);
        String line = csv.lines().filter(l -> l.contains("B28 Export")).findFirst().orElseThrow(() -> new AssertionError(csv));
        assertFalse(line.toLowerCase().contains("null"), line);
        assertTrue(line.contains("Ana Cruz"), line);

        MvcResult infoCsv = send(get("/api/coordinator/tracking/company-info/export.csv?semesterId=" + sem.getId()), coord(), null);
        assertEquals(200, code(infoCsv), text(infoCsv));
        assertFalse(text(infoCsv).toLowerCase().contains("null"), text(infoCsv));
    }

    // ================================================================== helpers

    private Map<String, Object> publicForm(String name) {
        Map<String, Object> b = new HashMap<>();
        b.put("token", link.getToken());
        b.put("companyName", name);
        b.put("natureId", natureId);
        // Batch 29: bahagi-bahaging address lang sa public form (gawa-gawang listahan: batch29/psgc-test.json)
        b.put("addressParts", Map.of("street", "1 Sample St", "provinceCode", "9900100000", "cityCode", "9900101000",
                "barangayCode", "9900101001"));
        b.put("companyContactNumber", "(075) 000 0000");
        b.put("contactFullname", "Ana Cruz");
        b.put("contactPosition", "HR Head");
        b.put("contactNumber", "0917 000 0000");
        b.put("contactEmail", "ana@example.test");
        b.put("hasDepartments", false);
        b.put("departments", List.of(Map.of("slots", 2)));
        b.put("consent", true);
        b.put("supervisorPermission", true);
        return b;
    }

    private Map<String, Object> coordinatorForm(String name) {
        Map<String, Object> b = new HashMap<>();
        b.put("semesterId", sem.getId());
        b.put("name", name);
        b.put("address", "2 Sample Ave, Made-up City");
        b.put("natureId", natureId);
        b.put("supervisorName", "Ben Reyes");
        b.put("hasDepartments", false);
        b.put("naSlots", 1);
        return b;
    }

    private Map<String, Object> coordinatorFormFull(String name) {
        Map<String, Object> b = coordinatorForm(name);
        b.put("contactNumber", "(075) 111 1111");
        b.put("supervisorPosition", "Manager");
        b.put("supervisorContactNumber", "0918 111 1111");
        b.put("supervisorEmail", "ben@example.test");
        return b;
    }

    private Map<String, Object> companyRow(String name) {
        return jdbc.queryForMap("select id, request_status, contact_number, imsup_fullname, imsup_position, "
                + "imsup_contact_number, imsup_email from companies where semester_id = ? and name = ?", sem.getId(), name);
    }

    private String coord() {
        return jwt.generateToken(c.getUser().getEmail());
    }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        String ip = "10.28." + (IP.get() / 250) + "." + (IP.getAndIncrement() % 250);
        req.with(r -> { r.setRemoteAddr(ip); return r; });
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req).andReturn();
    }

    private JsonNode ok(MvcResult r) throws Exception {
        assertEquals(200, code(r), r.getRequest().getRequestURI() + " -> " + text(r) + " " + r.getResolvedException());
        String s = text(r);
        return s.isBlank() ? json.createObjectNode() : json.readTree(s);
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(text(r));
    }

    private static int code(MvcResult r) { return r.getResponse().getStatus(); }
    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(); }
}

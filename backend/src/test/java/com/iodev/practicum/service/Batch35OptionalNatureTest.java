package com.iodev.practicum.service;

import com.iodev.practicum.dto.AnalyticsDtos.Slice;
import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.service.AnalyticsService.Scope;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 35 Part A: opsyonal ang nature ng company sa lahat ng nagsusulat, at "Not specified" ang ipinapakita sa mga file
 * na gawa ng server. Totoong HTTP at totoong commit; gawa-gawang datos lang, binubura ng TestPurge.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch35OptionalNatureTest {

    /** Ang dating SQL ng Companies sheet (bago ang Batch 35), eksaktong kopya: ang nature ay COALESCE sa SQL */
    static final String OLD_COMPANIES_SQL = "SELECT se.semester, c.name, COALESCE(n.name, c.nature_other), c.address, "
            + "(SELECT COUNT(*) FROM departments x WHERE x.company_id = c.id AND COALESCE(x.is_archived, 0) = 0 "
            + "AND (x.status IS NULL OR LOWER(TRIM(x.status)) = 'approved')), "
            + "(SELECT COALESCE(SUM(x.slots), 0) FROM departments x WHERE x.company_id = c.id AND COALESCE(x.is_archived, 0) = 0), "
            + "(SELECT COUNT(*) FROM students s JOIN departments d ON d.id = s.department_id WHERE d.company_id = c.id "
            + "AND s.coordinator_id = :c AND COALESCE(s.is_archived, 0) = 0) "
            + "FROM companies c LEFT JOIN company_natures n ON n.id = c.nature_id JOIN semesters se ON se.id = c.semester_id "
            + "WHERE c.coordinator_id = :c AND c.semester_id IN (:sems) AND COALESCE(c.is_archived, 0) = 0 "
            + "AND (c.request_status IS NULL OR TRIM(c.request_status) = '' OR LOWER(c.request_status) = 'approved') "
            + "ORDER BY se.id, c.name";

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private CompanyOptionalNature migration;
    @Autowired private CompanyOptionalContacts relaxer;
    @Autowired private AnalyticsService analytics;
    @Autowired private AnalyticsExportService export;

    private final JsonMapper json = JsonMapper.builder().build();
    private static final AtomicInteger IP = new AtomicInteger(1);

    private TestData t;
    private Coordinator c;
    private Semester sem;
    private CompanyRequestLink link;
    private long natureId;
    private long otherId;
    private Long archivedNatureId;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            c = t.coordinator("b35n");
            sem = t.semester("B35N " + t.tag);
            link = new CompanyRequestLink();
            link.setCoordinator(c);
            link.setSemester(sem);
            link.setToken("b35n-" + t.tag);
            em.persist(link);
        });
        natureId = jdbc.queryForObject("select min(id) from company_natures where lower(name) <> 'other'", Long.class);
        otherId = jdbc.queryForObject("select min(id) from company_natures where lower(name) = 'other'", Long.class);
    }

    @AfterEach
    void cleanUp() {
        TestPurge.purge(jdbc, List.of(sem.getId()), List.of(c.getId()), List.of(c.getUser().getId()),
                t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id = ?", t.program.getCollege().getDirector().getId());
        if (archivedNatureId != null) jdbc.update("delete from company_natures where id = ?", archivedNatureId);
    }

    // ================================================================== the column (start-up step)

    @Test
    void theStartUpStepLeftNatureIdNullableAndRecordedItOnce() {
        assertEquals("YES", jdbc.queryForObject("select is_nullable from information_schema.columns where "
                + "table_schema = database() and table_name = 'companies' and column_name = 'nature_id'", String.class));
        String detail = jdbc.queryForObject("select detail from app_migrations where name = ?", String.class,
                CompanyOptionalNature.MIGRATION);
        assertTrue(detail.startsWith("nature_id: "), detail);
        assertNull(migration.runOnce(), "a second run does nothing");
    }

    @Test
    void relaxOnANotNullForeignKeyColumnKeepsTheTypeAndTheKey() {
        String sfx = t.tag.replaceAll("[^a-z0-9]", "");
        String parent = "b35_parent_" + sfx, child = "b35_child_" + sfx;
        jdbc.execute("create table " + parent + " (id bigint primary key)");
        try {
            jdbc.execute("create table " + child + " (id bigint primary key, nature_id bigint not null, "
                    + "constraint fk_" + sfx + " foreign key (nature_id) references " + parent + " (id))");
            jdbc.update("insert into " + parent + " values (7)");
            jdbc.update("insert into " + child + " values (1, 7)");
            assertEquals("NOT NULL -> NULL", relaxer.relax(child, "nature_id"));
            Map<String, Object> col = jdbc.queryForMap("select is_nullable, column_type from information_schema.columns "
                    + "where table_schema = database() and table_name = ? and column_name = 'nature_id'", child);
            assertEquals("YES", col.get("IS_NULLABLE"));
            assertEquals("bigint", String.valueOf(col.get("COLUMN_TYPE")).toLowerCase());
            assertEquals(1, jdbc.queryForObject("select count(*) from information_schema.referential_constraints "
                    + "where constraint_schema = database() and table_name = ? and referenced_table_name = ?",
                    Integer.class, child, parent), "the foreign key is still there");
            jdbc.update("insert into " + child + " values (2, null)");
            assertThrows(RuntimeException.class, () -> jdbc.update("insert into " + child + " values (3, 99)"),
                    "the key is still enforced");
            assertEquals("already NULL", relaxer.relax(child, "nature_id"));
        } finally {
            jdbc.execute("drop table if exists " + child);
            jdbc.execute("drop table if exists " + parent);
        }
    }

    // ================================================================== coordinator Add / Edit company

    @Test
    void theCoordinatorCanAddACompanyWithoutNatureAndClearItOnEdit() throws Exception {
        Map<String, Object> add = coordinatorForm("B35N No nature");
        add.remove("natureId");
        ok(send(post("/api/coordinator/companies"), coord(), add));
        Map<String, Object> row = companyRow("B35N No nature");
        assertNull(row.get("nature_id"));
        assertNull(row.get("nature_other"));
        long id = ((Number) row.get("id")).longValue();

        Map<String, Object> edit = coordinatorForm("B35N No nature");
        edit.put("natureId", natureId);
        ok(send(put("/api/coordinator/companies/" + id), coord(), edit));
        assertEquals(natureId, ((Number) companyRow("B35N No nature").get("nature_id")).longValue());

        edit.put("natureId", null);
        ok(send(put("/api/coordinator/companies/" + id), coord(), edit));
        assertNull(companyRow("B35N No nature").get("nature_id"), "Edit can set it back to Not specified");

        JsonNode list = ok(send(get("/api/coordinator/companies?semesterId=" + sem.getId()), coord(), null));
        JsonNode item = find(list.get("companies"), "name", "B35N No nature");
        assertTrue(item.get("natureId").isNull());
        assertTrue(item.get("nature").isNull(), "the API sends null; the screens show Not specified");
    }

    @Test
    void otherStillNeedsItsExplanationAndAnUnknownNatureIsRefused() throws Exception {
        Map<String, Object> other = coordinatorForm("B35N Other");
        other.put("natureId", otherId);
        MvcResult r = send(post("/api/coordinator/companies"), coord(), other);
        assertEquals(400, code(r), text(r));
        assertTrue(body(r).get("fieldErrors").has("natureOther"), text(r));

        Map<String, Object> unknown = coordinatorForm("B35N Unknown");
        unknown.put("natureId", 987654321L);
        r = send(post("/api/coordinator/companies"), coord(), unknown);
        assertEquals(400, code(r), text(r));
        assertEquals(CompanyNatures.NOT_FOUND, body(r).get("fieldErrors").get("natureId").asText());
        assertEquals(0, jdbc.queryForObject("select count(*) from companies where semester_id = ?", Integer.class, sem.getId()));

        other.put("natureOther", "  Hospitality  ");
        ok(send(post("/api/coordinator/companies"), coord(), other));
        assertEquals("Hospitality", companyRow("B35N Other").get("nature_other"));
    }

    // ================================================================== public link form

    @Test
    void thePublicFormAndItsApprovalWorkWithoutNature() throws Exception {
        Map<String, Object> b = publicForm("B35N Public");
        b.remove("natureId");
        ok(send(post("/api/public/company-requests/submit"), null, b));
        Map<String, Object> row = companyRow("B35N Public");
        assertNull(row.get("nature_id"));
        long id = ((Number) row.get("id")).longValue();
        ok(send(post("/api/coordinator/company-requests/link-requests/" + id + "/approve"), coord(), null));
        row = companyRow("B35N Public");
        assertEquals("approved", row.get("request_status"));
        assertNull(row.get("nature_id"));

        Map<String, Object> bad = publicForm("B35N Public bad");
        bad.put("natureId", 987654321L);
        MvcResult r = send(post("/api/public/company-requests/submit"), null, bad);
        assertEquals(400, code(r), text(r));
        assertTrue(body(r).get("fieldErrors").has("natureId"), text(r));
    }

    // ================================================================== list, filter, exports, analytics

    @Test
    void theListingFiltersNotSpecifiedAndItsExportSaysSo() throws Exception {
        seedCompanies();
        JsonNode none = ok(send(get("/api/coordinator/companies/listing?semesterId=" + sem.getId() + "&natureId=0"), coord(), null));
        Set<String> names = new TreeSet<>();
        none.get("rows").forEach(r -> names.add(r.get("company").asText()));
        assertEquals(new TreeSet<>(List.of("B35N Blank", "B35N Legacy other")), names);

        JsonNode one = ok(send(get("/api/coordinator/companies/listing?semesterId=" + sem.getId() + "&natureId=" + natureId), coord(), null));
        assertEquals(1, one.get("rows").size());
        assertEquals("B35N Industry", one.get("rows").get(0).get("company").asText());

        MvcResult csv = send(get("/api/coordinator/companies/listing/export.csv?semesterId=" + sem.getId()
                + "&columns=company,nature"), coord(), null);
        assertEquals(200, code(csv), text(csv));
        String blank = text(csv).lines().filter(l -> l.contains("B35N Blank")).findFirst().orElseThrow();
        assertTrue(blank.contains(CompanyNatures.NOT_SPECIFIED), blank);
        assertFalse(blank.toLowerCase().contains("null"), blank);
    }

    @Test
    void analyticsCountsCompaniesWithoutNatureAsNotSpecified() {
        seedCompanies();
        Scope sc = analytics.scope(c.getId(), "semester", null, sem.getId(), null, null);
        Map<String, Double> byNature = new HashMap<>();
        for (Slice s : analytics.companies(sc).byNature()) byNature.put(s.label(), s.value());
        assertEquals(2.0, byNature.get(CompanyNatures.NOT_SPECIFIED), byNature.toString());
        assertFalse(byNature.containsKey("Not set"), byNature.toString());
    }

    /**
     * Extra condition (3): ang Companies sheet ng analytics export ay pareho ng dati sa parehong datos. Ang dating SQL
     * (COALESCE sa SQL, kopya sa itaas) at ang bago (dalawang column, pinagsasama sa Java) ay pinatatakbo sa iisang datos;
     * bawat cell ng bawat row ay pareho. Ang tanging pagkakaiba ay sinadya: kapag walang nature at walang nature_other,
     * ang dati ay blangko (NULL) at ngayon ay "Not specified".
     */
    @Test
    void theAnalyticsExportCompaniesSheetIsTheSameAsBeforeForTheSameData() throws Exception {
        seedCompanies();
        Scope sc = analytics.scope(c.getId(), "semester", null, sem.getId(), null, null);
        NamedParameterJdbcTemplate named = new NamedParameterJdbcTemplate(jdbc);
        MapSqlParameterSource p = new MapSqlParameterSource().addValue("c", c.getId()).addValue("sems", sc.semesterIds());
        List<Object[]> before = named.query(OLD_COMPANIES_SQL, p, (rs, i) -> row(rs, 7));
        List<Object[]> after = named.query(AnalyticsExportService.companiesSql(sc), p, (rs, i) ->
                AnalyticsExportService.companyCells(row(rs, 8)));

        assertEquals(6, before.size());
        assertEquals(before.size(), after.size());
        int same = 0, intended = 0;
        for (int i = 0; i < before.size(); i++) {
            Object[] b = before.get(i), a = after.get(i);
            assertEquals(b.length, a.length);
            for (int k = 0; k < b.length; k++) {
                if (k == 2 && b[2] == null) {
                    assertEquals(CompanyNatures.NOT_SPECIFIED, a[2], "the one intended change: blank -> Not specified");
                    intended++;
                } else {
                    assertEquals(str(b[k]), str(a[k]), "row " + b[1] + ", column " + k);
                }
            }
            if (b[2] != null) same++;
        }
        assertEquals(5, same, "Industry, Other with and without explanation, archived nature, legacy nature_other");
        assertEquals(1, intended);

        // Ang totoong workbook ay gumagamit ng parehong cells
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        export.writeWorkbook(sc, "Coordinator b35n", out);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = wb.getSheet("Companies");
            Map<String, String> nature = new HashMap<>();
            for (Row r : sheet) {
                if (r.getRowNum() == 0) continue;
                nature.put(r.getCell(1).getStringCellValue(), r.getCell(2) == null ? null : r.getCell(2).getStringCellValue());
            }
            for (Object[] a : after) assertEquals(a[2], nature.get(a[1].toString()), a[1].toString());
            assertEquals("Other", nature.get("B35N Other explained"), "unchanged: the export showed the nature's name");
            assertEquals("Hospitality legacy", nature.get("B35N Legacy other"));
        }
    }

    // ================================================================== helpers

    /** 6 company: Industry, Other (may paliwanag), Other (wala), archived na nature, lumang nature_other lang, wala */
    private void seedCompanies() {
        archivedNatureId = tx.execute(s -> {
            CompanyNature n = new CompanyNature();
            n.setName("B35N Archived " + t.tag);
            n.setIsArchived(true);
            em.persist(n);
            return n.getId();
        });
        tx.executeWithoutResult(s -> {
            Coordinator co = em.find(Coordinator.class, c.getId());
            Semester se = em.find(Semester.class, sem.getId());
            company(co, se, "B35N Industry", natureId, null);
            company(co, se, "B35N Other explained", otherId, "Hospitality");
            company(co, se, "B35N Other bare", otherId, null);
            company(co, se, "B35N Archived nature", archivedNatureId, null);
            company(co, se, "B35N Legacy other", null, "Hospitality legacy");
            company(co, se, "B35N Blank", null, null);
        });
    }

    private void company(Coordinator co, Semester se, String name, Long nature, String other) {
        Company x = t.company(co, se, name);
        x.setNature(nature == null ? null : em.find(CompanyNature.class, nature));
        x.setNatureOther(other);
        t.department(x, "IT");
    }

    private static Object[] row(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        Object[] o = new Object[n];
        for (int i = 0; i < n; i++) o[i] = rs.getObject(i + 1);
        return o;
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }

    private Map<String, Object> publicForm(String name) {
        Map<String, Object> b = new HashMap<>();
        b.put("token", link.getToken());
        b.put("companyName", name);
        b.put("natureId", natureId);
        b.put("addressParts", Map.of("street", "1 Sample St", "provinceCode", "9900100000", "cityCode", "9900101000",
                "barangayCode", "9900101001"));
        b.put("contactFullname", "Ana Cruz");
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

    private Map<String, Object> companyRow(String name) {
        return jdbc.queryForMap("select id, request_status, nature_id, nature_other from companies "
                + "where semester_id = ? and name = ?", sem.getId(), name);
    }

    private static JsonNode find(JsonNode list, String field, String value) {
        for (JsonNode n : list) if (value.equals(n.get(field).asText())) return n;
        throw new AssertionError(value + " not in " + list);
    }

    private String coord() {
        return jwt.generateToken(c.getUser().getEmail());
    }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        String ip = "10.35." + (IP.get() / 250) + "." + (IP.getAndIncrement() % 250);
        req.with(r -> { r.setRemoteAddr(ip); return r; });
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req).andReturn();
    }

    private JsonNode ok(MvcResult r) throws Exception {
        assertEquals(200, code(r), r.getRequest().getRequestURI() + " -> " + text(r) + " " + r.getResolvedException());
        return body(r);
    }

    private static int code(MvcResult r) {
        return r.getResponse().getStatus();
    }

    private static String text(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private JsonNode body(MvcResult r) throws Exception {
        String s = text(r);
        return s.isEmpty() ? json.createObjectNode() : json.readTree(s);
    }
}

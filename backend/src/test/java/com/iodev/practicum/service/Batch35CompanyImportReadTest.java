package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/**
 * Batch 35: pagbasa ng file ng company import (walang sine-save). Gawa-gawang rows lang na ginagaya ang mga problema
 * ng totoong listahan: ALL CAPS, dobleng espasyo, en dash, ñ (UTF-8 at Windows-1252), "/" sa dulo, dalawang pangalan
 * na may " / ", contact na hindi tao, blangkong huling linya, at duplicate.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch35CompanyImportReadTest {

    static final String SAMPLE_HEADER = "No,Name of HTE/ Industry Partner,Address/Location,Contact Person,Position\r\n";

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;

    private final JsonMapper json = JsonMapper.builder().build();
    private TestData t;
    private Coordinator c, other;
    private Semester sem;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            c = t.coordinator("b35r");
            other = t.coordinator("b35r-other");
            sem = t.semester("B35R " + t.tag);
        });
    }

    @AfterEach
    void cleanUp() {
        TestPurge.purge(jdbc, List.of(sem.getId()), List.of(c.getId(), other.getId()),
                List.of(c.getUser().getId(), other.getUser().getId()),
                t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id = ?", t.program.getCollege().getDirector().getId());
    }

    private static String sampleCsv() {
        return SAMPLE_HEADER
                + "1,\"  SAN ISIDRO  AGRI\u2013FEEDS TRADING /\",\"Poblacion,  San Isidro\",PEDRO PENDUKO,MANAGER\r\n"
                + "2,MUNICIPAL HALL OF STA. NI\u00d1A,Sta. Ni\u00f1a,HR Department,\r\n"
                + ",,,,\r\n"
                + "3,Bayani Builders / Lakan Steel,Sitio Malaya,Ana Bituin / Ben Tala,Owner / Manager\r\n"
                + "4,San Isidro Agri-Feeds Trading,Poblacion,N/A,\r\n"
                + "\r\n";
    }

    @Test
    void utf8WithBomIsReadAndTheSampleHeadersAreRecognised() throws Exception {
        JsonNode r = read("hte.csv", ("\uFEFF" + sampleCsv()).getBytes(StandardCharsets.UTF_8), null);
        assertFalse(r.get("needsMapping").booleanValue());
        assertFalse(r.get("ansi").booleanValue());
        JsonNode m = r.get("mapping");
        assertEquals(1, m.get("name").intValue());
        assertEquals(2, m.get("address").intValue());
        assertEquals(3, m.get("supervisorName").intValue());
        assertEquals(4, m.get("supervisorPosition").intValue());
        assertEquals(0, r.get("unmatched").size(), "the No column is ignored, not unmatched");
        assertEquals("Name of HTE/ Industry Partner", r.get("headers").get(1).stringValue());
        assertEquals(4, r.get("rows").size());
    }

    @Test
    void utf8WithoutBomGivesTheSameRows() throws Exception {
        JsonNode a = read("hte.csv", ("\uFEFF" + sampleCsv()).getBytes(StandardCharsets.UTF_8), null);
        JsonNode b = read("hte.csv", sampleCsv().getBytes(StandardCharsets.UTF_8), null);
        assertEquals(a.get("rows").toString(), b.get("rows").toString());
    }

    @Test
    void windows1252IsReadWithAWarningAndKeepsTheEnye() throws Exception {
        JsonNode r = read("hte.csv", sampleCsv().getBytes(Charset.forName("windows-1252")), null);
        assertTrue(r.get("ansi").booleanValue());
        assertEquals(CompanyImportFiles.ANSI_WARNING, r.get("warning").stringValue());
        assertEquals("MUNICIPAL HALL OF STA. NI\u00d1A", r.get("rows").get(1).get("name").stringValue());
        assertEquals("Sta. Ni\u00f1a", r.get("rows").get(1).get("address").stringValue());
        assertEquals("SAN ISIDRO AGRI-FEEDS TRADING", r.get("rows").get(0).get("name").stringValue(),
                "the en dash is 0x96 in Windows-1252 and still becomes -");
    }

    @Test
    void blankRowsAndTheBlankLastLineAreSkippedAndLinesAreTheFileLines() throws Exception {
        JsonNode rows = read("hte.csv", sampleCsv().getBytes(StandardCharsets.UTF_8), null).get("rows");
        assertEquals(4, rows.size());
        assertEquals(2, rows.get(0).get("line").intValue());
        assertEquals(3, rows.get(1).get("line").intValue());
        assertEquals(5, rows.get(2).get("line").intValue(), "line 4 was blank");
        assertEquals(6, rows.get(3).get("line").intValue());
    }

    @Test
    void cellsAreCleanedButCaseAndSpellingAreKept() throws Exception {
        JsonNode rows = read("hte.csv", sampleCsv().getBytes(StandardCharsets.UTF_8), null).get("rows");
        assertEquals("SAN ISIDRO AGRI-FEEDS TRADING", rows.get(0).get("name").stringValue(), "trim, one space, dash, trailing /");
        assertEquals("Poblacion, San Isidro", rows.get(0).get("address").stringValue());
        assertEquals("PEDRO PENDUKO", rows.get(0).get("supervisorName").stringValue(), "ALL CAPS is not changed");
        assertEquals("Bayani Builders / Lakan Steel", rows.get(2).get("name").stringValue());
        assertEquals("Ana Bituin / Ben Tala", rows.get(2).get("supervisorName").stringValue());
        assertEquals("", rows.get(3).get("supervisorName").stringValue(), "N/A becomes blank");
        assertTrue(rows.get(0).get("natureId").isNull());
    }

    @Test
    void semicolonSeparatedFilesAreRead() throws Exception {
        String csv = "Company;Address;Supervisor\nTala Trading;Poblacion;Pedro Penduko\n";
        JsonNode r = read("hte.csv", csv.getBytes(StandardCharsets.UTF_8), null);
        assertEquals("Tala Trading", r.get("rows").get(0).get("name").stringValue());
        assertEquals("Pedro Penduko", r.get("rows").get(0).get("supervisorName").stringValue());
    }

    @Test
    void anXlsxFileIsReadFromItsFirstSheet() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("HTE");
            String[][] cells = {
                    {"No", "Name of HTE/ Industry Partner", "Address/Location", "Contact Person", "Position", "Slots", "Nature"},
                    {"1", "Malaya Bakeshop  ", "Poblacion", "Ana Bituin", "Owner", null, "business"},
                    {}, {"2", "Tala Water District", "Sitio Malaya", "Personnel Office", "", null, "Retail"}};
            for (int i = 0; i < cells.length; i++) {
                Row row = s.createRow(i);
                for (int k = 0; k < cells[i].length; k++) if (cells[i][k] != null) row.createCell(k).setCellValue(cells[i][k]);
            }
            s.getRow(1).createCell(5).setCellValue(3); // numeric cell
            wb.write(out);
        }
        JsonNode r = read("hte.xlsx", out.toByteArray(), null);
        assertEquals("HTE", r.get("sheetName").stringValue());
        JsonNode rows = r.get("rows");
        assertEquals(2, rows.size());
        assertEquals("Malaya Bakeshop", rows.get(0).get("name").stringValue());
        assertEquals("3", rows.get(0).get("slots").stringValue());
        Long business = jdbc.queryForObject("select min(id) from company_natures where lower(name) = 'business' "
                + "and is_archived = 0", Long.class);
        if (business != null) assertEquals(business.longValue(), rows.get(0).get("natureId").longValue());
        assertTrue(rows.get(1).get("natureId").isNull());
        assertEquals("Retail", rows.get(1).get("natureText").stringValue(), "an unknown nature is kept as text");
        assertEquals(4, rows.get(1).get("line").intValue());
    }

    @Test
    void theDownloadedTemplateIsReadBackWithEveryColumnAndItsSampleRowIsLeftOut() throws Exception {
        MvcResult tpl = mvc.perform(get("/api/coordinator/companies/import/template.csv")
                .header("Authorization", "Bearer " + coord())).andReturn();
        assertEquals(200, tpl.getResponse().getStatus());
        byte[] csv = tpl.getResponse().getContentAsByteArray();

        // Ang template lang (halimbawang row lang): tinatanggihan, walang company na mababasa
        MvcResult only = send("template.csv", csv, null);
        assertEquals(400, only.getResponse().getStatus());
        assertTrue(only.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("only the template's sample row"));

        // Ang template na may idinagdag na company: ang halimbawa ay hindi kasama, may paalala
        byte[] filled = (new String(csv, StandardCharsets.UTF_8)
                + "Tala Trading,\"2 Rizal St., Poblacion\",Ana Cruz,Owner,,Business,2,,\r\n").getBytes(StandardCharsets.UTF_8);
        JsonNode r = read("template.csv", filled, null);
        assertEquals(CompanyImportRules.FIELDS.size(), r.get("mapping").size());
        assertEquals(1, r.get("rows").size());
        assertEquals("Tala Trading", r.get("rows").get(0).get("name").stringValue());
        assertEquals(3, r.get("rows").get(0).get("line").intValue());
        assertTrue(r.get("warning").stringValue().contains("sample row (line 2)"));

        MvcResult xlsx = mvc.perform(get("/api/coordinator/companies/import/template.xlsx")
                .header("Authorization", "Bearer " + coord())).andReturn();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XSSFWorkbook wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(xlsx.getResponse().getContentAsByteArray()))) {
            Row row = wb.getSheetAt(0).createRow(2);
            String[] v = {"Tala Trading", "2 Rizal St., Poblacion", "Ana Cruz", "Owner", "(075) 123 4567"};
            for (int i = 0; i < v.length; i++) row.createCell(i).setCellValue(v[i]);
            wb.write(out);
        }
        JsonNode x = read("template.xlsx", out.toByteArray(), null);
        assertEquals(CompanyImportRules.FIELDS.size(), x.get("mapping").size());
        assertEquals(1, x.get("rows").size());
        assertEquals("(075) 123 4567", x.get("rows").get(0).get("contactNumber").stringValue());
    }

    @Test
    void theSampleRowIsRecognisedWhateverItsCase() {
        assertTrue(CompanyImportRules.isTemplateSample("  SAMPLE TRADING  CORP. ", "1 sample st., poblacion, sample city"));
        assertFalse(CompanyImportRules.isTemplateSample("Sample Trading Corp.", "Poblacion"));
    }

    @Test
    void unknownHeadersNeedMappingAndTheChosenMappingIsUsed() throws Exception {
        String csv = "Partner,Where,Remarks\nTala Trading,Poblacion,ok\n";
        JsonNode r = read("hte.csv", csv.getBytes(StandardCharsets.UTF_8), null);
        assertTrue(r.get("needsMapping").booleanValue());
        assertEquals(0, r.get("rows").size());
        assertEquals(3, r.get("unmatched").size());
        assertEquals("Tala Trading", r.get("samples").get(0).get(0).stringValue());

        JsonNode m = read("hte.csv", csv.getBytes(StandardCharsets.UTF_8), "name:0,address:1");
        assertFalse(m.get("needsMapping").booleanValue());
        assertEquals("Tala Trading", m.get("rows").get(0).get("name").stringValue());
        assertEquals("Poblacion", m.get("rows").get(0).get("address").stringValue());
    }

    @Test
    void moreThan500RowsAreRefused() throws Exception {
        StringBuilder sb = new StringBuilder("Company,Address\n");
        for (int i = 1; i <= 501; i++) sb.append("Tala ").append(i).append(",Poblacion\n");
        MvcResult r = send("hte.csv", sb.toString().getBytes(StandardCharsets.UTF_8), null);
        assertEquals(400, r.getResponse().getStatus());
        assertTrue(r.getResponse().getContentAsString(StandardCharsets.UTF_8).contains("501 company rows"));
    }

    @Test
    void oldExcelEmptyAndOtherFilesAreRefused() throws Exception {
        assertEquals(400, send("hte.xls", new byte[]{1, 2, 3}, null).getResponse().getStatus());
        assertEquals(400, send("hte.pdf", "x".getBytes(StandardCharsets.UTF_8), null).getResponse().getStatus());
        assertEquals(400, send("hte.csv", "Company,Address\n\n".getBytes(StandardCharsets.UTF_8), null).getResponse().getStatus());
    }

    @Test
    void readingSavesNothingAndListsOnlyMyCompaniesAsExisting() throws Exception {
        tx.executeWithoutResult(s -> {
            t.company(em.find(Coordinator.class, c.getId()), em.find(Semester.class, sem.getId()), "Mine " + t.tag);
            t.company(em.find(Coordinator.class, other.getId()), em.find(Semester.class, sem.getId()), "Theirs " + t.tag);
        });
        int before = jdbc.queryForObject("select count(*) from companies where semester_id = ?", Integer.class, sem.getId());
        JsonNode r = read("hte.csv", sampleCsv().getBytes(StandardCharsets.UTF_8), null);
        assertEquals(before, jdbc.queryForObject("select count(*) from companies where semester_id = ?", Integer.class, sem.getId()));
        assertEquals(1, r.get("existing").size());
        assertEquals("Mine " + t.tag, r.get("existing").get(0).get("name").stringValue());
        assertTrue(r.get("natures").size() > 0);
    }

    // ---------------------------------------------------------------- helpers

    private JsonNode read(String name, byte[] bytes, String mapping) throws Exception {
        MvcResult r = send(name, bytes, mapping);
        String body = r.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertEquals(200, r.getResponse().getStatus(), body);
        return json.readTree(body);
    }

    private MvcResult send(String name, byte[] bytes, String mapping) throws Exception {
        var req = multipart("/api/coordinator/companies/import/read")
                .file(new MockMultipartFile("file", name, "application/octet-stream", bytes))
                .param("semesterId", String.valueOf(sem.getId()))
                .header("Authorization", "Bearer " + coord());
        if (mapping != null) req.param("mapping", mapping);
        return mvc.perform(req).andReturn();
    }

    private String coord() {
        return jwt.generateToken(c.getUser().getEmail());
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.service.CompanyImportRules.MoaDate;
import com.iodev.practicum.service.CompanyImportRules.Row;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;

/**
 * Batch 37 (c): ang MOA start at MOA expiration sa company import. Mga kaso na kapareho ng browser
 * (company-import-moa-cases.json), ang petsa sa Excel, at ang pag-save sa N/A. Gawa-gawang datos lang.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch37ImportMoaTest extends CompanyBulkTestBase {

    private static final String COMMIT = "/api/coordinator/companies/import/commit";

    @Test
    void readsTheSameDatesAsTheBrowser() throws Exception {
        JsonNode cases;
        try (InputStream in = getClass().getResourceAsStream("/company-import-moa-cases.json")) {
            assertNotNull(in, "company-import-moa-cases.json");
            cases = json.readTree(in);
        }
        int n = 0;
        for (JsonNode c : cases.get("dates")) {
            String raw = c.get(0).stringValue();
            MoaDate d = CompanyImportRules.moaDate(raw, "MOA start date");
            assertEquals(c.get(1).isNull() ? null : c.get(1).stringValue(), d.iso(), raw);
            assertEquals(c.get(2).isNull() ? null : c.get(2).stringValue(), d.code(), raw);
            assertEquals(c.get(3).isNull() ? null : c.get(3).stringValue(), d.problem(), raw);
            n++;
        }
        assertTrue(n >= 15, "cases");
    }

    @Test
    void theColumnsAreFoundByTheirUsualNamesAndAreInTheTemplate() {
        assertEquals("moaStart", CompanyImportRules.fieldOf("MOA start"));
        assertEquals("moaStart", CompanyImportRules.fieldOf("Start of MOA"));
        assertEquals("moaExpiration", CompanyImportRules.fieldOf("MOA expiration"));
        for (String h : List.of("MOA end", "End of MOA", "Validity")) assertEquals("moaExpiration", CompanyImportRules.fieldOf(h), h);
        assertTrue(CompanyImportRules.TEMPLATE_HEADERS.containsAll(List.of("MOA start", "MOA expiration")));
        assertEquals(CompanyImportRules.TEMPLATE_HEADERS.size(), CompanyImportRules.TEMPLATE_SAMPLE.size());
    }

    @Test
    void aBadOrAmbiguousDateNeedsAttentionAndTheOrderIsChecked() {
        Row ambiguous = new Row(2, "Tala Trading", "Poblacion", "Pedro Penduko", "Manager", "", null, "", "", "", "", "",
                false, false, false, "03/04/2026", "");
        Row order = new Row(3, "Bituin Motors", "Poblacion", "Pedro Penduko", "Manager", "", null, "", "", "", "", "",
                false, false, false, "2026-06-01", "2026-05-01");
        Row fine = new Row(4, "Malaya Bakeshop", "Poblacion", "Pedro Penduko", "Manager", "", null, "", "", "", "", "",
                false, false, false, "March 4, 2026", "2027-03-03");
        Row old = new Row(5, "Hiraya Printing", "Poblacion", "Pedro Penduko", "Manager", "", null, "", "", "", "", "",
                false, false, false);
        List<CompanyImportRules.Checked> out = CompanyImportRules.check(List.of(ambiguous, order, fine, old), List.of(), List.of());
        assertEquals(CompanyImportRules.ATTENTION, out.get(0).status());
        assertEquals("moaStart", out.get(0).messages().get(0).field());
        assertEquals("MOA_START_AMBIGUOUS", out.get(0).messages().get(0).code());
        assertEquals(CompanyImportRules.ATTENTION, out.get(1).status());
        assertEquals("MOA_ORDER", out.get(1).messages().get(0).code());
        assertEquals(CompanyImportRules.READY, out.get(2).status());
        assertEquals(CompanyImportRules.READY, out.get(3).status());
    }

    @Test
    void anExcelDateCellIsReadAsYearMonthDay() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet s = wb.createSheet("HTE");
            var head = s.createRow(0);
            String[] h = {"Company", "Address", "Supervisor", "MOA start", "Validity"};
            for (int i = 0; i < h.length; i++) head.createCell(i).setCellValue(h[i]);
            var r = s.createRow(1);
            r.createCell(0).setCellValue("Tala Trading");
            r.createCell(1).setCellValue("Poblacion");
            r.createCell(2).setCellValue("Pedro Penduko");
            // Petsa sa Excel na naka-format na m/d/yy (ang ipinapakita ay "3/4/26")
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("m/d/yy"));
            var start = r.createCell(3);
            start.setCellValue(LocalDate.of(2026, 3, 4));
            start.setCellStyle(date);
            r.createCell(4).setCellValue("March 3, 2027");
            wb.write(out);
        }
        MvcResult res = mvc.perform(multipart("/api/coordinator/companies/import/read")
                .file(new MockMultipartFile("file", "hte.xlsx", "application/octet-stream", out.toByteArray()))
                .param("semesterId", String.valueOf(sem.getId())).header("Authorization", bearer())).andReturn();
        JsonNode row = ok(res).get("rows").get(0);
        assertEquals("2026-03-04", row.get("moaStart").stringValue());
        assertEquals("March 3, 2027", row.get("moaExpiration").stringValue());
    }

    @Test
    void theDatesAreSavedOnTheNaAndABadRowIsNotCreated() throws Exception {
        Map<String, Object> good = new HashMap<>();
        good.put("line", 2);
        good.put("name", "Malaya Bakeshop");
        good.put("address", "Poblacion, San Isidro");
        good.put("supervisorName", "Pedro Penduko");
        good.put("moaStart", "March 4, 2026");
        good.put("moaExpiration", "2027-03-03");
        Map<String, Object> bad = new HashMap<>(good);
        bad.put("line", 3);
        bad.put("name", "Tala Trading");
        bad.put("moaStart", "03/04/2026");
        Map<String, Object> none = new HashMap<>(good);
        none.put("line", 4);
        none.put("name", "Hiraya Printing");
        none.remove("moaStart");
        none.remove("moaExpiration");

        JsonNode r = ok(send(COMMIT, Map.of("semesterId", sem.getId(), "importId", "b37c-" + t.tag,
                "rows", List.of(good, bad, none))));
        assertEquals(2, r.get("created").intValue());
        Map<String, Object> na = jdbc.queryForMap("select d.* from departments d join companies co on co.id = d.company_id "
                + "where co.semester_id = ? and co.name = 'Malaya Bakeshop'", sem.getId());
        assertEquals("N/A", na.get("name"));
        assertEquals("2026-03-04", String.valueOf(na.get("moa_start")).substring(0, 10));
        assertEquals("2027-03-03", String.valueOf(na.get("moa_expiration")).substring(0, 10));
        Map<String, Object> plain = jdbc.queryForMap("select d.* from departments d join companies co on co.id = d.company_id "
                + "where co.semester_id = ? and co.name = 'Hiraya Printing'", sem.getId());
        assertNull(plain.get("moa_start"));
        assertNull(plain.get("moa_expiration"));
        assertEquals(0, count("select count(*) from companies where semester_id = ? and name = 'Tala Trading'", sem.getId()));
        String reason = null;
        for (JsonNode i : r.get("results")) if (i.get("line").intValue() == 3) reason = i.get("reason").stringValue();
        assertNotNull(reason);
        assertTrue(reason.contains("could be March 4 or April 3"), reason);
        assertTrue(new String(json.writeValueAsBytes(r), StandardCharsets.UTF_8).contains("FAILED"));
    }
}

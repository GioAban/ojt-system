package com.iodev.practicum.service;

import com.iodev.practicum.controller.CompanyInfoController;
import com.iodev.practicum.controller.CompanyListingController;
import com.iodev.practicum.controller.CompanyManagementController;
import com.iodev.practicum.dto.CompanyManagementDtos.CompaniesResponse;
import com.iodev.practicum.dto.CompanyManagementDtos.CompanyItem;
import com.iodev.practicum.model.*;
import com.iodev.practicum.service.CompanyListingService.Page;
import com.iodev.practicum.service.CompanyListingService.Row;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 13: Company & department list sa server: pagsasala, ayos (whitelist, matatag), pangkat sa maraming pahina,
 * hint ng halos magkaparehong company, pagbabago ng cell (tseke, conflict, saklaw), at export (CSV na may BOM at
 * tamang quote, laban sa formula injection sa CSV at Excel). Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class CompanyListingTest {

    @PersistenceContext private EntityManager em;
    @Autowired private CompanyListingController controller;
    @Autowired private CompanyManagementController companies;
    @Autowired private CompanyInfoController companyInfo;

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    private record Data(Semester sem, Coordinator mine, Coordinator theirs, Company abc, Company abcDot, Company zeta,
                        Department abcIt, Department abcHr, Company theirCo) {}

    private Data seed() {
        TestData t = new TestData(em);
        Semester sem = t.semester("List " + t.tag);
        Coordinator mine = t.coordinator("lst");
        Coordinator theirs = t.coordinator("lso");
        Company abc = t.company(mine, sem, "ABC Corp " + t.tag);
        Department abcIt = t.department(abc, "IT");
        Department abcHr = t.department(abc, "HR");
        abcHr.setSlots(2);
        abcHr.setMoaStart("2026-01-01");
        abcHr.setMoaExpiration("2026-12-31");
        Company abcDot = t.company(mine, sem, "abc  corp. " + t.tag);      // halos pareho
        t.department(abcDot, "N/A");
        Company zeta = t.company(mine, sem, "Zeta Works " + t.tag);
        zeta.setContactNumber("+63 917 123 4567");
        zeta.setAddress("Brgy. Santo Niño, \"Main\" St, Urdaneta");
        Department zetaOps = t.department(zeta, "=SUM(A1:A3)");
        // Isang company na walang department
        t.company(mine, sem, "Mid Company " + t.tag);
        for (int i = 0; i < 3; i++) t.student(mine, sem, "L" + i + "-" + t.tag, "Deployed", abcHr);
        t.student(mine, sem, "LZ-" + t.tag, "Completed", zetaOps);
        Company theirCo = t.company(theirs, sem, "Theirs " + t.tag);
        t.department(theirCo, "IT");
        em.flush();
        return new Data(sem, mine, theirs, abc, abcDot, zeta, abcIt, abcHr, theirCo);
    }

    private Page page(Data d, Coordinator who, String sort, String group, boolean duplicates, int p, int size) {
        ResponseEntity<?> res = controller.list(d.sem().getId(), null, null, null, null, null,
                sort == null ? null : List.of(sort), group, duplicates, null, p, size, auth(who));
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        return (Page) res.getBody();
    }

    private Map<String, Object> cell(String target, Long id, String field, String value, String previous) {
        Map<String, Object> m = new HashMap<>();
        m.put("target", target);
        m.put("id", id);
        m.put("field", field);
        m.put("value", value);
        if (previous != null) m.put("previous", previous);
        return m;
    }

    @Test
    void oneRowPerDepartmentSortedWithSameCompanyTogether() {
        Data d = seed();
        Page all = page(d, d.mine(), null, null, false, 1, 50);
        assertEquals(5, all.total());                     // ABC (2) + abc corp. (1) + Zeta (1) + walang department (1)
        List<String> companies = all.rows().stream().map(Row::company).toList();
        // ABC Corp: magkatabi ang dalawang department; HR bago IT (A-Z ang department)
        int first = companies.indexOf(d.abc().getName());
        assertEquals(d.abc().getName(), companies.get(first + 1));
        assertEquals("HR", all.rows().get(first).department());
        assertEquals("IT", all.rows().get(first + 1).department());
        // Hindi kasama ang company ng ibang coordinator
        assertTrue(companies.stream().noneMatch(n -> n.startsWith("Theirs")));

        // Bawat field ay hiwalay
        Row zeta = all.rows().stream().filter(r -> r.companyId().equals(d.zeta().getId())).findFirst().orElseThrow();
        assertEquals("+63 917 123 4567", zeta.contact());
        assertTrue(zeta.address().contains("Santo Niño"));
        assertEquals(1L, zeta.deployed());              // Completed ay kasama, gaya ng Companies at Analytics
    }

    @Test
    void everyWhitelistedSortWorksBothWaysAndIsStable() {
        Data d = seed();
        for (String f : CompanyListingService.SORTS) {
            for (String dir : List.of("asc", "desc")) {
                Page a = page(d, d.mine(), f + ":" + dir, null, false, 1, 50);
                Page b = page(d, d.mine(), f + ":" + dir, null, false, 1, 50);
                assertEquals(a.rows().stream().map(Row::key).toList(), b.rows().stream().map(Row::key).toList(), f);
            }
        }
        // Walang laman ay laging huli (pataas o pababa)
        List<Row> desc = page(d, d.mine(), "moaStart:desc", null, false, 1, 50).rows();
        assertEquals("2026-01-01", desc.getFirst().moaStart());
        List<Row> asc = page(d, d.mine(), "moaStart:asc", null, false, 1, 50).rows();
        assertEquals("2026-01-01", asc.getFirst().moaStart());

        // Hindi kilalang field: 400 (whitelist, walang SQL)
        assertEquals(400, controller.list(d.sem().getId(), null, null, null, null, null, List.of("name; drop table x"),
                null, false, null, 1, 20, auth(d.mine())).getStatusCode().value());
    }

    @Test
    void groupsByCompanyAcrossPagesWithTotals() {
        Data d = seed();
        Page p1 = page(d, d.mine(), "department:desc", "company", false, 1, 10);
        CompanyListingService.Group abc = p1.groups().stream()
                .filter(g -> g.key().equals("c:" + d.abc().getId())).findFirst().orElseThrow();
        assertEquals(2, abc.rows());
        assertEquals(3, abc.students());           // Deployed sa company
        assertFalse(abc.startsBefore());
        // Sa loob ng pangkat: ang piniling ayos (department pababa: IT bago HR)
        List<Row> rows = p1.rows().stream().filter(r -> r.companyId().equals(d.abc().getId())).toList();
        assertEquals(List.of("IT", "HR"), rows.stream().map(Row::department).toList());
    }

    @Test
    void nearDuplicateCompaniesAreOnlyAHint() {
        Data d = seed();
        Page all = page(d, d.mine(), null, null, false, 1, 50);
        Row abcRow = all.rows().stream().filter(r -> r.companyId().equals(d.abc().getId())).findFirst().orElseThrow();
        assertEquals(List.of(d.abcDot().getId()), abcRow.possibleDuplicateOf().stream().map(CompanyListingService.Option::id).toList());
        Page dupes = page(d, d.mine(), null, null, true, 1, 50);
        assertEquals(3, dupes.total());           // dalawang department ng ABC + ang abc corp.
        assertEquals(2, dupes.duplicates());
        // Walang pinagsama
        assertNotNull(em.find(Company.class, d.abcDot().getId()));
    }

    @Test
    void cellEditsAreCheckedScopedAndRejectAStaleValue() {
        Data d = seed();
        Coordinator me = d.mine();

        ResponseEntity<?> ok = controller.cell(cell("company", d.abc().getId(), "address", "New address", "Address"), auth(me));
        assertEquals(200, ok.getStatusCode().value());
        assertEquals(3L, ((Number) ((Map<?, ?>) ok.getBody()).get("affected")).longValue());   // 3 students sa company
        em.flush();
        assertEquals("New address", em.find(Company.class, d.abc().getId()).getAddress());

        // Nakita ng user ang lumang address: 409 STALE na may kasalukuyang halaga
        ResponseEntity<?> stale = controller.cell(cell("company", d.abc().getId(), "address", "Mine", "Address"), auth(me));
        assertEquals(409, stale.getStatusCode().value());
        assertEquals("New address", ((Map<?, ?>) stale.getBody()).get("current"));

        // Mga tseke
        assertEquals(400, controller.cell(cell("company", d.abc().getId(), "address", "", null), auth(me)).getStatusCode().value());
        assertEquals(400, controller.cell(cell("department", d.abcHr().getId(), "moaExpiration", "2025-12-01", null), auth(me))
                .getStatusCode().value());
        assertEquals(400, controller.cell(cell("department", d.abcHr().getId(), "slots", "2", null), auth(me))
                .getStatusCode().value());                 // 3 na ang nakalagay
        assertEquals(400, controller.cell(cell("department", d.abcHr().getId(), "supervisorEmail", "not-an-email", null), auth(me))
                .getStatusCode().value());
        assertEquals(400, controller.cell(cell("department", d.abcHr().getId(), "status", "x", null), auth(me))
                .getStatusCode().value());                 // wala sa whitelist
        assertEquals(200, controller.cell(cell("department", d.abcHr().getId(), "slots", "5", "2"), auth(me))
                .getStatusCode().value());
        assertEquals(200, controller.cell(cell("companySupervisor", d.abc().getId(), "supervisorEmail", "boss@abc.ph", null), auth(me))
                .getStatusCode().value());

        // Hindi sa kanya
        assertEquals(403, controller.cell(cell("company", d.theirCo().getId(), "address", "x", null), auth(me))
                .getStatusCode().value());
        assertEquals(403, controller.cell(cell("company", d.abc().getId(), "address", "x", null), auth(d.theirs()))
                .getStatusCode().value());
    }

    @Test
    void deployedPerCompanyMatchesTheCompaniesTab() {
        Data d = seed();
        CompaniesResponse tab = (CompaniesResponse) companies.list(d.sem().getId(), auth(d.mine())).getBody();
        assertNotNull(tab);
        Page all = page(d, d.mine(), null, null, false, 1, 50);
        for (CompanyItem c : tab.companies()) {
            for (Row r : all.rows()) {
                if (r.companyId().equals(c.id())) assertEquals(c.deployed(), r.companyDeployed(), c.name());
            }
        }
    }

    // ---------------------------------------------------------------------
    // Export
    // ---------------------------------------------------------------------

    private HttpServletRequest request(String uri) {
        MockHttpServletRequest r = new MockHttpServletRequest("GET", uri);
        r.setRequestURI(uri);
        return r;
    }

    @Test
    void csvHasBomQuotingAndNoFormulasAndEveryMatchingRow() {
        Data d = seed();
        ResponseEntity<?> res = controller.export(d.sem().getId(), null, null, null, null, null, null, null, false, null,
                "num,company,address,contact,department", null, request("/api/coordinator/companies/listing/export.csv"),
                auth(d.mine()));
        assertEquals(200, res.getStatusCode().value());
        byte[] bytes = (byte[]) res.getBody();
        assertNotNull(bytes);
        assertEquals((byte) 0xEF, bytes[0]);
        assertEquals((byte) 0xBB, bytes[1]);
        assertEquals((byte) 0xBF, bytes[2]);
        String csv = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        List<String> lines = Arrays.asList(csv.split("\r\n"));
        assertEquals("#,Company name,Address,Contact no.,Department", lines.getFirst());
        assertEquals(1 + 5, lines.size());                                 // lahat ng row, hindi isang pahina
        String zeta = lines.stream().filter(l -> l.contains("Zeta Works")).findFirst().orElseThrow();
        assertTrue(zeta.contains("\"Brgy. Santo Niño, \"\"Main\"\" St, Urdaneta\""), zeta);   // comma at quote
        assertTrue(zeta.contains(",+63 917 123 4567,"), zeta);             // numero ng telepono: hindi ginalaw
        assertTrue(zeta.endsWith(",'=SUM(A1:A3)"), zeta);                  // formula: may ' sa unahan
        assertFalse(csv.contains("Theirs"));

        // Lahat ng column
        ResponseEntity<?> all = controller.export(d.sem().getId(), null, null, null, null, null, null, null, false, null,
                "company", "all", request("/api/coordinator/companies/listing/export.csv"), auth(d.mine()));
        String header = new String((byte[]) all.getBody(), 3, 400, StandardCharsets.UTF_8).split("\r\n")[0];
        assertTrue(header.contains("Supervisor email") && header.contains("Department status"), header);
    }

    @Test
    void excelCellsAreTextAndFormulaLikeTextCannotRun() throws Exception {
        Data d = seed();
        ResponseEntity<?> res = controller.export(d.sem().getId(), null, null, null, null, null, null, null, false, null,
                "num,company,contact,department,slots", null, request("/api/coordinator/companies/listing/export.xlsx"),
                auth(d.mine()));
        assertEquals(200, res.getStatusCode().value());
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream((byte[]) res.getBody()))) {
            Sheet sh = wb.getSheetAt(0);
            boolean sawFormulaText = false;
            boolean sawPhone = false;
            for (var row : sh) {
                for (Cell c : row) {
                    assertNotEquals(CellType.FORMULA, c.getCellType());
                    if (c.getCellType() != CellType.STRING) continue;
                    String v = c.getStringCellValue();
                    if (v.equals("=SUM(A1:A3)")) {
                        sawFormulaText = true;
                        assertTrue(c.getCellStyle().getQuotePrefixed(), "formula-like text must be quote-prefixed");
                    }
                    if (v.equals("+63 917 123 4567")) {
                        sawPhone = true;
                        assertFalse(c.getCellStyle().getQuotePrefixed(), "phone numbers stay as they are");
                    }
                }
            }
            assertTrue(sawFormulaText);
            assertTrue(sawPhone);
        }
    }

    @Test
    void companyInformationCsvUsesTheSameRules() {
        Data d = seed();
        ResponseEntity<?> res = companyInfo.export(d.sem().getId(), null, null, null, null, null, "company:asc", null,
                "num,studentId,name,company,requiredHours", null, null,
                request("/api/coordinator/tracking/company-info/export.csv"), auth(d.mine()));
        assertEquals(200, res.getStatusCode().value());
        byte[] bytes = (byte[]) res.getBody();
        assertEquals((byte) 0xEF, bytes[0]);
        String csv = new String(bytes, 3, bytes.length - 3, StandardCharsets.UTF_8);
        String[] lines = csv.split("\r\n");
        assertEquals("#,Student ID,NAME,COMPANY NAME,Required hours", lines[0]);
        assertEquals(1 + 4, lines.length);                                 // 3 + 1 (Deployed at Completed)
        assertTrue(lines[1].endsWith(",486"), lines[1]);
        // Hindi kilalang field ng ayos: 400
        assertEquals(400, companyInfo.page(d.sem().getId(), null, null, null, null, null, "bogus", null, null, 0, 10,
                auth(d.mine())).getStatusCode().value());
    }

    @Test
    void safeTextRules() {
        assertTrue(com.iodev.practicum.service.excel.SafeText.risky("=1+1"));
        assertTrue(com.iodev.practicum.service.excel.SafeText.risky("+SUM(A1)"));
        assertTrue(com.iodev.practicum.service.excel.SafeText.risky("-2+3"));     // hindi numero ng telepono
        assertTrue(com.iodev.practicum.service.excel.SafeText.risky("@cmd"));
        assertTrue(com.iodev.practicum.service.excel.SafeText.risky("  =HYPERLINK(\"x\")"));
        assertTrue(com.iodev.practicum.service.excel.SafeText.risky("\tx"));
        assertFalse(com.iodev.practicum.service.excel.SafeText.risky("+63 917 123 4567"));
        assertFalse(com.iodev.practicum.service.excel.SafeText.risky("(075) 607-3580"));
        assertTrue(com.iodev.practicum.service.excel.SafeText.risky("-"));        // walang digit: hindi numero ng telepono
        assertFalse(com.iodev.practicum.service.excel.SafeText.risky("ABC Corp"));
        assertEquals("\"a,b\"", com.iodev.practicum.service.excel.CsvWriter.cell("a,b"));
        assertEquals("\"line\nbreak\"", com.iodev.practicum.service.excel.CsvWriter.cell("line\nbreak"));
        assertEquals("'=1+1", com.iodev.practicum.service.excel.CsvWriter.cell("=1+1"));
        assertEquals("\"'=A1,B1\"", com.iodev.practicum.service.excel.CsvWriter.cell("=A1,B1"));
        assertEquals("2026-02-10", com.iodev.practicum.service.excel.CsvWriter.cell(java.time.LocalDate.of(2026, 2, 10)));
        assertEquals("486", com.iodev.practicum.service.excel.CsvWriter.cell(new java.math.BigDecimal("486.00")));
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.controller.CompanyInfoController;
import com.iodev.practicum.model.*;
import com.iodev.practicum.service.CompanyInfoListService.Filter;
import com.iodev.practicum.service.CompanyInfoListService.Page;
import com.iodev.practicum.service.CompanyInfoListService.Row;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Batch 11: Company information (pahina, pagsasala, ayos, Excel) at saklaw ng coordinator. Totoong MySQL. */
@SpringBootTest
@Transactional
class CompanyInfoPageTest {

    @PersistenceContext private EntityManager em;
    @Autowired private CompanyInfoController controller;

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    private record Data(Semester sem, Coordinator mine, Coordinator theirs, Company alpha, Company beta,
                        Department alphaIt, Company theirCo) {}

    private Data seed(TestData t) {
        Semester sem = t.semester("Info " + t.tag);
        Coordinator mine = t.coordinator("inf");
        Coordinator theirs = t.coordinator("oth");
        Company alpha = t.company(mine, sem, "Alpha " + t.tag);
        Department alphaIt = t.department(alpha, "IT");
        Company beta = t.company(mine, sem, "Beta " + t.tag);
        Department betaNa = t.department(beta, "N/A");
        for (int i = 0; i < 12; i++) {
            Student s = t.student(mine, sem, String.format("A%02d-%s", i, t.tag), i % 4 == 0 ? "Completed" : "Deployed",
                    i % 3 == 0 ? betaNa : alphaIt);
            s.setLastname("Last" + (char) ('A' + (11 - i)));
            s.setSubjectCode(i % 2 == 0 ? "4A" : "4B");
            s.setStartTrainingDate("2026-02-" + String.format("%02d", i + 1));
        }
        t.student(mine, sem, "AS-" + t.tag, "Approved", alphaIt);    // assigned lang
        Company theirCo = t.company(theirs, sem, "Theirs " + t.tag);
        t.student(theirs, sem, "TH-" + t.tag, "Deployed", t.department(theirCo, "IT"));
        em.flush();
        return new Data(sem, mine, theirs, alpha, beta, alphaIt, theirCo);
    }

    private Page page(Data d, Long companyId, String section, String status, String sort, String dir, int p, int size) {
        ResponseEntity<?> res = controller.page(d.sem().getId(), null, companyId, null, section, status, sort, dir, null, p, size,
                auth(d.mine()));
        assertEquals(200, res.getStatusCode().value());
        return (Page) res.getBody();
    }

    @Test
    void pagingSortingAndFilters() {
        Data d = seed(new TestData(em));

        Page first = page(d, null, null, null, "name", "asc", 0, 10);
        assertEquals(12, first.total());               // Deployed + Completed lang; walang assigned o ng iba
        assertEquals(10, first.rows().size());
        assertEquals("LastA", first.rows().getFirst().lastname());
        // Lampas na page: ang huli ang ibinabalik (gaya ng registrations)
        Page clamp = page(d, null, null, null, "name", "asc", 9, 10);
        assertEquals(1, clamp.page());
        assertEquals(2, clamp.rows().size());

        assertEquals(1, page(d, null, null, "assigned", null, null, 0, 10).total());
        assertEquals(3, page(d, null, null, "completed", null, null, 0, 10).total());
        assertEquals(4, page(d, d.beta().getId(), null, null, null, null, 0, 10).total());
        assertEquals(6, page(d, null, "4A", null, null, null, 0, 10).total());

        Page started = page(d, null, null, null, "started", "desc", 0, 50);
        assertEquals("2026-02-12", started.rows().getFirst().startDate());
        Page byCompany = page(d, null, null, null, "company", "asc", 0, 50);
        assertTrue(byCompany.rows().getFirst().companyName().startsWith("Alpha"));

        // Mga pagpipilian: sariling company lang
        assertTrue(first.filters().companies().stream().noneMatch(o -> o.id().equals(d.theirCo().getId())));
    }

    @Test
    void anotherCoordinatorsCompanyCantBeUsedAsAFilter() {
        Data d = seed(new TestData(em));
        assertEquals(403, controller.page(d.sem().getId(), null, d.theirCo().getId(), null, null, null, null, null, null, 0, 10,
                auth(d.mine())).getStatusCode().value());
        assertEquals(403, controller.export(d.sem().getId(), null, d.theirCo().getId(), null, null, null, null, null, null,
                null, null, null, auth(d.mine())).getStatusCode().value());
        // Ang iba ay walang nakikitang student ko
        Page theirs = (Page) controller.page(d.sem().getId(), null, null, null, null, null, null, null, null, 0, 50,
                auth(d.theirs())).getBody();
        assertEquals(1, theirs.total());
    }

    @Test
    void excelHasTheVisibleColumnsInOrderAndOnlyMyRows() throws Exception {
        Data d = seed(new TestData(em));
        ResponseEntity<?> res = controller.export(d.sem().getId(), null, null, null, null, null, "name", "asc",
                "num,studentId,name,company,started,department", null, null, null, auth(d.mine()));
        assertEquals(200, res.getStatusCode().value());
        assertTrue(res.getHeaders().getFirst("Content-Disposition").contains("attachment"));

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream((byte[]) res.getBody()))) {
            Sheet sh = wb.getSheet("Company information");
            List<String> header = new ArrayList<>();
            sh.getRow(0).forEach(c -> header.add(c.getStringCellValue()));
            assertEquals(List.of("#", "Student ID", "NAME", "COMPANY NAME", "Date Started", "Department"), header);
            assertEquals(1, (int) sh.getRow(1).getCell(0).getNumericCellValue());
            assertEquals("LASTA, JUAN", sh.getRow(1).getCell(2).getStringCellValue());
            int rows = 0;
            for (int r = 1; r <= sh.getLastRowNum(); r++) {
                var row = sh.getRow(r);
                if (row == null || row.getCell(1) == null) continue;
                String id = row.getCell(1).getStringCellValue();
                assertFalse(id.startsWith("TH-"), "another coordinator's student leaked");
                rows++;
            }
            assertEquals(12, rows);
        }
        // Default na mga column (larawan ng listahan) kapag walang ibinigay
        assertEquals(CompanyInfoExportService.DEFAULT_COLUMNS, CompanyInfoExportService.columns(null));
        assertEquals(List.of("name"), CompanyInfoExportService.columns("name,bogus,name"));
    }

    @Test
    void companyNameIsTheCompanyOnly() {
        Row it = new Row(1L, "1", "A", "B", null, "4A", null, "Deployed", 1L, "Alpha", 1L, "IT", null, null, null,
                null, null, "department", null, null, null);
        Row na = new Row(1L, "1", "A", "B", null, "4A", null, "Deployed", 1L, "Beta", 1L, "N/A", null, null, null,
                null, null, "company", null, null, null);
        // Batch 18: COMPANY NAME ay ang company lang; ang Department ay sariling column
        assertEquals("Alpha", CompanyInfoExportService.companyName(it));
        assertEquals("Beta", CompanyInfoExportService.companyName(na));
        assertNotNull(new Filter(null, null, null, null, null, null, null));
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.service.AnalyticsService.Scope;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Excel ng Analytics at "Backup my data": tamang mga sheet at header, totoong petsa, bilang ng rows = bilang sa SQL,
 * at walang datos ng ibang coordinator o lihim (password, contact details). Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class AnalyticsExportTest {

    // Batch 19: inalis ang sheet na "Applications" (wala nang pag-apply ng student)
    static final List<String> SHEETS = List.of("Summary", "Students", "Requirements", "DTR", "Weekly reports",
            "Evaluations", "Evaluation criteria", "Companies", "Company history");

    @PersistenceContext private EntityManager em;
    @Autowired private AnalyticsExportService export;
    @Autowired private AnalyticsService analytics;
    @Autowired private PlacementService placement;

    private TestData t;
    private Coordinator a, b;
    private Semester sem, sem2;
    private Student a1;

    @BeforeEach
    void seed() {
        t = new TestData(em);
        sem = t.semester("First Semester, 2999-3000 " + t.tag);
        sem2 = t.semester("Second Semester, 2999-3000 " + t.tag);
        a = t.coordinator("exp-a");
        b = t.coordinator("exp-b");
        Department deptA = t.department(t.company(a, sem, "Alpha " + t.tag), "IT");
        Department deptA2 = t.department(t.company(a, sem2, "Alpha " + t.tag), "IT");
        Department deptB = t.department(t.company(b, sem, "Bravo " + t.tag), "IT");
        a1 = t.student(a, sem, "A1-" + t.tag, "Approved", null);
        t.student(a, sem, "A2-" + t.tag, "For Approval", null);
        t.student(a, sem2, "A3-" + t.tag, "Deployed", deptA2);
        t.student(b, sem, "B1-" + t.tag, "Deployed", deptB);
        em.flush();
        placement.assign(a, a1, deptA.getId(), PlacementHistory.ASSIGN, "First placement");
        a1.setStatus("Deployed");

        DocumentRequirement req = new DocumentRequirement();
        req.setCoordinator(a);
        req.setSemester(sem);
        req.setTitle("Resume " + t.tag);
        req.setType("pre");
        req.setIsArchived(false);
        req.setDueDate(java.sql.Timestamp.valueOf(LocalDateTime.now().minusDays(1)));
        em.persist(req);
        t.registration(a, sem, StudentRegistration.EMAIL_PENDING);
        t.registration(b, sem, StudentRegistration.EMAIL_PENDING);
        em.flush();
    }

    private Workbook workbook(Scope sc) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        export.writeWorkbook(sc, "Coordinator exp-a", out);
        return new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()));
    }

    @Test
    void workbookHasRawRowsOfMyStudentsOnly() throws Exception {
        Scope all = analytics.scope(a.getId(), "all", null, null, null, null);
        try (Workbook wb = workbook(all)) {
            List<String> names = new ArrayList<>();
            for (Sheet s : wb) names.add(s.getSheetName());
            assertEquals(SHEETS, names);

            Sheet students = wb.getSheet("Students");
            assertEquals(analytics.overview(all).kpis().students(), students.getLastRowNum()); // header + rows
            assertEquals("Student ID", students.getRow(0).getCell(2).getStringCellValue());
            assertTrue(wb.getFontAt(students.getRow(0).getCell(0).getCellStyle().getFontIndex()).getBold(), "bold header");
            assertEquals(1, students.getPaneInformation().getHorizontalSplitPosition());

            // 2 sa sem: Requirements ay para sa a1 at a2 (pre-deployment), parehong "Missing" (lampas na ang due date)
            Sheet req = wb.getSheet("Requirements");
            assertEquals(2, req.getLastRowNum());
            assertEquals("Missing", req.getRow(1).getCell(10).getStringCellValue());
            Cell due = req.getRow(1).getCell(6);
            assertEquals(CellType.NUMERIC, due.getCellType());
            assertTrue(DateUtil.isCellDateFormatted(due), "dates are real Excel dates");

            Sheet history = wb.getSheet("Company history");
            assertTrue(history.getLastRowNum() >= 1);
            assertEquals("First placement", text(history, "Reason"));

            // Batch 16: wala na ang Registrations sheet; may Account status sa Summary at Subject code sa Students
            assertTrue(dump(wb).contains("Account status"));
            assertEquals("Subject code", students.getRow(0).getCell(7).getStringCellValue());

            String everything = dump(wb);
            assertFalse(everything.contains("B1-" + t.tag), "another coordinator's student must not appear");
            assertFalse(everything.contains("Bravo " + t.tag));
            assertFalse(everything.contains("secret-hash"), "no password hash");
            assertFalse(everything.contains("temp-" + t.tag), "no temporary password");
            assertFalse(everything.contains("registration-hash"), "no registration password hash");
            assertFalse(everything.contains("09171234567"), "no contact number");
            assertFalse(everything.contains("Home address"), "no home address");
            for (Sheet s : wb) {
                if (s.getSheetName().equals("Summary")) continue;
                for (Cell c : s.getRow(0)) {
                    String h = c.getStringCellValue().toLowerCase(Locale.ROOT);
                    assertFalse(h.contains("password") || h.contains("token") || h.contains("otp")
                            || h.contains("contact") || (h.contains("address") && !s.getSheetName().equals("Companies")) || (h.contains("birth") && !h.equals("sex at birth"))
                            || h.contains("parent") || h.contains("guardian") || h.contains("path"), "column " + h);
                }
            }
            assertTrue(everything.contains("Contact details"), "summary says contact details are not included");
        }
    }

    @Test
    void scopeAndFiltersApplyToTheExport() throws Exception {
        Scope one = analytics.scope(a.getId(), "semester", null, sem2.getId(), null, null);
        try (Workbook wb = workbook(one)) {
            assertEquals(1, wb.getSheet("Students").getLastRowNum());
        }
        // Ang company id ng iba: walang student
        Scope leak = analytics.scope(b.getId(), "all", null, null, null, a1.getDepartment().getCompany().getId());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        export.writeWorkbook(leak, "Coordinator exp-b", out);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            assertEquals(0, wb.getSheet("Students").getLastRowNum());
            assertFalse(dump(wb).contains("A1-" + t.tag));
        }
    }

    @Test
    void backupZipHasTheWorkbookFileListAndReadme() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        export.writeBackup(analytics.scope(a.getId(), "all", null, null, null, null), "Coordinator exp-a", out);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) entries.put(e.getName(), zip.readAllBytes());
        }
        assertEquals(List.of("analytics-all-time.xlsx", "files.csv", "README.txt"), new ArrayList<>(entries.keySet()));
        String csv = new String(entries.get("files.csv"), StandardCharsets.UTF_8);
        assertTrue(csv.contains("File name"));
        assertFalse(csv.contains("x/file"), "no storage path");
        String readme = new String(entries.get("README.txt"), StandardCharsets.UTF_8);
        assertTrue(readme.contains("not a database backup"));
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(entries.get("analytics-all-time.xlsx")))) {
            assertEquals(SHEETS.size(), wb.getNumberOfSheets());
        }
    }

    @Test
    void csvValuesAreEscapedAndFormulaSafe() {
        assertEquals("\"a,b\"", AnalyticsExportService.csv("a,b"));
        assertEquals("'=1+1", AnalyticsExportService.csv("=1+1"));
        assertEquals("", AnalyticsExportService.csv(null));
    }

    private static String text(Sheet sheet, String header) {
        Row h = sheet.getRow(0);
        for (Cell c : h) {
            if (header.equals(c.getStringCellValue())) {
                Cell v = sheet.getRow(1).getCell(c.getColumnIndex());
                return v == null ? null : v.getStringCellValue();
            }
        }
        return null;
    }

    private static String dump(Workbook wb) {
        StringBuilder b = new StringBuilder();
        DataFormatter f = new DataFormatter();
        for (Sheet s : wb) for (Row r : s) for (Cell c : r) b.append(f.formatCellValue(c)).append('|');
        return b.toString();
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.service.StudentImportService.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * "Gender" → "Sex at birth" (label lang; ang field, column at JSON key ay "gender" pa rin). Ang mga lumang file na
 * "Gender" o "Sex" ay tinatanggap pa rin. Gawa-gawang datos, naka-rollback.
 */
@SpringBootTest
@Transactional
class SexAtBirthLabelTest {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentImportService imports;
    @Autowired private StudentProfileService profiles;
    @Autowired private StudentListExportService listExport;
    @Autowired private AnalyticsService analytics;
    @Autowired private AnalyticsExportService analyticsExport;

    /** Ang halaga ng sex at birth ng bawat row ayon sa mapping ng file (gaya ng ginagawa ng UI) */
    private List<String> valuesOf(String header) {
        String csv = "Student ID,Last name,First name," + header + ",Course\r\n"
                + "2099-77001,ABAD,LORENZO,M,BSIT\r\n2099-77002,NAVARRO,BEA,Female,BSIT\r\n";
        ReadResult read = imports.read("class.csv", csv.getBytes(StandardCharsets.UTF_8));
        Integer col = read.mapping().get("gender");
        assertNotNull(col, "the header \"" + header + "\" maps to the sex at birth column");
        assertFalse(read.unmatched().contains(header));
        assertFalse(read.needsMapping(), "no manual mapping is needed for \"" + header + "\"");
        return read.rows().stream().map(r -> r.cells().get(col)).toList();
    }

    @Test
    void newAndOldHeadersImportTheSame() {
        List<String> now = valuesOf("Sex at birth");
        assertEquals(List.of("M", "Female"), now);
        for (String old : List.of("Gender", "Sex", "GENDER", "SEX", "Sex at Birth", "SEX AT BIRTH", "sex_at_birth")) {
            assertEquals(now, valuesOf(old), "header \"" + old + "\" still works");
        }
    }

    @Test
    void templateSaysSexAtBirthAndReadsBack() {
        assertTrue(StudentImportService.TEMPLATE_HEADERS.contains("Sex at birth"));
        assertFalse(StudentImportService.TEMPLATE_HEADERS.stream().anyMatch(h -> h.equalsIgnoreCase("gender")));
        String template = String.join(",", StudentImportService.TEMPLATE_HEADERS) + "\r\n"
                + String.join(",", StudentImportService.TEMPLATE_SAMPLE.stream().map(v -> v.replace(",", " ")).toList()) + "\r\n";
        ReadResult back = imports.read("template.csv", template.getBytes(StandardCharsets.UTF_8));
        assertEquals(StudentImportService.FIELDS.indexOf("gender"), back.mapping().get("gender"));
    }

    @Test
    void messagesAndHistorySaySexAtBirth() {
        assertEquals("Sex at birth", StudentProfileService.labelOf("gender"));
        ActionException missing = assertThrows(ActionException.class, () -> profiles.validGender(" "));
        assertEquals("Sex at birth is required.", missing.getMessage());
        ActionException wrong = assertThrows(ActionException.class, () -> profiles.validGender("X"));
        assertEquals("Sex at birth must be Male or Female.", wrong.getMessage());
        // Ang mga halaga ay hindi nagbago
        assertEquals("Male", profiles.validGender("m"));
        assertEquals("Female", profiles.validGender("FEMALE"));
    }

    @Test
    void exportHeadersSaySexAtBirth() throws Exception {
        List<String> headers = StudentListExportService.headers(StudentListExportService.allColumns());
        assertTrue(headers.contains("Sex at birth"), String.valueOf(headers));
        assertFalse(headers.contains("Gender"));
        ByteArrayOutputStream csv = new ByteArrayOutputStream();
        listExport.writeCsv(List.of(), List.of("studentNumber", "gender"), csv);
        assertTrue(csv.toString(StandardCharsets.UTF_8).contains("Sex at birth"));

        TestData t = new TestData(em);
        Semester sem = t.semester("SAB " + t.tag);
        Coordinator c = t.coordinator("sabx");
        t.student(c, sem, "SAB-" + t.tag, "Approved", null);
        em.flush();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        analyticsExport.writeWorkbook(analytics.scope(c.getId(), "semester", null, sem.getId(), null, null), "Coordinator sab", bytes);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray()))) {
            DataFormatter f = new DataFormatter();
            List<String> head = new ArrayList<>();
            for (Cell cell : wb.getSheet("Students").getRow(0)) head.add(f.formatCellValue(cell));
            assertTrue(head.contains("Sex at birth"), String.valueOf(head));
            assertFalse(head.contains("Sex"));
            assertFalse(head.contains("Gender"));
        }
    }
}

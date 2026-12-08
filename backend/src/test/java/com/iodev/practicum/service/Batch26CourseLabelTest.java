package com.iodev.practicum.service;

import com.iodev.practicum.controller.StudentBulkController;
import com.iodev.practicum.controller.StudentProfileController;
import com.iodev.practicum.dto.StudentManagementDtos;
import com.iodev.practicum.model.*;
import com.iodev.practicum.service.StudentImportService.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 26: "Course code" → "Course" (label lang). Ang mga lumang file na "Course code" ay tinatanggap pa rin; ang
 * Account history ng sariling pagbabago ng course ay hindi na nakadepende sa label. Gawa-gawang datos, naka-rollback.
 */
@SpringBootTest
@Transactional
class Batch26CourseLabelTest {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentImportService imports;
    @Autowired private StudentProfileController profile;
    @Autowired private StudentBulkController bulk;
    @Autowired private StudentListExportService listExport;
    @Autowired private AnalyticsService analytics;
    @Autowired private AnalyticsExportService analyticsExport;

    private static Authentication as(String email) {
        return new UsernamePasswordAuthenticationToken(email, null, List.of());
    }

    /** Ang course ng bawat row ayon sa mapping ng file (gaya ng ginagawa ng UI) */
    private List<String> coursesOf(String header) {
        String csv = "Student ID,Last name,First name,Gender," + header + "\r\n"
                + "2099-26001,ABAD,LORENZO,M,bsit\r\n2099-26002,NAVARRO,BEA,F,BSCS\r\n";
        ReadResult read = imports.read("class.csv", csv.getBytes(StandardCharsets.UTF_8));
        Integer col = read.mapping().get("course");
        assertNotNull(col, "the header \"" + header + "\" maps to the course column");
        assertFalse(read.unmatched().contains(header));
        return read.rows().stream().map(r -> r.cells().get(col)).toList();
    }

    @Test
    void oldAndNewCourseHeadersImportTheSame() {
        List<String> now = coursesOf("Course");
        assertEquals(List.of("bsit", "BSCS"), now);
        for (String old : List.of("Course code", "COURSE CODE", "course_code", "Course-Code", " course  code ")) {
            assertEquals(now, coursesOf(old), "old header \"" + old + "\" still works");
        }

        // Ang template mula ngayon ay "Course", at ang template mismo ay nababasa pabalik
        assertTrue(StudentImportService.TEMPLATE_HEADERS.contains("Course"));
        assertFalse(StudentImportService.TEMPLATE_HEADERS.stream().anyMatch(h -> h.toLowerCase().contains("course code")));
        String template = String.join(",", StudentImportService.TEMPLATE_HEADERS) + "\r\n"
                + String.join(",", StudentImportService.TEMPLATE_SAMPLE.stream().map(v -> v.replace(",", " ")).toList()) + "\r\n";
        ReadResult back = imports.read("template.csv", template.getBytes(StandardCharsets.UTF_8));
        assertEquals(StudentImportService.FIELDS.indexOf("course"), back.mapping().get("course"));
    }

    @Test
    void exportHeadersSayCourse() throws Exception {
        assertTrue(StudentListExportService.headers(StudentListExportService.allColumns()).contains("Course"));
        assertFalse(StudentListExportService.headers(StudentListExportService.allColumns()).contains("Course code"));
        ByteArrayOutputStream csv = new ByteArrayOutputStream();
        listExport.writeCsv(List.of(), List.of("studentNumber", "course"), csv);
        assertTrue(csv.toString(StandardCharsets.UTF_8).contains("Course"));
        assertFalse(csv.toString(StandardCharsets.UTF_8).contains("Course code"));

        TestData t = new TestData(em);
        Semester sem = t.semester("B26 " + t.tag);
        Coordinator c = t.coordinator("b26x");
        t.student(c, sem, "26X-" + t.tag, "Approved", null);
        em.flush();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        analyticsExport.writeWorkbook(analytics.scope(c.getId(), "semester", null, sem.getId(), null, null), "Coordinator b26", bytes);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray()))) {
            DataFormatter f = new DataFormatter();
            List<String> head = new ArrayList<>();
            for (Cell cell : wb.getSheet("Students").getRow(0)) head.add(f.formatCellValue(cell));
            assertTrue(head.contains("Course"), String.valueOf(head));
            assertFalse(head.contains("Course code"));
            List<String> scope = new ArrayList<>();
            for (Row r : wb.getSheet("Summary")) for (Cell cell : r) scope.add(f.formatCellValue(cell));
            assertTrue(scope.contains("Course filter"), String.valueOf(scope));
            assertTrue(scope.contains("All courses"));
            assertFalse(scope.stream().anyMatch(v -> v.toLowerCase().contains("course code")));
        }
    }

    @Test
    void ownCourseChangeIsStillInTheAccountHistory() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B26s " + t.tag);
        Coordinator c = t.coordinator("b26s");
        Student s = t.student(c, sem, "26S-" + t.tag, "Approved", null);
        em.flush();
        Authentication a = as(s.getEmail());

        // Ibang field lang: walang course event
        // Batch 29: ang student ay hindi na nagta-type ng buong address, kaya ibang field ang ginagamit dito
        assertEquals(200, profile.updateProfile(Map.of("guardian", "Demo Guardian"), a).getStatusCode().value());
        assertEquals(0, courseEvents(s).size());

        String old = s.getSubjectCode();
        ResponseEntity<?> ok = profile.updateProfile(Map.of("course", "bscs", "guardian", "Demo Guardian 2"), a);
        assertEquals(200, ok.getStatusCode().value(), String.valueOf(ok.getBody()));
        em.flush();
        assertEquals(List.of((old == null || old.isEmpty() ? "—" : old) + " → BSCS"), courseEvents(s));

        // Parehong value: walang bagong event
        assertEquals(200, profile.updateProfile(Map.of("course", "BSCS"), a).getStatusCode().value());
        em.flush();
        assertEquals(1, courseEvents(s).size());

        // Ang mensahe ng mali ay "Course", hindi "Course code"
        ResponseEntity<?> bad = profile.updateProfile(Map.of("course", "BS*IT"), a);
        assertEquals(400, bad.getStatusCode().value());
        assertTrue(String.valueOf(bad.getBody()).contains("Course can only have"), String.valueOf(bad.getBody()));
        assertFalse(String.valueOf(bad.getBody()).contains("Course code"));
        assertEquals("Course", StudentProfileService.labelOf("course"));
    }

    @Test
    void bulkHistoryAndMessagesSayCourse() {
        TestData t = new TestData(em);
        Semester sem = t.semester("B26b " + t.tag);
        Coordinator c = t.coordinator("b26b");
        Student s = t.student(c, sem, "26B-" + t.tag, "For Approval", null);
        em.flush();
        Authentication a = as(c.getUser().getEmail());

        ResponseEntity<?> res = bulk.bulk("fields", new StudentManagementDtos.BulkRequest(List.of(s.getId()), null, "bsit", null, "4th Year"), a);
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        em.flush();
        Object detail = em.createQuery("select e.detail from StudentAccountEvent e where e.studentId = :id and e.type = :t")
                .setParameter("id", s.getId()).setParameter("t", StudentAccountEvent.EDITED).getSingleResult();
        assertEquals("course, year", detail);

        ResponseEntity<?> empty = bulk.bulk("fields", new StudentManagementDtos.BulkRequest(List.of(s.getId()), null, null, null, null), a);
        assertEquals("Enter a course, subject code or year to change.", String.valueOf(empty.getBody()));
    }

    private List<String> courseEvents(Student s) {
        return em.createQuery("select e.detail from StudentAccountEvent e where e.studentId = :id and e.type = :t order by e.id", String.class)
                .setParameter("id", s.getId()).setParameter("t", StudentAccountEvent.COURSE_CODE_CHANGED).getResultList();
    }
}

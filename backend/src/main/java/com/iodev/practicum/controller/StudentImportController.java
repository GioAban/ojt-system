package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.StudentImportService;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Batch 16: import ng listahan ng klase. Ang coordinator ay galing sa JWT (walang paraan para mag-import sa iba),
 * at ang mga na-import ay karaniwang student ng coordinator na iyon (kaya sakop ng lahat ng owns() na pagsusuri).
 */
@RestController
@RequestMapping("/api/coordinator/student-management/import")
public class StudentImportController {

    static final String TOO_MANY = "You've imported a lot in a short time. Please wait a few minutes and try again.";
    private static final long WINDOW_MS = 10 * 60_000;

    @Autowired private CoordinatorRepository coordinators;
    @Autowired private StudentImportService imports;
    @Autowired private RateLimiter limiter;

    @GetMapping("/template.xlsx")
    public ResponseEntity<byte[]> templateXlsx() throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Students");
            DataFormat df = wb.createDataFormat();
            Font bold = wb.createFont();
            bold.setBold(true);
            CellStyle header = wb.createCellStyle();
            header.setFont(bold);
            header.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            // Lahat bilang Text: hindi gagawing petsa o numero ng Excel (2021-00123, C223-C224, 0917...)
            CellStyle text = wb.createCellStyle();
            text.setDataFormat(df.getFormat("@"));
            Row h = sheet.createRow(0);
            Row sample = sheet.createRow(1);
            for (int i = 0; i < StudentImportService.TEMPLATE_HEADERS.size(); i++) {
                Cell c = h.createCell(i);
                c.setCellValue(StudentImportService.TEMPLATE_HEADERS.get(i));
                c.setCellStyle(header);
                Cell s = sample.createCell(i);
                s.setCellValue(StudentImportService.TEMPLATE_SAMPLE.get(i));
                s.setCellStyle(text);
                sheet.setDefaultColumnStyle(i, text);
                sheet.setColumnWidth(i, Math.max(14, StudentImportService.TEMPLATE_HEADERS.get(i).length() + 4) * 256);
            }
            sheet.createFreezePane(0, 1);
            wb.write(out);
            return file(out.toByteArray(), "student-import-template.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        }
    }

    @GetMapping("/template.csv")
    public ResponseEntity<byte[]> templateCsv() {
        String csv = "﻿" + String.join(",", StudentImportService.TEMPLATE_HEADERS) + "\r\n"
                + String.join(",", StudentImportService.TEMPLATE_SAMPLE) + "\r\n";
        return file(csv.getBytes(StandardCharsets.UTF_8), "student-import-template.csv", "text/csv; charset=utf-8");
    }

    @PostMapping(value = "/read", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> read(@RequestParam("file") MultipartFile file, Authentication auth) throws IOException {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        if (!limiter.allow("import-read:" + c.getId(), 20, WINDOW_MS)) return ResponseEntity.status(429).body(TOO_MANY);
        if (file == null || file.isEmpty()) return ResponseEntity.badRequest().body("Choose a file first.");
        if (file.getSize() > StudentImportService.MAX_BYTES) {
            return ResponseEntity.badRequest().body(String.format(java.util.Locale.ROOT,
                    "This file is %.1f MB. The limit is 2 MB. Save it as .xlsx or .csv with only the student columns.",
                    file.getSize() / (1024.0 * 1024.0)));
        }
        try {
            return ResponseEntity.ok(imports.read(file.getOriginalFilename(), file.getBytes()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PostMapping("/check")
    @Transactional(readOnly = true)
    public ResponseEntity<?> check(@RequestBody StudentImportService.CheckRequest r, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        if (!limiter.allow("import-check:" + c.getId(), 60, WINDOW_MS)) return ResponseEntity.status(429).body(TOO_MANY);
        try {
            return ResponseEntity.ok(imports.check(c, r));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PostMapping("/commit")
    public ResponseEntity<?> commit(@RequestBody StudentImportService.CommitRequest r, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        if (!limiter.allow("import-commit:" + c.getId(), 30, WINDOW_MS)) return ResponseEntity.status(429).body(TOO_MANY);
        try {
            return ResponseEntity.ok(imports.commit(c, r));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    private static ResponseEntity<byte[]> file(byte[] body, String name, String type) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.parseMediaType(type))
                .body(body);
    }

    private Coordinator current(Authentication auth) {
        return coordinators.findByUserEmail(auth.getName()).orElse(null);
    }

    private static ResponseEntity<?> noProfile() {
        return ResponseEntity.status(403).body("Coordinator profile not found.");
    }
}

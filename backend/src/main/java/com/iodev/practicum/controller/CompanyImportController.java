package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.CompanyImportRules;
import com.iodev.practicum.service.CompanyImportService;
import com.iodev.practicum.service.RateLimiter;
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
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Batch 35: import ng listahan ng company (Host Training Estab.). Ang coordinator ay galing sa JWT; ang mga company ay
 * sa kanya at sa piniling semester. Ang file ay binabasa sa memory lang (hindi sine-save).
 */
@RestController
@RequestMapping("/api/coordinator/companies/import")
public class CompanyImportController {

    static final String TOO_MANY = "You've imported a lot in a short time. Please wait a few minutes and try again.";
    private static final long WINDOW_MS = 10 * 60_000;

    @Autowired private CoordinatorRepository coordinators;
    @Autowired private CompanyImportService imports;
    @Autowired private RateLimiter limiter;

    @GetMapping("/template.xlsx")
    public ResponseEntity<byte[]> templateXlsx() throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Companies");
            DataFormat df = wb.createDataFormat();
            Font bold = wb.createFont();
            bold.setBold(true);
            CellStyle header = wb.createCellStyle();
            header.setFont(bold);
            header.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            // Lahat bilang Text: hindi gagawing numero o petsa ng Excel ang mga contact number
            CellStyle text = wb.createCellStyle();
            text.setDataFormat(df.getFormat("@"));
            Row h = sheet.createRow(0);
            Row sample = sheet.createRow(1);
            for (int i = 0; i < CompanyImportRules.TEMPLATE_HEADERS.size(); i++) {
                Cell c = h.createCell(i);
                c.setCellValue(CompanyImportRules.TEMPLATE_HEADERS.get(i));
                c.setCellStyle(header);
                Cell s = sample.createCell(i);
                s.setCellValue(CompanyImportRules.TEMPLATE_SAMPLE.get(i));
                s.setCellStyle(text);
                sheet.setDefaultColumnStyle(i, text);
                sheet.setColumnWidth(i, Math.max(16, CompanyImportRules.TEMPLATE_HEADERS.get(i).length() + 4) * 256);
            }
            sheet.createFreezePane(0, 1);
            wb.write(out);
            return file(out.toByteArray(), "company-import-template.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        }
    }

    @GetMapping("/template.csv")
    public ResponseEntity<byte[]> templateCsv() {
        String csv = "\uFEFF" + csvLine(CompanyImportRules.TEMPLATE_HEADERS) + "\r\n"
                + csvLine(CompanyImportRules.TEMPLATE_SAMPLE) + "\r\n";
        return file(csv.getBytes(StandardCharsets.UTF_8), "company-import-template.csv", "text/csv; charset=utf-8");
    }

    private static String csvLine(java.util.List<String> cells) {
        StringBuilder sb = new StringBuilder();
        for (String c : cells) {
            if (sb.length() > 0) sb.append(',');
            sb.append(c.contains(",") || c.contains("\"") ? "\"" + c.replace("\"", "\"\"") + "\"" : c);
        }
        return sb.toString();
    }

    /** @param mapping kapag pinili ng coordinator ang mga column: "name:0,address:2,…" */
    @PostMapping(value = "/read", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional(readOnly = true)
    public ResponseEntity<?> read(@RequestParam("file") MultipartFile file, @RequestParam Long semesterId,
                                  @RequestParam(required = false) String mapping, Authentication auth) throws IOException {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        if (!limiter.allow("company-import-read:" + c.getId(), 20, WINDOW_MS)) return ResponseEntity.status(429).body(TOO_MANY);
        if (file == null || file.isEmpty()) return ResponseEntity.badRequest().body("Choose a file first.");
        if (file.getSize() > CompanyImportRules.MAX_BYTES) {
            return ResponseEntity.badRequest().body(String.format(Locale.ROOT,
                    "This file is %.1f MB. The limit is 2 MB. Save it as .xlsx or .csv with only the company columns.",
                    file.getSize() / (1024.0 * 1024.0)));
        }
        try {
            return ResponseEntity.ok(imports.read(c, semesterId, file.getOriginalFilename(), file.getBytes(), parseMapping(mapping)));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PostMapping("/commit")
    public ResponseEntity<?> commit(@RequestBody CompanyImportService.CommitRequest r, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        if (!limiter.allow("company-import-commit:" + c.getId(), 30, WINDOW_MS)) return ResponseEntity.status(429).body(TOO_MANY);
        try {
            return ResponseEntity.ok(imports.commit(c, r));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    static Map<String, Integer> parseMapping(String raw) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) return out;
        for (String part : raw.split(",")) {
            String[] kv = part.split(":", 2);
            if (kv.length != 2) continue;
            try {
                out.put(kv[0].trim(), Integer.parseInt(kv[1].trim()));
            } catch (NumberFormatException ignored) {
                // hindi pinapansin ang maling bahagi
            }
        }
        return out;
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

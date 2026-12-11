package com.iodev.practicum.controller;

import com.iodev.practicum.dto.CompanyManagementDtos.CompaniesResponse;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.SemesterRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.AnalyticsExportService;
import com.iodev.practicum.service.CompanyListingService;
import com.iodev.practicum.service.MoaStatus;
import com.iodev.practicum.service.CompanyListingService.Row;
import com.iodev.practicum.service.PreparedChange;
import com.iodev.practicum.service.excel.CsvWriter;
import com.iodev.practicum.service.excel.XlsxSheets;
import org.apache.commons.io.output.CloseShieldOutputStream;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Batch 13: Companies → "Company & department list" sa server: pagsasala, ayos (whitelist), pangkat, pahina,
 * pagbabago ng isang cell, at export (Excel at CSV) ng lahat ng tumutugma. Sariling company lang ng coordinator.
 */
@RestController
@RequestMapping("/api/coordinator/companies/listing")
public class CompanyListingController {

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private SemesterRepository semesterRepository;
    @Autowired private CompanyManagementController companies;
    @Autowired private CompanyListingService service;
    @Autowired private com.iodev.practicum.service.SkillService skillService;

    // ---------------------------------------------------------------------
    // Listahan
    // ---------------------------------------------------------------------

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> list(@RequestParam Long semesterId,
                                  @RequestParam(required = false) String q,
                                  @RequestParam(required = false) String status,
                                  @RequestParam(required = false) Long natureId,
                                  @RequestParam(required = false) String approval,
                                  @RequestParam(required = false) String slots,
                                  @RequestParam(required = false) List<String> sort,
                                  @RequestParam(required = false) String group,
                                  @RequestParam(defaultValue = "false") boolean duplicates,
                                  @RequestParam(required = false) String moa,
                                  @RequestParam(defaultValue = "1") int page,
                                  @RequestParam(defaultValue = "20") int size,
                                  Authentication authentication) {
        ResponseEntity<?> source = companies.list(semesterId, authentication);
        if (!(source.getBody() instanceof CompaniesResponse data)) return source;
        try {
            return ResponseEntity.ok(service.page(data.companies(), data.natures(),
                    filter(q, status, natureId, approval, slots, sort, group, duplicates, moa, authentication),
                    page, size));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    // ---------------------------------------------------------------------
    // Isang cell
    // ---------------------------------------------------------------------

    /**
     * { target: "company" | "companySupervisor" | "department", id, field, value, previous? }.
     * Kapag may "previous" at iba na ang nasa system: 409 { code: "STALE", current }.
     */
    @PatchMapping("/cell")
    @Transactional
    public ResponseEntity<?> cell(@RequestBody(required = false) Map<String, Object> body, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        if (body == null) return ResponseEntity.badRequest().body("Nothing to change.");
        String target = str(body.get("target"));
        String field = str(body.get("field"));
        String value = body.get("value") == null ? "" : String.valueOf(body.get("value"));
        Long id = body.get("id") instanceof Number n ? n.longValue() : null;
        if (id == null) return ResponseEntity.badRequest().body("Missing id.");

        Object entity;
        PreparedChange change;
        try {
            switch (target) {
                case "company", "companySupervisor" -> {
                    Company c = companyRepository.findById(id).orElse(null);
                    if (c == null || c.isHiddenRequest()) return ResponseEntity.notFound().build();
                    if (!c.getCoordinator().getId().equals(coordinator.getId())) {
                        return ResponseEntity.status(403).body("You can only edit your own companies.");
                    }
                    boolean company = target.equals("company");
                    if (!(company ? CompanyListingService.COMPANY_FIELDS : CompanyListingService.COMPANY_SUPERVISOR_FIELDS)
                            .contains(field)) {
                        return ResponseEntity.badRequest().body("That field can't be edited here.");
                    }
                    entity = c;
                    checkPrevious(body, target, c, field);
                    change = company ? service.checkCompany(c, field, value) : service.checkCompanySupervisor(c, field, value);
                }
                case "department" -> {
                    Department d = departmentRepository.findById(id).orElse(null);
                    if (d == null || d.getCompany().isHiddenRequest()) return ResponseEntity.notFound().build();
                    if (!d.getCompany().getCoordinator().getId().equals(coordinator.getId())) {
                        return ResponseEntity.status(403).body("You can only edit your own departments.");
                    }
                    if (!CompanyListingService.DEPARTMENT_FIELDS.contains(field)) {
                        return ResponseEntity.badRequest().body("That field can't be edited here.");
                    }
                    entity = d;
                    checkPrevious(body, target, d, field);
                    change = service.checkDepartment(d, field, value);
                }
                default -> {
                    return ResponseEntity.badRequest().body("Unknown target.");
                }
            }
            change.run();
        } catch (ActionException e) {
            return e.toResponse();
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("value", CompanyListingService.current(target, entity, field));
        out.put("affected", change.affected());
        return ResponseEntity.ok(out);
    }

    /** Batch 14: { companyId, skills: [...], previous: [...] } → { skills, affected } */
    public record SkillsBody(Long companyId, List<String> skills, List<String> previous) {}

    /**
     * Batch 14: lahat ng skills ng isang company (pang-buong company, hindi bawat department). Ang "previous" ay ang
     * nakita ng user; kapag iba na sa system (ayon sa key, anumang ayos): 409 { code: "STALE", current: [...] }.
     */
    @PutMapping("/skills")
    @Transactional
    public ResponseEntity<?> skills(@RequestBody(required = false) SkillsBody body, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        if (body == null || body.companyId() == null) return ResponseEntity.badRequest().body("Missing company.");
        Company c = companyRepository.findById(body.companyId()).orElse(null);
        if (c == null || c.isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!c.getCoordinator().getId().equals(coordinator.getId())) {
            return ResponseEntity.status(403).body("You can only edit your own companies.");
        }
        if (Boolean.TRUE.equals(c.getIsArchived())) {
            return ResponseEntity.status(409).body("Restore the company first.");
        }
        List<String> current = skillService.companySkillNames(c.getId());
        if (body.previous() != null && !sameSkills(current, body.previous())) {
            Map<String, Object> stale = new LinkedHashMap<>();
            stale.put("code", "STALE");
            stale.put("message", "Someone else changed the skills of this company.");
            stale.put("current", current);
            return ResponseEntity.status(409).body(stale);
        }
        List<String> wanted = body.skills() == null ? List.of() : body.skills();
        String problem = skillService.companyProblem(wanted, current.size());
        if (problem != null) return ResponseEntity.badRequest().body(problem);
        skillService.setCompanySkills(c, wanted);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("skills", skillService.companySkillNames(c.getId()));
        out.put("affected", service.companyStudents(c));
        return ResponseEntity.ok(out);
    }

    static boolean sameSkills(List<String> a, List<String> b) {
        java.util.Set<String> x = new java.util.HashSet<>();
        java.util.Set<String> y = new java.util.HashSet<>();
        a.forEach(v -> { String k = com.iodev.practicum.service.SkillService.normalize(v); if (!k.isEmpty()) x.add(k); });
        b.forEach(v -> { String k = com.iodev.practicum.service.SkillService.normalize(v); if (!k.isEmpty()) y.add(k); });
        return x.equals(y);
    }

    /** Batch 14: ang MOA filter, ang petsa ngayon (Asia/Manila) at ang setting ng coordinator */
    private CompanyListingService.Filter filter(String q, String status, Long natureId, String approval, String slots,
                                                List<String> sort, String group, boolean duplicates, String moa,
                                                Authentication authentication) {
        Coordinator c = current(authentication);
        int warn = c == null ? MoaStatus.DEFAULT_WARNING_DAYS : c.getMoaWarningDays();
        return new CompanyListingService.Filter(q, status, natureId, approval, slots, sort, group, duplicates,
                moa, MoaStatus.today(), warn);
    }

    private static void checkPrevious(Map<String, Object> body, String target, Object entity, String field) {
        if (!body.containsKey("previous")) return;
        String seen = body.get("previous") == null ? null : String.valueOf(body.get("previous"));
        String stored = CompanyListingService.current(target, entity, field);
        if (!CompanyListingService.sameValue(stored, seen)) throw ActionException.stale(stored);
    }

    // ---------------------------------------------------------------------
    // Export
    // ---------------------------------------------------------------------

    private record Column(String header, BiFunction<Integer, Row, Object> value) {}

    private static final Map<String, Column> COLUMNS = new LinkedHashMap<>();

    static {
        COLUMNS.put("num", new Column("#", (i, r) -> i));
        COLUMNS.put("company", new Column("Company name", (i, r) -> r.company()));
        COLUMNS.put("nature", new Column("Nature of business", (i, r) -> r.nature() == null
                ? com.iodev.practicum.service.CompanyNatures.NOT_SPECIFIED : r.nature()));
        COLUMNS.put("address", new Column("Address", (i, r) -> r.address()));
        COLUMNS.put("location", new Column("Location", (i, r) -> r.location()));
        COLUMNS.put("contact", new Column("Contact no.", (i, r) -> r.contact()));
        COLUMNS.put("department", new Column("Department", (i, r) -> r.department()));
        COLUMNS.put("approval", new Column("Approval", (i, r) -> r.approval() == null ? null
                : r.approval().equals("approved") ? "Approved" : "Pending"));
        COLUMNS.put("supervisor", new Column("Supervisor", (i, r) -> r.supervisor()));
        COLUMNS.put("position", new Column("Position", (i, r) -> r.position()));
        COLUMNS.put("supervisorContact", new Column("Supervisor contact", (i, r) -> r.supervisorContact()));
        COLUMNS.put("supervisorEmail", new Column("Supervisor email", (i, r) -> r.supervisorEmail()));
        COLUMNS.put("moaStart", new Column("MOA start", (i, r) -> date(r.moaStart())));
        COLUMNS.put("moaExpiration", new Column("MOA expiration", (i, r) -> date(r.moaExpiration())));
        COLUMNS.put("moaState", new Column("MOA state", (i, r) -> r.departmentId() == null ? null
                : MoaStatus.describe(r.moaDaysLeft(), r.moaState())));
        COLUMNS.put("moaFiles", new Column("Signed MOA files", (i, r) -> r.departmentId() == null ? null : r.moaFiles()));
        COLUMNS.put("slots", new Column("Slots", (i, r) -> r.slots()));
        COLUMNS.put("filled", new Column("Filled", (i, r) -> r.filled()));
        COLUMNS.put("deployed", new Column("Deployed", (i, r) -> r.deployed()));
        COLUMNS.put("skills", new Column("Skills", (i, r) -> r.skills() == null || r.skills().isEmpty() ? null
                : String.join("; ", r.skills())));
        COLUMNS.put("companyStatus", new Column("Company status", (i, r) -> r.companyArchived() ? "Archived" : "Active"));
        COLUMNS.put("departmentStatus", new Column("Department status", (i, r) -> r.departmentId() == null ? null
                : r.departmentArchived() ? "Archived" : "Active"));
    }

    /** Ang default na nakikita (gaya ng frontend) */
    static final List<String> DEFAULT_COLUMNS = List.of("num", "company", "nature", "address", "contact", "department",
            "supervisor", "position", "moaStart", "moaExpiration", "moaFiles", "slots", "filled", "deployed");

    /** Mga kilalang key lang, sa ayos na hiniling; "all" = lahat; walang laman o lahat mali = default */
    static List<String> columns(String raw, String scope) {
        if ("all".equalsIgnoreCase(scope)) return List.copyOf(COLUMNS.keySet());
        List<String> out = new ArrayList<>();
        if (raw != null) {
            for (String k : raw.split(",")) {
                String key = k.trim();
                if (COLUMNS.containsKey(key) && !out.contains(key)) out.add(key);
            }
        }
        return out.isEmpty() ? DEFAULT_COLUMNS : out;
    }

    @GetMapping({"/export.csv", "/export.xlsx"})
    @Transactional(readOnly = true)
    public ResponseEntity<?> export(@RequestParam Long semesterId,
                                    @RequestParam(required = false) String q,
                                    @RequestParam(required = false) String status,
                                    @RequestParam(required = false) Long natureId,
                                    @RequestParam(required = false) String approval,
                                    @RequestParam(required = false) String slots,
                                    @RequestParam(required = false) List<String> sort,
                                    @RequestParam(required = false) String group,
                                    @RequestParam(defaultValue = "false") boolean duplicates,
                                    @RequestParam(required = false) String moa,
                                    @RequestParam(required = false) String columns,
                                    @RequestParam(required = false) String scope,
                                    jakarta.servlet.http.HttpServletRequest request,
                                    Authentication authentication) {
        boolean csv = request.getRequestURI().endsWith(".csv");
        ResponseEntity<?> source = companies.list(semesterId, authentication);
        if (!(source.getBody() instanceof CompaniesResponse data)) return source;
        List<Row> rows;
        try {
            rows = service.rows(data.companies(),
                    filter(q, status, natureId, approval, slots, sort, group, duplicates, moa, authentication));
        } catch (ActionException e) {
            return e.toResponse();
        }
        return file(rows, semesterId, columns(columns, scope), csv);
    }

    /** Batch 36: ang mga napiling company lang; pareho ang filter, ayos at columns ng listahan */
    public record SelectedExport(Long semesterId, List<Long> companyIds, String q, String status, Long natureId,
                                 String approval, String slots, String sort, String group, Boolean duplicates, String moa,
                                 String columns) {}

    /** POST para hindi humaba ang URL; walang binabago, kaya puwede rin sa naka-archive na semester */
    @PostMapping({"/export-selected.csv", "/export-selected.xlsx"})
    @Transactional(readOnly = true)
    public ResponseEntity<?> exportSelected(@RequestBody(required = false) SelectedExport b,
                                            jakarta.servlet.http.HttpServletRequest request,
                                            Authentication authentication) {
        if (b == null || b.semesterId() == null) return ResponseEntity.badRequest().body("Please select a semester.");
        if (b.companyIds() == null || b.companyIds().isEmpty()) {
            return ResponseEntity.badRequest().body("Choose at least one company.");
        }
        ResponseEntity<?> source = companies.list(b.semesterId(), authentication);
        if (!(source.getBody() instanceof CompaniesResponse data)) return source;
        java.util.Set<Long> wanted = new java.util.HashSet<>(b.companyIds());
        List<Row> rows;
        try {
            rows = service.rows(data.companies(), filter(b.q(), b.status(), b.natureId(), b.approval(), b.slots(),
                            b.sort() == null || b.sort().isBlank() ? null : List.of(b.sort().split(",")), b.group(),
                            Boolean.TRUE.equals(b.duplicates()), b.moa(), authentication))
                    .stream().filter(r -> wanted.contains(r.companyId())).toList();
        } catch (ActionException e) {
            return e.toResponse();
        }
        if (rows.isEmpty()) return ResponseEntity.status(409).body("The selected companies are no longer in this list. Refresh and try again.");
        return file(rows, b.semesterId(), columns(b.columns(), null), request.getRequestURI().endsWith(".csv"));
    }

    private ResponseEntity<?> file(List<Row> rows, Long semesterId, List<String> keys, boolean csv) {
        String semester = semesterRepository.findById(semesterId).map(Semester::getSemester).orElse("");
        String base = ("Company and department list - " + semester).replaceAll("[\\\\/:*?\"<>|]+", " ").trim();

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            if (csv) writeCsv(rows, keys, bytes);
            else writeXlsx(rows, keys, "Company & department list · " + semester + " · " + LocalDate.now(), bytes);
        } catch (IOException e) {
            return ResponseEntity.status(500).body("Couldn't create the file.");
        }
        return ResponseEntity.ok()
                .contentType(csv ? new MediaType("text", "csv", StandardCharsets.UTF_8)
                        : MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(base + (csv ? ".csv" : ".xlsx"), StandardCharsets.UTF_8).build().toString())
                .body(bytes.toByteArray());
    }

    static void writeCsv(List<Row> rows, List<String> keys, java.io.OutputStream out) throws IOException {
        CsvWriter w = new CsvWriter(out);
        w.row(keys.stream().map(k -> COLUMNS.get(k).header()).toList());
        int i = 1;
        for (Row r : rows) {
            List<Object> values = new ArrayList<>();
            for (String k : keys) values.add(COLUMNS.get(k).value().apply(i, r));
            w.row(values);
            i++;
        }
        w.flush();
    }

    static void writeXlsx(List<Row> rows, List<String> keys, String title, java.io.OutputStream out) throws IOException {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(100)) {
            wb.setCompressTempFiles(true);
            XlsxSheets.Styles st = new XlsxSheets.Styles(wb);
            XlsxSheets.Table t = new XlsxSheets.Table(wb, st, "Company & department list",
                    keys.stream().map(k -> COLUMNS.get(k).header()).toArray(String[]::new));
            int i = 1;
            for (Row r : rows) {
                Object[] values = new Object[keys.size()];
                for (int c = 0; c < keys.size(); c++) values[c] = COLUMNS.get(keys.get(c)).value().apply(i, r);
                t.add(values);
                i++;
            }
            int n = t.finish();
            var sheet = wb.getSheet("Company & department list");
            XlsxSheets.cell(sheet.createRow(n + 2), 0, AnalyticsExportService.PRIVACY_NOTE, null);
            XlsxSheets.cell(sheet.createRow(n + 3), 0, title, null);
            wb.write(CloseShieldOutputStream.wrap(out));
        }
    }

    // ---------------------------------------------------------------------

    private static LocalDate date(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return LocalDate.parse(raw.trim().length() >= 10 ? raw.trim().substring(0, 10) : raw.trim());
        } catch (java.time.format.DateTimeParseException e) {
            return null;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private Coordinator current(Authentication authentication) {
        return authentication == null ? null
                : coordinatorRepository.findByUserEmail(authentication.getName()).orElse(null);
    }

    private ResponseEntity<?> noProfile() {
        return ResponseEntity.status(403).body("Coordinator profile not found.");
    }
}

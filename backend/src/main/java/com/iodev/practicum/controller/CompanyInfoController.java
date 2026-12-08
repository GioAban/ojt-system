package com.iodev.practicum.controller;

import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.CompanyInfoService;
import com.iodev.practicum.service.CompanyInfoListService;
import com.iodev.practicum.service.CompanyInfoExportService;
import com.iodev.practicum.service.PreparedChange;
import com.iodev.practicum.service.SupervisorResolver;
import com.iodev.practicum.dto.CompanyInfoDtos.CompanyInfoEdit;
import com.iodev.practicum.dto.CompanyInfoDtos.CompanyInfoEditResult;
import com.iodev.practicum.dto.CompanyInfoDtos.CompanyInfoResponse;
import com.iodev.practicum.dto.CompanyInfoDtos.CompanyInfoRow;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/coordinator/tracking/company-info")
public class CompanyInfoController {


    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private com.iodev.practicum.service.CompanyDepartments companyDepartments;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private com.iodev.practicum.service.PsgcList psgc;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private StudentRepository studentRepository;
    @Autowired private CompanyInfoService companyInfoService;
    @Autowired private com.iodev.practicum.repository.DeploymentQueries deploymentQueries;
    @Autowired private CompanyInfoListService listService;
    @Autowired private CompanyInfoExportService exportService;
    @Autowired private com.iodev.practicum.repository.SemesterRepository semesterRepository;
    @Autowired private com.iodev.practicum.service.TrainingDatesService trainingDates;

    // ---------------------------------------------------------------------
    // Listahan
    // ---------------------------------------------------------------------

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> list(@RequestParam Long semesterId, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        List<CompanyInfoRow> rows = new ArrayList<>();
        // Iisang pinagkukunan (Batch 11): hindi na kasama ang naka-archive na student
        List<Student> placed = deploymentQueries.placed(coordinator.getId(), semesterId);
        java.util.Set<Long> withDepartments = companyDepartments.withDepartments(
                placed.stream().map(x -> x.getDepartment().getCompany().getId()).toList());
        for (Student s : placed) {
            Department d = s.getDepartment();
            Company c = d.getCompany();

            rows.add(new CompanyInfoRow(
                    s.getId(), s.getStudentNumber(), s.getFirstname(), s.getLastname(),
                    s.getMiddleInitial(), s.getSubjectCode(),
                    c.getId(), c.getName(), d.getId(),
                    com.iodev.practicum.service.CompanyDepartments.screenLabel(d, withDepartments.contains(c.getId())),
                    c.getAddress(), c.getContactNumber(), c.getLocation(),
                    SupervisorResolver.forDepartment(d).nameOrNull(),
                    SupervisorResolver.forDepartment(d).positionOrNull(), startDate(s),
                    editTarget(d), com.iodev.practicum.service.AddressRules.view(c.getAddressParts(), c.getAddress())));
        }

        return ResponseEntity.ok(new CompanyInfoResponse(semesterId, rows));
    }

    /**
     * Company information (Companies tab): may pagsasala, ayos at pahina sa server. Ang listahan ay ang mga
     * student sa kasalukuyan nilang company (DeploymentQueries), kaya pareho ang bilang sa Companies at Analytics.
     */
    @GetMapping("/page")
    @Transactional(readOnly = true)
    public ResponseEntity<?> page(@RequestParam Long semesterId,
                                  @RequestParam(required = false) String q,
                                  @RequestParam(required = false) Long companyId,
                                  @RequestParam(required = false) Long departmentId,
                                  @RequestParam(required = false) String section,
                                  @RequestParam(required = false) String subjectCode,
                                  @RequestParam(required = false) String status,
                                  @RequestParam(required = false) String sort,
                                  @RequestParam(required = false) String dir,
                                  @RequestParam(required = false) String group,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "10") int size,
                                  Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        ResponseEntity<?> denied = checkFilters(coordinator, companyId, departmentId);
        if (denied != null) return denied;
        try {
            return ResponseEntity.ok(listService.page(coordinator.getId(), semesterId,
                    new CompanyInfoListService.Filter(q, companyId, departmentId, section, status, sort, dir, group, subjectCode),
                    page, size));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Ang dating anyo (walang Subject code filter) */
    public ResponseEntity<?> page(Long semesterId, String q, Long companyId, Long departmentId, String section,
                                  String status, String sort, String dir, String group, int page, int size,
                                  Authentication authentication) {
        return page(semesterId, q, companyId, departmentId, section, null, status, sort, dir, group, page, size,
                authentication);
    }

    /** Ang dating anyo (walang Subject code filter) */
    public ResponseEntity<?> export(Long semesterId, String q, Long companyId, Long departmentId, String section,
                                    String status, String sort, String dir, String columns, String group, String scope,
                                    jakarta.servlet.http.HttpServletRequest httpRequest, Authentication authentication) {
        return export(semesterId, q, companyId, departmentId, section, null, status, sort, dir, columns, group, scope,
                httpRequest, authentication);
    }

    /**
     * Excel o CSV (Batch 13) ng Company information: ang mga column na nakikita (o lahat kapag scope=all), sa parehong
     * ayos at pagsasala, lahat ng tumutugma (hindi lang ang pahina)
     */
    @GetMapping({"/export.xlsx", "/export.csv"})
    @Transactional(readOnly = true)
    public ResponseEntity<?> export(@RequestParam Long semesterId,
                                    @RequestParam(required = false) String q,
                                    @RequestParam(required = false) Long companyId,
                                    @RequestParam(required = false) Long departmentId,
                                    @RequestParam(required = false) String section,
                                    @RequestParam(required = false) String subjectCode,
                                    @RequestParam(required = false) String status,
                                    @RequestParam(required = false) String sort,
                                    @RequestParam(required = false) String dir,
                                    @RequestParam(required = false) String columns,
                                    @RequestParam(required = false) String group,
                                    @RequestParam(required = false) String scope,
                                    jakarta.servlet.http.HttpServletRequest httpRequest,
                                    Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        ResponseEntity<?> denied = checkFilters(coordinator, companyId, departmentId);
        if (denied != null) return denied;

        List<CompanyInfoListService.Row> rows;
        try {
            rows = listService.rows(coordinator.getId(), semesterId,
                    new CompanyInfoListService.Filter(q, companyId, departmentId, section, status, sort, dir, group, subjectCode));
        } catch (ActionException e) {
            return e.toResponse();
        }
        List<String> keys = "all".equalsIgnoreCase(scope) ? CompanyInfoExportService.allColumns()
                : CompanyInfoExportService.columns(columns);
        boolean csv = httpRequest != null && httpRequest.getRequestURI().endsWith(".csv");
        String semester = semesterRepository.findById(semesterId).map(com.iodev.practicum.model.Semester::getSemester)
                .orElse("");
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try {
            if (csv) exportService.writeCsv(rows, keys, bytes);
            else exportService.write(rows, keys,
                    "Company information · " + semester + " · " + java.time.LocalDate.now(), bytes);
        } catch (java.io.IOException e) {
            return ResponseEntity.status(500).body(csv ? "Couldn't create the CSV file." : "Couldn't create the Excel file.");
        }
        String filename = ("Company information - " + semester).replaceAll("[\\\\/:*?\"<>|]+", " ").trim()
                + (csv ? ".csv" : ".xlsx");
        return ResponseEntity.ok()
                .contentType(csv
                        ? new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8)
                        : org.springframework.http.MediaType.parseMediaType(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment()
                                .filename(filename, java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .body(bytes.toByteArray());
    }

    /** Ang company/department sa filter ay dapat sa coordinator na ito */
    private ResponseEntity<?> checkFilters(Coordinator coordinator, Long companyId, Long departmentId) {
        if (companyId != null) {
            Company c = companyRepository.findById(companyId).orElse(null);
            if (c == null || !c.getCoordinator().getId().equals(coordinator.getId())) {
                return ResponseEntity.status(403).body("You can only filter by your own companies.");
            }
        }
        // Batch 17: 0 = "No department yet" (hindi totoong department)
        if (departmentId != null && departmentId != com.iodev.practicum.service.CompanyDepartments.NO_DEPARTMENT_YET_FILTER) {
            Department d = departmentRepository.findById(departmentId).orElse(null);
            if (d == null || !d.getCompany().getCoordinator().getId().equals(coordinator.getId())) {
                return ResponseEntity.status(403).body("You can only filter by your own departments.");
            }
        }
        return null;
    }

    // ---------------------------------------------------------------------
    // Company: name, address, contactNumber, location
    // ---------------------------------------------------------------------

    @PatchMapping("/company/{id}")
    @Transactional
    public ResponseEntity<?> editCompany(@PathVariable Long id,
                                         @RequestBody CompanyInfoEdit request,
                                         Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Company company = companyRepository.findById(id).orElse(null);
        if (company == null || company.isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!company.getCoordinator().getId().equals(coordinator.getId())) {
            return ResponseEntity.status(403).body("You can only edit your own companies.");
        }

        // Nasa CompanyInfoService ang pagsusuri (iisa para sa Company Info at sa mga report)
        String field = request == null || request.field() == null ? "" : request.field();
        String value = clean(request == null ? null : request.value());
        try {
            stale(request, com.iodev.practicum.service.CompanyListingService.current("company", company, field));
            PreparedChange change = companyInfoService.checkCompany(company, field, value);
            change.run();
            return ResponseEntity.ok(new CompanyInfoEditResult(value, change.affected()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Batch 29: ang address form ng company (Company information at ang Company & department list) */
    @PatchMapping("/company/{id}/address")
    @Transactional
    public ResponseEntity<?> editCompanyAddress(@PathVariable Long id,
                                                @RequestBody com.iodev.practicum.dto.CompanyInfoDtos.AddressEdit request,
                                                Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        Company company = companyRepository.findById(id).orElse(null);
        if (company == null || company.isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!company.getCoordinator().getId().equals(coordinator.getId())) {
            return ResponseEntity.status(403).body("You can only edit your own companies.");
        }
        if (request == null) return ResponseEntity.badRequest().body("Nothing to save.");
        com.iodev.practicum.service.FieldErrors errors = new com.iodev.practicum.service.FieldErrors();
        com.iodev.practicum.service.AddressRules.resolve(psgc, errors, "address", request.addressParts(),
                request.address(), company.getAddress(), true, true);
        if (!errors.isEmpty()) return errors.toResponse();
        try {
            if (request.previous() != null
                    && !com.iodev.practicum.service.CompanyListingService.sameValue(company.getAddress(), request.previous())) {
                throw ActionException.stale(company.getAddress());
            }
            PreparedChange change = companyInfoService.checkCompanyAddress(company, request.addressParts(), request.address());
            change.run();
            return ResponseEntity.ok(new com.iodev.practicum.dto.CompanyInfoDtos.AddressEditResult(company.getAddress(),
                    company.getLocation(), change.affected(),
                    com.iodev.practicum.service.AddressRules.view(company.getAddressParts(), company.getAddress())));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    // ---------------------------------------------------------------------
    // Department: name, supervisorName, supervisorPosition
    // ---------------------------------------------------------------------

    @PatchMapping("/department/{id}")
    @Transactional
    public ResponseEntity<?> editDepartment(@PathVariable Long id,
                                            @RequestBody CompanyInfoEdit request,
                                            Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Department department = departmentRepository.findById(id).orElse(null);
        if (department == null || department.getCompany().isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!department.getCompany().getCoordinator().getId().equals(coordinator.getId())) {
            return ResponseEntity.status(403).body("You can only edit your own departments.");
        }

        String field = request == null || request.field() == null ? "" : request.field();
        String value = clean(request == null ? null : request.value());
        try {
            stale(request, com.iodev.practicum.service.CompanyListingService.current("department", department, field));
            PreparedChange change = companyInfoService.checkDepartment(department, field, value, null);
            change.run();
            return ResponseEntity.ok(new CompanyInfoEditResult(change.newValue(), change.affected()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /**
     * Immediate supervisor ng company (pangalan o posisyon). Ginagamit kapag ang ipinapakitang supervisor ay galing
     * sa company (walang sariling supervisor ang department, o N/A), para hindi ito maisulat sa department.
     */
    @PatchMapping("/company/{id}/supervisor")
    @Transactional
    public ResponseEntity<?> editCompanySupervisor(@PathVariable Long id,
                                                   @RequestBody CompanyInfoEdit request,
                                                   Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Company company = companyRepository.findById(id).orElse(null);
        if (company == null || company.isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!company.getCoordinator().getId().equals(coordinator.getId())) {
            return ResponseEntity.status(403).body("You can only edit your own companies.");
        }

        String field = request == null || request.field() == null ? "" : request.field();
        String value = clean(request == null ? null : request.value());
        try {
            stale(request, com.iodev.practicum.service.CompanyListingService.current("companySupervisor", company, field));
            PreparedChange change = companyInfoService.checkCompanySupervisor(company, field, value, null);
            change.run();
            return ResponseEntity.ok(new CompanyInfoEditResult(change.newValue(), change.affected()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    // ---------------------------------------------------------------------
    // Student: date started
    // ---------------------------------------------------------------------

    @PatchMapping("/student/{id}/start-date")
    @Transactional
    public ResponseEntity<?> editStartDate(@PathVariable Long id,
                                           @RequestBody CompanyInfoEdit request,
                                           Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Student student = studentRepository.findById(id).orElse(null);
        if (student == null) return ResponseEntity.notFound().build();
        if (!student.getCoordinator().getId().equals(coordinator.getId())) {
            return ResponseEntity.status(403).body("You can only edit your own students.");
        }

        try {
            trainingDates.checkStart(coordinator, student, request == null ? null : request.value(), null).run();
        } catch (ActionException e) {
            return e.toResponse();
        }

        // Kapag na-clear, ang deployed date ang ipapakita
        return ResponseEntity.ok(new CompanyInfoEditResult(startDate(student), 1));
    }

    // ---------------------------------------------------------------------
    // Mga helper
    // ---------------------------------------------------------------------

    private Coordinator current(Authentication authentication) {
        return coordinatorRepository.findByUserEmail(authentication.getName()).orElse(null);
    }

    private ResponseEntity<?> noProfile() {
        return ResponseEntity.status(403).body("Coordinator profile not found.");
    }

    private ResponseEntity<?> bad(String message) {
        return ResponseEntity.badRequest().body(message);
    }

    /** Batch 13: may nagbago na bago ang pag-save → 409 STALE (kapag nagpadala ang client ng "previous") */
    private static void stale(CompanyInfoEdit request, String stored) {
        if (request == null || request.previous() == null) return;
        if (!com.iodev.practicum.service.CompanyListingService.sameValue(stored, request.previous())) {
            throw ActionException.stale(stored);
        }
    }

    private String clean(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ");
    }

    /** Kung saan galing ang ipinapakitang supervisor; ang N/A na walang laman ay sa company din */
    private static String editTarget(Department d) {
        String source = SupervisorResolver.sourceOf(d);
        if (source.equals("company")) return "company";
        if (source.equals("none") && SupervisorResolver.isPlaceholderDepartment(d.getName())) return "company";
        return "department";
    }

    private String startDate(Student s) {
        String raw = s.getStartTrainingDate() != null && !s.getStartTrainingDate().isBlank()
                ? s.getStartTrainingDate()
                : s.getDeployedDate();
        return raw == null || raw.length() < 10 ? null : raw.substring(0, 10);
    }
}
package com.iodev.practicum.controller;

import com.iodev.practicum.service.FieldErrors;
import com.iodev.practicum.service.PrivacySettings;
import com.iodev.practicum.service.CompanyNatures;
import com.iodev.practicum.service.SupervisorResolver;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.service.ApplicationsRemoved;
import com.iodev.practicum.service.CompanyMatch;
import com.iodev.practicum.service.CoordinatorNotifier;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Para sa student: ang sariling company (My Company). Batch 19: inalis na ang pag-apply (410). Ang lumang
 * paghiling ng company/department ay hindi na nakalantad (sa public link na ng company).
 */
@RestController
@RequestMapping("/api/student/company")
public class StudentCompanyController {

    private static final int MAX_PENDING_REQUESTS = 3;

    @Autowired private PrivacySettings privacySettings;
    @Autowired private StudentManagementRepository studentManagementRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private com.iodev.practicum.service.CompanyDepartments companyDepartments;
    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private CoordinatorNotifier coordinatorNotifier;

    // ---------------------------------------------------------------------
    // DTOs
    // ---------------------------------------------------------------------

    public record RequestRow(Long departmentId, String companyName, String departmentName, String status,
                             String declineReason, String createdAt) {}

    public record MyCompany(boolean assigned, String status, String companyName, String nature, String address,
                            String location, String companyContact, String departmentName,
                            String supervisorFullname, String supervisorPosition, String supervisorEmail,
                            String supervisorContact,
                            // Dagdag: petsa at oras ng pag-deploy
                            String deployedAt) {}

    public record CheckBody(String companyName, String departmentName) {}

    public record MatchDepartment(Long id, String name, String status) {}

    public record MatchCompany(Long companyId, String name, String address, boolean listed,
                               boolean sameDepartment, List<MatchDepartment> departments) {}

    public record CheckResult(List<MatchCompany> matches, boolean exactDuplicate) {}

    public record NewRequestBody(Long existingCompanyId, String companyName, String address, String contactNumber,
                              String location, String departmentName, String supervisorFullname,
                              String supervisorPosition, String supervisorEmail, String supervisorContactNumber,
                              Boolean confirmDifferent, Boolean supervisorPermission, Boolean hasDepartments) {}

    // ---------------------------------------------------------------------
    // Overview
    // ---------------------------------------------------------------------

    /** Batch 19: inalis na ang pag-apply (ang coordinator na ang naglalagay); 410 para sa lumang app */
    @GetMapping("/overview")
    public ResponseEntity<String> overview() {
        return ApplicationsRemoved.forStudent();
    }

    // ---------------------------------------------------------------------
    // My Company: kumpanya, department at supervisor ng student
    // ---------------------------------------------------------------------

    @GetMapping("/mine")
    @Transactional(readOnly = true)
    public ResponseEntity<?> mine(Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        String status = s.getStatus() == null ? "" : s.getStatus();

        Department d = s.getDepartment();
        if (d == null || d.getCompany() == null) {
            return ResponseEntity.ok(new MyCompany(false, status, null, null, null, null, null, null,
                    null, null, null, null, null));
        }
        Company c = d.getCompany();
        SupervisorResolver.Supervisor sup = SupervisorResolver.forDepartment(d);
        return ResponseEntity.ok(new MyCompany(true, status, c.getName(),
                CompanyNatures.label(c),
                c.getAddress(), c.getLocation(), c.getContactNumber(),
                // Batch 17: null = company lang; "No department yet" kapag may department na ang company
                com.iodev.practicum.service.CompanyDepartments.screenLabel(d, companyDepartments.hasDepartments(c.getId())),
                sup.nameOrNull(), sup.positionOrNull(), sup.emailOrNull(),
                sup.contactNumberOrNull(),
                isDeployed(s) ? com.iodev.practicum.service.DeployDates.display(s) : null));
    }

    // ---------------------------------------------------------------------
    // Batch 19: wala nang pag-apply sa company; 410 at walang isinusulat
    // ---------------------------------------------------------------------

    @PostMapping("/applications")
    public ResponseEntity<String> apply() {
        return ApplicationsRemoved.forStudent();
    }

    @DeleteMapping("/applications/{id}")
    public ResponseEntity<String> cancel(@PathVariable Long id) {
        return ApplicationsRemoved.forStudent();
    }

    // ---------------------------------------------------------------------
    // Hindi na nakalantad bilang endpoint: ang company na ang nagre-request gamit ang public link.
    // Duplicate check (dating ginagamit ng student request)
    // ---------------------------------------------------------------------

    @Transactional(readOnly = true)
    public ResponseEntity<?> check(@RequestBody CheckBody body, Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        if (s.getCoordinator() == null || s.getSemester() == null || body == null) {
            return ResponseEntity.ok(new CheckResult(List.of(), false));
        }
        return ResponseEntity.ok(findMatches(s, body.companyName(), body.departmentName()));
    }

    private CheckResult findMatches(Student s, String companyName, String departmentName) {
        List<MatchCompany> matches = new ArrayList<>();
        boolean exact = false;
        if (companyName == null || companyName.isBlank()) return new CheckResult(matches, false);

        List<Company> companies = companyRepository.findForAssignment(
                s.getCoordinator().getId(), s.getSemester().getId());
        List<Company> similar = companies.stream()
                .filter(c -> CompanyMatch.similar(c.getName(), companyName)).toList();
        if (similar.isEmpty()) return new CheckResult(matches, false);

        Map<Long, List<Department>> byCompany = new HashMap<>();
        for (Department d : departmentRepository.findActiveByCompanyIds(similar.stream().map(Company::getId).toList())) {
            if ("declined".equalsIgnoreCase(d.getStatus())) continue;
            byCompany.computeIfAbsent(d.getCompany().getId(), k -> new ArrayList<>()).add(d);
        }

        for (Company c : similar) {
            List<Department> deps = byCompany.getOrDefault(c.getId(), List.of());
            boolean listed = deps.stream().anyMatch(d -> "approved".equalsIgnoreCase(d.getStatus()));
            boolean sameDept = departmentName != null && deps.stream()
                    .anyMatch(d -> CompanyMatch.sameDepartment(d.getName(), departmentName));
            if (sameDept) exact = true;
            matches.add(new MatchCompany(c.getId(), c.getName(), c.getAddress(), listed, sameDept,
                    deps.stream().map(d -> new MatchDepartment(d.getId(), com.iodev.practicum.service.SupervisorResolver.departmentLabel(d.getName()),
                            d.getStatus().toLowerCase())).toList()));
        }
        return new CheckResult(matches, exact);
    }

    // ---------------------------------------------------------------------
    // Request a new company / department
    // ---------------------------------------------------------------------

    @Transactional
    public ResponseEntity<?> request(@RequestBody NewRequestBody body, Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        if (!canApply(s)) return ResponseEntity.status(409).body("You can only send a request once your status is Approved.");
        Coordinator coordinator = s.getCoordinator();
        if (coordinator == null || s.getSemester() == null) return bad("You don't have a coordinator yet.");
        if (Boolean.FALSE.equals(coordinator.getAcceptingCompanyRequests())) {
            return ResponseEntity.status(409).body("Your coordinator isn't accepting new company requests right now.");
        }
        if (body == null) return bad("Missing details.");

        String companyName = clean(body.companyName());
        boolean newCompany = body.existingCompanyId() == null;
        FieldErrors errors = new FieldErrors();

        // Bagong company na walang department: N/A ang department (gaya ng sa coordinator)
        String deptName = newCompany && Boolean.FALSE.equals(body.hasDepartments()) ? "N/A" : clean(body.departmentName());
        if (deptName.isEmpty()) errors.add("departmentName", "Enter the department name.");
        else if (deptName.length() > 255) errors.add("departmentName", "Department name is too long.");
        else if (!newCompany && SupervisorResolver.isPlaceholderDepartment(deptName)) {
            errors.add("departmentName", "Enter the name of the department you're requesting.");
        }

        boolean hasSupervisor = SupervisorResolver.anyFilled(body.supervisorFullname(), body.supervisorPosition(),
                body.supervisorContactNumber(), body.supervisorEmail());
        if (newCompany) {
            // Bagong company: kailangan ang pangalan ng immediate supervisor at ang pahintulot;
            // Batch 28: opsyonal ang posisyon, contact number at email (sinusuri kapag may laman)
            SupervisorResolver.requireName(errors, "supervisor", body.supervisorFullname(), body.supervisorPosition(),
                    body.supervisorContactNumber(), body.supervisorEmail());
            hasSupervisor = true;
        } else {
            // Bagong department sa dati nang company: opsyonal ang supervisor ng department
            SupervisorResolver.optionalPair(errors, "supervisor", body.supervisorFullname(), body.supervisorPosition(),
                    body.supervisorContactNumber(), body.supervisorEmail());
        }
        if (hasSupervisor && !Boolean.TRUE.equals(body.supervisorPermission())) {
            errors.add("supervisorPermission", "Confirm that you have the supervisor's permission to share these contact details.");
        }
        if (!errors.isEmpty()) return errors.toResponse();

        if (pendingRequests(s) >= MAX_PENDING_REQUESTS) {
            return ResponseEntity.status(409).body("You already have " + MAX_PENDING_REQUESTS
                    + " pending requests. Wait for your coordinator to review them.");
        }

        Company company;
        if (body.existingCompanyId() != null) {
            company = companyRepository.findById(body.existingCompanyId()).orElse(null);
            if (company == null || Boolean.TRUE.equals(company.getIsArchived()) || company.isHiddenRequest()
                    || !sameOwner(s, company)) {
                return ResponseEntity.status(404).body("That company isn't in your list.");
            }
        } else {
            if (companyName.isEmpty()) return bad("Company name is required.");
            if (companyName.length() > 255) return bad("Company name is too long.");
            String address = clean(body.address());
            String contact = SupervisorResolver.cleanContact(body.contactNumber());
            if (address.isEmpty()) return bad("Company address is required.");
            // Batch 28: opsyonal ang contact number ng company
            String contactProblem = SupervisorResolver.companyContactProblem(contact);
            if (contactProblem != null) {
                FieldErrors contactErrors = new FieldErrors();
                return contactErrors.add("contactNumber", contactProblem).toResponse();
            }

            for (Company c : companyRepository.findForAssignment(coordinator.getId(), s.getSemester().getId())) {
                boolean same = CompanyMatch.normalize(c.getName()).equals(CompanyMatch.normalize(companyName));
                if (same || (CompanyMatch.similar(c.getName(), companyName)
                        && !Boolean.TRUE.equals(body.confirmDifferent()))) {
                    return ResponseEntity.status(409).body("\"" + c.getName()
                            + "\" is already in the list. Choose it and request the department instead.");
                }
            }
            company = new Company();
            company.setCoordinator(coordinator);
            company.setSemester(s.getSemester());
            company.setName(companyName);
            company.setAddress(address);
            company.setContactNumber(contact.isEmpty() ? null : contact);
            String loc = clean(body.location());
            company.setLocation(loc.isEmpty() ? null : loc);
            // Bagong company: ang supervisor ay ang immediate supervisor ng company (blangko kapag wala).
            // Nagagawa na ang company ngayon, kaya dala na nito ang detalye pagka-approve.
            company.setImsupFullname(SupervisorResolver.clean(body.supervisorFullname()));
            company.setImsupPosition(SupervisorResolver.cleanOrNull(body.supervisorPosition()));
            company.setImsupContactNumber(SupervisorResolver.cleanContactOrNull(body.supervisorContactNumber()));
            company.setImsupEmail(SupervisorResolver.emailOrNull(body.supervisorEmail()));
            company = companyRepository.save(company);
        }

        for (Department d : departmentRepository.findActiveByCompanyIds(List.of(company.getId()))) {
            if (!"declined".equalsIgnoreCase(d.getStatus()) && CompanyMatch.sameDepartment(d.getName(), deptName)) {
                return ResponseEntity.status(409).body("\"" + com.iodev.practicum.service.SupervisorResolver.departmentLabel(d.getName()) + "\" already exists in "
                        + company.getName() + ("pending".equalsIgnoreCase(d.getStatus())
                        ? " (waiting for the coordinator's review)." : ". Pick it from the list and apply."));
            }
        }

        Department d = new Department();
        d.setCompany(company);
        d.setName(deptName);
        d.setSlots(1);
        d.setStatus("pending");
        d.setRequestedByStudentId(s.getId());
        if (body.existingCompanyId() != null) {
            // Bagong department sa dati nang company: sa department ang supervisor
            d.setSupervisorFullname(SupervisorResolver.cleanOrNull(body.supervisorFullname()));
            d.setSupervisorPosition(SupervisorResolver.cleanOrNull(body.supervisorPosition()));
            String supEmail = SupervisorResolver.clean(body.supervisorEmail()).toLowerCase();
            d.setSupervisorEmail(supEmail.isEmpty() ? null : supEmail);
            d.setSupervisorContactNumber(SupervisorResolver.cleanContactOrNull(body.supervisorContactNumber()));
        }
        if (hasSupervisor) {
            d.setSupervisorShareConfirmedAt(java.time.LocalDateTime.now());
            d.setPrivacyNoticeVersion(privacySettings.getNoticeVersion());
        }
        d = departmentRepository.save(d);

        coordinatorNotifier.fromStudent(s, "company_request", "New company request",
                fullName(s) + " requested " + company.getName() + (deptLabel(d.getName()).isEmpty() ? "" : " – " + deptLabel(d.getName()))
                        + (body.existingCompanyId() == null ? " (new company)." : "."),
                "/coordinator/host-training-establishments");

        return ResponseEntity.ok(new RequestRow(d.getId(), company.getName(), deptLabel(d.getName()),
                "pending", null, java.time.LocalDateTime.now().toString()));
    }

    // ---------------------------------------------------------------------

    private long pendingRequests(Student s) {
        List<Company> companies = companyRepository.findAllForManagement(
                s.getCoordinator().getId(), s.getSemester().getId());
        if (companies.isEmpty()) return 0;
        return departmentRepository.findAllByCompanyIds(companies.stream().map(Company::getId).toList()).stream()
                .filter(d -> s.getId().equals(d.getRequestedByStudentId()) && "pending".equalsIgnoreCase(d.getStatus()))
                .count();
    }

    private static boolean canApply(Student s) {
        String st = s.getStatus() == null ? "" : s.getStatus().trim();
        return "approved".equalsIgnoreCase(st);
    }

    private static boolean isDeployed(Student s) {
        String st = s.getStatus() == null ? "" : s.getStatus().trim();
        return "deployed".equalsIgnoreCase(st) || "completed".equalsIgnoreCase(st);
    }

    private static boolean sameOwner(Student s, Company c) {
        return s.getCoordinator() != null && s.getSemester() != null
                && c.getCoordinator().getId().equals(s.getCoordinator().getId())
                && c.getSemester().getId().equals(s.getSemester().getId());
    }

    /** Batch 17: blangko para sa company lang (N/A); ang screen ay nagpapakita ng company lang */
    private static String deptLabel(String name) {
        return com.iodev.practicum.service.SupervisorResolver.isPlaceholderDepartment(name) ? "" : name.trim();
    }

    private static String fullName(Student s) {
        return s.getFirstname() + " " + s.getLastname();
    }

    private static String clean(String v) {
        return v == null ? "" : v.trim().replaceAll("\\s+", " ");
    }

    private Student current(Authentication authentication) {
        if (authentication == null) return null;
        return studentManagementRepository.findByEmail(authentication.getName()).stream()
                .max(Comparator.comparing(Student::getId))
                .orElse(null);
    }

    private ResponseEntity<?> bad(String message) {
        return ResponseEntity.badRequest().body(message);
    }
}

package com.iodev.practicum.controller;

import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.CompanyInfoService;
import com.iodev.practicum.service.DeployDates;
import com.iodev.practicum.service.TrainingPeriod;
import com.iodev.practicum.service.OjtCompletionService;
import com.iodev.practicum.service.PlacementService;
import com.iodev.practicum.service.PlacementHistory;
import com.iodev.practicum.service.CompanyNatures;
import com.iodev.practicum.service.SupervisorResolver;
import com.iodev.practicum.dto.AssignmentResultResponse;
import com.iodev.practicum.dto.CompanyOptionResponse;
import com.iodev.practicum.dto.DepartmentAssignRequest;
import com.iodev.practicum.service.CompanyDepartments;
import com.iodev.practicum.dto.MoaRequest;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentDepartmentHistory;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.StudentDepartmentHistoryRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import com.iodev.practicum.util.EmploymentValues;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.iodev.practicum.dto.CompleteOjtRequest;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

@RestController
@RequestMapping("/api/coordinator/students")
public class CoordinatorStudentController {

    @Autowired
    private CoordinatorRepository coordinatorRepository;
    @Autowired private CompanyDepartments companyDepartments;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private StudentDepartmentHistoryRepository historyRepository;

    @Autowired
    private PlacementService placementService;

    @Autowired
    private OjtCompletionService ojtCompletionService;

    @Autowired
    private CompanyInfoService companyInfoService;

    @Autowired
    private PlacementHistory placementHistory;

    @Autowired
    private com.iodev.practicum.service.TrainingDatesService trainingDates;

    @Autowired
    private com.iodev.practicum.service.DeploymentService deploymentService;

    @Autowired
    private com.iodev.practicum.service.CompanyHistoryService companyHistory;

    @Autowired
    private com.iodev.practicum.service.StudentComplianceService complianceService;

    /** Buod ng nagawa ng student (requirements, hours, weekly, evaluation); sariling student lang */
    @GetMapping("/{studentId}/compliance")
    @Transactional(readOnly = true)
    public ResponseEntity<?> compliance(@PathVariable Long studentId, Authentication authentication) {
        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) return ResponseEntity.notFound().build();
        if (!owns(coordinator, student)) return ResponseEntity.status(403).body("You can only view your own students.");
        return ResponseEntity.ok(complianceService.of(student));
    }

    /** Kasaysayan ng company ng student (hindi binubura ang luma); sariling student lang */
    @GetMapping("/{studentId}/company-history")
    @Transactional(readOnly = true)
    public ResponseEntity<?> companyHistory(@PathVariable Long studentId, Authentication authentication) {
        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) {
            return ResponseEntity.status(403).body("Coordinator profile not found.");
        }
        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) {
            return ResponseEntity.notFound().build();
        }
        if (!owns(coordinator, student)) {
            return ResponseEntity.status(403).body("You can only manage your own students.");
        }
        return ResponseEntity.ok(companyHistory.history(studentId));
    }

    @GetMapping("/{studentId}/company-options")
    @Transactional(readOnly = true)
    public ResponseEntity<?> companyOptions(@PathVariable Long studentId, Authentication authentication) {
        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) {
            return ResponseEntity.status(403).body("Coordinator profile not found.");
        }

        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) {
            return ResponseEntity.notFound().build();
        }
        if (!owns(coordinator, student)) {
            return ResponseEntity.status(403).body("You can only manage your own students.");
        }

        List<Company> companies =
                companyRepository.findForAssignment(coordinator.getId(), student.getSemester().getId());
        if (companies.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }

        List<Long> companyIds = companies.stream().map(Company::getId).toList();
        List<Department> departments = departmentRepository.findActiveByCompanyIds(companyIds);

        Map<Long, Long> filled = new HashMap<>();
        if (!departments.isEmpty()) {
            List<Long> departmentIds = departments.stream().map(Department::getId).toList();
            for (Object[] row : studentRepository.countByDepartmentIds(departmentIds)) {
                filled.put((Long) row[0], (Long) row[1]);
            }
        }

        Long currentDepartmentId = student.getDepartment() == null ? null : student.getDepartment().getId();
        // Batch 17: kapag may totoong department, hindi inaalok ang N/A
        java.util.Set<Long> withDepartments = companyDepartments.withDepartments(companyIds);

        Map<Long, List<CompanyOptionResponse.DepartmentOption>> byCompany = new HashMap<>();
        for (Department d : departments) {
            if (CompanyDepartments.isPlaceholder(d) && withDepartments.contains(d.getCompany().getId())) continue;
            int slots = d.getSlots() == null ? 0 : d.getSlots();
            boolean current = currentDepartmentId != null && currentDepartmentId.equals(d.getId());

            byCompany.computeIfAbsent(d.getCompany().getId(), k -> new ArrayList<>()).add(
                    new CompanyOptionResponse.DepartmentOption(
                            d.getId(), d.getName(), slots, filled.getOrDefault(d.getId(), 0L), current,
                            SupervisorResolver.cleanOrNull(d.getSupervisorFullname()),
                            SupervisorResolver.cleanOrNull(d.getSupervisorPosition()),
                            SupervisorResolver.cleanOrNull(d.getSupervisorContactNumber()),
                            SupervisorResolver.cleanOrNull(d.getSupervisorEmail()),
                            d.getStatus(), d.getMoaStart(), d.getMoaExpiration()));
        }

        List<CompanyOptionResponse> result = companies.stream()
                .map(c -> new CompanyOptionResponse(
                        c.getId(), c.getName(), c.getAddress(), c.getLocation(), c.getContactNumber(),
                        CompanyNatures.label(c),
                        c.getDescription(), SupervisorResolver.cleanOrNull(c.getImsupFullname()),
                        SupervisorResolver.cleanOrNull(c.getImsupPosition()),
                        byCompany.getOrDefault(c.getId(), List.of()),
                        withDepartments.contains(c.getId()),
                        withDepartments.contains(c.getId()) ? null : companyDepartments.companySlots(c.getId())))
                .toList();

        return ResponseEntity.ok(result);
    }

    @PatchMapping("/{studentId}/department")
    @Transactional
    public ResponseEntity<?> assignDepartment(@PathVariable Long studentId,
                                              @RequestBody DepartmentAssignRequest request,
                                              Authentication authentication) {
        if (request == null || (request.getDepartmentId() == null && request.getCompanyId() == null)) {
            return ResponseEntity.badRequest().body(CompanyDepartments.CHOOSE);
        }

        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) {
            return ResponseEntity.status(403).body("Coordinator profile not found.");
        }

        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) {
            return ResponseEntity.notFound().build();
        }
        if (!owns(coordinator, student)) {
            return ResponseEntity.status(403).body("You can only manage your own students.");
        }

        // Nasa PlacementService ang mga tuntunin (iisa para sa Students page at sa mga report)
        try {
            Long departmentId = request.getDepartmentId();
            if (request.getCompanyId() != null) {
                // Batch 17: iisang tuntunin (may department → pumili; wala → company lang)
                Company company = companyRepository.findById(request.getCompanyId()).orElse(null);
                if (company == null || company.isHiddenRequest()
                        || !company.getCoordinator().getId().equals(coordinator.getId())) {
                    return ResponseEntity.badRequest().body("That company wasn't found.");
                }
                departmentId = companyDepartments.resolve(company, departmentId, request.getSlots()).getId();
            }
            return ResponseEntity.ok(placementService.assign(coordinator, student, departmentId,
                    PlacementHistory.ASSIGN, request.getReason()));
        } catch (ActionException e) {
            // Batch 17: walang maiiwan (hal. ang N/A na kagagawa lang) kapag hindi natuloy
            org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return e.toResponse();
        }
    }

    @DeleteMapping("/{studentId}/department")
    @Transactional
    public ResponseEntity<?> removeDepartment(@PathVariable Long studentId, Authentication authentication) {
        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) {
            return ResponseEntity.status(403).body("Coordinator profile not found.");
        }

        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) {
            return ResponseEntity.notFound().build();
        }
        if (!owns(coordinator, student)) {
            return ResponseEntity.status(403).body("You can only manage your own students.");
        }

        // Kung wala namang naka-assign, ituring na tapos na (para mag-sync ang UI)
        if (student.getDepartment() == null) {
            return ResponseEntity.ok(new AssignmentResultResponse(null, null, null));
        }

        // Iisang tuntunin (Batch 11): sarado ang panahon sa kasaysayan at bumabalik sa Approved, kaya walang
        // Deployed na walang company. Hindi puwede sa Completed.
        try {
            deploymentService.remove(coordinator, student, null, null);
        } catch (ActionException e) {
            return e.toResponse();
        }

        return ResponseEntity.ok(new AssignmentResultResponse(null, null, null));
    }

    @PatchMapping("/{studentId}/moa")
    @Transactional
    public ResponseEntity<?> updateMoa(@PathVariable Long studentId,
                                       @RequestBody MoaRequest request,
                                       Authentication authentication) {
        String key = request == null || request.getStatus() == null
                ? "" : request.getStatus().trim().toUpperCase();

        String stored;
        if (key.equals("RELEASED")) {
            stored = "Released";
        } else if (key.equals("NOT_RELEASED")) {
            stored = "Not Released";
        } else {
            return ResponseEntity.badRequest().body("Status must be RELEASED or NOT_RELEASED.");
        }

        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) {
            return ResponseEntity.status(403).body("Coordinator profile not found.");
        }

        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) {
            return ResponseEntity.notFound().build();
        }
        if (!owns(coordinator, student)) {
            return ResponseEntity.status(403).body("You can only manage your own students.");
        }

        student.setMoaStatus(stored);
        studentRepository.save(student);

        return ResponseEntity.ok(Map.of("moaStatus", stored));
    }

    @PatchMapping("/{studentId}/complete")
    @Transactional
    public ResponseEntity<?> completeOjt(@PathVariable Long studentId,
                                        @RequestBody CompleteOjtRequest request,
                                        Authentication authentication) {
        String raw = request == null || request.completedDate() == null ? "" : request.completedDate().trim();
        if (raw.isEmpty()) {
            return ResponseEntity.badRequest().body("Please enter the completion date.");
        }

        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) {
            return ResponseEntity.status(403).body("Coordinator profile not found.");
        }

        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) {
            return ResponseEntity.notFound().build();
        }
        if (!owns(coordinator, student)) {
            return ResponseEntity.status(403).body("You can only manage your own students.");
        }

        // Nasa OjtCompletionService ang pagsusuri at pagsulat (iisa para sa Students page at sa mga report)
        try {
            java.time.LocalDate completed = ojtCompletionService.checkDate(student, raw);
            ojtCompletionService.complete(student, completed);
            return ResponseEntity.ok(Map.of("status", "Completed", "completedDate", completed.toString()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PatchMapping("/{studentId}/employment")
    @Transactional
    public ResponseEntity<?> updateEmployment(@PathVariable Long studentId,
                                            @RequestBody Map<String, String> body,
                                            Authentication authentication) {
        if (body == null || body.isEmpty()) {
            return ResponseEntity.badRequest().body("Nothing to update.");
        }

        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) {
            return ResponseEntity.status(403).body("Coordinator profile not found.");
        }

        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) {
            return ResponseEntity.notFound().build();
        }
        if (!owns(coordinator, student)) {
            return ResponseEntity.status(403).body("You can only manage your own students.");
        }
        if (!"Completed".equalsIgnoreCase(student.getStatus())) {
            return ResponseEntity.badRequest().body("Complete the student's OJT first.");
        }

        if (body.containsKey("hiredDate")) {
            String raw = body.get("hiredDate") == null ? "" : body.get("hiredDate").trim();

            if (raw.isEmpty()) {
                student.setHiredDate(null);
            } else {
                LocalDate hired;
                try {
                    hired = LocalDate.parse(raw);
                } catch (DateTimeParseException e) {
                    return ResponseEntity.badRequest().body("Date must look like 2026-05-04.");
                }

                if (hired.isAfter(LocalDate.now())) {
                    return ResponseEntity.badRequest().body("The hired date can't be in the future.");
                }
                if (hired.getYear() < 2000) {
                    return ResponseEntity.badRequest().body("Please enter a valid hired date.");
                }

                String completedRaw = student.getCompletedDate();
                if (completedRaw != null && completedRaw.length() >= 10) {
                    try {
                        LocalDate completed = LocalDate.parse(completedRaw.substring(0, 10));
                        if (hired.isBefore(completed)) {
                            return ResponseEntity.badRequest().body(
                                    "The hired date can't be earlier than the completion date (" + completed + ").");
                        }
                    } catch (DateTimeParseException ignored) {
                        // hindi mabasa ang completed date, laktawan ang pagsusuri
                    }
                }

                student.setHiredDate(hired);
            }
        }

        if (body.containsKey("jobRelated")) {
            String raw = body.get("jobRelated");
            boolean clear = raw == null || raw.isBlank();
            String stored = clear ? null : EmploymentValues.jobStored(raw);

            if (!clear && stored == null) {
                return ResponseEntity.badRequest()
                        .body("Job relation must be RELATED, SOMEWHAT_RELATED, or UNRELATED.");
            }
            student.setJobRelatedToCourse(stored);
        }

        if (body.containsKey("employabilityLevel")) {
            String raw = body.get("employabilityLevel");
            boolean clear = raw == null || raw.isBlank();
            String stored = clear ? null : EmploymentValues.levelStored(raw);

            if (!clear && stored == null) {
                return ResponseEntity.badRequest()
                        .body("Employability must be HIGH, AVERAGE, or LOW.");
            }
            student.setEmployabilityLevel(stored);
        }

        studentRepository.save(student);

        Map<String, Object> result = new HashMap<>();
        result.put("hiredDate", student.getHiredDate() == null ? null : student.getHiredDate().toString());
        result.put("jobRelated", EmploymentValues.jobKey(student.getJobRelatedToCourse()));
        result.put("employabilityLevel", EmploymentValues.levelKey(student.getEmployabilityLevel()));
        return ResponseEntity.ok(result);
    }

    @DeleteMapping("/{studentId}/complete")
    @Transactional
    public ResponseEntity<?> revertCompletion(@PathVariable Long studentId, Authentication authentication) {
        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) {
            return ResponseEntity.status(403).body("Coordinator profile not found.");
        }

        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) {
            return ResponseEntity.notFound().build();
        }
        if (!owns(coordinator, student)) {
            return ResponseEntity.status(403).body("You can only manage your own students.");
        }
        if (!"Completed".equalsIgnoreCase(student.getStatus())) {
            return ResponseEntity.badRequest().body("This student isn't marked as completed.");
        }

        // Walang company (hal. inalis noon): Approved, para walang Deployed na walang company
        student.setStatus(student.getDepartment() == null ? "Approved" : "Deployed");
        student.setCompletedDate(null);
        student.setHiredDate(null);
        student.setJobRelatedToCourse(null);
        student.setEmployabilityLevel(null);
        studentRepository.save(student);

        // Buksan ulit ang placement na isinara ng pag-complete
        placementHistory.reopen(student);

        Map<String, Object> result = new HashMap<>();
        result.put("status", student.getStatus());
        result.put("completedDate", null);
        return ResponseEntity.ok(result);
    }

    // ---------------------------------------------------------------------
    // Petsa at oras ng pag-deploy, at period of training (puwedeng baguhin anumang oras)
    // ---------------------------------------------------------------------

    public record DeploymentRequest(String deployedAt) {}

    public record TrainingPeriodRequest(String from, String to, String reason) {}

    @PatchMapping("/{studentId}/deployment")
    @Transactional
    public ResponseEntity<?> updateDeployment(@PathVariable Long studentId, @RequestBody(required = false) DeploymentRequest body,
                                              Authentication authentication) {
        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) return ResponseEntity.notFound().build();
        if (!owns(coordinator, student)) return ResponseEntity.status(403).body("You can only manage your own students.");
        String status = student.getStatus() == null ? "" : student.getStatus().trim();
        if (!status.equalsIgnoreCase("Deployed") && !status.equalsIgnoreCase("Completed")) {
            return ResponseEntity.status(409).body("Only Deployed or Completed students have a deploy date.");
        }
        if (body == null || body.deployedAt() == null || body.deployedAt().isBlank()) {
            return ResponseEntity.badRequest().body("Please enter the deploy date and time.");
        }
        try {
            DeployDates.apply(student, DeployDates.resolve(body.deployedAt(), java.time.LocalDateTime.now()));
        } catch (ActionException e) {
            return ResponseEntity.status(e.getStatus()).body(e.getMessage());
        }
        studentRepository.save(student);
        return ResponseEntity.ok(Map.of("deployedAt", DeployDates.display(student)));
    }

    @PatchMapping("/{studentId}/training-period")
    @Transactional
    public ResponseEntity<?> updateTrainingPeriod(@PathVariable Long studentId, @RequestBody(required = false) TrainingPeriodRequest body,
                                                  Authentication authentication) {
        Coordinator coordinator = currentCoordinator(authentication);
        if (coordinator == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) return ResponseEntity.notFound().build();
        if (!owns(coordinator, student)) return ResponseEntity.status(403).body("You can only manage your own students.");
        if (body == null) return ResponseEntity.badRequest().body("Request body is required.");

        // Iisang tuntunin sa lahat ng nagtatakda ng petsa ng training (end >= start, kasaysayan, talaan)
        try {
            trainingDates.checkPeriod(coordinator, student, body.from(), body.to(), body.reason()).run();
        } catch (ActionException e) {
            return ResponseEntity.status(e.getStatus()).body(e.getMessage());
        }
        Map<String, Object> out = new HashMap<>();
        out.put("from", TrainingPeriod.from(student));
        out.put("to", TrainingPeriod.to(student));
        return ResponseEntity.ok(out);
    }

    private Coordinator currentCoordinator(Authentication authentication) {
        return coordinatorRepository.findByUserEmail(authentication.getName()).orElse(null);
    }

    private boolean owns(Coordinator coordinator, Student student) {
        return student.getCoordinator().getId().equals(coordinator.getId());
    }

}
package com.iodev.practicum.controller;

import com.iodev.practicum.dto.CompanyManagementDtos.CompanyDeployments;
import com.iodev.practicum.dto.CompanyManagementDtos.DeployRequest;
import com.iodev.practicum.dto.CompanyManagementDtos.DeployableStudent;
import com.iodev.practicum.dto.CompanyManagementDtos.DeploymentDepartment;
import com.iodev.practicum.dto.CompanyManagementDtos.DeploymentRow;
import com.iodev.practicum.dto.CompanyManagementDtos.RemoveRequest;
import com.iodev.practicum.dto.CompanyManagementDtos.RemoveResult;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.DeploymentQueries;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.CompanyDepartments;
import com.iodev.practicum.service.DeployDates;
import com.iodev.practicum.service.DeploymentService;
import com.iodev.practicum.service.SupervisorResolver;
import com.iodev.practicum.service.TrainingPeriod;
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
 * Companies → "Deployed students": sino ang deployed sa isang company, at ang pag-deploy o pag-alis.
 * Ang coordinator ay laging galing sa login; sariling company at student lang.
 */
@RestController
@RequestMapping("/api/coordinator/companies/{companyId}")
public class CompanyDeploymentsController {

    private static final int DEPLOYABLE_LIMIT = 50;

    @Autowired private CompanyDepartments companyDepartments;
    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private StudentRepository studentRepository;
    @Autowired private DeploymentQueries deploymentQueries;
    @Autowired private DeploymentService deploymentService;

    @GetMapping("/deployments")
    @Transactional(readOnly = true)
    public ResponseEntity<?> list(@PathVariable Long companyId, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        Company company = owned(companyId, coordinator);
        if (company == null) return ResponseEntity.notFound().build();

        Long semesterId = company.getSemester().getId();
        // Batch 17: kapag may totoong department, hindi na inaalok ang N/A (company lang)
        boolean hasDepartments = companyDepartments.hasDepartments(companyId);
        List<DeploymentRow> deployed = new ArrayList<>();
        List<DeploymentRow> assigned = new ArrayList<>();
        Map<Long, Long> filled = new HashMap<>();
        for (Student s : deploymentQueries.placed(coordinator.getId(), semesterId)) {
            if (!s.getDepartment().getCompany().getId().equals(companyId)) continue;
            filled.merge(s.getDepartment().getId(), 1L, Long::sum);
            (DeploymentQueries.isDeployed(s) ? deployed : assigned).add(row(s, hasDepartments));
        }

        List<DeploymentDepartment> departments = departmentRepository.findAllByCompanyIds(List.of(companyId)).stream()
                .filter(d -> !Boolean.TRUE.equals(d.getIsArchived()))
                .filter(d -> !hasDepartments || !CompanyDepartments.isPlaceholder(d))
                .filter(d -> d.getStatus() == null || "approved".equalsIgnoreCase(d.getStatus().trim()))
                .sorted(Comparator.comparing(d -> label(d.getName()), String.CASE_INSENSITIVE_ORDER))
                .map(d -> new DeploymentDepartment(d.getId(), label(d.getName()),
                        d.getSlots() == null ? 0 : d.getSlots(), filled.getOrDefault(d.getId(), 0L)))
                .toList();

        return ResponseEntity.ok(new CompanyDeployments(companyId, company.getName(), departments, deployed, assigned,
                hasDepartments, companyDepartments.companySlots(companyId)));
    }

    /** Puwedeng i-deploy dito: Approved na walang company; transfer=true = kasama ang Deployed sa ibang company */
    @GetMapping("/deployable")
    @Transactional(readOnly = true)
    public ResponseEntity<?> deployable(@PathVariable Long companyId, @RequestParam(required = false) String q,
                                        @RequestParam(defaultValue = "false") boolean transfer,
                                        Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        Company company = owned(companyId, coordinator);
        if (company == null) return ResponseEntity.notFound().build();

        String query = q == null ? "" : q.trim().toLowerCase();
        List<DeployableStudent> out = new ArrayList<>();
        for (Student s : studentRepository.findForTracking(coordinator.getId(), company.getSemester().getId())) {
            String st = s.getStatus() == null ? "" : s.getStatus().trim().toLowerCase();
            Department d = s.getDepartment();
            boolean free = st.equals("approved") && d == null;
            boolean elsewhere = transfer && (st.equals("deployed") || st.equals("approved")) && d != null
                    && !d.getCompany().getId().equals(companyId);
            if (!free && !elsewhere) continue;
            if (!query.isEmpty() && !(nz(s.getLastname()) + " " + nz(s.getFirstname()) + " " + nz(s.getStudentNumber()))
                    .toLowerCase().contains(query)) continue;
            out.add(new DeployableStudent(s.getId(), s.getStudentNumber(), name(s), s.getSubjectCode(), s.getStatus(),
                    d == null ? null : d.getCompany().getName()));
            if (out.size() >= DEPLOYABLE_LIMIT) break;
        }
        return ResponseEntity.ok(out);
    }

    @PostMapping("/deployments")
    @Transactional
    public ResponseEntity<?> deploy(@PathVariable Long companyId, @RequestBody DeployRequest request,
                                    Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        if (owned(companyId, coordinator) == null) return ResponseEntity.notFound().build();
        if (request == null || request.studentId() == null) return ResponseEntity.badRequest().body("Choose a student.");

        Student student = studentRepository.findById(request.studentId()).orElse(null);
        if (student == null) return ResponseEntity.notFound().build();
        try {
            deploymentService.deploy(coordinator, student, companyId, request.departmentId(), request.slots(),
                    request.deployedAt(), request.startDate(), request.reason());
        } catch (ActionException e) {
            // Batch 17: walang maiiwan (hal. ang N/A na kagagawa lang) kapag hindi natuloy
            org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return e.toResponse();
        }
        return ResponseEntity.ok(row(student, companyDepartments.hasDepartments(companyId)));
    }

    /** POST (hindi DELETE) dahil may opsyonal na dahilan sa body */
    @PostMapping("/deployments/{studentId}/remove")
    @Transactional
    public ResponseEntity<?> remove(@PathVariable Long companyId, @PathVariable Long studentId,
                                    @RequestBody(required = false) RemoveRequest request,
                                    Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        if (owned(companyId, coordinator) == null) return ResponseEntity.notFound().build();

        Student student = studentRepository.findById(studentId).orElse(null);
        if (student == null) return ResponseEntity.notFound().build();
        try {
            deploymentService.remove(coordinator, student, companyId, request == null ? null : request.reason());
        } catch (ActionException e) {
            return e.toResponse();
        }
        return ResponseEntity.ok(new RemoveResult(student.getStatus()));
    }

    // ---------------------------------------------------------------------

    /** hasDepartments: kung may totoong department ang company (Batch 17: "—" o "No department yet" para sa N/A) */
    static DeploymentRow row(Student s, boolean hasDepartments) {
        Department d = s.getDepartment();
        return new DeploymentRow(s.getId(), s.getStudentNumber(), name(s), s.getSubjectCode(),
                d == null ? null : d.getId(), CompanyDepartments.screenLabel(d, hasDepartments), s.getStatus(),
                DeployDates.display(s), TrainingPeriod.from(s), TrainingPeriod.to(s));
    }

    /** "CRUZ, Juan P." */
    static String name(Student s) {
        String mi = s.getMiddleInitial() == null || s.getMiddleInitial().isBlank() ? ""
                : " " + s.getMiddleInitial().trim().replaceAll("\\.?$", ".");
        return nz(s.getLastname()) + ", " + nz(s.getFirstname()) + mi;
    }

    private static String label(String department) {
        return SupervisorResolver.departmentLabel(department);
    }

    /** Sariling company lang, hindi archived na hiling; null = hindi makikita (404, hindi sinasabi kung kanino) */
    private Company owned(Long companyId, Coordinator coordinator) {
        Company c = companyRepository.findById(companyId).orElse(null);
        if (c == null || c.isHiddenRequest() || !c.getCoordinator().getId().equals(coordinator.getId())) return null;
        return c;
    }

    private Coordinator current(Authentication authentication) {
        return coordinatorRepository.findByUserEmail(authentication.getName()).orElse(null);
    }

    private static ResponseEntity<?> noProfile() {
        return ResponseEntity.status(403).body("Coordinator profile not found.");
    }

    private static String nz(String v) {
        return v == null ? "" : v.trim();
    }
}

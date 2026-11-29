package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentDepartmentHistory;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentDepartmentHistoryRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

/**
 * Status ng student sa placement: For Approval, Approved, Deployed (Completed ay hiwalay na proseso).
 * - For Approval: makikita lang ng student ang mga company.
 * - Approved: puwede nang mag-apply o mag-request ng company at department.
 * - Deployed: tinanggap ang application, o ang coordinator mismo ang nag-assign ng company.
 */
@RestController
@RequestMapping("/api/coordinator/placement")
public class PlacementStatusController {

    private static final Map<String, String> STORED = Map.of(
            "FOR_APPROVAL", "For Approval",
            "APPROVED", "Approved",
            "DEPLOYED", "Deployed");

    /** deployedAt: opsyonal na petsa at oras ng pag-deploy (galing sa dialog); wala = ngayon */
    /** context: "pre" = galing sa Pre-deployment tab, kung saan Approved at Deployed lang ang puwede */
    public record StatusRequest(Long studentId, String status, Boolean removePlacement, String deployedAt,
                                String context) {}

    public static final String PRE_ONLY = "On the Pre-deployment tab the status can only be Approved or Deployed.";
    public record StatusResult(String status, boolean placementRemoved) {}

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private StudentRepository studentRepository;
    @Autowired private com.iodev.practicum.service.PlacementHistory placementHistory;

    @PatchMapping("/status")
    @Transactional
    public ResponseEntity<?> update(@RequestBody StatusRequest request, Authentication authentication) {
        if (request == null || request.studentId() == null) return bad("Student is required.");

        String stored = STORED.get(upper(request.status()));
        if (stored == null) return bad("Status must be FOR_APPROVAL, APPROVED, or DEPLOYED.");
        boolean pre = "pre".equalsIgnoreCase(request.context() == null ? "" : request.context().trim());
        if (pre && stored.equals("For Approval")) return bad(PRE_ONLY);

        Coordinator coordinator = coordinatorRepository.findByUserEmail(authentication.getName()).orElse(null);
        if (coordinator == null) return ResponseEntity.status(403).body("Coordinator profile not found.");

        Student student = studentRepository.findById(request.studentId()).orElse(null);
        if (student == null) return ResponseEntity.status(404).body("Student not found.");
        if (!student.getCoordinator().getId().equals(coordinator.getId())) {
            return ResponseEntity.status(403).body("You can only update your own students.");
        }
        if ("Completed".equalsIgnoreCase(student.getStatus())) {
            return ResponseEntity.status(409).body("This student has completed the OJT. Revert to Deployed first.");
        }
        // Sa Pre-deployment tab: ang For Approval (o hindi kilala) ay inaaprubahan muna sa Initial tab
        if (pre && !"approved".equalsIgnoreCase(trim(student.getStatus())) && !"deployed".equalsIgnoreCase(trim(student.getStatus()))) {
            return ResponseEntity.status(409).body("Approve this student in the Initial tab first.");
        }

        boolean removed = false;
        if (stored.equals("Deployed")) {
            if (student.getDepartment() == null) {
                return bad("Assign a company to this student before marking them as Deployed.");
            }
        } else if (student.getDepartment() != null) {
            if (!Boolean.TRUE.equals(request.removePlacement())) {
                return ResponseEntity.status(409)
                        .body("This student is placed in a company. Setting this status removes the placement.");
            }
            endPlacement(student);
            removed = true;
        }

        if (stored.equals("Deployed") && com.iodev.practicum.service.DeployDates.entersDeployed(student.getStatus())) {
            try {
                com.iodev.practicum.service.DeployDates.apply(student, com.iodev.practicum.service.DeployDates
                        .resolve(request.deployedAt(), java.time.LocalDateTime.now()));
            } catch (com.iodev.practicum.service.ActionException e) {
                return ResponseEntity.status(e.getStatus()).body(e.getMessage());
            }
        }
        student.setStatus(stored);
        studentRepository.save(student);
        return ResponseEntity.ok(new StatusResult(stored, removed));
    }

    private void endPlacement(Student student) {
        placementHistory.end(student, new Timestamp(System.currentTimeMillis()),
                com.iodev.practicum.service.PlacementHistory.UNASSIGNED);
        student.setDepartment(null);
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String upper(String value) {
        return value == null ? "" : value.trim().toUpperCase().replace(' ', '_');
    }

    private ResponseEntity<?> bad(String message) {
        return ResponseEntity.badRequest().body(message);
    }
}

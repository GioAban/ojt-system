package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.service.StudentWorkService;
import com.iodev.practicum.service.SubmissionHistory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Batch 30: ang kasaysayan ng turn in / unsubmit / resubmit ng isang student sa isang gawain, para sa coordinator
 * (sariling students lang).
 */
@RestController
@RequestMapping("/api/coordinator/submission-history")
public class SubmissionHistoryController {

    private final CoordinatorRepository coordinators;
    private final StudentRepository students;
    private final SubmissionHistory history;

    public SubmissionHistoryController(CoordinatorRepository coordinators, StudentRepository students,
                                       SubmissionHistory history) {
        this.coordinators = coordinators;
        this.students = students;
        this.history = history;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> get(@RequestParam String scope, @RequestParam Long refId, @RequestParam Long studentId,
                                 Authentication auth) {
        if (!StudentWorkService.validScope(scope)) return ResponseEntity.badRequest().body("Unknown kind.");
        Coordinator c = coordinators.findByUserEmail(auth.getName()).orElse(null);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        Student s = students.findById(studentId).orElse(null);
        if (s == null || s.getCoordinator() == null || !s.getCoordinator().getId().equals(c.getId())) {
            return ResponseEntity.status(404).body("Not found.");
        }
        return ResponseEntity.ok(history.lines(s.getId(), scope, refId));
    }
}

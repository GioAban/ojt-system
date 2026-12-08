package com.iodev.practicum.controller;

import com.iodev.practicum.dto.SemesterRequest;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.repository.SemesterRepository;
import com.iodev.practicum.util.SemesterNames;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/semesters")
public class SemesterController {

    @Autowired
    private SemesterRepository semesterRepository;

    @Autowired
    private com.iodev.practicum.service.BuiltInRequirementService builtInRequirements;

    @GetMapping
    public List<Semester> getAll() {
        return semesterRepository.findAll(Sort.by(Sort.Direction.DESC, "id"));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<?> create(@RequestBody SemesterRequest request) {
        // Batch 24: ang tatlong term o "Other" (sariling pangalan + school year)
        SemesterNames.Result checked = SemesterNames.check(request == null ? null : request.getSemester());
        if (!checked.ok()) {
            return ResponseEntity.badRequest().body(checked.error());
        }
        String name = checked.name();
        if (semesterRepository.existsBySemesterIgnoreCase(name)) {
            return ResponseEntity.status(409).body("That semester already exists.");
        }

        Semester semester = new Semester();
        semester.setSemester(name);
        semester.setIsArchived(false);
        // Ang pinakaunang semester ay awtomatikong magiging default
        semester.setIsDefault(semesterRepository.count() == 0);
        Semester saved = semesterRepository.save(semester);
        builtInRequirements.ensureFor(saved);
        return ResponseEntity.ok(saved);
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<?> update(@PathVariable Long id, @RequestBody SemesterRequest request) {
        Semester semester = semesterRepository.findById(id).orElse(null);
        if (semester == null) {
            return ResponseEntity.notFound().build();
        }

        SemesterNames.Result checked = SemesterNames.check(request == null ? null : request.getSemester());
        if (!checked.ok()) {
            return ResponseEntity.badRequest().body(checked.error());
        }
        String name = checked.name();
        if (semesterRepository.existsBySemesterIgnoreCaseAndIdNot(name, id)) {
            return ResponseEntity.status(409).body("That semester already exists.");
        }

        semester.setSemester(name);
        return ResponseEntity.ok(semesterRepository.save(semester));
    }

    @PatchMapping("/{id}/default")
    @Transactional
    public ResponseEntity<?> setDefault(@PathVariable Long id) {
        Semester semester = semesterRepository.findById(id).orElse(null);
        if (semester == null) {
            return ResponseEntity.notFound().build();
        }
        if (Boolean.TRUE.equals(semester.getIsArchived())) {
            return ResponseEntity.badRequest().body("Restore this semester before setting it as default.");
        }
        if (Boolean.TRUE.equals(semester.getIsDefault())) {
            return ResponseEntity.ok(semester);
        }

        semesterRepository.clearDefault();
        Semester fresh = semesterRepository.findById(id).orElseThrow();
        fresh.setIsDefault(true);
        return ResponseEntity.ok(semesterRepository.save(fresh));
    }

    @PatchMapping("/{id}/archive")
    @Transactional
    public ResponseEntity<?> archive(@PathVariable Long id) {
        Semester semester = semesterRepository.findById(id).orElse(null);
        if (semester == null) {
            return ResponseEntity.notFound().build();
        }
        if (Boolean.TRUE.equals(semester.getIsDefault())) {
            return ResponseEntity.badRequest()
                    .body("The default semester can't be archived. Set another semester as default first.");
        }

        semester.setIsArchived(true);
        return ResponseEntity.ok(semesterRepository.save(semester));
    }

    @PatchMapping("/{id}/restore")
    @Transactional
    public ResponseEntity<?> restore(@PathVariable Long id) {
        Semester semester = semesterRepository.findById(id).orElse(null);
        if (semester == null) {
            return ResponseEntity.notFound().build();
        }

        semester.setIsArchived(false);
        return ResponseEntity.ok(semesterRepository.save(semester));
    }
}

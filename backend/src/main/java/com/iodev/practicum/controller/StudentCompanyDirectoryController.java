package com.iodev.practicum.controller;

import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.StudentDirectoryService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;

/**
 * Batch 19: Companies directory ng student (basa lang, walang pag-apply). Ang /api/student/** ay STUDENT lang
 * (SecurityConfig) at hinaharang ng PasswordChangeRequiredFilter ang account na hindi pa tapos ang setup.
 */
@RestController
@RequestMapping("/api/student/company-directory")
public class StudentCompanyDirectoryController {

    public static final int LIMIT = 60;
    public static final long ONE_MINUTE = 60_000;
    public static final String SLOW_DOWN = "Please wait a moment and try again.";

    private final StudentManagementRepository students;
    private final StudentDirectoryService directory;
    private final RateLimiter limiter;

    public StudentCompanyDirectoryController(StudentManagementRepository students, StudentDirectoryService directory,
                                             RateLimiter limiter) {
        this.students = students;
        this.directory = directory;
        this.limiter = limiter;
    }

    @GetMapping
    public ResponseEntity<?> list(Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        if (!limiter.allow("student-directory:" + s.getId(), LIMIT, ONE_MINUTE)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(SLOW_DOWN);
        }
        return ResponseEntity.ok(directory.list(s));
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> one(@PathVariable Long id, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        if (!limiter.allow("student-directory:" + s.getId(), LIMIT, ONE_MINUTE)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(SLOW_DOWN);
        }
        return directory.one(s, id)
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private Student current(Authentication auth) {
        if (auth == null) return null;
        return students.findByEmail(auth.getName()).stream()
                .filter(x -> !Boolean.TRUE.equals(x.getIsArchived()))
                .max(Comparator.comparing(Student::getId))
                .orElse(null);
    }
}

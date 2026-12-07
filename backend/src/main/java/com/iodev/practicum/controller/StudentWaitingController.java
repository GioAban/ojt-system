package com.iodev.practicum.controller;

import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.StudentVerificationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Batch 22: ang screen ng student na tapos na ang setup pero naghihintay ng verification. Nasa /api/auth/** (bukas sa
 * SecurityConfig) pero ang waiting token (typ=setup, pur=waiting) LANG ang tinatanggap; ang setup token at ang
 * normal na session ay 401.
 */
@RestController
@RequestMapping("/api/auth/student/waiting")
public class StudentWaitingController {

    public record EmailBody(String email) {}

    private final StudentVerificationService verification;

    public StudentWaitingController(StudentVerificationService verification) {
        this.verification = verification;
    }

    @GetMapping
    public ResponseEntity<?> info(HttpServletRequest http) {
        try {
            return ResponseEntity.ok(verification.info(bearer(http)));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PostMapping("/resend")
    public ResponseEntity<?> resend(HttpServletRequest http) {
        try {
            return ResponseEntity.status(202).body(verification.resend(bearer(http), http.getRemoteAddr()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PostMapping("/email")
    public ResponseEntity<?> email(@RequestBody(required = false) EmailBody body, HttpServletRequest http) {
        try {
            return ResponseEntity.ok(verification.changeEmailByStudent(bearer(http), body == null ? null : body.email(),
                    http.getRemoteAddr()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    private static String bearer(HttpServletRequest http) {
        String h = http.getHeader("Authorization");
        return h != null && h.startsWith("Bearer ") ? h.substring(7) : null;
    }
}

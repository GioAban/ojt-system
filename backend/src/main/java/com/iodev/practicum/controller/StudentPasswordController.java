package com.iodev.practicum.controller;

import com.iodev.practicum.dto.StudentManagementDtos.ChangePasswordRequest;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.RegistrationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Ang student mismo ang nagpapalit ng password. Kailangang naka-login (JWT) at ang
 * authentication.getName() ay ang email ng student. Dito nawawala ang "must change password".
 * Ang nag-register gamit ang Google ay walang sariling password: "Set a password" (walang current password).
 */
@RestController
@RequestMapping("/api/student")
public class StudentPasswordController {

    @Autowired private StudentManagementRepository repository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private RateLimiter limiter;

    private static final long HOUR = 60 * 60_000;

    /** Set a password (Google account): ang bago lang at ang kumpirmasyon */
    public record SetPasswordRequest(String password, String confirmPassword) {}

    @PostMapping("/change-password")
    @Transactional
    public ResponseEntity<?> change(@RequestBody ChangePasswordRequest r, Authentication authentication) {
        if (authentication == null) return ResponseEntity.status(401).build();
        List<Student> found = repository.findByEmail(authentication.getName());
        if (found.isEmpty()) return ResponseEntity.status(403).body("Student account not found.");
        Student s = found.get(0);
        if (!s.isPasswordLogin()) {
            return ResponseEntity.status(409).body("You sign in with Google and have no password yet. Use Set a password.");
        }

        String current = r == null || r.currentPassword() == null ? "" : r.currentPassword();
        String next = r == null || r.newPassword() == null ? "" : r.newPassword();

        if (!passwordEncoder.matches(current, s.getPassword())) {
            return ResponseEntity.badRequest().body("Your current password is incorrect.");
        }
        if (next.length() < 8) return ResponseEntity.badRequest().body("New password must be at least 8 characters.");
        if (next.length() > 72) return ResponseEntity.badRequest().body("New password is too long (max 72 characters).");
        if (next.equals(current)) return ResponseEntity.badRequest().body("Choose a password different from the temporary one.");

        s.setPassword(passwordEncoder.encode(next));
        s.setTemporaryPassword(null);
        s.setMustChangePassword(false);
        repository.save(s);
        return ResponseEntity.ok().build();
    }

    /** Para sa Change password page: may sariling password ba, at naka-link ba sa Google */
    @GetMapping("/password/status")
    @Transactional(readOnly = true)
    public ResponseEntity<?> status(Authentication authentication) {
        if (authentication == null) return ResponseEntity.status(401).build();
        List<Student> found = repository.findByEmail(authentication.getName());
        if (found.isEmpty()) return ResponseEntity.status(403).body("Student account not found.");
        Student s = found.get(0);
        return ResponseEntity.ok(Map.of("passwordLogin", s.isPasswordLogin(),
                "googleLinked", s.getGoogleSub() != null && !s.getGoogleSub().isBlank()));
    }

    /**
     * Unang sariling password ng Google account (walang current password na hinihingi). Hindi binabago ang
     * password_changed_at: walang lumang password na kailangang patayin ang session, at hindi masisira ang
     * kasalukuyang login niya.
     */
    @PostMapping("/password/set")
    @Transactional
    public ResponseEntity<?> set(@RequestBody SetPasswordRequest r, Authentication authentication) {
        if (authentication == null) return ResponseEntity.status(401).build();
        List<Student> found = repository.findByEmail(authentication.getName());
        if (found.isEmpty()) return ResponseEntity.status(403).body("Student account not found.");
        Student s = found.get(0);
        if (s.isPasswordLogin()) return ResponseEntity.status(409).body("You already have a password. Use Change password.");
        if (!limiter.allow("student:set-password:" + s.getId(), 5, HOUR)) {
            return ResponseEntity.status(429).body("Too many attempts. Please try again later.");
        }
        String problem = RegistrationService.passwordProblemFor(r == null ? null : r.password(),
                r == null ? null : r.confirmPassword(), s.getStudentNumber());
        if (problem != null) return ResponseEntity.badRequest().body(problem);

        s.setPassword(passwordEncoder.encode(r.password()));
        s.setPasswordLogin(true);
        s.setTemporaryPassword(null);
        s.setMustChangePassword(false);
        repository.save(s);
        return ResponseEntity.ok().build();
    }
}

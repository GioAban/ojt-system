package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.StudentVerificationService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * Batch 22: ang setting na "How are your students verified?" at ang Verify / Resend link / Change email para sa isang
 * student. Lahat ay sinusuri ang owns() (sa service). Ang bulk ay nasa StudentBulkController (verify, resend-link).
 */
@RestController
@RequestMapping("/api/coordinator")
public class CoordinatorVerificationController {

    public record ModeBody(String mode, Boolean sendLinks) {}

    public record EmailBody(String email, Boolean sendLink) {}

    static final String TOO_MANY = "Too many changes at once. Wait a few minutes and try again.";

    private final CoordinatorRepository coordinators;
    private final StudentVerificationService verification;
    private final RateLimiter limiter;

    public CoordinatorVerificationController(CoordinatorRepository coordinators, StudentVerificationService verification,
                                             RateLimiter limiter) {
        this.coordinators = coordinators;
        this.verification = verification;
        this.limiter = limiter;
    }

    @GetMapping("/settings/verification")
    public ResponseEntity<?> settings(Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        return ResponseEntity.ok(verification.settings(c));
    }

    @PutMapping("/settings/verification")
    public ResponseEntity<?> changeMode(@RequestBody(required = false) ModeBody body, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        if (!limiter.allow("verify-mode:" + c.getId(), 10, 10 * 60_000)) return ResponseEntity.status(429).body(TOO_MANY);
        try {
            return ResponseEntity.ok(verification.changeMode(c, body == null ? null : body.mode(),
                    body == null || body.sendLinks() == null || body.sendLinks()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PostMapping("/student-management/{id:\\d+}/verify")
    @Transactional
    public ResponseEntity<?> verify(@PathVariable Long id, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        if (!allowed(c)) return ResponseEntity.status(429).body(TOO_MANY);
        try {
            return ResponseEntity.ok(verification.verify(c, id, null));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PostMapping("/student-management/{id:\\d+}/verify-link")
    @Transactional
    public ResponseEntity<?> resend(@PathVariable Long id, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        if (!allowed(c)) return ResponseEntity.status(429).body(TOO_MANY);
        try {
            return ResponseEntity.status(202).body(verification.resendByCoordinator(c, id, null));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PatchMapping("/student-management/{id:\\d+}/verify-email")
    @Transactional
    public ResponseEntity<?> changeEmail(@PathVariable Long id, @RequestBody(required = false) EmailBody body,
                                         Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        if (!allowed(c)) return ResponseEntity.status(429).body(TOO_MANY);
        try {
            return ResponseEntity.ok(verification.changeEmailByCoordinator(c, id, body == null ? null : body.email(),
                    body == null || body.sendLink() == null || body.sendLink()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    private boolean allowed(Coordinator c) {
        return limiter.allow("student-account:" + c.getId(), 60, 10 * 60_000);
    }

    private static ResponseEntity<?> noProfile() {
        return ResponseEntity.status(403).body("Coordinator profile not found.");
    }

    private Coordinator current(Authentication auth) {
        return auth == null ? null : coordinators.findByUserEmail(auth.getName()).orElse(null);
    }
}

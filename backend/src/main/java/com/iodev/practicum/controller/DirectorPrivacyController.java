package com.iodev.practicum.controller;

import com.iodev.practicum.model.Director;
import com.iodev.practicum.repository.DirectorRepository;
import com.iodev.practicum.service.PrivacyNoticeService;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.StudentSetupService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Batch 23: Settings → Privacy notice ng director (contact at retention ng Privacy Notice).
 * Director lang: ang /api/director/** ay hasRole("DIRECTOR") sa SecurityConfig, at tinitingnan ulit dito ang account.
 */
@RestController
@RequestMapping("/api/director/settings/privacy")
public class DirectorPrivacyController {

    private final DirectorRepository directors;
    private final PrivacyNoticeService privacy;
    private final RateLimiter limiter;

    public DirectorPrivacyController(DirectorRepository directors, PrivacyNoticeService privacy, RateLimiter limiter) {
        this.directors = directors;
        this.privacy = privacy;
        this.limiter = limiter;
    }

    @GetMapping
    public ResponseEntity<?> get(Authentication auth) {
        if (current(auth) == null) return forbidden();
        return ResponseEntity.ok(privacy.adminView());
    }

    @PutMapping
    public ResponseEntity<?> save(@RequestBody(required = false) PrivacyNoticeService.Input body, Authentication auth) {
        Director d = current(auth);
        if (d == null) return forbidden();
        if (!limiter.allow("privacy-notice:" + d.getId(), 30, 10 * 60_000)) return tooMany();
        try {
            return ResponseEntity.ok(privacy.save(d, body));
        } catch (StudentSetupService.FieldErrorsException e) {
            return e.errors().toResponse();
        }
    }

    @PostMapping("/clear-contact")
    public ResponseEntity<?> clearContact(Authentication auth) {
        Director d = current(auth);
        if (d == null) return forbidden();
        if (!limiter.allow("privacy-notice:" + d.getId(), 30, 10 * 60_000)) return tooMany();
        return ResponseEntity.ok(privacy.clearContact(d));
    }

    private Director current(Authentication auth) {
        return auth == null ? null : directors.findByEmail(auth.getName()).orElse(null);
    }

    private static ResponseEntity<?> forbidden() {
        return ResponseEntity.status(403).body("Only a director can change this.");
    }

    private static ResponseEntity<?> tooMany() {
        return ResponseEntity.status(429).body("Too many changes at once. Wait a few minutes and try again.");
    }
}

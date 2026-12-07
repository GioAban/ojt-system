package com.iodev.practicum.controller;

import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.StudentVerificationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Batch 22: ang link sa email ("Verify your OJT account"). Walang login; gumagana sa kahit anong device (ang token ang
 * patunay). Ang check ay hindi gumagamit ng link (ligtas sa mga link scanner); ang pindot lang ang nagve-verify.
 */
@RestController
@RequestMapping("/api/public/account-verify")
public class AccountVerifyController {

    static final long FIFTEEN_MINUTES = 15 * 60_000;

    public record TokenBody(String token) {}

    private final StudentVerificationService verification;
    private final RateLimiter limiter;

    public AccountVerifyController(StudentVerificationService verification, RateLimiter limiter) {
        this.verification = verification;
        this.limiter = limiter;
    }

    private boolean limited(HttpServletRequest http) {
        return !limiter.allow("ip:account-verify:" + http.getRemoteAddr(), 20, FIFTEEN_MINUTES);
    }

    private static final String TOO_MANY = "Too many tries. Wait 15 minutes and try again.";

    @PostMapping("/check")
    public ResponseEntity<?> check(@RequestBody(required = false) TokenBody body, HttpServletRequest http) {
        if (limited(http)) return ResponseEntity.status(429).body(TOO_MANY);
        return ResponseEntity.ok(verification.check(body == null ? null : body.token()));
    }

    @PostMapping("/confirm")
    public ResponseEntity<?> confirm(@RequestBody(required = false) TokenBody body, HttpServletRequest http) {
        if (limited(http)) return ResponseEntity.status(429).body(TOO_MANY);
        return ResponseEntity.ok(Map.of("result", verification.confirm(body == null ? null : body.token())));
    }

    @PostMapping("/not-me")
    public ResponseEntity<?> notMe(@RequestBody(required = false) TokenBody body, HttpServletRequest http) {
        if (limited(http)) return ResponseEntity.status(429).body(TOO_MANY);
        return ResponseEntity.ok(Map.of("result", verification.notMe(body == null ? null : body.token())));
    }
}

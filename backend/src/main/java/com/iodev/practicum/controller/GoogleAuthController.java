package com.iodev.practicum.controller;

import com.iodev.practicum.dto.AuthResponse;
import com.iodev.practicum.dto.StudentAccountDtos.GoogleSignInRequest;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.google.GoogleAuthException;
import com.iodev.practicum.service.google.GoogleAuthService;
import com.iodev.practicum.service.google.GoogleIdentity;
import com.iodev.practicum.service.google.GoogleNonceStore;
import com.iodev.practicum.service.google.GoogleSignInService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Google sign-in (Batch 10; /api/auth/** ay permitAll). Naka-off (404) hangga't walang GOOGLE_CLIENT_ID.
 * - GET  /api/auth/google/nonce: isang beses na nonce para sa Google button (laban sa replay).
 * - POST /api/auth/student/google: student lang; hindi gumagawa ng account.
 * Maluwag ang hangganan kada IP (iisang IP ang buong klase sa Wi-Fi ng paaralan; bawat bukas ng page ay isang
 * nonce); mas mahigpit kada Google account (sub).
 */
@RestController
@RequestMapping("/api/auth")
public class GoogleAuthController {

    private static final long TEN_MINUTES = 10 * 60_000;

    private final GoogleAuthService google;
    private final GoogleSignInService signIn;
    private final RateLimiter limiter;
    private final JwtUtil jwtUtil;

    public GoogleAuthController(GoogleAuthService google, GoogleSignInService signIn, RateLimiter limiter, JwtUtil jwtUtil) {
        this.google = google;
        this.signIn = signIn;
        this.limiter = limiter;
        this.jwtUtil = jwtUtil;
    }

    @GetMapping("/google/nonce")
    public ResponseEntity<?> nonce(HttpServletRequest http) {
        try {
            google.requireEnabled();
            if (!limiter.allow("ip:google-nonce:" + http.getRemoteAddr(), 600, TEN_MINUTES)) {
                throw GoogleAuthException.tooMany();
            }
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .body(Map.of("nonce", google.issueNonce(), "expiresIn", GoogleNonceStore.TTL_MS / 1000));
        } catch (GoogleAuthException e) {
            return ResponseEntity.status(e.getStatus()).body(e.body());
        }
    }

    @PostMapping("/student/google")
    public ResponseEntity<?> studentSignIn(@RequestBody(required = false) GoogleSignInRequest r, HttpServletRequest http) {
        try {
            google.requireEnabled();
            if (!limiter.allow("ip:google-login:" + http.getRemoteAddr(), 300, TEN_MINUTES)) {
                throw GoogleAuthException.tooMany();
            }
            GoogleIdentity id = google.verify(r == null ? null : r.credential(), r == null ? null : r.nonce());
            if (!limiter.allow("sub:google-login:" + id.sub(), 10, TEN_MINUTES)) {
                throw GoogleAuthException.tooMany();
            }
            Student s = signIn.signIn(id);
            String token = jwtUtil.generateToken(s.getEmail());
            return ResponseEntity.ok(new AuthResponse(token, s.getEmail(),
                    s.getFirstname() + " " + s.getLastname(), "STUDENT", null));
        } catch (GoogleAuthException e) {
            return ResponseEntity.status(e.getStatus()).body(e.body());
        }
    }
}

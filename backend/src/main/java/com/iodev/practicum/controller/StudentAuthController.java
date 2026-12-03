package com.iodev.practicum.controller;

import com.iodev.practicum.dto.AuthResponse;
import com.iodev.practicum.dto.LoginRequest;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.security.LoginIdentifierResolver;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.RegistrationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;

@RestController
@RequestMapping("/api/auth/student")
public class StudentAuthController {

    /*
     * Hangganan ng MALING subok lang (ang tamang login ay hindi binibilang), para sa student login lang.
     * Maluwag kada IP dahil iisang IP ang buong klase sa Wi-Fi ng paaralan; mas mahigpit kada account.
     * Ang coordinator/director login (/api/auth/login, /api/auth/director/login) ay hiwalay at hindi apektado.
     */
    static final int MAX_FAILS_PER_IP = 200;
    static final long IP_WINDOW_MS = 10 * 60_000;
    static final int MAX_FAILS_PER_ACCOUNT = 20;
    static final long ACCOUNT_WINDOW_MS = 15 * 60_000;
    static final String TOO_MANY = "Too many sign-in attempts. Please wait a few minutes and try again.";

    @Autowired
    private RateLimiter limiter;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private StudentRegistrationRepository registrations;

    @Autowired
    private LoginIdentifierResolver loginIdentifierResolver;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtil jwtUtil;

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request, HttpServletRequest http) {
        String password = request.getPassword() == null ? "" : request.getPassword();
        // Email o Student ID ang inilagay; ginagawang email dito
        String input = request.getEmail() == null ? "" : request.getEmail().trim();
        String ipKey = "ip:student-login:" + http.getRemoteAddr();
        String accountKey = "account:student-login:" + input.toLowerCase(Locale.ROOT);
        if (limiter.over(ipKey, MAX_FAILS_PER_IP, IP_WINDOW_MS)
                || (!input.isEmpty() && limiter.over(accountKey, MAX_FAILS_PER_ACCOUNT, ACCOUNT_WINDOW_MS))) {
            return ResponseEntity.status(429).body(TOO_MANY);
        }
        ResponseEntity<?> result = attempt(input, password);
        if (result.getStatusCode().value() == 401) {
            limiter.record(ipKey);
            if (!input.isEmpty()) limiter.record(accountKey);
        }
        return result;
    }

    private ResponseEntity<?> attempt(String input, String password) {
        String email = loginIdentifierResolver.resolveEmail(input);
        Student student = email == null || email.isEmpty() ? null : studentRepository.findByEmail(email).orElse(null);
        // Batch 14: ang Not registered na may email (datos lang) ay parang walang account
        if (student != null && !student.isRegistered()) student = null;

        if (student == null) {
            // Nag-register pero hindi pa verified (o na-reject): ipaalam lang kapag tama ang password,
            // para walang malaman ang ibang tao tungkol sa registration
            if (!input.isEmpty()) {
                // Pinakabago muna; hanggang 5 lang para hindi mabagal ang BCrypt
                for (StudentRegistration r : registrations.findForLogin(input).stream().limit(5).toList()) {
                    if (passwordEncoder.matches(password, r.getPasswordHash())) {
                        return ResponseEntity.status(403).body(RegistrationService.loginMessage(r));
                    }
                }
            }
            return ResponseEntity.status(401).body("Invalid email or password.");
        }

        if (!passwordEncoder.matches(password, student.getPassword())) {
            return ResponseEntity.status(401).body("Invalid email or password.");
        }
        if (Boolean.TRUE.equals(student.getIsArchived())) {
            // Na-revoke ng coordinator: sabihin lang kapag tama ang password (kagaya ng rejected na registration)
            if (student.getAccessRevokedAt() != null) {
                String reason = student.getAccessRevokeReason() == null ? "" : " Reason: " + student.getAccessRevokeReason();
                return ResponseEntity.status(403).body("Your coordinator removed your access to the OJT System." + reason
                        + " If you think this is a mistake, contact your coordinator.");
            }
            return ResponseEntity.status(401).body("Invalid email or password.");
        }

        String token = jwtUtil.generateToken(student.getEmail());
        String fullname = student.getFirstname() + " " + student.getLastname();
        return ResponseEntity.ok(new AuthResponse(token, student.getEmail(), fullname, "STUDENT", null));
    }
}

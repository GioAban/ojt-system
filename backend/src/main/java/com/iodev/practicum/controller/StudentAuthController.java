package com.iodev.practicum.controller;

import com.iodev.practicum.dto.AuthResponse;
import com.iodev.practicum.dto.LoginRequest;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentAccountEvent;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.security.LoginIdentifierResolver;
import com.iodev.practicum.service.AccountEvents;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.RegistrationService;
import com.iodev.practicum.util.DefaultPassword;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/auth/student")
public class StudentAuthController {

    /*
     * Hangganan ng MALING subok lang (ang tamang login ay hindi binibilang), para sa student login lang.
     * Maluwag kada IP dahil iisang IP ang buong klase sa Wi-Fi ng paaralan; mas mahigpit kada account.
     * Batch 16: walang mas mahigpit na hangganan para sa pansamantalang password: nakukuwenta naman ito, at ang
     * mas mababang hangganan ay magpapahintulot lang sa kaklase na i-lock ang totoong student.
     */
    static final int MAX_FAILS_PER_IP = 200;
    static final long IP_WINDOW_MS = 10 * 60_000;
    static final int MAX_FAILS_PER_ACCOUNT = 20;
    static final long ACCOUNT_WINDOW_MS = 15 * 60_000;
    public static final String TOO_MANY = "Too many tries. Wait 15 minutes, or ask your coordinator.";

    /** Gaano katagal gumagana ang setup token (sapat para sa isang form sa mabagal na koneksyon) */
    public static final long SETUP_TOKEN_MS = 30 * 60_000;

    public static final String INVALID = "Invalid Student ID/email or password.";
    public static final String EXPIRED = "Your temporary password has expired. Ask your coordinator to reset it.";
    public static final String ALREADY_USED = "This temporary password was already used to set up your account. "
            + "If that wasn't you, ask your coordinator to reset it.";
    public static final String DISABLED = "Your account is disabled. Please contact your coordinator.";
    public static final String ARCHIVED = "Your account is archived. Please contact your coordinator.";

    /** Sagot kapag pansamantalang password ang ginamit: setup lang ang mabubuksan (walang session) */
    public record SetupRequired(boolean setup, String setupToken, String firstName) {}

    @Autowired
    private RateLimiter limiter;

    @Autowired
    private StudentRegistrationRepository registrations;

    @Autowired
    private LoginIdentifierResolver loginIdentifierResolver;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtil jwtUtil;

    @Autowired(required = false)
    private AccountEvents accountEvents;

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request, HttpServletRequest http) {
        String password = request.getPassword() == null ? "" : request.getPassword();
        // Email o Student ID ang inilagay
        String input = request.getEmail() == null ? "" : request.getEmail().trim();
        String ipKey = "ip:student-login:" + http.getRemoteAddr();
        String accountKey = "account:student-login:" + input.toLowerCase(Locale.ROOT);
        if (limiter.over(ipKey, MAX_FAILS_PER_IP, IP_WINDOW_MS)
                || (!input.isEmpty() && limiter.over(accountKey, MAX_FAILS_PER_ACCOUNT, ACCOUNT_WINDOW_MS))) {
            return ResponseEntity.status(429).body(TOO_MANY);
        }
        ResponseEntity<?> result = attempt(input, password, http.getRemoteAddr());
        if (result.getStatusCode().value() == 401) {
            limiter.record(ipKey);
            if (!input.isEmpty()) limiter.record(accountKey);
        }
        return result;
    }

    private ResponseEntity<?> attempt(String input, String password, String ip) {
        List<Student> candidates = loginIdentifierResolver.studentCandidates(input);
        for (Student s : candidates) {
            if (passwordMatches(s, password)) return decide(s, ip);
        }

        // Batch 16: ang default password na nagamit na sa setup (baka ibang tao ang nag-setup)
        for (Student s : candidates) {
            if (s.isRegistered() && !s.hasTemporaryPassword() && s.getSetupCompletedAt() != null
                    && DefaultPassword.isDefaultOf(s, password)) {
                return ResponseEntity.status(403).body(ALREADY_USED);
            }
        }

        if (candidates.isEmpty() && !input.isEmpty()) {
            // Nag-register pero hindi pa verified (o na-reject): ipaalam lang kapag tama ang password,
            // para walang malaman ang ibang tao tungkol sa registration
            for (StudentRegistration r : registrations.findForLogin(input).stream().limit(5).toList()) {
                if (passwordEncoder.matches(password, r.getPasswordHash())) {
                    return ResponseEntity.status(403).body(RegistrationService.loginMessage(r));
                }
            }
        }
        return ResponseEntity.status(401).body(INVALID);
    }

    /** Pansamantalang password: eksakto, o naka-trim at malaking titik. Sariling password: eksakto lang. */
    private boolean passwordMatches(Student s, String password) {
        if (s.getPassword() == null) return false;
        if (s.hasTemporaryPassword()) return DefaultPassword.matchesTemporary(passwordEncoder, password, s.getPassword());
        return s.isPasswordLogin() && passwordEncoder.matches(password, s.getPassword());
    }

    /** Tama ang password: ano ang mabubuksan */
    private ResponseEntity<?> decide(Student s, String ip) {
        if (Boolean.TRUE.equals(s.getIsArchived())) {
            // Na-revoke ng coordinator (dating Registrations): ang lumang mensahe at dahilan
            if (s.getAccessRevokedAt() != null) {
                String reason = s.getAccessRevokeReason() == null ? "" : " Reason: " + s.getAccessRevokeReason();
                return ResponseEntity.status(403).body("Your coordinator removed your access to the OJT System." + reason
                        + " If you think this is a mistake, contact your coordinator.");
            }
            return ResponseEntity.status(403).body(ARCHIVED);
        }
        if (s.isDisabled()) {
            String reason = s.getDisabledReason() == null || s.getDisabledReason().isBlank()
                    ? "" : " Reason: " + s.getDisabledReason();
            return ResponseEntity.status(403).body(DISABLED + reason);
        }
        if (s.hasTemporaryPassword()) {
            if (s.temporaryPasswordExpired(LocalDateTime.now())) {
                if (accountEvents != null) {
                    accountEvents.byStudent(s, StudentAccountEvent.TEMPORARY_PASSWORD_EXPIRED, null, ip);
                }
                return ResponseEntity.status(403).body(EXPIRED);
            }
            return ResponseEntity.ok(new SetupRequired(true,
                    jwtUtil.generateSetupToken(s.getId(), SETUP_TOKEN_MS), s.getFirstname()));
        }
        if (s.getEmail() == null || s.getEmail().isBlank()) {
            return ResponseEntity.status(401).body(INVALID);
        }

        String token = jwtUtil.generateToken(s.getEmail());
        String fullname = s.getFirstname() + " " + s.getLastname();
        return ResponseEntity.ok(new AuthResponse(token, s.getEmail(), fullname, "STUDENT", null));
    }
}

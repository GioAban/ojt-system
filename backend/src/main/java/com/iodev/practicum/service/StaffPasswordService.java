package com.iodev.practicum.service;

import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.util.PasswordRules;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Batch 27: "Change password" ng coordinator at ng director (sa kanilang Profile).
 * - Maling current password: error sa field at binibilang (sariling counter, kapareho ng numero ng student sign-in:
 *   20 bawat account sa 15 minuto, 200 bawat IP sa 10 minuto); lampas → 429.
 * - PasswordRules (8+, hanggang 72 byte, magkapareho ang confirm), hindi ang employee number, at iba sa kasalukuyan.
 * - Pagkapalit: password_changed_at = ngayon (ang ibang device ay hindi na tinatanggap ng JwtAuthFilter) at bagong
 *   token para manatiling naka-sign in ang device na ito. Walang password na inilalagay sa log, sagot o audit.
 */
@Service
public class StaffPasswordService {

    static final int MAX_FAILS_PER_ACCOUNT = 20;
    static final long ACCOUNT_WINDOW_MS = 15 * 60_000;
    static final int MAX_FAILS_PER_IP = 200;
    static final long IP_WINDOW_MS = 10 * 60_000;

    public static final String TOO_MANY = "Too many attempts. Try again in 15 minutes.";
    public static final String WRONG_CURRENT = "Your current password is incorrect.";
    public static final String SAME_AS_CURRENT = "Choose a new password that is different from your current one.";
    public static final String EMPLOYEE_NUMBER = "Don't use your employee number as your password.";

    public record ChangeRequest(String currentPassword, String newPassword, String confirmPassword) {}

    /**
     * Ang account na papalitan ng password. key = "user:<id>" o "director:<id>" (para sa counter);
     * forbidden = employee number (o null); afterChange = ilalagay ang hash at password_changed_at at ise-save.
     */
    public record Target(String key, String email, String hash, String forbidden, Consumer<Change> afterChange) {}

    public record Change(String hash, LocalDateTime at) {}

    private final PasswordEncoder encoder;
    private final RateLimiter limiter;
    private final JwtUtil jwt;

    public StaffPasswordService(PasswordEncoder encoder, RateLimiter limiter, JwtUtil jwt) {
        this.encoder = encoder;
        this.limiter = limiter;
        this.jwt = jwt;
    }

    /** 200 {token}, 400 {message, fieldErrors}, o 429 */
    public ResponseEntity<?> change(Target t, ChangeRequest r, String ip) {
        String accountKey = "account:staff-password:" + t.key();
        String ipKey = "ip:staff-password:" + (ip == null ? "" : ip);
        if (limiter.over(ipKey, MAX_FAILS_PER_IP, IP_WINDOW_MS)
                || limiter.over(accountKey, MAX_FAILS_PER_ACCOUNT, ACCOUNT_WINDOW_MS)) {
            return ResponseEntity.status(429).body(TOO_MANY);
        }
        String current = r == null || r.currentPassword() == null ? "" : r.currentPassword();
        String next = r == null || r.newPassword() == null ? "" : r.newPassword();
        String confirm = r == null ? null : r.confirmPassword();

        FieldErrors errors = new FieldErrors();
        if (current.isEmpty() || t.hash() == null || !encoder.matches(current, t.hash())) {
            limiter.record(ipKey);
            limiter.record(accountKey);
            return errors.add("currentPassword", WRONG_CURRENT).toResponse();
        }
        String problem = PasswordRules.problem(next, confirm, null);
        if (problem != null) {
            errors.add(problem.startsWith("Passwords don't match") ? "confirmPassword" : "newPassword", problem);
            return errors.toResponse();
        }
        if (t.forbidden() != null && !t.forbidden().isBlank() && next.trim().equalsIgnoreCase(t.forbidden().trim())) {
            return errors.add("newPassword", EMPLOYEE_NUMBER).toResponse();
        }
        if (next.equals(current)) {
            return errors.add("newPassword", SAME_AS_CURRENT).toResponse();
        }
        // Buong segundo: ang JwtAuthFilter ay segundo ang hambingan, at walang pag-round ng MySQL na lalampas sa iat ng bago
        t.afterChange().accept(new Change(encoder.encode(next), LocalDateTime.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)));
        // Ginagawa pagkatapos itala ang password_changed_at: ang iat nito ay hindi mas luma (segundo ang hambingan)
        return ResponseEntity.ok(Map.of("token", jwt.generateToken(t.email())));
    }
}

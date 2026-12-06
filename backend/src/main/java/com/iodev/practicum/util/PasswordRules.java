package com.iodev.practicum.util;

import java.nio.charset.StandardCharsets;

/**
 * Batch 16: ang tuntunin ng password ng student (dating nasa RegistrationService). Ginagamit ng setup, ng Change
 * password at ng password reset.
 */
public final class PasswordRules {

    public static final int MIN = 8;
    public static final int MAX_BYTES = 72; // hangganan ng BCrypt

    private PasswordRules() {}

    /** Walang mensahe (null) = puwede ang password */
    public static String problem(String password, String confirm, String studentNumber) {
        if (password == null || password.length() < MIN) {
            return "Password must be at least " + MIN + " characters.";
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return "Password is too long (max 72 characters).";
        }
        if (studentNumber != null && password.trim().equalsIgnoreCase(studentNumber.trim())) {
            return "Don't use your Student ID as your password.";
        }
        if (confirm == null || !confirm.equals(password)) return "Passwords don't match.";
        return null;
    }
}

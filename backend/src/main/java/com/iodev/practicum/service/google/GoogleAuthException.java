package com.iodev.practicum.service.google;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pagkabigo sa Google flow, may HTTP status at maikling code para sa frontend (hal. GOOGLE_INVALID, NO_ACCOUNT).
 * Ang code lang ang inilalagay sa log; walang email, sub o token.
 */
public class GoogleAuthException extends RuntimeException {

    public static final String OFF = "GOOGLE_OFF";
    public static final String INVALID = "GOOGLE_INVALID";
    public static final String UNAVAILABLE = "GOOGLE_UNAVAILABLE";
    public static final String EMAIL_NOT_VERIFIED = "EMAIL_NOT_VERIFIED";
    public static final String TICKET_EXPIRED = "GOOGLE_TICKET_EXPIRED";
    public static final String TICKET_USED = "GOOGLE_TICKET_USED";
    public static final String NO_ACCOUNT = "NO_ACCOUNT";
    public static final String MISMATCH = "GOOGLE_MISMATCH";
    public static final String BLOCKED = "BLOCKED";
    public static final String TOO_MANY = "TOO_MANY";

    public static final String TRY_AGAIN = "Google sign-in didn't work. Please try again.";
    public static final String TAP_AGAIN = "Your Google sign-in expired. Tap Continue with Google again.";

    private final int status;
    private final String code;

    public GoogleAuthException(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static GoogleAuthException off() {
        return new GoogleAuthException(404, OFF, "Google sign-in is not set up.");
    }

    public static GoogleAuthException invalid() {
        return new GoogleAuthException(400, INVALID, TRY_AGAIN);
    }

    public static GoogleAuthException unavailable() {
        return new GoogleAuthException(503, UNAVAILABLE,
                "Google sign-in is unavailable right now. Please use the form instead.");
    }

    public static GoogleAuthException tooMany() {
        return new GoogleAuthException(429, TOO_MANY, "Too many attempts. Please try again later.");
    }

    public int getStatus() { return status; }

    public String getCode() { return code; }

    public Map<String, Object> body() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", code);
        out.put("message", getMessage());
        return out;
    }
}

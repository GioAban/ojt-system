package com.iodev.practicum.service.google;

import com.iodev.practicum.service.AccountEmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Ang pagsusuri ng Google sa amin: naka-on ba, tama ba ang token (GoogleTokenVerifier), galing ba sa amin at hindi
 * pa nagamit ang nonce, at verified ba ng Google ang email. Batch 16: wala na ang registration ticket (sign in lang).
 */
@Service
public class GoogleAuthService {

    private static final Logger log = LoggerFactory.getLogger(GoogleAuthService.class);

    public static final String EMAIL_NOT_VERIFIED_MESSAGE =
            "Google says this email isn't verified yet. Verify it with Google first, or sign in with your Student ID.";

    private final GoogleSettings settings;
    private final GoogleTokenVerifier verifier;
    private final GoogleNonceStore nonces;

    public GoogleAuthService(GoogleSettings settings, GoogleTokenVerifier verifier, GoogleNonceStore nonces) {
        this.settings = settings;
        this.verifier = verifier;
        this.nonces = nonces;
    }

    public boolean isEnabled() {
        return settings.isEnabled();
    }

    public void requireEnabled() {
        if (!settings.isEnabled()) throw GoogleAuthException.off();
    }

    public String issueNonce() {
        requireEnabled();
        return nonces.issue();
    }

    /**
     * Ang napatunayang Google account (email ay trim + lower-case). Ibinabato: OFF (404), INVALID (400),
     * UNAVAILABLE (503), EMAIL_NOT_VERIFIED (403).
     */
    public GoogleIdentity verify(String credential, String nonce) {
        requireEnabled();
        GoogleIdentity id = verifier.verify(credential, settings.getClientId());

        // Ang nonce sa token ay dapat ang ipinasa, galing sa amin, at hindi pa nagamit (laban sa replay)
        if (nonce == null || id.nonce() == null
                || !MessageDigest.isEqual(nonce.getBytes(StandardCharsets.UTF_8), id.nonce().getBytes(StandardCharsets.UTF_8))
                || !nonces.consume(nonce)) {
            log.info("Google token rejected: nonce");
            throw GoogleAuthException.invalid();
        }
        if (!id.emailVerified()) {
            log.info("Google token rejected: email not verified");
            throw new GoogleAuthException(403, GoogleAuthException.EMAIL_NOT_VERIFIED, EMAIL_NOT_VERIFIED_MESSAGE);
        }
        String email = AccountEmailService.normalize(id.email());
        if (email.isEmpty() || email.length() > 255 || !email.contains("@")) {
            log.info("Google token rejected: email");
            throw GoogleAuthException.invalid();
        }
        return new GoogleIdentity(id.sub(), email, true, clean(id.givenName()), clean(id.familyName()), id.nonce());
    }

    /** Pangalan mula sa Google: trim, isang espasyo, hanggang 100 titik; walang laman = null */
    private static String clean(String v) {
        if (v == null) return null;
        String s = v.trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) return null;
        return s.length() > 100 ? s.substring(0, 100) : s;
    }
}

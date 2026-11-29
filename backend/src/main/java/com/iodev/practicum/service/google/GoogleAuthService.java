package com.iodev.practicum.service.google;

import com.iodev.practicum.model.GoogleRegistrationTicket;
import com.iodev.practicum.repository.GoogleRegistrationTicketRepository;
import com.iodev.practicum.service.AccountEmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Ang pagsusuri ng Google sa amin: naka-on ba, tama ba ang token (GoogleTokenVerifier), galing ba sa amin at hindi
 * pa nagamit ang nonce, at verified ba ng Google ang email. Dito rin ginagawa at sinusuri ang registration ticket.
 */
@Service
public class GoogleAuthService {

    private static final Logger log = LoggerFactory.getLogger(GoogleAuthService.class);

    public static final String EMAIL_NOT_VERIFIED_MESSAGE =
            "Google says this email isn't verified yet. Verify it with Google first, or use the form below.";

    private final GoogleSettings settings;
    private final GoogleTokenVerifier verifier;
    private final GoogleNonceStore nonces;
    private final GoogleRegistrationTicketRepository tickets;
    private final SecureRandom random = new SecureRandom();

    public GoogleAuthService(GoogleSettings settings, GoogleTokenVerifier verifier, GoogleNonceStore nonces,
                             GoogleRegistrationTicketRepository tickets) {
        this.settings = settings;
        this.verifier = verifier;
        this.nonces = nonces;
        this.tickets = tickets;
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

    // ---------------------------------------------------------------------
    // Registration ticket
    // ---------------------------------------------------------------------

    public record Issued(String ticket, LocalDateTime expiresAt) {}

    /** Bagong ticket para sa link na ito; ang browser ay may random na ticket, dito ay hash lang */
    @Transactional
    public Issued issueTicket(Long linkId, GoogleIdentity id) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        GoogleRegistrationTicket t = new GoogleRegistrationTicket();
        t.setTokenHash(hash(raw));
        t.setLinkId(linkId);
        t.setGoogleSub(id.sub());
        t.setEmail(id.email());
        t.setGivenName(id.givenName());
        t.setFamilyName(id.familyName());
        t.setExpiresAt(LocalDateTime.now().plusMinutes(settings.getTicketMinutes()));
        tickets.save(t);
        return new Issued(raw, t.getExpiresAt());
    }

    /**
     * Ang ticket na puwede pang gamitin para sa link na ito (hindi pa nagagamit dito). Ibinabato:
     * TICKET_EXPIRED (wala o expired), TICKET_USED, INVALID (para sa ibang link).
     */
    public GoogleRegistrationTicket openTicket(String raw, Long linkId) {
        requireEnabled();
        GoogleRegistrationTicket t = raw == null || raw.isBlank() || raw.length() > 200 ? null
                : tickets.findByTokenHash(hash(raw.trim())).orElse(null);
        if (t == null || t.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new GoogleAuthException(400, GoogleAuthException.TICKET_EXPIRED, GoogleAuthException.TAP_AGAIN);
        }
        if (t.getUsedAt() != null) {
            throw new GoogleAuthException(400, GoogleAuthException.TICKET_USED, GoogleAuthException.TAP_AGAIN);
        }
        if (!t.getLinkId().equals(linkId)) {
            log.info("Google ticket rejected: other link");
            throw new GoogleAuthException(400, GoogleAuthException.INVALID, GoogleAuthException.TAP_AGAIN);
        }
        return t;
    }

    /** Ginagamit na ang ticket (sa parehong transaction ng registration; babalik kapag nabigo ang registration) */
    public void consumeTicket(GoogleRegistrationTicket t) {
        if (tickets.consume(t.getId(), LocalDateTime.now()) != 1) {
            throw new GoogleAuthException(400, GoogleAuthException.TICKET_USED, GoogleAuthException.TAP_AGAIN);
        }
    }

    /** Bawat oras: binubura ang ticket na lampas isang araw nang expired */
    @Scheduled(initialDelay = 7 * 60_000, fixedDelay = 60 * 60_000)
    @Transactional
    public void cleanup() {
        int n = tickets.deleteExpiredBefore(LocalDateTime.now().minusDays(1));
        if (n > 0) log.info("Cleanup: removed {} old Google registration ticket(s)", n);
    }

    static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Pangalan mula sa Google: trim, isang espasyo, hanggang 100 titik; walang laman = null */
    private static String clean(String v) {
        if (v == null) return null;
        String s = v.trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) return null;
        return s.length() > 100 ? s.substring(0, 100) : s;
    }
}

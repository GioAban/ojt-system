package com.iodev.practicum.service.google;

import com.iodev.practicum.model.GoogleRegistrationTicket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** Switch, nonce (isang beses lang), email_verified, at ang registration ticket (expiry, isang beses, link) */
class GoogleAuthServiceTest {

    private FakeGoogle google;
    private GoogleAuthService service;

    @BeforeEach
    void setUp() {
        google = new FakeGoogle().person("juan", "sub-1", " Juan.Cruz@Gmail.COM ", true)
                .person("unverified", "sub-2", "x@example.com", false);
        service = google.service(true);
    }

    private static GoogleAuthException fails(int status, String code, Runnable r) {
        GoogleAuthException e = assertThrows(GoogleAuthException.class, r::run);
        assertEquals(status, e.getStatus());
        assertEquals(code, e.getCode());
        return e;
    }

    @Test
    void offWithoutClientIdEverywhere() {
        GoogleAuthService off = google.service(false);
        assertFalse(off.isEnabled());
        fails(404, GoogleAuthException.OFF, off::issueNonce);
        fails(404, GoogleAuthException.OFF, () -> off.verify("juan", "n"));
        fails(404, GoogleAuthException.OFF, () -> off.openTicket("t", 1L));
        assertNull(new GoogleSettings("", true, 15).publicClientId());
        assertNull(new GoogleSettings("id", false, 15).publicClientId(), "kill switch");
        assertEquals("id", new GoogleSettings(" id ", true, 15).publicClientId());
    }

    @Test
    void validTokenGivesNormalisedEmail() {
        GoogleIdentity id = service.verify("juan", google.nonce());
        assertEquals("sub-1", id.sub());
        assertEquals("juan.cruz@gmail.com", id.email());
    }

    @Test
    void nonceIsSingleUse() {
        String nonce = google.nonce();
        service.verify("juan", nonce);
        fails(400, GoogleAuthException.INVALID, () -> service.verify("juan", nonce));
    }

    @Test
    void nonceMustMatchTheToken() {
        String nonce = google.nonce();
        google.tokenNonce("juan", "other");
        fails(400, GoogleAuthException.INVALID, () -> service.verify("juan", nonce));
        fails(400, GoogleAuthException.INVALID, () -> service.verify("juan", null));
    }

    @Test
    void nonceNotIssuedByUsIsRejected() {
        google.tokenNonce("juan", "made-up");
        fails(400, GoogleAuthException.INVALID, () -> service.verify("juan", "made-up"));
    }

    @Test
    void wrongAudienceOrExpiredFromVerifierIsInvalid() {
        google.failures.put("expired", GoogleAuthException.invalid());
        fails(400, GoogleAuthException.INVALID, () -> service.verify("expired", google.nonce()));
        google.failures.put("down", GoogleAuthException.unavailable());
        fails(503, GoogleAuthException.UNAVAILABLE, () -> service.verify("down", google.nonce()));
    }

    @Test
    void unverifiedEmailIsRefused() {
        fails(403, GoogleAuthException.EMAIL_NOT_VERIFIED, () -> service.verify("unverified", google.nonce()));
    }

    @Test
    void ticketWorksOnceForItsLink() {
        GoogleIdentity id = service.verify("juan", google.nonce());
        GoogleAuthService.Issued issued = service.issueTicket(7L, id);
        GoogleRegistrationTicket t = service.openTicket(issued.ticket(), 7L);
        assertEquals("juan.cruz@gmail.com", t.getEmail());
        assertNotEquals(issued.ticket(), t.getTokenHash(), "hash lang ang naka-save");
        assertEquals(64, t.getTokenHash().length());

        service.consumeTicket(t);
        fails(400, GoogleAuthException.TICKET_USED, () -> service.openTicket(issued.ticket(), 7L));
        fails(400, GoogleAuthException.TICKET_USED, () -> service.consumeTicket(t));
    }

    @Test
    void ticketForAnotherLinkIsRejected() {
        GoogleAuthService.Issued issued = service.issueTicket(7L, service.verify("juan", google.nonce()));
        fails(400, GoogleAuthException.INVALID, () -> service.openTicket(issued.ticket(), 8L));
    }

    @Test
    void expiredOrUnknownTicketAsksToTapAgain() {
        GoogleAuthService.Issued issued = service.issueTicket(7L, service.verify("juan", google.nonce()));
        google.only().orElseThrow().setExpiresAt(LocalDateTime.now().minusSeconds(1));
        GoogleAuthException e = fails(400, GoogleAuthException.TICKET_EXPIRED, () -> service.openTicket(issued.ticket(), 7L));
        assertEquals(GoogleAuthException.TAP_AGAIN, e.getMessage());
        fails(400, GoogleAuthException.TICKET_EXPIRED, () -> service.openTicket("nope", 7L));
        fails(400, GoogleAuthException.TICKET_EXPIRED, () -> service.openTicket(null, 7L));
    }

    @Test
    void ticketExpiresAfterFifteenMinutes() {
        GoogleAuthService.Issued issued = service.issueTicket(7L, service.verify("juan", google.nonce()));
        LocalDateTime expected = LocalDateTime.now().plusMinutes(15);
        assertTrue(Math.abs(java.time.Duration.between(expected, issued.expiresAt()).getSeconds()) < 5);
    }
}

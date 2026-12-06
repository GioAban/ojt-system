package com.iodev.practicum.service.google;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.*;

/** Switch, nonce (isang beses lang) at email_verified (Batch 16: wala na ang registration ticket) */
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
}

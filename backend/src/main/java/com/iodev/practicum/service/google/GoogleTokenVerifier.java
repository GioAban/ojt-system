package com.iodev.practicum.service.google;

/**
 * Sinusuri ang Google ID token (pirma gamit ang susi ng Google, iss, aud, azp, exp). Hiwalay na interface para
 * may pekeng verifier sa mga test (walang network).
 * Ibinabato: GoogleAuthException INVALID (mali o expired ang token), UNAVAILABLE (hindi maabot ang Google).
 */
public interface GoogleTokenVerifier {

    GoogleIdentity verify(String idToken, String clientId);
}

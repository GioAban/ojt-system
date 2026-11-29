package com.iodev.practicum.service.google;

/**
 * Ang mga claim na kailangan mula sa Google ID token na napatunayan na (pirma, iss, aud, azp, exp).
 * sub = permanenteng ID ng Google account (ito ang tinatandaan, hindi ang email).
 * Ang email_verified at nonce ay sinusuri ng GoogleAuthService.
 */
public record GoogleIdentity(String sub, String email, boolean emailVerified,
                             String givenName, String familyName, String nonce) {
}

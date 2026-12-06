package com.iodev.practicum.service.google;

import java.util.HashMap;
import java.util.Map;

/**
 * Pekeng Google para sa mga test: ang "credential" ay pangalan lang ng nakarehistrong identity o error.
 * Ang nonce sa token ay kinokopya mula sa huling nonce na ibinigay ng store (gaya ng totoong button).
 */
public class FakeGoogle implements GoogleTokenVerifier {

    public static final String CLIENT = "test-client.apps.googleusercontent.com";

    public final Map<String, GoogleIdentity> identities = new HashMap<>();
    public final Map<String, GoogleAuthException> failures = new HashMap<>();
    public final GoogleNonceStore nonces = new GoogleNonceStore();
    public String lastNonce;

    /** Identity na ang nonce ay ang huling ibinigay (gaya ng totoong button) */
    public FakeGoogle person(String credential, String sub, String email, boolean verified) {
        identities.put(credential, new GoogleIdentity(sub, email, verified, "Juan", "Dela Cruz", null));
        return this;
    }

    public GoogleAuthService service(boolean enabled) {
        return new GoogleAuthService(new GoogleSettings(enabled ? CLIENT : "", true, 15), this, nonces);
    }

    /** Bagong nonce mula sa store (ang ibibigay ng /api/auth/google/nonce) */
    public String nonce() {
        lastNonce = nonces.issue();
        return lastNonce;
    }

    @Override
    public GoogleIdentity verify(String idToken, String clientId) {
        if (!CLIENT.equals(clientId)) throw GoogleAuthException.invalid();
        GoogleAuthException fail = failures.get(idToken);
        if (fail != null) throw fail;
        GoogleIdentity id = identities.get(idToken);
        if (id == null) throw GoogleAuthException.invalid();
        return new GoogleIdentity(id.sub(), id.email(), id.emailVerified(), id.givenName(), id.familyName(),
                id.nonce() != null ? id.nonce() : lastNonce);
    }

    /** Para sa pagsubok ng nonce na hindi tugma */
    public void tokenNonce(String credential, String nonce) {
        GoogleIdentity id = identities.get(credential);
        identities.put(credential, new GoogleIdentity(id.sub(), id.email(), id.emailVerified(), id.givenName(),
                id.familyName(), nonce));
    }

}

package com.iodev.practicum.service.google;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Ang totoong pagsusuri (Nimbus + aming mga validator) gamit ang lokal na RSA key bilang "Google" (walang network):
 * pirma, iss, aud, azp, exp, iat, sub at ang email_verified na claim.
 */
class GoogleTokenVerifierTest {

    private static final String CLIENT = "123-abc.apps.googleusercontent.com";
    private static KeyPair google;
    private static KeyPair stranger;
    private static NimbusGoogleTokenVerifier verifier;

    @BeforeAll
    static void keys() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        google = g.generateKeyPair();
        stranger = g.generateKeyPair();
        verifier = new NimbusGoogleTokenVerifier(() -> NimbusJwtDecoder
                .withPublicKey((RSAPublicKey) google.getPublic()).signatureAlgorithm(SignatureAlgorithm.RS256).build());
    }

    private static String token(KeyPair key, Consumer<JWTClaimsSet.Builder> change) throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet.Builder b = new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com")
                .audience(CLIENT)
                .claim("azp", CLIENT)
                .subject("1100223344556677")
                .claim("email", "Juan.Cruz@Gmail.com")
                .claim("email_verified", true)
                .claim("given_name", "Juan")
                .claim("family_name", "Dela Cruz")
                .claim("nonce", "n-1")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(3600)));
        change.accept(b);
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").build(), b.build());
        jwt.sign(new RSASSASigner(key.getPrivate()));
        return jwt.serialize();
    }

    private static void rejected(String token) {
        GoogleAuthException e = assertThrows(GoogleAuthException.class, () -> verifier.verify(token, CLIENT));
        assertEquals(400, e.getStatus());
        assertEquals(GoogleAuthException.INVALID, e.getCode());
    }

    @Test
    void validTokenGivesTheIdentity() throws Exception {
        GoogleIdentity id = verifier.verify(token(google, b -> {}), CLIENT);
        assertEquals("1100223344556677", id.sub());
        assertEquals("Juan.Cruz@Gmail.com", id.email()); // ang GoogleAuthService ang nagla-lowercase
        assertTrue(id.emailVerified());
        assertEquals("Juan", id.givenName());
        assertEquals("Dela Cruz", id.familyName());
        assertEquals("n-1", id.nonce());
    }

    @Test
    void shortIssuerIsAccepted() throws Exception {
        assertNotNull(verifier.verify(token(google, b -> b.issuer("accounts.google.com")), CLIENT));
    }

    @Test
    void wrongAudienceIsRejected() throws Exception {
        rejected(token(google, b -> b.audience("someone-else.apps.googleusercontent.com")));
    }

    @Test
    void wrongIssuerIsRejected() throws Exception {
        rejected(token(google, b -> b.issuer("https://evil.example.com")));
    }

    @Test
    void otherAuthorizedPartyIsRejected() throws Exception {
        rejected(token(google, b -> b.claim("azp", "other-client")));
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        Instant old = Instant.now().minusSeconds(7200);
        rejected(token(google, b -> b.issueTime(Date.from(old)).expirationTime(Date.from(old.plusSeconds(3600)))));
    }

    @Test
    void tokenFromTheFutureIsRejected() throws Exception {
        rejected(token(google, b -> b.issueTime(Date.from(Instant.now().plusSeconds(600)))));
    }

    @Test
    void signatureByAnotherKeyIsRejected() throws Exception {
        rejected(token(stranger, b -> {}));
    }

    @Test
    void blankSubjectIsRejected() throws Exception {
        rejected(token(google, b -> b.subject(" ")));
    }

    @Test
    void garbageAndEmptyAreRejected() {
        rejected("not-a-token");
        rejected("");
        rejected(null);
        rejected("x".repeat(9000));
    }

    @Test
    void unverifiedEmailIsReported() throws Exception {
        assertFalse(verifier.verify(token(google, b -> b.claim("email_verified", false)), CLIENT).emailVerified());
        assertTrue(verifier.verify(token(google, b -> b.claim("email_verified", "true")), CLIENT).emailVerified());
    }
}

package com.iodev.practicum.service.google;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Totoong pagsusuri ng Google ID token: RS256 na pirma gamit ang JWKS ng Google (naka-cache ng Nimbus at
 * kinukuha ulit kapag may bagong kid), at ang mga claim: iss, aud = aming client id, azp (kung meron),
 * exp/nbf (60 s na palugit), iat na hindi galing sa hinaharap, at sub na may laman.
 * Hindi inilalagay sa log ang token, email o sub; ang dahilan lang (hal. "aud").
 */
@Component
public class NimbusGoogleTokenVerifier implements GoogleTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(NimbusGoogleTokenVerifier.class);

    static final String JWKS_URI = "https://www.googleapis.com/oauth2/v3/certs";
    static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");
    static final Duration SKEW = Duration.ofSeconds(60);
    /** Ang Google ID token ay mga 1 KB; ang sobrang haba ay hindi na sinusuri */
    private static final int MAX_LENGTH = 8192;

    private final Supplier<NimbusJwtDecoder> factory;
    private volatile NimbusJwtDecoder decoder;
    private volatile String decoderClientId;

    public NimbusGoogleTokenVerifier() {
        this(NimbusGoogleTokenVerifier::remoteDecoder);
    }

    /** Para sa test: decoder na may lokal na susi (walang network) */
    NimbusGoogleTokenVerifier(Supplier<NimbusJwtDecoder> factory) {
        this.factory = factory;
    }

    private static NimbusJwtDecoder remoteDecoder() {
        // May timeout: kapag mabagal ang Google, mabilis na "unavailable" kaysa nakabitin ang request
        SimpleClientHttpRequestFactory http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(Duration.ofSeconds(5));
        http.setReadTimeout(Duration.ofSeconds(5));
        return NimbusJwtDecoder.withJwkSetUri(JWKS_URI)
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .restOperations(new RestTemplate(http))
                .build();
    }

    @Override
    public GoogleIdentity verify(String idToken, String clientId) {
        if (idToken == null || idToken.isBlank() || idToken.length() > MAX_LENGTH
                || clientId == null || clientId.isBlank()) {
            throw GoogleAuthException.invalid();
        }
        Jwt jwt;
        try {
            jwt = decoderFor(clientId).decode(idToken.trim());
        } catch (JwtValidationException e) {
            log.info("Google token rejected: {}", reasons(e));
            throw GoogleAuthException.invalid();
        } catch (BadJwtException e) {
            log.info("Google token rejected: malformed or bad signature");
            throw GoogleAuthException.invalid();
        } catch (JwtException e) {
            // Hindi makuha ang susi ng Google (network) o iba pang problema sa server
            log.warn("Google token check unavailable: {}", e.getClass().getSimpleName());
            throw GoogleAuthException.unavailable();
        }
        return identity(jwt);
    }

    private NimbusJwtDecoder decoderFor(String clientId) {
        NimbusJwtDecoder d = decoder;
        if (d != null && clientId.equals(decoderClientId)) return d;
        synchronized (this) {
            if (decoder == null || !clientId.equals(decoderClientId)) {
                NimbusJwtDecoder fresh = factory.get();
                fresh.setJwtValidator(validator(clientId));
                decoder = fresh;
                decoderClientId = clientId;
            }
            return decoder;
        }
    }

    /** Lahat ng pagsusuri sa claims (maliban sa pirma, na ginagawa ng decoder) */
    static OAuth2TokenValidator<Jwt> validator(String clientId) {
        OAuth2TokenValidator<Jwt> issuer = jwt -> ISSUERS.contains(jwt.getClaimAsString("iss"))
                ? OAuth2TokenValidatorResult.success() : fail("iss");
        OAuth2TokenValidator<Jwt> audience = jwt -> {
            List<String> aud = jwt.getAudience();
            return aud != null && aud.contains(clientId) ? OAuth2TokenValidatorResult.success() : fail("aud");
        };
        OAuth2TokenValidator<Jwt> azp = jwt -> {
            String v = jwt.getClaimAsString("azp");
            return v == null || v.equals(clientId) ? OAuth2TokenValidatorResult.success() : fail("azp");
        };
        OAuth2TokenValidator<Jwt> expiry = jwt -> jwt.getExpiresAt() != null
                ? OAuth2TokenValidatorResult.success() : fail("exp");
        OAuth2TokenValidator<Jwt> issuedAt = jwt -> {
            Instant iat = jwt.getIssuedAt();
            return iat != null && !iat.isAfter(Instant.now().plus(SKEW))
                    ? OAuth2TokenValidatorResult.success() : fail("iat");
        };
        OAuth2TokenValidator<Jwt> subject = jwt -> {
            String sub = jwt.getSubject();
            return sub != null && !sub.isBlank() && sub.length() <= 255
                    ? OAuth2TokenValidatorResult.success() : fail("sub");
        };
        return new DelegatingOAuth2TokenValidator<>(List.of(new JwtTimestampValidator(SKEW), expiry, issuedAt,
                issuer, audience, azp, subject));
    }

    private static OAuth2TokenValidatorResult fail(String claim) {
        return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", claim, null));
    }

    private static String reasons(JwtValidationException e) {
        StringBuilder out = new StringBuilder();
        for (OAuth2Error err : e.getErrors()) {
            if (!out.isEmpty()) out.append(',');
            String d = err.getDescription();
            // Ang timestamp validator ay may mahabang paglalarawan; "exp" lang ang kailangan
            out.append(d != null && d.length() <= 3 ? d : "exp");
        }
        return out.toString();
    }

    static GoogleIdentity identity(Jwt jwt) {
        Object verified = jwt.getClaim("email_verified");
        boolean emailVerified = Boolean.TRUE.equals(verified) || "true".equalsIgnoreCase(String.valueOf(verified));
        return new GoogleIdentity(jwt.getSubject(), jwt.getClaimAsString("email"), emailVerified,
                jwt.getClaimAsString("given_name"), jwt.getClaimAsString("family_name"),
                jwt.getClaimAsString("nonce"));
    }
}

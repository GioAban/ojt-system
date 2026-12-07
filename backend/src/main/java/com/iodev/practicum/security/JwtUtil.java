package com.iodev.practicum.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.function.Function;

@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expiration}")
    private long expiration;

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(secret.getBytes());
    }

    public String generateToken(String email) {
        return Jwts.builder()
                .subject(email)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expiration))
                .signWith(getSigningKey())
                .compact();
    }

    /** Batch 16: claim ng uri ng token; "setup" = para lang sa unang setup ng student, hindi session */
    public static final String TYPE_CLAIM = "typ";
    public static final String SETUP = "setup";
    private static final String SETUP_SUBJECT = "setup:";

    /** Token na gumagana lang sa /api/auth/student/setup (hindi kailanman session) */
    public String generateSetupToken(Long studentId, long validForMs) {
        return Jwts.builder()
                .subject(SETUP_SUBJECT + studentId)
                .claim(TYPE_CLAIM, SETUP)
                .claim(PURPOSE_CLAIM, PURPOSE_SETUP)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + validForMs))
                .signWith(getSigningKey())
                .compact();
    }

    /**
     * Batch 22: ang layunin ng setup-type token. "setup" = ang setup page; "waiting" = ang screen ng naghihintay ng
     * verification. Pareho silang hindi kailanman session (typ = setup). Ang lumang token na walang claim = setup.
     */
    public static final String PURPOSE_CLAIM = "pur";
    public static final String PURPOSE_SETUP = "setup";
    public static final String PURPOSE_WAITING = "waiting";
    private static final String EPOCH_CLAIM = "ep";

    /** Token para lang sa /api/auth/student/waiting/** ; namamatay kapag nagbago ang verify_epoch ng student */
    public String generateWaitingToken(Long studentId, int epoch, long validForMs) {
        return Jwts.builder()
                .subject(SETUP_SUBJECT + studentId)
                .claim(TYPE_CLAIM, SETUP)
                .claim(PURPOSE_CLAIM, PURPOSE_WAITING)
                .claim(EPOCH_CLAIM, epoch)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + validForMs))
                .signWith(getSigningKey())
                .compact();
    }

    /** Setup token ba ito (pirmado at hindi pa expired)? false sa anumang mali */
    public boolean isSetupToken(String token) {
        try {
            return SETUP.equals(extractClaim(token, c -> c.get(TYPE_CLAIM, String.class)));
        } catch (Exception e) {
            return false;
        }
    }

    /** Student id at oras ng paggawa ng setup token; null kapag hindi setup token, mali, o expired */
    public SetupClaims parseSetupToken(String token) {
        try {
            var claims = Jwts.parser().verifyWith(getSigningKey()).build().parseSignedClaims(token).getPayload();
            if (!SETUP.equals(claims.get(TYPE_CLAIM, String.class))) return null;
            String sub = claims.getSubject();
            if (sub == null || !sub.startsWith(SETUP_SUBJECT)) return null;
            String purpose = claims.get(PURPOSE_CLAIM, String.class);
            Integer epoch = claims.get(EPOCH_CLAIM, Integer.class);
            return new SetupClaims(Long.valueOf(sub.substring(SETUP_SUBJECT.length())), claims.getIssuedAt(),
                    purpose == null ? PURPOSE_SETUP : purpose, epoch);
        } catch (Exception e) {
            return null;
        }
    }

    /** purpose: Batch 22 ("setup" o "waiting"); epoch: verify_epoch ng student sa waiting token (null sa setup) */
    public record SetupClaims(Long studentId, Date issuedAt, String purpose, Integer epoch) {
        public SetupClaims(Long studentId, Date issuedAt) {
            this(studentId, issuedAt, PURPOSE_SETUP, null);
        }
    }

    public String extractEmail(String token) {
        return extractClaim(token, claims -> claims.getSubject());
    }

    public boolean isTokenValid(String token, String email) {
        final String extractedEmail = extractEmail(token);
        return extractedEmail.equals(email) && !isTokenExpired(token);
    }

    /** Kailan ginawa ang token; null kung wala */
    public Date extractIssuedAt(String token) {
        return extractClaim(token, claims -> claims.getIssuedAt());
    }

    private boolean isTokenExpired(String token) {
        return extractClaim(token, claims -> claims.getExpiration()).before(new Date());
    }

    private <T> T extractClaim(String token, Function<io.jsonwebtoken.Claims, T> resolver) {
        var claims = Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
        return resolver.apply(claims);
    }
}
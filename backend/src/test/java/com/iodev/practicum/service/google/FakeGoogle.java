package com.iodev.practicum.service.google;

import com.iodev.practicum.model.GoogleRegistrationTicket;
import com.iodev.practicum.repository.GoogleRegistrationTicketRepository;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Pekeng Google para sa mga test: ang "credential" ay pangalan lang ng nakarehistrong identity o error.
 * Ang nonce sa token ay kinokopya mula sa huling nonce na ibinigay ng store (gaya ng totoong button).
 */
public class FakeGoogle implements GoogleTokenVerifier {

    public static final String CLIENT = "test-client.apps.googleusercontent.com";

    public final Map<String, GoogleIdentity> identities = new HashMap<>();
    public final Map<String, GoogleAuthException> failures = new HashMap<>();
    public final Map<Long, GoogleRegistrationTicket> tickets = new HashMap<>();
    public final GoogleNonceStore nonces = new GoogleNonceStore();
    public final GoogleRegistrationTicketRepository ticketRepository = mock(GoogleRegistrationTicketRepository.class);
    public String lastNonce;
    private final AtomicLong ids = new AtomicLong(1);

    public FakeGoogle() {
        when(ticketRepository.save(any())).thenAnswer(inv -> {
            GoogleRegistrationTicket t = inv.getArgument(0);
            if (t.getId() == null) ReflectionTestUtils.setField(t, "id", ids.getAndIncrement());
            tickets.put(t.getId(), t);
            return t;
        });
        when(ticketRepository.findByTokenHash(anyString())).thenAnswer(inv -> tickets.values().stream()
                .filter(t -> t.getTokenHash().equals(inv.getArgument(0))).findFirst());
        when(ticketRepository.consume(anyLong(), any())).thenAnswer(inv -> {
            GoogleRegistrationTicket t = tickets.get((Long) inv.getArgument(0));
            LocalDateTime now = inv.getArgument(1);
            if (t == null || t.getUsedAt() != null || !t.getExpiresAt().isAfter(now)) return 0;
            t.setUsedAt(now);
            return 1;
        });
    }

    /** Identity na ang nonce ay ang huling ibinigay (gaya ng totoong button) */
    public FakeGoogle person(String credential, String sub, String email, boolean verified) {
        identities.put(credential, new GoogleIdentity(sub, email, verified, "Juan", "Dela Cruz", null));
        return this;
    }

    public GoogleAuthService service(boolean enabled) {
        return new GoogleAuthService(new GoogleSettings(enabled ? CLIENT : "", true, 15), this, nonces, ticketRepository);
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

    public Optional<GoogleRegistrationTicket> only() {
        return tickets.values().stream().findFirst();
    }
}

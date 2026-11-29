package com.iodev.practicum.service.google;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Nonce na galing sa server para sa Google ID token: isang beses lang magagamit at 10 minuto lang.
 * Kaya hindi magagamit ulit ang token na nakuha sa ibang lugar (replay). Nasa memorya lang: kapag na-restart
 * ang server, pipindutin lang ulit ang Google button.
 */
@Component
public class GoogleNonceStore {

    public static final long TTL_MS = 10 * 60_000;
    private static final int MAX = 20_000;

    private final SecureRandom random = new SecureRandom();
    /** nonce -> kailan mag-e-expire; ayon sa pagkakagawa, kaya ang pinakaluma ang nasa unahan */
    private final LinkedHashMap<String, Long> nonces = new LinkedHashMap<>();

    public synchronized String issue() {
        purge(System.currentTimeMillis());
        // Huwag hayaang lumaki nang walang hangganan ang memorya: alisin ang pinakaluma
        while (nonces.size() >= MAX) {
            Iterator<String> it = nonces.keySet().iterator();
            it.next();
            it.remove();
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String nonce = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        nonces.put(nonce, System.currentTimeMillis() + TTL_MS);
        return nonce;
    }

    /** true = galing sa amin, hindi pa expired, at hindi pa nagamit (at ngayon ay gamit na) */
    public synchronized boolean consume(String nonce) {
        if (nonce == null || nonce.isBlank()) return false;
        Long expires = nonces.remove(nonce);
        return expires != null && expires >= System.currentTimeMillis();
    }

    private void purge(long now) {
        Iterator<Map.Entry<String, Long>> it = nonces.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue() < now) it.remove();
            else break; // ayon sa pagkakasunod, kaya ang natitira ay mas bago pa
        }
    }
}

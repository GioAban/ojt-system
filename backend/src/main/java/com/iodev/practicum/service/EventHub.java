package com.iodev.practicum.service;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Real-time na "pahiwatig" (SSE) sa bukas na app ng user: may bagong abiso o nagbago ang status.
 * Walang personal na datos sa event; kinukuha ulit ng app ang datos sa karaniwang API.
 *
 * Nasa memory lang (isang server). Walang thread na hawak habang tahimik ang stream (async request);
 * iisang maliit na thread ang nagpapadala ng heartbeat at ng mga event.
 */
@Service
public class EventHub {

    private static final Logger log = LoggerFactory.getLogger(EventHub.class);

    /** Hanggang ilang bukas na stream bawat user (hal. ilang tab o device); ang pinakaluma ang isinasara */
    static final int MAX_PER_USER = 3;
    /** Kabuuang limit sa buong server, para hindi maubos ang memory kahit may mali sa client */
    static final int MAX_TOTAL = 1500;
    /** Isinasara ang stream pagkalipas nito; kusang kumokonekta ulit ang app */
    static final long TIMEOUT_MS = 30L * 60 * 1000;
    static final long HEARTBEAT_SECONDS = 25;

    private final Map<String, CopyOnWriteArrayList<SseEmitter>> byOwner = new ConcurrentHashMap<>();
    private final AtomicInteger total = new AtomicInteger();
    private final ScheduledExecutorService sender = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "event-hub");
        t.setDaemon(true);
        return t;
    });

    public EventHub() {
        sender.scheduleWithFixedDelay(this::heartbeat, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
    }

    /** Bagong stream para sa user; null kung puno na ang server (gagamit ng polling ang app) */
    public SseEmitter open(String owner) {
        String key = key(owner);
        if (key == null) return null;
        if (total.get() >= MAX_TOTAL) return null;

        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        // compute: atomic laban sa sabay na pagtanggal ng huling stream ng user
        CopyOnWriteArrayList<SseEmitter> list = byOwner.compute(key, (k, l) -> {
            CopyOnWriteArrayList<SseEmitter> out = l == null ? new CopyOnWriteArrayList<>() : l;
            out.add(emitter);
            return out;
        });
        total.incrementAndGet();

        Runnable remove = () -> remove(key, emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(() -> {
            remove.run();
            emitter.complete();
        });
        emitter.onError(e -> remove.run());

        // Sobra sa limit: isara ang pinakaluma
        while (list.size() > MAX_PER_USER) {
            SseEmitter oldest = list.get(0);
            remove(key, oldest);
            oldest.complete();
        }

        try {
            emitter.send(SseEmitter.event().name("ready").data("{}").reconnectTime(15_000));
        } catch (IOException | IllegalStateException e) {
            remove(key, emitter);
            return null;
        }
        return emitter;
    }

    /** Ipadala ang pahiwatig sa lahat ng bukas na stream ng mga user (hindi naghihintay) */
    public void publish(Collection<String> owners, String json) {
        if (owners.isEmpty() || byOwner.isEmpty()) return;
        List<String> keys = new ArrayList<>();
        for (String o : owners) {
            String k = key(o);
            if (k != null && byOwner.containsKey(k)) keys.add(k);
        }
        if (keys.isEmpty()) return;
        sender.execute(() -> {
            for (String k : keys) send(k, json);
        });
    }

    public void publish(String owner, String json) {
        publish(List.of(owner == null ? "" : owner), json);
    }

    /** Bilang ng bukas na stream (para sa test at pagsusuri) */
    public int openCount() {
        return total.get();
    }

    int openCount(String owner) {
        List<SseEmitter> list = byOwner.get(key(owner));
        return list == null ? 0 : list.size();
    }

    private void send(String key, String json) {
        List<SseEmitter> list = byOwner.get(key);
        if (list == null) return;
        for (SseEmitter e : list) {
            try {
                e.send(SseEmitter.event().name("hint").data(json));
            } catch (IOException | IllegalStateException ex) {
                // Patay na ang koneksyon (sarado ang tab, nawalan ng signal)
                remove(key, e);
            }
        }
    }

    private void heartbeat() {
        try {
            for (Map.Entry<String, CopyOnWriteArrayList<SseEmitter>> entry : byOwner.entrySet()) {
                for (SseEmitter e : entry.getValue()) {
                    try {
                        e.send(SseEmitter.event().comment("hb"));
                    } catch (IOException | IllegalStateException ex) {
                        remove(entry.getKey(), e);
                    }
                }
            }
        } catch (RuntimeException e) {
            // Hindi dapat tumigil ang heartbeat dahil sa isang mali
            log.warn("SSE heartbeat failed", e);
        }
    }

    private void remove(String key, SseEmitter emitter) {
        byOwner.computeIfPresent(key, (k, l) -> {
            if (l.remove(emitter)) total.decrementAndGet();
            return l.isEmpty() ? null : l;
        });
    }

    private static String key(String owner) {
        if (owner == null || owner.isBlank()) return null;
        return owner.trim().toLowerCase(Locale.ROOT);
    }

    @PreDestroy
    void shutdown() {
        sender.shutdownNow();
        for (List<SseEmitter> list : byOwner.values()) {
            for (SseEmitter e : list) {
                try {
                    e.complete();
                } catch (RuntimeException ignored) {
                    // pasara na ang server
                }
            }
        }
        byOwner.clear();
        total.set(0);
    }
}

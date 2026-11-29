package com.iodev.practicum.controller;

import com.iodev.practicum.service.EventHub;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Real-time na pahiwatig (SSE) para sa naka-login na user, anumang role.
 * Pahiwatig lang ang laman ({"type":"notifications"}); kinukuha ulit ng app ang datos sa karaniwang API.
 */
@RestController
public class StreamController {

    @Autowired private EventHub hub;

    @GetMapping(value = "/api/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> stream(Authentication authentication, HttpServletResponse response) {
        if (authentication == null) return ResponseEntity.status(401).build();
        SseEmitter emitter = hub.open(authentication.getName());
        // Puno ang server: polling ang gagamitin ng app
        if (emitter == null) return ResponseEntity.status(503).build();
        // Para hindi i-buffer ng proxy (Caddy / nginx)
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        return ResponseEntity.ok().contentType(MediaType.TEXT_EVENT_STREAM).body(emitter);
    }
}

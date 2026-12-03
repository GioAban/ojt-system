package com.iodev.practicum.service;

import org.springframework.http.ResponseEntity;

/**
 * Error mula sa isang service na may kasamang HTTP status, para maibalik ng controller ang
 * eksaktong parehong sagot gaya ng dati (status at mensahe).
 */
public class ActionException extends RuntimeException {

    private final int status;
    /** Batch 13: JSON na sagot (hal. STALE na may kasalukuyang halaga); null = ang mensahe lang */
    private final Object body;

    public ActionException(int status, String message) {
        this(status, message, null);
    }

    private ActionException(int status, String message, Object body) {
        super(message);
        this.status = status;
        this.body = body;
    }

    public static ActionException bad(String message) {
        return new ActionException(400, message);
    }

    public static ActionException forbidden(String message) {
        return new ActionException(403, message);
    }

    public static ActionException conflict(String message) {
        return new ActionException(409, message);
    }

    /**
     * Batch 13: may nagbago na bago ang pag-save (ang nakita ng user ay hindi na ang nasa system).
     * 409 { code: "STALE", message, current }
     */
    public static ActionException stale(String current) {
        String message = "Someone else changed this. It is now: " + (current == null || current.isBlank() ? "(blank)" : current);
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("code", "STALE");
        body.put("message", message);
        body.put("current", current);
        return new ActionException(409, message, body);
    }

    public int getStatus() {
        return status;
    }

    public ResponseEntity<?> toResponse() {
        return ResponseEntity.status(status).body(body != null ? body : getMessage());
    }
}

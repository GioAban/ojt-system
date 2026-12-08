package com.iodev.practicum.config;

import com.iodev.practicum.service.SemesterArchivedException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Batch 24: ang SemesterArchivedException (kahit nakabalot sa ibang exception, hal. habang nagko-commit) ay
 * 409 {"code","message"} sa lahat ng controller. Ang ibang exception ay ibinabato muli (walang ibang nagbago).
 */
@RestControllerAdvice
public class ApiErrorAdvice {

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<String> handle(RuntimeException e) {
        SemesterArchivedException archived = find(e);
        if (archived == null) {
            // Batch 30: sabay na pagbago ng status (isa lang ang nanalo)
            com.iodev.practicum.service.StatusChangedException changed = changed(e);
            if (changed != null) {
                return ResponseEntity.status(409).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"" + com.iodev.practicum.service.StatusChangedException.CODE
                                + "\",\"message\":\"" + changed.getMessage().replace("\"", "\\\"") + "\"}");
            }
            throw e;
        }
        return ResponseEntity.status(409).contentType(MediaType.APPLICATION_JSON).body(json(archived));
    }

    static com.iodev.practicum.service.StatusChangedException changed(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof com.iodev.practicum.service.StatusChangedException c) return c;
        }
        return null;
    }

    public static SemesterArchivedException find(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof SemesterArchivedException s) return s;
        }
        return null;
    }

    static String json(SemesterArchivedException e) {
        return "{\"code\":\"" + e.getCode() + "\",\"message\":\"" + e.getMessage().replace("\"", "\\\"") + "\"}";
    }
}

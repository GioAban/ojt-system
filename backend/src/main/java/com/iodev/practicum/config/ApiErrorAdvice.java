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
        if (archived == null) throw e;
        return ResponseEntity.status(409).contentType(MediaType.APPLICATION_JSON).body(json(archived));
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

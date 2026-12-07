package com.iodev.practicum.controller;

import com.iodev.practicum.dto.AuthResponse;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.StudentSetupService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Batch 16: unang setup ng student na may pansamantalang password. Nasa /api/auth/** (bukas sa SecurityConfig)
 * pero ang setup token (typ=setup) LANG ang tinatanggap dito; ang normal na session ay 401.
 */
@RestController
@RequestMapping("/api/auth/student/setup")
public class StudentSetupController {

    private final StudentSetupService setup;

    public StudentSetupController(StudentSetupService setup) {
        this.setup = setup;
    }

    @GetMapping
    public ResponseEntity<?> info(HttpServletRequest http) {
        try {
            return ResponseEntity.ok(setup.info(bearer(http)));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PostMapping
    public ResponseEntity<?> complete(@RequestBody(required = false) StudentSetupService.Submit body,
                                      HttpServletRequest http) {
        try {
            StudentSetupService.Done d = setup.complete(bearer(http), body, http.getRemoteAddr());
            if (d.waiting() != null) return ResponseEntity.ok(d.waiting());
            return ResponseEntity.ok(new AuthResponse(d.token(), d.email(), d.fullname(), "STUDENT", null));
        } catch (StudentSetupService.FieldErrorsException e) {
            return e.errors().toResponse();
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    private static String bearer(HttpServletRequest http) {
        String h = http.getHeader("Authorization");
        return h != null && h.startsWith("Bearer ") ? h.substring(7) : null;
    }
}

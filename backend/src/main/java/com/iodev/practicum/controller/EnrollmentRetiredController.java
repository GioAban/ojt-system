package com.iodev.practicum.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Batch 16: wala nang sariling pagpaparehistro. Anumang lumang tawag sa /api/enroll/** (luma pang app sa cache, o
 * lumang link sa email) ay sinasagot ng 410 na may malinaw na mensahe.
 */
@RestController
public class EnrollmentRetiredController {

    public static final String MESSAGE = "Registration is now done by your coordinator. Sign in with your Student ID "
            + "and the temporary password your coordinator gave you.";

    @RequestMapping({"/api/enroll", "/api/enroll/**"})
    public ResponseEntity<String> gone() {
        return ResponseEntity.status(410).body(MESSAGE);
    }
}

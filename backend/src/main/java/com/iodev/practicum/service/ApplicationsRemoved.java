package com.iodev.practicum.service;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Batch 19: ang sagot ng mga lumang endpoint ng pag-apply sa company (410 Gone, simpleng mensahe). */
public final class ApplicationsRemoved {

    public static final String STUDENT_MESSAGE = "Applying is now done by your coordinator.";
    public static final String COORDINATOR_MESSAGE =
            "Student applications were removed. Place students from the Students list (Deploy).";

    private ApplicationsRemoved() {}

    public static ResponseEntity<String> forStudent() {
        return ResponseEntity.status(HttpStatus.GONE).body(STUDENT_MESSAGE);
    }

    public static ResponseEntity<String> forCoordinator() {
        return ResponseEntity.status(HttpStatus.GONE).body(COORDINATOR_MESSAGE);
    }
}

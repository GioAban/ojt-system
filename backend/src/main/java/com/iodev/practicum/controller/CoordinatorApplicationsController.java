package com.iodev.practicum.controller;

import com.iodev.practicum.service.ApplicationsRemoved;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Batch 19: inalis na ang pag-apply ng student sa company. Ang coordinator na lang ang naglalagay ng student
 * (Deploy, Tracking bulk assign, report "Apply to system", import). Ang mga lumang endpoint ay sumasagot ng 410
 * para malinaw ang mensahe sa lumang naka-cache na app. Walang isinusulat.
 */
@RestController
@RequestMapping("/api/coordinator/company-applications")
public class CoordinatorApplicationsController {

    @GetMapping
    public ResponseEntity<String> list() {
        return ApplicationsRemoved.forCoordinator();
    }

    @GetMapping("/pending-count")
    public ResponseEntity<String> pendingCount() {
        return ApplicationsRemoved.forCoordinator();
    }

    @PatchMapping("/{id}/accept")
    public ResponseEntity<String> accept(@PathVariable Long id) {
        return ApplicationsRemoved.forCoordinator();
    }

    @PatchMapping("/{id}/decline")
    public ResponseEntity<String> decline(@PathVariable Long id) {
        return ApplicationsRemoved.forCoordinator();
    }
}

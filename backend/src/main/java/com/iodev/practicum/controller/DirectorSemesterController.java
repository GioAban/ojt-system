package com.iodev.practicum.controller;

import com.iodev.practicum.model.Director;
import com.iodev.practicum.model.SemesterReset;
import com.iodev.practicum.repository.DirectorRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.SemesterResetService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Batch 24: "Reset data" ng isang semester. Director lang (/api/director/** sa SecurityConfig, at hinahanap pa ang
 * director dito). Hindi na maibabalik; ang salitang "RESET" ay sinusuri rin dito.
 */
@RestController
@RequestMapping("/api/director/semesters")
public class DirectorSemesterController {

    public record ResetBody(String confirm) {}

    /** Isang reset sa listahan (walang laman ng mga path ng file) */
    public record ResetItem(Long id, Long semesterId, String semesterName, String status, String directorName,
                            LocalDateTime startedAt, LocalDateTime finishedAt, int filesTotal, int filesFailed) {}

    private final SemesterResetService resets;
    private final DirectorRepository directors;

    public DirectorSemesterController(SemesterResetService resets, DirectorRepository directors) {
        this.resets = resets;
        this.directors = directors;
    }

    @GetMapping("/{id:\\d+}/reset-preview")
    public ResponseEntity<?> preview(@PathVariable Long id, Authentication auth) {
        if (director(auth) == null) return ResponseEntity.status(403).body("Director account not found.");
        try {
            return ResponseEntity.ok(resets.preview(id));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PostMapping("/{id:\\d+}/reset")
    public ResponseEntity<?> reset(@PathVariable Long id, @RequestBody(required = false) ResetBody body,
                                   Authentication auth) {
        Director d = director(auth);
        if (d == null) return ResponseEntity.status(403).body("Director account not found.");
        try {
            return ResponseEntity.ok(resets.reset(d, id, body == null ? null : body.confirm()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Ang mga huling reset (para sa "Last reset" at sa "Try again" ng mga file na hindi nabura) */
    @GetMapping("/resets")
    public ResponseEntity<?> recent(Authentication auth) {
        if (director(auth) == null) return ResponseEntity.status(403).body("Director account not found.");
        List<ResetItem> items = resets.recentRows().stream().map(DirectorSemesterController::item).toList();
        return ResponseEntity.ok(items);
    }

    @PostMapping("/resets/{resetId:\\d+}/retry-files")
    public ResponseEntity<?> retry(@PathVariable Long resetId, Authentication auth) {
        if (director(auth) == null) return ResponseEntity.status(403).body("Director account not found.");
        try {
            return ResponseEntity.ok(resets.retryFiles(resetId));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    private static ResetItem item(SemesterReset r) {
        return new ResetItem(r.getId(), r.getSemesterId(), r.getSemesterName(), r.getStatus(), r.getDirectorName(),
                r.getStartedAt(), r.getFinishedAt(), r.getFilesTotal() == null ? 0 : r.getFilesTotal(),
                r.getFilesFailed() == null ? 0 : r.getFilesFailed());
    }

    private Director director(Authentication auth) {
        return auth == null ? null : directors.findByEmail(auth.getName()).orElse(null);
    }
}

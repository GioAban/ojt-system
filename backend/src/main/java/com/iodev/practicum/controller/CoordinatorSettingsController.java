package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.service.MoaStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Settings ng coordinator: kung alin sa mga online editor ang nakikita ng sarili niyang students. Naka-on ang lahat
 * bilang default; ang pagpatay ay hindi nagbubura ng datos.
 * Batch 16: wala na ang "How students are verified" (wala nang sariling pagpaparehistro); ang column ay naiwan.
 */
@RestController
@RequestMapping("/api/coordinator/settings")
public class CoordinatorSettingsController {

    /** Batch 30: unsubmitLocked = "Don't allow students to unsubmit" (default false) */
    public record Settings(boolean weeklyEditor, boolean dtrMaker, boolean evalEncoding, boolean unsubmitLocked) {}

    /** null = huwag galawin */
    public record Update(Boolean weeklyEditor, Boolean dtrMaker, Boolean evalEncoding, Boolean unsubmitLocked) {}

    /** Ang sagot ng PUT */
    public record Saved(Settings settings) {}

    /** Batch 14: ilang araw bago matapos ang MOA (7-180) */
    public record MoaWarning(Integer days) {}

    @Autowired private CoordinatorRepository coordinatorRepository;

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> get(Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        return ResponseEntity.ok(settings(c));
    }

    @PutMapping
    @Transactional
    public ResponseEntity<?> save(@RequestBody(required = false) Update body, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        if (body == null) return ResponseEntity.badRequest().body("Nothing to change.");
        if (body.weeklyEditor() != null) c.setStudentWeeklyEditor(body.weeklyEditor());
        if (body.dtrMaker() != null) c.setStudentDtrMaker(body.dtrMaker());
        if (body.evalEncoding() != null) c.setStudentEvalEncoding(body.evalEncoding());
        if (body.unsubmitLocked() != null) c.setStudentUnsubmitLocked(body.unsubmitLocked());
        coordinatorRepository.save(c);
        return ResponseEntity.ok(new Saved(settings(c)));
    }

    /** Batch 14: "Warn about MOAs ending within N days" (Advanced settings ng Company & department list) */
    @PatchMapping("/moa-warning-days")
    @Transactional
    public ResponseEntity<?> moaWarningDays(@RequestBody(required = false) MoaWarning body, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        Integer days = body == null ? null : body.days();
        if (days == null || days < MoaStatus.MIN_WARNING_DAYS || days > MoaStatus.MAX_WARNING_DAYS) {
            return ResponseEntity.badRequest().body("Choose from " + MoaStatus.MIN_WARNING_DAYS + " to "
                    + MoaStatus.MAX_WARNING_DAYS + " days.");
        }
        c.setMoaWarningDays(days);
        coordinatorRepository.save(c);
        return ResponseEntity.ok(new MoaWarning(c.getMoaWarningDays()));
    }

    private Settings settings(Coordinator c) {
        return new Settings(c.isStudentWeeklyEditor(), c.isStudentDtrMaker(), c.isStudentEvalEncoding(),
                c.isStudentUnsubmitLocked());
    }

    private Coordinator current(Authentication auth) {
        return auth == null ? null : coordinatorRepository.findByUserEmail(auth.getName()).orElse(null);
    }
}

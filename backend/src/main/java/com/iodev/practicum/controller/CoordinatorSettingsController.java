package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.MoaStatus;
import com.iodev.practicum.service.RegistrationEmailService;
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
 * Settings ng coordinator: kung alin sa mga online editor ang nakikita ng sarili niyang students, at kung paano
 * vine-verify ang registration (email link o mano-mano). Naka-on ang lahat bilang default; EMAIL ang default na paraan.
 * Ang pagpatay ay hindi nagbubura ng datos.
 */
@RestController
@RequestMapping("/api/coordinator/settings")
public class CoordinatorSettingsController {

    /** registrationVerification: EMAIL o MANUAL; waitingRegistrations = ilan ang naghihintay pa (lahat ng semester) */
    public record Settings(boolean weeklyEditor, boolean dtrMaker, boolean evalEncoding, String registrationVerification,
                           long waitingRegistrations) {}

    /** null = huwag galawin. sendLinks: kapag lumipat sa EMAIL, padalhan ng link ang naghihintay (default true). */
    public record Update(Boolean weeklyEditor, Boolean dtrMaker, Boolean evalEncoding, String registrationVerification,
                         Boolean sendLinks) {}

    /** Ang sagot ng PUT: ang settings, at ang nangyari sa pagpalit ng paraan (null kapag hindi pinalitan) */
    public record Saved(Settings settings, RegistrationEmailService.ModeChange modeChange) {}

    /** Batch 14: ilang araw bago matapos ang MOA (7-180) */
    public record MoaWarning(Integer days) {}

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private RegistrationEmailService registrationEmails;
    @Autowired private StudentRegistrationRepository registrations;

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
        RegistrationEmailService.ModeChange change = null;
        if (body.registrationVerification() != null
                && !body.registrationVerification().equalsIgnoreCase(c.getRegistrationVerification())) {
            try {
                change = registrationEmails.changeMode(c, body.registrationVerification(),
                        !Boolean.FALSE.equals(body.sendLinks()));
            } catch (ActionException e) {
                return e.toResponse();
            }
        }
        coordinatorRepository.save(c);
        return ResponseEntity.ok(new Saved(settings(c), change));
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
                c.getRegistrationVerification(), registrations.findWaitingFor(c.getId()).size());
    }

    private Coordinator current(Authentication auth) {
        return auth == null ? null : coordinatorRepository.findByUserEmail(auth.getName()).orElse(null);
    }
}

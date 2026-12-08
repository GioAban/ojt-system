package com.iodev.practicum.controller;

import com.iodev.practicum.model.Director;
import com.iodev.practicum.model.StaffAccountEvent;
import com.iodev.practicum.repository.DirectorRepository;
import com.iodev.practicum.service.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;

/**
 * Batch 27: ang sariling Profile ng director. Mula sa token ang director (walang id sa URL). Nababago: pangalan,
 * mga contact number (sa dati nang directors.contact) at password. Ang email at role ay sa database lang (walang
 * screen na nag-e-edit ng director). Walang email na ipinapadala sa director (wala pang ganoon sa app).
 */
@RestController
@RequestMapping("/api/director/profile")
public class DirectorProfileController {

    public record Details(String fullname, List<String> contacts) {}

    public record Profile(String fullname, String email, String role, List<String> contacts) {}

    private final DirectorRepository directors;
    private final StaffPasswordService passwords;
    private final StaffAccountEvents events;

    public DirectorProfileController(DirectorRepository directors, StaffPasswordService passwords, StaffAccountEvents events) {
        this.directors = directors;
        this.passwords = passwords;
        this.events = events;
    }

    private Director current(Authentication auth) {
        return auth == null ? null : directors.findByEmail(auth.getName()).orElse(null);
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> get(Authentication auth) {
        Director d = current(auth);
        if (d == null) return ResponseEntity.status(403).body("Director profile not found.");
        return ResponseEntity.ok(view(d));
    }

    @PutMapping("/details")
    @Transactional
    public ResponseEntity<?> details(@RequestBody Details body, Authentication auth) {
        Director d = current(auth);
        if (d == null) return ResponseEntity.status(403).body("Director profile not found.");

        FieldErrors errors = new FieldErrors();
        String name = ProfileRules.collapse(body == null ? null : body.fullname());
        String nameProblem = ProfileRules.nameProblem(name);
        if (nameProblem != null) errors.add("fullname", nameProblem);
        String stored = null;
        try {
            stored = ProfileRules.join(ProfileRules.contacts(body == null ? null : body.contacts()));
            if (stored != null && stored.length() > ProfileRules.DIRECTOR_CONTACT_MAX) {
                errors.add("contacts", ProfileRules.DIRECTOR_CONTACTS_LONG);
            }
        } catch (ActionException e) {
            errors.add("contacts", e.getMessage());
        }
        if (!errors.isEmpty()) return errors.toResponse();

        if (!name.equals(d.getFullname())) {
            events.record(StaffAccountEvent.DIRECTOR, d.getId(), StaffAccountEvent.DIRECTOR, d.getId(),
                    StaffAccountEvent.NAME_CHANGED, StaffAccountEvents.change(d.getFullname(), name));
            d.setFullname(name);
        }
        if (!Objects.equals(stored, d.getContact())) {
            events.record(StaffAccountEvent.DIRECTOR, d.getId(), StaffAccountEvent.DIRECTOR, d.getId(),
                    StaffAccountEvent.CONTACT_CHANGED, "changed");
            d.setContact(stored);
        }
        directors.save(d);
        return ResponseEntity.ok(view(d));
    }

    @PostMapping("/password")
    @Transactional
    public ResponseEntity<?> password(@RequestBody StaffPasswordService.ChangeRequest body, Authentication auth,
                                      HttpServletRequest http) {
        Director d = current(auth);
        if (d == null) return ResponseEntity.status(403).body("Director profile not found.");
        return passwords.change(new StaffPasswordService.Target("director:" + d.getId(), d.getEmail(), d.getPassword(),
                null, ch -> {
                    d.setPassword(ch.hash());
                    d.setPasswordChangedAt(ch.at());
                    directors.save(d);
                    events.record(StaffAccountEvent.DIRECTOR, d.getId(), StaffAccountEvent.DIRECTOR, d.getId(),
                            StaffAccountEvent.PASSWORD_CHANGED, null);
                }), body, http.getRemoteAddr());
    }

    private static Profile view(Director d) {
        return new Profile(d.getFullname(), d.getEmail(), "Director", ProfileRules.split(d.getContact()));
    }
}

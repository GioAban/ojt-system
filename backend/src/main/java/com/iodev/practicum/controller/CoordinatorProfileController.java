package com.iodev.practicum.controller;

import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.mail.MailTemplates;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Program;
import com.iodev.practicum.model.StaffAccountEvent;
import com.iodev.practicum.model.User;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.UserRepository;
import com.iodev.practicum.service.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;

/**
 * Batch 27: ang sariling Profile ng coordinator. Ang coordinator ay mula sa token, HINDI sa id sa URL, kaya walang
 * makakapag-edit ng iba. Nababago: pangalan, mga contact number, posisyon, at password. Ang iba (email, employee
 * number, titles, program, college) ay sa director (Coordinators page). Walang kinalaman ang naka-archive na
 * semester: account ito, hindi datos ng semester.
 */
@RestController
@RequestMapping("/api/coordinator/profile")
public class CoordinatorProfileController {

    public record Details(String fullname, List<String> contacts, String position) {}

    public record Profile(String fullname, String email, String role, String employeeNumber, String professionalTitles,
                          String programName, String programAbbreviation, String collegeName, boolean canEditSkills,
                          List<String> contacts, String position) {}

    private final CoordinatorRepository coordinators;
    private final UserRepository users;
    private final StaffPasswordService passwords;
    private final StaffAccountEvents events;
    private final MailService mail;

    public CoordinatorProfileController(CoordinatorRepository coordinators, UserRepository users,
                                        StaffPasswordService passwords, StaffAccountEvents events, MailService mail) {
        this.coordinators = coordinators;
        this.users = users;
        this.passwords = passwords;
        this.events = events;
        this.mail = mail;
    }

    private Coordinator current(Authentication auth) {
        return auth == null ? null : coordinators.findByUserEmail(auth.getName()).orElse(null);
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> get(Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        return ResponseEntity.ok(view(c));
    }

    @PutMapping("/details")
    @Transactional
    public ResponseEntity<?> details(@RequestBody Details body, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        User u = c.getUser();

        FieldErrors errors = new FieldErrors();
        String name = ProfileRules.collapse(body == null ? null : body.fullname());
        String nameProblem = ProfileRules.nameProblem(name);
        if (nameProblem != null) errors.add("fullname", nameProblem);
        String position = ProfileRules.collapse(body == null ? null : body.position());
        String positionProblem = ProfileRules.positionProblem(position);
        if (positionProblem != null) errors.add("position", positionProblem);
        List<String> contacts = List.of();
        try {
            contacts = ProfileRules.contacts(body == null ? null : body.contacts());
        } catch (ActionException e) {
            errors.add("contacts", e.getMessage());
        }
        if (!errors.isEmpty()) return errors.toResponse();

        String storedContacts = ProfileRules.join(contacts);
        String storedPosition = position.isEmpty() ? null : position;
        if (!name.equals(u.getFullname())) {
            events.record(StaffAccountEvent.USER, u.getId(), StaffAccountEvent.USER, u.getId(), StaffAccountEvent.NAME_CHANGED,
                    StaffAccountEvents.change(u.getFullname(), name));
            u.setFullname(name);
            users.save(u);
        }
        if (!Objects.equals(storedContacts, c.getContactNumbers())) {
            events.record(StaffAccountEvent.USER, u.getId(), StaffAccountEvent.USER, u.getId(), StaffAccountEvent.CONTACT_CHANGED, "changed");
            c.setContactNumbers(storedContacts);
        }
        if (!Objects.equals(storedPosition, c.getPosition())) {
            events.record(StaffAccountEvent.USER, u.getId(), StaffAccountEvent.USER, u.getId(), StaffAccountEvent.POSITION_CHANGED,
                    StaffAccountEvents.change(c.getPosition(), storedPosition));
            c.setPosition(storedPosition);
        }
        coordinators.save(c);
        return ResponseEntity.ok(view(c));
    }

    @PostMapping("/password")
    @Transactional
    public ResponseEntity<?> password(@RequestBody StaffPasswordService.ChangeRequest body, Authentication auth,
                                      HttpServletRequest http) {
        Coordinator c = current(auth);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        User u = c.getUser();
        return passwords.change(new StaffPasswordService.Target("user:" + u.getId(), u.getEmail(), u.getPassword(),
                c.getEmployeeNumber(), ch -> {
                    u.setPassword(ch.hash());
                    u.setPasswordChangedAt(ch.at());
                    users.save(u);
                    events.record(StaffAccountEvent.USER, u.getId(), StaffAccountEvent.USER, u.getId(),
                            StaffAccountEvent.PASSWORD_CHANGED, null);
                    // Kapareho ng abiso ng Forgot password; ipinapadala pagkatapos ng commit
                    mail.send(u.getEmail(), MailTemplates.passwordChanged(com.iodev.practicum.util.CollegeNames.of(c),
                            firstWord(u.getFullname()), mail.webUrl("/login"), "the OJT director"));
                }), body, http.getRemoteAddr());
    }

    private static Profile view(Coordinator c) {
        User u = c.getUser();
        Program p = c.getProgram();
        return new Profile(u.getFullname(), u.getEmail(), "Coordinator", c.getEmployeeNumber(), c.getProfessionalTitles(),
                p == null ? null : p.getName(), p == null ? null : p.getAbbreviation(),
                p == null || p.getCollege() == null ? null : p.getCollege().getName(), c.canEditSkills(),
                ProfileRules.split(c.getContactNumbers()), c.getPosition());
    }

    private static String firstWord(String fullname) {
        if (fullname == null) return null;
        String t = fullname.trim();
        int sp = t.indexOf(' ');
        return sp < 0 ? t : t.substring(0, sp);
    }
}

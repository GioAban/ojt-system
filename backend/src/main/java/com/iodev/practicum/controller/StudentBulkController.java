package com.iodev.practicum.controller;

import com.iodev.practicum.dto.StudentManagementDtos.BulkItem;
import com.iodev.practicum.dto.StudentManagementDtos.BulkRequest;
import com.iodev.practicum.dto.StudentManagementDtos.BulkResult;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentAccountEvent;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.service.AccountEvents;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.StudentAccountService;
import com.iodev.practicum.service.PreparedChange;
import com.iodev.practicum.service.StudentProfileService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * Batch 16: bulk na gawa sa Students list (Reset password, Disable, Enable, Archive, Unarchive, Change
 * course code/subject code/year). Bawat id ay sariling transaction; bawat id ay may sagot (kasama ang "Not your student" na hindi
 * kailanman binabago o pinapangalanan); hanggang 500 bawat tawag; 30 tawag bawat 10 minuto bawat coordinator.
 */
@RestController
@RequestMapping("/api/coordinator/student-management/bulk")
public class StudentBulkController {

    public static final int MAX = 500;
    static final String TOO_MANY = "You've made a lot of changes in a short time. Please wait a few minutes and try again.";

    @Autowired private CoordinatorRepository coordinators;
    @Autowired private StudentManagementRepository students;
    @Autowired private StudentAccountService accounts;
    @Autowired private StudentProfileService profiles;
    @Autowired private AccountEvents events;
    @Autowired private RateLimiter limiter;
    @Autowired private com.iodev.practicum.service.StudentVerificationService verification;
    @Autowired private PlatformTransactionManager transactionManager;

    private interface Action {
        /** Ibinabalik ang bagong status; nagbabato ng Skip kapag walang kailangang gawin */
        String apply(Coordinator c, Long id, String bulkId);
    }

    /** Walang nagawa pero hindi mali (hal. naka-disable na) */
    private static final class Skip extends RuntimeException {
        Skip(String message) { super(message); }
    }

    @PostMapping("/{action}")
    public ResponseEntity<?> bulk(@PathVariable String action, @RequestBody(required = false) BulkRequest r,
                                  Authentication auth) {
        Coordinator c = coordinators.findByUserEmail(auth.getName()).orElse(null);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        List<Long> ids = r == null || r.ids() == null ? List.of() : new ArrayList<>(new LinkedHashSet<>(r.ids()));
        ids.removeIf(Objects::isNull);
        if (ids.isEmpty()) return ResponseEntity.badRequest().body("Choose at least one student.");
        if ("fields".equals(action)) {
            String bad = fieldsProblem(r);
            if (bad != null) return ResponseEntity.badRequest().body(bad);
        }

        Action a = switch (action) {
            case "reset-password" -> (co, id, b) -> accounts.resetPassword(co, id, b).state();
            case "disable" -> {
                String reason = r.reason();
                yield (co, id, b) -> {
                    if (!accounts.disable(co, id, reason, b)) throw new Skip("Already disabled.");
                    return Student.DISABLED;
                };
            }
            case "enable" -> (co, id, b) -> {
                if (!accounts.enable(co, id, b)) throw new Skip("Already enabled.");
                return "ENABLED";
            };
            case "archive" -> (co, id, b) -> {
                if (!accounts.archive(co, id, true, b)) throw new Skip("Already archived.");
                return "ARCHIVED";
            };
            case "unarchive" -> (co, id, b) -> {
                if (!accounts.archive(co, id, false, b)) throw new Skip("Not archived.");
                return "ACTIVE";
            };
            case "fields" -> fields(r);
            // Batch 22: ang hindi naghihintay ay nilalaktawan ("Already verified." atbp.), hindi mali
            case "verify" -> (co, id, b) -> {
                try {
                    return verification.verify(co, id, b).state();
                } catch (ActionException e) {
                    if (e.getStatus() == 409) throw new Skip(e.getMessage());
                    throw e;
                }
            };
            case "resend-link" -> (co, id, b) -> {
                try {
                    verification.resendByCoordinator(co, id, b);
                    return "LINK_SENT";
                } catch (ActionException e) {
                    if (e.getStatus() == 409 || e.getStatus() == 429) throw new Skip(e.getMessage());
                    throw e;
                }
            };
            default -> null;
        };
        if (a == null) return ResponseEntity.notFound().build();
        if (!limiter.allow("student-bulk:" + c.getId(), 30, 10 * 60_000)) {
            return ResponseEntity.status(429).body(TOO_MANY);
        }

        String bulkId = UUID.randomUUID().toString();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        List<BulkItem> items = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        int done = 0;
        for (int i = 0; i < ids.size(); i++) {
            Long id = ids.get(i);
            if (i >= MAX) {
                items.add(new BulkItem(id, null, false, null, "Not processed (max " + MAX + " at a time). Run it again for the rest.", null));
                continue;
            }
            try {
                String status = tx.execute(st -> a.apply(c, id, bulkId));
                done++;
                items.add(new BulkItem(id, nameOf(c, id), true, status, null, null));
            } catch (Skip e) {
                items.add(new BulkItem(id, nameOf(c, id), false, null, "Skipped: " + lower(e.getMessage()), null));
            } catch (ActionException e) {
                // 403: hindi sa coordinator na ito; walang pangalan na ibinabalik
                String name = e.getStatus() == 403 || e.getStatus() == 404 ? null : nameOf(c, id);
                String reason = e.getStatus() == 403 ? "Not your student." : e.getMessage();
                items.add(new BulkItem(id, name, false, null, reason, null));
                problems.add((name == null ? "#" + id : name) + ": " + reason);
            } catch (RuntimeException e) {
                // Batch 24: ang naka-archive na semester ay may sariling malinaw na dahilan
                com.iodev.practicum.service.SemesterArchivedException archived =
                        com.iodev.practicum.config.ApiErrorAdvice.find(e);
                String reason = archived != null ? "This semester is archived." : "Couldn't save. Try again.";
                items.add(new BulkItem(id, nameOf(c, id), false, null, reason, null));
                if (archived != null) problems.add(nameOf(c, id) + ": " + reason);
            }
        }
        return ResponseEntity.ok(new BulkResult(done, ids.size() - done, problems, items, 0));
    }

    private static String lower(String m) {
        return m == null || m.isEmpty() ? "" : Character.toLowerCase(m.charAt(0)) + m.substring(1);
    }

    /** Pangalan lang ng sariling student (hindi kailanman ng iba) */
    private String nameOf(Coordinator c, Long id) {
        return students.findById(id)
                .filter(s -> s.getCoordinator() != null && s.getCoordinator().getId().equals(c.getId()))
                .map(StudentAccountService::name).orElse(null);
    }

    /**
     * Change course code / subject code / year: ang walang laman ay hindi binabago; parehong pagsusuri ng Edit
     * (malalaking titik ang bagong Course code at Subject code). Ito ang paraan para magkaroon ng Subject code ang
     * mga dati nang student.
     */
    private Action fields(BulkRequest r) {
        String course = blankToNull(r.course());
        String subject = blankToNull(r.ojtSubjectCode());
        String year = blankToNull(r.year());
        return (co, id, b) -> {
            Student s = accounts.owned(co, id);
            List<String> changed = new ArrayList<>();
            if (course != null) {
                PreparedChange c = profiles.check(s, "course", course);
                if (!c.unchanged()) {
                    c.run();
                    changed.add("course code");
                }
            }
            if (subject != null) {
                PreparedChange c = profiles.check(s, "ojtSubjectCode", subject);
                if (!c.unchanged()) {
                    c.run();
                    changed.add("subject code");
                }
            }
            if (year != null) {
                String y = profiles.validYear(year);
                if (!Objects.equals(y, s.getYear())) {
                    s.setYear(y);
                    changed.add("year");
                }
            }
            if (changed.isEmpty()) throw new Skip("Already the same.");
            students.save(s);
            events.byCoordinator(s, StudentAccountEvent.EDITED, co, String.join(", ", changed), b);
            return "UPDATED";
        };
    }

    /** Ang mali sa Change course code / subject code / year bago galawin ang kahit isang student; null kapag ayos */
    private static String fieldsProblem(BulkRequest r) {
        String course = blankToNull(r.course());
        String subject = blankToNull(r.ojtSubjectCode());
        String year = blankToNull(r.year());
        if (course == null && subject == null && year == null) {
            return "Enter a course code, subject code or year to change.";
        }
        try {
            StudentProfileService.validCourse(course);
            StudentProfileService.validSubjectCode(subject);
        } catch (ActionException e) {
            return e.getMessage();
        }
        return null;
    }

    private static String blankToNull(String v) {
        if (v == null) return null;
        String t = v.trim().replaceAll("\\s+", " ");
        return t.isEmpty() ? null : t;
    }
}

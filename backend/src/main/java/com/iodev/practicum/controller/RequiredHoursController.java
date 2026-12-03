package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.RequiredHoursChange;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.RequiredHoursChangeRepository;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.RequiredHoursService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Batch 13: required hours ng students ng coordinator. Ang required hours ng program ay sa director lang
 * (Programs); dito, custom na halaga para sa sariling students (isa o marami) o ibalik sa program.
 */
@RestController
@RequestMapping("/api/coordinator")
public class RequiredHoursController {

    /** Pinakamaraming student sa isang bulk na kahilingan */
    private static final int MAX_BULK = 500;

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private StudentRepository studentRepository;
    @Autowired private RequiredHoursChangeRepository changeRepository;
    @Autowired private RequiredHoursService service;
    @PersistenceContext private EntityManager em;

    public record SettingsView(String programName, String programAbbreviation, BigDecimal programHours,
                               long students, long followingProgram, long custom, long withoutHours,
                               LastChange lastProgramChange) {}

    public record LastChange(BigDecimal oldHours, BigDecimal newHours, int studentsUpdated, String changedAt) {}

    /** Isang student: { hours: 486 | null (= ibalik sa program), previous?: ang nakita } */
    @PatchMapping("/students/{id}/required-hours")
    @Transactional
    public ResponseEntity<?> setOne(@PathVariable Long id, @RequestBody(required = false) Map<String, Object> body,
                                    Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        Student s = studentRepository.findById(id).orElse(null);
        if (s == null) return ResponseEntity.notFound().build();
        if (!s.getCoordinator().getId().equals(c.getId())) {
            return ResponseEntity.status(403).body("You can only edit your own students.");
        }
        try {
            BigDecimal hours = number(body, "hours");
            boolean check = body != null && body.containsKey("previous");
            BigDecimal previous = check ? number(body, "previous") : null;
            return ResponseEntity.ok(service.setForStudent(c, s, hours, check, previous));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Marami: { studentIds: [...], hours: 486 | null (= ibalik sa program) }; ang sagot ay gaya ng ibang bulk */
    @PostMapping("/bulk/required-hours")
    @Transactional
    public ResponseEntity<?> setMany(@RequestBody(required = false) Map<String, Object> body, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        List<Long> ids = new ArrayList<>();
        if (body != null && body.get("studentIds") instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Number n) ids.add(n.longValue());
            }
        }
        if (ids.isEmpty()) return ResponseEntity.badRequest().body("Select at least one student.");
        if (ids.size() > MAX_BULK) return ResponseEntity.badRequest().body("Select at most " + MAX_BULK + " students.");
        try {
            BigDecimal hours = number(body, "hours");
            List<Student> found = studentRepository.findAllById(ids);
            List<Student> own = found.stream().filter(s -> s.getCoordinator().getId().equals(c.getId())).toList();
            RequiredHoursService.BulkResult r = service.setForStudents(c, own, hours);
            int notFound = ids.size() - own.size();
            List<String> reasons = new ArrayList<>(r.reasons());
            if (notFound > 0) reasons.add("not your student");
            return ResponseEntity.ok(new RequiredHoursService.BulkResult(r.updated(), r.skipped() + notFound,
                    reasons.stream().distinct().toList()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Settings: ang required hours ng program (basa lang) at ilan ang sumusunod / custom */
    @GetMapping("/settings/required-hours")
    @Transactional(readOnly = true)
    public ResponseEntity<?> settings(Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        Object[] r = (Object[]) em.createNativeQuery("SELECT COUNT(*), "
                        + "SUM(CASE WHEN s.training_duration_source = 'program' THEN 1 ELSE 0 END), "
                        + "SUM(CASE WHEN s.training_duration_source = 'custom' THEN 1 ELSE 0 END), "
                        + "SUM(CASE WHEN s.training_duration IS NULL THEN 1 ELSE 0 END) "
                        + "FROM students s JOIN semesters sem ON sem.id = s.semester_id "
                        + "WHERE s.coordinator_id = :cid AND sem.is_archived = 0")
                .setParameter("cid", c.getId())
                .getSingleResult();
        LastChange last = c.getProgram() == null ? null
                : changeRepository.findFirstByProgramIdAndKindOrderByIdDesc(c.getProgram().getId(),
                        RequiredHoursChange.PROGRAM)
                .map(x -> new LastChange(x.getOldHours(), x.getNewHours(), x.getStudentsUpdated(),
                        x.getChangedAt() == null ? null : x.getChangedAt().toLocalDateTime().toString()))
                .orElse(null);
        return ResponseEntity.ok(new SettingsView(
                c.getProgram() == null ? null : c.getProgram().getName(),
                c.getProgram() == null ? null : c.getProgram().getAbbreviation(),
                RequiredHoursService.programHours(c),
                num(r[0]), num(r[1]), num(r[2]), num(r[3]), last));
    }

    // ---------------------------------------------------------------------

    /** null o "" = null; kung hindi, numero (ibinabato ang 400 kapag hindi) */
    static BigDecimal number(Map<String, Object> body, String key) {
        Object v = body == null ? null : body.get(key);
        if (v == null || (v instanceof String str && str.isBlank())) return null;
        try {
            return new BigDecimal(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            throw ActionException.bad("Enter the required hours as a number.");
        }
    }

    private static long num(Object o) {
        return o == null ? 0 : ((Number) o).longValue();
    }

    private Coordinator current(Authentication auth) {
        return auth == null ? null : coordinatorRepository.findByUserEmail(auth.getName()).orElse(null);
    }

    private ResponseEntity<?> noProfile() {
        return ResponseEntity.status(403).body("Coordinator profile not found.");
    }
}

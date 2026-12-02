package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CoordinatorRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * "To do" ng Dashboard: mga bilang na may direktang link (naghihintay ng checking, registration,
 * application). Maliliit na COUNT query lang; walang binabago.
 */
@RestController
public class CoordinatorTodoController {

    public record Todo(long forChecking, long pendingRegistrations, long pendingApplications) {}

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private JdbcTemplate jdbc;

    @GetMapping("/api/coordinator/dashboard/todo")
    @Transactional(readOnly = true)
    public ResponseEntity<?> todo(@RequestParam Long semesterId, Authentication auth) {
        Coordinator c = coordinatorRepository.findByUserEmail(auth.getName()).orElse(null);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        Long cid = c.getId();

        String mine = " from students s where s.coordinator_id = ? and s.semester_id = ? and s.is_archived = 0";
        // Isang student + gawain = isa (kahit maraming file)
        long requirements = count("select count(distinct a.student_id, a.document_requirement_id) from document_requirement_attachments a"
                + " where a.status = 'For Checking' and a.student_id in (select s.id" + mine + ")", cid, semesterId);
        // Hindi kasama ang naka-archive na linggo o buwan (nakatago rin sila sa Tracking)
        long weekly = count("select count(*) from signed_weekly_reports w join monthly_weekly_reports m on m.id = w.monthly_weekly_report_id"
                + " where w.status = 'For Checking' and m.is_archived = 0"
                + " and w.student_id in (select s.id" + mine + ")", cid, semesterId);
        long dtr = count("select count(*) from signed_dtrs d join monthly_dtrs m on m.id = d.monthly_dtr_id"
                + " where d.status = 'For Checking' and m.is_archived = 0"
                + " and d.student_id in (select s.id" + mine + ")", cid, semesterId);
        // Sa mano-manong pag-verify, kasama ang naghihintay na i-verify ng coordinator mismo
        String waiting = c.isManualVerification() ? "r.status in ('PENDING', 'EMAIL_PENDING')" : "r.status = 'PENDING'";
        long registrations = count("select count(*) from student_registrations r where " + waiting
                + " and r.coordinator_id = ? and r.semester_id = ?", cid, semesterId);
        long applications = count("select count(*) from company_applications a where a.status = 'PENDING'"
                + " and a.student_id in (select s.id" + mine + ")", cid, semesterId);
        return ResponseEntity.ok(new Todo(requirements + weekly + dtr, registrations, applications));
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }
}

package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * "To do" ng Dashboard: mga bilang na may direktang link (naghihintay ng checking, hindi pa naka-set up na account,
 * application). Maliliit na COUNT query lang; walang binabago.
 * Batch 16: ang "Registrations to approve" ay napalitan ng "Not set up yet" (Imported, Temporary password, Expired;
 * hindi naka-archive o naka-disable), gamit ang parehong tuntunin ng badge (Student.accountDisplay).
 */
@RestController
public class CoordinatorTodoController {

    /** notSetUpExpiringSoon: sa mga hindi pa naka-set up, ilan ang mag-e-expire sa loob ng 7 araw */
    /**
     * Batch 22: waitingVerification = tapos na ang setup at naghihintay (Email o ikaw); waitingStale (Email mode lang) =
     * naipadala ang link mahigit 1 araw na, hindi naipadala, o "This isn't me"; waitingStaleList = hanggang 5 pangalan.
     */
    public record Todo(long forChecking, long notSetUp, long notSetUpExpiringSoon, long pendingApplications,
                       long waitingVerification, long waitingStale,
                       java.util.List<com.iodev.practicum.service.StudentVerificationService.Stale> waitingStaleList) {
        public Todo(long forChecking, long notSetUp, long notSetUpExpiringSoon, long pendingApplications) {
            this(forChecking, notSetUp, notSetUpExpiringSoon, pendingApplications, 0, 0, java.util.List.of());
        }
    }

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StudentManagementRepository students;

    @GetMapping("/api/coordinator/dashboard/todo")
    @Transactional(readOnly = true)
    public ResponseEntity<?> todo(@RequestParam Long semesterId, Authentication auth) {
        Coordinator c = coordinatorRepository.findByUserEmail(auth.getName()).orElse(null);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        Long cid = c.getId();

        String mine = " from students s where s.coordinator_id = ? and s.semester_id = ? and s.is_archived = 0";
        // Isang student + gawain = isa (kahit maraming file)
        // Batch 21: hindi to-do ang naiwang file ng student na hindi na kailangan ang requirement
        long requirements = count("select count(distinct a.student_id, a.document_requirement_id) from document_requirement_attachments a"
                + " join document_requirements r on r.id = a.document_requirement_id join students sa on sa.id = a.student_id"
                + " where a.status = 'For Checking' and a.student_id in (select s.id" + mine + ")"
                + " and " + com.iodev.practicum.service.RequirementAudience.sqlApplies("r", "sa"), cid, semesterId);
        // Hindi kasama ang naka-archive na linggo o buwan (nakatago rin sila sa Tracking)
        long weekly = count("select count(*) from signed_weekly_reports w join monthly_weekly_reports m on m.id = w.monthly_weekly_report_id"
                + " where w.status = 'For Checking' and m.is_archived = 0"
                + " and w.student_id in (select s.id" + mine + ")", cid, semesterId);
        long dtr = count("select count(*) from signed_dtrs d join monthly_dtrs m on m.id = d.monthly_dtr_id"
                + " where d.status = 'For Checking' and m.is_archived = 0"
                + " and d.student_id in (select s.id" + mine + ")", cid, semesterId);
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        long notSetUp = 0;
        long expiringSoon = 0;
        long waiting = 0;
        boolean emailMode = !c.isManualVerification();
        java.util.List<Student> stale = new java.util.ArrayList<>();
        java.time.LocalDateTime staleBefore = now.minus(com.iodev.practicum.service.StudentVerificationService.STALE_AFTER);
        for (Student s : students.findForManagement(cid, semesterId)) {
            if (Boolean.TRUE.equals(s.getIsArchived())) continue;
            String state = s.accountDisplay(now);
            // Batch 22: hiwalay sa "Not set up yet" (tapos na ang setup nila)
            if (Student.VERIFY_EMAIL.equals(state) || Student.AWAITING_APPROVAL.equals(state)) {
                waiting++;
                if (emailMode && (s.getVerifyLinkProblem() != null || s.getVerifyLinkSentAt() == null
                        || s.getVerifyLinkSentAt().isBefore(staleBefore))) stale.add(s);
                continue;
            }
            if (!Student.IMPORTED.equals(state) && !Student.TEMPORARY.equals(state) && !Student.EXPIRED.equals(state)) continue;
            notSetUp++;
            java.time.LocalDateTime exp = s.getDefaultPasswordExpiresAt();
            if (exp != null && exp.isAfter(now) && exp.isBefore(now.plusDays(7))) expiringSoon++;
        }
        // Batch 19: wala nang application; laging 0 para sa lumang naka-cache na app.
        // TANGGALIN ang pendingApplications sa susunod na release.
        stale.sort(java.util.Comparator.comparing((Student s) -> s.getVerifyLinkSentAt(),
                java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder())));
        java.util.List<com.iodev.practicum.service.StudentVerificationService.Stale> staleList = stale.stream().limit(5)
                .map(s -> new com.iodev.practicum.service.StudentVerificationService.Stale(s.getId(),
                        s.getLastname() + ", " + s.getFirstname(),
                        s.getVerifyLinkSentAt() == null ? null : s.getVerifyLinkSentAt().withNano(0).toString(),
                        s.getVerifyLinkProblem()))
                .toList();
        return ResponseEntity.ok(new Todo(requirements + weekly + dtr, notSetUp, expiringSoon, 0,
                waiting, stale.size(), staleList));
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }
}

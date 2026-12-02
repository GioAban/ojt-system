package com.iodev.practicum.service;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentDepartmentHistory;
import com.iodev.practicum.repository.StudentDepartmentHistoryRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.util.List;

/**
 * Iisang sumusulat ng kasaysayan ng company/department ng student. Hindi kailanman pinapalitan ang lumang row:
 * ang lipat ay nagsasara ng bukas na row (ended_at, end_reason) at gumagawa ng bago. Pagkatapos ng Complete OJT,
 * ang revert ay nagbubukas ulit ng huling row (gaya ng dati).
 */
@Service
public class PlacementHistory {

    public static final String ASSIGN = "assign";
    public static final String BULK = "bulk";
    public static final String APPLICATION = "application";
    public static final String REPORT = "report";
    public static final String BACKFILL = "backfill";
    /** Galing sa Companies (Deployed students / Company information) */
    public static final String COMPANY = "company";

    public static final String TRANSFERRED = "transferred";
    public static final String UNASSIGNED = "unassigned";
    public static final String COMPLETED = "completed";

    @Autowired private StudentDepartmentHistoryRepository historyRepository;

    /** Bagong placement: isinasara ang bukas (transferred) at gumagawa ng bagong row. Hindi binabago ang student. */
    public StudentDepartmentHistory start(Student student, Department department, Coordinator by, String source,
                                          String reason) {
        Timestamp now = new Timestamp(System.currentTimeMillis());
        boolean hadPrevious = student.getDepartment() != null || historyRepository.countByStudentId(student.getId()) > 0;
        end(student, now, TRANSFERRED);

        StudentDepartmentHistory h = new StudentDepartmentHistory();
        h.setStudent(student);
        h.setDepartment(department);
        h.setType(hadPrevious ? "transferred" : "initial");
        h.setStartedAt(now);
        h.setCompanyName(department.getCompany() == null ? null : department.getCompany().getName());
        h.setDepartmentName(department.getName());
        h.setChangedByUserId(userIdOf(by));
        h.setReason(cleanReason(reason));
        h.setSource(source);
        h.setStartEstimated(false);
        // Ang petsa ng training ng student ay kinokopya lang kapag nasa loob ng bagong panahon (hal. itinakda bago i-deploy)
        java.time.LocalDate day = now.toLocalDateTime().toLocalDate();
        java.time.LocalDate start = TrainingDatesService.parseStored(student.getStartTrainingDate());
        if (start != null && !start.isBefore(day.minusDays(TrainingDatesService.CARRY_DAYS))) {
            h.setTrainingStart(start);
            if (student.getEndTrainingDate() != null && !student.getEndTrainingDate().isBefore(start)) {
                h.setTrainingEnd(student.getEndTrainingDate());
            }
        }
        return historyRepository.save(h);
    }

    /** Isinasara ang bukas na placement sa petsang ito (hindi bababa sa simula nito) */
    public void end(Student student, Timestamp at, String endReason) {
        end(student, at, endReason, null);
    }

    /** Pareho, may opsyonal na dahilan (hal. kapag inalis sa company) */
    public void end(Student student, Timestamp at, String endReason, String note) {
        String why = cleanReason(note);
        List<StudentDepartmentHistory> open = historyRepository.findByStudentIdAndEndedAtIsNull(student.getId());
        for (StudentDepartmentHistory h : open) {
            h.setEndedAt(h.getStartedAt() != null && at.before(h.getStartedAt()) ? h.getStartedAt() : at);
            h.setEndReason(endReason);
            if (why != null) h.setEndNote(why);
        }
        historyRepository.saveAll(open);
    }

    /** Revert mula sa Completed: binubuksan ulit ang huling row ng kasalukuyang department */
    public void reopen(Student student) {
        Department department = student.getDepartment();
        if (department == null || !historyRepository.findByStudentIdAndEndedAtIsNull(student.getId()).isEmpty()) return;
        historyRepository.findFirstByStudentIdAndDepartmentIdOrderByIdDesc(student.getId(), department.getId())
                .ifPresent(h -> {
                    h.setEndedAt(null);
                    h.setEndReason(null);
                    historyRepository.save(h);
                });
    }

    /**
     * Ang kasalukuyang panahon ng student: ang bukas na row; kapag wala (hal. Completed), ang pinakahuling row ng
     * kasalukuyang department. null kapag wala pang company.
     */
    public StudentDepartmentHistory current(Student student) {
        List<StudentDepartmentHistory> open = historyRepository.findByStudentIdAndEndedAtIsNull(student.getId());
        if (!open.isEmpty()) return open.get(open.size() - 1);
        Department d = student.getDepartment();
        if (d == null) return null;
        return historyRepository.findFirstByStudentIdAndDepartmentIdOrderByIdDesc(student.getId(), d.getId()).orElse(null);
    }

    /** "  " -> null; lampas 300 ay mali */
    public static String cleanReason(String reason) {
        String why = reason == null ? "" : reason.trim().replaceAll("\s+", " ");
        if (why.length() > 300) throw ActionException.bad("Reason is too long (max 300 characters).");
        return why.isEmpty() ? null : why;
    }

    private static Long userIdOf(Coordinator c) {
        return c == null || c.getUser() == null ? null : c.getUser().getId();
    }
}

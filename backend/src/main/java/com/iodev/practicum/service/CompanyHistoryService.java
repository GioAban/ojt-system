package com.iodev.practicum.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Basa ng kasaysayan ng company ng student (para sa StudentDrawer at sa Excel).
 * Ang DTR, weekly report at evaluation ay walang company; itinatapat sila sa panahon ayon sa petsa:
 * DTR = due date ng buwan (o kung kailan na-upload kapag walang due date), weekly report = simula ng linggo,
 * evaluation = kung kailan ito ipinasa. Ang panahon ay [simula, katapusan); null na katapusan = hanggang ngayon.
 */
@Service
@Transactional(readOnly = true)
public class CompanyHistoryService {

    /** Isang panahon sa isang company/department */
    public record Period(Long id, String company, String department, LocalDateTime startedAt, boolean startEstimated,
                         LocalDateTime endedAt, String endReason, String reason, String changedBy, String source,
                         long dtrs, long weeklyReports, long evaluations,
                         /* Batch 11: dahilan ng pag-alis, petsa ng training sa panahong ito, mga binagong petsa */
                         String endNote, String trainingStart, String trainingEnd, List<DateChange> dateChanges) {}

    /** Isang pagbabago ng petsa ng training (placement_date_changes) */
    public record DateChange(String field, String oldValue, String newValue, String changedBy, String reason,
                             LocalDateTime at) {}

    @PersistenceContext private EntityManager em;

    /** Pinakabago ang una. Ang tumatawag ang sumusuri na kanya ang student. */
    @SuppressWarnings("unchecked")
    public List<Period> history(Long studentId) {
        List<Object[]> rows = em.createNativeQuery("SELECT h.id, COALESCE(h.company_name, c.name), "
                        + "COALESCE(h.department_name, d.name), h.started_at, COALESCE(h.start_estimated, 0), h.ended_at, "
                        + "h.end_reason, h.reason, u.fullname, h.source, h.end_note, h.training_start, h.training_end "
                        + "FROM student_department_history h "
                        + "LEFT JOIN departments d ON d.id = h.department_id LEFT JOIN companies c ON c.id = d.company_id "
                        + "LEFT JOIN users u ON u.id = h.changed_by_user_id WHERE h.student_id = :s "
                        + "ORDER BY h.started_at DESC, h.id DESC")
                .setParameter("s", studentId).getResultList();
        List<LocalDateTime> dtrDates = dates("SELECT COALESCE(m.due_date, sd.created_at) FROM signed_dtrs sd "
                + "JOIN monthly_dtrs m ON m.id = sd.monthly_dtr_id WHERE sd.student_id = :s", studentId);
        List<LocalDateTime> weekDates = dates("SELECT w.month_from FROM signed_weekly_reports sw "
                + "JOIN monthly_weekly_reports w ON w.id = sw.monthly_weekly_report_id WHERE sw.student_id = :s", studentId);
        List<LocalDateTime> evalDates = dates("SELECT se.created_at FROM signed_evaluations se WHERE se.student_id = :s",
                studentId);

        // Mga binagong petsa ng training, nakapangkat ayon sa panahon (history_id)
        java.util.Map<Long, List<DateChange>> changes = new java.util.HashMap<>();
        for (Object[] c : (List<Object[]>) em.createNativeQuery("SELECT p.history_id, p.field, p.old_value, p.new_value, "
                        + "u.fullname, p.reason, p.created_at FROM placement_date_changes p "
                        + "LEFT JOIN users u ON u.id = p.changed_by_user_id WHERE p.student_id = :s ORDER BY p.id DESC")
                .setParameter("s", studentId).getResultList()) {
            if (c[0] == null) continue;
            changes.computeIfAbsent(((Number) c[0]).longValue(), k -> new ArrayList<>())
                    .add(new DateChange(str(c[1]), str(c[2]), str(c[3]), str(c[4]), str(c[5]), time(c[6])));
        }

        List<Period> out = new ArrayList<>();
        for (Object[] r : rows) {
            LocalDateTime start = time(r[3]), end = time(r[5]);
            long id = ((Number) r[0]).longValue();
            out.add(new Period(id, str(r[1]), str(r[2]), start,
                    r[4] instanceof Number n ? n.intValue() != 0 : Boolean.TRUE.equals(r[4]), end, str(r[6]), str(r[7]),
                    str(r[8]), str(r[9]), within(dtrDates, start, end), within(weekDates, start, end),
                    within(evalDates, start, end), str(r[10]), day(r[11]), day(r[12]),
                    changes.getOrDefault(id, List.of())));
        }
        return out;
    }

    /** Lahat ng panahon ng mga student ng coordinator (walang bilang ng DTR/report), pinakabago ang una */
    @SuppressWarnings("unchecked")
    public java.util.Map<Long, List<Period>> periodsByStudent(Long coordinatorId) {
        List<Object[]> rows = em.createNativeQuery("SELECT h.student_id, h.id, COALESCE(h.company_name, c.name), "
                        + "COALESCE(h.department_name, d.name), h.started_at, COALESCE(h.start_estimated, 0), h.ended_at "
                        + "FROM student_department_history h JOIN students s ON s.id = h.student_id "
                        + "LEFT JOIN departments d ON d.id = h.department_id LEFT JOIN companies c ON c.id = d.company_id "
                        + "WHERE s.coordinator_id = :c ORDER BY h.student_id, h.started_at DESC, h.id DESC")
                .setParameter("c", coordinatorId).getResultList();
        java.util.Map<Long, List<Period>> out = new java.util.HashMap<>();
        for (Object[] r : rows) {
            out.computeIfAbsent(((Number) r[0]).longValue(), k -> new ArrayList<>()).add(new Period(
                    ((Number) r[1]).longValue(), str(r[2]), str(r[3]), time(r[4]),
                    r[5] instanceof Number n ? n.intValue() != 0 : Boolean.TRUE.equals(r[5]), time(r[6]),
                    null, null, null, null, 0, 0, 0, null, null, null, List.of()));
        }
        return out;
    }

    /** Ang company sa petsang ito ayon sa mga panahon; "" kapag walang tumapat */
    public static String companyAt(List<Period> periods, LocalDateTime at) {
        if (at == null) return "";
        for (Period p : periods) {
            if (p.startedAt() != null && !at.isBefore(p.startedAt()) && (p.endedAt() == null || at.isBefore(p.endedAt()))) {
                return p.company();
            }
        }
        return "";
    }

    static long within(List<LocalDateTime> dates, LocalDateTime start, LocalDateTime end) {
        if (start == null) return 0;
        return dates.stream().filter(d -> d != null && !d.isBefore(start) && (end == null || d.isBefore(end))).count();
    }

    @SuppressWarnings("unchecked")
    private List<LocalDateTime> dates(String sql, Long studentId) {
        List<Object> raw = em.createNativeQuery(sql).setParameter("s", studentId).getResultList();
        List<LocalDateTime> out = new ArrayList<>();
        for (Object o : raw) out.add(time(o));
        return out;
    }

    public static LocalDateTime time(Object o) {
        if (o == null) return null;
        if (o instanceof java.sql.Timestamp t) return t.toLocalDateTime();
        if (o instanceof LocalDateTime t) return t;
        if (o instanceof java.sql.Date d) return d.toLocalDate().atStartOfDay();
        if (o instanceof java.time.LocalDate d) return d.atStartOfDay();
        try {
            return LocalDateTime.parse(o.toString().replace(' ', 'T'));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Petsa lang ("2026-02-10") o null */
    private static String day(Object o) {
        LocalDateTime t = time(o);
        return t == null ? null : t.toLocalDate().toString();
    }

    private static String str(Object o) {
        return o == null ? null : o.toString();
    }
}

package com.iodev.practicum.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Abiso sa student kapag binago ng coordinator ang status ng gawain niya, na-approve siya,
 * o nailagay sa company. Tinatawag ng {@link StatusEvents} PAGKATAPOS ma-commit ang pagbabago,
 * sa sariling transaction, kaya ang pagpalya rito ay hindi nakakaapekto sa binago.
 * Isang INSERT lang para sa lahat (bulk).
 */
@Service
public class StatusNotifier {

    /** Pagbabago ng status ng requirement / weekly report / DTR. Key: ASSIGNED, FOR_CHECKING, CHECKED, INVALID */
    public record WorkChange(long studentId, String scope, long refId, String oldKey, String newKey) {}

    /** Pagbabago ng placement status o department ng student */
    public record PlacementChange(long studentId, String oldStatus, String newStatus, Long oldDepartmentId,
                                  Long newDepartmentId, boolean skipAssignment) {}

    /** Isang abiso: type, title, message */
    public record Note(String type, String title, String message) {}

    public static final String APPROVED_TITLE = "You're approved for OJT";
    public static final String APPROVED_MESSAGE =
            "You can now apply to a company, or your coordinator will assign you to a company.";

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    @Autowired private JdbcTemplate jdbc;

    // ---------------------------------------------------------------------
    // Mga tuntunin (walang database; sinusubok sa StatusNotifierTest)
    // ---------------------------------------------------------------------

    /** Abiso para sa bagong status ng gawain; null kung walang ipapadala (hal. hindi nagbago) */
    public static Note workNote(String scope, long refId, String title, String oldKey, String newKey) {
        if (newKey == null || newKey.equals(oldKey == null ? "ASSIGNED" : oldKey)) return null;
        String name = title == null || title.isBlank() ? "Your work" : title.trim();
        String type = "status_" + newKey.toLowerCase(Locale.ROOT) + ":" + scope + ":" + refId;
        if (type.length() > 50) type = "status_" + newKey.toLowerCase(Locale.ROOT);
        return switch (newKey) {
            case "CHECKED" -> new Note(type, name + " was checked",
                    "Your coordinator checked this. It's now complete.");
            case "INVALID" -> new Note(type, name + " was returned",
                    "Your coordinator marked this as invalid. Open it to see the comments and submit again.");
            case "ASSIGNED" -> new Note(type, name + " was reopened", "You can submit it again.");
            case "FOR_CHECKING" -> new Note(type, name + " is marked as submitted",
                    "Waiting for your coordinator to check it.");
            default -> null;
        };
    }

    /**
     * Totoong paglipat sa Approved lang. Hindi kapag inalis lang sa company (Deployed/Completed -> Approved),
     * dahil hindi iyon bagong pag-apruba.
     */
    public static boolean becameApproved(String oldStatus, String newStatus) {
        if (!"approved".equalsIgnoreCase(trim(newStatus))) return false;
        String old = trim(oldStatus).toLowerCase(Locale.ROOT);
        return !old.equals("approved") && !old.equals("deployed") && !old.equals("completed");
    }

    /** Abiso sa pagkakalagay sa company; null kung walang bagong department */
    public static Note assignmentNote(Long oldDepartmentId, Long newDepartmentId, String company, String department) {
        if (newDepartmentId == null || newDepartmentId.equals(oldDepartmentId)) return null;
        String name = company == null || company.isBlank() ? "a company" : company.trim();
        String title = (oldDepartmentId == null ? "You were assigned to " : "You were moved to ") + name;
        if (title.length() > 255) title = title.substring(0, 255);
        String message = SupervisorResolver.isPlaceholderDepartment(department) ? null
                : "Department: " + department.trim() + ".";
        return new Note("company_assigned", title, message);
    }

    // ---------------------------------------------------------------------
    // Pagsulat
    // ---------------------------------------------------------------------

    /** @return ang mga student na binigyan ng abiso */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Set<Long> notifyWork(Collection<WorkChange> changes) {
        if (changes.isEmpty()) return Set.of();
        Map<String, String> titles = titles(changes);
        List<Object[]> rows = new ArrayList<>();
        for (WorkChange c : changes) {
            Note n = workNote(c.scope(), c.refId(), titles.get(c.scope() + ":" + c.refId()), c.oldKey(), c.newKey());
            if (n != null) rows.add(new Object[] {c.studentId(), n});
        }
        return insert(rows);
    }

    /** @return ang mga student na binigyan ng abiso */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Set<Long> notifyPlacement(Collection<PlacementChange> changes) {
        if (changes.isEmpty()) return Set.of();
        List<Object[]> rows = new ArrayList<>();
        for (PlacementChange c : changes) {
            if (becameApproved(c.oldStatus(), c.newStatus())) {
                rows.add(new Object[] {c.studentId(), new Note("approved", APPROVED_TITLE, APPROVED_MESSAGE)});
            }
            if (!c.skipAssignment() && c.newDepartmentId() != null && !c.newDepartmentId().equals(c.oldDepartmentId())) {
                String[] names = departmentNames(c.newDepartmentId());
                Note n = assignmentNote(c.oldDepartmentId(), c.newDepartmentId(), names[0], names[1]);
                if (n != null) rows.add(new Object[] {c.studentId(), n});
            }
        }
        return insert(rows);
    }

    private Set<Long> insert(List<Object[]> rows) {
        if (rows.isEmpty()) return Set.of();
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        List<Object> args = new ArrayList<>(rows.size() * 5);
        Set<Long> students = new LinkedHashSet<>();
        for (Object[] r : rows) {
            Note n = (Note) r[1];
            args.add(r[0]);
            args.add(n.type());
            args.add(n.title());
            args.add(n.message());
            args.add(now);
            students.add((Long) r[0]);
        }
        String values = String.join(",", Collections.nCopies(rows.size(), "(?,?,?,?,?)"));
        jdbc.update("insert into student_notifications (student_id, type, title, message, created_at) values " + values,
                args.toArray());
        return students;
    }

    /** Pangalan ng bawat gawain, kapareho ng nakikita ng student */
    private Map<String, String> titles(Collection<WorkChange> changes) {
        Map<String, String> out = new HashMap<>();
        for (WorkChange c : changes) {
            String key = c.scope() + ":" + c.refId();
            if (out.containsKey(key)) continue;
            out.put(key, title(c.scope(), c.refId()));
        }
        return out;
    }

    private String title(String scope, long refId) {
        try {
            return switch (scope) {
                case StudentWorkService.WEEKLY -> jdbc.query(
                        "select month_from, month_to from monthly_weekly_reports where id = ?",
                        rs -> {
                            if (!rs.next()) return "Weekly report";
                            Date from = rs.getDate(1);
                            Date to = rs.getDate(2);
                            return from == null || to == null ? "Weekly report"
                                    : "Week of " + from.toLocalDate().format(DAY) + " – " + to.toLocalDate().format(DAY);
                        }, refId);
                case StudentWorkService.DTR -> jdbc.query("select month from monthly_dtrs where id = ?",
                        rs -> rs.next() && rs.getString(1) != null ? "DTR " + rs.getString(1) : "DTR", refId);
                default -> jdbc.query("select title from document_requirements where id = ?",
                        rs -> rs.next() ? rs.getString(1) : null, refId);
            };
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** [company, department] */
    private String[] departmentNames(long departmentId) {
        try {
            String[] r = jdbc.query("select c.name, d.name from departments d join companies c on c.id = d.company_id"
                    + " where d.id = ?", rs -> rs.next() ? new String[] {rs.getString(1), rs.getString(2)} : null,
                    departmentId);
            return r == null ? new String[] {null, null} : r;
        } catch (RuntimeException e) {
            return new String[] {null, null};
        }
    }

    private static String trim(String v) {
        return v == null ? "" : v.trim();
    }
}

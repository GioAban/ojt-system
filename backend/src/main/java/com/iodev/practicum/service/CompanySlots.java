package com.iodev.practicum.service;

import com.iodev.practicum.model.Department;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Batch 19: iisang pinagmumulan ng "filled" (naka-place na student, hindi archived) bawat department. Ginagamit
 * ng Company & department list ng coordinator at ng Companies directory ng student, para laging pareho.
 */
@Service
public class CompanySlots {

    public static final String OPEN = "OPEN";
    public static final String ALMOST_FULL = "ALMOST_FULL";
    public static final String FULL = "FULL";
    public static final String NO_SLOTS = "NO_SLOTS";

    private final StudentRepository students;

    public CompanySlots(StudentRepository students) {
        this.students = students;
    }

    public Map<Long, Long> filledByDepartment(Collection<Department> departments) {
        Map<Long, Long> result = new HashMap<>();
        if (departments == null || departments.isEmpty()) return result;
        List<Long> ids = departments.stream().map(Department::getId).toList();
        for (Object[] row : students.countByDepartmentIds(ids)) {
            result.put((Long) row[0], (Long) row[1]);
        }
        return result;
    }

    public static int open(int slots, int filled) {
        return Math.max(0, slots - filled);
    }

    /** Open (higit 25% ang bakante), Almost full (1 bakante o hanggang 25%), Full (0), No slots yet (walang slots) */
    public static String availability(int slots, int filled) {
        if (slots <= 0) return NO_SLOTS;
        int open = open(slots, filled);
        if (open == 0) return FULL;
        if (open == 1 || open * 4 <= slots) return ALMOST_FULL;
        return OPEN;
    }
}

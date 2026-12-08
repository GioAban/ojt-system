package com.iodev.practicum.service;

import com.iodev.practicum.model.MessageSenderType;
import com.iodev.practicum.model.PrivateDocumentMessage;
import com.iodev.practicum.model.Semester;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreRemove;
import jakarta.persistence.PreUpdate;
import org.hibernate.Hibernate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Batch 24: ang iisang bantay ng "read-only" na semester. JPA entity listener sa bawat entity na pag-aari ng isang
 * semester (tuwiran o sa pamamagitan ng magulang: student, company, department, requirement, evaluation, DTR/weekly
 * month…). Gumagana LANG habang naka-on para sa request (ArchivedSemesterGate: mga write ng coordinator, student at
 * public link), kaya hindi naaapektuhan ang startup backfill, scheduled job at ang reset ng director.
 */
@Component
public class ArchivedSemesterGuard {

    /** non-null = naka-on sa thread na ito; ang laman ay cache ng semesterId → dahilan ("" = puwedeng baguhin) */
    private static final ThreadLocal<Map<Long, String>> ACTIVE = new ThreadLocal<>();
    private static volatile JdbcTemplate jdbc;

    /** Mga magulang na sinusundan (unang may laman ang ginagamit) */
    private static final List<String> PARENTS = List.of("getStudent", "getCompany", "getDepartment",
            "getDocumentRequirement", "getRequirement", "getEvaluation", "getEvaluationCriteria",
            "getSignedEvaluation", "getMonthlyDtr", "getMonthlyWeeklyReport", "getAnnouncement", "getLink");
    /** Mga id ng magulang (Long) at ang SQL ng semester nila */
    private static final Map<String, String> PARENT_IDS = new java.util.LinkedHashMap<>();
    static {
        PARENT_IDS.put("getStudentId", "select semester_id from students where id = ?");
        PARENT_IDS.put("getDepartmentId",
                "select c.semester_id from departments d join companies c on c.id = d.company_id where d.id = ?");
        PARENT_IDS.put("getMonthlyDtrId", "select semester_id from monthly_dtrs where id = ?");
        PARENT_IDS.put("getMonthlyWeeklyReportId", "select semester_id from monthly_weekly_reports where id = ?");
        PARENT_IDS.put("getRequirementId", "select semester_id from document_requirements where id = ?");
    }
    private static final Map<String, Method> GETTERS = new ConcurrentHashMap<>();
    private static final Method NONE;
    static {
        try {
            NONE = Object.class.getMethod("hashCode");
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ArchivedSemesterGuard(JdbcTemplate jdbcTemplate) {
        jdbc = jdbcTemplate;
    }

    /** Hibernate ang gumagawa ng listener (walang Spring); ginagamit ang static na JdbcTemplate */
    public ArchivedSemesterGuard() {
    }

    // ------------------------------------------------------------------ request scope

    public static void begin() {
        ACTIVE.set(new HashMap<>());
    }

    public static void end() {
        ACTIVE.remove();
    }

    public static boolean active() {
        return ACTIVE.get() != null;
    }

    /** Pansamantalang patayin (hal. ang mga account action sa loob ng isang bulk na request) */
    public static <T> T suspended(java.util.function.Supplier<T> work) {
        Map<Long, String> saved = ACTIVE.get();
        ACTIVE.remove();
        try {
            return work.get();
        } finally {
            if (saved != null) ACTIVE.set(saved);
        }
    }

    /** Hinaharangan kapag naka-on at read-only ang semester */
    public static void checkSemester(Long semesterId) {
        Map<Long, String> cache = ACTIVE.get();
        if (cache == null || semesterId == null || jdbc == null) return;
        String reason = cache.computeIfAbsent(semesterId, ArchivedSemesterGuard::blockReason);
        if (SemesterArchivedException.CODE.equals(reason)) throw new SemesterArchivedException();
        if (SemesterResetService.RESETTING_CODE.equals(reason)) {
            throw new SemesterArchivedException(SemesterResetService.RESETTING_CODE, SemesterResetService.RESETTING_MESSAGE);
        }
    }

    /** Naka-archive ang semester (laging totoo ang sagot, kahit hindi naka-on ang bantay) */
    public static boolean isArchived(Long semesterId) {
        if (semesterId == null || jdbc == null) return false;
        List<Boolean> r = jdbc.queryForList("select is_archived from semesters where id = ?", Boolean.class, semesterId);
        return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
    }

    /** Bakit hindi mababago: naka-archive, o nire-reset ngayon (Batch 24 commit 3); "" kung puwede */
    static String blockReason(Long semesterId) {
        if (isArchived(semesterId)) return SemesterArchivedException.CODE;
        if (isResetting(semesterId)) return SemesterResetService.RESETTING_CODE;
        return "";
    }

    /** May sariwang RUNNING na reset (ang luma ay hindi humaharang; tingnan ang SemesterResetService.LOCK_FRESH) */
    static boolean isResetting(Long semesterId) {
        Long n = jdbc.queryForObject("select count(*) from semester_resets where semester_id = ? and status = 'RUNNING' "
                + "and started_at > ?", Long.class, semesterId,
                java.time.LocalDateTime.now().minus(SemesterResetService.LOCK_FRESH));
        return n != null && n > 0;
    }

    // ------------------------------------------------------------------ entity listener

    @PrePersist
    @PreUpdate
    @PreRemove
    public void check(Object entity) {
        if (!active()) return;
        checkSemester(semesterOf(entity));
    }

    /** Ang semester ng entity (sinusundan ang magulang); null kung wala */
    public static Long semesterOf(Object entity) {
        return semesterOf(entity, 0);
    }

    private static Long semesterOf(Object entity, int depth) {
        if (entity == null || depth > 4) return null;
        if (entity instanceof Semester s) return s.getId();
        if (entity instanceof PrivateDocumentMessage m) {
            Long student = m.getSenderType() == MessageSenderType.STUDENT ? m.getSenderId() : m.getReceiverId();
            return byId("select semester_id from students where id = ?", student);
        }
        Object direct = call(entity, "getSemester");
        if (direct instanceof Semester s) return s.getId();
        Object directId = call(entity, "getSemesterId");
        if (directId instanceof Long id) return id;
        for (String getter : PARENTS) {
            Object parent = call(entity, getter);
            if (parent != null) return semesterOf(parent, depth + 1);
        }
        for (Map.Entry<String, String> e : PARENT_IDS.entrySet()) {
            Object id = call(entity, e.getKey());
            if (id instanceof Long l) return byId(e.getValue(), l);
        }
        return null;
    }

    private static Long byId(String sql, Long id) {
        if (id == null || jdbc == null) return null;
        List<Long> r = jdbc.queryForList(sql, Long.class, id);
        return r.isEmpty() ? null : r.get(0);
    }

    private static Object call(Object entity, String getter) {
        Class<?> type = Hibernate.getClass(entity);
        Method m = GETTERS.computeIfAbsent(type.getName() + "#" + getter, k -> {
            try {
                return type.getMethod(getter);
            } catch (NoSuchMethodException e) {
                return NONE;
            }
        });
        if (m == NONE) return null;
        try {
            return m.invoke(entity);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }
}

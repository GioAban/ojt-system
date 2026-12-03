package com.iodev.practicum.service;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Program;
import com.iodev.practicum.model.RequiredHoursChange;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.RequiredHoursChangeRepository;
import com.iodev.practicum.repository.StudentRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Batch 13: required hours ng bawat student (students.training_duration).
 *
 * <ul>
 *   <li>Galing sa program ng coordinator (programs.training_duration, itinatakda ng director) maliban kung may
 *       custom na halaga ang coordinator para sa student.</li>
 *   <li>Bagong student: kinukuha agad ang sa program ({@link #applyProgramDefault}).</li>
 *   <li>Binago ng director ang program: ang mga student na sumusunod pa sa program (source = program) sa mga
 *       semester na hindi naka-archive lang ang nagbabago; hindi ginagalaw ang custom.</li>
 *   <li>Lahat ng pagbabago ay may tala sa required_hours_changes (sino, kailan, luma, bago).</li>
 * </ul>
 * Walang bagong paraan ng pagbilang: ang Dashboard, Analytics, DTR at mga report ay nagbabasa pa rin ng
 * training_duration; ang naiiba lang ay may laman na ito.
 */
@Service
public class RequiredHoursService {

    public static final String PROGRAM = "program";
    public static final String CUSTOM = "custom";
    public static final BigDecimal MAX = new BigDecimal("5000");

    /** Ang mga kondisyon ng "sumusunod sa program" para sa SQL (s = students, may join sa semesters na sem) */
    private static final String FOLLOWS_PROGRAM =
            "(s.training_duration_source = 'program' OR (s.training_duration_source IS NULL AND s.training_duration IS NULL))";

    @PersistenceContext private EntityManager em;
    @Autowired private StudentRepository studentRepository;
    @Autowired private RequiredHoursChangeRepository changeRepository;

    public record Result(BigDecimal hours, String source, BigDecimal programHours) {}

    public record BulkResult(int updated, int skipped, List<String> reasons) {}

    public record Impact(long students, long custom, long coordinators, BigDecimal oldHours, BigDecimal newHours) {}

    public record BackfillResult(int filled, int markedProgram, int markedCustom) {}

    // ---------------------------------------------------------------------
    // Pagbasa
    // ---------------------------------------------------------------------

    /** Required hours ng program ng coordinator ng student; null kapag wala o hindi positibo */
    public static BigDecimal programHours(Coordinator c) {
        if (c == null || c.getProgram() == null) return null;
        BigDecimal h = c.getProgram().getTrainingDuration();
        return h == null || h.signum() <= 0 ? null : h;
    }

    /** "program", "custom" o null (walang halaga). Ang luma (walang source) ay hinuhulaan sa paghahambing. */
    public static String sourceOf(Student s) {
        if (s.getTrainingDuration() == null) return null;
        if (s.getTrainingDurationSource() != null) return s.getTrainingDurationSource();
        BigDecimal p = programHours(s.getCoordinator());
        return p != null && p.compareTo(s.getTrainingDuration()) == 0 ? PROGRAM : CUSTOM;
    }

    /**
     * Wastong required hours: higit sa 0, hanggang 5000, hanggang 2 decimal. Ibinabato ang ActionException na may
     * mensaheng pareho sa Programs.
     */
    public static BigDecimal validate(BigDecimal hours) {
        if (hours == null) throw ActionException.bad("Enter the required hours.");
        if (hours.signum() <= 0) throw ActionException.bad("Required hours must be greater than 0.");
        if (hours.compareTo(MAX) > 0) throw ActionException.bad("Required hours can't exceed 5000.");
        if (hours.stripTrailingZeros().scale() > 2) throw ActionException.bad("Use at most 2 decimal places.");
        return hours.setScale(2, RoundingMode.HALF_UP);
    }

    // ---------------------------------------------------------------------
    // Bagong student
    // ---------------------------------------------------------------------

    /** Kapag wala pang required hours: ang sa program (hindi isinusulat sa DB dito; kasama sa save ng tumawag) */
    public void applyProgramDefault(Student s) {
        if (s.getTrainingDuration() != null) return;
        BigDecimal p = programHours(s.getCoordinator());
        if (p == null) return;
        s.setTrainingDuration(p);
        s.setTrainingDurationSource(PROGRAM);
    }

    // ---------------------------------------------------------------------
    // Coordinator: custom o ibalik sa program (isa o marami)
    // ---------------------------------------------------------------------

    /**
     * @param hours bagong custom na halaga; null = ibalik sa program
     * @param students sariling students lang ng coordinator (sinusuri dito)
     */
    @Transactional
    public BulkResult setForStudents(Coordinator by, List<Student> students, BigDecimal hours) {
        BigDecimal value = hours == null ? null : validate(hours);
        BigDecimal program = programHours(by);
        if (value == null && program == null) {
            throw ActionException.bad("Your program has no required hours yet. Ask the director to set it on Programs.");
        }
        int updated = 0;
        List<String> reasons = new ArrayList<>();
        List<RequiredHoursChange> log = new ArrayList<>();
        String email = by.getUser() == null ? null : by.getUser().getEmail();
        for (Student s : students) {
            if (!s.getCoordinator().getId().equals(by.getId())) {
                reasons.add("not your student");
                continue;
            }
            BigDecimal old = s.getTrainingDuration();
            BigDecimal next = value != null ? value : program;
            String source = value != null ? CUSTOM : PROGRAM;
            if (same(old, next) && source.equals(s.getTrainingDurationSource())) continue;
            s.setTrainingDuration(next);
            s.setTrainingDurationSource(source);
            log.add(new RequiredHoursChange(by.getProgram() == null ? null : by.getProgram().getId(), s.getId(),
                    value != null ? RequiredHoursChange.STUDENT : RequiredHoursChange.RESET, old, next, 1, email,
                    "COORDINATOR"));
            updated++;
        }
        studentRepository.saveAll(students);
        changeRepository.saveAll(log);
        List<String> unique = reasons.stream().distinct().toList();
        return new BulkResult(updated, reasons.size(), unique);
    }

    /** Isang student, may tseke kung may nagbago na bago nito (previous = ang nakita ng coordinator) */
    @Transactional
    public Result setForStudent(Coordinator by, Student s, BigDecimal hours, boolean checkPrevious, BigDecimal previous) {
        if (!s.getCoordinator().getId().equals(by.getId())) throw ActionException.forbidden("You can only edit your own students.");
        if (checkPrevious && !same(previous, s.getTrainingDuration())) {
            throw ActionException.stale(s.getTrainingDuration() == null ? null : plain(s.getTrainingDuration()));
        }
        setForStudents(by, List.of(s), hours);
        return new Result(s.getTrainingDuration(), sourceOf(s), programHours(by));
    }

    // ---------------------------------------------------------------------
    // Director: binago ang required hours ng program
    // ---------------------------------------------------------------------

    /** Ilang student ang magbabago kapag ginawang newHours ang program (para sa kumpirmasyon) */
    @Transactional(readOnly = true)
    public Impact impact(Program p, BigDecimal newHours) {
        Object[] r = (Object[]) em.createNativeQuery("SELECT "
                        + "SUM(CASE WHEN " + FOLLOWS_PROGRAM + " THEN 1 ELSE 0 END), "
                        + "SUM(CASE WHEN s.training_duration_source = 'custom' THEN 1 ELSE 0 END), "
                        + "COUNT(DISTINCT CASE WHEN " + FOLLOWS_PROGRAM + " THEN c.id END) "
                        + "FROM students s JOIN coordinators c ON c.id = s.coordinator_id "
                        + "JOIN semesters sem ON sem.id = s.semester_id "
                        + "WHERE c.program_id = :pid AND sem.is_archived = 0")
                .setParameter("pid", p.getId())
                .getSingleResult();
        return new Impact(num(r[0]), num(r[1]), num(r[2]), p.getTrainingDuration(), newHours);
    }

    /**
     * Isinusulat ang bagong program hours sa mga student na sumusunod pa sa program (hindi custom) sa mga semester na
     * hindi naka-archive. Tinatawag ng ProgramController pagkatapos itakda ang bagong halaga.
     * @return ilang student ang nagbago
     */
    @Transactional
    public int applyProgramChange(Program p, BigDecimal oldHours, BigDecimal newHours, String email) {
        if (same(oldHours, newHours) || newHours == null) return 0;
        em.flush();
        int n = em.createNativeQuery("UPDATE students s JOIN coordinators c ON c.id = s.coordinator_id "
                        + "JOIN semesters sem ON sem.id = s.semester_id "
                        + "SET s.training_duration = :hours, s.training_duration_source = 'program' "
                        + "WHERE c.program_id = :pid AND sem.is_archived = 0 AND " + FOLLOWS_PROGRAM)
                .setParameter("hours", newHours)
                .setParameter("pid", p.getId())
                .executeUpdate();
        changeRepository.save(new RequiredHoursChange(p.getId(), null, RequiredHoursChange.PROGRAM, oldHours, newHours,
                n, email, "DIRECTOR"));
        return n;
    }

    // ---------------------------------------------------------------------
    // Unang pag-start (idempotent)
    // ---------------------------------------------------------------------

    /**
     * Pinupunan ang walang required hours ng sa program, at minamarkahan ang may halaga na: "program" kapag pareho sa
     * program, kung hindi ay "custom". Hindi kailanman binabago ang umiiral na halaga.
     */
    @Transactional
    public BackfillResult backfill() {
        int filled = em.createNativeQuery("UPDATE students s JOIN coordinators c ON c.id = s.coordinator_id "
                        + "JOIN programs p ON p.id = c.program_id "
                        + "SET s.training_duration = p.training_duration, s.training_duration_source = 'program' "
                        + "WHERE s.training_duration IS NULL AND s.training_duration_source IS NULL "
                        + "AND p.training_duration > 0")
                .executeUpdate();
        int markedProgram = em.createNativeQuery("UPDATE students s JOIN coordinators c ON c.id = s.coordinator_id "
                        + "JOIN programs p ON p.id = c.program_id "
                        + "SET s.training_duration_source = 'program' "
                        + "WHERE s.training_duration IS NOT NULL AND s.training_duration_source IS NULL "
                        + "AND s.training_duration = p.training_duration")
                .executeUpdate();
        int markedCustom = em.createNativeQuery("UPDATE students s SET s.training_duration_source = 'custom' "
                        + "WHERE s.training_duration IS NOT NULL AND s.training_duration_source IS NULL")
                .executeUpdate();
        if (filled + markedProgram + markedCustom > 0) {
            changeRepository.save(new RequiredHoursChange(null, null, RequiredHoursChange.BACKFILL, null, null,
                    filled, null, "SYSTEM"));
        }
        return new BackfillResult(filled, markedProgram, markedCustom);
    }

    // ---------------------------------------------------------------------

    static boolean same(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) return a == b;
        return a.compareTo(b) == 0;
    }

    public static String plain(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }

    private static long num(Object o) {
        return o == null ? 0 : ((Number) o).longValue();
    }
}

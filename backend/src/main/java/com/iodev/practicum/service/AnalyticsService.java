package com.iodev.practicum.service;

import com.iodev.practicum.dto.AnalyticsDtos.*;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.util.EvaluationAccess;
import com.iodev.practicum.util.EvaluationForms;
import com.iodev.practicum.util.SchoolYears;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Mga buod para sa Analytics ng coordinator (All time, isang school year, o isang semester) at para sa
 * "Activity this semester" ng Dashboard. Lahat ay binibilang sa SQL (GROUP BY at CASE), walang N+1.
 * Laging naka-scope sa coordinator (galing sa token, hindi sa request), sa mga semester ng saklaw, at sa hindi
 * naka-archive na students (kasama ang mga na-revoke, na naka-archive). Ang section at company ay inilalapat sa loob
 * ng saklaw na iyon. Ang company ay hinahanap ayon sa pangalan (iba-iba ang id ng parehong company bawat semester),
 * pero sa sariling companies lang ng coordinator, kaya ang company id ng iba ay laging 0.
 * Ang "On time vs late" lang ang gumagamit ng entity (SubmissionTimeliness), para pareho ito ng Dashboard.
 */
@Service
@Transactional(readOnly = true)
public class AnalyticsService {

    /**
     * Ang saklaw ng isang request. semesterIds ay hindi kailanman walang laman (-1 = wala); companyName ay naka-lowercase
     * (null = lahat; NO_MATCH = hindi kanya ang company).
     */
    /**
     * section = Course code (students.subject_code); ojtSubjectCode = Subject code (Batch 16). Ang mga grupong
     * "by subject code" ay ayon sa ojt_subject_code (blangko = "No subject code").
     */
    public record Scope(Long coordinatorId, List<Long> semesterIds, String section, String companyName, String kind,
                        String label, String ojtSubjectCode) {
        public Scope {
            section = section == null || section.isBlank() ? null : section.trim();
            ojtSubjectCode = ojtSubjectCode == null || ojtSubjectCode.isBlank() ? null : ojtSubjectCode.trim();
            semesterIds = semesterIds == null || semesterIds.isEmpty() ? List.of(-1L) : List.copyOf(semesterIds);
            kind = kind == null ? SEMESTER : kind;
        }

        /** Isang semester, walang filter (para sa Dashboard at sa luma pang tawag) */
        public static Scope semester(Long coordinatorId, Long semesterId) {
            return new Scope(coordinatorId, List.of(semesterId), null, null, SEMESTER, null);
        }

        public Scope(Long coordinatorId, List<Long> semesterIds, String section, String companyName, String kind,
                     String label) {
            this(coordinatorId, semesterIds, section, companyName, kind, label, null);
        }

        /** Batch 16: parehong saklaw na may Subject code filter */
        public Scope withSubjectCode(String code) {
            return new Scope(coordinatorId, semesterIds, section, companyName, kind, label, code);
        }

        boolean filtered() {
            return section != null || companyName != null || ojtSubjectCode != null;
        }

        boolean single() {
            return semesterIds.size() == 1;
        }

        int count() {
            return semesterIds.equals(List.of(-1L)) ? 0 : semesterIds.size();
        }
    }

    public static final String ALL = "all";
    public static final String YEAR = "year";
    public static final String SEMESTER = "semester";
    static final String NO_MATCH = "\u0000no-match";

    static final List<String> PLACEMENT = List.of("For Approval", "Approved", "Deployed", "Completed");
    static final List<String> STATUS_KEYS = List.of("checked", "forChecking", "invalid", "missing");
    static final int TOP_COMPANIES = 10;
    static final int HEATMAP_WEEKS = 20;

    private static final String DEPLOYED = "LOWER(TRIM(COALESCE(s.status, ''))) IN ('deployed', 'completed')";
    private static final String COMPLETED = "LOWER(TRIM(COALESCE(s.status, ''))) = 'completed'";
    /** Approved o higit pa: ang hinahatian ng placement rate (hindi kasama ang For Approval) */
    private static final String APPROVED_UP = "LOWER(TRIM(COALESCE(s.status, ''))) IN ('approved', 'deployed', 'completed')";
    /** Petsa ng simula ng training (varchar na "YYYY-MM-DD..."); null kapag wala o hindi mabasa */
    private static final String TRAINING_START = "STR_TO_DATE(LEFT(TRIM(s.start_training_date), 10), '%Y-%m-%d')";
    /** Batch 16: ang mga grupo ay ayon sa Subject code (ojt_subject_code); blangko = "No subject code" */
    public static final String NO_SUBJECT_CODE = "No subject code";
    private static final String SECTION = "COALESCE(NULLIF(TRIM(s.ojt_subject_code), ''), '" + NO_SUBJECT_CODE + "')";
    /** Batch 21: kasarian ng student para sa RequirementAudience ("FEMALE", "MALE" o "") */
    private static final String SEX = "(CASE WHEN LOWER(TRIM(COALESCE(s.gender, ''))) IN ('female', 'f') THEN 'FEMALE' "
            + "WHEN LOWER(TRIM(COALESCE(s.gender, ''))) IN ('male', 'm') THEN 'MALE' ELSE '' END)";
    private static final String STUDENTS = " FROM students s LEFT JOIN departments d ON d.id = s.department_id ";
    private static final String WEEK = "DATE(DATE_SUB(%1$s, INTERVAL WEEKDAY(%1$s) DAY))";

    @PersistenceContext private EntityManager em;
    @Autowired private StudentRepository studentRepository;
    @Autowired private SubmissionTimeliness timeliness;

    // ---------------------------------------------------------------------
    // Saklaw
    // ---------------------------------------------------------------------

    /** Mga semester na may datos ang coordinator, pinakabago ang una, at ang mga school year nila */
    public Scopes scopes(Long coordinatorId) {
        List<SemesterOption> semesters = new ArrayList<>();
        Map<String, List<Long>> years = new LinkedHashMap<>();
        for (Object[] r : mySemesters(coordinatorId)) {
            Long id = num(r[0]);
            String name = str(r[1]);
            String key = SchoolYears.key(name);
            semesters.add(new SemesterOption(id, name, key));
            years.computeIfAbsent(key, k -> new ArrayList<>()).add(id);
        }
        List<String> keys = new ArrayList<>(years.keySet());
        // Pinakabagong taon ang una; ang walang taon ay sa dulo
        keys.sort((x, y) -> {
            if (x.equals(y)) return 0;
            if (SchoolYears.UNSPECIFIED.equals(x)) return 1;
            if (SchoolYears.UNSPECIFIED.equals(y)) return -1;
            return y.compareTo(x);
        });
        List<SchoolYearOption> out = new ArrayList<>();
        for (String k : keys) out.add(new SchoolYearOption(k, SchoolYears.label(k), years.get(k)));
        return new Scopes(out, semesters);
    }

    /**
     * Binubuo ang saklaw mula sa request. Ang semester na hindi kanya ay ayos lang: ang where() ay laging may
     * coordinator_id, kaya walang lalabas na datos ng iba.
     */
    public Scope scope(Long coordinatorId, String kind, String schoolYear, Long semesterId, String section, Long companyId) {
        String k = kind == null || kind.isBlank() ? (semesterId != null ? SEMESTER : ALL) : kind.trim().toLowerCase(Locale.ROOT);
        List<Long> ids = new ArrayList<>();
        String label;
        switch (k) {
            case SEMESTER -> {
                if (semesterId == null) throw ActionException.bad("Choose a semester.");
                ids.add(semesterId);
                Object name = em.createNativeQuery("SELECT MAX(se.semester) FROM semesters se WHERE se.id = :id")
                        .setParameter("id", semesterId).getSingleResult();
                label = name == null ? "Semester" : name.toString();
            }
            case YEAR -> {
                String key = schoolYear == null || schoolYear.isBlank() ? SchoolYears.UNSPECIFIED : schoolYear.trim();
                for (Object[] r : mySemesters(coordinatorId)) {
                    if (SchoolYears.key(str(r[1])).equals(key)) ids.add(num(r[0]));
                }
                label = SchoolYears.label(key);
            }
            case ALL -> {
                for (Object[] r : mySemesters(coordinatorId)) ids.add(num(r[0]));
                label = "All time";
            }
            default -> throw ActionException.bad("Scope must be all, year or semester.");
        }
        String company = null;
        if (companyId != null) {
            Object name = em.createNativeQuery("SELECT MAX(c.name) FROM companies c WHERE c.id = :id AND c.coordinator_id = :c")
                    .setParameter("id", companyId).setParameter("c", coordinatorId).getSingleResult();
            company = name == null ? NO_MATCH : name.toString().trim().toLowerCase(Locale.ROOT);
        }
        return new Scope(coordinatorId, ids, section, company, k, label);
    }

    @SuppressWarnings("unchecked")
    private List<Object[]> mySemesters(Long coordinatorId) {
        return em.createNativeQuery("SELECT se.id, se.semester FROM semesters se WHERE se.id IN ("
                        + "SELECT s.semester_id FROM students s WHERE s.coordinator_id = :c "
                        + "UNION SELECT c.semester_id FROM companies c WHERE c.coordinator_id = :c "
                        + "UNION SELECT r.semester_id FROM document_requirements r WHERE r.coordinator_id = :c AND r.system_key IS NULL) "
                        + "ORDER BY se.id DESC")
                .setParameter("c", coordinatorId).getResultList();
    }

    // ---------------------------------------------------------------------
    // Filters
    // ---------------------------------------------------------------------

    public Filters filters(Scope scope) {
        Scope sc = new Scope(scope.coordinatorId(), scope.semesterIds(), null, null, scope.kind(), scope.label());
        List<String> sections = new ArrayList<>();
        for (Object[] r : rows("SELECT DISTINCT TRIM(s.subject_code), 1" + STUDENTS + "WHERE " + where(sc)
                + " AND TRIM(COALESCE(s.subject_code, '')) <> '' ORDER BY 1", sc)) {
            sections.add(str(r[0]));
        }
        // Batch 16: mga Subject code
        List<String> subjectCodes = new ArrayList<>();
        for (Object[] r : rows("SELECT DISTINCT TRIM(s.ojt_subject_code), 1" + STUDENTS + "WHERE " + where(sc)
                + " AND TRIM(COALESCE(s.ojt_subject_code, '')) <> '' ORDER BY 1", sc)) {
            subjectCodes.add(str(r[0]));
        }
        // Isang pangalan = isang pagpipilian (iba-iba ang id ng parehong company bawat semester)
        List<CompanyOption> companies = new ArrayList<>();
        for (Object[] r : rows("SELECT MIN(c.id), MIN(c.name)" + STUDENTS + "JOIN companies c ON c.id = d.company_id "
                + "WHERE " + where(sc) + " GROUP BY LOWER(TRIM(c.name)) ORDER BY 2", sc)) {
            companies.add(new CompanyOption(num(r[0]), str(r[1])));
        }
        return new Filters(sections, companies, subjectCodes);
    }

    // ---------------------------------------------------------------------
    // Overview: KPIs at students
    // ---------------------------------------------------------------------

    public Overview overview(Scope sc) {
        Map<String, Long> status = placementCounts(sc);
        long total = status.values().stream().mapToLong(Long::longValue).sum();
        long placed = status.getOrDefault("Deployed", 0L) + status.getOrDefault("Completed", 0L);
        long approvedOrHigher = placed + status.getOrDefault("Approved", 0L);

        List<Slice> bySection = slices("SELECT " + SECTION + ", COUNT(*)" + STUDENTS + "WHERE " + where(sc)
                + " GROUP BY 1 ORDER BY 1", sc);
        List<Slice> bySex = slices("SELECT COALESCE(NULLIF(TRIM(s.gender), ''), 'Not set'), COUNT(*)" + STUDENTS
                + "WHERE " + where(sc) + " GROUP BY 1 ORDER BY 1", sc);
        List<Slice> byYear = slices("SELECT COALESCE(NULLIF(TRIM(s.year), ''), 'Not set'), COUNT(*)" + STUDENTS
                + "WHERE " + where(sc) + " GROUP BY 1 ORDER BY 1", sc);

        Map<String, Map<String, Double>> bySectionStatus = new TreeMap<>();
        for (Object[] r : rows("SELECT " + SECTION + ", COALESCE(s.status, ''), COUNT(*)" + STUDENTS + "WHERE "
                + where(sc) + " GROUP BY 1, 2", sc)) {
            Map<String, Double> m = bySectionStatus.computeIfAbsent(str(r[0]), k -> zeros(PLACEMENT));
            m.merge(placement(str(r[1])), (double) num(r[2]), Double::sum);
        }
        List<Stack> statusBySection = new ArrayList<>();
        bySectionStatus.forEach((k, v) -> statusBySection.add(new Stack(k, v)));

        Object[] h = one("SELECT SUM(CASE WHEN s.training_duration > 0 THEN 1 ELSE 0 END), "
                + "AVG(CASE WHEN s.training_duration > 0 THEN LEAST(s.rendered_hours / s.training_duration, 1) END), "
                + "SUM(CASE WHEN s.training_duration IS NULL OR s.training_duration <= 0 THEN 1 ELSE 0 END), "
                + "COUNT(DISTINCT LOWER(TRIM(s.student_number)))"
                + STUDENTS + "WHERE " + where(sc), sc);
        long hoursBase = num(h[0]);
        Double hoursAvg = h[1] == null ? null : round1(dbl(h[1]) * 100);

        long reqChecked = 0, reqExpected = 0;
        for (ReqRow r : requirementCounts(sc)) {
            reqChecked += r.checked();
            reqExpected += r.expected();
        }

        Long previous = null;
        if (sc.single() && !sc.filtered()) {
            Long current = sc.semesterIds().getFirst();
            Object prevSem = em.createNativeQuery("SELECT MAX(s.semester_id) FROM students s "
                            + "WHERE s.coordinator_id = :c AND s.semester_id < :sem")
                    .setParameter("c", sc.coordinatorId()).setParameter("sem", current).getSingleResult();
            if (prevSem != null) {
                previous = num(em.createNativeQuery("SELECT COUNT(*) FROM students s WHERE s.coordinator_id = :c "
                                + "AND s.semester_id = :p AND COALESCE(s.is_archived, 0) = 0")
                        .setParameter("c", sc.coordinatorId()).setParameter("p", num(prevSem)).getSingleResult());
            }
        }

        List<Slice> byStatus = new ArrayList<>();
        status.forEach((k, v) -> byStatus.add(new Slice(key(k), k, v)));
        long sections = bySection.stream().filter(s -> !NO_SUBJECT_CODE.equals(s.label())).count();
        Kpis kpis = new Kpis(total, previous, sections, placed, hoursAvg, hoursBase, num(h[2]), reqChecked, reqExpected,
                status.getOrDefault("Completed", 0L), num(h[3]), sc.count(), approvedOrHigher);
        return new Overview(new ScopeInfo(sc.kind(), sc.label(), sc.count()), kpis, byStatus, bySection, bySex, byYear,
                statusBySection);
    }

    // ---------------------------------------------------------------------
    // On time vs late: parehong pagbibilang ng Dashboard (SubmissionTimeliness)
    // ---------------------------------------------------------------------

    public Requirements requirements(Scope sc) {
        Map<String, long[]> perTitle = new LinkedHashMap<>();
        long[] req = new long[4], dtr = new long[4];
        for (Long sem : sc.semesterIds()) {
            if (sem < 0) continue;
            List<Student> students = scopedStudents(sc, sem);
            for (SubmissionTimeliness.Item i : timeliness.items(sc.coordinatorId(), sem, students)) {
                long[] t = SubmissionTimeliness.DTR.equals(i.kind()) ? dtr : req;
                add(t, i);
                // Sa maraming semester, pinagsasama ang parehong pamagat (hal. "Resume" bawat semester)
                if (SubmissionTimeliness.REQUIREMENT.equals(i.kind())) add(perTitle.computeIfAbsent(i.title(), x -> new long[4]), i);
            }
        }
        List<Stack> rows = new ArrayList<>();
        perTitle.forEach((title, c) -> {
            // Walang inaasahan (hal. evaluation na hindi pa bukas sa kahit sino): hindi ipinapakita
            if (c[0] + c[1] + c[2] + c[3] == 0) return;
            Map<String, Double> v = new LinkedHashMap<>();
            v.put("onTime", (double) c[0]);
            v.put("late", (double) c[1]);
            v.put("missing", (double) c[2]);
            v.put("notYetDue", (double) c[3]);
            rows.add(new Stack(title, v));
        });
        return new Requirements(rows, totals(req), totals(dtr));
    }

    /** Mga student ng saklaw sa isang semester, may section/company filter (parehong tuntunin ng where()) */
    List<Student> scopedStudents(Scope sc, Long semesterId) {
        List<Student> out = new ArrayList<>();
        for (Student s : studentRepository.findForTracking(sc.coordinatorId(), semesterId)) {
            if (sc.section() != null && !sc.section().equals(s.getSubjectCode())) continue;
            if (sc.ojtSubjectCode() != null && !sc.ojtSubjectCode().equals(
                    s.getOjtSubjectCode() == null ? null : s.getOjtSubjectCode().trim())) continue;
            if (sc.companyName() != null) {
                String name = s.getDepartment() == null || s.getDepartment().getCompany() == null ? null
                        : s.getDepartment().getCompany().getName();
                if (name == null || !name.trim().toLowerCase(Locale.ROOT).equals(sc.companyName())) continue;
                if (!s.getDepartment().getCompany().getCoordinator().getId().equals(sc.coordinatorId())) continue;
            }
            out.add(s);
        }
        return out;
    }

    private static void add(long[] t, SubmissionTimeliness.Item i) {
        t[0] += i.onTime();
        t[1] += i.late();
        t[2] += i.missing();
        t[3] += i.notYetDue();
    }

    private static TimelinessTotals totals(long[] t) {
        return new TimelinessTotals(t[0], t[1], t[2], t[3]);
    }

    // ---------------------------------------------------------------------
    // Hours at supervisor ratings
    // ---------------------------------------------------------------------

    public Hours hours(Scope sc) {
        Map<String, Double> buckets = new LinkedHashMap<>();
        for (String k : List.of("b0", "b25", "b50", "b75", "b100", "none")) buckets.put(k, 0d);
        for (Object[] r : rows("SELECT CASE WHEN s.training_duration IS NULL OR s.training_duration <= 0 THEN 'none' "
                + "WHEN s.rendered_hours >= s.training_duration THEN 'b100' "
                + "WHEN s.rendered_hours >= s.training_duration * 0.75 THEN 'b75' "
                + "WHEN s.rendered_hours >= s.training_duration * 0.5 THEN 'b50' "
                + "WHEN s.rendered_hours >= s.training_duration * 0.25 THEN 'b25' ELSE 'b0' END, COUNT(*)"
                + STUDENTS + "WHERE " + where(sc) + " GROUP BY 1", sc)) {
            buckets.merge(str(r[0]), (double) num(r[1]), Double::sum);
        }

        List<SectionHours> bySection = new ArrayList<>();
        for (Object[] r : rows("SELECT " + SECTION + ", AVG(s.rendered_hours), "
                + "AVG(CASE WHEN s.training_duration > 0 THEN s.training_duration END)" + STUDENTS + "WHERE "
                + where(sc) + " GROUP BY 1 ORDER BY 1", sc)) {
            bySection.add(new SectionHours(str(r[0]), round1(dbl(r[1])), round1(dbl(r[2]))));
        }

        List<Slice> ratings = new ArrayList<>();
        for (Object[] r : rows("SELECT sw.supervisor_evaluation, COUNT(*) FROM signed_weekly_reports sw "
                + "JOIN monthly_weekly_reports w ON w.id = sw.monthly_weekly_report_id "
                + "JOIN students s ON s.id = sw.student_id LEFT JOIN departments d ON d.id = s.department_id "
                + "WHERE " + where(sc) + " AND w.coordinator_id = :c AND w.semester_id IN (:sems) "
                + "AND sw.supervisor_evaluation IS NOT NULL AND LOWER(sw.status) = 'checked' " // Batch 30: Checked lang
                + "GROUP BY 1 ORDER BY 1", sc)) {
            String k = String.valueOf(num(r[0]));
            ratings.add(new Slice("r" + k, k, num(r[1])));
        }
        return new Hours(toSlices(buckets, BUCKET_LABELS), bySection, ratings);
    }

    // ---------------------------------------------------------------------
    // Evaluations (scores at criteria)
    // ---------------------------------------------------------------------

    private static final String EVAL_JOINS = " FROM signed_evaluations se JOIN evaluations e ON e.id = se.evaluation_id "
            + "JOIN document_requirements r ON r.id = e.document_requirement_id "
            + "JOIN students s ON s.id = se.student_id LEFT JOIN departments d ON d.id = s.department_id ";

    private static String evalScoped(Scope sc) {
        return "WHERE " + where(sc) + " AND r.coordinator_id = :c AND r.semester_id IN (:sems) ";
    }

    public Evaluations evaluations(Scope sc) {
        Map<String, long[]> buckets = new LinkedHashMap<>();
        for (String b : SCORE_BUCKETS) buckets.put(b, new long[2]);
        for (Object[] r : rows("SELECT r.system_key, CASE WHEN se.normalized_score < 75 THEN 'Below 75' "
                + "WHEN se.normalized_score < 80 THEN '75-79' WHEN se.normalized_score < 85 THEN '80-84' "
                + "WHEN se.normalized_score < 90 THEN '85-89' WHEN se.normalized_score < 95 THEN '90-94' "
                + "ELSE '95-100' END, COUNT(*)" + EVAL_JOINS + evalScoped(sc) + "AND se.normalized_score > 0 GROUP BY 1, 2", sc)) {
            long[] b = buckets.get(str(r[1]));
            if (b == null) continue;
            b[EvaluationAccess.MIDTERM.equals(str(r[0])) ? 0 : 1] += num(r[2]);
        }
        List<ScoreBucket> scoreBuckets = new ArrayList<>();
        buckets.forEach((k, v) -> scoreBuckets.add(new ScoreBucket(k, v[0], v[1])));

        List<Criterion> midterm = new ArrayList<>(), fin = new ArrayList<>();
        for (Object[] r : rows("SELECT r.system_key, COALESCE(sc.criterion_name, ec.name), AVG(sc.score), "
                + "MAX(COALESCE(sc.criterion_max_score, ec.max_score)), COUNT(*), "
                + "MIN(COALESCE(sc.criterion_sort_order, ec.sort_order, 0)) "
                + "FROM signed_evaluation_criteria_scores sc JOIN signed_evaluations se ON se.id = sc.signed_evaluation_id "
                + "LEFT JOIN evaluation_criteria ec ON ec.id = sc.evaluation_criteria_id "
                + "JOIN evaluations e ON e.id = se.evaluation_id JOIN document_requirements r ON r.id = e.document_requirement_id "
                + "JOIN students s ON s.id = se.student_id LEFT JOIN departments d ON d.id = s.department_id "
                + evalScoped(sc) + "AND sc.score IS NOT NULL GROUP BY 1, 2 ORDER BY 1, 6, 2", sc)) {
            String key = str(r[0]);
            if (r[1] == null) continue;
            BigDecimal max = EvaluationForms.maxOf(key, r[3] == null ? null : new BigDecimal(r[3].toString()));
            double pct = round1(dbl(r[2]) / max.doubleValue() * 100);
            (EvaluationAccess.MIDTERM.equals(key) ? midterm : fin).add(new Criterion(str(r[1]), pct, num(r[4])));
        }
        return new Evaluations(scoreBuckets, midterm, fin);
    }

    // ---------------------------------------------------------------------
    // Companies at skills (batay sa kasalukuyang company ng student)
    // ---------------------------------------------------------------------

    public Companies companies(Scope sc) {
        List<Slice> perCompany = new ArrayList<>();
        long other = 0;
        int i = 0;
        // Deployed o Completed lang, gaya ng "Deployed" sa Companies (DeploymentQueries)
        for (Object[] r : rows("SELECT MIN(c.name), COUNT(*)" + STUDENTS + "JOIN companies c ON c.id = d.company_id "
                + "WHERE " + where(sc) + " AND " + DEPLOYED + " GROUP BY LOWER(TRIM(c.name)) ORDER BY 2 DESC, 1", sc)) {
            if (i++ < TOP_COMPANIES) perCompany.add(new Slice("c" + i, str(r[0]), num(r[1])));
            else other += num(r[1]);
        }
        if (other > 0) perCompany.add(new Slice("other", "Other companies", other));
        long noCompany = sc.companyName() != null ? 0 : num(one("SELECT COUNT(*), 0" + STUDENTS + "WHERE " + where(sc)
                + " AND s.department_id IS NULL", sc)[0]);

        // Isang company kahit nasa ilang semester (ayon sa pangalan)
        StringBuilder nature = new StringBuilder("SELECT COALESCE(MIN(n.name), 'Not specified'), COUNT(DISTINCT LOWER(TRIM(c.name))) "
                + "FROM companies c LEFT JOIN company_natures n ON n.id = c.nature_id WHERE c.coordinator_id = :c "
                + "AND c.semester_id IN (:sems) AND COALESCE(c.is_archived, 0) = 0 "
                + "AND (c.request_status IS NULL OR TRIM(c.request_status) = '' OR LOWER(c.request_status) = 'approved')");
        if (sc.companyName() != null) nature.append(" AND LOWER(TRIM(c.name)) = :companyName");
        nature.append(" GROUP BY c.nature_id ORDER BY 2 DESC, 1");
        List<Slice> byNature = slices(nature.toString(), sc);

        List<Slice> skills = slices("SELECT k.name, COUNT(DISTINCT ss.student_id) FROM student_skill ss "
                + "JOIN skills k ON k.id = ss.skill_id JOIN students s ON s.id = ss.student_id "
                + "LEFT JOIN departments d ON d.id = s.department_id WHERE " + where(sc)
                + " GROUP BY k.id, k.name ORDER BY 2 DESC, 1 LIMIT 10", sc);
        List<Slice> prediction = slices("SELECT TRIM(s.predicted_employability_level), COUNT(*)" + STUDENTS
                + "WHERE " + where(sc) + " AND TRIM(COALESCE(s.predicted_employability_level, '')) <> '' "
                + "GROUP BY 1 ORDER BY 2 DESC", sc);
        return new Companies(perCompany, noCompany, byNature, skills, prediction);
    }

    // ---------------------------------------------------------------------
    // Trends kada semester
    // ---------------------------------------------------------------------

    public Trends trends(Scope sc) {
        Map<Long, String> names = new LinkedHashMap<>();
        for (Object[] r : rows("SELECT se.id, se.semester FROM semesters se WHERE se.id IN (:sems) ORDER BY se.id", sc)) {
            names.put(num(r[0]), str(r[1]));
        }
        Map<Long, Object[]> students = new HashMap<>();
        for (Object[] r : rows("SELECT s.semester_id, COUNT(*), SUM(CASE WHEN " + DEPLOYED + " THEN 1 ELSE 0 END), "
                + "SUM(CASE WHEN " + COMPLETED + " THEN 1 ELSE 0 END), "
                + "AVG(CASE WHEN s.training_duration > 0 THEN LEAST(s.rendered_hours / s.training_duration, 1) END), "
                + "SUM(CASE WHEN " + APPROVED_UP + " THEN 1 ELSE 0 END)"
                + STUDENTS + "WHERE " + where(sc) + " GROUP BY 1", sc)) {
            students.put(num(r[0]), r);
        }
        Map<Long, long[]> req = new HashMap<>();
        for (ReqRow r : requirementCounts(sc)) {
            long[] t = req.computeIfAbsent(r.semesterId(), x -> new long[2]);
            t[0] += r.checked();
            t[1] += r.expected();
        }
        Map<Long, Double[]> evals = new HashMap<>();
        for (Object[] r : rows("SELECT r.semester_id, r.system_key, AVG(se.normalized_score)" + EVAL_JOINS + evalScoped(sc)
                + "AND se.normalized_score > 0 GROUP BY 1, 2", sc)) {
            Double[] e = evals.computeIfAbsent(num(r[0]), x -> new Double[2]);
            e[EvaluationAccess.MIDTERM.equals(str(r[1])) ? 0 : 1] = round1(dbl(r[2]));
        }
        Map<Long, Long> companies = new HashMap<>();
        for (Object[] r : rows("SELECT s.semester_id, COUNT(DISTINCT d.company_id)" + STUDENTS + "WHERE " + where(sc)
                + " AND d.company_id IS NOT NULL GROUP BY 1", sc)) {
            companies.put(num(r[0]), num(r[1]));
        }

        List<TrendRow> out = new ArrayList<>();
        names.forEach((id, name) -> {
            Object[] s = students.get(id);
            long n = s == null ? 0 : num(s[1]);
            long placed = s == null ? 0 : num(s[2]);
            long completed = s == null ? 0 : num(s[3]);
            Double hours = s == null || s[4] == null ? null : round1(dbl(s[4]) * 100);
            long eligible = s == null ? 0 : num(s[5]);
            long[] q = req.getOrDefault(id, new long[2]);
            Double[] e = evals.getOrDefault(id, new Double[2]);
            // Placement rate: deployed o completed ÷ Approved o higit pa (Batch 12)
            out.add(new TrendRow(id, name, SchoolYears.key(name), n, placed, completed, pct(placed, eligible), pct(completed, n),
                    hours, pct(q[0], q[1]), e[0], e[1], companies.getOrDefault(id, 0L), eligible));
        });
        return new Trends(out);
    }

    private static Double pct(long part, long whole) {
        return whole <= 0 ? null : round1(part * 100.0 / whole);
    }

    // ---------------------------------------------------------------------
    // Dashboard: gawain ngayong semester (isang semester, walang filter)
    // ---------------------------------------------------------------------

    public Activity activity(Long coordinatorId, Long semesterId, boolean accepting) {
        Scope sc = Scope.semester(coordinatorId, semesterId);
        List<Stack> perRequirement = new ArrayList<>();
        for (ReqRow r : requirementCounts(sc)) {
            perRequirement.add(new Stack(r.title(), statusMap(r.checked(), r.forChecking(), r.invalid(), r.missing())));
        }
        long expected = deployedCount(sc);

        // DTR kada buwan: oras ng Checked lang (na-verify ng coordinator)
        List<Object[]> months = rows("SELECT m.id, m.month FROM monthly_dtrs m WHERE m.coordinator_id = :c "
                + "AND m.semester_id IN (:sems) AND COALESCE(m.is_archived, 0) = 0 ORDER BY m.id", sc);
        Map<Long, Map<String, Double>> dtrCounts = new HashMap<>();
        Map<Long, Double> dtrHours = new HashMap<>();
        if (!months.isEmpty()) {
            Map<String, Object> p = Map.of("ids", months.stream().map(r -> num(r[0])).toList());
            for (Object[] r : rows("SELECT sd.monthly_dtr_id, " + statusKey("sd.status") + ", COUNT(*), "
                    + "SUM(COALESCE(sd.hours, 0)) FROM signed_dtrs sd JOIN students s ON s.id = sd.student_id "
                    + "LEFT JOIN departments d ON d.id = s.department_id WHERE " + where(sc)
                    + " AND sd.monthly_dtr_id IN (:ids) GROUP BY 1, 2", sc, p)) {
                long id = num(r[0]);
                String k = str(r[1]);
                dtrCounts.computeIfAbsent(id, x -> new HashMap<>()).merge(k, (double) num(r[2]), Double::sum);
                if ("CHECKED".equals(k)) dtrHours.merge(id, dbl(r[3]), Double::sum);
            }
        }
        List<MonthHours> perMonth = new ArrayList<>();
        List<Stack> dtrStatus = new ArrayList<>();
        for (Object[] m : months) {
            long id = num(m[0]);
            String label = str(m[1]);
            perMonth.add(new MonthHours(label, round1(dtrHours.getOrDefault(id, 0d))));
            dtrStatus.add(new Stack(label, fromKeys(dtrCounts.getOrDefault(id, Map.of()), expected)));
        }

        List<Object[]> weeks = rows("SELECT w.id, w.month_from, w.month_to FROM monthly_weekly_reports w "
                + "WHERE w.coordinator_id = :c AND w.semester_id IN (:sems) AND COALESCE(w.is_archived, 0) = 0 "
                + "ORDER BY w.month_from, w.id", sc);
        Map<Long, Map<String, Double>> weekCounts = new HashMap<>();
        if (!weeks.isEmpty()) {
            Map<String, Object> p = Map.of("ids", weeks.stream().map(r -> num(r[0])).toList());
            for (Object[] r : rows("SELECT sw.monthly_weekly_report_id, " + statusKey("sw.status") + ", COUNT(*) "
                    + "FROM signed_weekly_reports sw JOIN students s ON s.id = sw.student_id "
                    + "LEFT JOIN departments d ON d.id = s.department_id WHERE " + where(sc)
                    + " AND sw.monthly_weekly_report_id IN (:ids) GROUP BY 1, 2", sc, p)) {
                weekCounts.computeIfAbsent(num(r[0]), x -> new HashMap<>()).merge(str(r[1]), (double) num(r[2]), Double::sum);
            }
        }
        // Inaasahan bawat linggo: deployed o completed na nagsimula na ang training bago matapos ang linggo
        // (walang petsa ng simula = kasama, gaya ng dati)
        Map<Long, Long> weekExpected = new HashMap<>();
        if (!weeks.isEmpty()) {
            for (Object[] r : rows("SELECT w.id, COUNT(s.id) FROM monthly_weekly_reports w CROSS JOIN students s "
                    + "LEFT JOIN departments d ON d.id = s.department_id WHERE w.id IN (:ids) AND " + where(sc)
                    + " AND " + DEPLOYED + " AND (" + TRAINING_START + " IS NULL OR " + TRAINING_START + " <= w.month_to) "
                    + "GROUP BY w.id", sc,
                    Map.of("ids", weeks.stream().map(r -> num(r[0])).toList()))) {
                weekExpected.put(num(r[0]), num(r[1]));
            }
        }
        List<Stack> weekly = new ArrayList<>();
        Map<String, Double> weeklyOverall = zeros(STATUS_KEYS);
        for (Object[] w : weeks) {
            Map<String, Double> v = fromKeys(weekCounts.getOrDefault(num(w[0]), Map.of()), weekExpected.getOrDefault(num(w[0]), 0L));
            v.forEach((k, n) -> weeklyOverall.merge(k, n, Double::sum));
            LocalDate from = date(w[1]);
            weekly.add(new Stack(from == null ? "Week" : from.toString(), v));
        }

        // Status ng midterm at final evaluation ng deployed students
        List<Object[]> reqs = rows("SELECT r.id, r.system_key FROM document_requirements r WHERE r.coordinator_id = :c "
                + "AND r.semester_id IN (:sems) AND COALESCE(r.is_archived, 0) = 0 "
                + "AND r.system_key IN ('" + EvaluationAccess.MIDTERM + "', '" + EvaluationAccess.FINAL + "')", sc);
        Map<String, Map<String, Double>> byKey = new LinkedHashMap<>();
        byKey.put(EvaluationAccess.MIDTERM, new HashMap<>());
        byKey.put(EvaluationAccess.FINAL, new HashMap<>());
        if (!reqs.isEmpty()) {
            Map<Long, String> keyOf = new HashMap<>();
            reqs.forEach(r -> keyOf.put(num(r[0]), str(r[1])));
            for (Object[] r : rows("SELECT a.document_requirement_id, " + statusKey("a.status") + ", COUNT(*) "
                    + "FROM document_requirement_attachments a JOIN students s ON s.id = a.student_id "
                    + "LEFT JOIN departments d ON d.id = s.department_id WHERE " + where(sc)
                    + " AND a.document_requirement_id IN (:ids) GROUP BY 1, 2", sc,
                    Map.of("ids", new ArrayList<>(keyOf.keySet())))) {
                byKey.get(keyOf.get(num(r[0]))).merge(str(r[1]), (double) num(r[2]), Double::sum);
            }
        }
        List<Stack> evaluationStatus = new ArrayList<>();
        evaluationStatus.add(new Stack("Midterm", fromKeys(byKey.get(EvaluationAccess.MIDTERM), expected)));
        evaluationStatus.add(new Stack("Final", fromKeys(byKey.get(EvaluationAccess.FINAL), expected)));

        List<Slice> requests = slices("SELECT cr.status, COUNT(*) FROM company_requests cr "
                + "WHERE cr.coordinator_id = :c AND cr.semester_id IN (:sems) GROUP BY 1 ORDER BY 2 DESC", sc);
        // Batch 19: wala nang application; laging walang laman para sa lumang naka-cache na app.
        // TANGGALIN ang field na ito sa susunod na release.
        List<Slice> applications = List.of();

        return new Activity(perRequirement, heatmap(sc), perMonth, dtrStatus, weekly, toSlices(weeklyOverall, STATUS_LABELS),
                evaluationStatus, requests, accepting, applications, accountStatus(sc));
    }

    private Heatmap heatmap(Scope sc) {
        String week = WEEK.formatted("sf.created_at");
        Map<String, Map<LocalDate, Long>> cells = new LinkedHashMap<>();
        LinkedHashMap<String, String> rowLabels = new LinkedHashMap<>();
        rowLabels.put("requirement", "Requirements");
        rowLabels.put("weekly", "Weekly reports");
        rowLabels.put("dtr", "DTR");
        rowLabels.put("evaluation", "Evaluations");
        rowLabels.keySet().forEach(k -> cells.put(k, new HashMap<>()));
        LocalDate min = null, max = null;
        for (Object[] r : rows("SELECT CASE WHEN sf.scope = 'requirement' AND r.system_key IS NOT NULL THEN 'evaluation' "
                + "ELSE sf.scope END, " + week + ", COUNT(*) FROM submission_files sf "
                + "JOIN students s ON s.id = sf.student_id LEFT JOIN departments d ON d.id = s.department_id "
                + "LEFT JOIN document_requirements r ON sf.scope = 'requirement' AND r.id = sf.ref_id "
                + "WHERE " + where(sc) + " GROUP BY 1, 2", sc)) {
            Map<LocalDate, Long> row = cells.get(str(r[0]));
            LocalDate wk = date(r[1]);
            if (row == null || wk == null) continue;
            row.merge(wk, num(r[2]), Long::sum);
            min = min == null || wk.isBefore(min) ? wk : min;
            max = max == null || wk.isAfter(max) ? wk : max;
        }
        List<String> weeks = new ArrayList<>();
        List<LocalDate> dates = new ArrayList<>();
        if (min != null) {
            LocalDate from = max.minusWeeks(HEATMAP_WEEKS - 1L);
            for (LocalDate w = min.isBefore(from) ? from : min; !w.isAfter(max); w = w.plusWeeks(1)) {
                dates.add(w);
                weeks.add(w.toString());
            }
        }
        List<List<Long>> grid = new ArrayList<>();
        for (String k : rowLabels.keySet()) {
            List<Long> line = new ArrayList<>();
            for (LocalDate w : dates) line.add(cells.get(k).getOrDefault(w, 0L));
            grid.add(line);
        }
        return new Heatmap(new ArrayList<>(rowLabels.values()), weeks, grid);
    }

    /**
     * Batch 16: Account status ng saklaw: isang bilang bawat kalagayan, gamit ang parehong tuntunin ng badge
     * (Student.accountDisplay). Ang Archived ay hiwalay (hindi kasama sa iba). Ang kabuuan ay ang lahat ng student.
     */
    public List<Slice> accountStatus(Scope sc) {
        Map<String, Double> counts = new LinkedHashMap<>();
        for (String k : ACCOUNT_LABELS.keySet()) counts.put(k, 0d);
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        List<Student> all = em.createQuery("select s from Student s where s.coordinator.id = :c and s.semester.id in :sems",
                        Student.class)
                .setParameter("c", sc.coordinatorId()).setParameter("sems", sc.semesterIds()).getResultList();
        for (Student s : all) {
            String key = Boolean.TRUE.equals(s.getIsArchived()) ? "ARCHIVED" : s.accountDisplay(now);
            counts.merge(key, 1d, Double::sum);
        }
        return toSlices(counts, ACCOUNT_LABELS);
    }

    // ---------------------------------------------------------------------
    // Mga kasangkapan
    // ---------------------------------------------------------------------

    record ReqRow(long id, long semesterId, String title, Object due, long expected, long checked, long forChecking,
                  long invalid, long missing) {}

    /** Bawat requirement (hindi evaluation): ilan ang inaasahan (sa sariling semester nito) at ilan sa bawat status */
    List<ReqRow> requirementCounts(Scope sc) {
        List<Object[]> reqs = rows("SELECT r.id, r.title, COALESCE(r.type, ''), r.due_date, r.semester_id, "
                + "UPPER(TRIM(COALESCE(r.applies_to, 'ALL'))) "
                + "FROM document_requirements r WHERE r.coordinator_id = :c AND r.semester_id IN (:sems) "
                + "AND COALESCE(r.is_archived, 0) = 0 AND r.system_key IS NULL ORDER BY r.semester_id, r.created_at, r.id", sc);
        if (reqs.isEmpty()) return List.of();
        // Batch 21: bilang bawat semester AT kasarian ("FEMALE", "MALE" o "" = wala/iba), para sa Female/Male-only
        Map<Long, Map<String, long[]>> perSem = new HashMap<>();
        for (Object[] e : rows("SELECT s.semester_id, " + SEX + ", COUNT(*), SUM(CASE WHEN " + DEPLOYED + " THEN 1 ELSE 0 END)"
                + STUDENTS + "WHERE " + where(sc) + " GROUP BY 1, 2", sc)) {
            perSem.computeIfAbsent(num(e[0]), x -> new HashMap<>()).put(str(e[1]), new long[]{num(e[2]), num(e[3])});
        }
        Map<Long, Map<String, Long>> counts = new HashMap<>();
        for (Object[] r : rows("SELECT a.document_requirement_id, " + statusKey("a.status") + ", COUNT(*) "
                + "FROM document_requirement_attachments a JOIN students s ON s.id = a.student_id "
                + "JOIN document_requirements r ON r.id = a.document_requirement_id "
                + "LEFT JOIN departments d ON d.id = s.department_id WHERE " + where(sc)
                + " AND a.document_requirement_id IN (:ids) AND " + RequirementAudience.sqlApplies("r", "s")
                + " GROUP BY 1, 2", sc,
                Map.of("ids", reqs.stream().map(r -> num(r[0])).toList()))) {
            counts.computeIfAbsent(num(r[0]), x -> new HashMap<>()).merge(str(r[1]), num(r[2]), Long::sum);
        }
        List<ReqRow> out = new ArrayList<>();
        for (Object[] r : reqs) {
            long id = num(r[0]);
            long sem = num(r[4]);
            String audience = RequirementAudience.normalize(str(r[5]));
            long[] n = new long[2];
            perSem.getOrDefault(sem, Map.of()).forEach((sex, v) -> {
                if (!RequirementAudience.ALL.equals(audience) && !audience.equals(sex)) return;
                n[0] += v[0];
                n[1] += v[1];
            });
            // Post-deployment: para lang sa deployed/completed (gaya ng StudentWorkService)
            long expected = str(r[2]).toLowerCase(Locale.ROOT).startsWith("post") ? n[1] : n[0];
            Map<String, Long> c = counts.getOrDefault(id, Map.of());
            long checked = c.getOrDefault("CHECKED", 0L), forChecking = c.getOrDefault("FOR_CHECKING", 0L),
                    invalid = c.getOrDefault("INVALID", 0L);
            long missing = Math.max(0, expected - checked - forChecking - invalid);
            out.add(new ReqRow(id, sem, str(r[1]), r[3], expected, checked, forChecking, invalid, missing));
        }
        return out;
    }

    private long deployedCount(Scope sc) {
        return num(one("SELECT SUM(CASE WHEN " + DEPLOYED + " THEN 1 ELSE 0 END), 0" + STUDENTS + "WHERE " + where(sc), sc)[0]);
    }

    private Map<String, Long> placementCounts(Scope sc) {
        Map<String, Long> out = new LinkedHashMap<>();
        PLACEMENT.forEach(k -> out.put(k, 0L));
        for (Object[] r : rows("SELECT COALESCE(s.status, ''), COUNT(*)" + STUDENTS + "WHERE " + where(sc)
                + " GROUP BY 1", sc)) {
            out.merge(placement(str(r[0])), num(r[1]), Long::sum);
        }
        return out;
    }

    /** "", null, "for approval" -> "For Approval"; ibang hindi kilala ay iniiwan */
    static String placement(String raw) {
        String v = raw == null ? "" : raw.trim();
        for (String k : PLACEMENT) if (k.equalsIgnoreCase(v)) return k;
        return v.isEmpty() ? "For Approval" : v;
    }

    /** ASSIGNED / FOR_CHECKING / CHECKED / INVALID, gaya ng SubmissionStatus.key */
    static String statusKey(String col) {
        return "(CASE LOWER(REPLACE(TRIM(COALESCE(" + col + ", '')), '_', ' ')) WHEN 'checked' THEN 'CHECKED' "
                + "WHEN 'for checking' THEN 'FOR_CHECKING' WHEN 'invalid' THEN 'INVALID' ELSE 'ASSIGNED' END)";
    }

    /** Ang WHERE ng students (alias s, at d para sa departamento) */
    static String where(Scope sc) {
        StringBuilder w = new StringBuilder("s.coordinator_id = :c AND s.semester_id IN (:sems) AND COALESCE(s.is_archived, 0) = 0");
        if (sc.section() != null) w.append(" AND s.subject_code = :section");
        if (sc.ojtSubjectCode() != null) w.append(" AND TRIM(s.ojt_subject_code) = :subjectCode");
        if (sc.companyName() != null) {
            w.append(" AND d.company_id IN (SELECT cf.id FROM companies cf WHERE cf.coordinator_id = :c "
                    + "AND LOWER(TRIM(cf.name)) = :companyName)");
        }
        return w.toString();
    }

    private Map<String, Double> fromKeys(Map<String, Double> byKey, long expected) {
        long checked = Math.round(byKey.getOrDefault("CHECKED", 0d));
        long forChecking = Math.round(byKey.getOrDefault("FOR_CHECKING", 0d));
        long invalid = Math.round(byKey.getOrDefault("INVALID", 0d));
        return statusMap(checked, forChecking, invalid, Math.max(0, expected - checked - forChecking - invalid));
    }

    private static Map<String, Double> statusMap(long checked, long forChecking, long invalid, long missing) {
        Map<String, Double> v = new LinkedHashMap<>();
        v.put("checked", (double) checked);
        v.put("forChecking", (double) forChecking);
        v.put("invalid", (double) invalid);
        v.put("missing", (double) missing);
        return v;
    }

    static final Map<String, String> STATUS_LABELS = Map.of(
            "checked", "Checked", "forChecking", "For checking", "invalid", "Needs revision", "missing", "Not submitted");
    static final Map<String, String> BUCKET_LABELS = Map.of(
            "b0", "0-24%", "b25", "25-49%", "b50", "50-74%", "b75", "75-99%", "b100", "100%", "none", "No required hours");
    static final List<String> SCORE_BUCKETS = List.of("Below 75", "75-79", "80-84", "85-89", "90-94", "95-100");
    /** Batch 16: mga label ng Account status (pareho sa badge sa Students) */
    static final Map<String, String> ACCOUNT_LABELS = new LinkedHashMap<>();
    static {
        ACCOUNT_LABELS.put(Student.NOT_REGISTERED, "Not registered");
        ACCOUNT_LABELS.put(Student.IMPORTED, "Imported, first login pending");
        ACCOUNT_LABELS.put(Student.TEMPORARY, "Temporary password");
        ACCOUNT_LABELS.put(Student.EXPIRED, "Password expired");
        // Batch 22: tapos na ang setup, naghihintay ng verification
        ACCOUNT_LABELS.put(Student.VERIFY_EMAIL, "Waiting for email verification");
        ACCOUNT_LABELS.put(Student.AWAITING_APPROVAL, "Waiting for your verification");
        ACCOUNT_LABELS.put(Student.REGISTERED, "Registered");
        ACCOUNT_LABELS.put(Student.DISABLED, "Disabled");
        ACCOUNT_LABELS.put("ARCHIVED", "Archived");
    }

    private static List<Slice> toSlices(Map<String, Double> values, Map<String, String> labels) {
        List<Slice> out = new ArrayList<>();
        values.forEach((k, v) -> out.add(new Slice(k, labels.getOrDefault(k, k), v)));
        return out;
    }

    private static Map<String, Double> zeros(List<String> keys) {
        Map<String, Double> m = new LinkedHashMap<>();
        keys.forEach(k -> m.put(k, 0d));
        return m;
    }

    /** "For Approval" -> "forApproval" (para sa chart config) */
    static String key(String label) {
        String[] parts = label.trim().toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            b.append(b.isEmpty() ? p : Character.toUpperCase(p.charAt(0)) + p.substring(1));
        }
        return b.isEmpty() ? "other" : b.toString();
    }

    private List<Slice> slices(String sql, Scope sc) {
        List<Slice> out = new ArrayList<>();
        for (Object[] r : rows(sql, sc)) {
            String label = str(r[0]);
            out.add(new Slice(key(label), label, num(r[1])));
        }
        return out;
    }

    List<Object[]> rows(String sql, Scope sc) {
        return rows(sql, sc, Map.of());
    }

    /** Native na query; ang :c, :sems, :section, :companyName ay inilalagay lang kapag nasa SQL */
    @SuppressWarnings("unchecked")
    List<Object[]> rows(String sql, Scope sc, Map<String, Object> extra) {
        Query q = em.createNativeQuery(sql);
        if (sql.contains(":c ") || sql.contains(":c)") || sql.endsWith(":c")) q.setParameter("c", sc.coordinatorId());
        if (sql.contains(":sems")) q.setParameter("sems", sc.semesterIds());
        if (sql.contains(":section")) q.setParameter("section", sc.section());
        if (sql.contains(":subjectCode")) q.setParameter("subjectCode", sc.ojtSubjectCode());
        if (sql.contains(":companyName")) q.setParameter("companyName", sc.companyName());
        extra.forEach(q::setParameter);
        List<Object[]> out = new ArrayList<>();
        for (Object r : (List<Object>) q.getResultList()) out.add(r instanceof Object[] a ? a : new Object[]{r});
        return out;
    }

    private Object[] one(String sql, Scope sc) {
        List<Object[]> r = rows(sql, sc);
        return r.isEmpty() ? new Object[8] : r.getFirst();
    }

    static long num(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }

    static double dbl(Object o) {
        return o instanceof Number n ? n.doubleValue() : 0d;
    }

    static String str(Object o) {
        return o == null ? "" : o.toString();
    }

    static LocalDate date(Object o) {
        if (o instanceof java.sql.Date d) return d.toLocalDate();
        if (o instanceof LocalDate d) return d;
        if (o instanceof java.sql.Timestamp t) return t.toLocalDateTime().toLocalDate();
        if (o == null) return null;
        try {
            return LocalDate.parse(o.toString().substring(0, 10));
        } catch (RuntimeException e) {
            return null;
        }
    }

    static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}

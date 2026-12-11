package com.iodev.practicum.service;

import com.iodev.practicum.dto.AnalyticsDtos.Kpis;
import com.iodev.practicum.dto.AnalyticsDtos.Overview;
import com.iodev.practicum.dto.AnalyticsDtos.TrendRow;
import com.iodev.practicum.service.AnalyticsService.Scope;
import com.iodev.practicum.service.CompanyHistoryService.Period;
import com.iodev.practicum.service.excel.XlsxSheets.Styles;
import com.iodev.practicum.service.excel.XlsxSheets.Table;
import com.iodev.practicum.util.SchoolYears;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;
import org.apache.commons.io.output.CloseShieldOutputStream;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static com.iodev.practicum.service.excel.XlsxSheets.cell;
import static com.iodev.practicum.service.excel.XlsxSheets.put;

/**
 * Excel ng Analytics na may RAW na rows (hindi lang ang mga bilang ng chart), at ang "Backup my data" na ZIP.
 * Laging naka-scope sa coordinator (galing sa token) at sa saklaw/filter ng page; ang where() ng AnalyticsService
 * ang iisang tuntunin. SXSSF: 100 row lang bawat sheet ang nasa memory, at ang bawat query ay binabasa nang
 * paisa-isang row (streaming), kaya hindi nauubos ang memory kahit marami.
 * Walang password, token, OTP, storage key o link ng file. Hindi kasama ang birthday, address, magulang/guardian at
 * contact number (sinasabi ito sa Summary sheet).
 */
@Service
@Transactional(readOnly = true)
public class AnalyticsExportService {

    private static final Logger log = LoggerFactory.getLogger(AnalyticsExportService.class);

    static final String DEPLOYED = "LOWER(TRIM(COALESCE(s.status, ''))) IN ('deployed', 'completed')";
    /** Pinakamahalagang status (gaya ng StudentProgressService.strongest): INVALID > FOR_CHECKING > CHECKED > ASSIGNED */
    static String rank(String col) {
        return "MAX(CASE " + AnalyticsService.statusKey(col)
                + " WHEN 'INVALID' THEN 3 WHEN 'FOR_CHECKING' THEN 2 WHEN 'CHECKED' THEN 1 ELSE 0 END)";
    }

    /** Batch 21: may naiwang file pero hindi na para sa student ang requirement */
    static final String NOT_REQUIRED = "Not required for this student";
    static final String[] RANK_LABEL = {"Not submitted", "Checked", "For checking", "Needs revision"};
    public static final String PRIVACY_NOTE = "Contains personal data of your students. Handle according to the Data "
            + "Privacy Act of 2012 (RA 10173). Contact details (contact number, home address, birthday, parent/guardian) "
            + "are not included.";

    @PersistenceContext private EntityManager em;
    @Autowired private AnalyticsService analytics;
    @Autowired private CompanyHistoryService companyHistory;

    /** Bilang ng rows bawat sheet (para sa log at sa test) */
    public record Result(Map<String, Integer> rows) {}

    /** Ang workbook lang (Download Excel) */
    public Result writeWorkbook(Scope sc, String generatedBy, OutputStream out) throws IOException {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(100)) {
            wb.setCompressTempFiles(true);
            Result r = fill(wb, sc, generatedBy);
            wb.write(CloseShieldOutputStream.wrap(out));
            return r;
        }
    }

    /** "Backup my data": ZIP na may All-time workbook, files.csv (metadata lang) at README.txt */
    public Result writeBackup(Scope sc, String generatedBy, OutputStream out) throws IOException {
        Result r;
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("analytics-all-time.xlsx"));
            r = writeWorkbook(sc, generatedBy, zip);
            zip.closeEntry();

            zip.putNextEntry(new ZipEntry("files.csv"));
            int files = writeFilesCsv(sc, zip);
            zip.closeEntry();
            r.rows().put("files.csv", files);

            zip.putNextEntry(new ZipEntry("README.txt"));
            PrintWriter w = new PrintWriter(new java.io.OutputStreamWriter(CloseShieldOutputStream.wrap(zip), StandardCharsets.UTF_8));
            w.println("OJT System - Backup of my data");
            w.println("Generated: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")));
            w.println("Generated by: " + generatedBy);
            w.println("Scope: All time (all your semesters). Only your own students are included.");
            w.println();
            w.println("analytics-all-time.xlsx  Your students, requirements, DTR, weekly reports, evaluations,");
            w.println("                         companies and company history.");
            w.println("                         Open it in Excel, Google Sheets or LibreOffice.");
            w.println("files.csv                A list of the files your students uploaded: who, for what, file name,");
            w.println("                         size and date. The files themselves are not included.");
            w.println();
            w.println("This is a readable reference copy of your data, not a database backup.");
            w.println(PRIVACY_NOTE);
            w.flush();
            zip.closeEntry();
        }
        return r;
    }

    // ---------------------------------------------------------------------

    private Result fill(SXSSFWorkbook wb, Scope sc, String generatedBy) {
        Styles st = new Styles(wb);
        Map<String, Integer> counts = new LinkedHashMap<>();
        Overview o = analytics.overview(sc);
        List<TrendRow> trends = analytics.trends(sc).rows();
        Map<Long, List<Period>> history = histories(sc);

        summary(wb, st, sc, generatedBy, o, trends);
        counts.put("Students", students(wb, st, sc));
        counts.put("Requirements", requirements(wb, st, sc));
        counts.put("DTR", dtr(wb, st, sc, history));
        counts.put("Weekly reports", weekly(wb, st, sc, history));
        counts.put("Evaluations", evaluations(wb, st, sc, history));
        counts.put("Evaluation criteria", criteria(wb, st, sc));
        counts.put("Companies", companies(wb, st, sc));
        counts.put("Company history", companyHistory(wb, st, sc));
        log.info("Analytics export for coordinator {} ({}): {}", sc.coordinatorId(), sc.label(), counts);
        return new Result(counts);
    }

    private void summary(SXSSFWorkbook wb, Styles st, Scope sc, String by, Overview o, List<TrendRow> trends) {
        SXSSFSheet sh = wb.createSheet("Summary");
        int r = 0;
        r = line(sh, st, r, st.bold, "OJT System - Analytics export");
        r = pair(sh, st, r, "Scope", sc.label());
        r = pair(sh, st, r, "Semesters in scope", (long) sc.count());
        r = pair(sh, st, r, "Course filter", sc.section() == null ? "All courses" : sc.section());
        r = pair(sh, st, r, "Subject code filter", sc.ojtSubjectCode() == null ? "All subject codes" : sc.ojtSubjectCode());
        r = pair(sh, st, r, "Company filter", sc.companyName() == null ? "All companies" : companyLabel(sc));
        r = pair(sh, st, r, "Generated at", LocalDateTime.now());
        r = pair(sh, st, r, "Generated by", by);
        r = line(sh, st, r, st.wrap, PRIVACY_NOTE);
        r = line(sh, st, r, st.wrap, "Archived students are not included. \"On time / Late\" uses the last upload vs the "
                + "due date, the same as the Dashboard. \"Company at that time\" is matched by date to the company history.");
        r++;
        Kpis k = o.kpis();
        r = line(sh, st, r, st.bold, "Key numbers");
        r = pair(sh, st, r, "Students (records)", k.students());
        r = pair(sh, st, r, "Unique Student IDs", k.uniqueStudents());
        r = pair(sh, st, r, "Deployed or completed", k.placed());
        r = pair(sh, st, r, "Completed", k.completed());
        r = pair(sh, st, r, "Average hours progress (%)", k.hoursAvgPct());
        r = pair(sh, st, r, "Requirements checked", k.reqChecked());
        r = pair(sh, st, r, "Requirements expected", k.reqExpected());
        r++;
        // Batch 16: Account status (pareho sa Dashboard; kasama ang archived bilang hiwalay na bilang)
        r = line(sh, st, r, st.bold, "Account status");
        for (com.iodev.practicum.dto.AnalyticsDtos.Slice a : analytics.accountStatus(sc)) {
            r = pair(sh, st, r, a.label(), (long) a.value());
        }
        r++;
        r = line(sh, st, r, st.bold, "By semester");
        String[] head = {"Semester", "School year", "Students", "Deployed or completed", "Completed", "Placement %",
                "Completion %", "Hours progress %", "Requirements done %", "Midterm average", "Final average",
                "Companies with students"};
        Row h = sh.createRow(r++);
        for (int i = 0; i < head.length; i++) cell(h, i, head[i], st.header);
        for (TrendRow t : trends) {
            Row row = sh.createRow(r++);
            Object[] v = {t.semester(), SchoolYears.label(t.schoolYear()), t.students(), t.placed(), t.completed(),
                    t.placementPct(), t.completionPct(), t.hoursAvgPct(), t.reqDonePct(), t.midtermAvg(), t.finalAvg(),
                    t.companies()};
            for (int i = 0; i < v.length; i++) put(row, i, v[i], st);
        }
        r++;
        r = line(sh, st, r, st.bold, "What each sheet contains");
        String[][] sheets = {
                {"Students", "One row per student record in each semester, with the current company."},
                {"Requirements", "One row per student and requirement (not evaluations)."},
                {"DTR", "One row per deployed student and DTR month."},
                {"Weekly reports", "One row per deployed student and week."},
                {"Evaluations", "One row per deployed student for the midterm and the final evaluation."},
                {"Evaluation criteria", "One row per score in a submitted evaluation."},
                {"Companies", "One row per company in each semester."},
                {"Company history", "One row per company assignment period. Old periods are never overwritten."}};
        for (String[] s : sheets) r = pair(sh, st, r, s[0], s[1]);
        sh.setColumnWidth(0, 32 * 256);
        sh.setColumnWidth(1, 60 * 256);
        for (int i = 2; i < head.length; i++) sh.setColumnWidth(i, 16 * 256);
    }

    private String companyLabel(Scope sc) {
        Object name = em.createNativeQuery("SELECT MIN(c.name) FROM companies c WHERE c.coordinator_id = :c "
                        + "AND LOWER(TRIM(c.name)) = :n")
                .setParameter("c", sc.coordinatorId()).setParameter("n", sc.companyName()).getSingleResult();
        return name == null ? "(none)" : name.toString();
    }

    private int students(SXSSFWorkbook wb, Styles st, Scope sc) {
        Table t = new Table(wb, st, "Students", "Semester", "School year", "Student ID", "Last name", "First name", "M.I.",
                "Course", "Subject code", "Year", "Sex at birth", "Email", "Status", "Company (current)", "Department (current)", "Deployed at",
                "Start of training", "End of training", "Completed date", "Required hours", "Rendered hours", "Hours %",
                "Hired date", "Job related to course", "Employability level", "Predicted employability");
        stream("SELECT se.semester, s.student_number, s.lastname, s.firstname, s.middle_initial, s.subject_code, s.year, "
                + "s.gender, s.email, s.status, c.name, d.name, s.deployed_at, s.start_training_date, s.end_training_date, "
                + "s.completed_date, s.training_duration, s.rendered_hours, s.hired_date, s.job_related_to_course, "
                + "s.employability_level, s.predicted_employability_level, s.ojt_subject_code "
                + "FROM students s LEFT JOIN departments d ON d.id = s.department_id LEFT JOIN companies c ON c.id = d.company_id "
                + "JOIN semesters se ON se.id = s.semester_id WHERE " + AnalyticsService.where(sc)
                + " ORDER BY se.id, s.lastname, s.firstname, s.id", sc, r -> {
            Double req = r[16] == null ? null : ((Number) r[16]).doubleValue();
            Double ren = r[17] == null ? null : ((Number) r[17]).doubleValue();
            Double pct = req == null || req <= 0 || ren == null ? null : Math.round(Math.min(ren / req, 1) * 1000) / 10.0;
            t.add(r[0], year(r[0]), r[1], r[2], r[3], r[4], r[5], r[22], r[6], r[7], r[8], status(r[9]), r[10], r[11], r[12],
                    dateOrText(r[13]), r[14], dateOrText(r[15]), r[16], r[17], pct, r[18], r[19], r[20], r[21]);
        });
        return t.finish();
    }

    private int requirements(SXSSFWorkbook wb, Styles st, Scope sc) {
        Table t = new Table(wb, st, "Requirements", "Semester", "Student ID", "Last name", "First name", "Requirement",
                "Type", "Due date", "Status", "First upload", "Last upload", "On time / late", "Files");
        // Batch 21: ang hindi para sa student ay wala sa sheet, maliban kung may naiwang file ("Not required for this student")
        String applies = RequirementAudience.sqlApplies("r", "s");
        stream("SELECT se.semester, s.student_number, s.lastname, s.firstname, r.title, r.type, r.due_date, a.rk, "
                + "f.first_at, f.last_at, f.files, a.updated_at, CASE WHEN " + applies + " THEN 1 ELSE 0 END, ev.first_in "
                + "FROM students s LEFT JOIN departments d ON d.id = s.department_id JOIN semesters se ON se.id = s.semester_id "
                + "JOIN document_requirements r ON r.coordinator_id = s.coordinator_id AND r.semester_id = s.semester_id "
                + "AND COALESCE(r.is_archived, 0) = 0 AND r.system_key IS NULL "
                + "AND (LOWER(COALESCE(r.type, '')) NOT LIKE 'post%' OR " + DEPLOYED + ") "
                + "AND (" + applies + " OR EXISTS (SELECT 1 FROM submission_files z WHERE z.student_id = s.id "
                + "AND z.scope = 'requirement' AND z.ref_id = r.id)) "
                + "LEFT JOIN (SELECT x.student_id, x.document_requirement_id, " + rank("x.status") + " rk, MAX(x.updated_at) updated_at "
                + "FROM document_requirement_attachments x JOIN students xs ON xs.id = x.student_id "
                + "WHERE xs.coordinator_id = :c GROUP BY 1, 2) a ON a.student_id = s.id AND a.document_requirement_id = r.id "
                + "LEFT JOIN (SELECT sf.student_id, sf.ref_id, MIN(sf.created_at) first_at, MAX(sf.created_at) last_at, "
                + "COUNT(*) files FROM submission_files sf JOIN students fs ON fs.id = sf.student_id "
                + "WHERE fs.coordinator_id = :c AND sf.scope = 'requirement' GROUP BY 1, 2) f "
                + "ON f.student_id = s.id AND f.ref_id = r.id "
                + firstTurnIn("requirement", "r.id")
                + "WHERE " + AnalyticsService.where(sc) + " ORDER BY se.id, r.created_at, r.id, s.lastname, s.firstname", sc, r -> {
            int rk = r[7] == null ? 0 : ((Number) r[7]).intValue();
            // Batch 30: ang unang pag-turn in ang batayan ng late; kung wala (bago ang Batch 30), ang huling upload
            Object last = r[13] != null ? r[13] : r[9] != null ? r[9] : r[11];
            boolean required = ((Number) r[12]).intValue() == 1;
            t.add(r[0], r[1], r[2], r[3], r[4], typeLabel(r[5]), r[6], required ? RANK_LABEL[rk] : NOT_REQUIRED, r[8], r[9],
                    required ? timing(rk == 1 || rk == 2, r[6], last) : "", r[10] == null ? 0L : r[10]);
        });
        return t.finish();
    }

    private int dtr(SXSSFWorkbook wb, Styles st, Scope sc, Map<Long, List<Period>> history) {
        Table t = new Table(wb, st, "DTR", "Semester", "Student ID", "Last name", "First name", "Month", "Due date",
                "Status", "Hours", "Uploaded at", "On time / late", "Company at that time");
        stream("SELECT se.semester, s.student_number, s.lastname, s.firstname, m.month, m.due_date, x.rk, x.hours, "
                + "x.created_at, s.id, x.updated_at, ev.first_in "
                + "FROM students s LEFT JOIN departments d ON d.id = s.department_id JOIN semesters se ON se.id = s.semester_id "
                + "JOIN monthly_dtrs m ON m.coordinator_id = s.coordinator_id AND m.semester_id = s.semester_id "
                + "AND COALESCE(m.is_archived, 0) = 0 "
                + "LEFT JOIN (SELECT sd.student_id, sd.monthly_dtr_id, " + rank("sd.status") + " rk, SUM(sd.hours) hours, "
                + "MAX(sd.created_at) created_at, MAX(sd.updated_at) updated_at FROM signed_dtrs sd "
                + "JOIN students ds ON ds.id = sd.student_id WHERE ds.coordinator_id = :c GROUP BY 1, 2) x "
                + "ON x.student_id = s.id AND x.monthly_dtr_id = m.id "
                + firstTurnIn("dtr", "m.id")
                + "WHERE " + AnalyticsService.where(sc) + " AND " + DEPLOYED + " ORDER BY se.id, m.id, s.lastname, s.firstname", sc, r -> {
            int rk = r[6] == null ? 0 : ((Number) r[6]).intValue();
            LocalDateTime at = CompanyHistoryService.time(r[5] != null ? r[5] : r[8]);
            t.add(r[0], r[1], r[2], r[3], r[4], r[5], RANK_LABEL[rk], r[7], r[8],
                    timing(rk == 1 || rk == 2, r[5], r[11] != null ? r[11] : r[10] != null ? r[10] : r[8]),
                    CompanyHistoryService.companyAt(history.getOrDefault(((Number) r[9]).longValue(), List.of()), at));
        });
        return t.finish();
    }

    private int weekly(SXSSFWorkbook wb, Styles st, Scope sc, Map<Long, List<Period>> history) {
        Table t = new Table(wb, st, "Weekly reports", "Semester", "Student ID", "Last name", "First name", "Week from",
                "Week to", "Status", "Supervisor rating", "Uploaded at", "Company at that time");
        stream("SELECT se.semester, s.student_number, s.lastname, s.firstname, w.month_from, w.month_to, x.rk, x.rating, "
                + "x.created_at, s.id "
                + "FROM students s LEFT JOIN departments d ON d.id = s.department_id JOIN semesters se ON se.id = s.semester_id "
                + "JOIN monthly_weekly_reports w ON w.coordinator_id = s.coordinator_id AND w.semester_id = s.semester_id "
                + "AND COALESCE(w.is_archived, 0) = 0 "
                + "LEFT JOIN (SELECT sw.student_id, sw.monthly_weekly_report_id, " + rank("sw.status") + " rk, "
                + "MAX(sw.supervisor_evaluation) rating, MAX(sw.created_at) created_at FROM signed_weekly_reports sw "
                + "JOIN students ws ON ws.id = sw.student_id WHERE ws.coordinator_id = :c GROUP BY 1, 2) x "
                + "ON x.student_id = s.id AND x.monthly_weekly_report_id = w.id "
                + "WHERE " + AnalyticsService.where(sc) + " AND " + DEPLOYED
                + " ORDER BY se.id, w.month_from, w.id, s.lastname, s.firstname", sc, r -> {
            int rk = r[6] == null ? 0 : ((Number) r[6]).intValue();
            t.add(r[0], r[1], r[2], r[3], r[4], r[5], RANK_LABEL[rk], r[7], r[8],
                    CompanyHistoryService.companyAt(history.getOrDefault(((Number) r[9]).longValue(), List.of()),
                            CompanyHistoryService.time(r[4])));
        });
        return t.finish();
    }

    private int evaluations(SXSSFWorkbook wb, Styles st, Scope sc, Map<Long, List<Period>> history) {
        Table t = new Table(wb, st, "Evaluations", "Semester", "Student ID", "Last name", "First name", "Evaluation",
                "Status", "Score (out of 100)", "Supervisor name", "Supervisor position", "Submitted at", "Company at that time");
        stream("SELECT se.semester, s.student_number, s.lastname, s.firstname, r.system_key, a.rk, ev.normalized_score, "
                + "ev.supervisor_name, ev.supervisor_position, ev.created_at, s.id "
                + "FROM students s LEFT JOIN departments d ON d.id = s.department_id JOIN semesters se ON se.id = s.semester_id "
                + "JOIN document_requirements r ON r.coordinator_id = s.coordinator_id AND r.semester_id = s.semester_id "
                + "AND COALESCE(r.is_archived, 0) = 0 AND r.system_key IN ('MIDTERM_EVALUATION', 'FINAL_EVALUATION') "
                + "LEFT JOIN (SELECT x.student_id, x.document_requirement_id, " + rank("x.status") + " rk "
                + "FROM document_requirement_attachments x JOIN students xs ON xs.id = x.student_id "
                + "WHERE xs.coordinator_id = :c GROUP BY 1, 2) a ON a.student_id = s.id AND a.document_requirement_id = r.id "
                + "LEFT JOIN (SELECT lse.student_id, le.document_requirement_id, MAX(lse.id) id FROM signed_evaluations lse "
                + "JOIN evaluations le ON le.id = lse.evaluation_id JOIN students ls ON ls.id = lse.student_id "
                + "WHERE ls.coordinator_id = :c GROUP BY 1, 2) lx ON lx.student_id = s.id AND lx.document_requirement_id = r.id "
                + "LEFT JOIN signed_evaluations ev ON ev.id = lx.id "
                + "WHERE " + AnalyticsService.where(sc) + " AND " + DEPLOYED
                + " ORDER BY se.id, s.lastname, s.firstname, r.system_key DESC", sc, r -> {
            int rk = r[5] == null ? 0 : ((Number) r[5]).intValue();
            Object score = r[6] instanceof Number n && n.doubleValue() > 0 ? r[6] : null;
            t.add(r[0], r[1], r[2], r[3], "MIDTERM_EVALUATION".equals(r[4]) ? "Midterm" : "Final", RANK_LABEL[rk], score,
                    r[7], r[8], r[9], CompanyHistoryService.companyAt(
                            history.getOrDefault(((Number) r[10]).longValue(), List.of()), CompanyHistoryService.time(r[9])));
        });
        return t.finish();
    }

    private int criteria(SXSSFWorkbook wb, Styles st, Scope sc) {
        Table t = new Table(wb, st, "Evaluation criteria", "Semester", "Student ID", "Last name", "First name",
                "Evaluation", "Criterion", "Score", "Highest score");
        stream("SELECT se.semester, s.student_number, s.lastname, s.firstname, r.system_key, "
                + "COALESCE(c.criterion_name, ec.name), c.score, COALESCE(c.criterion_max_score, ec.max_score) "
                + "FROM signed_evaluation_criteria_scores c JOIN signed_evaluations ev ON ev.id = c.signed_evaluation_id "
                + "LEFT JOIN evaluation_criteria ec ON ec.id = c.evaluation_criteria_id "
                + "JOIN evaluations e ON e.id = ev.evaluation_id JOIN document_requirements r ON r.id = e.document_requirement_id "
                + "JOIN students s ON s.id = ev.student_id LEFT JOIN departments d ON d.id = s.department_id "
                + "JOIN semesters se ON se.id = s.semester_id "
                + "WHERE " + AnalyticsService.where(sc) + " AND r.coordinator_id = :c AND r.semester_id IN (:sems) "
                + "ORDER BY se.id, s.lastname, s.firstname, ev.id, COALESCE(c.criterion_sort_order, ec.sort_order, 0)", sc, r ->
                t.add(r[0], r[1], r[2], r[3], "MIDTERM_EVALUATION".equals(r[4]) ? "Midterm" : "Final", r[5], r[6], r[7]));
        return t.finish();
    }

    private int companies(SXSSFWorkbook wb, Styles st, Scope sc) {
        Table t = new Table(wb, st, "Companies", "Semester", "Company", "Nature", "Address", "Approved departments",
                "Slots", "My students now");
        stream(companiesSql(sc), sc, r -> t.add(companyCells(r)));
        return t.finish();
    }

    /**
     * Batch 35: ang nature ay dalawang column na (n.name, c.nature_other) at pinagsasama sa Java (companyCells), hindi
     * na COALESCE sa SQL: magkaibang table ang dalawa, kaya iwas sa halo-halong collation (Batch 34). Pareho ang
     * lumalabas: n.name kung mayroon, kung wala ang nature_other; bago lang ang "Not specified" kapag parehong wala.
     */
    static String companiesSql(Scope sc) {
        String company = sc.companyName() == null ? "" : " AND LOWER(TRIM(c.name)) = :companyName";
        return "SELECT se.semester, c.name, n.name, c.nature_other, c.address, "
                + "(SELECT COUNT(*) FROM departments x WHERE x.company_id = c.id AND COALESCE(x.is_archived, 0) = 0 "
                + "AND (x.status IS NULL OR LOWER(TRIM(x.status)) = 'approved')), "
                + "(SELECT COALESCE(SUM(x.slots), 0) FROM departments x WHERE x.company_id = c.id AND COALESCE(x.is_archived, 0) = 0), "
                + "(SELECT COUNT(*) FROM students s JOIN departments d ON d.id = s.department_id WHERE d.company_id = c.id "
                + "AND s.coordinator_id = :c AND COALESCE(s.is_archived, 0) = 0" + (sc.section() == null ? "" : " AND s.subject_code = :section") + ") "
                + "FROM companies c LEFT JOIN company_natures n ON n.id = c.nature_id JOIN semesters se ON se.id = c.semester_id "
                + "WHERE c.coordinator_id = :c AND c.semester_id IN (:sems) AND COALESCE(c.is_archived, 0) = 0 "
                + "AND (c.request_status IS NULL OR TRIM(c.request_status) = '' OR LOWER(c.request_status) = 'approved')"
                + company + " ORDER BY se.id, c.name";
    }

    /** Ang 7 cell ng isang row ng Companies sheet mula sa row ng companiesSql (8 column) */
    static Object[] companyCells(Object[] r) {
        return new Object[]{r[0], r[1], natureCell(r[2], r[3]), r[4], r[5], r[6], r[7]};
    }

    /** Gaya ng dating COALESCE(n.name, c.nature_other); "Not specified" kapag parehong wala (Batch 35) */
    static Object natureCell(Object natureName, Object natureOther) {
        if (natureName != null) return natureName;
        if (natureOther != null) return natureOther;
        return CompanyNatures.NOT_SPECIFIED;
    }

    private int companyHistory(SXSSFWorkbook wb, Styles st, Scope sc) {
        Table t = new Table(wb, st, "Company history", "Semester", "Student ID", "Last name", "First name", "Company",
                "Department", "Start", "Start date unknown", "End", "End reason", "Changed by", "Reason", "Recorded by");
        stream("SELECT se.semester, s.student_number, s.lastname, s.firstname, COALESCE(h.company_name, hc.name), "
                + "COALESCE(h.department_name, hd.name), h.started_at, COALESCE(h.start_estimated, 0), h.ended_at, "
                + "h.end_reason, u.fullname, h.reason, h.source "
                + "FROM student_department_history h JOIN students s ON s.id = h.student_id "
                + "LEFT JOIN departments d ON d.id = s.department_id JOIN semesters se ON se.id = s.semester_id "
                + "LEFT JOIN departments hd ON hd.id = h.department_id LEFT JOIN companies hc ON hc.id = hd.company_id "
                + "LEFT JOIN users u ON u.id = h.changed_by_user_id "
                + "WHERE " + AnalyticsService.where(sc) + " ORDER BY se.id, s.lastname, s.firstname, h.started_at, h.id", sc, r -> {
            boolean unknown = r[7] instanceof Number n ? n.intValue() != 0 : Boolean.TRUE.equals(r[7]);
            t.add(r[0], r[1], r[2], r[3], r[4], r[5], unknown ? null : r[6], unknown ? "Yes" : "No",
                    r[8] == null ? "Present" : r[8], endReason(r[9]), r[10], r[11], sourceLabel(r[12]));
        });
        return t.finish();
    }

    /** files.csv: metadata lang ng mga na-upload (walang storage key o link) */
    private int writeFilesCsv(Scope sc, OutputStream out) throws IOException {
        PrintWriter w = new PrintWriter(new java.io.OutputStreamWriter(CloseShieldOutputStream.wrap(out), StandardCharsets.UTF_8));
        w.print('﻿'); // para tama ang mga letra sa Excel
        w.println("Semester,Student ID,Last name,First name,For,Title,File name,Kind,Size (bytes),Uploaded at");
        int[] n = {0};
        stream("SELECT se.semester, s.student_number, s.lastname, s.firstname, sf.scope, "
                + "COALESCE(r.title, m.month, CAST(w.month_from AS CHAR)), sf.name, sf.kind, sf.size_bytes, sf.created_at "
                + "FROM submission_files sf JOIN students s ON s.id = sf.student_id "
                + "LEFT JOIN departments d ON d.id = s.department_id JOIN semesters se ON se.id = s.semester_id "
                + "LEFT JOIN document_requirements r ON sf.scope = 'requirement' AND r.id = sf.ref_id "
                + "LEFT JOIN monthly_dtrs m ON sf.scope = 'dtr' AND m.id = sf.ref_id "
                + "LEFT JOIN monthly_weekly_reports w ON sf.scope = 'weekly' AND w.id = sf.ref_id "
                + "WHERE " + AnalyticsService.where(sc) + " ORDER BY se.id, s.lastname, s.firstname, sf.created_at", sc, r -> {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < r.length; i++) {
                if (i > 0) b.append(',');
                Object v = i == 4 ? scopeLabel(r[4]) : r[i];
                LocalDateTime at = v instanceof java.sql.Timestamp || v instanceof LocalDateTime ? CompanyHistoryService.time(v) : null;
                b.append(csv(at != null ? at.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) : v));
            }
            w.println(b);
            n[0]++;
        });
        w.flush();
        return n[0];
    }

    // ---------------------------------------------------------------------

    /** Lahat ng panahon ng mga student ko, sa isang query (para sa "Company at that time") */
    private Map<Long, List<Period>> histories(Scope sc) {
        return companyHistory.periodsByStudent(sc.coordinatorId());
    }

    /** Binabasa nang paisa-isang row (MySQL streaming), hindi buong listahan */
    @SuppressWarnings("unchecked")
    private void stream(String sql, Scope sc, java.util.function.Consumer<Object[]> each) {
        Query q = em.createNativeQuery(sql);
        if (sql.contains(":c ") || sql.contains(":c)") || sql.endsWith(":c")) q.setParameter("c", sc.coordinatorId());
        if (sql.contains(":sems")) q.setParameter("sems", sc.semesterIds());
        if (sql.contains(":section")) q.setParameter("section", sc.section());
        if (sql.contains(":companyName")) q.setParameter("companyName", sc.companyName());
        q.setHint("org.hibernate.fetchSize", Integer.MIN_VALUE);
        try (Stream<Object> rows = q.getResultStream()) {
            rows.forEach(o -> each.accept(o instanceof Object[] a ? a : new Object[]{o}));
        }
    }

    /** Batch 30: ang unang pag-turn in (submission_events) bawat student at gawain, bilang ev.first_in */
    private static String firstTurnIn(String scope, String refColumn) {
        return "LEFT JOIN (SELECT e.student_id, e.ref_id, MIN(e.created_at) first_in FROM submission_events e "
                + "JOIN students es ON es.id = e.student_id WHERE es.coordinator_id = :c AND e.scope = '" + scope + "' "
                + "AND e.action = 'TURNED_IN' GROUP BY 1, 2) ev ON ev.student_id = s.id AND ev.ref_id = " + refColumn + " ";
    }

    static String timing(boolean turnedIn, Object due, Object lastUpload) {
        LocalDateTime d = CompanyHistoryService.time(due);
        if (turnedIn) {
            if (d == null) return "On time";
            LocalDateTime at = CompanyHistoryService.time(lastUpload);
            return at != null && at.isAfter(d) ? "Late" : "On time";
        }
        return d != null && d.isBefore(LocalDateTime.now()) ? "Missing" : "Not yet due";
    }

    private static Object year(Object semester) {
        return SchoolYears.label(SchoolYears.key(semester == null ? null : semester.toString()));
    }

    /** "2026-03-01" o "2026-03-01T08:00" -> petsa; iba ay iniiwang text */
    static Object dateOrText(Object o) {
        if (o == null) return null;
        String v = o.toString().trim();
        if (v.isEmpty()) return null;
        try {
            return LocalDate.parse(v.length() >= 10 ? v.substring(0, 10) : v);
        } catch (RuntimeException e) {
            return v;
        }
    }

    private static String status(Object raw) {
        return AnalyticsService.placement(raw == null ? "" : raw.toString());
    }

    private static String typeLabel(Object raw) {
        String v = raw == null ? "" : raw.toString().trim().toLowerCase(Locale.ROOT);
        if (v.startsWith("initial")) return "Initial";
        if (v.startsWith("pre")) return "Pre-deployment";
        if (v.startsWith("post")) return "Post-deployment";
        return raw == null ? "" : raw.toString();
    }

    private static String endReason(Object raw) {
        if (raw == null) return null;
        return switch (raw.toString()) {
            case "transferred" -> "Moved to another company";
            case "unassigned" -> "Company removed";
            case "completed" -> "OJT completed";
            default -> raw.toString();
        };
    }

    private static String sourceLabel(Object raw) {
        if (raw == null) return null;
        return switch (raw.toString()) {
            case "assign" -> "Assigned";
            case "bulk" -> "Assigned (bulk)";
            case "application" -> "Accepted application";
            case "report" -> "From a report";
            case "backfill" -> "Existing data";
            default -> raw.toString();
        };
    }

    private static String scopeLabel(Object raw) {
        if (raw == null) return "";
        return switch (raw.toString()) {
            case "requirement" -> "Requirement";
            case "dtr" -> "DTR";
            case "weekly" -> "Weekly report";
            default -> raw.toString();
        };
    }

    private static String cap(Object raw) {
        if (raw == null) return null;
        String v = raw.toString().trim().toLowerCase(Locale.ROOT);
        return v.isEmpty() ? v : Character.toUpperCase(v.charAt(0)) + v.substring(1);
    }

    static String csv(Object v) {
        if (v == null) return "";
        String s = v.toString();
        // Iwas sa formula injection kapag binuksan sa Excel
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    private static int line(SXSSFSheet sh, Styles st, int r, CellStyle style, String text) {
        Row row = sh.createRow(r);
        cell(row, 0, text, style);
        return r + 1;
    }

    private static int pair(SXSSFSheet sh, Styles st, int r, String label, Object value) {
        Row row = sh.createRow(r);
        cell(row, 0, label, st.bold);
        put(row, 1, value, st);
        return r + 1;
    }

}

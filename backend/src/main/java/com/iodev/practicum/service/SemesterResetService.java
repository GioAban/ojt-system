package com.iodev.practicum.service;

import com.iodev.practicum.model.Director;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.model.SemesterReset;
import com.iodev.practicum.repository.SemesterRepository;
import com.iodev.practicum.repository.SemesterResetRepository;
import com.iodev.practicum.storage.FileStorageService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Batch 24: "Reset data" ng isang semester (director lang; hindi na maibabalik). Binubura ang LAHAT ng pag-aari ng
 * semester (students at ang kanilang account, companies, departments, requirements, submissions, DTR, weekly,
 * evaluations, announcements, saved reports, links, requests…) sa IISANG transaction; nananatili ang semester, ang
 * mga coordinator at ang ibang semester.
 *
 * Ang lock: ang RUNNING na row sa semester_resets (naka-commit bago magsimula ang pagbura, kasama ang
 * SELECT … FOR UPDATE sa semester). Ang RUNNING na mas matanda sa {@link #LOCK_FRESH} ay hindi humaharang, at sa
 * bawat start ay ginagawang INTERRUPTED ang naiwang RUNNING (SemesterResetStartup): hindi maiipit ang semester.
 *
 * Ang mga file ay binubura PAGKATAPOS ng commit (hindi kailanman may row na tumuturo sa nawalang file). Ang hindi
 * nabura ay nananatili sa audit row (FILES_PENDING) para sa "Try again".
 */
@Service
public class SemesterResetService {

    public static final String CONFIRM_WORD = "RESET";
    public static final Duration LOCK_FRESH = Duration.ofMinutes(5);
    public static final String RESETTING_CODE = "SEMESTER_RESETTING";
    public static final String RESETTING_MESSAGE = "This semester is being reset. Try again in a few minutes.";

    /** Isang table at aling mga row nito ang sa semester (mga placeholder: {sid} {S} {C} {D} {R} {A} {E} {EC} {SE} {MD} {MW} {AN} {EL}) */
    public record Target(String table, String where) {}

    /** Ang buong listahan ng binubura. Sinusuri ng Batch24ResetTest laban sa information_schema. */
    public static final List<Target> TARGETS = List.of(
            // students at ang kanilang account
            new Target("students", "id in {S}"),
            new Target("student_account_events", "student_id in {S}"),
            new Target("email_tokens", "subject_type = 'STUDENT' and subject_id in {S}"),
            new Target("student_notifications", "student_id in {S}"),
            new Target("student_notification_state", "student_id in {S}"),
            new Target("student_skill", "student_id in {S}"),
            new Target("coordinator_notifications", "student_id in {S}"),
            new Target("required_hours_changes", "student_id in {S}"),
            new Target("placement_date_changes", "student_id in {S}"),
            new Target("student_department_history", "student_id in {S} or department_id in {D}"),
            // registration
            new Target("student_registrations", "semester_id = {sid} or student_id in {S} or link_id in {EL} or link_student_id in {S}"),
            new Target("enrollment_requests", "semester_id = {sid} or student_id in {S}"),
            new Target("enrollment_links", "semester_id = {sid}"),
            new Target("google_registration_tickets", "link_id in {EL}"),
            // companies
            new Target("companies", "id in {C}"),
            new Target("departments", "id in {D}"),
            new Target("company_skill", "company_id in {C}"),
            new Target("department_moa_files", "department_id in {D}"),
            new Target("company_requests", "semester_id = {sid} or student_id in {S}"),
            new Target("company_request_links", "semester_id = {sid}"),
            new Target("company_applications", "student_id in {S} or department_id in {D}"),
            new Target("student_hte_requests", "semester_id = {sid} or student_id in {S} or department_id in {D}"),
            // requirements at submissions
            new Target("document_requirements", "id in {R}"),
            new Target("document_requirement_attachments", "id in {A}"),
            new Target("requirement_submission_items", "attachment_id in {A}"),
            new Target("document_requirement_files", "document_requirement_id in {R}"),
            new Target("requirement_materials", "requirement_id in {R}"),
            new Target("requirement_audience_changes", "requirement_id in {R}"),
            new Target("submission_files", "student_id in {S}"),
            new Target("submission_comments", "student_id in {S}"),
            new Target("submission_events", "student_id in {S}"), // Batch 30: kasaysayan ng turn in / unsubmit
            new Target("private_document_messages",
                    "(sender_type = 'STUDENT' and sender_id in {S}) or (sender_type <> 'STUDENT' and receiver_id in {S})"),
            // evaluations
            new Target("evaluations", "id in {E}"),
            new Target("evaluation_criteria", "id in {EC}"),
            new Target("signed_evaluations", "id in {SE}"),
            new Target("signed_evaluation_criteria_scores", "signed_evaluation_id in {SE} or evaluation_criteria_id in {EC}"),
            // DTR at weekly
            new Target("monthly_dtrs", "id in {MD}"),
            new Target("cms_daily_time_records", "monthly_dtr_id in {MD} or student_id in {S}"),
            new Target("signed_dtrs", "monthly_dtr_id in {MD} or student_id in {S}"),
            new Target("dtr_drafts", "monthly_dtr_id in {MD} or student_id in {S}"),
            new Target("monthly_weekly_reports", "id in {MW}"),
            new Target("cms_weekly_reports", "monthly_weekly_report_id in {MW} or student_id in {S}"),
            new Target("signed_weekly_reports", "monthly_weekly_report_id in {MW} or student_id in {S}"),
            new Target("weekly_report_drafts", "monthly_weekly_report_id in {MW} or student_id in {S}"),
            // Batch 31: mga file ng coordinator sa period, at ang mga file na hindi pa nabubura
            new Target("period_materials", "monthly_weekly_report_id in {MW} or monthly_dtr_id in {MD}"),
            new Target("pending_file_deletions", "semester_id = {sid}"),
            // iba pa
            new Target("announcements", "id in {AN}"),
            new Target("announcement_files", "announcement_id in {AN}"),
            new Target("issues_and_concerns", "semester_id = {sid}"),
            new Target("coordinator_saved_reports", "semester_id = {sid}"),
            new Target("coordinator_report_drafts", "semester_id = {sid}"),
            new Target("coordinator_report_audits", "semester_id = {sid}"));

    /** Mga column na maaaring may file (table, column, aling mga row) */
    private record FileColumn(String table, String column, String where) {}

    private static final List<FileColumn> FILE_COLUMNS = List.of(
            new FileColumn("submission_files", "path", "kind = 'FILE' and student_id in {S}"),
            new FileColumn("requirement_submission_items", "path", "attachment_id in {A}"),
            new FileColumn("document_requirement_attachments", "file_path", "id in {A}"),
            new FileColumn("signed_dtrs", "file_path", "monthly_dtr_id in {MD} or student_id in {S}"),
            new FileColumn("signed_weekly_reports", "file_path", "monthly_weekly_report_id in {MW} or student_id in {S}"),
            new FileColumn("signed_evaluations", "signed_file", "id in {SE}"),
            new FileColumn("announcement_files", "file_path", "announcement_id in {AN}"),
            new FileColumn("requirement_materials", "stored_name", "requirement_id in {R}"),
            new FileColumn("period_materials", "stored_name", "monthly_weekly_report_id in {MW} or monthly_dtr_id in {MD}"),
            new FileColumn("pending_file_deletions", "stored_path", "semester_id = {sid}"),
            new FileColumn("document_requirement_files", "file_path", "document_requirement_id in {R}"),
            new FileColumn("department_moa_files", "stored_path", "department_id in {D}"),
            new FileColumn("students", "image", "id in {S}"),
            new FileColumn("students", "photo_key", "id in {S}"), // Batch 38
            new FileColumn("companies", "logo", "id in {C}"),
            new FileColumn("departments", "signed_moa", "id in {D}"),
            new FileColumn("departments", "supervisor_photo", "id in {D}"));

    /** Ang mga bilang na ipinapakita sa dialog (pangalan → mga table) */
    private static final LinkedHashMap<String, List<String>> GROUPS = new LinkedHashMap<>();
    static {
        GROUPS.put("Students (and their accounts)", List.of("students"));
        GROUPS.put("Companies", List.of("companies"));
        GROUPS.put("Departments", List.of("departments"));
        GROUPS.put("Requirements", List.of("document_requirements"));
        GROUPS.put("Submissions", List.of("document_requirement_attachments", "submission_files"));
        GROUPS.put("DTR and weekly report records", List.of("monthly_dtrs", "cms_daily_time_records", "signed_dtrs",
                "monthly_weekly_reports", "cms_weekly_reports", "signed_weekly_reports"));
        GROUPS.put("Files on weekly report and DTR periods", List.of("period_materials")); // Batch 31
        GROUPS.put("Evaluations", List.of("evaluations", "signed_evaluations"));
        GROUPS.put("Announcements, saved reports, links and requests", List.of("announcements",
                "coordinator_saved_reports", "coordinator_report_drafts", "enrollment_links", "company_request_links",
                "company_requests", "student_registrations", "enrollment_requests", "student_hte_requests"));
    }

    public record Count(String label, long count) {}

    public record Preview(Long semesterId, String semesterName, boolean isDefault, boolean isArchived,
                          List<Count> counts, int files, long studentsWithFiles, LastReset lastReset) {}

    public record LastReset(Long id, String status, String directorName, LocalDateTime finishedAt, int filesFailed) {}

    public record Result(Long resetId, String status, String semesterName, List<Count> counts,
                         int filesTotal, int filesDeleted, int filesFailed) {}

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final SemesterRepository semesters;
    private final SemesterResetRepository resets;
    private final BuiltInRequirementService builtIns;
    private final RequirementStorage requirementStorage;
    private final FileStorageService fileStorage;

    public SemesterResetService(JdbcTemplate jdbc, PlatformTransactionManager txm, SemesterRepository semesters,
                                SemesterResetRepository resets, BuiltInRequirementService builtIns,
                                RequirementStorage requirementStorage, FileStorageService fileStorage) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txm);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.semesters = semesters;
        this.resets = resets;
        this.builtIns = builtIns;
        this.requirementStorage = requirementStorage;
        this.fileStorage = fileStorage;
    }

    // ================================================================== preview

    public Preview preview(Long semesterId) {
        Semester s = semesters.findById(semesterId).orElseThrow(() -> new ActionException(404, "Semester not found."));
        Ids ids = ids(semesterId);
        List<Count> counts = grouped(visibleCounts(ids));
        Set<String> files = files(ids);
        long withFiles = ids.get("S").isEmpty() ? 0 : jdbc.queryForObject(fill(
                "select count(distinct x.student_id) from ("
                        + "select student_id from submission_files where kind = 'FILE' and student_id in {S} "
                        + "union all select student_id from document_requirement_attachments "
                        + "where student_id in {S} and file_path is not null and file_path <> '' "
                        + "union all select student_id from signed_dtrs where student_id in {S} and file_path is not null "
                        + "union all select student_id from signed_weekly_reports where student_id in {S} and file_path is not null"
                        + ") x", ids), Long.class);
        return new Preview(s.getId(), s.getSemester(), Boolean.TRUE.equals(s.getIsDefault()),
                Boolean.TRUE.equals(s.getIsArchived()), counts, files.size(), withFiles, lastReset(semesterId));
    }

    private LastReset lastReset(Long semesterId) {
        return resets.findFirstBySemesterIdAndStatusNotOrderByIdDesc(semesterId, SemesterReset.RUNNING)
                .map(SemesterResetService::last).orElse(null);
    }

    static LastReset last(SemesterReset r) {
        return new LastReset(r.getId(), r.getStatus(), r.getDirectorName(), r.getFinishedAt(),
                r.getFilesFailed() == null ? 0 : r.getFilesFailed());
    }

    // ================================================================== reset

    public Result reset(Director director, Long semesterId, String confirm) {
        // Eksaktong "RESET" lang (walang trim, malaki ang titik)
        if (!CONFIRM_WORD.equals(confirm)) {
            throw new ActionException(400, "Type RESET (in capital letters) to confirm. Nothing was deleted.");
        }
        Semester s = semesters.findById(semesterId).orElseThrow(() -> new ActionException(404, "Semester not found."));
        String name = s.getSemester();

        // 1) ang lock: RUNNING na row, naka-commit (kita ng ibang request at ng bantay ng write)
        Long resetId = tx.execute(st -> {
            jdbc.queryForList("select id from semesters where id = ? for update", Long.class, semesterId);
            if (isResetting(semesterId)) throw new ActionException(409, "This semester is already being reset.");
            SemesterReset r = new SemesterReset();
            r.setSemesterId(semesterId);
            r.setSemesterName(name);
            r.setDirectorId(director.getId());
            r.setDirectorName(director.getFullname());
            r.setStartedAt(LocalDateTime.now());
            r.setStatus(SemesterReset.RUNNING);
            return resets.save(r).getId();
        });

        // 2) ang pagbura: iisang transaction
        List<String> pending;
        Map<String, Long> deleted;
        try {
            Object[] out = tx.execute(st -> deleteAll(semesterId, resetId));
            @SuppressWarnings("unchecked") Map<String, Long> d = (Map<String, Long>) out[2];
            @SuppressWarnings("unchecked") List<String> p = (List<String>) out[1];
            deleted = d;
            pending = p;
        } catch (RuntimeException e) {
            tx.executeWithoutResult(st -> resets.findById(resetId).ifPresent(r -> {
                r.setStatus(SemesterReset.FAILED);
                r.setFinishedAt(LocalDateTime.now());
                resets.save(r);
            }));
            throw e;
        }

        // 3) ang mga file, pagkatapos ng commit
        SemesterReset done = deleteFiles(resetId, pending);
        return new Result(resetId, done.getStatus(), name, grouped(deleted), done.getFilesTotal(),
                done.getFilesDeleted(), done.getFilesFailed());
    }

    /** "Try again" para sa mga file na hindi nabura */
    public Result retryFiles(Long resetId) {
        SemesterReset r = resets.findById(resetId).orElseThrow(() -> new ActionException(404, "Reset not found."));
        if (!SemesterReset.FILES_PENDING.equals(r.getStatus())) {
            throw new ActionException(409, "There are no files left to delete for this reset.");
        }
        SemesterReset done = deleteFiles(resetId, lines(r.getPendingFiles()));
        return new Result(resetId, done.getStatus(), done.getSemesterName(), List.of(), done.getFilesTotal(),
                done.getFilesDeleted(), done.getFilesFailed());
    }

    public List<LastReset> recent() {
        return resets.findTop50ByOrderByIdDesc().stream().map(SemesterResetService::last).toList();
    }

    public List<SemesterReset> recentRows() {
        return resets.findTop50ByOrderByIdDesc();
    }

    /** May RUNNING na reset na hindi pa luma (ang luma ay hindi humaharang: hal. naputol ng restart) */
    public boolean isResetting(Long semesterId) {
        Long n = jdbc.queryForObject("select count(*) from semester_resets where semester_id = ? and status = ? "
                + "and started_at > ?", Long.class, semesterId, SemesterReset.RUNNING,
                LocalDateTime.now().minus(LOCK_FRESH));
        return n != null && n > 0;
    }

    /** Sa bawat start: walang reset na tumatakbo pa, kaya ang naiwang RUNNING ay INTERRUPTED (walang nabura) */
    public int releaseInterrupted() {
        return jdbc.update("update semester_resets set status = ?, finished_at = ? where status = ?",
                SemesterReset.INTERRUPTED, LocalDateTime.now(), SemesterReset.RUNNING);
    }

    private Object[] deleteAll(Long semesterId, Long resetId) {
        jdbc.queryForList("select id from semesters where id = ? for update", Long.class, semesterId);
        Ids ids = ids(semesterId);

        // Mga student ng ibang semester na naka-place sa department nito: hihinto, walang buburahin
        if (!ids.get("D").isEmpty()) {
            Long others = jdbc.queryForObject(fill("select count(*) from students where semester_id <> {sid} "
                    + "and department_id in {D}", ids), Long.class);
            if (others != null && others > 0) {
                throw new ActionException(409, others + " student" + (others == 1 ? " of another semester is" : "s of other semesters are")
                        + " placed in a company of this semester. Move them first. Nothing was deleted.");
            }
        }

        Set<String> files = files(ids);
        // Ang bilang na ipinapakita (gaya ng preview: walang built-in na gagawin ulit)
        Map<String, Long> visible = visibleCounts(ids);

        // Mga turo mula sa ibang semester: inaalis ang turo, nananatili ang row
        exec(fill("update company_requests set existing_company_id = null where semester_id <> {sid} and existing_company_id in {C}", ids));
        exec(fill("update company_requests set result_company_id = null where semester_id <> {sid} and result_company_id in {C}", ids));
        exec(fill("update company_requests set result_department_id = null where semester_id <> {sid} and result_department_id in {D}", ids));
        exec(fill("update departments set requested_by_student_id = null where requested_by_student_id in {S} and id not in {D}", ids));
        exec(fill("update student_registrations set link_student_id = null where link_student_id in {S} and semester_id <> {sid}", ids));

        Map<String, Long> counts = new LinkedHashMap<>();
        for (Target t : ordered()) {
            int n = exec("delete from `" + t.table() + "` where " + fill(t.where(), ids));
            counts.merge(t.table(), (long) n, Long::sum);
        }

        // Handa ulit ang semester: ang mga built-in na requirement (walang laman), gaya ng bagong semester
        Semester s = semesters.findById(semesterId).orElseThrow();
        builtIns.ensureFor(s);

        List<String> pending = new ArrayList<>(files);
        SemesterReset r = resets.findById(resetId).orElseThrow();
        r.setCounts(json(counts));
        r.setFilesTotal(pending.size());
        r.setFilesDeleted(0);
        r.setFilesFailed(0);
        r.setPendingFiles(String.join("\n", pending));
        r.setStatus(SemesterReset.FILES_PENDING);
        r.setFinishedAt(LocalDateTime.now());
        resets.save(r);
        return new Object[]{counts, pending, visible};
    }

    private SemesterReset deleteFiles(Long resetId, List<String> paths) {
        List<String> failed = new ArrayList<>();
        for (String p : paths) {
            if (stillUsed(p)) continue; // ginagamit pa ng ibang row: hindi binubura, hindi rin "pending"
            try {
                // Batch 38: ang submissions/ at student-photos/ ay nasa RequirementStorage (S3)
                if (RequirementStorage.holds(p)) requirementStorage.deleteStrict(p);
                else fileStorage.deleteStrict(p);
            } catch (Exception e) {
                failed.add(p);
            }
        }
        return tx.execute(st -> {
            SemesterReset r = resets.findById(resetId).orElseThrow();
            int total = r.getFilesTotal() == null ? paths.size() : r.getFilesTotal();
            r.setFilesDeleted(total - failed.size());
            r.setFilesFailed(failed.size());
            r.setPendingFiles(failed.isEmpty() ? null : String.join("\n", failed));
            r.setStatus(failed.isEmpty() ? SemesterReset.DONE : SemesterReset.FILES_PENDING);
            r.setFinishedAt(LocalDateTime.now());
            return resets.save(r);
        });
    }

    private boolean stillUsed(String path) {
        for (FileColumn f : FILE_COLUMNS) {
            Long n = jdbc.queryForObject("select count(*) from `" + f.table() + "` where `" + f.column() + "` = ?",
                    Long.class, path);
            if (n != null && n > 0) return true;
        }
        return false;
    }

    // ================================================================== helpers

    /** Ang mga id ng semester (kinukuha bago burahin) */
    static final class Ids {
        final long sid;
        final Map<String, Set<Long>> sets = new HashMap<>();
        Ids(long sid) { this.sid = sid; }
        Set<Long> get(String k) { return sets.getOrDefault(k, Set.of()); }
    }

    private Ids ids(Long semesterId) {
        Ids ids = new Ids(semesterId);
        ids.sets.put("S", set("select id from students where semester_id = ?", semesterId));
        ids.sets.put("C", set("select id from companies where semester_id = ?", semesterId));
        ids.sets.put("D", set(fill("select id from departments where company_id in {C}", ids)));
        ids.sets.put("R", set("select id from document_requirements where semester_id = ?", semesterId));
        ids.sets.put("A", set(fill("select id from document_requirement_attachments where document_requirement_id in {R} "
                + "or student_id in {S}", ids)));
        ids.sets.put("E", set("select id from evaluations where semester_id = ?", semesterId));
        ids.sets.put("EC", set(fill("select id from evaluation_criteria where evaluation_id in {E}", ids)));
        ids.sets.put("SE", set(fill("select id from signed_evaluations where evaluation_id in {E} or student_id in {S}", ids)));
        ids.sets.put("MD", set("select id from monthly_dtrs where semester_id = ?", semesterId));
        ids.sets.put("MW", set("select id from monthly_weekly_reports where semester_id = ?", semesterId));
        ids.sets.put("AN", set("select id from announcements where semester_id = ?", semesterId));
        ids.sets.put("EL", set("select id from enrollment_links where semester_id = ?", semesterId));
        return ids;
    }

    private Set<String> files(Ids ids) {
        Set<String> out = new LinkedHashSet<>();
        for (FileColumn f : FILE_COLUMNS) {
            for (String p : jdbc.queryForList("select `" + f.column() + "` from `" + f.table() + "` where ("
                    + fill(f.where(), ids) + ") and `" + f.column() + "` is not null", String.class)) {
                String v = p == null ? "" : p.trim();
                if (!v.isEmpty() && !v.matches("(?i)^https?://.*")) out.add(v);
            }
        }
        return out;
    }

    /**
     * Ang bilang bawat table para sa dialog at sa toast. Hindi kasama ang mga built-in na requirement at ang kanilang
     * evaluation: binubura rin ang mga iyon pero ginagawa ulit agad (walang laman), kaya hindi "nawawala".
     */
    private Map<String, Long> visibleCounts(Ids ids) {
        Map<String, Long> out = new HashMap<>();
        for (List<String> tables : GROUPS.values()) {
            for (String t : tables) out.computeIfAbsent(t, k -> count(k, ids));
        }
        out.put("document_requirements", jdbc.queryForObject(fill("select count(*) from document_requirements "
                + "where id in {R} and system_key is null", ids), Long.class));
        out.put("evaluations", jdbc.queryForObject(fill("select count(*) from evaluations e where e.id in {E} and "
                + "not exists (select 1 from document_requirements r where r.id = e.document_requirement_id "
                + "and r.system_key is not null)", ids), Long.class));
        return out;
    }

    private long count(String table, Ids ids) {
        Target t = TARGETS.stream().filter(x -> x.table().equals(table)).findFirst().orElseThrow();
        Long n = jdbc.queryForObject("select count(*) from `" + table + "` where " + fill(t.where(), ids), Long.class);
        return n == null ? 0 : n;
    }

    private List<Count> grouped(Map<String, Long> perTable) {
        List<Count> out = new ArrayList<>();
        GROUPS.forEach((label, tables) ->
                out.add(new Count(label, tables.stream().mapToLong(t -> perTable.getOrDefault(t, 0L)).sum())));
        return out;
    }

    /** Ang TARGETS ayon sa foreign key: ang anak (tumuturo) muna bago ang magulang */
    List<Target> ordered() {
        Map<String, Target> byTable = new LinkedHashMap<>();
        for (Target t : TARGETS) byTable.put(t.table(), t);
        Map<String, Set<String>> parents = new HashMap<>();
        for (Map<String, Object> fk : jdbc.queryForList("select table_name t, referenced_table_name p "
                + "from information_schema.key_column_usage where table_schema = database() "
                + "and referenced_table_name is not null")) {
            String child = String.valueOf(fk.get("t"));
            String parent = String.valueOf(fk.get("p"));
            if (byTable.containsKey(child) && byTable.containsKey(parent) && !child.equals(parent)) {
                parents.computeIfAbsent(child, k -> new HashSet<>()).add(parent);
            }
        }
        // Kahn: ilabas ang table na walang natitirang anak na tumuturo dito
        Map<String, Integer> children = new HashMap<>();
        byTable.keySet().forEach(t -> children.put(t, 0));
        parents.forEach((c, ps) -> ps.forEach(p -> children.merge(p, 1, Integer::sum)));
        List<Target> out = new ArrayList<>();
        Deque<String> ready = new ArrayDeque<>();
        byTable.keySet().stream().filter(t -> children.get(t) == 0).forEach(ready::add);
        Set<String> done = new HashSet<>();
        while (!ready.isEmpty()) {
            String t = ready.poll();
            if (!done.add(t)) continue;
            out.add(byTable.get(t));
            for (String p : parents.getOrDefault(t, Set.of())) {
                if (children.merge(p, -1, Integer::sum) == 0) ready.add(p);
            }
        }
        // Kung may ikot (hindi dapat), idagdag ang natira sa orihinal na ayos
        byTable.forEach((t, target) -> { if (!done.contains(t)) out.add(target); });
        return out;
    }

    private Set<Long> set(String sql, Object... args) {
        return new HashSet<>(jdbc.queryForList(sql, Long.class, args));
    }

    private int exec(String sql) {
        return jdbc.update(sql);
    }

    static String fill(String sql, Ids ids) {
        String out = sql.replace("{sid}", String.valueOf(ids.sid));
        for (String k : List.of("SE", "EC", "MD", "MW", "AN", "EL", "S", "C", "D", "R", "A", "E")) {
            out = out.replace("{" + k + "}", in(ids.get(k)));
        }
        return out;
    }

    private static String in(Set<Long> ids) {
        if (ids.isEmpty()) return "(-1)";
        StringBuilder b = new StringBuilder("(");
        for (Long id : ids) {
            if (b.length() > 1) b.append(',');
            b.append(id.longValue());
        }
        return b.append(')').toString();
    }

    private static String json(Map<String, Long> counts) {
        StringBuilder b = new StringBuilder("{");
        counts.forEach((k, v) -> {
            if (b.length() > 1) b.append(',');
            b.append('"').append(k).append("\":").append(v);
        });
        return b.append('}').toString();
    }

    private static List<String> lines(String text) {
        if (text == null || text.isBlank()) return List.of();
        return Arrays.stream(text.split("\n")).map(String::trim).filter(x -> !x.isEmpty()).toList();
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.controller.CoordinatorDashboardController;
import com.iodev.practicum.controller.CoordinatorTodoController;
import com.iodev.practicum.controller.RequirementFilesController;
import com.iodev.practicum.controller.RequirementManagementController;
import com.iodev.practicum.controller.StudentNotificationsController;
import com.iodev.practicum.controller.StudentProgressController;
import com.iodev.practicum.controller.TrackingController;
import com.iodev.practicum.model.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 21: kapag "Everyone" ang lahat ng requirement, PAREHONG-PAREHO ang lahat ng bilang at listahan bago at pagkatapos
 * ng "Who needs this?". Ang baseline ay kinuha sa code BAGO ang Batch 21 (-Dbatch21.record=true) at naka-save sa
 * src/test/resources/batch21/baseline.json. Gawa-gawang datos lang; naka-rollback ang lahat.
 */
@SpringBootTest
@Transactional
class Batch21EqualityTest {

    static final Path BASELINE = Path.of("src/test/resources/batch21/baseline.json");

    @PersistenceContext EntityManager em;
    @Autowired TrackingController tracking;
    @Autowired RequirementManagementController management;
    @Autowired RequirementFilesController files;
    @Autowired CoordinatorDashboardController dashboard;
    @Autowired CoordinatorTodoController todo;
    @Autowired StudentComplianceService compliance;
    @Autowired AnalyticsService analytics;
    @Autowired AnalyticsExportService export;
    @Autowired ReportSourceService reportSource;
    @Autowired StudentWorkService work;
    @Autowired StudentNotificationsController notifications;
    @Autowired StudentProgressController studentProgress;

    final JsonMapper json = JsonMapper.builder().build();

    /** Ang gawa-gawang mundo: mga id -> pangalang hindi nagbabago sa bawat takbo */
    static final class World {
        TestData t;
        Coordinator c;
        Semester sem;
        final Map<Long, String> ids = new HashMap<>();
        final List<Student> students = new ArrayList<>();
        final List<DocumentRequirement> reqs = new ArrayList<>();
    }

    static Authentication as(String email) {
        return new UsernamePasswordAuthenticationToken(email, null, List.of());
    }

    static World build(EntityManager em) {
        World w = new World();
        w.t = new TestData(em);
        w.sem = w.t.semester("B21 " + w.t.tag);
        w.c = w.t.coordinator("b21");
        Company co = w.t.company(w.c, w.sem, "B21 Demo Company");
        Department d = w.t.department(co, "B21 Demo Department");
        w.ids.put(w.sem.getId(), "SEM");
        w.ids.put(w.c.getId(), "COORD");
        w.ids.put(co.getId(), "COMPANY");
        w.ids.put(d.getId(), "DEPT");

        // numero, status, kasarian, may department, naka-archive
        Object[][] people = {
                {"F1", "For Approval", "Female", false, false},
                {"F2", "Approved", "Female", true, false},
                {"F3", "Deployed", "Female", true, false},
                {"F4", "Completed", "Female", true, false},
                {"M1", "Deployed", "Male", true, false},
                {"M2", "Completed", "Male", true, false},
                {"M3", "For Approval", "Male", false, false},
                {"FX", "Deployed", "Female", true, true},
        };
        for (Object[] p : people) {
            String label = (String) p[0];
            Student s = w.t.student(w.c, w.sem, "B21-" + label + "-" + w.t.tag, (String) p[1],
                    (Boolean) p[3] ? d : null);
            s.setFirstname("Demo " + label);
            s.setLastname("Batch21 " + label);
            s.setGender((String) p[2]);
            s.setIsArchived((Boolean) p[4]);
            w.ids.put(s.getId(), "STU_" + label);
            w.students.add(s);
        }

        // pamagat, uri, due (araw mula ngayon; null = wala)
        Object[][] reqs = {
                {"I1", "initial", -10}, {"I2", "initial", 20}, {"I3", "initial", null},
                {"P1", "pre", -5}, {"P2", "pre", 15},
                {"Q1", "post", -3}, {"Q2", "post", 30},
        };
        for (Object[] r : reqs) {
            DocumentRequirement x = new DocumentRequirement();
            x.setCoordinator(w.c);
            x.setSemester(w.sem);
            x.setTitle("B21 Demo " + r[0]);
            x.setType((String) r[1]);
            x.setInstructions("Demo instructions " + r[0]);
            x.setIsArchived(false);
            if (r[2] != null) x.setDueDate(Timestamp.valueOf(LocalDateTime.now().plusDays((Integer) r[2]).withNano(0)));
            em.persist(x);
            w.ids.put(x.getId(), "REQ_" + r[0]);
            w.reqs.add(x);
        }
        em.flush();

        // student, requirement, status, may file
        Object[][] subs = {
                {"F1", "I1", "Checked", true}, {"F1", "I2", "For Checking", true},
                {"F2", "I1", "Invalid", true}, {"F2", "P1", "For Checking", true},
                {"F3", "I1", "Checked", true}, {"F3", "P1", "Checked", true}, {"F3", "Q1", "For Checking", true},
                {"F4", "Q1", "Checked", true}, {"F4", "P2", "Invalid", false},
                {"M1", "I1", "For Checking", true}, {"M1", "P1", "Checked", true}, {"M1", "Q1", "Invalid", true},
                {"M2", "I3", "Checked", false}, {"M2", "Q2", "For Checking", true},
                {"M3", "I1", "Assigned", true},
                {"FX", "I1", "Checked", true},
        };
        for (Object[] s : subs) {
            Student st = find(w.students, w.ids, "STU_" + s[0]);
            DocumentRequirement r = find(w.reqs, w.ids, "REQ_" + s[1]);
            DocumentRequirementAttachment a = new DocumentRequirementAttachment();
            a.setStudent(st);
            a.setDocumentRequirement(r);
            a.setStatus((String) s[2]);
            em.persist(a);
            w.ids.put(a.getId(), "ATT_" + s[0] + "_" + s[1]);
            if ((Boolean) s[3]) {
                SubmissionFile f = new SubmissionFile();
                f.setStudentId(st.getId());
                f.setScope(StudentWorkService.REQUIREMENT);
                f.setRefId(r.getId());
                f.setKind("file");
                f.setName("demo-" + s[0] + "-" + s[1] + ".pdf");
                f.setPath("b21/demo-" + s[0] + "-" + s[1] + ".pdf");
                f.setSizeBytes(1000L);
                em.persist(f);
                w.ids.put(f.getId(), "FILE_" + s[0] + "_" + s[1]);
            }
        }
        em.flush();
        em.clear();
        return w;
    }

    private static <T> T find(List<T> list, Map<Long, String> ids, String label) {
        for (T x : list) {
            Long id = x instanceof Student s ? s.getId() : ((DocumentRequirement) x).getId();
            if (label.equals(ids.get(id))) return x;
        }
        throw new IllegalStateException(label);
    }

    /** Lahat ng labas na may kinalaman sa requirement, naka-normalize (walang id, oras o tag) */
    Map<String, Object> capture(World w) throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        Authentication coord = as(w.c.getUser().getEmail());
        Long sem = w.sem.getId();
        for (String type : List.of("initial", "pre", "post")) {
            out.put("tracking." + type, body(tracking.getTracking(sem, type, coord)));
            out.put("requirements." + type, body(management.documents(sem, type, false, coord)));
        }
        for (DocumentRequirement r : w.reqs) {
            out.put("submissions." + w.ids.get(r.getId()), body(files.submissions(r.getId(), coord)));
        }
        out.put("dashboard", body(dashboard.dashboard(sem, coord)));
        out.put("todo", body(todo.todo(sem, coord)));

        var scope = analytics.scope(w.c.getId(), "semester", null, sem, null, null);
        out.put("analytics.requirements", analytics.requirements(scope));
        out.put("analytics.requirementCounts", analytics.requirementCounts(scope));
        out.put("analytics.activity", analytics.activity(w.c.getId(), sem, false));
        out.put("export.requirements", exportSheet(scope, "Requirements"));

        Coordinator c = em.find(Coordinator.class, w.c.getId());
        out.put("reports.lists", reportSource.lists(c, sem));

        for (Student s0 : w.students) {
            Student s = em.find(Student.class, s0.getId());
            String k = w.ids.get(s.getId());
            out.put("compliance." + k, compliance.of(s));
            out.put("work." + k, work.rows(s));
            if (!Boolean.TRUE.equals(s.getIsArchived())) {
                out.put("notifications." + k, body(notifications.list(as(s.getEmail()))));
                out.put("progress." + k, body(studentProgress.me(as(s.getEmail()))));
            }
        }

        Map<String, Object> normalized = new LinkedHashMap<>();
        for (var e : out.entrySet()) normalized.put(e.getKey(), normalize(json.valueToTree(e.getValue()), null, w));
        return normalized;
    }

    private static Object body(ResponseEntity<?> res) {
        return Map.of("status", res.getStatusCode().value(), "body", res.getBody() == null ? "" : res.getBody());
    }

    private List<List<String>> exportSheet(AnalyticsService.Scope scope, String name) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        export.writeWorkbook(scope, "Coordinator b21", bytes);
        List<List<String>> rows = new ArrayList<>();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray()))) {
            DataFormatter f = new DataFormatter();
            Sheet sh = wb.getSheet(name);
            for (Row r : sh) {
                List<String> cells = new ArrayList<>();
                for (Cell cell : r) {
                    cells.add(cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)
                            ? "<date>" : f.formatCellValue(cell));
                }
                rows.add(cells);
            }
        }
        return rows;
    }

    static final Pattern DATE_TIME = Pattern.compile("\\d{4}-\\d{2}-\\d{2}([T ]\\d{2}:\\d{2}(:\\d{2}(\\.\\d+)?)?([+-]\\d{2}:?\\d{2}|Z)?)?");
    static final Pattern ID_IN_TEXT = Pattern.compile("(?<=[/:-]|^)(\\d+)(?=$|[/:-])");

    JsonNode normalize(JsonNode n, String field, World w) {
        if (n.isObject()) {
            // Nakaayos ang mga key (may HashMap sa ilang sagot, kaya iba-iba ang ayos sa bawat takbo)
            TreeMap<String, JsonNode> fields = new TreeMap<>();
            for (String name : n.propertyNames()) {
                String key = name.matches("\\d+") && w.ids.containsKey(Long.parseLong(name))
                        ? w.ids.get(Long.parseLong(name)) : text(name, w);
                fields.put(key, normalize(n.get(name), name, w));
            }
            ObjectNode o = json.createObjectNode();
            fields.forEach(o::set);
            return o;
        }
        if (n.isArray()) {
            ArrayNode a = json.createArrayNode();
            for (JsonNode x : n) a.add(normalize(x, field, w));
            return a;
        }
        if (n.isIntegralNumber()) {
            long v = n.asLong();
            if (v > 1_000_000_000_000L) return StringNode.valueOf("<ts>");
            // Ang file ng student ay negatibong id sa ilang sagot
            if (field != null && field.matches("(?i).*ids?") && w.ids.containsKey(Math.abs(v))) {
                return StringNode.valueOf((v < 0 ? "-" : "") + w.ids.get(Math.abs(v)));
            }
            return n;
        }
        if (n.isString()) return StringNode.valueOf(text(n.asString(), w));
        return n;
    }

    String text(String s, World w) {
        String v = DATE_TIME.matcher(s).replaceAll("<date>").replace(w.t.tag, "<tag>");
        Matcher m = ID_IN_TEXT.matcher(v);
        StringBuilder b = new StringBuilder();
        while (m.find()) {
            long id = Long.parseLong(m.group(1));
            m.appendReplacement(b, Matcher.quoteReplacement(w.ids.getOrDefault(id, m.group(1))));
        }
        m.appendTail(b);
        return b.toString();
    }

    @Test
    void everyoneRequirementsGiveExactlyTheSameOutputsAsBeforeBatch21() throws Exception {
        World w = build(em);
        Map<String, Object> now = capture(w);
        String pretty = json.writerWithDefaultPrettyPrinter().writeValueAsString(now);
        if (Boolean.getBoolean("batch21.record")) {
            Files.createDirectories(BASELINE.getParent());
            Files.writeString(BASELINE, pretty + "\n", StandardCharsets.UTF_8);
            return;
        }
        assertTrue(Files.exists(BASELINE), "baseline missing: record it on the code before Batch 21");
        JsonNode before = json.readTree(Files.readString(BASELINE, StandardCharsets.UTF_8));
        JsonNode after = withoutBatch22Slices(json.readTree(pretty));
        assertEquals(sorted(before.propertyNames()), sorted(after.propertyNames()), "same outputs captured");
        for (String k : before.propertyNames()) {
            assertEquals(json.writerWithDefaultPrettyPrinter().writeValueAsString(before.get(k)),
                    json.writerWithDefaultPrettyPrinter().writeValueAsString(withoutNewFields(after.get(k), before.get(k))), k);
        }
    }

    /**
     * Batch 22: dalawang bagong hiwa ng Account status (Waiting for email / your verification) at tatlong bagong
     * field ng To do. Sa mundong ito ay 0 sila; inaalis bago ikumpara (ang iba ay dapat kapareho pa rin). Ang Batch22EqualityTest ang sumusuri sa kanila.
     */
    JsonNode withoutBatch22Slices(JsonNode n) {
        if (n.isObject()) {
            ObjectNode o = json.createObjectNode();
            for (String name : n.propertyNames()) {
                JsonNode v = n.get(name);
                // Batch 22: bagong field ng To do (0 / walang laman sa mundong ito)
                if ((name.equals("waitingVerification") || name.equals("waitingStale")) && v.asLong() == 0) continue;
                if (name.equals("waitingStaleList") && v.isArray() && v.isEmpty()) continue;
                if (name.equals("accountStatus") && v.isArray()) {
                    ArrayNode a = json.createArrayNode();
                    for (JsonNode s : v) {
                        String key = s.path("key").asString();
                        if ((key.equals("VERIFY_EMAIL") || key.equals("AWAITING_APPROVAL")) && s.path("value").asDouble() == 0) continue;
                        a.add(s);
                    }
                    o.set(name, a);
                } else {
                    o.set(name, withoutBatch22Slices(v));
                }
            }
            return o;
        }
        if (n.isArray()) {
            ArrayNode a = json.createArrayNode();
            for (JsonNode x : n) a.add(withoutBatch22Slices(x));
            return a;
        }
        return n;
    }

    /** Mga bagong field ng Batch 21 lang ang puwedeng madagdag; ang iba ay dapat kapareho ng dati */
    // photoVersion: ang avatar sa review (null dito, walang photo ang mga student ng mundong ito)
    // gender, ojtSubjectCode: para sa filter ng Subject code at Sex at birth sa mga listahan (dagdag lang)
    static final Set<String> NEW_FIELDS = Set.of("appliesTo", "applicableCount", "classSize", "noGenderCount", "notRequired", "required",
            "photoVersion", "gender", "ojtSubjectCode");

    JsonNode withoutNewFields(JsonNode after, JsonNode before) {
        if (after == null || before == null) return after;
        if (after.isObject() && before.isObject()) {
            ObjectNode o = json.createObjectNode();
            for (String name : after.propertyNames()) {
                if (!before.has(name) && NEW_FIELDS.contains(name)) {
                    // Para sa "Everyone": walang N/A at lahat ay required
                    JsonNode v = after.get(name);
                    if (name.equals("appliesTo")) assertEquals("ALL", v.asString(), "appliesTo");
                    if (name.equals("notRequired")) assertEquals(0, v.size(), "notRequired must be empty");
                    if (name.equals("required")) assertTrue(v.asBoolean(), "required must be true");
                    if (name.equals("noGenderCount")) assertEquals(0, v.asInt(), "noGenderCount");
                    if (name.equals("photoVersion")) assertTrue(v.isNull(), "photoVersion must be null (no photos)");
                    continue;
                }
                o.set(name, withoutNewFields(after.get(name), before.get(name)));
            }
            return o;
        }
        if (after.isArray() && before.isArray()) {
            ArrayNode a = json.createArrayNode();
            for (int i = 0; i < after.size(); i++) a.add(withoutNewFields(after.get(i), i < before.size() ? before.get(i) : null));
            return a;
        }
        return after;
    }

    private static List<String> sorted(Collection<String> c) {
        List<String> l = new ArrayList<>(c);
        Collections.sort(l);
        return l;
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.controller.BulkController;
import com.iodev.practicum.controller.BulkController.BulkResult;
import com.iodev.practicum.controller.BulkController.BulkStatusRequest;
import com.iodev.practicum.controller.CoordinatorRequirementController;
import com.iodev.practicum.controller.CoordinatorTodoController;
import com.iodev.practicum.controller.RequirementFilesController;
import com.iodev.practicum.controller.RequirementManagementController;
import com.iodev.practicum.controller.StudentNotificationsController;
import com.iodev.practicum.controller.StudentWorkController;
import com.iodev.practicum.controller.TrackingController;
import com.iodev.practicum.dto.ReportDtos.ListData;
import com.iodev.practicum.dto.ReportDtos.ListStudent;
import com.iodev.practicum.dto.RequirementCreateRequest;
import com.iodev.practicum.dto.RequirementManagementDtos.AudiencePreview;
import com.iodev.practicum.dto.RequirementManagementDtos.DocumentItem;
import com.iodev.practicum.dto.RequirementManagementDtos.DocumentUpdateRequest;
import com.iodev.practicum.dto.SubmissionDtos.SubmissionsResponse;
import com.iodev.practicum.dto.TrackingResponse;
import com.iodev.practicum.dto.TrackingStatusRequest;
import com.iodev.practicum.model.*;
import com.iodev.practicum.repository.RequirementAudienceChangeRepository;
import com.iodev.practicum.service.Batch21EqualityTest.World;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.*;

import static com.iodev.practicum.service.Batch21EqualityTest.as;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 21: "Who needs this?" (Female only / Male only). Gawa-gawang datos lang (Batch21EqualityTest.build);
 * naka-rollback ang lahat.
 */
@SpringBootTest
@Transactional
class Batch21AudienceTest {

    @PersistenceContext EntityManager em;
    @Autowired RequirementManagementController management;
    @Autowired CoordinatorRequirementController create;
    @Autowired TrackingController tracking;
    @Autowired RequirementFilesController files;
    @Autowired CoordinatorTodoController todo;
    @Autowired BulkController bulk;
    @Autowired StudentWorkController studentWork;
    @Autowired StudentNotificationsController notifications;
    @Autowired StudentWorkService work;
    @Autowired StudentProgressService progress;
    @Autowired SubmissionTimeliness timeliness;
    @Autowired AnalyticsService analytics;
    @Autowired AnalyticsExportService export;
    @Autowired ReportSourceService reportSource;
    @Autowired RequirementAudienceChangeRepository changes;

    // ----- tulong -----

    Long id(World w, String label) {
        return w.ids.entrySet().stream().filter(e -> e.getValue().equals(label)).findFirst().orElseThrow().getKey();
    }

    Student student(World w, String label) {
        return em.find(Student.class, id(w, "STU_" + label));
    }

    Authentication coord(World w) {
        return as(w.c.getUser().getEmail());
    }

    void setAudience(World w, String req, String audience) {
        DocumentRequirement r = em.find(DocumentRequirement.class, id(w, "REQ_" + req));
        String due = r.getDueDate() == null ? null : r.getDueDate().toLocalDateTime().toLocalDate().toString();
        ResponseEntity<?> res = management.updateDocument(r.getId(),
                new DocumentUpdateRequest(r.getTitle(), r.getInstructions(), due, audience), coord(w));
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        em.flush();
        em.clear();
    }

    DocumentItem item(World w, String type, String req) {
        @SuppressWarnings("unchecked")
        List<DocumentItem> items = (List<DocumentItem>) management.documents(w.sem.getId(), type, false, coord(w)).getBody();
        return items.stream().filter(i -> i.id().equals(id(w, "REQ_" + req))).findFirst().orElseThrow();
    }

    boolean sees(World w, String student, String req) {
        return work.rows(student(w, student)).stream()
                .anyMatch(r -> StudentWorkService.REQUIREMENT.equals(r.scope()) && r.id().equals(id(w, "REQ_" + req)));
    }

    // ----- mga test -----

    @Test
    void javaRuleAndSqlRuleAgreeForEveryValue() {
        List<String> audiences = Arrays.asList("ALL", "FEMALE", "MALE", null, "", "other");
        List<String> genders = Arrays.asList("Female", "female", "F", " f ", "Male", "MALE", "m", "", null, "Other");
        for (String a : audiences) {
            for (String g : genders) {
                DocumentRequirement r = new DocumentRequirement();
                r.setAppliesTo(a);
                Student s = new Student();
                s.setGender(g);
                boolean java = RequirementAudience.appliesTo(r, s);
                Number sql = (Number) em.createNativeQuery("SELECT CASE WHEN " + RequirementAudience.sqlApplies("r", "s")
                                + " THEN 1 ELSE 0 END FROM (SELECT CAST(:a AS CHAR) applies_to) r, (SELECT CAST(:g AS CHAR) gender) s")
                        .setParameter("a", a).setParameter("g", g).getSingleResult();
                assertEquals(java, sql.intValue() == 1, a + " / " + g);
            }
        }
        DocumentRequirement female = new DocumentRequirement();
        female.setAppliesTo("FEMALE");
        Student none = new Student();
        none.setGender("");
        assertFalse(RequirementAudience.appliesTo(female, none), "no gender: only Everyone");
        assertTrue(RequirementAudience.appliesTo(new DocumentRequirement(), none), "Everyone is for everyone");
        assertEquals("ALL", new DocumentRequirement().getAppliesTo(), "new requirements default to Everyone");
        assertEquals("Female only", RequirementAudience.label("FEMALE"));
        assertNull(RequirementAudience.parse("both"));
        assertEquals("ALL", RequirementAudience.parse(null));
    }

    @Test
    void femaleOnlyIsHiddenFromMalesAndEveryStudentEndpointAnswers404() {
        World w = Batch21EqualityTest.build(em);
        setAudience(w, "I1", "FEMALE");
        Long i1 = id(w, "REQ_I1");

        assertTrue(sees(w, "F1", "I1"));
        assertTrue(sees(w, "F3", "I1"));
        assertFalse(sees(w, "M1", "I1"));
        assertFalse(sees(w, "M3", "I1"));
        assertTrue(sees(w, "M1", "I2"), "Everyone requirements are unchanged");

        Authentication m1 = as(student(w, "M1").getEmail());
        assertEquals(404, studentWork.detail("requirement", i1, m1).getStatusCode().value());
        assertEquals(404, studentWork.turnIn("requirement", i1, null, m1).getStatusCode().value());
        assertEquals(200, studentWork.detail("requirement", i1, as(student(w, "F1").getEmail())).getStatusCode().value());

        // Walang "New requirement" na abiso para sa hindi kailangan
        String m1Feed = String.valueOf(notifications.list(m1).getBody());
        assertFalse(m1Feed.contains("B21 Demo I1"), m1Feed);
        assertTrue(m1Feed.contains("B21 Demo I2"));
        assertTrue(String.valueOf(notifications.list(as(student(w, "F1").getEmail())).getBody()).contains("B21 Demo I1"));
    }

    @Test
    void countsUseOnlyTheStudentsItAppliesTo() throws Exception {
        World w = Batch21EqualityTest.build(em);
        Long i1 = id(w, "REQ_I1");
        long todoBefore = forChecking(w);
        setAudience(w, "I1", "FEMALE");

        // Requirements page: F1..F4 (FX ay archived) = 4; checked F1, F3; invalid F2; M1 (For Checking) ay hindi kasama
        DocumentItem it = item(w, "initial", "I1");
        assertEquals("FEMALE", it.appliesTo());
        assertEquals(4, it.applicableCount());
        assertEquals(7, it.classSize());
        assertEquals(4, it.stats().total());
        assertEquals(2, it.stats().checked());
        assertEquals(0, it.stats().forChecking());
        assertEquals(1, it.stats().invalid());
        assertEquals("ALL", item(w, "initial", "I2").appliesTo());
        assertEquals(7, item(w, "initial", "I2").stats().total());

        // To-do: ang For Checking ni M1 sa I1 ay hindi na to-do
        assertEquals(todoBefore - 1, forChecking(w));

        // Analytics: inaasahan 4, kulang 1 (F4)
        var scope = analytics.scope(w.c.getId(), "semester", null, w.sem.getId(), null, null);
        var row = analytics.requirementCounts(scope).stream().filter(r -> r.id() == i1).findFirst().orElseThrow();
        assertEquals(4, row.expected());
        assertEquals(2, row.checked());
        assertEquals(0, row.forChecking());
        assertEquals(1, row.invalid());
        assertEquals(1, row.missing());

        // Dashboard on time / late / missing: 4 student lang
        List<Student> students = em.createQuery("select s from Student s where s.semester.id = :s and s.isArchived = false",
                Student.class).setParameter("s", w.sem.getId()).getResultList();
        var t = timeliness.items(w.c.getId(), w.sem.getId(), students).stream()
                .filter(x -> SubmissionTimeliness.REQUIREMENT.equals(x.kind()) && x.refId().equals(i1)).findFirst().orElseThrow();
        assertEquals(4, t.onTime() + t.late() + t.missing() + t.notYetDue());

        // Progress ng lalaki: 2 initial requirement na lang (I2, I3)
        Student m1 = student(w, "M1");
        var snap = progress.load(w.c.getId(), w.sem.getId(), List.of(m1));
        assertEquals(2, progress.requirementCategory(m1, "initial", snap, false).total());
        Student f1 = student(w, "F1");
        assertEquals(3, progress.requirementCategory(f1, "initial", progress.load(w.c.getId(), w.sem.getId(), List.of(f1)), false).total());

        // Tracking: N/A para sa mga lalaki; ang lumang status map ay hindi nagbago
        TrackingResponse tr = (TrackingResponse) tracking.getTracking(w.sem.getId(), "initial", coord(w)).getBody();
        assertEquals("FEMALE", tr.requirements().stream().filter(c -> c.id().equals(i1)).findFirst().orElseThrow().appliesTo());
        for (TrackingResponse.StudentRow r : tr.students()) {
            boolean male = r.firstname().startsWith("Demo M");
            assertEquals(male, r.notRequired().contains(i1), r.firstname());
            assertNotNull(r.statuses().get(i1));
        }

        // Submissions page: required = false para sa mga lalaki
        SubmissionsResponse sr = (SubmissionsResponse) files.submissions(i1, coord(w)).getBody();
        assertEquals("FEMALE", sr.appliesTo());
        sr.students().forEach(s -> assertEquals(!s.firstname().startsWith("Demo M"), s.required(), s.firstname()));

        // Reports: N/A ang hindi kailangan
        ListData lists = reportSource.lists(em.find(Coordinator.class, w.c.getId()), w.sem.getId());
        for (ListStudent s : lists.students()) {
            boolean male = s.id().equals(id(w, "STU_M1")) || s.id().equals(id(w, "STU_M2")) || s.id().equals(id(w, "STU_M3"));
            assertEquals(male, s.notRequired().contains(i1));
        }
        assertEquals("FEMALE", lists.requirements().stream().filter(r -> r.id().equals(i1)).findFirst().orElseThrow().appliesTo());

        // Export: M1 at M3 ay may naiwang file -> "Not required for this student"; M2 (walang file) ay wala
        List<List<String>> sheet = exportRows(w);
        List<List<String>> i1Rows = sheet.stream().filter(r -> r.size() > 7 && "B21 Demo I1".equals(r.get(4))).toList();
        assertEquals(6, i1Rows.size(), i1Rows.toString());
        assertEquals(2, i1Rows.stream().filter(r -> r.get(7).equals("Not required for this student")).count());
        assertTrue(i1Rows.stream().noneMatch(r -> r.get(1).contains("-M2-")));
        assertTrue(i1Rows.stream().noneMatch(r -> r.get(7).equals("Not required for this student") && !r.get(10).isEmpty()));
    }

    @Test
    void statusChangesForStudentsItDoesNotApplyToAreRefused() {
        World w = Batch21EqualityTest.build(em);
        setAudience(w, "I1", "FEMALE");
        Long i1 = id(w, "REQ_I1");
        TrackingStatusRequest req = new TrackingStatusRequest();
        req.setStudentId(id(w, "STU_M1"));
        req.setRequirementId(i1);
        req.setStatus("CHECKED");
        ResponseEntity<?> res = tracking.updateStatus(req, coord(w));
        assertEquals(409, res.getStatusCode().value());
        assertEquals("Not required for this student.", res.getBody());

        req.setStudentId(id(w, "STU_F2"));
        assertEquals(200, tracking.updateStatus(req, coord(w)).getStatusCode().value());

        // Bulk: nilalaktawan ang hindi kailangan
        BulkResult r = (BulkResult) bulk.status(new BulkStatusRequest(
                List.of(id(w, "STU_M1"), id(w, "STU_F4")), List.of(i1), "CHECKED"), coord(w)).getBody();
        assertEquals(1, r.updated());
        assertEquals(1, r.skipped());
        assertTrue(r.reasons().toString().contains("don't need this requirement"), r.reasons().toString());
        em.flush();
        em.clear();
        String m1Status = (String) em.createNativeQuery("select status from document_requirement_attachments "
                + "where student_id = :s and document_requirement_id = :r").setParameter("s", id(w, "STU_M1"))
                .setParameter("r", i1).getSingleResult();
        assertEquals("For Checking", m1Status, "unchanged");
    }

    @Test
    void changingTheOptionShowsTheEffectLogsItAndDeletesNothing() {
        World w = Batch21EqualityTest.build(em);
        Long i1 = id(w, "REQ_I1");
        long attachments = countAttachments(i1);
        long uploads = countFiles(i1);

        AudiencePreview p = (AudiencePreview) management.audiencePreview(i1, "FEMALE", coord(w)).getBody();
        assertEquals(new AudiencePreview("FEMALE", 4, 7, 0, 3, 0, 2), p);
        assertEquals(400, management.audiencePreview(i1, "BOTH", coord(w)).getStatusCode().value());

        setAudience(w, "I1", "FEMALE");
        var log = changes.findByRequirementIdOrderByIdAsc(i1);
        assertEquals(1, log.size());
        assertEquals("ALL", log.get(0).getOldValue());
        assertEquals("FEMALE", log.get(0).getNewValue());
        assertEquals(3, log.get(0).getAffectedStudents());
        assertEquals(2, log.get(0).getFilesKept());
        assertEquals(attachments, countAttachments(i1));
        assertEquals(uploads, countFiles(i1));

        // Edit na walang appliesTo (lumang app) ay hindi nagre-reset
        DocumentRequirement r = em.find(DocumentRequirement.class, i1);
        management.updateDocument(i1, new DocumentUpdateRequest("B21 Demo I1 renamed", r.getInstructions(), null), coord(w));
        em.flush();
        em.clear();
        assertEquals("FEMALE", em.find(DocumentRequirement.class, i1).getAppliesTo());
        assertEquals(1, changes.findByRequirementIdOrderByIdAsc(i1).size(), "no change, no log");

        // Pabalik sa Everyone: 3 ang muling kakailanganin
        AudiencePreview back = (AudiencePreview) management.audiencePreview(i1, "ALL", coord(w)).getBody();
        assertEquals(3, back.gaining());
        assertEquals(0, back.losing());
        setAudience(w, "I1", "ALL");
        assertTrue(sees(w, "M1", "I1"));
        assertEquals(2, changes.findByRequirementIdOrderByIdAsc(i1).size());

        // Bawal ang maling halaga
        r = em.find(DocumentRequirement.class, i1);
        assertEquals(400, management.updateDocument(i1, new DocumentUpdateRequest(r.getTitle(), null, null, "BOTH"),
                coord(w)).getStatusCode().value());
    }

    @Test
    void genderChangedAfterUploadKeepsTheFilesAndCountsFollowTheCurrentGender() {
        World w = Batch21EqualityTest.build(em);
        Long i1 = id(w, "REQ_I1");
        setAudience(w, "I1", "FEMALE");
        assertEquals(2, item(w, "initial", "I1").stats().checked());

        em.createNativeQuery("update students set gender = 'Male' where id = :id").setParameter("id", id(w, "STU_F3")).executeUpdate();
        em.clear();
        assertFalse(sees(w, "F3", "I1"));
        assertEquals(1, item(w, "initial", "I1").stats().checked());
        assertEquals(3, item(w, "initial", "I1").stats().total());
        assertEquals(1L, countFilesOf(i1, id(w, "STU_F3")), "file kept");
        SubmissionsResponse sr = (SubmissionsResponse) files.submissions(i1, coord(w)).getBody();
        var f3 = sr.students().stream().filter(s -> s.studentId().equals(id(w, "STU_F3"))).findFirst().orElseThrow();
        assertFalse(f3.required());
        assertEquals("CHECKED", f3.status());
        assertEquals(1, f3.files().size(), "files stay visible to the coordinator");

        em.createNativeQuery("update students set gender = 'Female' where id = :id").setParameter("id", id(w, "STU_F3")).executeUpdate();
        em.clear();
        assertTrue(sees(w, "F3", "I1"));
        assertEquals(2, item(w, "initial", "I1").stats().checked());
    }

    @Test
    void studentWithoutGenderGetsOnlyEveryoneRequirements() {
        World w = Batch21EqualityTest.build(em);
        em.createNativeQuery("update students set gender = '' where id = :id").setParameter("id", id(w, "STU_F2")).executeUpdate();
        em.clear();
        setAudience(w, "I1", "FEMALE");
        setAudience(w, "I2", "MALE");
        assertFalse(sees(w, "F2", "I1"));
        assertFalse(sees(w, "F2", "I2"));
        assertTrue(sees(w, "F2", "I3"));
        assertEquals(1, item(w, "initial", "I1").noGenderCount());
        assertEquals(0, item(w, "initial", "I3").noGenderCount(), "not shown for Everyone");
    }

    @Test
    void postDeploymentAndFemaleOnlyBothApply() {
        World w = Batch21EqualityTest.build(em);
        setAudience(w, "Q1", "FEMALE");
        assertFalse(sees(w, "F2", "Q1"), "female, not deployed");
        assertTrue(sees(w, "F3", "Q1"), "female, deployed");
        assertFalse(sees(w, "M1", "Q1"), "male, deployed");
        // F3 at F4 lang (deployed/completed na babae)
        var scope = analytics.scope(w.c.getId(), "semester", null, w.sem.getId(), null, null);
        Long q1 = id(w, "REQ_Q1");
        assertEquals(2, analytics.requirementCounts(scope).stream().filter(r -> r.id() == q1).findFirst().orElseThrow().expected());
    }

    @Test
    void creatingRequiresNoChoiceAndRejectsUnknownValues() {
        World w = Batch21EqualityTest.build(em);
        RequirementCreateRequest req = new RequirementCreateRequest();
        req.setSemesterId(w.sem.getId());
        req.setType("initial");
        req.setTitle("B21 Demo New");
        assertEquals(200, create.create(req, coord(w)).getStatusCode().value());
        TrackingResponse.RequirementColumn col = (TrackingResponse.RequirementColumn) create.create(withTitle(req, "B21 Demo New 2", "MALE"),
                coord(w)).getBody();
        assertEquals("MALE", col.appliesTo());
        em.flush();
        em.clear();
        String saved = (String) em.createNativeQuery("select applies_to from document_requirements where title = 'B21 Demo New' "
                + "and semester_id = :s").setParameter("s", w.sem.getId()).getSingleResult();
        assertEquals("ALL", saved);
        assertEquals(400, create.create(withTitle(req, "B21 Demo New 3", "Both"), coord(w)).getStatusCode().value());
    }

    private static RequirementCreateRequest withTitle(RequirementCreateRequest base, String title, String audience) {
        RequirementCreateRequest r = new RequirementCreateRequest();
        r.setSemesterId(base.getSemesterId());
        r.setType(base.getType());
        r.setTitle(title);
        r.setAppliesTo(audience);
        return r;
    }

    private long forChecking(World w) {
        return ((CoordinatorTodoController.Todo) todo.todo(w.sem.getId(), coord(w)).getBody()).forChecking();
    }

    private long countAttachments(Long req) {
        return ((Number) em.createNativeQuery("select count(*) from document_requirement_attachments where document_requirement_id = :r")
                .setParameter("r", req).getSingleResult()).longValue();
    }

    private long countFiles(Long req) {
        return ((Number) em.createNativeQuery("select count(*) from submission_files where scope = 'requirement' and ref_id = :r")
                .setParameter("r", req).getSingleResult()).longValue();
    }

    private long countFilesOf(Long req, Long student) {
        return ((Number) em.createNativeQuery("select count(*) from submission_files where scope = 'requirement' and ref_id = :r "
                + "and student_id = :s").setParameter("r", req).setParameter("s", student).getSingleResult()).longValue();
    }

    private List<List<String>> exportRows(World w) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        export.writeWorkbook(analytics.scope(w.c.getId(), "semester", null, w.sem.getId(), null, null), "Coordinator b21", bytes);
        List<List<String>> rows = new ArrayList<>();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray()))) {
            DataFormatter f = new DataFormatter();
            for (Row r : wb.getSheet("Requirements")) {
                List<String> cells = new ArrayList<>();
                for (int i = 0; i < r.getLastCellNum(); i++) {
                    Cell c = r.getCell(i);
                    cells.add(c == null ? "" : f.formatCellValue(c));
                }
                rows.add(cells);
            }
        }
        return rows;
    }
}

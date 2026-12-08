package com.iodev.practicum.service;

import com.iodev.practicum.model.DocumentRequirement;
import com.iodev.practicum.model.MonthlyDtr;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.DocumentRequirementAttachmentRepository;
import com.iodev.practicum.repository.SignedDtrRepository;
import com.iodev.practicum.repository.SubmissionFileRepository;
import com.iodev.practicum.service.StudentProgressService.Snapshot;
import com.iodev.practicum.util.EvaluationAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Iisang kahulugan ng on time / late / missing / hindi pa due, para sa Dashboard at Analytics (parehong bilang).
 * Bawat student at bawat requirement o buwan ng DTR. Ang "late" ay batay sa UNANG pag-turn in (Batch 30,
 * submission_events) kumpara sa due date; kapag wala pa nito (naipasa bago ang Batch 30), ang pinakahuling upload. Ang walang due date ay on time kapag naipasa na. Ang Post
 * requirements at DTR ay binibilang lang sa Deployed o Completed (hindi pa nila ito makikita bago noon).
 */
@Service
public class SubmissionTimeliness {

    public static final String REQUIREMENT = "requirement";
    public static final String DTR = "dtr";

    /** Isang requirement o buwan ng DTR: bilang ng on time, late, missing, hindi pa due */
    public record Item(String kind, Long refId, String title, Long semesterId, int onTime, int late, int missing,
                       int notYetDue) {}

    /** Status at huling pagbabago ng isang (student, requirement/buwan) */
    private record Cell(String status, Timestamp updatedAt) {}

    @Autowired private StudentProgressService progress;
    @Autowired private DocumentRequirementAttachmentRepository attachmentRepository;
    @Autowired private SignedDtrRepository signedDtrRepository;
    @Autowired private SubmissionFileRepository submissionFileRepository;
    @Autowired private com.iodev.practicum.repository.SubmissionEventRepository events;

    /** Para sa isang semester; kinukuha nito mismo ang snapshot at mga upload */
    public List<Item> items(Long coordinatorId, Long semesterId, List<Student> students) {
        if (students.isEmpty()) return List.of();
        Snapshot snap = progress.load(coordinatorId, semesterId, students);
        return items(semesterId, students, snap, lastUploads(students), LocalDateTime.now());
    }

    /** Pinakahuling upload bawat "studentId-scope-refId" */
    public Map<String, Timestamp> lastUploads(List<Student> students) {
        Map<String, Timestamp> out = new HashMap<>();
        if (students.isEmpty()) return out;
        for (Object[] row : submissionFileRepository.lastUploads(students.stream().map(Student::getId).toList())) {
            out.put(id(row[0]) + "-" + row[1] + "-" + id(row[2]), (Timestamp) row[3]);
        }
        return out;
    }

    /** Ang Dashboard ay may sarili nang snapshot at mga upload; dito ang mismong pagbibilang */
    public List<Item> items(Long semesterId, List<Student> students, Snapshot snap, Map<String, Timestamp> slotUpload,
                            LocalDateTime now) {
        List<DocumentRequirement> requirements = new ArrayList<>();
        for (String type : StudentProgressService.REQ_TYPES) requirements.addAll(snap.reqs().getOrDefault(type, List.of()));
        List<MonthlyDtr> dtrs = snap.dtrs();
        Map<String, Cell> reqCells = cells(requirements.isEmpty() || students.isEmpty() ? List.of()
                : attachmentRepository.findTimeline(requirements.stream().map(DocumentRequirement::getId).toList()));
        Map<String, Cell> dtrCells = cells(dtrs.isEmpty() || students.isEmpty() ? List.of()
                : signedDtrRepository.findTimeline(dtrs.stream().map(MonthlyDtr::getId).toList()));
        Timestamp nowTs = Timestamp.valueOf(now);
        // Batch 30: ang unang pag-turn in ang batayan ng late (hindi ang muling pagpasa)
        Map<String, Timestamp> first = new HashMap<>();
        if (!students.isEmpty()) {
            if (!requirements.isEmpty()) firstTurnIns(first, StudentWorkService.REQUIREMENT,
                    requirements.stream().map(DocumentRequirement::getId).toList());
            if (!dtrs.isEmpty()) firstTurnIns(first, StudentWorkService.DTR, dtrs.stream().map(MonthlyDtr::getId).toList());
        }

        Map<Long, int[]> reqCounts = new HashMap<>();
        Map<Long, int[]> dtrCounts = new HashMap<>();
        for (Student s : students) {
            String st = s.getStatus() == null ? "" : s.getStatus().trim();
            boolean deployed = "Deployed".equalsIgnoreCase(st) || "Completed".equalsIgnoreCase(st);
            for (DocumentRequirement r : requirements) {
                if ("post".equalsIgnoreCase(r.getType()) && !deployed) continue;
                if (EvaluationAccess.isClosed(s, r)) continue;
                if (!RequirementAudience.appliesTo(r, s)) continue;
                Cell cell = reqCells.get(s.getId() + "-" + r.getId());
                String key = s.getId() + "-" + StudentWorkService.REQUIREMENT + "-" + r.getId();
                int k = classify(cell, first.get(key), slotUpload.get(key), r.getDueDate(), nowTs);
                reqCounts.computeIfAbsent(r.getId(), x -> new int[4])[k]++;
            }
            if (!deployed) continue;
            for (MonthlyDtr d : dtrs) {
                Cell cell = dtrCells.get(s.getId() + "-" + d.getId());
                String key = s.getId() + "-" + StudentWorkService.DTR + "-" + d.getId();
                int k = classify(cell, first.get(key), slotUpload.get(key), d.getDueDate(), nowTs);
                dtrCounts.computeIfAbsent(d.getId(), x -> new int[4])[k]++;
            }
        }

        List<Item> out = new ArrayList<>();
        for (DocumentRequirement r : requirements) {
            int[] c = reqCounts.getOrDefault(r.getId(), new int[4]);
            out.add(new Item(REQUIREMENT, r.getId(), r.getTitle(), semesterId, c[0], c[1], c[2], c[3]));
        }
        for (MonthlyDtr d : dtrs) {
            int[] c = dtrCounts.getOrDefault(d.getId(), new int[4]);
            out.add(new Item(DTR, d.getId(), "DTR " + d.getMonth(), semesterId, c[0], c[1], c[2], c[3]));
        }
        return out;
    }

    /** 0 = on time, 1 = late, 2 = missing, 3 = hindi pa due */
    static int classify(Cell cell, Timestamp firstTurnIn, Timestamp lastUpload, Timestamp due, Timestamp now) {
        String st = cell == null ? "ASSIGNED" : cell.status();
        boolean turnedIn = st.equals("CHECKED") || st.equals("FOR_CHECKING");
        if (turnedIn) {
            if (due == null) return 0;
            Timestamp at = firstTurnIn != null ? firstTurnIn : lastUpload != null ? lastUpload : cell.updatedAt();
            return at != null && at.after(due) ? 1 : 0;
        }
        return due != null && due.before(now) ? 2 : 3;
    }

    private void firstTurnIns(Map<String, Timestamp> out, String scope, List<Long> refIds) {
        for (Object[] row : events.firstTurnIns(scope, refIds)) {
            out.put(id(row[0]) + "-" + scope + "-" + id(row[1]), (Timestamp) row[2]);
        }
    }

    /** Ang oras na ginagamit para sa late bago ang Batch 30 (pinakahuling upload, o ang huling pagbabago) */
    public static Timestamp legacyTurnInTime(Timestamp lastUpload, Timestamp updatedAt) {
        return lastUpload != null ? lastUpload : updatedAt;
    }

    private static Map<String, Cell> cells(List<Object[]> rows) {
        Map<String, Cell> out = new HashMap<>();
        for (Object[] row : rows) {
            Cell next = new Cell(StudentProgressService.normalize((String) row[2]), (Timestamp) row[3]);
            out.merge(id(row[0]) + "-" + id(row[1]), next, (a, b) -> {
                String st = StudentProgressService.strongest(a.status(), b.status());
                return new Cell(st, later(a.updatedAt(), b.updatedAt()));
            });
        }
        return out;
    }

    private static Timestamp later(Timestamp a, Timestamp b) {
        if (a == null) return b;
        if (b == null) return a;
        return a.after(b) ? a : b;
    }

    private static long id(Object o) {
        return ((Number) o).longValue();
    }
}

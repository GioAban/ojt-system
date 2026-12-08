package com.iodev.practicum.controller;

import com.iodev.practicum.dto.StudentProfileDtos.CommentItem;
import com.iodev.practicum.dto.StudentProfileDtos.CommentRequest;
import com.iodev.practicum.dto.StudentProfileDtos.LinkRequest;
import com.iodev.practicum.dto.StudentProfileDtos.SubmissionItem;
import com.iodev.practicum.dto.StudentProfileDtos.TurnInRequest;
import com.iodev.practicum.dto.StudentProfileDtos.WorkDetail;
import com.iodev.practicum.dto.SubmissionDtos.MaterialDto;
import com.iodev.practicum.model.RequirementMaterial;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.DocumentRequirementAttachment;
import com.iodev.practicum.model.MessageFileType;
import com.iodev.practicum.model.MessageSenderType;
import com.iodev.practicum.model.PrivateDocumentMessage;
import com.iodev.practicum.model.SignedDtr;
import com.iodev.practicum.model.SignedWeeklyReport;
import com.iodev.practicum.model.SubmissionFile;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.DocumentRequirementAttachmentRepository;
import com.iodev.practicum.repository.PrivateDocumentMessageRepository;
import com.iodev.practicum.repository.RequirementMaterialRepository;
import com.iodev.practicum.repository.SignedDtrRepository;
import com.iodev.practicum.repository.SignedWeeklyReportRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.SubmissionFileRepository;
import com.iodev.practicum.service.EvaluationFormService;
import com.iodev.practicum.service.RequirementStorage;
import com.iodev.practicum.service.CoordinatorNotifier;
import com.iodev.practicum.service.StudentWorkService;
import com.iodev.practicum.service.StudentWorkService.Row;
import com.iodev.practicum.service.StudentWorkService.Slot;
import com.iodev.practicum.storage.FileStorageService;
import com.iodev.practicum.util.EvaluationAccess;
import com.iodev.practicum.util.SubmissionStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import com.iodev.practicum.service.StudentFeatures;
import com.iodev.practicum.service.SubmissionTimeliness;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Ang pahina ng isang gawain para sa student: requirement, weekly report o DTR.
 * Instructions, template, mga file/link, Turn in, Unsubmit at private comments.
 * Kapag Checked na, naka-lock na ito.
 */
@RestController
@RequestMapping("/api/student/work/{scope}/{refId}")
public class StudentWorkController {

    private static final long MAX_BYTES = 25L * 1024 * 1024;
    private static final int MAX_ITEMS = 10;
    private static final BigDecimal MAX_HOURS = new BigDecimal("744");

    @Autowired private StudentManagementRepository studentManagementRepository;
    @Autowired private StudentWorkService work;
    @Autowired private SubmissionFileRepository fileRepository;
    @Autowired private PrivateDocumentMessageRepository messageRepository;
    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private DocumentRequirementAttachmentRepository attachmentRepository;
    @Autowired private SignedWeeklyReportRepository signedWeeklyRepository;
    @Autowired private SignedDtrRepository signedDtrRepository;
    @Autowired private RequirementStorage storage;
    @Autowired private CoordinatorNotifier coordinatorNotifier;
    @Autowired private RequirementMaterialRepository materialRepository;
    @Autowired private FileStorageService fileStorage;
    @Autowired private EvaluationFormService evaluationForms;
    @Autowired private com.iodev.practicum.service.SubmissionFileAccess fileAccess;
    @Autowired private com.iodev.practicum.service.PeriodMaterialService periodMaterials;
    @Autowired private com.iodev.practicum.service.SubmissionHistory history;
    @Autowired private com.iodev.practicum.service.StatusSwap statusSwap;
    @Autowired private com.iodev.practicum.service.RenderedHours renderedHours;
    @PersistenceContext private EntityManager entityManager;

    @GetMapping
    @Transactional
    public ResponseEntity<?> detail(@PathVariable String scope, @PathVariable Long refId, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        Row row = work.find(s, scope, refId);
        if (row == null) return ResponseEntity.status(404).body("Not found.");
        return ResponseEntity.ok(build(s, work.slot(s, row, false)));
    }

    @PostMapping("/files")
    @Transactional
    public ResponseEntity<?> upload(@PathVariable String scope, @PathVariable Long refId,
                                    @RequestParam("file") MultipartFile file, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        Row row = work.find(s, scope, refId);
        if (row == null) return ResponseEntity.status(404).body("Not found.");
        if (!storage.configured()) return ResponseEntity.status(503).body("File uploads aren't set up yet.");
        if (file == null || file.isEmpty()) return ResponseEntity.badRequest().body("Choose a file first.");
        if (file.getSize() > MAX_BYTES) return ResponseEntity.badRequest().body("That file is too big. The limit is 25 MB.");

        Slot slot = work.slot(s, row, false);
        ResponseEntity<?> blocked = editBlock(slot, StudentFeatures.of(s).unsubmit());
        if (blocked != null) return blocked;
        if (count(s, scope, refId) >= MAX_ITEMS) {
            return ResponseEntity.badRequest().body("You can add up to " + MAX_ITEMS + " items.");
        }
        if (row.systemKey() != null && !EvaluationFormService.isSignedCopyName(file.getOriginalFilename())) {
            return ResponseEntity.badRequest().body("Upload the signed copy as an image or PDF.");
        }

        String original = cleanName(file.getOriginalFilename());
        String key = "submissions/" + s.getId() + "/" + scope + "-" + refId + "/" + UUID.randomUUID() + "-" + original;
        try {
            storage.put(key, file.getInputStream(), file.getSize(), file.getContentType());
        } catch (IOException | RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(getClass()).error("Upload failed", e);
            return ResponseEntity.status(502).body("The upload failed. Please try again.");
        }

        slot = work.slot(s, row, true);
        SubmissionFile f = new SubmissionFile();
        f.setStudentId(s.getId());
        f.setScope(scope);
        f.setRefId(refId);
        f.setKind("FILE");
        f.setName(original);
        f.setPath(key);
        f.setSizeBytes(file.getSize());
        fileRepository.save(f);
        syncFilePath(s, scope, refId, slot);
        return ResponseEntity.ok(build(s, slot));
    }

    @PostMapping("/links")
    @Transactional
    public ResponseEntity<?> addLink(@PathVariable String scope, @PathVariable Long refId,
                                     @RequestBody LinkRequest body, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        Row row = work.find(s, scope, refId);
        if (row == null) return ResponseEntity.status(404).body("Not found.");

        String url = body == null || body.url() == null ? "" : body.url().trim();
        if (!url.matches("(?i)^https?://.+") || url.length() > 900) {
            return ResponseEntity.badRequest().body("Enter a valid link that starts with http:// or https://");
        }
        try { URI.create(url); } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body("That link doesn't look right.");
        }

        Slot slot = work.slot(s, row, false);
        ResponseEntity<?> blocked = editBlock(slot, StudentFeatures.of(s).unsubmit());
        if (blocked != null) return blocked;
        if (row.systemKey() != null) {
            return ResponseEntity.badRequest().body("Upload the signed copy as an image or PDF instead of a link.");
        }
        if (count(s, scope, refId) >= MAX_ITEMS) {
            return ResponseEntity.badRequest().body("You can add up to " + MAX_ITEMS + " items.");
        }

        slot = work.slot(s, row, true);
        String name = body.name() == null || body.name().isBlank() ? hostOf(url) : body.name().trim();
        SubmissionFile f = new SubmissionFile();
        f.setStudentId(s.getId());
        f.setScope(scope);
        f.setRefId(refId);
        f.setKind("LINK");
        f.setName(name.length() > 200 ? name.substring(0, 200) : name);
        f.setPath(url);
        fileRepository.save(f);
        syncFilePath(s, scope, refId, slot);
        return ResponseEntity.ok(build(s, slot));
    }

    @DeleteMapping("/items/{itemId}")
    @Transactional
    public ResponseEntity<?> removeItem(@PathVariable String scope, @PathVariable Long refId,
                                        @PathVariable Long itemId, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        Row row = work.find(s, scope, refId);
        if (row == null) return ResponseEntity.status(404).body("Not found.");

        Slot slot = work.slot(s, row, false);
        ResponseEntity<?> blocked = editBlock(slot, StudentFeatures.of(s).unsubmit());
        if (blocked != null) return blocked;

        SubmissionFile f = fileRepository.findById(itemId).orElse(null);
        if (f == null || !f.getStudentId().equals(s.getId()) || !f.getScope().equals(scope) || !f.getRefId().equals(refId)) {
            return ResponseEntity.status(404).body("Item not found.");
        }
        if ("FILE".equals(f.getKind())) {
            try { storage.delete(f.getPath()); } catch (RuntimeException ignored) { /* hindi kritikal */ }
        }
        fileRepository.delete(f);
        fileRepository.flush();
        syncFilePath(s, scope, refId, slot);
        return ResponseEntity.ok(build(s, slot));
    }

    @PostMapping("/turn-in")
    @Transactional
    public ResponseEntity<?> turnIn(@PathVariable String scope, @PathVariable Long refId,
                                    @RequestBody(required = false) TurnInRequest body, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        Row row = work.find(s, scope, refId);
        if (row == null) return ResponseEntity.status(404).body("Not found.");

        Slot slot = work.slot(s, row, false);
        ResponseEntity<?> blocked = editBlock(slot, StudentFeatures.of(s).unsubmit());
        if (blocked != null) return blocked;
        if (row.systemKey() != null) {
            String problem = evaluationForms.turnInProblem(evaluationForms.evaluationFor(refId), s, refId);
            if (problem != null) return ResponseEntity.badRequest().body(problem);
        } else if (count(s, scope, refId) == 0) {
            return ResponseEntity.badRequest().body("Add a file or a link before turning in.");
        }

        if (StudentWorkService.DTR.equals(scope)) {
            BigDecimal hours = body == null ? null : body.hours();
            if (hours == null || hours.signum() < 0 || hours.compareTo(MAX_HOURS) > 0) {
                return ResponseEntity.badRequest().body("Enter the hours you rendered this month (0 to 744).");
            }
            slot.setHours(hours);
        }
        String before = slot.statusKey();
        slot.setStatus(SubmissionStatus.FOR_CHECKING);
        slot.save();
        // Batch 30: kasaysayan (Turned in / Resubmitted)
        history.turnedIn(s, scope, refId, before);
        // Evaluation: itala ang criteria na ginamit, para hindi magbago kahit baguhin pa ng coordinator
        if (row.systemKey() != null) evaluationForms.freeze(evaluationForms.evaluationFor(refId), s);

        String detail = StudentWorkService.DTR.equals(scope) && slot.hours() != null
                ? slot.hours().stripTrailingZeros().toPlainString() + " hours reported"
                : count(s, scope, refId) + (count(s, scope, refId) == 1 ? " attachment" : " attachments");
        coordinatorNotifier.fromStudent(s, "turned_in",
                fullName(s) + " turned in " + (row.systemKey() != null ? "the " : "") + row.title(), detail,
                CoordinatorNotifier.workLink(scope, refId, s.getId()));
        return ResponseEntity.ok(build(s, slot));
    }

    @PostMapping("/unsubmit")
    @Transactional
    public ResponseEntity<?> unsubmit(@PathVariable String scope, @PathVariable Long refId, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        Row row = work.find(s, scope, refId);
        if (row == null) return ResponseEntity.status(404).body("Not found.");

        Slot slot = work.slot(s, row, false);
        String key = slot.statusKey();
        boolean wasChecked = "CHECKED".equals(key);
        // Batch 30 (Q10): ang Checked na hindi na maipapasa ulit (sarado ang evaluation) ay hindi binabawi
        if (row.closed()) {
            return ResponseEntity.status(409).body(wasChecked ? StudentWorkService.CLOSED_CHECKED_MESSAGE
                    : EvaluationAccess.CLOSED_MESSAGE);
        }
        if (!wasChecked && !"FOR_CHECKING".equals(key)) {
            return ResponseEntity.badRequest().body("This isn't turned in.");
        }
        // Batch 30: ang setting ng coordinator ("Don't allow students to unsubmit"), sinusuri sa server
        if (!StudentFeatures.of(s).unsubmit()) {
            return ResponseEntity.status(403).body(StudentWorkService.UNSUBMIT_OFF_MESSAGE);
        }

        String raw = slot.rawStatus();
        BigDecimal hoursBefore = slot.hours();
        Integer ratingBefore = slot.rating();
        Timestamp legacy = SubmissionTimeliness.legacyTurnInTime(lastUpload(s, scope, refId), slot.updatedAt());
        Long recordId = slot.id();

        // Kondisyonal: kung binago ng coordinator ngayon lang, 409 at walang nababago. Ang rating ng weekly ay
        // binubura kasabay (Q5; nasa kasaysayan ang dati)
        entityManager.flush();
        statusSwap.swap(scope, recordId, raw, SubmissionStatus.ASSIGNED, wasChecked,
                com.iodev.practicum.service.StatusSwap.STUDENT_LOST);
        entityManager.clear();

        Student fresh = current(auth);
        // DTR na Checked: kinukuwenta ulit ang rendered hours mula sa lahat ng Checked na DTR
        if (wasChecked && StudentWorkService.DTR.equals(scope)) renderedHours.recompute(fresh);
        history.unsubmitted(fresh, scope, refId, key, hoursBefore, ratingBefore, legacy);
        history.notifyUnsubmit(fresh, scope, refId, (row.systemKey() != null ? "the " : "") + row.title(), wasChecked);

        Row again = work.find(fresh, scope, refId);
        return ResponseEntity.ok(build(fresh, work.slot(fresh, again, false)));
    }

    /** Ang pinakahuling upload ng student sa gawaing ito (dating batayan ng late) */
    private Timestamp lastUpload(Student s, String scope, Long refId) {
        Timestamp last = null;
        for (SubmissionFile f : fileRepository.findByStudentIdAndScopeAndRefIdOrderByIdAsc(s.getId(), scope, refId)) {
            if (f.getCreatedAt() != null && (last == null || f.getCreatedAt().after(last))) last = f.getCreatedAt();
        }
        return last;
    }

    // ---- sariling file at template (FilePreview: bukas sa page, hindi download) ----

    @GetMapping("/items/{itemId}/file")
    @Transactional(readOnly = true)
    public ResponseEntity<?> itemFile(@PathVariable String scope, @PathVariable Long refId,
                                      @PathVariable Long itemId, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        // Sariling file lang, sa gawaing ito; ang iba ay "Not found" (hindi sinasabi kung kanino)
        SubmissionFile f = fileRepository.findById(itemId).orElse(null);
        if (f == null || !s.getId().equals(f.getStudentId()) || !scope.equals(f.getScope())
                || !refId.equals(f.getRefId())) {
            return ResponseEntity.status(404).body("Not found.");
        }
        if (!"FILE".equals(f.getKind())) return ResponseEntity.badRequest().body("This item is a link.");
        return fileAccess.stream(f.getPath(), f.getName());
    }

    @GetMapping("/template/file")
    @Transactional(readOnly = true)
    public ResponseEntity<?> templateFile(@PathVariable String scope, @PathVariable Long refId, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        Row row = work.find(s, scope, refId);
        if (row == null || row.template() == null || row.template().isBlank()) {
            return ResponseEntity.status(404).body("Not found.");
        }
        if (row.locked()) return ResponseEntity.status(409).body(EvaluationAccess.CLOSED_MESSAGE);
        String t = row.template().trim();
        return fileAccess.stream(t, t.substring(t.lastIndexOf('/') + 1));
    }

    // ---- attachments ng coordinator ----

    @GetMapping("/materials/{materialId}/file")
    @Transactional(readOnly = true)
    public ResponseEntity<?> materialFile(@PathVariable String scope, @PathVariable Long refId,
                                          @PathVariable Long materialId, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        Row row = work.find(s, scope, refId);
        if (row == null) return ResponseEntity.status(404).body("Not found.");
        // Batch 31: file ng coordinator sa period (weekly / DTR); ang find ang nagpapasya kung nakikita ng student
        if (!StudentWorkService.REQUIREMENT.equals(scope)) {
            var pm = periodMaterials.find(scope, refId, materialId);
            if (pm == null) return ResponseEntity.status(404).body("Attachment not found.");
            return periodMaterials.fileResponse(pm);
        }
        if (row.locked()) return ResponseEntity.status(409).body(EvaluationAccess.CLOSED_MESSAGE);

        RequirementMaterial material = materialRepository.findByIdAndRequirementId(materialId, refId).orElse(null);
        if (material == null) return ResponseEntity.status(404).body("Attachment not found.");
        if (!"FILE".equals(material.getKind())) return ResponseEntity.badRequest().body("This attachment is a link.");

        Path path = fileStorage.resolve(material.getStoredName());
        if (path == null || !Files.isRegularFile(path)) {
            return ResponseEntity.status(404).body("File not found on the server.");
        }
        MediaType type;
        try {
            type = MediaType.parseMediaType(material.getContentType() == null
                    ? fileStorage.contentTypeFor(material.getName()) : material.getContentType());
        } catch (RuntimeException e) {
            type = MediaType.APPLICATION_OCTET_STREAM;
        }
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(material.getName(), StandardCharsets.UTF_8).build().toString())
                .body(new FileSystemResource(path));
    }

    // ---- private comments ----
    // Iisang usapan ito sa private_document_messages, kapareho ng nakikita ng coordinator sa
    // page ng Student work. Nakakabit ito sa talaan ng student (attachment / signed DTR / signed weekly).

    @GetMapping("/comments")
    @Transactional(readOnly = true)
    public ResponseEntity<?> comments(@PathVariable String scope, @PathVariable Long refId, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        if (work.find(s, scope, refId) == null) return ResponseEntity.status(404).body("Not found.");
        return ResponseEntity.ok(threadFor(s, scope, refId));
    }

    @PostMapping("/comments")
    @Transactional
    public ResponseEntity<?> addComment(@PathVariable String scope, @PathVariable Long refId,
                                        @RequestBody CommentRequest body, Authentication auth) {
        Student s = current(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        Row row = work.find(s, scope, refId);
        if (row == null) return ResponseEntity.status(404).body("Not found.");
        if (row.closed()) return ResponseEntity.status(409).body(EvaluationAccess.CLOSED_MESSAGE);

        String text = body == null || body.body() == null ? "" : body.body().trim();
        if (text.isEmpty()) return ResponseEntity.badRequest().body("Write your comment first.");
        if (text.length() > 2000) return ResponseEntity.badRequest().body("Your comment is too long (2000 characters max).");

        // Kung wala pang talaan ang student para sa gawain, gagawa nito para may mapagkakabitan
        Slot slot = work.slot(s, row, true);
        PrivateDocumentMessage message = new PrivateDocumentMessage();
        message.setFileType(threadType(scope));
        message.setFileId(slot.id());
        message.setSenderType(MessageSenderType.STUDENT);
        message.setSenderId(s.getId());
        message.setReceiverId(s.getCoordinator() == null ? null : s.getCoordinator().getId());
        message.setMessage(text);
        messageRepository.save(message);
        messageRepository.flush();
        coordinatorNotifier.fromStudent(s, "comment",
                fullName(s) + " sent a private comment on " + row.title(), text,
                CoordinatorNotifier.workLink(scope, refId, s.getId()));
        return ResponseEntity.ok(threadFor(s, scope, refId));
    }

    private static String fullName(Student s) {
        return ((s.getFirstname() == null ? "" : s.getFirstname()) + " "
                + (s.getLastname() == null ? "" : s.getLastname())).trim();
    }

    private static MessageFileType threadType(String scope) {
        return switch (scope) {
            case StudentWorkService.DTR -> MessageFileType.SIGNED_DTR;
            case StudentWorkService.WEEKLY -> MessageFileType.SIGNED_WEEKLY_REPORT;
            default -> MessageFileType.DOCUMENT_REQUIREMENT_ATTACHMENT;
        };
    }

    /** Lahat ng talaan ng student para sa gawain (maaaring higit sa isa sa lumang data) */
    private List<Long> threadIds(Long studentId, String scope, Long refId) {
        return switch (scope) {
            case StudentWorkService.DTR -> signedDtrRepository
                    .findByStudentIdAndMonthlyDtrId(studentId, refId).stream().map(SignedDtr::getId).toList();
            case StudentWorkService.WEEKLY -> signedWeeklyRepository
                    .findByStudentIdAndMonthlyWeeklyReportId(studentId, refId).stream().map(SignedWeeklyReport::getId).toList();
            default -> attachmentRepository
                    .findByStudentIdAndDocumentRequirementId(studentId, refId).stream()
                    .map(DocumentRequirementAttachment::getId).toList();
        };
    }

    private List<CommentItem> threadFor(Student s, String scope, Long refId) {
        List<Long> ids = threadIds(s.getId(), scope, refId);
        if (ids.isEmpty()) return List.of();

        List<PrivateDocumentMessage> messages = messageRepository
                .findByFileTypeAndFileIdInOrderByCreatedAtAscIdAsc(threadType(scope), ids);

        Set<Long> coordinatorIds = new HashSet<>();
        for (PrivateDocumentMessage m : messages) {
            if (m.getSenderType() != MessageSenderType.STUDENT) coordinatorIds.add(m.getSenderId());
        }
        Map<Long, String> coordinatorNames = new HashMap<>();
        for (Coordinator c : coordinatorRepository.findAllById(coordinatorIds)) {
            coordinatorNames.put(c.getId(), c.getUser() == null ? "Coordinator" : c.getUser().getFullname());
        }

        String myName = ((s.getFirstname() == null ? "" : s.getFirstname()) + " "
                + (s.getLastname() == null ? "" : s.getLastname())).trim();

        List<CommentItem> out = new ArrayList<>();
        for (PrivateDocumentMessage m : messages) {
            boolean fromStudent = m.getSenderType() == MessageSenderType.STUDENT;
            boolean mine = fromStudent && s.getId().equals(m.getSenderId());
            String name = fromStudent
                    ? (mine ? myName : "Student")
                    : coordinatorNames.getOrDefault(m.getSenderId(), "Coordinator");
            out.add(new CommentItem(m.getId(), fromStudent ? "STUDENT" : "COORDINATOR", name, m.getMessage(),
                    m.getCreatedAt() == null ? "" : m.getCreatedAt().toInstant().toString(), mine));
        }
        return out;
    }

    // ---- helpers ----

    private static ResponseEntity<?> editBlock(Slot slot, boolean canTakeBack) {
        if (slot.row().closed()) return ResponseEntity.status(409).body(EvaluationAccess.CLOSED_MESSAGE);
        String key = slot.statusKey();
        if ("CHECKED".equals(key)) {
            // Batch 30: puwede nang bawiin ang Checked kung pinapayagan ng coordinator
            return ResponseEntity.status(409).body(canTakeBack
                    ? "This was already checked. Unsubmit it first if you need to change it."
                    : "This was already checked by your coordinator, so it can't be changed.");
        }
        if ("FOR_CHECKING".equals(key)) {
            return ResponseEntity.status(409).body("Unsubmit first if you want to change your work.");
        }
        return null;
    }

    private int count(Student s, String scope, Long refId) {
        return fileRepository.findByStudentIdAndScopeAndRefIdOrderByIdAsc(s.getId(), scope, refId).size();
    }

    /** Ang una pong file (o kung wala, ang unang link) ang nasa filePath, para gumana ang review ng coordinator */
    private void syncFilePath(Student s, String scope, Long refId, Slot slot) {
        String firstFile = null;
        String firstLink = null;
        for (SubmissionFile f : fileRepository.findByStudentIdAndScopeAndRefIdOrderByIdAsc(s.getId(), scope, refId)) {
            if ("FILE".equals(f.getKind()) && firstFile == null) firstFile = f.getPath();
            if ("LINK".equals(f.getKind()) && firstLink == null) firstLink = f.getPath();
        }
        slot.setFilePath(firstFile != null ? firstFile : firstLink);
        slot.save();
    }

    private WorkDetail build(Student s, Slot slot) {
        Row row = slot.row();
        String statusKey = slot.statusKey();

        List<SubmissionItem> items = new ArrayList<>();
        for (SubmissionFile f : fileRepository.findByStudentIdAndScopeAndRefIdOrderByIdAsc(
                s.getId(), row.scope(), row.id())) {
            String url = f.getPath();
            if ("FILE".equals(f.getKind())) {
                try { url = storage.presignGet(f.getPath(), Duration.ofMinutes(30)); }
                catch (RuntimeException e) { url = null; }
            }
            items.add(new SubmissionItem(f.getId(), f.getKind(), f.getName(), url, f.getSizeBytes()));
        }

        String templateUrl = null;
        String templateName = null;
        if (row.template() != null && !row.template().isBlank()) {
            String t = row.template().trim();
            templateName = t.substring(t.lastIndexOf('/') + 1);
            try { templateUrl = storage.presignGet(t, Duration.ofMinutes(30)); }
            catch (RuntimeException e) { templateUrl = null; }
        }

        // Mga attachment ng coordinator; hindi ipinapakita kung naka-lock pa. Batch 31: pati ang mga file ng
        // weekly report period at DTR month (period_materials)
        List<MaterialDto> materials = row.locked() ? List.of()
                : !StudentWorkService.REQUIREMENT.equals(row.scope())
                ? periodMaterials.list(row.scope(), row.id()).stream()
                        .map(com.iodev.practicum.service.PeriodMaterialService::toDto).toList()
                : materialRepository.findByRequirementIdOrderByIdAsc(row.id()).stream()
                        .map(m -> new MaterialDto(m.getId(), m.getKind(), m.getName(), m.getUrl(),
                                m.getSizeBytes(), m.getContentType()))
                        .toList();

        boolean closed = row.closed();
        // Batch 30: puwedeng bawiin ang For Checking at ang Checked (bukas pa); naka-disable kapag naka-off sa setting
        boolean takeBackState = "FOR_CHECKING".equals(statusKey) || "CHECKED".equals(statusKey);
        boolean allowed = StudentFeatures.of(s).unsubmit();
        String unsubmitBlocked = !closed && takeBackState && !allowed ? StudentWorkService.UNSUBMIT_OFF_MESSAGE : null;
        boolean editable = !closed && ("ASSIGNED".equals(statusKey) || "INVALID".equals(statusKey));
        // Ang evaluation ay kailangan ng signed copy; ang mga score ay sinusuri sa form at sa turn in
        boolean hasRequiredWork = row.systemKey() == null ? !items.isEmpty()
                : items.stream().anyMatch(i -> "FILE".equals(i.kind()) && EvaluationFormService.isSignedCopyName(i.name()));
        BigDecimal hours = slot.hours() != null ? slot.hours() : row.hours();
        return new WorkDetail(
                row.scope(), row.id(), row.title(), row.subtitle(), row.type(), row.instructions(),
                row.dueDate() == null ? null : row.dueDate().toInstant().toString(),
                StudentWorkService.statusLabel(statusKey), templateName, templateUrl,
                editable, editable && hasRequiredWork, !closed && takeBackState && allowed,
                StudentWorkService.DTR.equals(row.scope()), hours, items,
                closed, row.locked(), !closed, materials, row.systemKey(), unsubmitBlocked,
                history.lines(s.getId(), row.scope(), row.id()));
    }

    private Student current(Authentication authentication) {
        if (authentication == null) return null;
        return studentManagementRepository.findByEmail(authentication.getName()).stream()
                .max(Comparator.comparing(Student::getId))
                .orElse(null);
    }

    private static String cleanName(String name) {
        String n = name == null || name.isBlank() ? "file" : name;
        n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1);
        n = n.replaceAll("[^A-Za-z0-9._ -]", "_");
        return n.length() > 120 ? n.substring(n.length() - 120) : n;
    }

    private static String hostOf(String url) {
        try {
            String h = URI.create(url).getHost();
            return h == null ? url : h;
        } catch (IllegalArgumentException e) {
            return url;
        }
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.dto.EvaluationDtos.CriterionScore;
import com.iodev.practicum.dto.EvaluationDtos.Form;
import com.iodev.practicum.dto.EvaluationDtos.FormUpdate;
import com.iodev.practicum.model.DocumentRequirement;
import com.iodev.practicum.model.DocumentRequirementAttachment;
import com.iodev.practicum.model.Evaluation;
import com.iodev.practicum.model.EvaluationCriteria;
import com.iodev.practicum.model.SignedEvaluation;
import com.iodev.practicum.model.SignedEvaluationCriteriaScore;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.SubmissionFile;
import com.iodev.practicum.repository.DocumentRequirementAttachmentRepository;
import com.iodev.practicum.repository.EvaluationCriteriaRepository;
import com.iodev.practicum.repository.SignedEvaluationCriteriaScoreRepository;
import com.iodev.practicum.repository.SignedEvaluationRepository;
import com.iodev.practicum.repository.SubmissionFileRepository;
import com.iodev.practicum.util.EvaluationAccess;
import com.iodev.practicum.util.EvaluationForms;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Ang form sa hugis ng totoong data: ang default na criteria, mga score row na walang snapshot (luma),
 * at ang mga mode. Tinitiyak na ang grade ay kapareho ng dati at na ang naipasa ay hindi nagbabago.
 */
class EvaluationFormServiceTest {

    private EvaluationFormService service;
    private EvaluationCriteriaRepository criteriaRepo;
    private SignedEvaluationCriteriaScoreRepository scoreRepo;
    private DocumentRequirementAttachmentRepository attachments;
    private SubmissionFileRepository files;
    private final List<EvaluationCriteria> criteria = new ArrayList<>();
    private final List<SignedEvaluationCriteriaScore> rows = new ArrayList<>();
    private final Map<Long, EvaluationCriteria> byId = new HashMap<>();
    private Evaluation evaluation;
    private SignedEvaluation signed;
    private Student student;
    private String status = "Assigned";

    private void setUp(String key) {
        DocumentRequirement r = new DocumentRequirement();
        r.setId(3L);
        r.setSystemKey(key);
        evaluation = new Evaluation();
        evaluation.setId(7L);
        evaluation.setRequirement(r);
        long id = 1;
        for (EvaluationForms.Criterion c : EvaluationForms.criteria(key)) {
            EvaluationCriteria e = new EvaluationCriteria();
            e.setId(id);
            e.setCategory(c.category());
            e.setName(c.name());
            e.setWeight(c.weight());
            e.setSortOrder((int) id);
            criteria.add(e);
            byId.put(id, e);
            id++;
        }
        student = new Student();
        student.setId(5L);
        student.setLastname("Dela Cruz");
        student.setFirstname("Juan");
        signed = new SignedEvaluation();
        signed.setId(9L);

        criteriaRepo = mock(EvaluationCriteriaRepository.class);
        when(criteriaRepo.findForForm(7L)).thenAnswer(inv -> criteria.stream().filter(c -> !Boolean.TRUE.equals(c.getIsArchived())).toList());
        when(criteriaRepo.getReferenceById(anyLong())).thenAnswer(inv -> byId.get((Long) inv.getArgument(0)));
        SignedEvaluationRepository signedRepo = mock(SignedEvaluationRepository.class);
        when(signedRepo.findByEvaluationIdAndStudentId(7L, 5L)).thenReturn(Optional.of(signed));
        when(signedRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        scoreRepo = mock(SignedEvaluationCriteriaScoreRepository.class);
        when(scoreRepo.findBySignedEvaluationId(9L)).thenAnswer(inv -> new ArrayList<>(rows));
        when(scoreRepo.saveAll(any())).thenAnswer(inv -> {
            for (SignedEvaluationCriteriaScore row : inv.<Iterable<SignedEvaluationCriteriaScore>>getArgument(0)) {
                if (!rows.contains(row)) rows.add(row);
            }
            return inv.getArgument(0);
        });
        attachments = mock(DocumentRequirementAttachmentRepository.class);
        when(attachments.findByStudentIdAndDocumentRequirementId(5L, 3L)).thenAnswer(inv -> {
            DocumentRequirementAttachment a = new DocumentRequirementAttachment();
            a.setStatus(status);
            return List.of(a);
        });
        files = mock(SubmissionFileRepository.class);
        when(files.findByStudentIdAndScopeAndRefIdOrderByIdAsc(eq(5L), anyString(), eq(3L))).thenReturn(List.of());

        service = new EvaluationFormService();
        ReflectionTestUtils.setField(service, "criteriaRepository", criteriaRepo);
        ReflectionTestUtils.setField(service, "signedRepository", signedRepo);
        ReflectionTestUtils.setField(service, "scoreRepository", scoreRepo);
        ReflectionTestUtils.setField(service, "attachmentRepository", attachments);
        ReflectionTestUtils.setField(service, "fileRepository", files);
    }

    private static FormUpdate scores(Map<Long, BigDecimal> scores) {
        return new FormUpdate(scores, null, null, false, null, null, null, null, null, null);
    }

    private void signedCopyUploaded() {
        SubmissionFile f = new SubmissionFile();
        f.setKind("FILE");
        f.setName("evaluation.pdf");
        when(files.findByStudentIdAndScopeAndRefIdOrderByIdAsc(eq(5L), anyString(), eq(3L))).thenReturn(List.of(f));
    }

    @Test
    void midtermDefaultsScoreExactlyAsBefore() {
        setUp(EvaluationAccess.MIDTERM);
        Map<Long, BigDecimal> s = new HashMap<>();
        int[] ratings = {5, 4, 4, 3, 5, 2, 4, 5, 3, 4, 4, 5, 1, 3, 4};
        int sum = 0;
        for (int i = 0; i < ratings.length; i++) {
            s.put((long) i + 1, new BigDecimal(ratings[i]));
            sum += ratings[i];
        }
        service.save(evaluation, student, scores(s));
        assertEquals(new BigDecimal(sum).setScale(2), signed.getOriginalScore());
        // Dating formula: kabuuan × 100 ÷ (15 × 5)
        assertEquals(new BigDecimal(sum * 100).divide(new BigDecimal(75), 2, RoundingMode.HALF_UP), signed.getNormalizedScore());
    }

    @Test
    void finalDefaultsScoreExactlyAsBefore() {
        setUp(EvaluationAccess.FINAL);
        Map<Long, BigDecimal> s = new HashMap<>();
        BigDecimal expected = BigDecimal.ZERO;
        for (EvaluationCriteria c : criteria) {
            BigDecimal grade = new BigDecimal("87.55").subtract(new BigDecimal(c.getId()));
            s.put(c.getId(), grade);
            expected = expected.add(grade.multiply(c.getWeight()).divide(new BigDecimal("100"), 4, RoundingMode.HALF_UP));
        }
        service.save(evaluation, student, scores(s));
        assertEquals(expected.setScale(2, RoundingMode.HALF_UP), signed.getOriginalScore());
        assertEquals(expected.setScale(2, RoundingMode.HALF_UP), signed.getNormalizedScore());
    }

    @Test
    void savingWritesTheSnapshot() {
        setUp(EvaluationAccess.FINAL);
        service.save(evaluation, student, scores(Map.of(1L, new BigDecimal("90"))));
        SignedEvaluationCriteriaScore row = rows.get(0);
        assertEquals("Knowledge of the Work Assigned", row.getCriterionName());
        assertEquals(0, new BigDecimal("20").compareTo(row.getCriterionWeight()));
        assertEquals(1, row.getCriterionSortOrder());
    }

    @Test
    void turnedInFormKeepsItsCriteriaAfterTheCoordinatorEditsThem() {
        setUp(EvaluationAccess.MIDTERM);
        Map<Long, BigDecimal> s = new HashMap<>();
        for (EvaluationCriteria c : criteria) s.put(c.getId(), new BigDecimal("4"));
        service.save(evaluation, student, scores(s));
        BigDecimal before = signed.getNormalizedScore();
        status = "For Checking";

        // Copy-on-write: ang luma ay naka-archive, may bagong kapalit
        criteria.get(0).setIsArchived(true);
        EvaluationCriteria replacement = new EvaluationCriteria();
        replacement.setId(100L);
        replacement.setName("Job knowledge");
        replacement.setSortOrder(1);
        criteria.add(replacement);
        byId.put(100L, replacement);

        Form f = service.view(evaluation, student, false);
        assertEquals(15, f.criteria().size());
        assertEquals("Knowledge of Work", f.criteria().get(0).name());
        assertTrue(f.criteria().stream().noneMatch(c -> c.name().equals("Job knowledge")));
        assertEquals(before, f.normalizedScore());
    }

    @Test
    void oldScoreRowsWithoutSnapshotShowTheOriginalCriteria() {
        setUp(EvaluationAccess.MIDTERM);
        // Score na na-save bago nagkaroon ng snapshot (walang criterion_name)
        SignedEvaluationCriteriaScore legacy = new SignedEvaluationCriteriaScore();
        legacy.setEvaluationCriteria(criteria.get(2));
        legacy.setScore(new BigDecimal("3"));
        rows.add(legacy);
        status = "Checked";

        Form f = service.view(evaluation, student, false);
        assertEquals(1, f.criteria().size());
        CriterionScore c = f.criteria().get(0);
        assertEquals("Punctuality / Attendance", c.name());
        assertEquals(0, new BigDecimal("5").compareTo(c.maxScore()));
        assertEquals(0, new BigDecimal("3").compareTo(c.score()));
    }

    @Test
    void draftShowsTheCurrentCriteriaAndHidesRemovedOnes() {
        setUp(EvaluationAccess.MIDTERM);
        service.save(evaluation, student, scores(Map.of(1L, new BigDecimal("4"))));
        criteria.get(0).setIsArchived(true);

        Form f = service.view(evaluation, student, true);
        assertEquals(14, f.criteria().size());
        assertTrue(f.criteria().stream().noneMatch(c -> c.id() == 1L));
        // Ang score ay hindi binura
        assertEquals(1, rows.size());
    }

    @Test
    void signedCopyModeNeedsOnlyTheCopy() {
        setUp(EvaluationAccess.FINAL);
        evaluation.setStudentInput(EvaluationFormService.MODE_SIGNED_COPY);
        assertEquals("Upload the signed copy (an image or PDF) before turning in.",
                service.turnInProblem(evaluation, student, 3L));
        signedCopyUploaded();
        assertNull(service.turnInProblem(evaluation, student, 3L));
    }

    @Test
    void encodeModeNeedsEveryScore() {
        setUp(EvaluationAccess.MIDTERM);
        evaluation.setStudentInput(EvaluationFormService.MODE_ENCODE);
        signedCopyUploaded();
        assertTrue(service.turnInProblem(evaluation, student, 3L).startsWith("Fill in all the scores"));
        Map<Long, BigDecimal> s = new HashMap<>();
        for (EvaluationCriteria c : criteria) s.put(c.getId(), new BigDecimal("3"));
        service.save(evaluation, student, scores(s));
        assertNull(service.turnInProblem(evaluation, student, 3L));
    }

    @Test
    void defaultModeIsAllOrNoneAsBefore() {
        setUp(EvaluationAccess.MIDTERM);
        signedCopyUploaded();
        assertNull(service.turnInProblem(evaluation, student, 3L));
        service.save(evaluation, student, scores(Map.of(1L, new BigDecimal("3"))));
        assertTrue(service.turnInProblem(evaluation, student, 3L).startsWith("Fill in all the scores"));
    }

    @Test
    void customMaxIsValidated() {
        setUp(EvaluationAccess.MIDTERM);
        criteria.get(0).setMaxScore(new BigDecimal("10"));
        service.save(evaluation, student, scores(Map.of(1L, new BigDecimal("10"))));
        IllegalArgumentException e = org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> service.save(evaluation, student, scores(Map.of(2L, new BigDecimal("6")))));
        assertEquals("Each rating must be a whole number from 1 to 5.", e.getMessage());
    }
}

package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.DocumentRequirement;
import com.iodev.practicum.model.Evaluation;
import com.iodev.practicum.model.EvaluationCriteria;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.DocumentRequirementRepository;
import com.iodev.practicum.repository.EvaluationCriteriaRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.EvaluationCriteriaService;
import com.iodev.practicum.service.EvaluationFormService;
import com.iodev.practicum.util.EvaluationAccess;
import com.iodev.practicum.util.EvaluationForms;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Settings ng Midterm / Final Evaluation ng coordinator sa isang semester:
 * ano ang gagawin ng student (mode) at ang mga criteria.
 */
@RestController
@RequestMapping("/api/coordinator/evaluations/{key}")
public class CoordinatorEvaluationSettingsController {

    public record CriterionRow(Long id, String category, String name, BigDecimal weight, BigDecimal maxScore,
                               boolean scored) {}

    /** mode: SIGNED_COPY, ENCODE, o null (gaya ng dati) */
    public record Settings(String key, String mode, BigDecimal defaultMax, int started, List<CriterionRow> criteria) {}

    public record ModeBody(String mode) {}

    public record CriteriaBody(List<EvaluationCriteriaService.Input> criteria) {}

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private DocumentRequirementRepository requirementRepository;
    @Autowired private EvaluationCriteriaRepository criteriaRepository;
    @Autowired private EvaluationFormService forms;
    @Autowired private EvaluationCriteriaService criteriaService;

    @GetMapping("/settings")
    @Transactional(readOnly = true)
    public ResponseEntity<?> get(@PathVariable String key, @RequestParam Long semesterId, Authentication auth) {
        try {
            return ResponseEntity.ok(settings(evaluation(key, semesterId, auth)));
        } catch (ActionException e) {
            return ResponseEntity.status(e.getStatus()).body(e.getMessage());
        }
    }

    @PutMapping("/settings")
    @Transactional
    public ResponseEntity<?> saveMode(@PathVariable String key, @RequestParam Long semesterId,
                                      @RequestBody(required = false) ModeBody body, Authentication auth) {
        try {
            Evaluation e = evaluation(key, semesterId, auth);
            String mode = body == null || body.mode() == null || body.mode().isBlank() ? null : body.mode().trim().toUpperCase();
            if (mode != null && !mode.equals(EvaluationFormService.MODE_SIGNED_COPY) && !mode.equals(EvaluationFormService.MODE_ENCODE)) {
                throw ActionException.bad("Mode must be SIGNED_COPY, ENCODE, or empty.");
            }
            e.setStudentInput(mode);
            return ResponseEntity.ok(settings(e));
        } catch (ActionException ex) {
            return ResponseEntity.status(ex.getStatus()).body(ex.getMessage());
        }
    }

    @PutMapping("/criteria")
    @Transactional
    public ResponseEntity<?> saveCriteria(@PathVariable String key, @RequestParam Long semesterId,
                                          @RequestBody(required = false) CriteriaBody body, Authentication auth) {
        try {
            Evaluation e = evaluation(key, semesterId, auth);
            criteriaService.replace(e, body == null ? null : body.criteria());
            return ResponseEntity.ok(settings(e));
        } catch (ActionException ex) {
            return ResponseEntity.status(ex.getStatus()).body(ex.getMessage());
        }
    }

    // ---------------------------------------------------------------------

    private Settings settings(Evaluation e) {
        String key = e.getRequirement().getSystemKey();
        Set<Long> scored = criteriaService.scoredIds(e.getId());
        List<CriterionRow> rows = new ArrayList<>();
        for (EvaluationCriteria c : criteriaRepository.findForForm(e.getId())) {
            rows.add(new CriterionRow(c.getId(), c.getCategory(), c.getName(), c.getWeight(),
                    EvaluationForms.maxOf(key, c.getMaxScore()), scored.contains(c.getId())));
        }
        return new Settings(key, e.getStudentInput(), EvaluationForms.defaultMax(key), criteriaService.startedCount(e.getId()), rows);
    }

    private Evaluation evaluation(String rawKey, Long semesterId, Authentication auth) {
        String key = rawKey == null ? "" : rawKey.trim().toUpperCase();
        if (!EvaluationAccess.MIDTERM.equals(key) && !EvaluationAccess.FINAL.equals(key)) {
            throw new ActionException(404, "Evaluation not found.");
        }
        Coordinator c = coordinatorRepository.findByUserEmail(auth.getName()).orElse(null);
        if (c == null) throw ActionException.forbidden("Coordinator profile not found.");
        if (semesterId == null) throw ActionException.bad("Please choose a semester.");
        DocumentRequirement r = requirementRepository.findBuiltIn(c.getId(), semesterId, key).orElse(null);
        if (r == null) throw new ActionException(404, "This evaluation isn't set up for the semester yet.");
        Evaluation e = forms.evaluationFor(r.getId());
        if (e == null) throw new ActionException(503, "This evaluation form isn't ready yet. Please try again later.");
        return e;
    }
}

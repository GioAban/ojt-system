package com.iodev.practicum.service;

import com.iodev.practicum.model.DocumentRequirement;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.service.StudentProgressService.Category;
import com.iodev.practicum.service.StudentProgressService.Item;
import com.iodev.practicum.service.StudentProgressService.Snapshot;
import com.iodev.practicum.util.EvaluationAccess;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Buod ng nagawa ng isang student para sa coordinator (Applicants → View, Students, Tracking).
 * Galing sa StudentProgressService, kaya pareho ang bilang sa nakikita ng student sa Progress.
 */
@Service
@Transactional(readOnly = true)
public class StudentComplianceService {

    public record Counts(int assigned, int forChecking, int checked, int invalid) {}

    public record ComplianceCategory(String key, String label, int percent, int done, int total, String unit,
                                     Counts counts) {}

    public record Hours(BigDecimal rendered, BigDecimal required) {}

    /** Status ng evaluation: ASSIGNED, FOR_CHECKING, CHECKED, INVALID, CLOSED (hindi pa bukas), o null (wala) */
    public record Evaluations(String midterm, @com.fasterxml.jackson.annotation.JsonProperty("final") String fin) {}

    public record Compliance(Long studentId, String status, String trackingTab, int overall, Hours hours,
                             List<ComplianceCategory> categories, Evaluations evaluations) {}

    @Autowired private StudentProgressService progress;

    public Compliance of(Student s) {
        Snapshot snap = progress.load(s.getCoordinator().getId(), s.getSemester().getId(), List.of(s));
        List<Category> categories = progress.categories(s, snap, true);

        List<ComplianceCategory> out = new ArrayList<>();
        for (Category c : categories) {
            int assigned = 0, review = 0, done = 0, invalid = 0;
            for (Item i : c.items()) {
                switch (i.state()) {
                    case "done" -> done++;
                    case "review" -> review++;
                    case "invalid" -> invalid++;
                    default -> assigned++;
                }
            }
            out.add(new ComplianceCategory(c.key(), c.label(), c.percent(), c.done(), c.total(), c.unit(),
                    new Counts(assigned, review, done, invalid)));
        }

        BigDecimal rendered = s.getRenderedHours() == null ? BigDecimal.ZERO : s.getRenderedHours();
        BigDecimal required = s.getTrainingDuration() != null ? s.getTrainingDuration()
                : s.getCoordinator().getProgram() == null ? null : s.getCoordinator().getProgram().getTrainingDuration();

        return new Compliance(s.getId(), s.getStatus(), trackingTab(s), StudentProgressService.overall(categories),
                new Hours(rendered.stripTrailingZeros(), required == null ? null : required.stripTrailingZeros()),
                out, new Evaluations(evaluation(s, snap, EvaluationAccess.MIDTERM),
                evaluation(s, snap, EvaluationAccess.FINAL)));
    }

    /** Saang tab ng Tracking makikita ang student ayon sa status */
    public static String trackingTab(Student s) {
        String st = s.getStatus() == null ? "" : s.getStatus().trim().toLowerCase();
        return switch (st) {
            case "approved", "deployed" -> "pre";
            case "completed" -> "post";
            default -> "initial";
        };
    }

    private static String evaluation(Student s, Snapshot snap, String key) {
        for (List<DocumentRequirement> list : snap.reqs().values()) {
            for (DocumentRequirement r : list) {
                if (!key.equals(r.getSystemKey())) continue;
                if (EvaluationAccess.isClosed(s, r)) return "CLOSED";
                return snap.status().getOrDefault(s.getId() + "-" + r.getId(), "ASSIGNED");
            }
        }
        return null;
    }
}

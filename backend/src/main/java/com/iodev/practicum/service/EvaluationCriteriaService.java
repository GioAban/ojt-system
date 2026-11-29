package com.iodev.practicum.service;

import com.iodev.practicum.model.Evaluation;
import com.iodev.practicum.model.EvaluationCriteria;
import com.iodev.practicum.repository.EvaluationCriteriaRepository;
import com.iodev.practicum.util.EvaluationAccess;
import com.iodev.practicum.util.EvaluationForms;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pamamahala ng coordinator sa mga criteria ng Midterm / Final Evaluation (isang coordinator at semester).
 *
 * Copy-on-write: ang criterion na may score na ay hindi binabago. Kapag binago, ina-archive ito at gumagawa
 * ng bago, kaya ang mga lumang score ay laging tumuturo sa criterion na ginamit nila. Ang pag-alis ay archive.
 */
@Service
public class EvaluationCriteriaService {

    /** Mula sa editor: id = null para sa bago. Ang ayos sa listahan ang magiging sort order. */
    public record Input(Long id, String category, String name, BigDecimal weight, BigDecimal maxScore) {}

    /** Ang gagawin sa database */
    public sealed interface Op permits Create, Update, Archive, Reorder {}
    /** Bagong criterion */
    public record Create(Input value, int sortOrder) implements Op {}
    /** Baguhin sa lugar (walang score pa) */
    public record Update(long id, Input value, int sortOrder) implements Op {}
    /** I-archive (inalis, o pinalitan dahil may score na) */
    public record Archive(long id) implements Op {}
    /** Ayos lang ang nagbago */
    public record Reorder(long id, int sortOrder) implements Op {}

    static final int MAX_CRITERIA = 60;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Autowired private EvaluationCriteriaRepository criteriaRepository;
    @Autowired private JdbcTemplate jdbc;

    // ---------------------------------------------------------------------
    // Pagsusuri at plano (walang database; sinusubok sa EvaluationCriteriaServiceTest)
    // ---------------------------------------------------------------------

    /** Sinusuri ang buong listahan. @throws ActionException na may malinaw na mensahe */
    public static List<Input> validate(String key, List<Input> inputs) {
        if (inputs == null || inputs.isEmpty()) throw ActionException.bad("Add at least one criterion.");
        if (inputs.size() > MAX_CRITERIA) throw ActionException.bad("You can have up to " + MAX_CRITERIA + " criteria.");
        boolean isFinal = !EvaluationAccess.MIDTERM.equals(key);
        List<Input> out = new ArrayList<>();
        BigDecimal weights = BigDecimal.ZERO;
        Set<Long> ids = new HashSet<>();
        for (Input in : inputs) {
            String name = in.name() == null ? "" : in.name().trim();
            if (name.isEmpty()) throw ActionException.bad("Every criterion needs a name.");
            if (name.length() > 255) throw ActionException.bad("A criterion name is too long (max 255 characters).");
            String category = in.category() == null || in.category().isBlank() ? null : in.category().trim();
            if (category != null && category.length() > 255) throw ActionException.bad("A section name is too long (max 255 characters).");
            if (in.id() != null && !ids.add(in.id())) throw ActionException.bad("A criterion is listed twice.");

            BigDecimal max = in.maxScore();
            if (max != null) {
                if (max.compareTo(BigDecimal.ONE) < 0 || max.compareTo(HUNDRED) > 0) {
                    throw ActionException.bad("The maximum score must be from 1 to 100.");
                }
                if (!isFinal && max.stripTrailingZeros().scale() > 0) {
                    throw ActionException.bad("The maximum rating must be a whole number.");
                }
                if (max.stripTrailingZeros().scale() > 2) throw ActionException.bad("Use up to 2 decimals for the maximum score.");
                // Ang default ay iniimbak bilang null (walang pagbabago sa luma)
                if (max.compareTo(EvaluationForms.defaultMax(key)) == 0) max = null;
            }

            BigDecimal weight = null;
            if (isFinal) {
                weight = in.weight();
                if (weight == null || weight.signum() <= 0 || weight.compareTo(HUNDRED) > 0) {
                    throw ActionException.bad("Each final criterion needs a weight from 0.01 to 100.");
                }
                if (weight.stripTrailingZeros().scale() > 2) throw ActionException.bad("Use up to 2 decimals for weights.");
                weights = weights.add(weight);
            }
            out.add(new Input(in.id(), category, name, weight, max));
        }
        if (isFinal && weights.compareTo(HUNDRED) != 0) {
            throw ActionException.bad("The weights must add up to 100. They now add up to "
                    + weights.stripTrailingZeros().toPlainString() + ".");
        }
        return out;
    }

    /**
     * Ang mga gagawin para maging ganito ang listahan.
     * @param active ang kasalukuyang aktibong criteria ng evaluation
     * @param scored mga criteria id na may score na ng kahit isang student
     */
    public static List<Op> plan(List<EvaluationCriteria> active, Set<Long> scored, List<Input> inputs) {
        Map<Long, EvaluationCriteria> byId = new HashMap<>();
        for (EvaluationCriteria c : active) byId.put(c.getId(), c);
        List<Op> ops = new ArrayList<>();
        Set<Long> kept = new HashSet<>();
        for (int i = 0; i < inputs.size(); i++) {
            Input in = inputs.get(i);
            if (in.id() == null) {
                ops.add(new Create(in, i));
                continue;
            }
            EvaluationCriteria c = byId.get(in.id());
            if (c == null) throw ActionException.bad("A criterion was changed or removed by someone else. Reload and try again.");
            kept.add(c.getId());
            if (sameContent(c, in)) {
                if (c.getSortOrder() == null || c.getSortOrder() != i) ops.add(new Reorder(c.getId(), i));
            } else if (scored.contains(c.getId())) {
                // May score na: huwag galawin ang luma; gumawa ng bago
                ops.add(new Archive(c.getId()));
                ops.add(new Create(in, i));
            } else {
                ops.add(new Update(c.getId(), in, i));
            }
        }
        for (EvaluationCriteria c : active) {
            if (!kept.contains(c.getId())) ops.add(new Archive(c.getId()));
        }
        return ops;
    }

    static boolean sameContent(EvaluationCriteria c, Input in) {
        return Objects.equals(blankToNull(c.getCategory()), in.category())
                && Objects.equals(c.getName() == null ? null : c.getName().trim(), in.name())
                && sameNumber(c.getWeight(), in.weight())
                && sameNumber(c.getMaxScore(), in.maxScore());
    }

    private static boolean sameNumber(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) return a == null && b == null;
        return a.compareTo(b) == 0;
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }

    // ---------------------------------------------------------------------
    // Database
    // ---------------------------------------------------------------------

    /** Mga criteria id ng evaluation na may score na ng kahit isang student */
    public Set<Long> scoredIds(long evaluationId) {
        return new HashSet<>(jdbc.queryForList(
                "select distinct s.evaluation_criteria_id from signed_evaluation_criteria_scores s"
                        + " join evaluation_criteria c on c.id = s.evaluation_criteria_id"
                        + " where c.evaluation_id = ? and s.score is not null", Long.class, evaluationId));
    }

    /** Ilang student ang may nailagay nang score */
    public int startedCount(long evaluationId) {
        Integer n = jdbc.queryForObject(
                "select count(distinct s.signed_evaluation_id) from signed_evaluation_criteria_scores s"
                        + " join evaluation_criteria c on c.id = s.evaluation_criteria_id"
                        + " where c.evaluation_id = ? and s.score is not null", Integer.class, evaluationId);
        return n == null ? 0 : n;
    }

    /** Ilapat ang buong listahan (sa loob ng transaction ng tumatawag) */
    public void replace(Evaluation evaluation, List<Input> rawInputs) {
        String key = evaluation.getRequirement() == null ? null : evaluation.getRequirement().getSystemKey();
        List<Input> inputs = validate(key, rawInputs);
        List<EvaluationCriteria> active = criteriaRepository.findForForm(evaluation.getId());
        List<Op> ops = plan(active, scoredIds(evaluation.getId()), inputs);
        apply(evaluation, active, ops);
    }

    private void apply(Evaluation evaluation, Collection<EvaluationCriteria> active, List<Op> ops) {
        Map<Long, EvaluationCriteria> byId = new HashMap<>();
        for (EvaluationCriteria c : active) byId.put(c.getId(), c);
        List<EvaluationCriteria> save = new ArrayList<>();
        for (Op op : ops) {
            switch (op) {
                case Archive a -> {
                    EvaluationCriteria c = byId.get(a.id());
                    c.setIsArchived(true);
                    save.add(c);
                }
                case Reorder r -> {
                    EvaluationCriteria c = byId.get(r.id());
                    c.setSortOrder(r.sortOrder());
                    save.add(c);
                }
                case Update u -> {
                    EvaluationCriteria c = byId.get(u.id());
                    fill(c, u.value(), u.sortOrder());
                    save.add(c);
                }
                case Create cr -> {
                    EvaluationCriteria c = new EvaluationCriteria();
                    c.setEvaluation(evaluation);
                    fill(c, cr.value(), cr.sortOrder());
                    save.add(c);
                }
            }
        }
        criteriaRepository.saveAll(save);
    }

    private static void fill(EvaluationCriteria c, Input in, int sortOrder) {
        c.setCategory(in.category());
        c.setName(in.name());
        c.setWeight(in.weight());
        c.setMaxScore(in.maxScore());
        c.setSortOrder(sortOrder);
        c.setIsArchived(false);
    }
}

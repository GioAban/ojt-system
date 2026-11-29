package com.iodev.practicum.service;

import com.iodev.practicum.model.EvaluationCriteria;
import com.iodev.practicum.service.EvaluationCriteriaService.Archive;
import com.iodev.practicum.service.EvaluationCriteriaService.Create;
import com.iodev.practicum.service.EvaluationCriteriaService.Input;
import com.iodev.practicum.service.EvaluationCriteriaService.Op;
import com.iodev.practicum.service.EvaluationCriteriaService.Reorder;
import com.iodev.practicum.service.EvaluationCriteriaService.Update;
import com.iodev.practicum.util.EvaluationAccess;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Copy-on-write ng criteria at ang mga tuntunin ng editor. */
class EvaluationCriteriaServiceTest {

    private static EvaluationCriteria criterion(long id, String name, int order) {
        EvaluationCriteria c = new EvaluationCriteria();
        c.setId(id);
        c.setName(name);
        c.setCategory("Work Performance");
        c.setSortOrder(order);
        return c;
    }

    private static Input in(Long id, String name) {
        return new Input(id, "Work Performance", name, null, null);
    }

    private static final List<EvaluationCriteria> ACTIVE = List.of(criterion(1, "Knowledge", 0), criterion(2, "Courtesy", 1));

    @Test
    void unchangedListDoesNothing() {
        assertTrue(EvaluationCriteriaService.plan(ACTIVE, Set.of(1L), List.of(in(1L, "Knowledge"), in(2L, "Courtesy"))).isEmpty());
    }

    @Test
    void editingAnUnscoredCriterionUpdatesItInPlace() {
        List<Op> ops = EvaluationCriteriaService.plan(ACTIVE, Set.of(), List.of(in(1L, "Knowledge of work"), in(2L, "Courtesy")));
        assertEquals(List.of(new Update(1, in(1L, "Knowledge of work"), 0)), ops);
    }

    @Test
    void editingAScoredCriterionArchivesItAndCreatesANewOneInTheSamePlace() {
        List<Op> ops = EvaluationCriteriaService.plan(ACTIVE, Set.of(1L), List.of(in(1L, "Knowledge of work"), in(2L, "Courtesy")));
        assertEquals(List.of(new Archive(1), new Create(in(1L, "Knowledge of work"), 0)), ops);
    }

    @Test
    void removingArchivesNeverDeletes() {
        List<Op> ops = EvaluationCriteriaService.plan(ACTIVE, Set.of(2L), List.of(in(1L, "Knowledge")));
        assertEquals(List.of(new Archive(2)), ops);
    }

    @Test
    void reorderOnlyChangesTheOrder() {
        List<Op> ops = EvaluationCriteriaService.plan(ACTIVE, Set.of(1L, 2L), List.of(in(2L, "Courtesy"), in(1L, "Knowledge")));
        assertEquals(List.of(new Reorder(2, 0), new Reorder(1, 1)), ops);
    }

    @Test
    void newCriteriaAreCreatedAtTheirPosition() {
        List<Op> ops = EvaluationCriteriaService.plan(ACTIVE, Set.of(), List.of(in(1L, "Knowledge"), in(null, "Initiative"), in(2L, "Courtesy")));
        assertEquals(List.of(new Create(in(null, "Initiative"), 1), new Reorder(2, 2)), ops);
    }

    @Test
    void unknownIdIsRejected() {
        assertThrows(ActionException.class, () -> EvaluationCriteriaService.plan(ACTIVE, Set.of(), List.of(in(99L, "X"))));
    }

    @Test
    void needsAtLeastOneCriterion() {
        assertThrows(ActionException.class, () -> EvaluationCriteriaService.validate(EvaluationAccess.MIDTERM, List.of()));
    }

    @Test
    void finalWeightsMustAddUpTo100() {
        List<Input> ok = List.of(new Input(null, null, "A", new BigDecimal("60"), null), new Input(null, null, "B", new BigDecimal("40"), null));
        assertEquals(2, EvaluationCriteriaService.validate(EvaluationAccess.FINAL, ok).size());
        List<Input> bad = List.of(new Input(null, null, "A", new BigDecimal("60"), null), new Input(null, null, "B", new BigDecimal("30"), null));
        ActionException e = assertThrows(ActionException.class, () -> EvaluationCriteriaService.validate(EvaluationAccess.FINAL, bad));
        assertTrue(e.getMessage().contains("90"));
    }

    @Test
    void midtermIgnoresWeightsAndValidatesMax() {
        List<Input> out = EvaluationCriteriaService.validate(EvaluationAccess.MIDTERM,
                List.of(new Input(null, " Traits ", " Courtesy ", new BigDecimal("5"), new BigDecimal("10"))));
        assertNull(out.get(0).weight());
        assertEquals("Courtesy", out.get(0).name());
        assertEquals("Traits", out.get(0).category());
        assertThrows(ActionException.class, () -> EvaluationCriteriaService.validate(EvaluationAccess.MIDTERM,
                List.of(new Input(null, null, "X", null, new BigDecimal("101")))));
        assertThrows(ActionException.class, () -> EvaluationCriteriaService.validate(EvaluationAccess.MIDTERM,
                List.of(new Input(null, null, "X", null, new BigDecimal("4.5")))));
        assertThrows(ActionException.class, () -> EvaluationCriteriaService.validate(EvaluationAccess.MIDTERM,
                List.of(new Input(null, null, " ", null, null))));
    }

    @Test
    void defaultMaxIsStoredAsEmptySoOldDataIsUntouched() {
        List<Input> out = EvaluationCriteriaService.validate(EvaluationAccess.MIDTERM,
                List.of(new Input(null, null, "X", null, new BigDecimal("5"))));
        assertNull(out.get(0).maxScore());
        // Kaya ang pag-save ng hindi binagong default criteria ay walang ginagawa
        EvaluationCriteria existing = criterion(1, "X", 0);
        existing.setCategory(null);
        List<Op> ops = EvaluationCriteriaService.plan(List.of(existing), Set.of(1L), new ArrayList<>(out.stream()
                .map(i -> new Input(1L, i.category(), i.name(), i.weight(), i.maxScore())).toList()));
        assertTrue(ops.isEmpty());
    }
}

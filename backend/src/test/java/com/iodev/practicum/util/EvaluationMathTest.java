package com.iodev.practicum.util;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Hindi dapat magbago ang grade ng kahit sinong student sa mga default na criteria:
 * ang bagong pagkuwenta (may max score) ay eksaktong kapareho ng dati.
 */
class EvaluationMathTest {

    private static final String MID = EvaluationAccess.MIDTERM;
    private static final String FIN = EvaluationAccess.FINAL;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    // --- Ang dating formula, kinopya nang buo (bago ang pagbabagong ito) ---
    private static BigDecimal oldPoints(BigDecimal score, BigDecimal weight) {
        return weight == null ? score : score.multiply(weight).divide(HUNDRED, 4, RoundingMode.HALF_UP);
    }

    private static BigDecimal oldNormalized(String key, BigDecimal original, int count) {
        if (!MID.equals(key)) return original.setScale(2, RoundingMode.HALF_UP);
        return original.multiply(HUNDRED).divide(new BigDecimal(count * 5), 2, RoundingMode.HALF_UP);
    }

    @Test
    void defaultMidtermGivesTheSameGradesAsBefore() {
        List<EvaluationForms.Criterion> criteria = EvaluationForms.criteria(MID);
        assertEquals(15, criteria.size());
        Random random = new Random(42);
        for (int trial = 0; trial < 500; trial++) {
            BigDecimal oldTotal = BigDecimal.ZERO;
            BigDecimal newTotal = BigDecimal.ZERO;
            BigDecimal sumOfMax = BigDecimal.ZERO;
            for (EvaluationForms.Criterion c : criteria) {
                BigDecimal score = new BigDecimal(1 + random.nextInt(5));
                oldTotal = oldTotal.add(oldPoints(score, c.weight()));
                newTotal = newTotal.add(EvaluationForms.points(score, c.weight(), null));
                sumOfMax = sumOfMax.add(EvaluationForms.maxOf(MID, null));
            }
            assertEquals(oldTotal.setScale(2, RoundingMode.HALF_UP), newTotal.setScale(2, RoundingMode.HALF_UP));
            assertEquals(oldNormalized(MID, oldTotal, criteria.size()), EvaluationForms.normalizedOver(MID, newTotal, sumOfMax));
        }
    }

    @Test
    void defaultFinalGivesTheSameGradesAsBefore() {
        List<EvaluationForms.Criterion> criteria = EvaluationForms.criteria(FIN);
        BigDecimal weights = criteria.stream().map(EvaluationForms.Criterion::weight).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, weights.compareTo(HUNDRED));
        Random random = new Random(7);
        for (int trial = 0; trial < 500; trial++) {
            BigDecimal oldTotal = BigDecimal.ZERO;
            BigDecimal newTotal = BigDecimal.ZERO;
            BigDecimal explicitMax = BigDecimal.ZERO;
            for (EvaluationForms.Criterion c : criteria) {
                // 0 hanggang 100, hanggang 2 decimal
                BigDecimal score = new BigDecimal(random.nextInt(10001)).movePointLeft(2);
                oldTotal = oldTotal.add(oldPoints(score, c.weight()));
                newTotal = newTotal.add(EvaluationForms.points(score, c.weight(), null));
                explicitMax = explicitMax.add(EvaluationForms.points(score, c.weight(), new BigDecimal("100.00")));
            }
            assertEquals(oldNormalized(FIN, oldTotal, criteria.size()), EvaluationForms.normalizedOver(FIN, newTotal, null));
            assertEquals(0, oldTotal.compareTo(newTotal));
            assertEquals(0, oldTotal.compareTo(explicitMax));
        }
    }

    @Test
    void oldEntryPointsStillWork() {
        assertEquals(new BigDecimal("80.00"), EvaluationForms.normalized(MID, new BigDecimal("60"), 15));
        assertEquals(new BigDecimal("4.5000"), EvaluationForms.points(new BigDecimal("90"), new BigDecimal("5")));
    }

    @Test
    void customMidtermMaxScaleTheTotal() {
        // 2 criteria: max 10 at max 5; scores 10 at 5 → 15 / 15 = 100%
        BigDecimal total = new BigDecimal("15");
        assertEquals(new BigDecimal("100.00"), EvaluationForms.normalizedOver(MID, total, new BigDecimal("15")));
        assertTrue(EvaluationForms.validScore(MID, new BigDecimal("10"), new BigDecimal("10")));
        assertFalse(EvaluationForms.validScore(MID, new BigDecimal("6"), null));
        assertFalse(EvaluationForms.validScore(MID, new BigDecimal("2.5"), new BigDecimal("10")));
        assertFalse(EvaluationForms.validScore(MID, BigDecimal.ZERO, new BigDecimal("10")));
    }

    @Test
    void customFinalMaxGivesFullWeightAtTheTop() {
        // Grade 50 sa max na 50 at weight 20 = 20 puntos
        assertEquals(0, new BigDecimal("20").compareTo(
                EvaluationForms.points(new BigDecimal("50"), new BigDecimal("20"), new BigDecimal("50"))));
        assertTrue(EvaluationForms.validScore(FIN, new BigDecimal("50"), new BigDecimal("50")));
        assertFalse(EvaluationForms.validScore(FIN, new BigDecimal("50.01"), new BigDecimal("50")));
        assertFalse(EvaluationForms.validScore(FIN, new BigDecimal("1.234"), null));
    }

    @Test
    void emptyMidtermDoesNotDivideByZero() {
        assertEquals(new BigDecimal("0.00"), EvaluationForms.normalizedOver(MID, BigDecimal.ZERO, BigDecimal.ZERO));
    }
}

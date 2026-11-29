package com.iodev.practicum.service;

import com.iodev.practicum.model.Student;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Petsa at oras ng pag-deploy: Skip = ngayon, tamang format, walang malayong hinaharap, at tugma ang lumang column. */
class DeployDatesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 20, 9, 30, 45);

    @Test
    void skipUsesNowToTheMinute() {
        assertEquals(LocalDateTime.of(2026, 11, 20, 9, 30), DeployDates.resolve(null, NOW));
        assertEquals(LocalDateTime.of(2026, 11, 20, 9, 30), DeployDates.resolve("  ", NOW));
    }

    @Test
    void acceptsDatetimeLocalValues() {
        assertEquals(LocalDateTime.of(2026, 7, 1, 8, 15), DeployDates.resolve("2026-07-01T08:15", NOW));
        assertEquals(LocalDateTime.of(2026, 7, 1, 8, 15), DeployDates.resolve("2026-07-01T08:15:59", NOW));
        assertEquals(LocalDateTime.of(2026, 7, 1, 8, 15), DeployDates.resolve("2026-07-01T08:15:00.000Z", NOW));
        assertEquals(LocalDateTime.of(2026, 7, 1, 0, 0), DeployDates.resolve("2026-07-01", NOW));
    }

    @Test
    void rejectsBadFormat() {
        ActionException e = assertThrows(ActionException.class, () -> DeployDates.resolve("07/01/2026", NOW));
        assertEquals(400, e.getStatus());
    }

    @Test
    void tomorrowIsAllowedButNotLater() {
        assertEquals(LocalDateTime.of(2026, 11, 21, 9, 0), DeployDates.resolve("2026-11-21T09:00", NOW));
        ActionException e = assertThrows(ActionException.class, () -> DeployDates.resolve("2026-11-22T09:31", NOW));
        assertEquals("The deploy date can't be in the future.", e.getMessage());
    }

    @Test
    void rejectsYearsBefore2000() {
        assertThrows(ActionException.class, () -> DeployDates.resolve("1999-12-31T23:59", NOW));
    }

    @Test
    void onlyNewDeploymentsGetANewTime() {
        assertTrue(DeployDates.entersDeployed("Approved"));
        assertTrue(DeployDates.entersDeployed("For Approval"));
        assertTrue(DeployDates.entersDeployed(null));
        assertFalse(DeployDates.entersDeployed("Deployed"));
        assertFalse(DeployDates.entersDeployed(" deployed "));
        assertFalse(DeployDates.entersDeployed("Completed"));
    }

    @Test
    void applyAlsoWritesTheOldDateColumn() {
        Student s = new Student();
        DeployDates.apply(s, LocalDateTime.of(2026, 7, 1, 8, 15));
        assertEquals(LocalDateTime.of(2026, 7, 1, 8, 15), s.getDeployedAt());
        assertEquals("2026-07-01", s.getDeployedDate());
        assertEquals("2026-07-01T08:15", DeployDates.display(s));
    }

    @Test
    void studentsDeployedBeforeThisChangeShowDateOnly() {
        Student s = new Student();
        s.setDeployedDate("2026-06-15");
        assertEquals("2026-06-15", DeployDates.display(s));
        assertNull(DeployDates.display(new Student()));
    }

    @Test
    void trainingPeriodToFallsBackToCompletionOnlyWhenCompleted() {
        Student s = new Student();
        s.setCompletedDate("2026-10-01");
        s.setStatus("Deployed");
        assertNull(TrainingPeriod.to(s));
        s.setStatus("Completed");
        assertEquals("2026-10-01", TrainingPeriod.to(s));
        s.setEndTrainingDate(LocalDate.of(2026, 9, 30));
        assertEquals("2026-09-30", TrainingPeriod.to(s));
    }

    @Test
    void trainingPeriodAcceptsBlankAndAnyValidDate() {
        assertNull(TrainingPeriod.parseOptional(""));
        assertEquals(LocalDate.of(2026, 1, 6), TrainingPeriod.parseOptional("2026-01-06"));
        assertThrows(ActionException.class, () -> TrainingPeriod.parseOptional("2026-13-01"));
        assertThrows(ActionException.class, () -> TrainingPeriod.parseOptional("1990-01-01"));
    }
}

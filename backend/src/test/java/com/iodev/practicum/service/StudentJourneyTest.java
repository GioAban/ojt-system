package com.iodev.practicum.service;

import com.iodev.practicum.service.StudentJourney.Input;
import com.iodev.practicum.service.StudentJourney.Step;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Timeline sa Progress: tamang hakbang ang "current", at walang tapos na hakbang na nilalaktawan. */
class StudentJourneyTest {

    /** Unang letra ng state ng bawat hakbang: d = done, c = current, t = todo */
    private static String states(List<Step> steps) {
        StringBuilder sb = new StringBuilder();
        for (Step s : steps) sb.append(s.state().charAt(0));
        return sb.toString();
    }

    @Test
    void newStudentWaitsForApproval() {
        List<Step> steps = StudentJourney.build(new Input("For Approval", "2026-06-01", false, null, null, 0,
                null, null, null, null));
        assertEquals(8, steps.size());
        assertEquals("dctttttt", states(steps));
        assertEquals("2026-06-01", steps.get(0).date());
    }

    @Test
    void approvedWithPendingApplicationWaitsForAssignment() {
        List<Step> steps = StudentJourney.build(new Input("Approved", null, false, null, null, 2,
                null, null, null, null));
        assertEquals("dddctttt", states(steps));
        assertEquals("2 pending applications", steps.get(2).detail());
    }

    @Test
    void approvedWithoutApplicationIsAskedToApply() {
        List<Step> steps = StudentJourney.build(new Input("Approved", null, false, null, null, 0,
                null, null, null, null));
        assertEquals("ddcttttt", states(steps));
    }

    @Test
    void deployedShowsCompanyAndEvaluationState() {
        List<Step> steps = StudentJourney.build(new Input("Deployed", null, true, "Acme", "HR", 0,
                "2026-07-01", "FOR_CHECKING", null, null));
        assertEquals("dddddctt", states(steps));
        assertEquals("Acme – HR", steps.get(3).detail());
        assertEquals("2026-07-01", steps.get(4).date());
        assertEquals("Turned in, waiting for checking", steps.get(5).detail());
        assertEquals("Not open yet", steps.get(6).detail());
    }

    @Test
    void placeholderDepartmentIsHidden() {
        List<Step> steps = StudentJourney.build(new Input("Deployed", null, true, "Acme", "N/A", 0,
                null, null, null, null));
        assertEquals("Acme", steps.get(3).detail());
    }

    @Test
    void completedIsAllDone() {
        List<Step> steps = StudentJourney.build(new Input("Completed", null, true, "Acme", "HR", 0,
                "2026-07-01", "CHECKED", "CHECKED", "2026-10-01"));
        assertEquals("dddddddd", states(steps));
        assertEquals("2026-10-01", steps.get(7).date());
    }

    @Test
    void completionDateHiddenUntilCompleted() {
        List<Step> steps = StudentJourney.build(new Input("Deployed", null, true, "Acme", null, 0,
                null, "CHECKED", "CHECKED", "2026-10-01"));
        assertNull(steps.get(7).date());
        assertEquals("current", steps.get(7).state());
    }
}

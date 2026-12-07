package com.iodev.practicum.service;

import com.iodev.practicum.service.StudentJourney.Input;
import com.iodev.practicum.service.StudentJourney.Step;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
        List<Step> steps = StudentJourney.build(new Input("For Approval", "2026-06-01", false, null, null, null, null, null, null));
        assertEquals(7, steps.size());
        assertEquals("dcttttt", states(steps));
        assertEquals("2026-06-01", steps.get(0).date());
    }

    @Test
    void approvedWaitsForTheCoordinator() {
        List<Step> steps = StudentJourney.build(new Input("Approved", null, false, null, null, null, null, null, null));
        assertEquals("ddctttt", states(steps));
        assertEquals("Your coordinator will assign your company.", steps.get(2).detail());
        // Batch 19: wala nang hakbang na "Applied to companies"
        assertTrue(steps.stream().noneMatch(st -> st.key().equals("applied")));
    }

    @Test
    void deployedShowsCompanyAndEvaluationState() {
        List<Step> steps = StudentJourney.build(new Input("Deployed", null, true, "Acme", "HR", "2026-07-01", "FOR_CHECKING", null, null));
        assertEquals("ddddctt", states(steps));
        assertEquals("Acme – HR", steps.get(2).detail());
        assertEquals("2026-07-01", steps.get(3).date());
        assertEquals("Turned in, waiting for checking", steps.get(4).detail());
        assertEquals("Not open yet", steps.get(5).detail());
    }

    @Test
    void placeholderDepartmentIsHidden() {
        List<Step> steps = StudentJourney.build(new Input("Deployed", null, true, "Acme", "N/A", null, null, null, null));
        assertEquals("Acme", steps.get(2).detail());
    }

    @Test
    void completedIsAllDone() {
        List<Step> steps = StudentJourney.build(new Input("Completed", null, true, "Acme", "HR", "2026-07-01", "CHECKED", "CHECKED", "2026-10-01"));
        assertEquals("ddddddd", states(steps));
        assertEquals("2026-10-01", steps.get(6).date());
    }

    @Test
    void completionDateHiddenUntilCompleted() {
        List<Step> steps = StudentJourney.build(new Input("Deployed", null, true, "Acme", null, null, "CHECKED", "CHECKED", "2026-10-01"));
        assertNull(steps.get(6).date());
        assertEquals("current", steps.get(6).state());
    }
}

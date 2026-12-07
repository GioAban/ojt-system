package com.iodev.practicum.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Timeline ng student sa Progress: mula pagrehistro hanggang matapos ang OJT.
 * Walang database rito (sinusubok sa StudentJourneyTest); ang datos ay galing sa StudentProgressController.
 */
public final class StudentJourney {

    /** state: done, current, todo */
    public record Step(String key, String label, String state, String date, String detail) {}

    /** Ang kailangang datos. Ang status ng evaluation ay ASSIGNED / FOR_CHECKING / CHECKED / INVALID, o null kung wala */
    public record Input(String status, String registeredAt, boolean hasCompany, String company, String department,
                        String deployedAt, String midtermKey, String finalKey,
                        String completedAt) {}

    private StudentJourney() {}

    public static List<Step> build(Input in) {
        String status = in.status() == null ? "" : in.status().trim().toLowerCase(Locale.ROOT);
        boolean completed = status.equals("completed");
        boolean deployed = completed || status.equals("deployed");
        boolean approved = deployed || status.equals("approved");

        String companyLine = in.company() == null || in.company().isBlank() ? null
                : in.company().trim() + (SupervisorResolver.isPlaceholderDepartment(in.department()) ? ""
                        : " – " + in.department().trim());

        List<Step> steps = new ArrayList<>();
        steps.add(step("registered", "Registered", true, in.registeredAt(), null));
        steps.add(step("approved", "Approved by coordinator", approved, null, null));
        // Batch 19: wala nang "Applied to companies"; ang coordinator na ang naglalagay ng student sa company
        steps.add(step("assigned", "Assigned to company", in.hasCompany(), null,
                in.hasCompany() ? companyLine : approved ? "Your coordinator will assign your company." : null));
        steps.add(step("deployed", "Deployed", deployed, deployed ? in.deployedAt() : null, null));
        steps.add(step("midterm", "Midterm evaluation", "CHECKED".equals(in.midtermKey()), null,
                deployed ? evaluationLabel(in.midtermKey()) : null));
        steps.add(step("final", "Final evaluation", "CHECKED".equals(in.finalKey()), null,
                deployed ? evaluationLabel(in.finalKey()) : null));
        steps.add(step("completed", "Completed", completed, completed ? in.completedAt() : null, null));

        // Ang unang hindi pa tapos ang "current"; ang mga kasunod ay "todo"
        List<Step> out = new ArrayList<>();
        boolean currentSet = false;
        for (Step s : steps) {
            if (s.state().equals("done")) {
                out.add(s);
            } else if (!currentSet) {
                out.add(new Step(s.key(), s.label(), "current", s.date(), s.detail()));
                currentSet = true;
            } else {
                out.add(s);
            }
        }
        return out;
    }

    static String evaluationLabel(String key) {
        if (key == null) return "Not open yet";
        return switch (key) {
            case "CHECKED" -> "Checked";
            case "FOR_CHECKING" -> "Turned in, waiting for checking";
            case "INVALID" -> "Returned, submit it again";
            default -> "Not turned in yet";
        };
    }

    private static Step step(String key, String label, boolean done, String date, String detail) {
        return new Step(key, label, done ? "done" : "todo", blank(date) ? null : date, detail);
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank();
    }
}

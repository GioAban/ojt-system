package com.iodev.practicum.service;

import com.iodev.practicum.model.DocumentRequirement;
import com.iodev.practicum.model.Student;

import java.util.Locale;

/**
 * Batch 21: ang IISANG tuntunin kung para kanino ang isang requirement ("Who needs this?").
 * ALL = lahat (default; ganito ang lahat ng lumang requirement), FEMALE = babae lang, MALE = lalaki lang.
 * Ang student na walang kasarian (o iba ang halaga) ay para lang sa ALL.
 * Lahat ng naglilista o nagbibilang ng requirement ay dito dumadaan (Java: appliesTo, SQL: sqlApplies).
 * Kung magkakaroon ng "copy requirements" sa ibang semester, KOPYAHIN din ang applies_to.
 */
public final class RequirementAudience {

    public static final String ALL = "ALL";
    public static final String FEMALE = "FEMALE";
    public static final String MALE = "MALE";

    /** Ang mensahe kapag binago ang status ng student na hindi kailangan ang requirement */
    public static final String NOT_REQUIRED = "Not required for this student.";

    private RequirementAudience() {}

    /** null, blangko o hindi kilala -> ALL */
    public static String audience(DocumentRequirement r) {
        return r == null ? ALL : normalize(r.getAppliesTo());
    }

    public static String normalize(String raw) {
        String v = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        return FEMALE.equals(v) || MALE.equals(v) ? v : ALL;
    }

    /** Para sa pagpili ng coordinator: null/blangko = ALL; ibang halaga = null (mali) */
    public static String parse(String raw) {
        String v = raw == null ? "" : raw.trim().toUpperCase(Locale.ROOT);
        if (v.isEmpty() || ALL.equals(v)) return ALL;
        if (FEMALE.equals(v) || MALE.equals(v)) return v;
        return null;
    }

    /** "FEMALE", "MALE" o null (walang kasarian / iba) */
    public static String sexOf(Student s) {
        String g = s == null || s.getGender() == null ? "" : s.getGender().trim().toLowerCase(Locale.ROOT);
        if (g.equals("female") || g.equals("f")) return FEMALE;
        if (g.equals("male") || g.equals("m")) return MALE;
        return null;
    }

    public static boolean appliesTo(DocumentRequirement r, Student s) {
        String a = audience(r);
        return ALL.equals(a) || a.equals(sexOf(s));
    }

    public static boolean restricted(DocumentRequirement r) {
        return !ALL.equals(audience(r));
    }

    /** Parehong tuntunin para sa native SQL. r = alias ng document_requirements, s = alias ng students. */
    public static String sqlApplies(String r, String s) {
        String g = "LOWER(TRIM(COALESCE(" + s + ".gender, '')))";
        String a = "UPPER(TRIM(COALESCE(" + r + ".applies_to, 'ALL')))";
        return "(" + a + " NOT IN ('FEMALE', 'MALE') OR (" + a + " = 'FEMALE' AND " + g + " IN ('female', 'f')) OR ("
                + a + " = 'MALE' AND " + g + " IN ('male', 'm')))";
    }

    public static String label(String audience) {
        return switch (normalize(audience)) {
            case FEMALE -> "Female only";
            case MALE -> "Male only";
            default -> "Everyone";
        };
    }
}

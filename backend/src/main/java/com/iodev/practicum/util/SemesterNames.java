package com.iodev.practicum.util;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Batch 24: ang pangalan ng semester. Iisang column pa rin (semesters.semester) na may buong pangalan:
 * "1st Semester 2025-2026", "2nd Semester …", "Midyear …", o (bago) "Other": "<sariling teksto> 2025-2026".
 * Ang taon ay laging nasa dulo, kaya pareho ang basa ng SchoolYears at ng Annex forms (term = ang teksto).
 */
public final class SemesterNames {

    public static final List<String> STANDARD = List.of("1st Semester", "2nd Semester", "Midyear");
    public static final int OTHER_MIN = 2;
    public static final int OTHER_MAX = 40;

    private static final Pattern FULL = Pattern.compile("^(.+) (\\d{4})-(\\d{4})$");
    private static final Pattern ALLOWED = Pattern.compile("^[\\p{L}\\p{N} \\-'.()&/]+$");
    private static final Pattern YEAR_INSIDE = Pattern.compile("\\d{4}\\s*[-–]\\s*\\d{4}");

    /** Ang resulta: ang ayos na pangalan, o ang mensahe ng mali */
    public record Result(String name, String error) {
        public boolean ok() { return error == null; }
    }

    private SemesterNames() {}

    /** Trim at isang espasyo lang sa pagitan */
    public static String normalize(String raw) {
        return raw == null ? "" : raw.trim().replaceAll("\\s+", " ");
    }

    /** Sinusuri ang buong pangalan ("<term o teksto> YYYY-YYYY") */
    public static Result check(String raw) {
        String name = normalize(raw);
        Matcher m = FULL.matcher(name);
        if (!m.matches()) {
            return new Result(null, "Semester must look like \"1st Semester 2025-2026\", \"2nd Semester 2025-2026\", "
                    + "\"Midyear 2025-2026\", or your own name followed by the school year.");
        }
        String term = m.group(1).trim();
        int start = Integer.parseInt(m.group(2));
        int end = Integer.parseInt(m.group(3));
        if (start < 2000 || start > 2100) return new Result(null, "Enter a valid start year (2000–2100).");
        if (end != start + 1) return new Result(null, "The end year must be one year after the start year.");

        String standard = standardTerm(term);
        if (standard != null) return new Result(standard + " " + start + "-" + end, null);

        String otherError = otherError(term);
        if (otherError != null) return new Result(null, otherError);
        return new Result(term + " " + start + "-" + end, null);
    }

    /** Ang mali sa teksto ng "Other" (null kung tama). Pareho sa lib/semesterName.ts. */
    public static String otherError(String raw) {
        String t = normalize(raw);
        if (t.isEmpty()) return "Type a name for this semester.";
        if (t.length() < OTHER_MIN) return "The name is too short (at least " + OTHER_MIN + " characters).";
        if (t.length() > OTHER_MAX) return "The name is too long (up to " + OTHER_MAX + " characters).";
        if (YEAR_INSIDE.matcher(t).find()) return "Leave the school year out; it is added from the start year.";
        if (!ALLOWED.matcher(t).matches()) return "Use letters, numbers, spaces and - ' . ( ) & / only.";
        if (standardTerm(t) != null) return "Choose \"" + standardTerm(t) + "\" instead of Other.";
        if (t.equalsIgnoreCase("Other")) return "Type the name of the semester, not \"Other\".";
        return null;
    }

    /** "1st semester" → "1st Semester"; null kung hindi isa sa tatlo */
    static String standardTerm(String term) {
        String t = normalize(term).toLowerCase(Locale.ROOT);
        for (String s : STANDARD) if (s.toLowerCase(Locale.ROOT).equals(t)) return s;
        return null;
    }
}

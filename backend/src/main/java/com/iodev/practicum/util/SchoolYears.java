package com.iodev.practicum.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * School year mula sa pangalan ng semester (hal. "First Semester, 2025-2026" -> "2025-2026"). Walang hiwalay na
 * column ang semester, kaya ito ang iisang tuntunin para sa reports at Analytics. Ang hindi mabasa ay
 * "Unspecified school year": hindi ito tinatapon, kasama pa rin sa All time.
 */
public final class SchoolYears {

    public static final Pattern PATTERN = Pattern.compile("(\\d{4})\\s*[-–]\\s*(\\d{4})");
    public static final String UNSPECIFIED = "unspecified";
    public static final String UNSPECIFIED_LABEL = "Unspecified school year";

    private SchoolYears() {}

    /** "2025-2026", o null kapag walang taon sa pangalan */
    public static String of(String semesterName) {
        if (semesterName == null) return null;
        Matcher m = PATTERN.matcher(semesterName);
        return m.find() ? m.group(1) + "-" + m.group(2) : null;
    }

    /** Ang key ng grupo: ang taon, o "unspecified" */
    public static String key(String semesterName) {
        String y = of(semesterName);
        return y == null ? UNSPECIFIED : y;
    }

    /** "SY 2025–2026" o "Unspecified school year" */
    public static String label(String key) {
        if (key == null || UNSPECIFIED.equals(key)) return UNSPECIFIED_LABEL;
        return "SY " + key.replace("-", "–");
    }
}

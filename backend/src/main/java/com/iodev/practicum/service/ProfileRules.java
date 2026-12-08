package com.iodev.practicum.service;

import com.iodev.practicum.util.ContactNumbers;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Batch 27: mga patakaran ng Profile ng coordinator at ng director (kapareho ng lib/staffProfile.ts sa frontend).
 * Pangalan: 2–100, mga titik (anumang wika), espasyo at . , ' - lang. Posisyon: hanggang 100, walang < >.
 * Contact: ang patakaran ng student (ContactNumbers), hanggang 5, isa bawat linya kapag naka-save.
 */
public final class ProfileRules {

    public static final int NAME_MIN = 2;
    public static final int NAME_MAX = 100;
    public static final int POSITION_MAX = 100;
    /** Haba ng directors.contact (dati nang column) */
    public static final int DIRECTOR_CONTACT_MAX = 255;

    public static final String NAME_REQUIRED = "Enter your full name.";
    public static final String NAME_SHORT = "Your name must be at least " + NAME_MIN + " characters.";
    public static final String NAME_LONG = "Your name can be up to " + NAME_MAX + " characters.";
    public static final String NAME_CHARS = "Use letters, spaces and . , ' - only.";
    public static final String POSITION_LONG = "Position can be up to " + POSITION_MAX + " characters.";
    public static final String NO_ANGLE = "Don't use < or >.";
    public static final String DIRECTOR_CONTACTS_LONG = "These numbers are too long together (max " + DIRECTOR_CONTACT_MAX + " characters).";

    private static final Pattern NAME = Pattern.compile("^[\\p{L}\\p{M} .,'’-]+$");
    private static final Pattern LETTER = Pattern.compile("\\p{L}");

    private ProfileRules() {}

    public static String collapse(String v) {
        return v == null ? "" : v.replace('\u00A0', ' ').trim().replaceAll("\\s+", " ");
    }

    /** null = ayos */
    public static String nameProblem(String cleaned) {
        if (cleaned.isEmpty()) return NAME_REQUIRED;
        if (cleaned.length() < NAME_MIN) return NAME_SHORT;
        if (cleaned.length() > NAME_MAX) return NAME_LONG;
        if (!NAME.matcher(cleaned).matches() || !LETTER.matcher(cleaned).find()) return NAME_CHARS;
        return null;
    }

    /** null = ayos */
    public static String positionProblem(String cleaned) {
        if (cleaned.contains("<") || cleaned.contains(">")) return NO_ANGLE;
        if (cleaned.length() > POSITION_MAX) return POSITION_LONG;
        return null;
    }

    /** Nililinis ang mga contact (naghahagis ng ActionException na may mensahe kapag mali) */
    public static List<String> contacts(List<String> raw) {
        return ContactNumbers.clean(raw == null ? List.of() : raw, ContactNumbers.MAX);
    }

    /** Isang column: isa bawat linya; null kapag wala */
    public static String join(List<String> cleaned) {
        return cleaned.isEmpty() ? null : String.join("\n", cleaned);
    }

    public static List<String> split(String stored) {
        List<String> out = new ArrayList<>();
        if (stored == null) return out;
        for (String line : stored.split("\n")) {
            String v = line.trim();
            if (!v.isEmpty()) out.add(v);
        }
        return out;
    }
}

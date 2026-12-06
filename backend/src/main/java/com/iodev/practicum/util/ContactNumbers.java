package com.iodev.practicum.util;

import com.iodev.practicum.model.Student;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.SupervisorResolver;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Mga contact number ng student. Ang students.contact ay ang pangunahin (una), kaya gumagana pa rin ang lahat ng
 * report, export at screen na iisang numero ang binabasa. Ang iba ay nasa students.other_contacts, isa bawat linya.
 * Hanggang 5 lahat, walang doble, trim. Bawat numero: parehong tuntunin ng dati (malayang teksto, hanggang 255).
 */
public final class ContactNumbers {

    /** Pinakamarami sa kabuuan (Profile, drawer, import) */
    public static final int MAX = 5;
    /** Pinakamarami sa setup page */
    public static final int SETUP_MAX = 3;
    /** Panghiwalay kapag pinagsama sa isang cell (export, listahan) */
    public static final String SEPARATOR = " / ";
    public static final String TOO_MANY = "You can add up to " + MAX + " contact numbers.";
    public static final String KEPT_FIRST = "Only the first " + MAX + " numbers were kept.";

    private ContactNumbers() {}

    /** Lahat ng numero ng student: ang pangunahin muna, saka ang iba */
    public static List<String> of(Student s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        String primary = SupervisorResolver.cleanContact(s.getContact());
        if (!primary.isEmpty()) out.add(primary);
        if (s.getOtherContacts() != null) {
            for (String line : s.getOtherContacts().split("\n")) {
                String v = line.trim();
                if (!v.isEmpty()) out.add(v);
            }
        }
        return out;
    }

    /** Pinagsama para sa isang cell: "0917 123 4567 / 0928 765 4321"; null kapag wala */
    public static String joined(Student s) {
        List<String> all = of(s);
        return all.isEmpty() ? null : String.join(SEPARATOR, all);
    }

    /** Hinahati ang isang cell ng import: "0917 123 4567 / 0928 765 4321" (panghiwalay na /, comma o ;) */
    public static List<String> split(String raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) return out;
        for (String part : raw.split("[/,;]")) {
            String v = SupervisorResolver.cleanContact(part);
            if (!v.isEmpty()) out.add(v);
        }
        return out;
    }

    /**
     * Sinusuri at nililinis ang listahan (trim, walang laman ay inaalis, walang doble). Naghahagis ng
     * ActionException 400 na may malinaw na mensahe; max = pinakamarami (MAX o SETUP_MAX).
     */
    public static List<String> clean(List<String> raw, int max) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        if (raw == null) return out;
        int position = 0;
        for (String r : raw) {
            position++;
            String v = SupervisorResolver.cleanContact(r);
            if (v.isEmpty()) continue;
            if (v.contains("\n") || v.contains("\r")) {
                throw ActionException.bad("Put each contact number in its own box.");
            }
            if (v.length() > SupervisorResolver.CONTACT_MAX) {
                throw ActionException.bad("Contact number " + position + " is too long (max "
                        + SupervisorResolver.CONTACT_MAX + " characters).");
            }
            if (!seen.add(key(v))) continue;
            out.add(v);
        }
        if (out.size() > max) {
            throw ActionException.bad(max == MAX ? TOO_MANY : "You can add up to " + max + " contact numbers here.");
        }
        return out;
    }

    /** Inilalagay sa student: ang una ang pangunahin (contact), ang iba sa other_contacts */
    public static void apply(Student s, List<String> cleaned) {
        s.setContact(cleaned.isEmpty() ? null : cleaned.get(0));
        s.setOtherContacts(cleaned.size() <= 1 ? null : String.join("\n", cleaned.subList(1, cleaned.size())));
    }

    /** Para sa paghahambing ng doble: mga digit lang kapag mayroon ("0917 123 4567" = "09171234567") */
    private static String key(String v) {
        String digits = v.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? v.toLowerCase() : digits;
    }
}

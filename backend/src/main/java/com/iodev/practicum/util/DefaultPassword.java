package com.iodev.practicum.util;

import com.iodev.practicum.model.Student;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Batch 16: pansamantalang (default) password ng student = Student ID + unang letra ng FIRST name + unang letra ng
 * LAST name, lahat MALAKING titik. Halimbawa: 2021-00123, Juan Carlos, Dela Cruz -> 2021-00123JD.
 *
 * Paano binabasa ang pangalan:
 * - Ang unang LETRA ng field (nilalaktawan ang tuldok, kudlit, numero). "Ma. Cristina" -> M.
 * - Kasama ang unlapi ng apelyido kung paano isinulat: "De la Cruz" / "dela Cruz" -> D. Ang Jr./III ay hindi
 *   nakakaapekto dahil nasa dulo ito.
 * - Inaalis ang tuldik (É -> E) at ang Ñ ay nagiging N. Hindi ginagamit ang middle name.
 * - Ang Student ID ay naka-trim at naka-MALAKING titik din.
 * Kapag walang letra ang pangalan, walang maibibigay na initial (sinasalo ito ng pagsusuri ng import).
 */
public final class DefaultPassword {

    private DefaultPassword() {}

    public static String of(Student s) {
        return of(s.getStudentNumber(), s.getFirstname(), s.getLastname());
    }

    public static String of(String studentNumber, String firstName, String lastName) {
        String id = studentNumber == null ? "" : studentNumber.trim().toUpperCase(Locale.ROOT);
        return id + initial(firstName) + initial(lastName);
    }

    /** Unang letra (A-Z) ng pangalan; "" kapag wala */
    public static String initial(String name) {
        if (name == null) return "";
        String folded = fold(name.trim());
        for (int i = 0; i < folded.length(); i++) {
            char c = folded.charAt(i);
            if (c >= 'A' && c <= 'Z') return String.valueOf(c);
        }
        return "";
    }

    /** May magagamit na letra ang pangalan (para sa initial ng default password) */
    public static boolean hasLetter(String name) {
        return !initial(name).isEmpty();
    }

    /** Ñ -> N, É -> E, atbp.; malaking titik */
    static String fold(String text) {
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        StringBuilder out = new StringBuilder(decomposed.length());
        for (int i = 0; i < decomposed.length(); i++) {
            char c = decomposed.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            out.append(c);
        }
        return out.toString().toUpperCase(Locale.ROOT);
    }

    /**
     * Tumutugma ba ang itinype sa pansamantalang password na naka-hash. Eksakto muna; kapag hindi, ang naka-trim at
     * naka-malaking-titik na bersyon (para hindi maipit ang student sa maliit na titik). Para lang ito sa account na
     * pansamantalang password pa ang gamit; ang sariling password ay eksakto (case-sensitive) gaya ng dati.
     */
    public static boolean matchesTemporary(PasswordEncoder encoder, String typed, String hash) {
        if (typed == null || hash == null || hash.isEmpty()) return false;
        if (encoder.matches(typed, hash)) return true;
        String forgiving = typed.trim().toUpperCase(Locale.ROOT);
        return !forgiving.equals(typed) && encoder.matches(forgiving, hash);
    }

    /** Ang itinype ba ay ang default password mismo ng student (walang hash; para sa "nagamit na" na mensahe) */
    public static boolean isDefaultOf(Student s, String typed) {
        if (typed == null) return false;
        String expected = of(s);
        return expected.length() > 2 && expected.equals(typed.trim().toUpperCase(Locale.ROOT));
    }

    /** Ang tuntunin sa salita, para sa coordinator at student (hindi kailanman ang mismong password) */
    public static final String RULE = "Student ID + the first letter of the first name + the first letter of the "
            + "last name, in capital letters";
}

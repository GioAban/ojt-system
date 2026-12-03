package com.iodev.practicum.service.excel;

import java.util.regex.Pattern;

/**
 * Batch 13: iisang tuntunin laban sa formula injection para sa CSV at Excel na export.
 *
 * <p>Ang halagang nagsisimula sa = + - @ (o TAB/CR, pati kapag may espasyo sa unahan) ay maaaring basahin ng
 * spreadsheet bilang formula. Hindi ito ginagalaw kapag ang BUONG halaga ay mukhang numero ng telepono (mga digit,
 * espasyo, gitling, panaklong, at + sa unahan lang), hal. "+63 917 123 4567" o "(075) 607-3580".</p>
 */
public final class SafeText {

    private SafeText() {}

    /** Mga digit, espasyo, gitling, panaklong; + sa unahan lang; may kahit isang digit */
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9 ()\\-]*[0-9][0-9 ()\\-]*$");

    /** true kapag kailangang i-neutralize (hindi ligtas na iwan) */
    public static boolean risky(String v) {
        if (v == null || v.isEmpty()) return false;
        int i = 0;
        while (i < v.length() && v.charAt(i) == ' ') i++;
        if (i == v.length()) return false;
        char c = v.charAt(i);
        boolean trigger = c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r'
                || v.charAt(0) == '\t' || v.charAt(0) == '\r';
        if (!trigger) return false;
        return !isPhone(v.trim());
    }

    public static boolean isPhone(String v) {
        return v != null && PHONE.matcher(v).matches();
    }

    /** Para sa CSV: may ' sa unahan kapag delikado (hindi na ito mababasa bilang formula) */
    public static String forCsv(String v) {
        return risky(v) ? "'" + v : v;
    }
}

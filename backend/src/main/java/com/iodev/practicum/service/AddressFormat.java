package com.iodev.practicum.service;

import com.iodev.practicum.model.AddressParts;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Batch 29: ang pormal na anyo ng address, hal. "123 Rizal St., Brgy. Poblacion, Urdaneta City, Pangasinan 2428".
 * Kapareho ng frontend (lib/address.ts); iisang listahan ng kaso ang sinusubok ng dalawa
 * (src/test/resources/batch29/address-format-cases.json).
 * - Trim at iisang espasyo lang; walang dobleng kuwit; nilalaktawan ang walang laman.
 * - "Brgy." sa unahan ng barangay (ang "Barangay 123", "Bgy. X" at "Brgy X" ay nagiging "Brgy. 123", "Brgy. X").
 * - "City of X" ay "X City" (maliban kung nagtatapos na sa "City").
 * - Hindi binabago ang malaki o maliit na titik: ang pangalan sa PSGC at ang tinype ay ginagamit nang ganoon.
 */
public final class AddressFormat {

    private AddressFormat() {}

    private static final Pattern BRGY = Pattern.compile("^(?:barangay|brgy|bgy)\\.?\\s+(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CITY_OF = Pattern.compile("^city\\s+of\\s+(.+)$", Pattern.CASE_INSENSITIVE);

    /** Trim, iisang espasyo, walang kuwit sa unahan o hulihan, at walang paulit-ulit na kuwit */
    public static String clean(String v) {
        if (v == null) return "";
        String s = v.replace('\u00a0', ' ').replaceAll("\\s+", " ").trim();
        s = s.replaceAll("\\s*,(\\s*,)+", ",").replaceAll("\\s*,\\s*", ", ");
        s = s.replaceAll("^[,\\s]+", "").replaceAll("[,\\s]+$", "");
        return s;
    }

    /** "City of Urdaneta" → "Urdaneta City"; "Quezon City" at mga munisipyo ay ganoon pa rin */
    public static String cityDisplay(String official) {
        String s = clean(official);
        Matcher m = CITY_OF.matcher(s);
        if (!m.matches()) return s;
        String rest = m.group(1).trim();
        return rest.toLowerCase(Locale.ROOT).endsWith("city") ? rest : rest + " City";
    }

    /** "Poblacion" → "Brgy. Poblacion"; "Barangay 123" → "Brgy. 123" */
    public static String barangayDisplay(String name) {
        String s = clean(name);
        if (s.isEmpty()) return "";
        Matcher m = BRGY.matcher(s);
        return "Brgy. " + (m.matches() ? m.group(1).trim() : s);
    }

    public static String format(String street, String barangay, String city, String province, String zip) {
        List<String> parts = new ArrayList<>();
        String st = clean(street);
        if (!st.isEmpty()) parts.add(st);
        String b = barangayDisplay(barangay);
        if (!b.isEmpty()) parts.add(b);
        String c = cityDisplay(city);
        if (!c.isEmpty()) parts.add(c);
        String p = clean(province);
        if (!p.isEmpty()) parts.add(p);
        String z = clean(zip);
        String out = String.join(", ", parts);
        if (!z.isEmpty()) out = out.isEmpty() ? z : out + " " + z;
        return out;
    }

    public static String format(AddressParts a) {
        if (a == null) return "";
        return format(a.getStreet(), a.getBarangay(), a.getCity(), a.getProvince(), a.getZip());
    }

    /** "City, Province" para sa lumang field na location ng company */
    public static String location(AddressParts a) {
        if (a == null) return "";
        String c = cityDisplay(a.getCity());
        String p = clean(a.getProvince());
        return c.isEmpty() ? p : p.isEmpty() ? c : c + ", " + p;
    }

    /**
     * Bahagi-bahagi pa ba ang address: may mga bahagi at tugma pa sila sa ipinapakitang teksto. Kapag binago ng iba
     * (hal. ng lumang bersyon pagkatapos ng rollback) ang "address", lumang teksto na ang turing.
     */
    public static boolean isStructured(AddressParts a, String address) {
        if (a == null || a.isEmpty() || a.getCityCode() == null) return false;
        return format(a).equals(clean(address));
    }
}

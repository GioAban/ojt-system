package com.iodev.practicum.service;

import com.iodev.practicum.model.AddressParts;

import java.util.regex.Pattern;

/**
 * Batch 29: iisang pagsusuri ng address para sa lahat ng nagsusulat (company at student).
 * Hindi pinagkakatiwalaan ang dropdown: ang mga pangalan ay kinukuha sa listahan (PsgcList) gamit ang code, at
 * sinusuri na ang city ay nasa province at ang barangay ay nasa city.
 *
 * Tatlong kalalabasan (Change):
 * - KEEP: walang ipinadalang bahagi at ang teksto ay hindi binago (o hindi ipinadala). Hindi ginagalaw ang address,
 *   kaya ang pag-edit ng ibang field ng lumang company o student ay hindi pinipilit ang bagong address.
 * - STRUCTURED: bahagi-bahaging address; ang "address" ay nagiging ang pormal na teksto (AddressFormat).
 * - TEXT: buong address na tinype (coordinator lang, Q5); binubura ang mga bahagi.
 */
public final class AddressRules {

    private AddressRules() {}

    /** Ang ipinapadala ng form. Ang barangay ay ang tinype lang kapag walang barangayCode ("isn't listed"). */
    public record Input(String street, String provinceCode, String cityCode, String barangayCode, String barangay,
                        String zip) {}

    public enum Kind { KEEP, STRUCTURED, TEXT }

    /** Ang ipinapadala sa frontend para punan ang form; null kapag lumang tinype na address (ipinapakita ang nudge) */
    public record View(String street, String provinceCode, String province, String cityCode, String city,
                       String barangayCode, String barangay, String zip) {}

    public static View view(AddressParts a, String address) {
        if (!AddressFormat.isStructured(a, address)) return null;
        return new View(a.getStreet(), a.getProvinceCode(), a.getProvince(), a.getCityCode(), a.getCity(),
                a.getBarangayCode(), a.getBarangay(), a.getZip());
    }

    public record Change(Kind kind, AddressParts parts, String text) {
        public static final Change KEEP = new Change(Kind.KEEP, null, null);
    }

    public static final int STREET_MAX = 150;
    public static final int BARANGAY_MAX = 120;
    public static final int TEXT_MAX = 255;
    private static final Pattern ZIP = Pattern.compile("^\\d{4}$");

    /**
     * @param prefix    hal. "address" → mga key ng error na addressStreet, addressProvince, addressCity,
     *                  addressBarangay, addressZip at address (para sa teksto)
     * @param current   ang kasalukuyang address (null kapag bago)
     * @param allowText puwede ang buong tinype na address (coordinator lang)
     * @param required  kailangang may address
     */
    public static Change resolve(PsgcList list, FieldErrors e, String prefix, Input parts, String text, String current,
                                 boolean allowText, boolean required) {
        if (parts != null) return structured(list, e, prefix, parts);
        String t = AddressFormat.clean(text);
        String cur = AddressFormat.clean(current);
        if (text == null || t.equals(cur)) {
            if (required && cur.isEmpty()) e.add(prefix + "Province", "Choose the province.");
            return Change.KEEP;
        }
        if (!allowText) {
            e.add(prefix + "Province", "Choose the province, city / municipality and barangay.");
            return Change.KEEP;
        }
        if (t.isEmpty()) {
            if (required) e.add(prefix, "Enter the address.");
            else return new Change(Kind.TEXT, null, null);
        } else if (t.length() > TEXT_MAX) {
            e.add(prefix, "The address is too long (max " + TEXT_MAX + " characters).");
        } else if (SupervisorResolver.hasAngle(t)) {
            e.add(prefix, SupervisorResolver.NO_ANGLE);
        }
        return new Change(Kind.TEXT, null, t);
    }

    private static Change structured(PsgcList list, FieldErrors out, String prefix, Input in) {
        // Sariling listahan ng error: puwedeng may error na ang ibang field ng form sa "out"
        FieldErrors e = new FieldErrors();
        Change c = structuredInto(list, e, prefix, in);
        e.map().forEach(out::add);
        return c;
    }

    private static Change structuredInto(PsgcList list, FieldErrors e, String prefix, Input in) {
        if (!list.available()) {
            e.add(prefix + "Province", "The list of places isn't available right now. Please try again later.");
            return Change.KEEP;
        }
        String street = AddressFormat.clean(in.street());
        String zip = AddressFormat.clean(in.zip());
        PsgcList.Place province = list.province(trim(in.provinceCode()));
        PsgcList.Place city = list.city(trim(in.cityCode()));
        PsgcList.Place barangay = list.barangay(trim(in.barangayCode()));
        String typedBarangay = AddressFormat.clean(in.barangay());

        if (street.length() > STREET_MAX) e.add(prefix + "Street", "Keep it under " + STREET_MAX + " characters.");
        else if (SupervisorResolver.hasAngle(street)) e.add(prefix + "Street", SupervisorResolver.NO_ANGLE);

        if (province == null) e.add(prefix + "Province", "Choose the province.");
        if (city == null || (province != null && !province.code().equals(city.parentCode()))) {
            e.add(prefix + "City", "Choose the city or municipality.");
            city = null;
        }
        boolean typed = trim(in.barangayCode()) == null;
        if (typed) {
            if (typedBarangay.isEmpty()) e.add(prefix + "Barangay", "Choose the barangay.");
            else if (typedBarangay.length() > BARANGAY_MAX) e.add(prefix + "Barangay", "Keep it under " + BARANGAY_MAX + " characters.");
            else if (SupervisorResolver.hasAngle(typedBarangay)) e.add(prefix + "Barangay", SupervisorResolver.NO_ANGLE);
        } else if (barangay == null || (city != null && !city.code().equals(barangay.parentCode()))) {
            e.add(prefix + "Barangay", "Choose the barangay.");
        }
        if (!zip.isEmpty() && !ZIP.matcher(zip).matches()) e.add(prefix + "Zip", "Enter the 4-digit ZIP code, or leave it blank.");
        if (!e.isEmpty()) return Change.KEEP;

        AddressParts parts = new AddressParts(street.isEmpty() ? null : street,
                typed ? typedBarangay : barangay.name(), typed ? null : barangay.code(),
                city.name(), city.code(), province.name(), province.code(), zip.isEmpty() ? null : zip);
        String formatted = AddressFormat.format(parts);
        if (formatted.length() > TEXT_MAX) {
            e.add(prefix + "Street", "The full address is too long. Shorten the street.");
            return Change.KEEP;
        }
        return new Change(Kind.STRUCTURED, parts, formatted);
    }

    /** Inilalapat sa company. Bahagi-bahagi: ang location ay nagiging "City, Province" (Q8). */
    public static void applyTo(com.iodev.practicum.model.Company c, Change ch) {
        switch (ch.kind()) {
            case STRUCTURED -> {
                c.setAddressParts(ch.parts());
                c.setAddress(ch.text());
                c.setLocation(AddressFormat.location(ch.parts()));
            }
            case TEXT -> {
                c.setAddressParts(null);
                c.setAddress(ch.text());
            }
            case KEEP -> { }
        }
    }

    public static void applyTo(com.iodev.practicum.model.Student st, Change ch) {
        switch (ch.kind()) {
            case STRUCTURED -> {
                st.setAddressParts(ch.parts());
                st.setAddress(ch.text());
            }
            case TEXT -> {
                st.setAddressParts(null);
                st.setAddress(ch.text());
            }
            case KEEP -> { }
        }
    }

    private static String trim(String v) {
        if (v == null) return null;
        String t = v.trim();
        return t.isEmpty() ? null : t;
    }
}

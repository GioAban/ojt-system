package com.iodev.practicum.service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

/**
 * Batch 14: iisang tuntunin ng kalagayan ng MOA (kapareho ng lib/moa.ts sa browser).
 * Ang "ngayon" ay ang petsa sa Asia/Manila, hindi ang orasan ng server o ng device.
 * Valid ang MOA hanggang sa mismong petsa ng pagtatapos: ngayon = "Expires today" (dilaw), bukas = expired (pula).
 */
public final class MoaStatus {

    public static final ZoneId ZONE = ZoneId.of("Asia/Manila");
    public static final int DEFAULT_WARNING_DAYS = 60;
    public static final int MIN_WARNING_DAYS = 7;
    public static final int MAX_WARNING_DAYS = 180;

    public static final String NONE = "none";
    public static final String VALID = "valid";
    public static final String EXPIRING = "expiring";
    public static final String EXPIRED = "expired";

    private MoaStatus() {}

    /** Ang petsa ngayon sa Asia/Manila */
    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    /** null kapag walang petsa o hindi mabasa (ISO lang, gaya ng pag-save) */
    public static LocalDate parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String v = raw.trim();
        try {
            return LocalDate.parse(v.length() >= 10 ? v.substring(0, 10) : v);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** Ilang araw pa bago matapos (negatibo = lumipas na); null kapag walang petsa */
    public static Integer daysLeft(String expiration, LocalDate today) {
        LocalDate end = parse(expiration);
        return end == null ? null : (int) ChronoUnit.DAYS.between(today, end);
    }

    public static String state(Integer daysLeft, int warningDays) {
        if (daysLeft == null) return NONE;
        if (daysLeft < 0) return EXPIRED;
        if (daysLeft <= warningDays) return EXPIRING;
        return VALID;
    }

    /** Ang naka-save na halaga, o ang default kapag wala o labas sa saklaw */
    public static int warningDays(Integer stored) {
        if (stored == null || stored < MIN_WARNING_DAYS || stored > MAX_WARNING_DAYS) return DEFAULT_WARNING_DAYS;
        return stored;
    }

    /** Para sa export: "No MOA date", "Valid", o ang label ng dilaw/pula */
    public static String describe(Integer daysLeft, String state) {
        if (daysLeft == null || NONE.equals(state)) return "No MOA date";
        if (VALID.equals(state)) return "Valid";
        return text(daysLeft, state);
    }

    /** "Expired 3 days ago", "Expires today", "Expires in 12 days"; null kapag valid o walang petsa */
    public static String label(Integer daysLeft, int warningDays) {
        return text(daysLeft, state(daysLeft, warningDays));
    }

    private static String text(Integer daysLeft, String s) {
        if (s.equals(EXPIRED)) {
            int d = -daysLeft;
            return d == 1 ? "Expired 1 day ago" : "Expired " + d + " days ago";
        }
        if (s.equals(EXPIRING)) {
            if (daysLeft == 0) return "Expires today";
            if (daysLeft == 1) return "Expires tomorrow";
            return "Expires in " + daysLeft + " days";
        }
        return null;
    }
}

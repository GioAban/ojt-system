package com.iodev.practicum.service;

import com.iodev.practicum.model.Student;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * Petsa at oras ng pag-deploy. Iisang tuntunin para sa lahat ng daan ng pag-deploy (status cell,
 * Accept &amp; deploy, bulk assign) at sa pag-edit pagkatapos.
 *
 * Manila wall-clock time ang lahat (gaya ng ibang timestamp sa system); walang offset sa JSON.
 */
public final class DeployDates {

    /** Ilang araw sa hinaharap ang pinapayagan (hal. naka-schedule bukas) */
    static final int MAX_DAYS_AHEAD = 1;

    private static final DateTimeFormatter MINUTES = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private DeployDates() {}

    /**
     * Ang pinili sa dialog, o ngayon kapag walang pinili (Skip).
     * @throws ActionException kapag mali ang format, bago ang 2000, o lampas bukas
     */
    public static LocalDateTime resolve(String raw, LocalDateTime now) {
        if (raw == null || raw.isBlank()) return now.truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime at = parse(raw.trim());
        if (at.getYear() < 2000) throw ActionException.bad("Please enter a valid deploy date.");
        if (at.isAfter(now.plusDays(MAX_DAYS_AHEAD))) throw ActionException.bad("The deploy date can't be in the future.");
        return at.truncatedTo(ChronoUnit.MINUTES);
    }

    /** "2026-07-01T08:30", may segundo man o wala; ang petsa lang ay 00:00 */
    static LocalDateTime parse(String raw) {
        try {
            if (raw.length() == 10) return LocalDate.parse(raw).atStartOfDay();
            String s = raw.endsWith("Z") ? raw.substring(0, raw.length() - 1) : raw;
            return LocalDateTime.parse(s.length() > 19 ? s.substring(0, 19) : s);
        } catch (DateTimeParseException | StringIndexOutOfBoundsException e) {
            throw ActionException.bad("Date and time must look like 2026-07-01T08:30.");
        }
    }

    /** Pumapasok sa Deployed: hindi kapag Deployed na o Completed (hal. ibinalik lang mula sa Completed) */
    public static boolean entersDeployed(String oldStatus) {
        String old = oldStatus == null ? "" : oldStatus.trim().toLowerCase(Locale.ROOT);
        return !old.equals("deployed") && !old.equals("completed");
    }

    /** Itinatala ang oras; isinusulat din ang lumang deployed_date (petsa lang) para gumana pa rin ang mga dating bumabasa */
    public static void apply(Student s, LocalDateTime at) {
        s.setDeployedAt(at);
        s.setDeployedDate(at.toLocalDate().toString());
    }

    /** Para sa JSON: "2026-07-01T08:30" o, sa luma, "2026-07-01" (petsa lang); null kung wala */
    public static String display(Student s) {
        if (s.getDeployedAt() != null) {
            return s.getDeployedAt().format(MINUTES);
        }
        String d = s.getDeployedDate();
        return d == null || d.length() < 10 ? null : d.substring(0, 10);
    }
}

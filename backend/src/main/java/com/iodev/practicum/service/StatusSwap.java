package com.iodev.practicum.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.util.Map;

/**
 * Batch 30: kondisyonal na pagpalit ng status ("palitan lang kung ito pa rin ang status na nabasa ko"), para isa
 * lang ang manalo kapag sabay ang pag-unsubmit ng student at ang pag-check ng coordinator sa iisang gawain.
 * Ginagamit ng student (unsubmit) at ng coordinator (review screen); ang natalo ay StatusChangedException (409).
 */
@Service
public class StatusSwap {

    public static final String STUDENT_LOST = "Your coordinator just changed this. Reload the page to see it.";
    public static final String COORDINATOR_LOST = "The student just changed this (for example, they unsubmitted it). "
            + "Reload to see the latest.";

    /** Ang mga table lang na ito ang puwede (hindi galing sa request ang pangalan) */
    private static final Map<String, String> TABLES = Map.of(
            StudentWorkService.REQUIREMENT, "document_requirement_attachments",
            StudentWorkService.WEEKLY, "signed_weekly_reports",
            StudentWorkService.DTR, "signed_dtrs");

    private final JdbcTemplate jdbc;

    public StatusSwap(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Pinapalitan ang status kung ang nakasulat pa rin ay ang expectedRaw (kahit null). Kapag weekly at
     * clearRating, binubura rin ang rating sa iisang statement. Ibinabato ang StatusChangedException kapag natalo.
     */
    public void swap(String scope, Long id, String expectedRaw, String newStored, boolean clearRating, String lostMessage) {
        String table = TABLES.get(scope);
        if (table == null || id == null) throw new IllegalArgumentException("Unknown item.");
        Timestamp now = new Timestamp(System.currentTimeMillis());
        String rating = clearRating && StudentWorkService.WEEKLY.equals(scope) ? ", supervisor_evaluation = null" : "";
        int n = jdbc.update("update " + table + " set status = ?, updated_at = ?" + rating
                + " where id = ? and status <=> ?", newStored, now, id, expectedRaw);
        if (n != 1) throw new StatusChangedException(lostMessage);
    }

    /** Ang kasalukuyang nakasulat na status (hindi galing sa cache ng JPA) */
    public String currentRaw(String scope, Long id) {
        String table = TABLES.get(scope);
        if (table == null || id == null) return null;
        var rows = jdbc.queryForList("select status from " + table + " where id = ?", String.class, id);
        return rows.isEmpty() ? null : rows.get(0);
    }
}

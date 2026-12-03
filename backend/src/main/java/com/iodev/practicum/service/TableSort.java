package com.iodev.practicum.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Batch 13: pag-aayos ng mga table sa server (Company & department list at Company information).
 *
 * <ul>
 *   <li>Ang mga field ay galing sa whitelist (mapa ng pangalan → paraan ng pagkuha ng halaga); ang hindi kilala ay
 *       400. Sa Java ang pag-aayos, walang SQL na binubuo mula sa input.</li>
 *   <li>Text: maliliit na titik, walang espasyo sa dulo, isang espasyo sa pagitan ("ABC  Corp " = "abc corp"),
 *       kaya magkatabi ang parehong company kahit iba ang pagkakasulat ng laki ng titik o espasyo.</li>
 *   <li>Ang walang laman ay laging nasa huli (pataas man o pababa).</li>
 *   <li>Laging may panghuling ayos (tie-break) na ibinibigay ng tumawag, para hindi nagpapalit-palit ang pahina.</li>
 * </ul>
 */
public final class TableSort {

    private TableSort() {}

    public record Key(String field, boolean desc) {}

    /** Text na pang-ayos at pang-grupo: lowercase, trim, iisang espasyo; null = "" */
    public static String text(String v) {
        return v == null ? "" : v.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /**
     * "company:asc", "department:desc" (hanggang dalawa). Kapag walang laman: ang default.
     * @throws ActionException 400 kapag may field na wala sa allowed
     */
    public static List<Key> parse(List<String> raw, Set<String> allowed, List<Key> fallback) {
        List<Key> out = new ArrayList<>();
        if (raw != null) {
            for (String r : raw) {
                if (r == null || r.isBlank()) continue;
                for (String part : r.split(",")) {
                    String p = part.trim();
                    if (p.isEmpty()) continue;
                    String[] bits = p.split(":", 2);
                    String field = bits[0].trim();
                    if (!allowed.contains(field)) throw ActionException.bad("Unknown sort field: " + field);
                    boolean desc = bits.length > 1 && bits[1].trim().equalsIgnoreCase("desc");
                    if (out.stream().noneMatch(k -> k.field().equals(field))) out.add(new Key(field, desc));
                }
            }
        }
        if (out.size() > 2) out = out.subList(0, 2);
        return out.isEmpty() ? fallback : out;
    }

    /**
     * Comparator mula sa mga susi. Ang bawat field ay nagbibigay ng Comparable (String na naka-{@link #text},
     * BigDecimal, Long, LocalDate, ...) o null (laging huli).
     */
    public static <T> Comparator<T> comparator(List<Key> keys, Map<String, Function<T, Comparable<?>>> fields,
                                               Comparator<T> tieBreak) {
        Comparator<T> c = (a, b) -> 0;
        for (Key k : keys) {
            Function<T, Comparable<?>> f = fields.get(k.field());
            if (f == null) continue;
            c = c.thenComparing(one(f, k.desc()));
        }
        return c.thenComparing(tieBreak);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static <T> Comparator<T> one(Function<T, Comparable<?>> f, boolean desc) {
        return (a, b) -> {
            Comparable x = blankToNull(f.apply(a));
            Comparable y = blankToNull(f.apply(b));
            if (x == null && y == null) return 0;
            if (x == null) return 1;
            if (y == null) return -1;
            int r = x.compareTo(y);
            return desc ? -r : r;
        };
    }

    private static Comparable<?> blankToNull(Comparable<?> v) {
        if (v instanceof String s && s.isEmpty()) return null;
        return v;
    }
}

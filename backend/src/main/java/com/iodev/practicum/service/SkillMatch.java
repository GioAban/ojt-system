package com.iodev.practicum.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Batch 19 (Amendment 2): ang pagtutugma ng skills ng student sa company, inilipat sa server mula sa dating
 * rankBySkills ng student Companies page (lib/skills.ts): ilan ang tugma (count) at anong bahagi ng skills ng
 * company ang mayroon ang student (ratio). Ang pagtutugma ay sa SkillService.normalize lang (maliliit na titik,
 * walang espasyo, tuldok, gitling at underscore), kaya "React JS", "ReactJS" at "react.js" ay iisa. Ang mga
 * kasingkahulugan (hal. "JS" at "JavaScript") ay pinagsasama ng coordinator sa Skills catalog (Merge).
 *
 * Mga antas (dati ay ranggo lang, walang pangalan; ito ang unang beses na may antas):
 * NONE = walang tugma; SOME = may tugma; GOOD = kalahati o higit pa ng skills ng company, o 3 o higit pang tugma;
 * STRONG = 3/4 o higit pa ng skills ng company at hindi bababa sa 2 tugma.
 */
public final class SkillMatch {

    private SkillMatch() {}

    public static final String NONE = "NONE";
    public static final String SOME = "SOME";
    public static final String GOOD = "GOOD";
    public static final String STRONG = "STRONG";

    /** Mga hangganan (tingnan sa itaas) */
    public static final double GOOD_RATIO = 0.5;
    public static final int GOOD_COUNT = 3;
    public static final double STRONG_RATIO = 0.75;
    public static final int STRONG_MIN_COUNT = 2;

    /**
     * matched: mga skill ng company na mayroon ang student (pangalan ayon sa company); others: ang iba pa.
     * count = matched.size(); ratio = count / lahat ng skills ng company.
     */
    public record Result(List<String> matched, List<String> others, int count, double ratio, String level) {}

    /** null kapag walang skills ang company o ang student: walang ipapakitang tugma, walang parusa */
    public static Result of(Collection<String> companySkills, Collection<String> studentSkills) {
        Set<String> mine = keys(studentSkills);
        Map<String, String> wanted = new LinkedHashMap<>();
        if (companySkills != null) for (String s : companySkills) {
            String key = SkillService.normalize(s);
            if (!key.isEmpty()) wanted.putIfAbsent(key, SkillService.displayName(s));
        }
        if (mine.isEmpty() || wanted.isEmpty()) return null;
        List<String> matched = new ArrayList<>();
        List<String> others = new ArrayList<>();
        wanted.forEach((key, name) -> (mine.contains(key) ? matched : others).add(name));
        int count = matched.size();
        return new Result(List.copyOf(matched), List.copyOf(others), count,
                (double) count / wanted.size(), level(count, wanted.size()));
    }

    public static String level(int count, int total) {
        if (count <= 0 || total <= 0) return NONE;
        double ratio = (double) count / total;
        if (count >= STRONG_MIN_COUNT && ratio >= STRONG_RATIO) return STRONG;
        if (ratio >= GOOD_RATIO || count >= GOOD_COUNT) return GOOD;
        return SOME;
    }

    /** Mas mataas = mas tugma; ang walang tugma at ang walang skills ay pareho (0), para walang parusa */
    public static int rank(String level) {
        if (level == null) return 0;
        return switch (level) {
            case STRONG -> 3;
            case GOOD -> 2;
            case SOME -> 1;
            default -> 0;
        };
    }

    /** "Recommended for you": GOOD o STRONG at may bakanteng slot (ang puno ay hindi inirerekomenda) */
    public static boolean recommended(String level, int open) {
        return open > 0 && rank(level) >= rank(GOOD);
    }

    /**
     * "Best match" sa mga department: ang iisang department na mas mataas ang antas (saka mas maraming tugma) kaysa
     * sa lahat ng iba. Walang marka kapag tabla, kapag iisa lang ang department, o kapag walang tugma.
     */
    public static <K> K best(Map<K, Result> byDepartment) {
        if (byDepartment == null || byDepartment.size() < 2) return null;
        K bestKey = null;
        Result best = null;
        boolean tie = false;
        for (Map.Entry<K, Result> e : byDepartment.entrySet()) {
            Result r = e.getValue();
            int cmp = compare(r, best);
            if (best == null || cmp > 0) {
                bestKey = e.getKey();
                best = r;
                tie = false;
            } else if (cmp == 0) {
                tie = true;
            }
        }
        return tie || best == null || best.count() == 0 ? null : bestKey;
    }

    private static int compare(Result a, Result b) {
        int ra = a == null ? -1 : rank(a.level());
        int rb = b == null ? -1 : rank(b.level());
        if (ra != rb) return Integer.compare(ra, rb);
        return Integer.compare(a == null ? 0 : a.count(), b == null ? 0 : b.count());
    }

    private static Set<String> keys(Collection<String> raw) {
        Set<String> out = new HashSet<>();
        if (raw != null) for (String s : raw) {
            String key = SkillService.normalize(s);
            if (!key.isEmpty()) out.add(key);
        }
        return out;
    }
}

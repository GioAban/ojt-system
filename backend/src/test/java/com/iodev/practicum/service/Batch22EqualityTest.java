package com.iodev.practicum.service;

import com.iodev.practicum.controller.StudentManagementController;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 22: ang mga student na naghihintay ng verification ay student pa rin, gaya ng "Not set up yet" ngayon.
 * A = tatlong student na Registered (naitala sa code BAGO ang Batch 22, sa 579354d). Pagkatapos ng Batch 22:
 * ang A ay kapareho pa rin ng naitala, at ang B (naghihintay ng email) at C (naghihintay sa coordinator) ay kapareho
 * ng A maliban sa mga field ng account state. Gawa-gawang datos lang (mundo ng Batch21EqualityTest); naka-rollback.
 * Ang test ng Batch 21 ay hindi tumatakbo rito (pinalitan sa ibaba nang walang @Test).
 */
class Batch22EqualityTest extends Batch21EqualityTest {

    static final Path BASELINE22 = Path.of("src/test/resources/batch22/baseline.json");

    @PersistenceContext private EntityManager em22;
    @Autowired StudentManagementController studentList;

    /** Tatlong student na may iba-ibang status ang ginagawang naghihintay sa B at C */
    static final List<String> WAITING = List.of("STU_F2", "STU_M1", "STU_M3");

    @Override
    void everyoneRequirementsGiveExactlyTheSameOutputsAsBeforeBatch21() {
        // sinadyang walang laman: tumatakbo na ito sa Batch21EqualityTest
    }

    /** Ang mga labas ng Batch 21 + lahat ng bilang ng Analytics at ang listahan ng Students */
    Map<String, Object> capture22(World w) throws Exception {
        Map<String, Object> out = new LinkedHashMap<>(capture(w));
        var scope = analytics.scope(w.c.getId(), "semester", null, w.sem.getId(), null, null);
        Map<String, Object> more = new LinkedHashMap<>();
        more.put("analytics.overview", analytics.overview(scope));
        more.put("analytics.hours", analytics.hours(scope));
        more.put("analytics.evaluations", analytics.evaluations(scope));
        more.put("analytics.companies", analytics.companies(scope));
        more.put("analytics.trends", analytics.trends(scope));
        more.put("analytics.accountStatus", analytics.accountStatus(scope));
        more.put("students.list", studentList.list(w.sem.getId(), as(w.c.getUser().getEmail())).getBody());
        for (var e : more.entrySet()) out.put(e.getKey(), normalize(json.valueToTree(e.getValue()), null, w));
        return out;
    }

    private void setState(World w, String state) {
        for (Map.Entry<Long, String> e : w.ids.entrySet()) {
            if (!WAITING.contains(e.getValue())) continue;
            em22.createNativeQuery("UPDATE students SET account_state = :s WHERE id = :id")
                    .setParameter("s", state).setParameter("id", e.getKey()).executeUpdate();
        }
        em22.flush();
        em22.clear();
    }

    @Test
    void waitingStudentsCountExactlyLikeRegisteredOnesInEveryNumber() throws Exception {
        World w = build(em22);
        setState(w, "REGISTERED");
        Map<String, Object> a = capture22(w);
        String prettyA = json.writerWithDefaultPrettyPrinter().writeValueAsString(a);
        if (Boolean.getBoolean("batch22.record")) {
            Files.createDirectories(BASELINE22.getParent());
            Files.writeString(BASELINE22, prettyA + "\n", StandardCharsets.UTF_8);
            return;
        }
        assertTrue(Files.exists(BASELINE22), "baseline missing: record it on the code before Batch 22");
        JsonNode before = json.readTree(Files.readString(BASELINE22, StandardCharsets.UTF_8));
        JsonNode after = json.readTree(prettyA);

        // A: kapareho ng naitala bago ang Batch 22 (bagong field lang ang puwedeng madagdag)
        List<String> diffA = new ArrayList<>();
        diff("", before, after, diffA);
        assertEquals(List.of(), diffA.stream().filter(p -> !NEW_22.matcher(p).find()).toList(), "A vs before Batch 22");
        // Account status: ang dating mga hiwa ay pareho ang halaga; ang dalawang bago ay 0 sa A
        for (String key : List.of("analytics.accountStatus", "analytics.activity")) {
            JsonNode b0 = key.equals("analytics.activity") ? before.get(key).get("accountStatus") : before.get(key);
            JsonNode a0 = key.equals("analytics.activity") ? after.get(key).get("accountStatus") : after.get(key);
            Map<String, Double> was = slices(b0);
            Map<String, Double> now = slices(a0);
            for (var e : was.entrySet()) assertEquals(e.getValue(), now.get(e.getKey()), key + " " + e.getKey());
            assertEquals(0.0, now.get("VERIFY_EMAIL"));
            assertEquals(0.0, now.get("AWAITING_APPROVAL"));
        }

        // B at C: kapareho ng A maliban sa account state
        for (String state : List.of("VERIFY_EMAIL", "AWAITING_APPROVAL")) {
            setState(w, state);
            JsonNode other = json.readTree(json.writerWithDefaultPrettyPrinter().writeValueAsString(capture22(w)));
            List<String> d = new ArrayList<>();
            diff("", after, other, d);
            List<String> unexpected = d.stream().filter(p -> !ACCOUNT_ONLY.matcher(p).find()).toList();
            assertEquals(List.of(), unexpected, state + ": only account-state fields may differ");
            assertFalse(d.isEmpty(), state + ": the account state itself must show");
            // Ang Account status ay nagdadagdag pa rin sa kabuuang bilang ng student
            double total = 0;
            for (JsonNode slice : other.get("analytics.accountStatus")) total += slice.get("value").asDouble();
            assertEquals(w.students.size(), (int) total, state + ": account status sums to the students");
        }
    }

    static Map<String, Double> slices(JsonNode arr) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (JsonNode s : arr) m.put(s.get("key").asString(), s.get("value").asDouble());
        return m;
    }

    /** Bagong field ng Batch 22 (A lang); ang accountStatus ay sinusuri nang hiwalay (dalawang bagong hiwa) */
    static final Pattern NEW_22 = Pattern.compile(
            "(waitingVerification|waitingStale|waitingStaleList|verification)(\\.|\\[|$)|accountStatus"
                    // Batch 29: bagong field (null sa lumang tinype na address o walang address)
                    + "|\\.addressParts$"
                    // Ang avatar sa review ng ipinasa: bagong field (null, walang photo ang mga student dito)
                    + "|\\.photoVersion$"
                    // Filter ng Subject code at Sex at birth: bagong field sa mga listahan ng Tracking at ng ipinasa
                    + "|^(submissions|tracking)\\.[^.]+\\.body\\.students\\[\\d+\\]\\.(gender|ojtSubjectCode)$");

    /** Mga field na sinasadyang magbago kapag naghihintay ang student */
    static final Pattern ACCOUNT_ONLY = Pattern.compile(
            "(^|\\.)(accountState|account|registered|verification|waitingVerification|waitingStale|waitingStaleList)(\\.|\\[|$)"
                    + "|^analytics\\.accountStatus|^analytics\\.activity\\.accountStatus|^dashboard\\.body\\.activity\\.accountStatus"
                    + "|accountStatus(\\.|\\[|$)");

    static final Set<String> NONE = Set.of();

    /** Inililista ang bawat path na magkaiba (nawala, nadagdag o iba ang halaga) */
    static void diff(String path, JsonNode x, JsonNode y, List<String> out) {
        if (x == null || y == null) {
            if (x != y) out.add(path);
            return;
        }
        if (x.isObject() && y.isObject()) {
            Set<String> names = new java.util.TreeSet<>(x.propertyNames());
            names.addAll(y.propertyNames());
            for (String n : names) diff(path.isEmpty() ? n : path + "." + n, x.get(n), y.get(n), out);
            return;
        }
        if (x.isArray() && y.isArray()) {
            int n = Math.max(x.size(), y.size());
            for (int i = 0; i < n; i++) diff(path + "[" + i + "]", i < x.size() ? x.get(i) : null, i < y.size() ? y.get(i) : null, out);
            return;
        }
        if (!x.equals(y)) out.add(path);
    }
}

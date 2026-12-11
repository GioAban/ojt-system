package com.iodev.practicum.service;

import com.iodev.practicum.service.CompanyImportRules.Checked;
import com.iodev.practicum.service.CompanyImportRules.Existing;
import com.iodev.practicum.service.CompanyImportRules.Nature;
import com.iodev.practicum.service.CompanyImportRules.Row;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 35: ang mga patakaran ng company import, sa iisang listahan ng kaso na binabasa rin ng frontend
 * (lib/batch35.test.ts). Gawa-gawang datos lang. Walang database.
 */
class Batch35CompanyImportRulesTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static JsonNode cases() throws Exception {
        try (InputStream in = Batch35CompanyImportRulesTest.class.getResourceAsStream("/company-import-cases.json")) {
            assertNotNull(in, "company-import-cases.json");
            return JSON.readTree(in);
        }
    }

    private static String s(JsonNode n) {
        return n == null || n.isNull() ? null : n.stringValue();
    }

    @Test
    void cleaningMatchesTheSharedCases() throws Exception {
        for (JsonNode c : cases().get("clean")) assertEquals(s(c.get(1)), CompanyImportRules.clean(s(c.get(0))), s(c.get(0)));
        assertEquals("", CompanyImportRules.clean(null));
    }

    @Test
    void blankLikeValuesBecomeEmpty() throws Exception {
        for (JsonNode c : cases().get("value")) assertEquals(s(c.get(1)), CompanyImportRules.value(s(c.get(0))), s(c.get(0)));
    }

    @Test
    void theDuplicateKeyFoldsAccentsAndCompanyWords() throws Exception {
        for (JsonNode c : cases().get("key")) {
            boolean same = CompanyImportRules.key(s(c.get(0))).equals(CompanyImportRules.key(s(c.get(1))));
            assertEquals(c.get(2).booleanValue(), same, s(c.get(0)) + " vs " + s(c.get(1)));
        }
        assertEquals(CompanyImportRules.exactKey("Sta. Niña  Hall"), CompanyImportRules.exactKey("STA. NINA HALL"));
        assertNotEquals(CompanyImportRules.exactKey("Bituin Motors"), CompanyImportRules.exactKey("Bituin Motors Inc"));
    }

    @Test
    void anOfficeIsNotAPerson() throws Exception {
        for (JsonNode c : cases().get("notAPerson")) {
            assertEquals(c.get(1).booleanValue(), CompanyImportRules.notAPerson(s(c.get(0))), s(c.get(0)));
        }
    }

    @Test
    void theSampleAndTemplateHeadersAreRecognised() throws Exception {
        for (JsonNode c : cases().get("headers")) assertEquals(s(c.get(1)), CompanyImportRules.fieldOf(s(c.get(0))), s(c.get(0)));
        for (String h : CompanyImportRules.TEMPLATE_HEADERS) assertNotNull(CompanyImportRules.fieldOf(h), h);
        for (String h : List.of("No", "No.", "#", "Row", "")) assertTrue(CompanyImportRules.ignoredHeader(h), h);
        assertFalse(CompanyImportRules.ignoredHeader("Remarks"));
    }

    @Test
    void everySharedRowGetsItsStatusAndMessages() throws Exception {
        JsonNode check = cases().get("check");
        List<Checked> out = CompanyImportRules.check(rows(check), existing(check), natures(check));
        JsonNode expected = check.get("expected");
        assertEquals(expected.size(), out.size());
        for (int i = 0; i < out.size(); i++) {
            JsonNode e = expected.get(i);
            Checked c = out.get(i);
            assertEquals(e.get("line").intValue(), c.line());
            assertEquals(s(e.get("status")), c.status(), "line " + c.line() + " " + c.messages());
            List<String> codes = new ArrayList<>();
            e.get("codes").forEach(x -> codes.add(x.stringValue()));
            assertEquals(codes, c.messages().stream().map(CompanyImportRules.Message::code).toList(), "line " + c.line());
        }
    }

    @Test
    void duplicateMessagesNameTheCompanyOrTheLine() throws Exception {
        JsonNode check = cases().get("check");
        List<Checked> out = CompanyImportRules.check(rows(check), existing(check), natures(check));
        assertEquals("Already in your list: Municipal Hall of Sta. Nina.", out.get(1).firstText());
        assertEquals("Same company as line 2.", out.get(4).firstText());
        assertTrue(out.get(5).firstText().contains("(archived)"), out.get(5).firstText());
    }

    @Test
    void excludingTheFirstRowMakesTheNextOneReady() throws Exception {
        JsonNode check = cases().get("check");
        List<Row> rows = new ArrayList<>(rows(check));
        rows.remove(0); // line 2 excluded by the coordinator
        Checked line6 = CompanyImportRules.check(rows, existing(check), natures(check)).stream()
                .filter(c -> c.line() == 6).findFirst().orElseThrow();
        assertEquals(CompanyImportRules.READY, line6.status(), line6.messages().toString());
    }

    @Test
    void anArchivedOrUnknownNatureIdIsNotAccepted() throws Exception {
        JsonNode check = cases().get("check");
        Row r = new Row(2, "Tala Trading", "Poblacion", "Pedro Penduko", "", "", 99L, "", "", "", "", "", false, false, false);
        Checked c = CompanyImportRules.check(List.of(r), List.of(), natures(check)).get(0);
        assertEquals(CompanyImportRules.ATTENTION, c.status());
        assertEquals("NATURE_UNKNOWN", c.messages().get(0).code());
    }

    @Test
    void natureTextIsMatchedIgnoringCaseAndAccents() throws Exception {
        List<Nature> natures = natures(cases().get("check"));
        assertEquals(2L, CompanyImportRules.matchNature("  GOVERNMENT ", natures));
        assertEquals(3L, CompanyImportRules.matchNature("business", natures));
        assertNull(CompanyImportRules.matchNature("Retail", natures));
        assertNull(CompanyImportRules.matchNature("N/A", natures));
    }

    @Test
    void slotsAreWholeNumbersFrom1To500() {
        assertEquals(1, CompanyImportRules.slotsOf("1"));
        assertEquals(500, CompanyImportRules.slotsOf(" 500 "));
        assertNull(CompanyImportRules.slotsOf("0"));
        assertNull(CompanyImportRules.slotsOf("501"));
        assertNull(CompanyImportRules.slotsOf("2.5"));
        assertNull(CompanyImportRules.slotsOf(""));
    }

    @Test
    void twoPeopleAndTwoCompaniesAreSeen() {
        assertEquals(List.of("Ana Bituin", "Ben Tala"), CompanyImportRules.people("Ana Bituin / Ben Tala"));
        assertEquals(2, CompanyImportRules.people("Ana Bituin/Ben Tala").size());
        assertEquals(1, CompanyImportRules.people("Ana Bituin").size());
        assertTrue(CompanyImportRules.twoCompanies("Bayani Builders / Lakan Steel"));
        assertFalse(CompanyImportRules.twoCompanies("A/B Printing"));
    }

    // ---------------------------------------------------------------- helpers

    static List<Row> rows(JsonNode check) {
        List<Row> out = new ArrayList<>();
        for (JsonNode r : check.get("rows")) {
            out.add(new Row(r.get("line").intValue(), s(r.get("name")), s(r.get("address")), s(r.get("supervisorName")),
                    s(r.get("supervisorPosition")), s(r.get("contactNumber")),
                    r.get("natureId").isNull() ? null : r.get("natureId").longValue(), s(r.get("natureText")),
                    s(r.get("natureOther")), s(r.get("slots")), s(r.get("supervisorContact")), s(r.get("supervisorEmail")),
                    r.get("keepName").booleanValue(), r.get("keepSupervisor").booleanValue(), r.get("allowSimilar").booleanValue()));
        }
        return out;
    }

    static List<Existing> existing(JsonNode check) {
        List<Existing> out = new ArrayList<>();
        for (JsonNode e : check.get("existing")) out.add(new Existing(e.get("id").longValue(), s(e.get("name")), e.get("archived").booleanValue()));
        return out;
    }

    static List<Nature> natures(JsonNode check) {
        List<Nature> out = new ArrayList<>();
        for (JsonNode n : check.get("natures")) out.add(new Nature(n.get("id").longValue(), s(n.get("name"))));
        return out;
    }
}

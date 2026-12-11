package com.iodev.practicum.service;

import com.iodev.practicum.model.CompanyNature;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Batch 36: bulk sa Company & department list: nature, Archive/Restore, Select all matching at Export selected. */
@SpringBootTest
@AutoConfigureMockMvc
class Batch36CompanyBulkTest extends CompanyBulkTestBase {

    private static final String EXPORT = "/api/coordinator/companies/listing/export-selected";

    // ---------------------------------------------------------------- nature

    @Test
    void setThenUndoThenClearTheNature() throws Exception {
        Long a = company("Tala Trading"), b = company("Malaya Bakeshop");
        Long business = nature("Business"), otherId = nature("Other");
        JsonNode r = ok(send(BULK + "nature", natureBody(List.of(change(a, business, null, null, null),
                change(b, otherId, "  Food   stall ", null, null)))));
        assertEquals(2, r.get("done").intValue(), r.toString());
        assertEquals("Tala Trading", item(r, a).get("name").stringValue());
        assertEquals(business, ((Number) row(a).get("nature_id")).longValue());
        assertEquals("Food stall", row(b).get("nature_other"), "cleaned like Edit company");

        // Undo = parehong endpoint, baligtad ang nakita at ang gusto
        r = ok(send(BULK + "nature", natureBody(List.of(change(a, null, null, business, null)))));
        assertTrue(done(r, a));
        assertNull(row(a).get("nature_id"));

        // Clear: pati ang paliwanag
        r = ok(send(BULK + "nature", natureBody(List.of(change(b, null, null, otherId, "Food stall")))));
        assertTrue(done(r, b), r.toString());
        assertNull(row(b).get("nature_id"));
        assertNull(row(b).get("nature_other"));
        assertEquals("Address", row(b).get("address"), "nothing else changed");
    }

    @Test
    void theNatureIsCheckedLikeEditCompanyBeforeAnythingChanges() throws Exception {
        Long a = company("Tala Trading"), b = company("Malaya Bakeshop");
        Long business = nature("Business"), otherId = nature("Other");
        String before = fingerprint(a) + fingerprint(b);
        Map<String, Object> good = change(a, business, null, null, null);

        MvcResult r = send(BULK + "nature", natureBody(List.of(good, change(b, 999_999_999L, null, null, null))));
        assertEquals(400, r.getResponse().getStatus());
        assertEquals(CompanyNatures.NOT_FOUND, text(r));
        r = send(BULK + "nature", natureBody(List.of(good, change(b, otherId, "  ", null, null))));
        assertEquals(400, r.getResponse().getStatus());
        assertEquals(CompanyNatures.OTHER_REQUIRED, text(r));
        r = send(BULK + "nature", natureBody(List.of(good, change(b, otherId, "x".repeat(101), null, null))));
        assertEquals(400, r.getResponse().getStatus());
        assertEquals(CompanyNatures.OTHER_TOO_LONG, text(r));
        assertEquals(before, fingerprint(a) + fingerprint(b));
    }

    @Test
    void anArchivedNatureIsAcceptedLikeEditCompany() throws Exception {
        Long a = company("Tala Trading");
        Long id = tx.execute(s -> {
            CompanyNature n = new CompanyNature();
            n.setName("B36 Archived " + t.tag);
            n.setIsArchived(true);
            em.persist(n);
            return n.getId();
        });
        try {
            assertTrue(done(ok(send(BULK + "nature", natureBody(List.of(change(a, id, null, null, null))))), a));
        } finally {
            jdbc.update("update companies set nature_id = null where nature_id = ?", id);
            jdbc.update("delete from company_natures where id = ?", id);
        }
    }

    @Test
    void aStaleSameOrArchivedCompanyIsSkippedWhileTheRestIsSaved() throws Exception {
        Long business = nature("Business"), industry = nature("Industry");
        Long fresh = company("Tala Trading"), stale = company("Malaya Bakeshop"), same = company("Hiraya Inn"),
                archived = company("Bituin Motors");
        jdbc.update("update companies set nature_id = ? where id = ?", industry, stale);
        jdbc.update("update companies set nature_id = ? where id = ?", business, same);
        jdbc.update("update companies set is_archived = 1 where id = ?", archived);
        List<Map<String, Object>> items = new ArrayList<>();
        for (Long id : List.of(fresh, stale, same, archived)) items.add(change(id, business, null, null, null));
        JsonNode r = ok(send(BULK + "nature", natureBody(items)));
        assertEquals(1, r.get("done").intValue(), r.toString());
        assertEquals(3, r.get("skipped").intValue());
        assertTrue(done(r, fresh));
        assertEquals("Someone changed its nature. Refresh and try again.", reason(r, stale));
        assertEquals("Already the same.", reason(r, same));
        assertEquals("Archived. Restore it first.", reason(r, archived));
        assertEquals(industry, ((Number) row(stale).get("nature_id")).longValue());
        assertNull(row(archived).get("nature_id"));
    }

    // ---------------------------------------------------------------- archive / restore

    @Test
    void archiveAndRestoreUseTheSameRulesAsTheSingleAction() throws Exception {
        Long empty = company("Tala Trading"), used = company("Malaya Bakeshop");
        student("B36-1", department(used, "Kitchen"));
        JsonNode r = ids("archive", empty, used);
        assertTrue(done(r, empty));
        MvcResult single = patchOne(used, "archive");
        assertEquals(400, single.getResponse().getStatus());
        assertEquals("This company still has 1 student(s) placed. Remove them from the company first.", text(single));
        assertEquals(text(single), reason(r, used));
        assertEquals("Already archived.", reason(ids("archive", empty), empty));
        assertEquals("Not archived.", reason(ids("restore", used), used));

        // May aktibong kapangalan: hindi maibabalik
        company("TALA TRADING");
        r = ids("restore", empty);
        single = patchOne(empty, "restore");
        assertEquals(409, single.getResponse().getStatus());
        assertEquals("An active company with that name already exists. Rename one of them first.", text(single));
        assertEquals(text(single), reason(r, empty));

        // Ang isa-isa ay gaya ng dati
        assertEquals(404, patchOne(999_999_999L, "archive").getResponse().getStatus());
        Long one = company("Hiraya Inn");
        assertEquals(200, patchOne(one, "archive").getResponse().getStatus());
        assertEquals(Boolean.TRUE, row(one).get("is_archived"));
        assertEquals(200, patchOne(one, "restore").getResponse().getStatus());
        assertEquals(Boolean.FALSE, row(one).get("is_archived"));
    }

    @Test
    void twoArchivedCompaniesWithOneNameRestoreOnlyTheFirst() throws Exception {
        Long a = company("Tala Trading"), b = company("Tala Trading");
        jdbc.update("update companies set is_archived = 1 where id in (?, ?)", a, b);
        JsonNode r = ids("restore", a, b);
        assertTrue(done(r, a));
        assertFalse(done(r, b));
        assertEquals(Boolean.TRUE, row(b).get("is_archived"));
    }

    // ---------------------------------------------------------------- sino at saan

    @Test
    void anotherCoordinatorsCompanyIsNeverTouchedOrNamed() throws Exception {
        Long mine = company("Tala Trading");
        Long theirs = company(other, sem, "Lihim Enterprises"), theirsArchived = company(other, sem, "Lihim Archived");
        department(theirs, "Front desk");
        jdbc.update("update companies set is_archived = 1 where id = ?", theirsArchived);
        String before = fingerprint(theirs) + fingerprint(theirsArchived);
        Long business = nature("Business");
        List<JsonNode> all = List.of(
                ok(send(BULK + "nature", natureBody(List.of(change(theirs, business, null, null, null),
                        change(mine, business, null, null, null))))),
                ids("archive", theirs, mine), ids("restore", theirsArchived, mine));
        for (JsonNode r : all) {
            assertEquals(1, r.get("done").intValue(), "mine is still done: " + r);
            JsonNode foreign = r.get("results").get(0);
            assertEquals("Not your company.", foreign.get("reason").stringValue());
            assertTrue(foreign.get("name").isNull());
            assertFalse(r.toString().contains("Lihim"), r.toString());
        }
        MvcResult export = send(EXPORT + ".csv", Map.of("semesterId", sem.getId(), "companyIds", List.of(mine, theirs)));
        assertEquals(200, export.getResponse().getStatus());
        assertTrue(text(export).contains("Tala Trading"));
        assertFalse(text(export).contains("Lihim"));
        assertEquals(before, fingerprint(theirs) + fingerprint(theirsArchived));
    }

    @Test
    void anotherSemesterMissingAndHiddenRequestsAreRefused() throws Exception {
        Long elsewhere = company(c, sem2, "Hiraya Inn"), hidden = company("Pending Co");
        jdbc.update("update companies set request_status = 'pending', request_source = 'company_link' where id = ?", hidden);
        JsonNode r = ids("archive", elsewhere, hidden, 999_999_999L);
        assertEquals(0, r.get("done").intValue());
        assertEquals("Not in this semester. Refresh the list.", reason(r, elsewhere));
        assertEquals("Not found. It may already be removed.", reason(r, hidden));
        assertTrue(item(r, hidden).get("name").isNull());
        assertEquals("Not found. It may already be removed.", reason(r, 999_999_999L));
    }

    @Test
    void anArchivedSemesterIsRefusedAsAWholeButCanBeExported() throws Exception {
        Long a = company("Tala Trading");
        jdbc.update("update semesters set is_archived = 1 where id = ?", sem.getId());
        String before = fingerprint(a);
        for (MvcResult r : List.of(
                send(BULK + "nature", natureBody(List.of(change(a, nature("Business"), null, null, null)))),
                send(BULK + "archive", Map.of("semesterId", sem.getId(), "ids", List.of(a))),
                send(BULK + "restore", Map.of("semesterId", sem.getId(), "ids", List.of(a))))) {
            assertEquals(409, r.getResponse().getStatus(), text(r));
            assertEquals("SEMESTER_ARCHIVED", json.readTree(text(r)).get("code").stringValue());
        }
        // Hindi naiiwasan sa pagbanggit ng ibang (bukas na) semester
        JsonNode dodge = ok(send(BULK + "archive", Map.of("semesterId", sem2.getId(), "ids", List.of(a))));
        assertEquals("Not in this semester. Refresh the list.", reason(dodge, a));
        assertEquals(before, fingerprint(a));
        assertEquals(200, send(EXPORT + ".xlsx", Map.of("semesterId", sem.getId(), "companyIds", List.of(a)))
                .getResponse().getStatus());
    }

    @Test
    void badRequestsTheLimitOfFiveHundredAndTheRateLimit() throws Exception {
        assertEquals(400, send(BULK + "archive", Map.of("ids", List.of(1))).getResponse().getStatus());
        assertEquals(400, send(BULK + "archive", Map.of("semesterId", sem.getId(), "ids", List.of())).getResponse().getStatus());
        int anonymous = mvc.perform(post(BULK + "archive").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andReturn().getResponse().getStatus();
        assertTrue(anonymous == 401 || anonymous == 403);

        Long last = company("Tala Trading");
        List<Long> many = new ArrayList<>();
        for (long i = 0; i < 500; i++) many.add(900_000_000L + i);
        many.add(last);
        many.add(last); // ang ulit ay isang beses lang binibilang
        JsonNode r = ok(send(BULK + "archive", Map.of("semesterId", sem.getId(), "ids", many)));
        assertEquals(501, r.get("results").size());
        assertTrue(reason(r, last).startsWith("Not processed (max 500 at a time)"));
        assertEquals(Boolean.FALSE, row(last).get("is_archived"));

        // Isa na ang nagamit: 29 pa ang papasa, ang ika-31 ay hindi
        for (int i = 0; i < 29; i++) {
            assertEquals(200, send(BULK + "restore", Map.of("semesterId", sem.getId(), "ids", List.of(last)))
                    .getResponse().getStatus(), "call " + (i + 2));
        }
        assertEquals(429, send(BULK + "archive", Map.of("semesterId", sem.getId(), "ids", List.of(last)))
                .getResponse().getStatus());
        assertEquals(Boolean.FALSE, row(last).get("is_archived"));
    }

    // ---------------------------------------------------------------- listahan at export

    @Test
    void theListReturnsEveryMatchingCompanyOnceAcrossPages() throws Exception {
        Long business = nature("Business");
        Set<Long> all = new TreeSet<>();
        for (int i = 0; i < 12; i++) {
            Long id = company(String.format("Tala %02d", i));
            department(id, "Alpha");
            department(id, "Beta");
            all.add(id);
        }
        Long archived = company("Tala archived");
        jdbc.update("update companies set is_archived = 1 where id = ?", archived);
        Long withNature = all.iterator().next();
        jdbc.update("update companies set nature_id = ? where id = ?", business, withNature);

        JsonNode page = list("size", "10", "page", "2");
        assertEquals(24, page.get("total").intValue());
        assertEquals(10, page.get("rows").size());
        assertEquals(all, matchIds(page));
        assertEquals(12, page.get("matches").size(), "one per company, not per department");
        assertEquals(Set.of(withNature), matchIds(list("natureId", String.valueOf(business))));
        assertEquals(11, matchIds(list("natureId", "0")).size());
        assertEquals(Set.of(archived), matchIds(list("status", "archived")));
        assertEquals(1, matchIds(list("q", "tala 03")).size());
        assertEquals(12, matchIds(list("q", "alpha")).size());
        assertEquals(Set.of(), matchIds(list("q", "walang-ganito")));
    }

    @Test
    void exportSelectedWritesOnlyTheSelectedCompaniesInTheListOrder() throws Exception {
        Long a = company("=Alon"), b = company("Bituin Motors"), x = company("Hindi Kasama");
        department(a, "Sales");
        department(a, "Store");
        MvcResult r = send(EXPORT + ".csv", Map.of("semesterId", sem.getId(),
                "companyIds", List.of(a, b), "sort", "company:desc,department:asc", "columns", "num,company,department"));
        assertEquals(200, r.getResponse().getStatus(), text(r));
        List<String> lines = text(r).replace("﻿", "").lines().toList();
        assertEquals(4, lines.size(), lines.toString());
        assertTrue(lines.get(1).contains("Bituin Motors"), lines.toString());
        assertTrue(lines.get(2).contains("'=Alon") && lines.get(2).contains("Sales"), "formula-safe: " + lines);
        assertFalse(text(r).contains("Hindi Kasama"));
        assertEquals(400, send(EXPORT + ".csv", Map.of("semesterId", sem.getId(), "companyIds", List.of()))
                .getResponse().getStatus());
        assertEquals(409, send(EXPORT + ".csv", Map.of("semesterId", sem.getId(), "companyIds", List.of(x), "q", "bituin"))
                .getResponse().getStatus());
    }

    // ---------------------------------------------------------------- helpers

    private MvcResult patchOne(Long id, String action) throws Exception {
        return mvc.perform(patch("/api/coordinator/companies/" + id + "/" + action).header("Authorization", bearer())).andReturn();
    }

    private JsonNode list(String... params) throws Exception {
        var request = get("/api/coordinator/companies/listing").param("semesterId", String.valueOf(sem.getId()))
                .header("Authorization", bearer());
        for (int i = 0; i < params.length; i += 2) request = request.param(params[i], params[i + 1]);
        return ok(mvc.perform(request).andReturn());
    }

    private static Set<Long> matchIds(JsonNode page) {
        Set<Long> out = new TreeSet<>();
        for (JsonNode m : page.get("matches")) out.add(m.get("id").longValue());
        return out;
    }
}

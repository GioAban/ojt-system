package com.iodev.practicum.service;

import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Department;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/**
 * Batch 37 (a): bawat company ay may N/A na department. Add company na walang slots, Deploy/assign sa N/A na 0 ang slots,
 * ang "No slots yet" sa Slots filter, at ang isang beses na backfill (sariling company lang ng test ang ginagalaw).
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch37NaDepartmentTest extends CompanyBulkTestBase {

    @Autowired CompanyDepartments companyDepartments;
    @Autowired CompanyNaDepartmentBackfill backfill;

    private Map<String, Object> addBody(String name, Object naSlots) {
        Map<String, Object> b = new HashMap<>();
        b.put("semesterId", sem.getId());
        b.put("name", name);
        b.put("address", "Poblacion, San Isidro");
        b.put("supervisorName", "Pedro Penduko");
        b.put("supervisorPosition", "Manager");
        b.put("hasDepartments", false);
        b.put("naSlots", naSlots);
        b.put("departments", List.of());
        return b;
    }

    private MvcResult add(Map<String, Object> body) throws Exception {
        return mvc.perform(post("/api/coordinator/companies").header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andReturn();
    }

    private List<Map<String, Object>> departmentsOf(Long companyId) {
        return jdbc.queryForList("select * from departments where company_id = ? order by id", companyId);
    }

    // ---------------------------------------------------------------- Add company

    @Test
    void addCompanyWithoutSlotsMakesAnApprovedNaWithNoSlotsYet() throws Exception {
        Long id = ok(add(addBody("Hiraya Printing", null))).get("id").longValue();
        List<Map<String, Object>> deps = departmentsOf(id);
        assertEquals(1, deps.size());
        assertEquals("N/A", deps.get(0).get("name"));
        assertEquals(0, ((Number) deps.get(0).get("slots")).intValue());
        assertEquals("approved", deps.get(0).get("status"));

        // Gaya ng dati kapag may slots
        Long two = ok(add(addBody("Bituin Motors", 3))).get("id").longValue();
        assertEquals(3, ((Number) departmentsOf(two).get(0).get("slots")).intValue());

        // Lampas sa 500: bawal, at sinasabing puwedeng blangko
        MvcResult bad = add(addBody("Tala Trading", 501));
        assertEquals(400, bad.getResponse().getStatus());
        assertTrue(text(bad).contains("or blank for no slots yet"), text(bad));
        assertEquals(0, count("select count(*) from companies where semester_id = ? and name = 'Tala Trading'", sem.getId()));

        // Ang totoong department ay 1 hanggang 500 pa rin
        Map<String, Object> withDept = addBody("Malaya Bakeshop", null);
        withDept.put("hasDepartments", true);
        withDept.put("departments", List.of(Map.of("name", "Kitchen", "slots", 0)));
        assertEquals(400, add(withDept).getResponse().getStatus());
    }

    // ---------------------------------------------------------------- Deploy / assign

    @Test
    void aNaWithNoSlotsAsksForSlotsAndUsesTheSameNa() {
        Long co = company("Lakan Foods");
        Long na = tx.execute(x -> {
            Department d = t.department(em.find(Company.class, co), "N/A");
            d.setSlots(0);
            return d.getId();
        });

        CompanyDepartments.CompanySlots slots = companyDepartments.companySlots(co);
        assertFalse(slots.exists(), "0 slots and nobody placed: the dialog asks for slots");

        ActionException noSlots = assertThrows(ActionException.class,
                () -> tx.execute(x -> companyDepartments.resolve(em.find(Company.class, co), null, null)));
        assertEquals(409, noSlots.getStatus());
        assertEquals(CompanyDepartments.NO_FREE_SLOTS, noSlots.getMessage());

        ActionException tooMany = assertThrows(ActionException.class,
                () -> tx.execute(x -> companyDepartments.resolve(em.find(Company.class, co), null, 501)));
        assertEquals(400, tooMany.getStatus());

        Long used = tx.execute(x -> companyDepartments.resolve(em.find(Company.class, co), null, 4).getId());
        assertEquals(na, used, "the slots go on the existing N/A");
        assertEquals(1, departmentsOf(co).size(), "no second N/A");
        assertEquals(4, ((Number) departmentsOf(co).get(0).get("slots")).intValue());
        assertTrue(companyDepartments.companySlots(co).exists());
    }

    @Test
    void aNaWithNoSlotsButAStudentStaysAsBefore() {
        Long co = company("Sinag Hardware");
        Long na = tx.execute(x -> {
            Department d = t.department(em.find(Company.class, co), "N/A");
            d.setSlots(0);
            return d.getId();
        });
        student("B37S", na);
        CompanyDepartments.CompanySlots slots = companyDepartments.companySlots(co);
        assertTrue(slots.exists());
        assertEquals(0, slots.slots());
        assertEquals(1, slots.filled());
        // Hindi na itinatanong: ang N/A na ang ginagamit (ang PlacementService ang magsasabing puno)
        assertEquals(na, tx.execute(x -> companyDepartments.resolve(em.find(Company.class, co), null, 5).getId()));
        assertEquals(0, ((Number) departmentsOf(co).get(0).get("slots")).intValue());
    }

    // ---------------------------------------------------------------- Slots filter

    @Test
    void noSlotsYetIsNeitherOpenNorFull() throws Exception {
        Long none = company("Alon Water"), open = company("Bukid Farms"), full = company("Dagat Fishery");
        tx.executeWithoutResult(x -> {
            t.department(em.find(Company.class, none), "N/A").setSlots(0);
            t.department(em.find(Company.class, open), "N/A").setSlots(2);
            t.department(em.find(Company.class, full), "N/A").setSlots(1);
        });
        student("B37F", departmentsOf(full).get(0).get("id") instanceof Number n ? n.longValue() : null);

        assertEquals(Set.of(open), matches("open"));
        assertEquals(Set.of(full), matches("full"));
        assertEquals(Set.of(none), matches("none"));
        assertEquals(Set.of(none, open, full), matches("all"));

        assertTrue(CompanyListingService.slotsMatch("none", 0, 0));
        assertFalse(CompanyListingService.slotsMatch("full", 0, 0));
        assertFalse(CompanyListingService.slotsMatch("open", 0, 0));
    }

    private Set<Long> matches(String slots) throws Exception {
        JsonNode page = ok(mvc.perform(get("/api/coordinator/companies/listing").param("semesterId", String.valueOf(sem.getId()))
                .param("slots", slots).header("Authorization", bearer())).andReturn());
        Set<Long> out = new TreeSet<>();
        for (JsonNode m : page.get("matches")) out.add(m.get("id").longValue());
        return out;
    }

    // ---------------------------------------------------------------- Backfill

    @Test
    void theBackfillGivesOnlyCompaniesWithoutAnyDepartmentAnNaOnce() {
        Long bare = company("Walang Dept Trading");
        Long withArchived = company("Archived Dept Lang");
        Long withDept = company("May Dept Na");
        Long request = company("Hiling Pa");
        Long oldOne = company(c, sem2, "Lumang Semester Co");
        tx.executeWithoutResult(x -> {
            t.department(em.find(Company.class, withArchived), "Old").setIsArchived(true);
            t.department(em.find(Company.class, withDept), "Sales");
        });
        jdbc.update("update companies set request_status = 'pending' where id = ?", request);
        String before = fingerprint(withArchived) + fingerprint(withDept) + fingerprint(request);
        jdbc.update("update semesters set is_archived = 1 where id = ?", sem2.getId());

        String key = "b37-test-" + t.tag;
        try {
            List<Long> mine = List.of(bare, withArchived, withDept, request, oldOne);
            String detail = backfill.runOnce(key, mine);
            assertEquals("1 company got an N/A department; 1 in archived semesters left as they were", detail);

            List<Map<String, Object>> deps = departmentsOf(bare);
            assertEquals(1, deps.size());
            assertEquals("N/A", deps.get(0).get("name"));
            assertEquals(0, ((Number) deps.get(0).get("slots")).intValue());
            assertEquals("approved", deps.get(0).get("status"));
            assertEquals(Boolean.FALSE, deps.get(0).get("is_archived"));
            assertEquals("", deps.get(0).get("supervisor_fullname"));

            assertEquals(before, fingerprint(withArchived) + fingerprint(withDept) + fingerprint(request));
            assertTrue(departmentsOf(oldOne).isEmpty(), "archived semester untouched");

            // Isang beses lang; at ang pag-ulit ng pagpuno ay walang nagagawa
            assertNull(backfill.runOnce(key, mine));
            assertEquals(1, count("select count(*) from app_migrations where name = ?", key));
            assertEquals(0, backfill.fill(mine).added());
            assertEquals(1, departmentsOf(bare).size());
            assertEquals(0, backfill.fill(List.of()).added());
        } finally {
            jdbc.update("delete from app_migrations where name = ?", key);
        }
    }
}

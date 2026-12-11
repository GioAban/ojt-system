package com.iodev.practicum.service;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Batch 37 (b): ang buong Edit company. Paglalarawan at ID, MOA dates (null = hindi ginagalaw, "" = burahin), approval
 * at archive ng bawat department, ang MOA at approval ng N/A, ang paglipat ng MOA ng N/A (Q9), at parehong mga mensahe
 * ng mga dating hiwalay na aksyon.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch37EditModalTest extends CompanyBulkTestBase {

    private Map<String, Object> body(boolean hasDepartments, List<Map<String, Object>> departments) {
        Map<String, Object> b = new HashMap<>();
        b.put("semesterId", sem.getId());
        b.put("name", "Lakan Foods");
        b.put("address", "Poblacion, San Isidro");
        b.put("contactNumber", "09171234567");
        b.put("supervisorName", "Maria Clara");
        b.put("supervisorPosition", "HR Head");
        b.put("hasDepartments", hasDepartments);
        b.put("departments", departments);
        return b;
    }

    private Map<String, Object> dept(Long id, String name, int slots) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("slots", slots);
        return m;
    }

    private MvcResult save(Long companyId, Map<String, Object> body) throws Exception {
        return mvc.perform(put("/api/coordinator/companies/" + companyId).header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andReturn();
    }

    private Map<String, Object> dep(Long id) {
        return jdbc.queryForMap("select * from departments where id = ?", id);
    }

    private Long naOf(Long companyId) {
        return jdbc.queryForObject("select min(id) from departments where company_id = ? and name = 'N/A'", Long.class, companyId);
    }

    private Long addFile(Long departmentId, String name) {
        jdbc.update("insert into department_moa_files (department_id, original_name, stored_path, content_type, file_size, uploaded_at)"
                + " values (?, ?, ?, 'application/pdf', 10, ?)", departmentId, name, "b37/" + t.tag + "/" + name, LocalDateTime.now());
        return jdbc.queryForObject("select max(id) from department_moa_files where department_id = ?", Long.class, departmentId);
    }

    private void dropFiles(Long companyId) {
        jdbc.update("delete from department_moa_files where department_id in (select id from departments where company_id = ?)", companyId);
    }

    // ---------------------------------------------------------------- mga field

    @Test
    void savesDescriptionIdMoaDatesApprovalAndKeepsWhatIsLeftOut() throws Exception {
        Long co = company("Lakan Foods");
        Long kitchen = department(co, "Kitchen");
        jdbc.update("update departments set moa_start = '2026-01-01', moa_expiration = '2027-01-01' where id = ?", kitchen);

        Map<String, Object> d = dept(kitchen, "Kitchen", 4);
        d.put("moaStart", "2026-02-01");
        d.put("moaExpiration", "2028-01-31");
        d.put("status", "PENDING");
        Map<String, Object> b = body(true, List.of(d));
        b.put("description", "Bakery and catering");
        b.put("idType", "Company ID");
        b.put("idNumber", "LF-001");
        ok(save(co, b));

        Map<String, Object> row = row(co);
        assertEquals("Bakery and catering", row.get("description"));
        assertEquals("Company ID", row.get("imsup_comp_evid_identity"));
        assertEquals("LF-001", row.get("imsup_comp_evid_identity_no"));
        Map<String, Object> k = dep(kitchen);
        assertEquals("2026-02-01", String.valueOf(k.get("moa_start")).substring(0, 10));
        assertEquals("2028-01-31", String.valueOf(k.get("moa_expiration")).substring(0, 10));
        assertEquals("pending", k.get("status"));
        assertEquals(4, ((Number) k.get("slots")).intValue());

        // Lumang client: walang moa/status sa hilera = hindi ginagalaw ang petsa; approved gaya ng dati
        ok(save(co, body(true, List.of(dept(kitchen, "Kitchen", 4)))));
        k = dep(kitchen);
        assertEquals("2028-01-31", String.valueOf(k.get("moa_expiration")).substring(0, 10));
        assertEquals("approved", k.get("status"));

        // "" = burahin
        Map<String, Object> clear = dept(kitchen, "Kitchen", 4);
        clear.put("moaStart", "");
        clear.put("moaExpiration", "");
        ok(save(co, body(true, List.of(clear))));
        assertNull(dep(kitchen).get("moa_start"));
        assertNull(dep(kitchen).get("moa_expiration"));
    }

    @Test
    void usesTheSameMessagesAsTheSingleActions() throws Exception {
        Long co = company("Lakan Foods");
        Long kitchen = department(co, "Kitchen");
        String before = fingerprint(co);

        Map<String, Object> d = dept(kitchen, "Kitchen", 4);
        d.put("moaStart", "2026-13-40");
        d.put("moaExpiration", "1999-05-01");
        d.put("status", "MAYBE");
        MvcResult bad = save(co, body(true, List.of(d)));
        assertEquals(400, bad.getResponse().getStatus());
        String txt = text(bad);
        assertTrue(txt.contains("MOA start date must look like 2026-10-30."), txt);
        assertTrue(txt.contains("MOA expiration date must be between the years 2000 and 2100."), txt);
        assertTrue(txt.contains("Status must be APPROVED or PENDING."), txt);
        assertTrue(txt.contains("departments[0].moaStart"), txt);

        Map<String, Object> order = dept(kitchen, "Kitchen", 4);
        order.put("moaStart", "2026-06-01");
        order.put("moaExpiration", "2026-05-01");
        MvcResult wrong = save(co, body(true, List.of(order)));
        assertEquals(400, wrong.getResponse().getStatus());
        assertTrue(text(wrong).contains("The MOA expiration can't be before its start date."), text(wrong));

        // Ang naka-save na simula ay ginagamit kapag hindi ipinadala ang start
        jdbc.update("update departments set moa_start = '2026-06-01' where id = ?", kitchen);
        before = fingerprint(co);
        Map<String, Object> onlyEnd = dept(kitchen, "Kitchen", 4);
        onlyEnd.put("moaExpiration", "2026-05-01");
        assertEquals(400, save(co, body(true, List.of(onlyEnd))).getResponse().getStatus());
        assertEquals(before, fingerprint(co), "nothing saved on a 400");
    }

    // ---------------------------------------------------------------- archive / restore

    @Test
    void archivesAndRestoresDepartmentsWithTheSameRules() throws Exception {
        Long co = company("Lakan Foods");
        Long kitchen = department(co, "Kitchen");
        Long office = department(co, "Office");
        student("B37E", kitchen);

        // May student: hindi ma-archive (parehong mensahe ng Archive department)
        Map<String, Object> k = dept(kitchen, "Kitchen", 4);
        k.put("archived", true);
        MvcResult blocked = save(co, body(true, List.of(k, dept(office, "Office", 2))));
        assertEquals(400, blocked.getResponse().getStatus());
        assertTrue(text(blocked).contains("This department still has 1 student(s) placed. Remove them from the department first."), text(blocked));

        // Walang student: naa-archive, at naiiwan pa rin sa form (para maibalik)
        Map<String, Object> o = dept(office, "Office", 2);
        o.put("archived", true);
        ok(save(co, body(true, List.of(dept(kitchen, "Kitchen", 4), o))));
        assertEquals(Boolean.TRUE, dep(office).get("is_archived"));

        // Lahat naka-archive: bawal
        Map<String, Object> k2 = dept(kitchen, "Kitchen", 4);
        k2.put("archived", true);
        MvcResult none = save(co, body(true, List.of(k2, o)));
        assertEquals(400, none.getResponse().getStatus());
        assertTrue(text(none).contains("Keep at least one active department, or choose No."), text(none));

        // Restore sa form
        Map<String, Object> back = dept(office, "Office", 2);
        back.put("archived", false);
        ok(save(co, body(true, List.of(dept(kitchen, "Kitchen", 4), back))));
        assertEquals(Boolean.FALSE, dep(office).get("is_archived"));

        // Bagong department na naka-archive agad: bawal
        Map<String, Object> fresh = dept(null, "Store", 2);
        fresh.put("archived", true);
        MvcResult early = save(co, body(true, List.of(dept(kitchen, "Kitchen", 4), fresh)));
        assertEquals(400, early.getResponse().getStatus());
        assertTrue(text(early).contains("Save the department first, then archive it."), text(early));
    }

    @Test
    void anArchivedRowInTheFormIsNotReusedByANewRowWithTheSameName() throws Exception {
        Long co = company("Lakan Foods");
        Long kitchen = department(co, "Kitchen");
        Long old = department(co, "Office");
        jdbc.update("update departments set is_archived = 1 where id = ?", old);

        Map<String, Object> stays = dept(old, "Office", 2);
        stays.put("archived", true);
        ok(save(co, body(true, List.of(dept(kitchen, "Kitchen", 4), stays, dept(null, "Office", 3)))));
        assertEquals(Boolean.TRUE, dep(old).get("is_archived"));
        assertEquals(1, count("select count(*) from departments where company_id = ? and name = 'Office' and is_archived = 0", co));
    }

    // ---------------------------------------------------------------- N/A

    @Test
    void companyOnlySavesItsMoaAndApproval() throws Exception {
        Long co = company("Lakan Foods");
        Long na = department(co, "N/A");

        Map<String, Object> b = body(false, List.of());
        b.put("naSlots", null);
        b.put("naMoaStart", "2026-03-01");
        b.put("naMoaExpiration", "2027-02-28");
        b.put("naStatus", "PENDING");
        ok(save(co, b));
        Map<String, Object> n = dep(na);
        assertEquals(0, ((Number) n.get("slots")).intValue());
        assertEquals("2027-02-28", String.valueOf(n.get("moa_expiration")).substring(0, 10));
        assertEquals("pending", n.get("status"));

        b.put("naMoaExpiration", "2026-01-01");
        MvcResult bad = save(co, b);
        assertEquals(400, bad.getResponse().getStatus());
        assertTrue(text(bad).contains("naMoaExpiration"), text(bad));
    }

    @Test
    void switchingToDepartmentsMovesTheNaMoaWhenAsked() throws Exception {
        Long co = company("Lakan Foods");
        Long na = department(co, "N/A");
        jdbc.update("update departments set moa_start = '2026-01-01', moa_expiration = '2027-01-01' where id = ?", na);
        try {
            Long file = addFile(na, "signed.pdf");
            Map<String, Object> b = body(true, List.of(dept(null, "Kitchen", 3), dept(null, "Office", 2)));
            b.put("moveNaMoa", true);
            ok(save(co, b));
            Long kitchen = jdbc.queryForObject("select id from departments where company_id = ? and name = 'Kitchen'", Long.class, co);
            Map<String, Object> k = dep(kitchen);
            assertEquals("2026-01-01", String.valueOf(k.get("moa_start")).substring(0, 10));
            assertEquals("2027-01-01", String.valueOf(k.get("moa_expiration")).substring(0, 10));
            assertEquals(kitchen, jdbc.queryForObject("select department_id from department_moa_files where id = ?", Long.class, file));
            assertNull(dep(na).get("moa_expiration"));
            assertEquals(Boolean.TRUE, dep(na).get("is_archived"));
        } finally {
            dropFiles(co);
        }
    }

    @Test
    void switchingWithoutMovingLeavesTheNaMoaAlone() throws Exception {
        Long co = company("Lakan Foods");
        Long na = department(co, "N/A");
        jdbc.update("update departments set moa_expiration = '2027-01-01' where id = ?", na);
        try {
            Long file = addFile(na, "signed.pdf");
            Map<String, Object> b = body(true, List.of(dept(null, "Kitchen", 3)));
            b.put("moveNaMoa", false);
            ok(save(co, b));
            assertEquals(na, jdbc.queryForObject("select department_id from department_moa_files where id = ?", Long.class, file));
            assertEquals("2027-01-01", String.valueOf(dep(na).get("moa_expiration")).substring(0, 10));
            assertEquals(na, naOf(co));
        } finally {
            dropFiles(co);
        }
    }

    // ---------------------------------------------------------------- archived semester

    @Test
    void anArchivedSemesterStillBlocksTheSave() throws Exception {
        Long co = company("Lakan Foods");
        Long kitchen = department(co, "Kitchen");
        String before = fingerprint(co);
        jdbc.update("update semesters set is_archived = 1 where id = ?", sem.getId());
        Map<String, Object> d = dept(kitchen, "Kitchen", 4);
        d.put("moaExpiration", "2028-01-31");
        MvcResult r = save(co, body(true, List.of(d)));
        assertEquals(409, r.getResponse().getStatus(), text(r));
        jdbc.update("update semesters set is_archived = 0 where id = ?", sem.getId());
        assertEquals(before, fingerprint(co));
    }
}

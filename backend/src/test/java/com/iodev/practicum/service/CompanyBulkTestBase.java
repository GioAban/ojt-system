package com.iodev.practicum.service;

import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Batch 36: pinagsasaluhan ng mga test ng company bulk. Totoong HTTP at commit; gawa-gawang datos, binubura ng TestPurge. */
abstract class CompanyBulkTestBase {

    static final String BULK = "/api/coordinator/companies/bulk/";

    @PersistenceContext EntityManager em;
    @Autowired MockMvc mvc;
    @Autowired JwtUtil jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    final JsonMapper json = JsonMapper.builder().build();
    TestData t;
    Coordinator c, other;
    Semester sem, sem2;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            c = t.coordinator("b36");
            other = t.coordinator("b36-other");
            sem = t.semester("B36 " + t.tag);
            sem2 = t.semester("B36 second " + t.tag);
        });
    }

    @AfterEach
    void cleanUp() {
        List<Long> sems = List.of(sem.getId(), sem2.getId());
        jdbc.update("update semesters set is_archived = 0 where id in (?, ?)", sems.get(0), sems.get(1));
        TestPurge.purge(jdbc, sems, List.of(c.getId(), other.getId()),
                List.of(c.getUser().getId(), other.getUser().getId()),
                t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id = ?", t.program.getCollege().getDirector().getId());
    }

    // ---------------------------------------------------------------- datos

    Long company(String name) { return company(c, sem, name); }

    Long company(Coordinator owner, Semester s, String name) {
        return tx.execute(x -> t.company(em.find(Coordinator.class, owner.getId()), em.find(Semester.class, s.getId()), name).getId());
    }

    Long department(Long companyId, String name) {
        return tx.execute(x -> t.department(em.find(Company.class, companyId), name).getId());
    }

    Long student(String number, Long departmentId) {
        return tx.execute(x -> t.student(em.find(Coordinator.class, c.getId()), em.find(Semester.class, sem.getId()),
                number + "-" + t.tag, "Deployed", departmentId == null ? null : em.find(Department.class, departmentId)).getId());
    }

    Long nature(String name) {
        return jdbc.queryForObject("select min(id) from company_natures where lower(name) = lower(?)", Long.class, name);
    }

    Map<String, Object> row(Long companyId) {
        return jdbc.queryForMap("select * from companies where id = ?", companyId);
    }

    long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    boolean exists(Long companyId) {
        return count("select count(*) from companies where id = ?", companyId) == 1;
    }

    /** Buong laman ng company at ng mga nakakabit (para patunayang walang nagalaw) */
    String fingerprint(Long companyId) {
        return jdbc.queryForList("select * from companies where id = ?", companyId).toString()
                + jdbc.queryForList("select * from departments where company_id = ? order by id", companyId)
                + jdbc.queryForList("select * from company_skill where company_id = ? order by id", companyId);
    }

    // ---------------------------------------------------------------- HTTP

    String bearer() {
        return "Bearer " + jwt.generateToken(c.getUser().getEmail());
    }

    MvcResult send(String path, Object body) throws Exception {
        return mvc.perform(post(path).header("Authorization", bearer())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andReturn();
    }

    JsonNode ok(MvcResult r) throws Exception {
        assertEquals(200, r.getResponse().getStatus(), text(r));
        return json.readTree(text(r));
    }

    static String text(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    JsonNode ids(String action, Long... ids) throws Exception {
        return ok(send(BULK + action, Map.of("semesterId", sem.getId(), "ids", Arrays.asList(ids))));
    }

    static JsonNode item(JsonNode result, Long id) {
        for (JsonNode n : result.get("results")) if (n.get("id").longValue() == id) return n;
        throw new AssertionError("No answer for " + id + ": " + result);
    }

    static String reason(JsonNode result, Long id) {
        JsonNode r = item(result, id).get("reason");
        return r == null || r.isNull() ? null : r.stringValue();
    }

    static boolean done(JsonNode result, Long id) {
        return item(result, id).get("ok").booleanValue();
    }

    static Map<String, Object> change(Long id, Long natureId, String natureOther, Long seenId, String seenOther) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", id);
        m.put("natureId", natureId);
        m.put("natureOther", natureOther);
        m.put("seenNatureId", seenId);
        m.put("seenNatureOther", seenOther);
        return m;
    }

    Map<String, Object> natureBody(List<Map<String, Object>> items) {
        return Map.of("semesterId", sem.getId(), "items", items);
    }
}

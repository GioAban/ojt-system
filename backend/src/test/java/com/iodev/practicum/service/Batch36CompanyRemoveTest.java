package com.iodev.practicum.service;

import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Student;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

/** Batch 36: Remove ng company: ano ang nabubura, ano ang humaharang, at ang kasabay na pag-assign ng student. */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class Batch36CompanyRemoveTest extends CompanyBulkTestBase {

    @Autowired private CompanyRemovalService removal;
    @Autowired private PlacementService placement;

    @Test
    void aCleanCompanyGoesWithItsDepartmentsAndSkillsAndTheLogHasNoNames(CapturedOutput output) throws Exception {
        Long gone = company("Tala Trading"), stays = company("Malaya Bakeshop");
        Long skill = jdbc.queryForList("select min(id) from skills", Long.class).get(0);
        boolean madeSkill = skill == null;
        if (madeSkill) skill = tx.execute(s -> {
            com.iodev.practicum.model.Skill x = new com.iodev.practicum.model.Skill();
            x.setName("B36 " + t.tag);
            x.setNormalizedKey("b36 " + t.tag);
            em.persist(x);
            return x.getId();
        });
        try {
            for (Long id : List.of(gone, stays)) {
                department(id, "Sales");
                department(id, "Store");
                jdbc.update("insert into company_skill (company_id, skill_id) values (?, ?)", id, skill);
            }
            String before = fingerprint(stays);
            JsonNode r = ids("remove", gone);
            assertEquals(1, r.get("done").intValue(), r.toString());
            assertEquals("Tala Trading", item(r, gone).get("name").stringValue(), "the name is kept for the results CSV");
            assertFalse(exists(gone));
            assertEquals(0, count("select count(*) from departments where company_id = ?", gone));
            assertEquals(0, count("select count(*) from company_skill where company_id = ?", gone));
            assertEquals(before, fingerprint(stays));
            String line = output.getAll().lines().filter(l -> l.contains("Companies removed:")).reduce((a, b) -> b).orElseThrow();
            assertTrue(line.contains("coordinator=" + c.getId()) && line.contains("ids=[" + gone + "]"), line);
            assertFalse(line.contains("Tala"), line);
            assertEquals("Not found. It may already be removed.", reason(ids("remove", gone), gone), "safe to repeat");
        } finally {
            if (madeSkill) {
                jdbc.update("delete from company_skill where skill_id = ?", skill);
                jdbc.update("delete from skills where id = ?", skill);
            }
        }
    }

    @Test
    void anArchivedCompanyCanBeRemoved() throws Exception {
        Long id = company("Tala Trading");
        jdbc.update("update companies set is_archived = 1 where id = ?", id);
        assertTrue(done(ids("remove", id), id));
        assertFalse(exists(id));
    }

    @Test
    void everyKindOfAttachedRecordBlocksWithItsOwnReason() throws Exception {
        Map<Long, String> expected = new LinkedHashMap<>();
        Long elsewhere = student("B36-S", null);

        Long two = company("Co placed");
        Long d = department(two, "A");
        student("B36-1", d);
        student("B36-2", d);
        expected.put(two, "2 students are placed here. Move them first.");

        Long arch = company("Co archived student");
        jdbc.update("update students set is_archived = 1 where id = ?", student("B36-3", department(arch, "A")));
        expected.put(arch, "1 archived student is still placed here. Archive the company instead.");

        Long past = company("Co past");
        jdbc.update("insert into student_department_history (student_id, department_id, type, started_at, ended_at, start_estimated) "
                + "values (?, ?, 'initial', now(), now(), 0)", elsewhere, department(past, "A"));
        expected.put(past, "Students trained here before. Archive it to keep their records.");

        String request = "It has a student's request or application. Archive it instead.";
        Long requested = company("Co requested");
        jdbc.update("update departments set requested_by_student_id = ? where id = ?", elsewhere, department(requested, "A"));
        expected.put(requested, request);
        Long hte = company("Co hte");
        jdbc.update("insert into student_hte_requests (student_id, department_id, semester_id) values (?, ?, ?)",
                elsewhere, department(hte, "A"), sem.getId());
        expected.put(hte, request);
        Long applied = company("Co applied");
        jdbc.update("insert into company_applications (student_id, department_id, status, created_at) values (?, ?, 'RETIRED', now())",
                elsewhere, department(applied, "A"));
        expected.put(applied, request);
        for (String column : List.of("existing_company_id", "result_company_id", "result_department_id")) {
            Long co = company("Co " + column);
            Long dep = department(co, "A");
            jdbc.update("insert into company_requests (address, company_name, contact_number, created_at, department_name, status, "
                            + "supervisor_fullname, coordinator_id, semester_id, student_id, " + column + ") "
                            + "values ('x', 'x', 'x', now(), 'x', 'APPROVED', 'x', ?, ?, ?, ?)",
                    c.getId(), sem.getId(), elsewhere, column.contains("department") ? dep : co);
            expected.put(co, request);
        }

        Long moa = company("Co moa");
        jdbc.update("insert into department_moa_files (department_id, original_name, stored_path, content_type, file_size, uploaded_at) "
                + "values (?, 'moa.pdf', 'moa/test/none.pdf', 'application/pdf', 1, now())", department(moa, "A"));
        expected.put(moa, "It has 1 signed MOA file. Delete the file first, or archive it.");

        String old = "It has older files attached. Archive it instead.";
        Long logo = company("Co logo");
        jdbc.update("update companies set logo = 'old.png' where id = ?", logo);
        expected.put(logo, old);
        for (String column : List.of("signed_moa", "supervisor_photo")) {
            Long co = company("Co " + column);
            jdbc.update("update departments set " + column + " = 'old.png' where id = ?", department(co, "A"));
            expected.put(co, old);
        }

        Long clean = company("Co clean");
        Map<Long, String> before = new HashMap<>();
        expected.keySet().forEach(id -> before.put(id, fingerprint(id)));
        List<Long> all = new ArrayList<>(expected.keySet());
        all.add(clean);
        JsonNode r = ids("remove", all.toArray(Long[]::new));
        assertEquals(1, r.get("done").intValue(), "only the clean one: " + r);
        assertFalse(exists(clean));
        expected.forEach((id, why) -> {
            assertEquals(why, reason(r, id));
            assertFalse(item(r, id).get("name").isNull());
            assertEquals(before.get(id), fingerprint(id), "nothing half removed");
        });
    }

    @Test
    void anotherCoordinatorsCompanyAndAnotherSemesterAreNeverRemoved() throws Exception {
        Long theirs = company(other, sem, "Lihim Enterprises"), elsewhere = company(c, sem2, "Hiraya Inn"),
                mine = company("Tala Trading");
        department(theirs, "Front desk");
        String before = fingerprint(theirs) + fingerprint(elsewhere);
        JsonNode r = ids("remove", theirs, elsewhere, mine);
        assertEquals("Not your company.", reason(r, theirs));
        assertEquals("Not in this semester. Refresh the list.", reason(r, elsewhere));
        assertTrue(done(r, mine));
        assertFalse(r.toString().contains("Lihim"));
        assertEquals(before, fingerprint(theirs) + fingerprint(elsewhere));
    }

    @Test
    void anArchivedSemesterIsRefusedWith409() throws Exception {
        Long id = company("Tala Trading");
        jdbc.update("update semesters set is_archived = 1 where id = ?", sem.getId());
        MvcResult r = send(BULK + "remove", Map.of("semesterId", sem.getId(), "ids", List.of(id)));
        assertEquals(409, r.getResponse().getStatus());
        assertTrue(exists(id));
    }

    /** Nauna ang assign (hindi pa tapos ang transaction): naghihintay ang Remove, nakikita ang student, at humaharang */
    @Test
    void aStudentBeingAssignedAtTheSameMomentBlocksTheRemoval() throws Exception {
        Long id = company("Tala Trading"), dep = department(id, "Sales"), st = student("B36-R1", null);
        CountDownLatch assigned = new CountDownLatch(1), commit = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> assign = pool.submit(() -> tx.executeWithoutResult(s -> {
                placement.assign(em.find(Coordinator.class, c.getId()), em.find(Student.class, st), dep);
                em.flush();
                assigned.countDown();
                await(commit);
            }));
            assertTrue(assigned.await(20, TimeUnit.SECONDS));
            Future<JsonNode> remove = pool.submit(() -> ids("remove", id));
            assertThrows(TimeoutException.class, () -> remove.get(1500, TimeUnit.MILLISECONDS),
                    "the removal waits for the assignment");
            commit.countDown();
            assign.get(20, TimeUnit.SECONDS);
            assertEquals("1 student is placed here. Move them first.", reason(remove.get(20, TimeUnit.SECONDS), id));
        } finally {
            commit.countDown();
            pool.shutdown();
        }
        assertTrue(exists(id));
        assertEquals(dep.longValue(), count("select department_id from students where id = ?", st));
    }

    /** Nauna ang Remove: naghihintay ang assign at pumapalya; walang student na nakaturo sa wala na */
    @Test
    void anAssignmentThatComesSecondFailsAndLeavesTheStudentAsIs() throws Exception {
        Long id = company("Tala Trading"), dep = department(id, "Sales"), st = student("B36-R2", null);
        CountDownLatch removed = new CountDownLatch(1), commit = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> remove = pool.submit(() -> tx.executeWithoutResult(s -> {
                removal.remove(c, sem.getId(), id);
                removed.countDown();
                await(commit);
            }));
            assertTrue(removed.await(20, TimeUnit.SECONDS));
            Future<?> assign = pool.submit(() -> tx.executeWithoutResult(s ->
                    placement.assign(em.find(Coordinator.class, c.getId()), em.find(Student.class, st), dep)));
            assertThrows(TimeoutException.class, () -> assign.get(1500, TimeUnit.MILLISECONDS),
                    "the assignment waits for the removal");
            commit.countDown();
            remove.get(20, TimeUnit.SECONDS);
            assertThrows(ExecutionException.class, () -> assign.get(20, TimeUnit.SECONDS));
        } finally {
            commit.countDown();
            pool.shutdown();
        }
        assertFalse(exists(id));
        assertEquals(1, count("select count(*) from students where id = ? and department_id is null", st));
        assertEquals(0, count("select count(*) from student_department_history where student_id = ?", st));
    }

    /** Bantay: ang bagong table na tumuturo sa company o department ay dapat munang pag-isipan sa CompanyRemovalService */
    @Test
    void everyColumnThatPointsToACompanyOrDepartmentIsKnown() {
        Set<String> known = new TreeSet<>(Set.of("company_applications.department_id", "company_requests.existing_company_id",
                "company_requests.result_company_id", "company_requests.result_department_id", "company_skill.company_id",
                "department_moa_files.department_id", "departments.company_id", "student_department_history.department_id",
                "student_hte_requests.department_id", "students.department_id"));
        Set<String> actual = new TreeSet<>(jdbc.queryForList("select concat(table_name, '.', column_name) "
                + "from information_schema.columns where table_schema = database() "
                + "and (right(column_name, 10) = 'company_id' or right(column_name, 13) = 'department_id')", String.class));
        actual.addAll(jdbc.queryForList("select concat(table_name, '.', column_name) from information_schema.key_column_usage "
                + "where table_schema = database() and referenced_table_name in ('companies', 'departments')", String.class));
        assertEquals(known, actual);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(30, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}

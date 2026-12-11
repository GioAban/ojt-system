package com.iodev.practicum.service;

import com.iodev.practicum.model.AppMigration;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.repository.AppMigrationRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Batch 37: bawat company ay may N/A na department (import, Add company). Ang mga dating company na walang anumang
 * department (hal. galing sa Batch 35 import na walang slots) ay binibigyan nito ng isa, isang beses lang (app_migrations):
 * N/A, approved, aktibo, 0 slots ("No slots yet"), blangkong supervisor, gaya ng gagawin ng import ngayon.
 * <ul>
 *   <li>Company lang na walang kahit isang department row (kasama ang archived), kaya hindi ginagalaw ang company na
 *       naka-archive ang lahat ng department (Batch 17: "No free slots").</li>
 *   <li>Nilalaktawan: hiling mula sa company link na hindi approved, at ang company sa archived na semester (binibilang).</li>
 *   <li>Bawat company ay sariling transaction; naka-lock ang row ng company at sinusuri ulit na wala pa ring department.</li>
 *   <li>Id lang ang pinaghahambing sa SQL (walang pangalan): walang problema sa collation (Batch 34).</li>
 * </ul>
 */
@Service
public class CompanyNaDepartmentBackfill {

    public static final String MIGRATION = "b37-company-na-department";

    private static final String NO_DEPARTMENT = "NOT EXISTS (SELECT 1 FROM departments d WHERE d.company_id = c.id)";
    private static final String APPROVED_OR_OWN = "(c.request_status IS NULL OR TRIM(c.request_status) = '' "
            + "OR LOWER(c.request_status) = 'approved')";

    @PersistenceContext private EntityManager em;
    private final JdbcTemplate jdbc;
    private final AppMigrationRepository migrations;
    private final TransactionTemplate tx;

    public CompanyNaDepartmentBackfill(JdbcTemplate jdbc, AppMigrationRepository migrations, TransactionTemplate tx) {
        this.jdbc = jdbc;
        this.migrations = migrations;
        this.tx = tx;
    }

    public record Result(int added, int archivedSemester) {
        public String detail() {
            return added + (added == 1 ? " company" : " companies") + " got an N/A department; " + archivedSemester
                    + " in archived semesters left as they were";
        }
    }

    /** null kapag nagawa na dati; kung hindi, ang buod */
    public String runOnce() {
        return runOnce(MIGRATION, null);
    }

    /**
     * @param migration ang pangalan sa app_migrations (ang test ay may sariling pangalan)
     * @param onlyIds   null = lahat; ang test ay sariling company lang ang ibinibigay
     */
    public String runOnce(String migration, Collection<Long> onlyIds) {
        if (migrations.existsById(migration)) return null;
        Result r = fill(onlyIds);
        migrations.save(new AppMigration(migration, r.detail()));
        return r.detail();
    }

    /** Ang mismong pagpuno; ligtas ulitin (ang may department na ay hindi na kasama) */
    public Result fill(Collection<Long> onlyIds) {
        if (onlyIds != null && onlyIds.isEmpty()) return new Result(0, 0);
        String scope = onlyIds == null ? "" : " AND c.id IN (" + onlyIds.stream().map(id -> String.valueOf(id.longValue()))
                .collect(Collectors.joining(",")) + ")";
        List<Long> ids = jdbc.queryForList("SELECT c.id FROM companies c JOIN semesters se ON se.id = c.semester_id WHERE "
                + NO_DEPARTMENT + " AND " + APPROVED_OR_OWN + " AND COALESCE(se.is_archived, 0) = 0" + scope
                + " ORDER BY c.id", Long.class);
        Integer archived = jdbc.queryForObject("SELECT COUNT(*) FROM companies c JOIN semesters se ON se.id = c.semester_id "
                + "WHERE " + NO_DEPARTMENT + " AND " + APPROVED_OR_OWN + " AND COALESCE(se.is_archived, 0) = 1" + scope,
                Integer.class);
        int added = 0;
        for (Long id : ids) {
            Boolean done = tx.execute(status -> addTo(id));
            if (Boolean.TRUE.equals(done)) added++;
        }
        return new Result(added, archived == null ? 0 : archived);
    }

    private boolean addTo(Long companyId) {
        // Naka-lock ang company habang sinusuri ulit (baka may nagdagdag ng department sa pagitan)
        List<Long> locked = jdbc.queryForList("SELECT id FROM companies WHERE id = ? FOR UPDATE", Long.class, companyId);
        if (locked.isEmpty()) return false;
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM departments WHERE company_id = ?", Integer.class, companyId);
        if (count == null || count > 0) return false;
        Department na = new Department();
        na.setCompany(em.getReference(Company.class, companyId));
        na.setName("N/A");
        na.setSupervisorFullname("");
        na.setSupervisorPosition("");
        na.setSupervisorContactNumber("");
        na.setSupervisorEmail("");
        na.setSlots(0);
        na.setStatus("approved");
        na.setIsArchived(false);
        em.persist(na);
        em.flush();
        return true;
    }
}

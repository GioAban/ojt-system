package com.iodev.practicum.service;

import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.CompanySkill;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Batch 36: ang TANGING daan sa pagbura ng isang company (bukod sa reset ng semester ng director). Walang undo, kaya
 * binubura lang ang company na walang record ng student (kahit naka-archive o dati), walang hiling o application, at
 * walang signed MOA o ibang file. Ang binubura: ang company, ang mga department nito at ang skills. Walang file na
 * binubura dahil hinaharang ang may file. Ang hinarang ay puwede pa ring i-Archive.
 *
 * <p>Ang lahat ng pagsusuri ay nasa loob ng transaction ng pagbura, PAGKATAPOS i-lock ang company at mga department.
 * Ang pag-assign ng student, kasaysayan at MOA file ay kumukuha ng shared lock sa department (foreign key), kaya ang
 * kasabay na assign ay o nakikita na rito, o naghihintay at pumapalya pagkatapos ng pagbura.</p>
 */
@Service
public class CompanyRemovalService {

    static final String STILL_USED = "Something still uses this company. Refresh and try again.";

    @PersistenceContext private EntityManager em;
    private final CompanyBulkRunner runner;

    public CompanyRemovalService(CompanyBulkRunner runner) {
        this.runner = runner;
    }

    /** @return ang pangalan ng nabura; ActionException na may dahilan kapag hindi puwede */
    @Transactional(propagation = Propagation.MANDATORY)
    public String remove(Coordinator coordinator, Long semesterId, Long id) {
        // Lock muna bago ang anumang ordinaryong SELECT: sa REPEATABLE READ, doon nagsisimula ang nakikitang datos
        em.createNativeQuery("select id from companies where id = :id and coordinator_id = :owner for update", Long.class)
                .setParameter("id", id).setParameter("owner", coordinator.getId()).getResultList();
        em.createNativeQuery("select d.id from departments d join companies c on c.id = d.company_id "
                        + "where d.company_id = :id and c.coordinator_id = :owner for update", Long.class)
                .setParameter("id", id).setParameter("owner", coordinator.getId()).getResultList();

        Company company = runner.lockOwn(coordinator, semesterId, id);
        ArchivedSemesterGuard.checkSemester(company.getSemester().getId());
        List<Department> departments = em.createQuery("select d from Department d where d.company.id = :id", Department.class)
                .setParameter("id", id).getResultList();
        String reason = blockedBy(company, departments);
        if (reason != null) throw ActionException.conflict(reason);

        String name = company.getName();
        try {
            em.createQuery("select s from CompanySkill s where s.company.id = :id", CompanySkill.class)
                    .setParameter("id", id).getResultList().forEach(em::remove);
            departments.forEach(em::remove);
            em.flush();
            em.remove(company);
            em.flush();
        } catch (PersistenceException | DataIntegrityViolationException e) {
            // Huling harang: foreign key. Buong company ang naibabalik (walang kalahating bura)
            if (constraint(e)) throw ActionException.conflict(STILL_USED);
            throw e;
        }
        return name;
    }

    /** Bakit hindi puwedeng burahin (unang tugma); null = puwede */
    private String blockedBy(Company company, List<Department> departments) {
        Long id = company.getId();
        String mine = " in (select d.id from departments d where d.company_id = :id)";

        long placed = count("select count(*) from students where is_archived = 0 and department_id" + mine, id);
        if (placed > 0) return placed == 1 ? "1 student is placed here. Move them first."
                : placed + " students are placed here. Move them first.";
        long archived = count("select count(*) from students where department_id" + mine, id);
        if (archived > 0) return (archived == 1 ? "1 archived student is" : archived + " archived students are")
                + " still placed here. Archive the company instead.";
        if (count("select count(*) from student_department_history where department_id" + mine, id) > 0) {
            return "Students trained here before. Archive it to keep their records.";
        }
        if (departments.stream().anyMatch(d -> d.getRequestedByStudentId() != null)
                || count("select count(*) from student_hte_requests where department_id" + mine, id) > 0
                || count("select count(*) from company_applications where department_id" + mine, id) > 0
                || count("select count(*) from company_requests where existing_company_id = :id or result_company_id = :id "
                        + "or result_department_id" + mine, id) > 0) {
            return "It has a student's request or application. Archive it instead.";
        }
        long moa = count("select count(*) from department_moa_files where department_id" + mine, id);
        if (moa > 0) return "It has " + moa + " signed MOA file" + (moa == 1 ? "" : "s")
                + ". Delete the file" + (moa == 1 ? "" : "s") + " first, or archive it.";
        if (filled(company.getLogo()) || departments.stream()
                .anyMatch(d -> filled(d.getSignedMoa()) || filled(d.getSupervisorPhoto()))) {
            return "It has older files attached. Archive it instead.";
        }
        return null;
    }

    private long count(String sql, Long id) {
        return ((Number) em.createNativeQuery(sql).setParameter("id", id).getSingleResult()).longValue();
    }

    private static boolean filled(String s) {
        return s != null && !s.isBlank();
    }

    private static boolean constraint(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof ConstraintViolationException || t instanceof DataIntegrityViolationException) return true;
        }
        return false;
    }
}

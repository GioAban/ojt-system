package com.iodev.practicum.service;

import com.iodev.practicum.config.ApiErrorAdvice;
import com.iodev.practicum.dto.StudentManagementDtos.BulkItem;
import com.iodev.practicum.dto.StudentManagementDtos.BulkResult;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.repository.SemesterRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;

/**
 * Batch 36: ang pagpapatakbo ng bulk sa mga company (gaya ng StudentBulkController): bawat company ay sariling
 * transaction, bawat id ay may sagot, hanggang 500 bawat tawag, 30 tawag bawat 10 minuto bawat coordinator. Ang company
 * ng iba ay hindi kailanman binabago o pinapangalanan.
 */
@Service
public class CompanyBulkRunner {

    private static final Logger log = LoggerFactory.getLogger(CompanyBulkRunner.class);

    public static final int MAX = 500;
    public static final String TOO_MANY = "You've made a lot of changes in a short time. Please wait a few minutes and try again.";
    public static final String NOT_YOURS = "Not your company.";
    public static final String NOT_FOUND = "Not found. It may already be removed.";
    public static final String OTHER_SEMESTER = "Not in this semester. Refresh the list.";

    @PersistenceContext private EntityManager em;
    private final SemesterRepository semesters;
    private final RateLimiter limiter;
    private final TransactionTemplate tx;

    public CompanyBulkRunner(SemesterRepository semesters, RateLimiter limiter, PlatformTransactionManager manager) {
        this.semesters = semesters;
        this.limiter = limiter;
        this.tx = new TransactionTemplate(manager);
    }

    /** Ang pangalan (nakuha bago mabura) at ang bagong kalagayan */
    public record Done(String name, String status) {}

    public interface Action {
        Done apply(Long companyId);
    }

    /** Walang nagawa pero hindi mali (hal. naka-archive na) */
    public static final class Skip extends RuntimeException {
        public Skip(String message) { super(message); }
    }

    /** Ang semester ng listahan: 400 kapag wala, 409 kapag naka-archive o nire-reset (bago galawin ang kahit isa) */
    public void checkSemester(Long semesterId) {
        if (semesterId == null) throw ActionException.bad("Please select a semester.");
        Semester semester = semesters.findById(semesterId).orElse(null);
        if (semester == null) throw ActionException.bad("Selected semester was not found.");
        if (Boolean.TRUE.equals(semester.getIsArchived())) throw new SemesterArchivedException();
        ArchivedSemesterGuard.checkSemester(semesterId);
    }

    /** Walang ulit at walang null, sa parehong ayos */
    public static List<Long> distinct(Collection<Long> ids) {
        List<Long> out = ids == null ? new ArrayList<>() : new ArrayList<>(new LinkedHashSet<>(ids));
        out.removeIf(Objects::isNull);
        if (out.isEmpty()) throw ActionException.bad("Choose at least one company.");
        return out;
    }

    public BulkResult run(Coordinator c, List<Long> ids, Action action) {
        if (!limiter.allow("company-bulk:" + c.getId(), 30, 10 * 60_000)) throw new ActionException(429, TOO_MANY);
        List<BulkItem> items = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        int done = 0;
        for (int i = 0; i < ids.size(); i++) {
            Long id = ids.get(i);
            if (i >= MAX) {
                items.add(fail(id, null, "Not processed (max " + MAX + " at a time). Run it again for the rest."));
                continue;
            }
            try {
                Done d = tx.execute(st -> {
                    em.clear(); // laging bagong basa (iisa ang EntityManager ng buong request)
                    return action.apply(id);
                });
                done++;
                items.add(new BulkItem(id, d.name(), true, d.status(), null, null));
            } catch (Skip e) {
                items.add(fail(id, nameOf(c, id), e.getMessage()));
            } catch (ActionException e) {
                String name = nameOf(c, id);
                items.add(fail(id, name, e.getMessage()));
                problems.add((name == null ? "#" + id : name) + ": " + e.getMessage());
            } catch (RuntimeException e) {
                boolean archived = ApiErrorAdvice.find(e) != null;
                if (!archived) log.warn("Company bulk: company {} failed: {}", id, e.getClass().getSimpleName());
                String reason = archived ? "This semester is archived." : "Couldn't save. Try again.";
                items.add(fail(id, nameOf(c, id), reason));
                problems.add("#" + id + ": " + reason);
            }
        }
        return new BulkResult(done, ids.size() - done, problems, items, 0);
    }

    /**
     * Ang sariling company sa semester na ito, naka-lock hanggang matapos ang transaction (lahat ng column ang isinusulat
     * ng Hibernate, kaya kung walang lock ay matatabunan ang kasabay na edit).
     */
    public Company lockOwn(Coordinator c, Long semesterId, Long id) {
        Company company = em.find(Company.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (company == null) throw new ActionException(404, NOT_FOUND);
        if (!company.getCoordinator().getId().equals(c.getId())) throw ActionException.forbidden(NOT_YOURS);
        // Ang hiling mula sa company link ay inaayos sa Requests tab, hindi dito
        if (company.isHiddenRequest()) throw new ActionException(404, NOT_FOUND);
        if (!company.getSemester().getId().equals(semesterId)) throw ActionException.conflict(OTHER_SEMESTER);
        return company;
    }

    private static BulkItem fail(Long id, String name, String reason) {
        return new BulkItem(id, name, false, null, reason, null);
    }

    /** Pangalan lang ng sariling company (hindi kailanman ng iba, at hindi ng hiling na hindi pa approved) */
    private String nameOf(Coordinator c, Long id) {
        return em.createQuery("select c.name from Company c where c.id = :id and c.coordinator.id = :owner "
                        + "and (c.requestStatus is null or c.requestStatus = 'approved')", String.class)
                .setParameter("id", id).setParameter("owner", c.getId())
                .getResultStream().findFirst().orElse(null);
    }
}

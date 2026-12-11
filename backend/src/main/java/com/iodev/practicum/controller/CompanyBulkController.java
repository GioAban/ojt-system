package com.iodev.practicum.controller;

import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.CompanyNature;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CompanyNatureRepository;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.CompanyArchiveService;
import com.iodev.practicum.service.CompanyBulkRunner;
import com.iodev.practicum.service.CompanyBulkRunner.Done;
import com.iodev.practicum.service.CompanyBulkRunner.Skip;
import com.iodev.practicum.service.CompanyNatures;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Batch 36: bulk sa Company & department list: nature (Set, Clear, Suggest at Undo ay iisang hugis), Archive at Restore.
 * Pareho ang rules ng Edit company at ng isa-isang Archive/Restore. Naka-archive na semester: 409 ang buong request.
 */
@RestController
@RequestMapping("/api/coordinator/companies/bulk")
public class CompanyBulkController {

    static final String ARCHIVED_COMPANY = "Archived. Restore it first.";
    static final String STALE = "Someone changed its nature. Refresh and try again.";

    private final CoordinatorRepository coordinators;
    private final CompanyRepository companies;
    private final CompanyNatureRepository natures;
    private final CompanyArchiveService archives;
    private final CompanyBulkRunner runner;

    public CompanyBulkController(CoordinatorRepository coordinators, CompanyRepository companies,
                                 CompanyNatureRepository natures, CompanyArchiveService archives, CompanyBulkRunner runner) {
        this.coordinators = coordinators;
        this.companies = companies;
        this.natures = natures;
        this.archives = archives;
        this.runner = runner;
    }

    public record IdsBody(Long semesterId, List<Long> ids) {}

    /** natureId null = Clear. Ang seen… ay ang nakita ng user; nilalaktawan kapag iba na ang nasa system. */
    public record NatureChange(Long id, Long natureId, String natureOther, Long seenNatureId, String seenNatureOther) {}

    public record NatureBody(Long semesterId, List<NatureChange> items) {}

    @PostMapping("/nature")
    public ResponseEntity<?> nature(@RequestBody(required = false) NatureBody body, Authentication auth) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        try {
            runner.checkSemester(body == null ? null : body.semesterId());
            Map<Long, NatureChange> wanted = new LinkedHashMap<>();
            if (body.items() != null) {
                for (NatureChange n : body.items()) if (n != null && n.id() != null) wanted.putIfAbsent(n.id(), n);
            }
            List<Long> ids = CompanyBulkRunner.distinct(wanted.keySet());
            // Suriin muna ang lahat ng nature bago galawin ang kahit isang company (pareho sa Edit company)
            Map<Long, CompanyNature> known = new LinkedHashMap<>();
            for (NatureChange n : wanted.values()) {
                if (n.natureId() == null) continue;
                CompanyNature nature = known.computeIfAbsent(n.natureId(), k -> natures.findById(k).orElse(null));
                if (nature == null) throw ActionException.bad(CompanyNatures.NOT_FOUND);
                String problem = CompanyNatures.problem(nature, n.natureOther());
                if (problem != null) throw ActionException.bad(problem);
            }
            return ResponseEntity.ok(runner.run(c, ids, id -> setNature(c, body.semesterId(), wanted.get(id), known)));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    private Done setNature(Coordinator c, Long semesterId, NatureChange n, Map<Long, CompanyNature> known) {
        Company company = runner.lockOwn(c, semesterId, n.id());
        if (Boolean.TRUE.equals(company.getIsArchived())) throw ActionException.conflict(ARCHIVED_COMPANY);
        CompanyNature nature = n.natureId() == null ? null : known.get(n.natureId());
        String other = CompanyNatures.storedOther(nature, n.natureOther());
        Long nowId = company.getNature() == null ? null : company.getNature().getId();
        String nowOther = CompanyNatures.storedOther(company.getNature(), company.getNatureOther());
        if (Objects.equals(nowId, n.natureId()) && Objects.equals(nowOther, other)) throw new Skip("Already the same.");
        if (!Objects.equals(nowId, n.seenNatureId())
                || !Objects.equals(nowOther, CompanyNatures.cleanOther(n.seenNatureOther()))) {
            throw ActionException.conflict(STALE);
        }
        company.setNature(nature == null ? null : natures.getReferenceById(nature.getId()));
        company.setNatureOther(other);
        companies.save(company);
        return new Done(company.getName(), nature == null ? "NATURE_CLEARED" : "NATURE_SET");
    }

    @PostMapping("/archive")
    public ResponseEntity<?> archive(@RequestBody(required = false) IdsBody body, Authentication auth) {
        return each(body, auth, (company) -> {
            if (Boolean.TRUE.equals(company.getIsArchived())) throw new Skip("Already archived.");
            archives.archive(company);
            return new Done(company.getName(), "ARCHIVED");
        });
    }

    @PostMapping("/restore")
    public ResponseEntity<?> restore(@RequestBody(required = false) IdsBody body, Authentication auth) {
        return each(body, auth, (company) -> {
            if (!Boolean.TRUE.equals(company.getIsArchived())) throw new Skip("Not archived.");
            archives.restore(company);
            return new Done(company.getName(), "ACTIVE");
        });
    }

    private ResponseEntity<?> each(IdsBody body, Authentication auth, java.util.function.Function<Company, Done> work) {
        Coordinator c = current(auth);
        if (c == null) return noProfile();
        try {
            runner.checkSemester(body == null ? null : body.semesterId());
            List<Long> ids = CompanyBulkRunner.distinct(body.ids());
            return ResponseEntity.ok(runner.run(c, ids, id -> work.apply(runner.lockOwn(c, body.semesterId(), id))));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    private Coordinator current(Authentication auth) {
        return auth == null ? null : coordinators.findByUserEmail(auth.getName()).orElse(null);
    }

    private static ResponseEntity<?> noProfile() {
        return ResponseEntity.status(403).body("Coordinator profile not found.");
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Batch 17: iisang tuntunin kung kailangan ang department sa paglalagay ng student sa company.
 * <ul>
 *   <li>May totoong department ang company (approved, hindi archived, hindi ang N/A): kailangan pumili.</li>
 *   <li>Wala: ang student ay inilalagay sa company lang, sa nakatagong "N/A" na department (gaya ng gawa ng
 *       Edit company → "No"). Kapag wala pang N/A, ginagawa ito gamit ang slots na tinype ng coordinator.</li>
 * </ul>
 * Walang bagong column: ang student ay laging may department kapag may company (gaya ng dati), kaya pareho ang
 * lahat ng bilang, kasaysayan, MOA at oras. Ang N/A ay "N/A" pa rin sa database at sa mga form na pini-print.
 */
@Service
public class CompanyDepartments {

    public static final String CHOOSE = "Please choose a department.";
    public static final String NO_FREE_SLOTS = "This company has no free slots. Increase the slots in Edit company.";
    /** Para sa student (hindi nila mabubuksan ang Edit company) */
    public static final String NO_DEPARTMENT_YET = "No department yet";
    /** Company information: filter ng mga student na nasa N/A ng company na may department na */
    public static final long NO_DEPARTMENT_YET_FILTER = 0L;

    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private StudentRepository studentRepository;

    /** Ang nakatagong department ng company na walang department */
    public static boolean isPlaceholder(Department d) {
        return d != null && SupervisorResolver.isPlaceholderDepartment(d.getName());
    }

    /** Totoong department na puwedeng pagpilian: approved, hindi archived, hindi N/A */
    public static boolean isReal(Department d) {
        return d != null && !isPlaceholder(d) && !Boolean.TRUE.equals(d.getIsArchived())
                && (d.getStatus() == null || "approved".equalsIgnoreCase(d.getStatus().trim()));
    }

    /**
     * Ang ipinapakita sa screen: ang pangalan; null ("—") para sa company lang; "No department yet" kapag ang
     * student ay nasa N/A pero may totoong department na ang company. Ang mga form na pini-print ay "N/A" pa rin.
     */
    public static String screenLabel(Department d, boolean companyHasDepartments) {
        if (d == null) return null;
        if (!isPlaceholder(d)) return d.getName().trim();
        return companyHasDepartments ? NO_DEPARTMENT_YET : null;
    }

    public boolean hasDepartments(Long companyId) {
        return departmentRepository.findAllByCompanyIds(List.of(companyId)).stream().anyMatch(CompanyDepartments::isReal);
    }

    /** Mga company (sa mga ibinigay) na may kahit isang totoong department */
    public Set<Long> withDepartments(Collection<Long> companyIds) {
        Set<Long> out = new HashSet<>();
        if (companyIds == null || companyIds.isEmpty()) return out;
        for (Department d : departmentRepository.findAllByCompanyIds(new HashSet<>(companyIds))) {
            if (isReal(d)) out.add(d.getCompany().getId());
        }
        return out;
    }

    /**
     * Batch 37: N/A na aktibo, 0 ang slots ("No slots yet") at walang student. Ginagawa na ito para sa bawat company (import,
     * Add company na walang slots, backfill), kaya itinuturing itong "wala pang N/A": itinatanong ang slots bago maglagay.
     */
    public static boolean awaitingSlots(Department na, long filled) {
        return isPlaceholder(na) && !Boolean.TRUE.equals(na.getIsArchived())
                && (na.getSlots() == null || na.getSlots() <= 0) && filled == 0;
    }

    /** Ang N/A ng company: ang hindi archived muna */
    public Department placeholder(Long companyId) {
        return departmentRepository.findAllByCompanyIds(List.of(companyId)).stream()
                .filter(CompanyDepartments::isPlaceholder)
                .min(Comparator.comparing((Department d) -> Boolean.TRUE.equals(d.getIsArchived())))
                .orElse(null);
    }

    /** Slots ng company na walang department; exists = false kapag wala pang N/A (itatanong sa dialog) */
    public record CompanySlots(boolean exists, boolean archived, int slots, long filled) {}

    /** null kapag may totoong department ang company */
    public CompanySlots companySlots(Long companyId) {
        if (hasDepartments(companyId)) return null;
        Department na = placeholder(companyId);
        if (na == null) return new CompanySlots(false, false, 0, 0);
        long filled = filled(na);
        // Batch 37: ang N/A na wala pang slots (at walang student) ay parang wala pa: itatanong ang slots sa dialog
        if (awaitingSlots(na, filled)) return new CompanySlots(false, false, 0, 0);
        return new CompanySlots(true, Boolean.TRUE.equals(na.getIsArchived()),
                na.getSlots() == null ? 0 : na.getSlots(), filled);
    }

    public long filled(Department d) {
        long filled = 0;
        for (Object[] row : studentRepository.countByDepartmentIds(List.of(d.getId()))) filled = (Long) row[1];
        return filled;
    }

    /**
     * Ang department na paglalagyan. departmentId = null ay "company lang" (puwede lang kapag walang department).
     * @param slots ilang student ang kaya ng company; ginagamit lang kapag gagawin pa ang N/A (null = huwag gumawa)
     */
    public Department resolve(Company company, Long departmentId, Integer slots) {
        List<Department> all = departmentRepository.findAllByCompanyIds(List.of(company.getId()));
        boolean has = all.stream().anyMatch(CompanyDepartments::isReal);
        Department chosen = departmentId == null ? null
                : all.stream().filter(d -> d.getId().equals(departmentId)).findFirst().orElse(null);
        if (departmentId != null && chosen == null) {
            throw ActionException.bad("That department isn't part of this company.");
        }
        if (has) {
            // May department: kailangan pumili ng totoong department (hindi inaalok ang N/A)
            if (chosen == null || isPlaceholder(chosen)) throw ActionException.bad(CHOOSE);
            return chosen;
        }
        if (chosen != null && !isPlaceholder(chosen)) return chosen; // hal. pending: ang PlacementService ang sasagot

        Department na = chosen != null ? chosen : placeholder(company.getId());
        // Batch 37: ang N/A na wala pang slots at walang student: ang slots mula sa dialog ay isinusulat dito (walang bagong N/A)
        if (na != null && awaitingSlots(na, filled(na))) {
            if (slots == null) throw ActionException.conflict(NO_FREE_SLOTS);
            if (slots < 1 || slots > 500) throw ActionException.bad("Slots must be a number from 1 to 500.");
            na.setSlots(slots);
            return departmentRepository.save(na);
        }
        if (na != null) return na; // puno o archived: ang PlacementService ang magsasabi (NO_FREE_SLOTS)

        // Wala pang N/A: gagawin gamit ang slots mula sa dialog (gaya ng Edit company → No)
        if (slots == null) throw ActionException.conflict(NO_FREE_SLOTS);
        if (slots < 1 || slots > 500) throw ActionException.bad("Slots must be a number from 1 to 500.");
        na = new Department();
        na.setCompany(company);
        na.setName("N/A");
        na.setSupervisorFullname("");
        na.setSupervisorPosition("");
        na.setSupervisorContactNumber("");
        na.setSupervisorEmail("");
        na.setSlots(slots);
        na.setStatus("approved");
        na.setIsArchived(false);
        return departmentRepository.save(na);
    }
}

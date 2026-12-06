package com.iodev.practicum.service;

import com.iodev.practicum.dto.AssignmentResultResponse;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Pag-assign (o paglipat) ng student sa isang department. Iisang tuntunin para sa Students page
 * at sa mga report: approved na department, may slot pa, parehong semester, hindi archived, at
 * may tala sa kasaysayan ng placement.
 */
@Service
public class PlacementService {

    @Autowired private StudentRepository studentRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private PlacementHistory placementHistory;

    /** Resulta ng pagsusuri: ang department, at kung wala namang babaguhin */
    public record Target(Department department, boolean unchanged) {}

    /**
     * Sinusuri kung pwedeng ilipat ang student sa department. Hindi sumusulat.
     * @param incoming ilang student pa ang papasok sa department na ito bago ang isang ito (para sa sabay-sabay na pagsusuri)
     */
    public Target check(Coordinator coordinator, Student student, Long departmentId, int incoming) {
        if (departmentId == null) throw ActionException.bad(CompanyDepartments.CHOOSE);

        Department department = departmentRepository.findById(departmentId).orElse(null);
        // Ang hiling mula sa company link na hindi pa approved ay hindi puwedeng pagtalagahan
        if (department == null || department.getCompany().isHiddenRequest()) {
            throw ActionException.bad("Selected department was not found.");
        }

        Company company = department.getCompany();
        if (!company.getCoordinator().getId().equals(coordinator.getId())) {
            throw ActionException.forbidden("That company doesn't belong to you.");
        }
        if (!company.getSemester().getId().equals(student.getSemester().getId())) {
            throw ActionException.bad("That company belongs to a different semester.");
        }
        // Batch 17: ang company-lang (N/A) na naka-archive ay parang walang slot: itaas ito sa Edit company
        if (Boolean.TRUE.equals(department.getIsArchived()) && CompanyDepartments.isPlaceholder(department)
                && !Boolean.TRUE.equals(company.getIsArchived())) {
            throw ActionException.conflict(CompanyDepartments.NO_FREE_SLOTS);
        }
        if (Boolean.TRUE.equals(company.getIsArchived()) || Boolean.TRUE.equals(department.getIsArchived())) {
            throw ActionException.bad("That company or department is archived.");
        }
        if (!"approved".equalsIgnoreCase(department.getStatus())) {
            throw ActionException.bad("That department isn't approved yet.");
        }

        Department current = student.getDepartment();
        if (current != null && current.getId().equals(department.getId())) {
            return new Target(department, true);
        }
        // Batch 17: kapag may totoong department na ang company, pumili ng department (hindi na ang N/A)
        if (CompanyDepartments.isPlaceholder(department) && departmentRepository.findAllByCompanyIds(List.of(company.getId()))
                .stream().anyMatch(CompanyDepartments::isReal)) {
            throw ActionException.bad(CompanyDepartments.CHOOSE);
        }

        long filled = 0;
        for (Object[] row : studentRepository.countByDepartmentIds(List.of(department.getId()))) {
            filled = (Long) row[1];
        }
        int slots = department.getSlots() == null ? 0 : department.getSlots();
        if (filled + incoming >= slots) {
            throw ActionException.conflict(CompanyDepartments.isPlaceholder(department)
                    ? CompanyDepartments.NO_FREE_SLOTS : "This department has no slots left.");
        }
        return new Target(department, false);
    }

    /** Sinusuri at isinusulat ang pag-assign; parehong sagot gaya ng dati ng Students page */
    public AssignmentResultResponse assign(Coordinator coordinator, Student student, Long departmentId) {
        return assign(coordinator, student, departmentId, PlacementHistory.REPORT, null);
    }

    /** Pareho, kasama kung saan galing (assign/report) at ang opsyonal na dahilan ng paglipat */
    public AssignmentResultResponse assign(Coordinator coordinator, Student student, Long departmentId, String source,
                                           String reason) {
        String why = PlacementHistory.cleanReason(reason);
        Target target = check(coordinator, student, departmentId, 0);
        Department department = target.department();
        AssignmentResultResponse result = new AssignmentResultResponse(
                department.getId(), department.getName(), department.getCompany().getName());
        if (target.unchanged()) return result; // walang babaguhin

        placementHistory.start(student, department, coordinator, source, why);

        student.setDepartment(department);
        studentRepository.save(student);
        return result;
    }
}

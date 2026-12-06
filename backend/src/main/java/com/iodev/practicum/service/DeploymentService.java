package com.iodev.practicum.service;

import com.iodev.practicum.model.CompanyApplication;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CompanyApplicationRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.LocalDateTime;

/**
 * Pag-deploy at pag-alis ng student sa company (Companies → Deployed students at Company information).
 * Gumagamit lang ng iisang sumusulat ng kasaysayan (PlacementService / PlacementHistory) at ng petsa
 * (TrainingDatesService). Ang tumatawag ang nagbubukas ng transaction.
 * Tuntunin: walang student na Deployed nang walang company. Ang inalis ay bumabalik sa Approved.
 */
@Service
public class DeploymentService {

    @Autowired private PlacementService placementService;
    @Autowired private PlacementHistory placementHistory;
    @Autowired private TrainingDatesService trainingDates;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private StudentRepository studentRepository;
    @Autowired private CompanyApplicationRepository applicationRepository;
    @Autowired private CompanyDepartments companyDepartments;
    @Autowired private com.iodev.practicum.repository.CompanyRepository companyRepository;

    /** Para sa lumang tawag (walang slots) */
    public void deploy(Coordinator coordinator, Student student, Long companyId, Long departmentId,
                       String deployedAt, String startDate, String reason) {
        deploy(coordinator, student, companyId, departmentId, null, deployedAt, startDate, reason);
    }

    /**
     * I-deploy ang student sa department (lipat kapag may company na). Approved o Deployed lang.
     * @param companyId kapag hindi null, dapat sa company na ito ang department
     * @param departmentId Batch 17: puwedeng null kapag walang department ang company (company lang)
     * @param slots Batch 17: kapag gagawin pa ang N/A ng company na walang department
     */
    public void deploy(Coordinator coordinator, Student student, Long companyId, Long departmentId, Integer slots,
                       String deployedAt, String startDate, String reason) {
        requireOwner(coordinator, student);
        String st = status(student);
        if (st.equals("completed")) {
            throw ActionException.conflict("This student has completed the OJT. Revert to Deployed first.");
        }
        if (!st.equals("approved") && !st.equals("deployed")) {
            throw ActionException.conflict("Approve this student first (Tracking → Initial).");
        }
        // Petsa muna (para walang maisulat kapag mali, kasama ang N/A na gagawin pa)
        LocalDateTime at = DeployDates.entersDeployed(student.getStatus())
                ? DeployDates.resolve(deployedAt, LocalDateTime.now()) : null;

        if (companyId != null) {
            com.iodev.practicum.model.Company company = companyRepository.findById(companyId).orElse(null);
            if (company == null) throw ActionException.bad("That company wasn't found.");
            // Batch 17: walang department ang company → company lang (N/A); may department → kailangan pumili
            departmentId = companyDepartments.resolve(company, departmentId, slots).getId();
        } else if (departmentId == null) {
            throw ActionException.bad(CompanyDepartments.CHOOSE);
        }
        if (student.getDepartment() != null && student.getDepartment().getId().equals(departmentId)
                && st.equals("deployed")) {
            throw ActionException.conflict("This student is already deployed there.");
        }

        // Sinusuri ang slots, semester, archive at approval; isinusulat ang kasaysayan (isinasara ang luma)
        placementService.assign(coordinator, student, departmentId, PlacementHistory.COMPANY, reason);

        if (at != null) DeployDates.apply(student, at);
        student.setStatus("Deployed");
        studentRepository.save(student);

        if (startDate != null && !startDate.isBlank()) {
            trainingDates.checkStart(coordinator, student, startDate, reason).run();
        }

        // Gaya ng Accept & deploy: hindi na kailangan ang ibang naghihintay na application
        for (CompanyApplication other : applicationRepository.findByStudentIdAndStatus(student.getId(),
                CompanyApplication.PENDING)) {
            other.setStatus(CompanyApplication.CANCELLED);
            other.setReviewedAt(LocalDateTime.now());
            applicationRepository.save(other);
        }
    }

    /**
     * Inaalis ang student sa company: isinasara ang panahon sa kasaysayan (may opsyonal na dahilan) at bumabalik
     * sa Approved. Hindi puwede sa Completed. Ang deployed_at at mga petsa ng training ay hindi binubura.
     * @param companyId kapag hindi null, dapat nasa company na ito ang student ngayon
     */
    public void remove(Coordinator coordinator, Student student, Long companyId, String reason) {
        requireOwner(coordinator, student);
        Department d = student.getDepartment();
        if (d == null) throw ActionException.conflict("This student isn't in a company.");
        if (companyId != null && !d.getCompany().getId().equals(companyId)) {
            throw ActionException.conflict("This student isn't in this company anymore. Refresh the list.");
        }
        if (status(student).equals("completed")) {
            throw ActionException.conflict("This student has completed the OJT. Revert to Deployed first.");
        }
        unplace(student, new Timestamp(System.currentTimeMillis()), reason);
        studentRepository.save(student);
    }

    /** Ang mismong pag-alis (ginagamit din ng bulk): kasaysayan, walang department, Deployed → Approved */
    public void unplace(Student student, Timestamp at, String reason) {
        placementHistory.end(student, at, PlacementHistory.UNASSIGNED, reason);
        student.setDepartment(null);
        if (status(student).equals("deployed")) student.setStatus("Approved");
    }

    private static void requireOwner(Coordinator coordinator, Student student) {
        if (student.getCoordinator() == null || !student.getCoordinator().getId().equals(coordinator.getId())) {
            throw ActionException.forbidden("You can only manage your own students.");
        }
    }

    private static String status(Student s) {
        return s.getStatus() == null ? "" : s.getStatus().trim().toLowerCase();
    }
}

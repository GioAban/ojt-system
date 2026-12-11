package com.iodev.practicum.service;

import com.iodev.practicum.model.Company;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Batch 36: ang rules ng Archive at Restore ng company (galing sa CompanyManagementController, walang binago), para
 * iisa ang gamit ng isa-isa at ng bulk. Ang may-ari at ang transaction ay sa tumatawag.
 */
@Service
public class CompanyArchiveService {

    private final CompanyRepository companies;
    private final DepartmentRepository departments;
    private final CompanySlots slots;

    public CompanyArchiveService(CompanyRepository companies, DepartmentRepository departments, CompanySlots slots) {
        this.companies = companies;
        this.departments = departments;
        this.slots = slots;
    }

    public void archive(Company company) {
        long placed = slots.filledByDepartment(departments.findAllByCompanyIds(List.of(company.getId())))
                .values().stream().mapToLong(Long::longValue).sum();
        if (placed > 0) {
            throw ActionException.bad("This company still has " + placed
                    + " student(s) placed. Remove them from the company first.");
        }
        company.setIsArchived(true);
        companies.save(company);
    }

    public void restore(Company company) {
        if (companies.nameExistsExcluding(company.getCoordinator().getId(), company.getSemester().getId(),
                company.getName(), company.getId())) {
            throw ActionException.conflict("An active company with that name already exists. Rename one of them first.");
        }
        company.setIsArchived(false);
        companies.save(company);
    }
}

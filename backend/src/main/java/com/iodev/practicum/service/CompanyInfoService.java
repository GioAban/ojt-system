package com.iodev.practicum.service;

import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.List;

/**
 * Mga field ng company, department at student na binabago mula sa Company Info at sa mga report.
 * Iisang pagsusuri para sa dalawa. Ang pagmamay-ari (coordinator) ay tinitingnan ng tumatawag.
 */
@Service
public class CompanyInfoService {


    @Autowired private CompanyRepository companyRepository;
    @Autowired private PsgcList psgc;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private StudentRepository studentRepository;

    // ---------------------------------------------------------------------
    // Company: name, address, contactNumber, location
    // ---------------------------------------------------------------------

    public PreparedChange checkCompany(Company company, String field, String raw) {
        String value = clean(raw);
        long affected = countStudents(departmentRepository.findAllByCompanyIds(List.of(company.getId())));

        switch (field == null ? "" : field) {
            case "name" -> {
                if (value.isEmpty()) throw ActionException.bad("Company name is required.");
                if (value.length() > 255) throw ActionException.bad("Company name is too long (max 255 characters).");
                if (companyRepository.nameExistsExcluding(company.getCoordinator().getId(),
                        company.getSemester().getId(), value, company.getId())) {
                    throw ActionException.conflict("You already have a company with that name in this semester.");
                }
                return change("Company name", nz(company.getName()), value, affected,
                        () -> company.setName(value), company);
            }
            case "address" -> {
                // Batch 29: buong tinype na address mula sa table (coordinator lang); binubura ang mga bahagi
                return checkCompanyAddress(company, null, raw == null ? "" : raw);
            }
            case "contactNumber" -> {
                // Malayang teksto (puwedeng higit sa isang numero): trim lang, walang format na tseke
                // Batch 28: opsyonal; ang blangko ay NULL
                String contact = SupervisorResolver.cleanContact(raw);
                String problem = SupervisorResolver.companyContactProblem(contact);
                if (problem != null) throw ActionException.bad(problem);
                return change("Company contact number", nz(company.getContactNumber()), contact, affected,
                        () -> company.setContactNumber(contact.isEmpty() ? null : contact), company);
            }
            case "location" -> {
                if (value.length() > 255) throw ActionException.bad("Location is too long (max 255 characters).");
                return change("Company location", nz(company.getLocation()), value, affected,
                        () -> company.setLocation(value.isEmpty() ? null : value), company);
            }
            default -> throw ActionException.bad("That field can't be edited here.");
        }
    }

    /**
     * Immediate supervisor ng company (ginagamit kapag walang sariling supervisor ang department ng student).
     * Parehong tuntunin ng company form: opsyonal, pero magkapares ang pangalan at posisyon.
     * @param partner bagong halaga ng kapares na field kung sabay ring binabago; null = ang nasa system
     */
    public PreparedChange checkCompanySupervisor(Company company, String field, String raw, String partner) {
        boolean isName = "supervisorName".equals(field);
        if (!isName && !"supervisorPosition".equals(field)) throw ActionException.bad("That field can't be edited here.");
        String value = SupervisorResolver.clean(raw);
        String other = partner != null
                ? SupervisorResolver.clean(partner)
                : SupervisorResolver.clean(isName ? company.getImsupPosition() : company.getImsupFullname());
        // Batch 28: ang pangalan lang ang kailangan; opsyonal ang posisyon (walang < >)
        String name = isName ? value : other;
        String position = isName ? other : value;
        String error = name.isEmpty() ? "Enter the immediate supervisor's name."
                : name.length() > 255 ? "The immediate supervisor's name is too long (max 255 characters)."
                : !isName && SupervisorResolver.hasAngle(position) ? SupervisorResolver.NO_ANGLE
                : position.length() > 255 ? "The immediate supervisor's position is too long (max 255 characters)."
                : null;
        if (error != null) throw ActionException.bad(error);

        long affected = countStudents(departmentRepository.findAllByCompanyIds(List.of(company.getId())));
        String old = SupervisorResolver.clean(isName ? company.getImsupFullname() : company.getImsupPosition());
        String label = isName ? "Immediate supervisor name" : "Immediate supervisor position";
        // Batch 28: ang blangkong posisyon ay NULL (ang pangalan ay laging may laman)
        return change(label, old, value, affected,
                () -> { if (isName) company.setImsupFullname(value); else company.setImsupPosition(value.isEmpty() ? null : value); }, company);
    }

    // ---------------------------------------------------------------------
    // Department: name, supervisorName, supervisorPosition
    // ---------------------------------------------------------------------

    /**
     * @param partner kapag sabay ring binabago ang kapares na field (pangalan o posisyon ng supervisor),
     *                ang bagong halaga nito; null = ang nasa system
     */
    public PreparedChange checkDepartment(Department department, String field, String raw, String partner) {
        String value = clean(raw);
        long affected = countStudents(List.of(department));

        switch (field == null ? "" : field) {
            case "name" -> {
                if (value.isEmpty()) throw ActionException.bad("Department name is required.");
                if (value.length() > 255) throw ActionException.bad("Department name is too long (max 255 characters).");
                if (departmentRepository.nameExistsInCompanyExcluding(
                        department.getCompany().getId(), value, department.getId())) {
                    throw ActionException.conflict("This company already has a department with that name.");
                }
                return change("Department name", nz(department.getName()), value, affected,
                        () -> department.setName(value), department);
            }
            case "supervisorName" -> {
                // Opsyonal ang supervisor ng department, pero magkapares ang pangalan at posisyon
                String name = SupervisorResolver.clean(value);
                String position = partner != null
                        ? SupervisorResolver.clean(partner)
                        : SupervisorResolver.clean(department.getSupervisorPosition());
                String error = SupervisorResolver.validate(name, position, null, null, "supervisor");
                if (error != null) throw ActionException.bad(error);
                return change("Supervisor name", SupervisorResolver.clean(department.getSupervisorFullname()), name,
                        affected, () -> department.setSupervisorFullname(name), department);
            }
            case "supervisorPosition" -> {
                String position = SupervisorResolver.clean(value);
                String name = partner != null
                        ? SupervisorResolver.clean(partner)
                        : SupervisorResolver.clean(department.getSupervisorFullname());
                String error = SupervisorResolver.validate(name, position, null, null, "supervisor");
                if (error != null) throw ActionException.bad(error);
                // Blangkong teksto ang walang laman, para hindi mabangga ang NOT NULL
                return change("Supervisor position", SupervisorResolver.clean(department.getSupervisorPosition()),
                        position, affected, () -> department.setSupervisorPosition(position), department);
            }
            default -> throw ActionException.bad("That field can't be edited here.");
        }
    }

    // ---------------------------------------------------------------------
    // Student: date started
    // ---------------------------------------------------------------------

    /** Ang petsang ipinapakita: start date, o ang deployed date kapag wala */
    public static String startDate(Student s) {
        String raw = s.getStartTrainingDate() != null && !s.getStartTrainingDate().isBlank()
                ? s.getStartTrainingDate()
                : s.getDeployedDate();
        return raw == null || raw.length() < 10 ? null : raw.substring(0, 10);
    }

    /**
     * Batch 29: ang address ng company mula sa address form (Company information at ang listahan).
     * parts = bahagi-bahagi; parts null = ang buong tinype na teksto (coordinator lang, Q5).
     */
    public PreparedChange checkCompanyAddress(Company company, AddressRules.Input parts, String text) {
        FieldErrors e = new FieldErrors();
        AddressRules.Change ch = AddressRules.resolve(psgc, e, "address", parts, text, company.getAddress(), true, true);
        if (!e.isEmpty()) throw ActionException.bad(e.map().values().iterator().next());
        long affected = countStudents(departmentRepository.findAllByCompanyIds(List.of(company.getId())));
        String old = nz(company.getAddress());
        if (ch.kind() == AddressRules.Kind.KEEP) return new PreparedChange("Company address", old, old, affected, null);
        return new PreparedChange("Company address", old, ch.text(), affected, () -> {
            AddressRules.applyTo(company, ch);
            companyRepository.save(company);
        });
    }

    // ---------------------------------------------------------------------

    private PreparedChange change(String label, String old, String value, long affected,
                                  Runnable set, Object entity) {
        if (old.equals(value)) return new PreparedChange(label, old, value, affected, null);
        return new PreparedChange(label, old, value, affected, () -> {
            set.run();
            if (entity instanceof Company c) companyRepository.save(c);
            else if (entity instanceof Department d) departmentRepository.save(d);
        });
    }

    public long countStudents(Collection<Department> departments) {
        if (departments.isEmpty()) return 0;

        long total = 0;
        List<Long> ids = departments.stream().map(Department::getId).toList();
        for (Object[] row : studentRepository.countByDepartmentIds(ids)) {
            total += (Long) row[1];
        }
        return total;
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ");
    }

    private static String nz(String v) {
        return v == null ? "" : v.trim();
    }
}

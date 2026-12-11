package com.iodev.practicum.controller;

import com.iodev.practicum.dto.CompanyManagementDtos.*;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.CompanyNature;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.repository.CompanyNatureRepository;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.SemesterRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import com.iodev.practicum.service.CompanyNatures;
import java.util.stream.Collectors;
import com.iodev.practicum.model.DepartmentMoaFile;
import com.iodev.practicum.repository.DepartmentMoaFileRepository;
import com.iodev.practicum.service.FieldErrors;
import com.iodev.practicum.service.SkillService;
import com.iodev.practicum.service.AddressRules;
import com.iodev.practicum.service.SupervisorResolver;


@RestController
@RequestMapping("/api/coordinator/companies")
public class CompanyManagementController {

    @Autowired private com.iodev.practicum.service.CompanySlots companySlots;
    @Autowired private com.iodev.practicum.service.CompanyArchiveService archives;
    @Autowired private com.iodev.practicum.service.PsgcList psgc;

    @Autowired private com.iodev.practicum.repository.DeploymentQueries deploymentQueries;


    @Autowired
    private CoordinatorRepository coordinatorRepository;

    @Autowired
    private CompanyRepository companyRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private CompanyNatureRepository natureRepository;

    @Autowired
    private SemesterRepository semesterRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private DepartmentMoaFileRepository moaFileRepository;

    @Autowired
    private SkillService skillService;

    // =====================================================================
    // Listahan
    // =====================================================================

        @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> list(@RequestParam Long semesterId, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        List<Company> companies = companyRepository.findAllForManagement(coordinator.getId(), semesterId);
        List<Department> departments = companies.isEmpty()
                ? List.of()
                : departmentRepository.findAllByCompanyIds(companies.stream().map(Company::getId).toList());

        Map<Long, Long> filled = filledCounts(departments);
        // Iisang kahulugan ng "deployed" (Companies, Company information, Analytics, Dashboard)
        Map<Long, Long> deployedByDepartment = deploymentQueries.deployedByDepartment(coordinator.getId(), semesterId);
        Map<Long, Long> deployedByCompany = deploymentQueries.deployedByCompany(coordinator.getId(), semesterId);
        Map<Long, List<Department>> byCompany =
                departments.stream().collect(Collectors.groupingBy(d -> d.getCompany().getId()));

        Map<Long, List<MoaFileItem>> moaFiles = new HashMap<>();
        if (!departments.isEmpty()) {
            for (DepartmentMoaFile f : moaFileRepository.findByDepartmentIds(
                    departments.stream().map(Department::getId).toList())) {
                moaFiles.computeIfAbsent(f.getDepartment().getId(), k -> new ArrayList<>())
                        .add(MoaFileItem.from(f));
            }
        }

        Map<Long, List<String>> skillsOf = skillService.companySkills(companies.stream().map(Company::getId).toList());
        List<CompanyItem> items = new ArrayList<>();
        for (Company c : companies) {
            List<DepartmentItem> deptItems = byCompany.getOrDefault(c.getId(), List.of()).stream()
                    .map(d -> toItem(
                            d,
                            filled.getOrDefault(d.getId(), 0L),
                            moaFiles.getOrDefault(d.getId(), List.of()),
                            deployedByDepartment.getOrDefault(d.getId(), 0L)))
                    .toList();

            long placed = deptItems.stream().mapToLong(DepartmentItem::filled).sum();
            int slots = deptItems.stream().filter(d -> !d.archived()).mapToInt(DepartmentItem::slots).sum();

            CompanyNature nature = c.getNature();
            items.add(new CompanyItem(
                    c.getId(), c.getName(), c.getAddress(), c.getLocation(), c.getContactNumber(),
                    nature == null ? null : nature.getId(), CompanyNatures.label(c),
                    // Blangko ang "N/A" para hindi ito lumabas sa Edit company at hindi maibalik sa pag-save
                    c.getDescription(),
                    SupervisorResolver.cleanOrNull(c.getImsupFullname()),
                    SupervisorResolver.cleanOrNull(c.getImsupPosition()),
                    SupervisorResolver.cleanOrNull(c.getImsupContactNumber()),
                    SupervisorResolver.cleanOrNull(c.getImsupEmail()),
                    c.getImsupCompEvidIdentity(), c.getImsupCompEvidIdentityNo(),
                    Boolean.TRUE.equals(c.getIsArchived()), placed, slots, deptItems,
                    skillsOf.getOrDefault(c.getId(), List.of()),
                    CompanyNatures.isOther(nature) ? CompanyNatures.cleanOther(c.getNatureOther()) : null,
                    deployedByCompany.getOrDefault(c.getId(), 0L),
                    AddressRules.view(c.getAddressParts(), c.getAddress())));
        }

        List<NatureItem> natures = natureRepository.findAll(Sort.by("name")).stream()
                .map(n -> new NatureItem(n.getId(), n.getName()))
                .toList();

        return ResponseEntity.ok(new CompaniesResponse(semesterId, items, natures,
                com.iodev.practicum.service.MoaStatus.today().toString(), coordinator.getMoaWarningDays()));
    }

    // =====================================================================
    // Company
    // =====================================================================

    @PostMapping
    @Transactional
    public ResponseEntity<?> createCompany(@RequestBody CompanyRequest request, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        if (request == null) return bad("Request body is required.");
        if (request.semesterId() == null) return bad("Please select a semester.");
        Semester semester = semesterRepository.findById(request.semesterId()).orElse(null);
        if (semester == null) return bad("Selected semester was not found.");
        if (Boolean.TRUE.equals(semester.getIsArchived())) throw new com.iodev.practicum.service.SemesterArchivedException(); // Batch 24: pare-parehong 409

        FieldErrors errors = validateCompany(request);
        AddressRules.Change address = AddressRules.resolve(psgc, errors, "address", request.addressParts(),
                request.address(), null, true, true);
        validateDepartments(errors, request, null);
        if (request.skills() != null && !errors.map().containsKey("skills")) {
            String skillsLimit = skillService.companyProblem(request.skills(), 0);
            if (skillsLimit != null) errors.add("skills", skillsLimit);
        }
        if (errors.isEmpty() && companyRepository.nameExists(coordinator.getId(), semester.getId(), clean(request.name()))) {
            errors.add("name", "You already have a company with that name in this semester.");
        }
        if (!errors.isEmpty()) return errors.toResponse();

        CompanyNature nature = request.natureId() == null ? null : natureRepository.findById(request.natureId()).orElse(null);
        if (request.natureId() != null && nature == null) return new FieldErrors().add("natureId", CompanyNatures.NOT_FOUND).toResponse();

        Company company = new Company();
        company.setCoordinator(coordinator);
        company.setSemester(semester);
        company.setIsArchived(false);
        applyCompany(company, request, nature);
        AddressRules.applyTo(company, address);
        company = companyRepository.save(company);
        long naStudents = applyDepartments(company, request);
        if (request.skills() != null) skillService.setCompanySkills(company, request.skills());

        return ResponseEntity.ok(Map.of("id", company.getId(), "naStudents", naStudents));
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<?> updateCompany(@PathVariable Long id,
                                           @RequestBody CompanyRequest request,
                                           Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Company company = companyRepository.findById(id).orElse(null);
        // Ang hiling mula sa company link ay inaayos sa Requests tab, hindi dito
        if (company == null || company.isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!owns(coordinator, company)) return notOwner();

        if (request == null) return bad("Request body is required.");
        FieldErrors errors = validateCompany(request);
        // Batch 29: ang lumang tinype na address na hindi binago ay hindi ginagalaw (KEEP)
        AddressRules.Change address = AddressRules.resolve(psgc, errors, "address", request.addressParts(),
                request.address(), company.getAddress(), true, true);
        validateDepartments(errors, request, company);
        // Batch 14: hanggang 30 skills (ang dating mas marami ay puwedeng magbawas lang)
        if (request.skills() != null && !errors.map().containsKey("skills")) {
            String skillsLimit = skillService.companyProblem(request.skills(),
                    skillService.companySkillNames(company.getId()).size());
            if (skillsLimit != null) errors.add("skills", skillsLimit);
        }
        if (errors.isEmpty() && companyRepository.nameExistsExcluding(
                coordinator.getId(), company.getSemester().getId(), clean(request.name()), id)) {
            errors.add("name", "You already have a company with that name in this semester.");
        }
        if (!errors.isEmpty()) return errors.toResponse();

        CompanyNature nature = request.natureId() == null ? null : natureRepository.findById(request.natureId()).orElse(null);
        if (request.natureId() != null && nature == null) return new FieldErrors().add("natureId", CompanyNatures.NOT_FOUND).toResponse();

        applyCompany(company, request, nature);
        AddressRules.applyTo(company, address);
        companyRepository.save(company);
        long naStudents = applyDepartments(company, request);
        if (request.skills() != null) skillService.setCompanySkills(company, request.skills());
        return ResponseEntity.ok(Map.of("id", company.getId(), "naStudents", naStudents));
    }

    @PatchMapping("/{id}/archive")
    @Transactional
    public ResponseEntity<?> archiveCompany(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Company company = companyRepository.findById(id).orElse(null);
        // Ang hiling mula sa company link ay inaayos sa Requests tab, hindi dito
        if (company == null || company.isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!owns(coordinator, company)) return notOwner();

        // Batch 36: iisang rules sa isa-isa at sa bulk (CompanyArchiveService)
        try {
            archives.archive(company);
        } catch (com.iodev.practicum.service.ActionException e) {
            return e.toResponse();
        }
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/{id}/restore")
    @Transactional
    public ResponseEntity<?> restoreCompany(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Company company = companyRepository.findById(id).orElse(null);
        // Ang hiling mula sa company link ay inaayos sa Requests tab, hindi dito
        if (company == null || company.isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!owns(coordinator, company)) return notOwner();

        // Batch 36: iisang rules sa isa-isa at sa bulk (CompanyArchiveService)
        try {
            archives.restore(company);
        } catch (com.iodev.practicum.service.ActionException e) {
            return e.toResponse();
        }
        return ResponseEntity.ok().build();
    }

    // =====================================================================
    // Department
    // =====================================================================

    @PostMapping("/{companyId}/departments")
    @Transactional
    public ResponseEntity<?> createDepartment(@PathVariable Long companyId,
                                              @RequestBody DepartmentRequest request,
                                              Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Company company = companyRepository.findById(companyId).orElse(null);
        // Ang hiling mula sa company link ay inaayos sa Requests tab, hindi dito
        if (company == null || company.isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!owns(coordinator, company)) return notOwner();
        if (Boolean.TRUE.equals(company.getIsArchived())) return bad("Restore the company first.");

        String error = validateDepartment(request);
        if (error != null) return bad(error);

        String name = clean(request.name());
        if (departmentRepository.nameExistsInCompany(companyId, name)) {
            return conflict("This company already has a department with that name.");
        }

        Department department = new Department();
        department.setCompany(company);
        department.setIsArchived(false);
        applyDepartment(department, request);

        return ResponseEntity.ok(Map.of("id", departmentRepository.save(department).getId()));
    }

    @PutMapping("/departments/{id}")
    @Transactional
    public ResponseEntity<?> updateDepartment(@PathVariable Long id,
                                              @RequestBody DepartmentRequest request,
                                              Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Department department = departmentRepository.findById(id).orElse(null);
        if (department == null || department.getCompany().isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!owns(coordinator, department.getCompany())) return notOwner();

        String error = validateDepartment(request);
        if (error != null) return bad(error);

        long filled = filledCounts(List.of(department)).getOrDefault(id, 0L);
        if (request.slots() < filled) {
            return bad("This department already has " + filled
                    + " student(s) placed. Slots can't be lower than that.");
        }

        String name = clean(request.name());
        if (departmentRepository.nameExistsInCompanyExcluding(department.getCompany().getId(), name, id)) {
            return conflict("This company already has a department with that name.");
        }

        applyDepartment(department, request);
        return ResponseEntity.ok(Map.of("id", departmentRepository.save(department).getId()));
    }

    @PatchMapping("/departments/{id}/approval")
    @Transactional
    public ResponseEntity<?> approval(@PathVariable Long id,
                                      @RequestBody ApprovalRequest request,
                                      Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Department department = departmentRepository.findById(id).orElse(null);
        if (department == null || department.getCompany().isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!owns(coordinator, department.getCompany())) return notOwner();

        String status = request == null || request.status() == null ? "" : request.status().trim();
        if (!status.equalsIgnoreCase("APPROVED") && !status.equalsIgnoreCase("PENDING")) {
            return bad("Status must be APPROVED or PENDING.");
        }

        department.setStatus(status.toLowerCase());
        departmentRepository.save(department);
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/departments/{id}/archive")
    @Transactional
    public ResponseEntity<?> archiveDepartment(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Department department = departmentRepository.findById(id).orElse(null);
        if (department == null || department.getCompany().isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!owns(coordinator, department.getCompany())) return notOwner();

        long filled = filledCounts(List.of(department)).getOrDefault(id, 0L);
        if (filled > 0) {
            return bad("This department still has " + filled
                    + " student(s) placed. Remove them from the department first.");
        }

        department.setIsArchived(true);
        departmentRepository.save(department);
        return ResponseEntity.ok().build();
    }

    @PatchMapping("/departments/{id}/restore")
    @Transactional
    public ResponseEntity<?> restoreDepartment(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Department department = departmentRepository.findById(id).orElse(null);
        if (department == null || department.getCompany().isHiddenRequest()) return ResponseEntity.notFound().build();
        if (!owns(coordinator, department.getCompany())) return notOwner();

        if (Boolean.TRUE.equals(department.getCompany().getIsArchived())) {
            return bad("Restore the company first.");
        }
        if (departmentRepository.nameExistsInCompanyExcluding(
                department.getCompany().getId(), department.getName(), id)) {
            return conflict("An active department with that name already exists. Rename one of them first.");
        }

        department.setIsArchived(false);
        departmentRepository.save(department);
        return ResponseEntity.ok().build();
    }

    // =====================================================================
    // Mga helper
    // =====================================================================

    private Coordinator current(Authentication authentication) {
        return coordinatorRepository.findByUserEmail(authentication.getName()).orElse(null);
    }

    private boolean owns(Coordinator coordinator, Company company) {
        return company.getCoordinator().getId().equals(coordinator.getId());
    }

    private ResponseEntity<?> noProfile() {
        return ResponseEntity.status(403).body("Coordinator profile not found.");
    }

    private ResponseEntity<?> notOwner() {
        return ResponseEntity.status(403).body("You can only manage your own companies.");
    }

    private ResponseEntity<?> bad(String message) {
        return ResponseEntity.badRequest().body(message);
    }

    private ResponseEntity<?> conflict(String message) {
        return ResponseEntity.status(409).body(message);
    }

    /** Batch 37: ang slots ng N/A ay puwedeng blangko (0 = "No slots yet") */
    static final String NA_SLOTS_ERROR = "Slots must be a number from 1 to 500, or blank for no slots yet.";

    private static String clean(String value) {
        return value == null ? "" : value.trim().replaceAll("\\s+", " ");
    }

    private String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    /** Batch 19: nasa CompanySlots na (iisa sa Companies directory ng student) */
    private Map<Long, Long> filledCounts(Collection<Department> departments) {
        return companySlots.filledByDepartment(departments);
    }

    private DepartmentItem toItem(Department d, long filled, List<MoaFileItem> files) {
        return toItem(d, filled, files, 0L);
    }

    private DepartmentItem toItem(Department d, long filled, List<MoaFileItem> files, long deployed) {
        String status = d.getStatus() == null || d.getStatus().isBlank()
                ? "PENDING"
                : d.getStatus().trim().toUpperCase();

        return new DepartmentItem(
                d.getId(), d.getName(), d.getSlots() == null ? 0 : d.getSlots(), filled,
                SupervisorResolver.cleanOrNull(d.getSupervisorFullname()),
                SupervisorResolver.cleanOrNull(d.getSupervisorPosition()),
                SupervisorResolver.cleanOrNull(d.getSupervisorContactNumber()),
                SupervisorResolver.cleanOrNull(d.getSupervisorEmail()),
                status, d.getMoaStart(), d.getMoaExpiration(),
                Boolean.TRUE.equals(d.getIsArchived()), files, deployed);
    }

    private LocalDate parseDate(String raw, String label) {
        if (raw == null || raw.isBlank()) return null;
        try {
            LocalDate date = LocalDate.parse(raw.trim());
            if (date.getYear() < 2000 || date.getYear() > 2100) {
                throw new IllegalArgumentException(label + " must be between the years 2000 and 2100.");
            }
            return date;
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(label + " must look like 2026-10-30.");
        }
    }

    /** Mga detalye ng company at ang immediate supervisor (kailangan lahat), bawat field */
    private FieldErrors validateCompany(CompanyRequest r) {
        FieldErrors e = new FieldErrors();
        String name = clean(r.name());
        String location = clean(r.location());
        String contact = SupervisorResolver.cleanContact(r.contactNumber());
        String idType = clean(r.idType());
        String idNumber = clean(r.idNumber());
        String description = r.description() == null ? "" : r.description().trim();

        if (name.isEmpty()) e.add("name", "Enter the company name.");
        else if (name.length() > 255) e.add("name", "Company name is too long (max 255 characters).");
        // Batch 35: opsyonal ang nature (walang pinili = "Not specified")
        if (r.natureId() != null) {
            CompanyNature chosen = natureRepository.findById(r.natureId()).orElse(null);
            if (chosen == null) e.add("natureId", CompanyNatures.NOT_FOUND);
            else {
                String natureError = CompanyNatures.problem(chosen, r.natureOther());
                if (natureError != null) e.add("natureOther", natureError);
            }
        }
        if (location.length() > 255) e.add("location", "Location is too long (max 255 characters).");
        // Batch 28: opsyonal ang contact number ng company (sinusuri kapag may laman)
        String contactProblem = SupervisorResolver.companyContactProblem(contact);
        if (contactProblem != null) e.add("contactNumber", contactProblem);
        // Kailangan ang pangalan ng immediate supervisor (ginagamit kapag walang supervisor ang department);
        // Batch 28: opsyonal ang posisyon, contact number at email
        SupervisorResolver.requireName(e, "supervisor", r.supervisorName(), r.supervisorPosition(),
                r.supervisorContactNumber(), r.supervisorEmail());
        if (idType.length() > 255 || idNumber.length() > 255) e.add("idType", "The supervisor ID details are too long.");
        if (description.length() > 5000) e.add("description", "The description is too long (max 5000 characters).");
        String skillsError = SkillService.validate(r.skills());
        if (skillsError != null) e.add("skills", skillsError);
        return e;
    }

    /** Totoong department (hindi ang N/A na placeholder at hindi hiling na pending o declined) */
    private static boolean isReal(Department d) {
        String status = d.getStatus() == null ? "approved" : d.getStatus().trim().toLowerCase();
        return !SupervisorResolver.isPlaceholderDepartment(d.getName()) && status.equals("approved");
    }

    private static String placed(List<Department> departments, Map<Long, Long> filled) {
        return departments.stream()
                .map(d -> clean(d.getName()) + " (" + filled.getOrDefault(d.getId(), 0L) + ")")
                .collect(Collectors.joining(", "));
    }

    /**
     * "Does this company have departments?": Yes = listahan (kahit isa, natatanging pangalan, slots 1 hanggang 500,
     * opsyonal na supervisor); No = N/A na department na may slots. Hindi pinapayagang alisin ang department na may student.
     */
    private void validateDepartments(FieldErrors e, CompanyRequest r, Company company) {
        if (r.hasDepartments() == null && r.departments() == null) return; // lumang client: hindi ginagalaw
        List<Department> existing = company == null ? List.of()
                : departmentRepository.findAllByCompanyIds(List.of(company.getId()));
        Map<Long, Long> filled = filledCounts(existing);
        List<Department> activeReal = existing.stream()
                .filter(d -> !Boolean.TRUE.equals(d.getIsArchived()) && isReal(d)).toList();

        if (Boolean.TRUE.equals(r.hasDepartments())) {
            List<DepartmentRow> rows = r.departments() == null ? List.of() : r.departments();
            if (rows.isEmpty()) e.add("departments", "Add at least one department, or choose No.");
            // Batch 37: kahit isang aktibo (ang naka-archive ay nasa listahan din para maibalik)
            else if (rows.stream().allMatch(x -> Boolean.TRUE.equals(x.archived()))) {
                e.add("departments", "Keep at least one active department, or choose No.");
            }
            Set<String> seen = new HashSet<>();
            Set<Long> kept = new HashSet<>();
            for (int i = 0; i < rows.size(); i++) {
                DepartmentRow row = rows.get(i);
                String at = "departments[" + i + "].";
                String name = clean(row.name());
                boolean archiving = Boolean.TRUE.equals(row.archived());
                if (name.isEmpty()) e.add(at + "name", "Enter the department name.");
                else if (name.length() > 255) e.add(at + "name", "Department name is too long (max 255 characters).");
                else if (SupervisorResolver.isPlaceholderDepartment(name)) {
                    e.add(at + "name", "N/A is used when the company has no departments. Choose No instead.");
                } else if (!archiving && !seen.add(name.toLowerCase())) e.add(at + "name", "This department is already in the list.");
                if (row.slots() == null || row.slots() < 1 || row.slots() > 500) {
                    e.add(at + "slots", "Slots must be a number from 1 to 500.");
                }
                SupervisorResolver.optionalPair(e, at + "supervisor", row.supervisorFullname(), row.supervisorPosition(),
                        row.supervisorContactNumber(), row.supervisorEmail());
                if (row.status() != null && !validStatus(row.status())) e.add(at + "status", "Status must be APPROVED or PENDING.");
                Department d = row.id() == null ? null
                        : existing.stream().filter(x -> x.getId().equals(row.id())).findFirst().orElse(null);
                checkMoa(e, at, row.moaStart(), row.moaExpiration(), d);
                if (row.id() != null) {
                    if (d == null) {
                        e.add(at + "name", "This department wasn't found in this company.");
                        continue;
                    }
                    kept.add(d.getId());
                    long n = filled.getOrDefault(d.getId(), 0L);
                    if (row.slots() != null && row.slots() < n) {
                        e.add(at + "slots", n + " student(s) are placed here, so slots can't be lower than that.");
                    }
                    // Gaya ng Archive department: hindi habang may student
                    if (archiving && !Boolean.TRUE.equals(d.getIsArchived()) && n > 0) {
                        e.add(at + "archived", "This department still has " + n
                                + " student(s) placed. Remove them from the department first.");
                    }
                } else if (archiving) {
                    e.add(at + "archived", "Save the department first, then archive it.");
                }
            }
            List<Department> removedWithStudents = activeReal.stream()
                    .filter(d -> !kept.contains(d.getId()) && filled.getOrDefault(d.getId(), 0L) > 0).toList();
            if (!removedWithStudents.isEmpty()) {
                e.add("departments", "Reassign the students in " + placed(removedWithStudents, filled)
                        + " before removing " + (removedWithStudents.size() == 1 ? "it." : "them."));
            }
        } else {
            // Batch 37: opsyonal ang slots ng company na walang department (blangko o 0 = "No slots yet")
            Integer slots = r.naSlots() == null ? Integer.valueOf(0) : r.naSlots();
            if (slots < 0 || slots > 500) e.add("naSlots", NA_SLOTS_ERROR);
            List<Department> withStudents = activeReal.stream().filter(d -> filled.getOrDefault(d.getId(), 0L) > 0).toList();
            if (!withStudents.isEmpty()) {
                e.add("hasDepartments", "Reassign the students in " + placed(withStudents, filled) + " first, then choose No.");
            }
            Department na = existing.stream().filter(d -> SupervisorResolver.isPlaceholderDepartment(d.getName())).findFirst().orElse(null);
            long onNa = na == null ? 0 : filled.getOrDefault(na.getId(), 0L);
            if (onNa > 0 && slots < onNa) e.add("naSlots", onNa + " student(s) are placed under N/A, so slots can't be lower than that.");
            // Batch 37: ang MOA at approval ng company na walang department (nasa N/A)
            checkMoa(e, "na", r.naMoaStart(), r.naMoaExpiration(), na);
            if (r.naStatus() != null && !validStatus(r.naStatus())) e.add("naStatus", "Status must be APPROVED or PENDING.");
        }
    }

    private static boolean validStatus(String status) {
        String s = status.trim();
        return s.equalsIgnoreCase("APPROVED") || s.equalsIgnoreCase("PENDING");
    }

    /**
     * Batch 37: parehong tuntunin ng MOA cell sa listahan at ng Edit department (2000 hanggang 2100, hindi bago ang
     * katapusan sa simula). null = hindi binago (ginagamit ang naka-save para sa paghahambing); "" = buburahin.
     * Ang key ay prefix + "MoaStart"/"MoaExpiration" para sa N/A ("na"), o prefix + "moaStart" para sa department.
     */
    private void checkMoa(FieldErrors e, String prefix, String rawStart, String rawEnd, Department current) {
        boolean na = prefix.equals("na");
        String startKey = na ? "naMoaStart" : prefix + "moaStart";
        String endKey = na ? "naMoaExpiration" : prefix + "moaExpiration";
        LocalDate start = null, end = null;
        boolean ok = true;
        try {
            start = rawStart != null ? parseDate(rawStart, "MOA start date") : current == null ? null : storedDate(current.getMoaStart());
        } catch (IllegalArgumentException ex) {
            e.add(startKey, ex.getMessage());
            ok = false;
        }
        try {
            end = rawEnd != null ? parseDate(rawEnd, "MOA expiration date") : current == null ? null : storedDate(current.getMoaExpiration());
        } catch (IllegalArgumentException ex) {
            e.add(endKey, ex.getMessage());
            ok = false;
        }
        if (ok && start != null && end != null && end.isBefore(start)) {
            e.add(endKey, "The MOA expiration can't be before its start date.");
        }
    }

    /** Ang naka-save na petsa (yyyy-MM-dd o may oras pa); null kapag blangko o hindi mabasa */
    private static LocalDate storedDate(String v) {
        if (v == null || v.isBlank()) return null;
        try {
            return LocalDate.parse(v.trim().length() >= 10 ? v.trim().substring(0, 10) : v.trim());
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    /** "" = burahin; kung hindi, ang petsa (nasuri na ng checkMoa) */
    private String dateOrNull(String raw, String label) {
        LocalDate d = parseDate(raw, label);
        return d == null ? null : d.toString();
    }

    /** Isinusulat ang pinili; ibinabalik kung ilang student ang naiwan sa N/A (kapag Yes) */
    private long applyDepartments(Company company, CompanyRequest r) {
        if (r.hasDepartments() == null && r.departments() == null) return 0;
        List<Department> existing = departmentRepository.findAllByCompanyIds(List.of(company.getId()));
        Map<Long, Long> filled = filledCounts(existing);
        Department na = existing.stream()
                .filter(d -> SupervisorResolver.isPlaceholderDepartment(d.getName()))
                .min((a, b) -> Boolean.compare(Boolean.TRUE.equals(a.getIsArchived()), Boolean.TRUE.equals(b.getIsArchived())))
                .orElse(null);

        if (Boolean.TRUE.equals(r.hasDepartments())) {
            Set<Long> kept = new HashSet<>();
            Department first = null;
            List<DepartmentRow> rows = r.departments() == null ? List.of() : r.departments();
            // Batch 37: ang naka-archive na nasa form na rin (may sariling hilera) ay hindi muling ginagamit ng bagong hilera
            Set<Long> listed = new HashSet<>();
            rows.forEach(x -> { if (x.id() != null) listed.add(x.id()); });
            for (DepartmentRow row : rows) {
                String name = clean(row.name());
                Department d = row.id() == null ? null
                        : existing.stream().filter(x -> x.getId().equals(row.id())).findFirst().orElse(null);
                if (d == null) {
                    // Ibinabalik ang naka-archive na department na may parehong pangalan, sa halip na gumawa ng kapareho
                    d = existing.stream()
                            .filter(x -> Boolean.TRUE.equals(x.getIsArchived()) && isReal(x) && !listed.contains(x.getId())
                                    && clean(x.getName()).equalsIgnoreCase(name))
                            .findFirst().orElse(null);
                }
                if (d == null) {
                    d = new Department();
                    d.setCompany(company);
                }
                d.setName(name);
                d.setSlots(row.slots());
                // Batch 37: approval at archive mula sa Edit company (null = gaya ng dati: approved at aktibo)
                d.setStatus(row.status() == null ? "approved" : row.status().trim().toLowerCase());
                d.setIsArchived(Boolean.TRUE.equals(row.archived()));
                if (row.moaStart() != null) d.setMoaStart(dateOrNull(row.moaStart(), "MOA start date"));
                if (row.moaExpiration() != null) d.setMoaExpiration(dateOrNull(row.moaExpiration(), "MOA expiration date"));
                d.setSupervisorFullname(clean(row.supervisorFullname()));
                d.setSupervisorPosition(clean(row.supervisorPosition()));
                d.setSupervisorContactNumber(SupervisorResolver.cleanContact(row.supervisorContactNumber()));
                d.setSupervisorEmail(clean(row.supervisorEmail()).toLowerCase());
                d = departmentRepository.save(d);
                kept.add(d.getId());
                if (first == null && !Boolean.TRUE.equals(row.archived())) first = d;
            }
            // Mga inalis sa listahan (walang student, nasuri na): archive, hindi binubura
            for (Department d : existing) {
                if (!Boolean.TRUE.equals(d.getIsArchived()) && isReal(d) && !kept.contains(d.getId())) {
                    d.setIsArchived(true);
                    departmentRepository.save(d);
                }
            }
            // Batch 37 (Q9): No → Yes: inililipat ang MOA dates at signed MOA files ng N/A sa unang aktibong department
            if (Boolean.TRUE.equals(r.moveNaMoa()) && na != null) moveMoa(na, first);
            // Ang N/A ay naiiwan para sa mga student na nandoon pa; kung wala na, archive
            if (na != null && !Boolean.TRUE.equals(na.getIsArchived())) {
                long onNa = filled.getOrDefault(na.getId(), 0L);
                if (onNa == 0) {
                    na.setIsArchived(true);
                    departmentRepository.save(na);
                }
                return onNa;
            }
            return 0;
        }

        // No: walang student ang mga totoong department (nasuri na), kaya archive; N/A ang ginagamit
        for (Department d : existing) {
            if (!Boolean.TRUE.equals(d.getIsArchived()) && isReal(d)) {
                d.setIsArchived(true);
                departmentRepository.save(d);
            }
        }
        if (na == null) {
            na = new Department();
            na.setCompany(company);
            na.setName("N/A");
            na.setSupervisorFullname("");
            na.setSupervisorPosition("");
            na.setSupervisorContactNumber("");
            na.setSupervisorEmail("");
        }
        na.setSlots(r.naSlots() == null ? 0 : r.naSlots());
        // Batch 37: ang approval at MOA ng company na walang department (null = gaya ng dati)
        na.setStatus(r.naStatus() == null ? "approved" : r.naStatus().trim().toLowerCase());
        na.setIsArchived(false);
        if (r.naMoaStart() != null) na.setMoaStart(dateOrNull(r.naMoaStart(), "MOA start date"));
        if (r.naMoaExpiration() != null) na.setMoaExpiration(dateOrNull(r.naMoaExpiration(), "MOA expiration date"));
        departmentRepository.save(na);
        return 0;
    }

    /** Batch 37 (Q9): MOA dates (kung wala pang sarili ang department) at lahat ng signed MOA file ng N/A */
    private void moveMoa(Department na, Department target) {
        if (target == null || target.getId().equals(na.getId())) return;
        boolean naHasDates = na.getMoaStart() != null || na.getMoaExpiration() != null;
        if (naHasDates && target.getMoaStart() == null && target.getMoaExpiration() == null) {
            target.setMoaStart(na.getMoaStart());
            target.setMoaExpiration(na.getMoaExpiration());
            departmentRepository.save(target);
        }
        if (naHasDates) {
            na.setMoaStart(null);
            na.setMoaExpiration(null);
            departmentRepository.save(na);
        }
        for (DepartmentMoaFile f : moaFileRepository.findByDepartmentIds(List.of(na.getId()))) {
            f.setDepartment(target);
            moaFileRepository.save(f);
        }
    }

    private void applyCompany(Company company, CompanyRequest r, CompanyNature nature) {
        company.setName(clean(r.name()));
        company.setNature(nature);
        company.setNatureOther(CompanyNatures.storedOther(nature, r.natureOther()));
        // Batch 29: ang address ay sa AddressRules.applyTo (pagkatapos nito); ang location ay napapalitan kapag bahagi-bahagi
        if (r.location() != null) company.setLocation(emptyToNull(clean(r.location())));
        // Contact number: malayang teksto, trim lang (puwedeng higit sa isang numero); Batch 28: blangko = NULL
        company.setContactNumber(SupervisorResolver.cleanContactOrNull(r.contactNumber()));
        company.setImsupFullname(SupervisorResolver.clean(r.supervisorName()));
        company.setImsupPosition(SupervisorResolver.cleanOrNull(r.supervisorPosition()));
        company.setImsupContactNumber(SupervisorResolver.cleanContactOrNull(r.supervisorContactNumber()));
        company.setImsupEmail(SupervisorResolver.emailOrNull(r.supervisorEmail()));

        // Kapag hindi ipinadala (null), iniiwan ang dating laman para hindi mabura sa pag-edit
        if (r.description() != null) company.setDescription(emptyToNull(r.description().trim()));
        if (r.idType() != null) company.setImsupCompEvidIdentity(emptyToNull(clean(r.idType())));
        if (r.idNumber() != null) company.setImsupCompEvidIdentityNo(emptyToNull(clean(r.idNumber())));
    }

    private String validateDepartment(DepartmentRequest r) {
        if (r == null) return "Request body is required.";

        String name = clean(r.name());
        String supervisor = clean(r.supervisorFullname());
        String position = clean(r.supervisorPosition());
        String contact = clean(r.supervisorContactNumber());
        String email = clean(r.supervisorEmail());
        String status = r.status() == null ? "" : r.status().trim();

        if (name.isEmpty()) return "Department name is required.";
        if (name.length() > 255) return "Department name is too long (max 255 characters).";
        if (r.slots() == null || r.slots() < 1 || r.slots() > 500) {
            return "Slots must be a number from 1 to 500.";
        }
        // Opsyonal ang supervisor ng department; kapag blangko, ang immediate supervisor ng company ang gagamitin
        String supError = SupervisorResolver.validate(supervisor, position, contact, email, "supervisor");
        if (supError != null) return supError;
        if (!status.isEmpty() && !status.equalsIgnoreCase("APPROVED") && !status.equalsIgnoreCase("PENDING")) {
            return "Status must be APPROVED or PENDING.";
        }

        try {
            LocalDate start = parseDate(r.moaStart(), "MOA start date");
            LocalDate end = parseDate(r.moaExpiration(), "MOA expiration date");
            if (start != null && end != null && end.isBefore(start)) {
                return "The MOA expiration can't be before its start date.";
            }
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        return null;
    }

    private void applyDepartment(Department d, DepartmentRequest r) {
        LocalDate start = parseDate(r.moaStart(), "MOA start date");
        LocalDate end = parseDate(r.moaExpiration(), "MOA expiration date");
        boolean approved = r.status() != null && r.status().trim().equalsIgnoreCase("APPROVED");

        d.setName(clean(r.name()));
        d.setSlots(r.slots());
        if (SupervisorResolver.isPlaceholderDepartment(d.getName())) {
            // N/A: walang sariling supervisor (ang immediate supervisor ng company ang ginagamit).
            // Bago: blangko. Dati na: hindi ginagalaw ang lumang laman (inaayos gamit ang SQL, hindi awtomatiko).
            if (d.getId() == null) {
                d.setSupervisorFullname("");
                d.setSupervisorPosition("");
                d.setSupervisorContactNumber("");
                d.setSupervisorEmail("");
            }
        } else {
            d.setSupervisorFullname(clean(r.supervisorFullname()));
            // Blangkong teksto ang walang laman (hindi null), para hindi mabangga ang NOT NULL sa database
            d.setSupervisorPosition(clean(r.supervisorPosition()));
            d.setSupervisorContactNumber(SupervisorResolver.cleanContact(r.supervisorContactNumber()));
            d.setSupervisorEmail(clean(r.supervisorEmail()).toLowerCase());
        }
        d.setStatus(approved ? "approved" : "pending");
        d.setMoaStart(start == null ? null : start.toString());
        d.setMoaExpiration(end == null ? null : end.toString());
    }
}
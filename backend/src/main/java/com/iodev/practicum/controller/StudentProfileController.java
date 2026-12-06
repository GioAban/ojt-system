package com.iodev.practicum.controller;

import com.iodev.practicum.service.SupervisorResolver;
import com.iodev.practicum.util.ContactNumbers;
import com.iodev.practicum.dto.StudentProfileDtos.CompaniesResponse;
import com.iodev.practicum.dto.StudentProfileDtos.CompanyDepartment;
import com.iodev.practicum.dto.StudentProfileDtos.CompanyEntry;
import com.iodev.practicum.dto.StudentProfileDtos.HomeResponse;
import com.iodev.practicum.dto.StudentProfileDtos.WorkCard;
import com.iodev.practicum.repository.SubmissionFileRepository;
import com.iodev.practicum.service.PrivacySettings;
import com.iodev.practicum.service.StudentWorkService;
import com.iodev.practicum.dto.StudentProfileDtos.Profile;
import com.iodev.practicum.dto.StudentProfileDtos.ProfileDetails;
import com.iodev.practicum.dto.StudentAccountDtos.CompleteProfileRequest;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.FieldErrors;
import com.iodev.practicum.service.StudentProfileService;
import com.iodev.practicum.service.StudentEmailChangeService;
import com.iodev.practicum.service.PreparedChange;
import com.iodev.practicum.dto.StudentProfileDtos.EmailChangeRequest;
import com.iodev.practicum.dto.StudentProfileDtos.EmailChangeSent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CompanyRepository;
import com.iodev.practicum.repository.DepartmentRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.function.Supplier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Ang sariling impormasyon ng student at ang mga company na pwede niyang pasukan. */
@RestController
@RequestMapping("/api/student")
public class StudentProfileController {

    /** Mga status na pwede nang mag-apply sa company */
    private static final Set<String> CAN_APPLY = Set.of("approved");

    @Autowired private StudentManagementRepository studentManagementRepository;
    @Autowired private com.iodev.practicum.service.CompanyDepartments companyDepartments;
    @Autowired private StudentRepository studentRepository;
    @Autowired private CompanyRepository companyRepository;
    @Autowired private DepartmentRepository departmentRepository;
    @Autowired private SubmissionFileRepository submissionFiles;
    @Autowired private StudentWorkService workService;
    @Autowired private PrivacySettings privacySettings;
    @Autowired private StudentProfileService studentProfiles;
    @Autowired private com.iodev.practicum.service.SkillService skillService;
    @Autowired private StudentEmailChangeService emailChanges;
    @Autowired private com.iodev.practicum.service.CoordinatorNotifier coordinatorNotifier;
    @Autowired private com.iodev.practicum.service.AccountEvents accountEvents;

    @GetMapping("/profile")
    @Transactional(readOnly = true)
    public ResponseEntity<?> profile(Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");

        return ResponseEntity.ok(profileOf(s));
    }

    private Profile profileOf(Student s) {
        Coordinator coordinator = s.getCoordinator();
        String coordinatorName = coordinatorName(s);

        Department d = s.getDepartment();
        return new Profile(
                s.getId(), s.getStudentNumber(), s.getFirstname(), s.getLastname(), s.getEmail(),
                s.getStatus(), s.getSemester() == null ? null : s.getSemester().getSemester(),
                coordinatorName,
                d == null ? null : d.getCompany().getName(),
                // Batch 17: walang department ang company → null ("—"); nasa N/A pero may department na → "No department yet"
                d == null ? null : com.iodev.practicum.service.CompanyDepartments.screenLabel(d,
                        companyDepartments.hasDepartments(d.getCompany().getId())),
                s.getRenderedHours(), requiredHours(s, coordinator),
                Boolean.TRUE.equals(s.getMustChangePassword()),
                !privacySettings.needsAcknowledgement(s.getPrivacyAckVersion()),
                s.needsProfile(),
                new ProfileDetails(s.getMiddleInitial(), s.getGender(), s.getYear(), s.getSubjectCode(),
                        s.getContact(), s.getBirthday(), s.getAddress(), s.getParent(), s.getGuardian(), s.getOjtSubjectCode(),
                        ContactNumbers.of(s)),
                emailChanges.pending(s), StudentEmailChangeService.allowed(s), s.getEmailVerifiedAt() != null);
    }

    // ---------------------------------------------------------------------
    // Batch 11: sariling pag-edit ng student (Profile)
    // ---------------------------------------------------------------------

    /**
     * Mga field na puwedeng baguhin ng student. Ang iba (Student ID, Subject code, email, status) ay hindi.
     * Batch 16: course = Course code (itinatala sa Account history); contacts = lahat ng contact number (hanggang 5).
     */
    private static final List<String> EDITABLE = List.of("firstname", "lastname", "middleInitial", "gender",
            "birthday", "year", "course", "contact", "contacts", "address", "parent", "guardian");
    /** Kailangang may laman (Batch 16: opsyonal na ang contact number) */
    private static final Set<String> REQUIRED = Set.of("firstname", "lastname", "gender", "course", "birthday",
            "address", "parent");
    /** Ginagamit sa mga report: may tahimik na abiso sa coordinator kapag binago */
    private static final Set<String> IDENTITY = Set.of("firstname", "lastname", "middleInitial", "gender", "year");

    /**
     * Binabago ng student ang sariling impormasyon (anumang bahagi ng EDITABLE). Parehong pagsusuri ng Students page
     * (StudentProfileService.check). 400 kasama ang error bawat field; ang ibang key (hal. studentNumber) ay 400.
     */
    @PatchMapping("/profile")
    @Transactional
    public ResponseEntity<?> updateProfile(@RequestBody(required = false) Map<String, Object> body,
                                           Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        if (s.needsProfile()) return ResponseEntity.status(409).body("Complete your profile first.");
        if (body == null || body.isEmpty()) return ResponseEntity.badRequest().body("Nothing to save.");
        for (String key : body.keySet()) {
            if (!EDITABLE.contains(key)) {
                return ResponseEntity.badRequest().body("That field can't be edited here: " + key + ".");
            }
        }

        FieldErrors errors = new FieldErrors();
        List<PreparedChange> changes = new ArrayList<>();
        List<String> identity = new ArrayList<>();
        for (String key : EDITABLE) {
            if (!body.containsKey(key)) continue;
            Object raw = body.get(key);
            // Batch 16: ang contacts ay listahan ng numero, sa ayos (ang una ang pangunahin)
            String value = raw instanceof List<?> list
                    ? String.join(ContactNumbers.SEPARATOR, list.stream().map(o -> o == null ? "" : o.toString()).toList())
                    : raw == null ? "" : raw.toString();
            if (REQUIRED.contains(key) && value.isBlank()) {
                errors.add(key, StudentProfileService.labelOf(key) + " is required.");
                continue;
            }
            try {
                PreparedChange change = studentProfiles.check(s, key, value);
                if (change.unchanged()) continue;
                changes.add(change);
                if (IDENTITY.contains(key)) {
                    identity.add(change.label() + (change.oldValue().isEmpty() ? "" : " (was " + change.oldValue() + ")"));
                }
            } catch (ActionException e) {
                errors.add(key, e.getMessage());
            }
        }
        if (!errors.isEmpty()) return errors.toResponse();

        changes.forEach(PreparedChange::run);
        // Batch 16: ang pagbabago ng Course code ng student mismo ay nasa Account history (luma at bago lang)
        for (PreparedChange c : changes) {
            if ("Course code".equals(c.label())) {
                String detail = (c.oldValue().isEmpty() ? "—" : c.oldValue()) + " → " + c.newValue();
                accountEvents.byStudent(s, com.iodev.practicum.model.StudentAccountEvent.COURSE_CODE_CHANGED,
                        detail.length() > 300 ? detail.substring(0, 300) : detail, null);
            }
        }
        if (!identity.isEmpty() && s.getCoordinator() != null) {
            String who = (s.getFirstname() + " " + s.getLastname()).trim();
            coordinatorNotifier.quietToCoordinator(s.getCoordinator().getId(), "profile_update",
                    who + " updated their profile",
                    String.join(", ", identity) + ".", "/coordinator/students");
        }
        return ResponseEntity.ok(profileOf(s));
    }

    /** Pagpapalit ng email: link sa bagong address; hindi pa nagbabago hanggang makumpirma */
    @PostMapping("/profile/email")
    @Transactional
    public ResponseEntity<?> requestEmailChange(@RequestBody(required = false) EmailChangeRequest body,
                                                Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        if (body == null) return ResponseEntity.badRequest().body("Enter your new email.");
        try {
            return ResponseEntity.accepted().body(new EmailChangeSent(
                    emailChanges.request(s, body.email(), body.password())));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Batch 16: link sa kasalukuyang email para makumpirma (para magamit ang Forgot password) */
    @PostMapping("/profile/email/confirm")
    @Transactional
    public ResponseEntity<?> requestEmailConfirm(Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        try {
            return ResponseEntity.accepted().body(new EmailChangeSent(emailChanges.requestConfirm(s)));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @DeleteMapping("/profile/email")
    @Transactional
    public ResponseEntity<?> cancelEmailChange(Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        emailChanges.cancel(s);
        return ResponseEntity.ok(profileOf(s));
    }

    /**
     * Isang beses na "Complete your profile" ng student na nag-register sa link.
     * Parehong pagsusuri ng Students page; ibinabalik ang error bawat field.
     */
    @PutMapping("/profile/complete")
    @Transactional
    public ResponseEntity<?> completeProfile(@RequestBody CompleteProfileRequest r, Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        if (!s.needsProfile()) return ResponseEntity.status(409).body("Your profile is already complete.");
        if (r == null) return ResponseEntity.badRequest().body("Fill in the form.");

        FieldErrors errors = new FieldErrors();
        // Batch 16: opsyonal na ang contact number; puwedeng higit sa isa
        List<String> contacts = List.of();
        try {
            contacts = ContactNumbers.clean(ContactNumbers.split(r.contact()), ContactNumbers.MAX);
        } catch (ActionException e) {
            errors.add("contact", e.getMessage());
        }
        String birthday = required(errors, "birthday", "Birthday", () -> studentProfiles.validBirthday(r.birthday()));
        String address = required(errors, "address", "Address", () -> studentProfiles.validAddress(r.address()));
        String parent = required(errors, "parent", "Parent's name", () -> studentProfiles.validShortText(r.parent(), "Parent's name"));
        String guardian = null;
        try {
            guardian = studentProfiles.validShortText(r.guardian(), "Guardian's name");
        } catch (ActionException e) {
            errors.add("guardian", e.getMessage());
        }
        if (!errors.isEmpty()) return errors.toResponse();

        if (!contacts.isEmpty()) ContactNumbers.apply(s, contacts);
        s.setBirthday(birthday);
        s.setAddress(address);
        s.setParent(parent);
        s.setGuardian(guardian);
        s.setProfileCompletedAt(LocalDateTime.now());
        studentRepository.save(s);
        return ResponseEntity.ok().build();
    }

    /** Pangalan ng coordinator ng student (Profile at Home, iisang pinanggagalingan); null kapag wala o blangko */
    public static String coordinatorName(Student s) {
        Coordinator c = s.getCoordinator();
        if (c == null || c.getUser() == null || c.getUser().getFullname() == null) return null;
        String name = c.getUser().getFullname().trim();
        return name.isEmpty() ? null : name;
    }

    /** Kailangang may laman; ang mensahe ng validator ang gamit kapag mali ang anyo */
    private static String required(FieldErrors errors, String key, String label, Supplier<String> check) {
        try {
            String v = check.get();
            if (v == null || v.isBlank()) errors.add(key, label + " is required.");
            return v;
        } catch (ActionException e) {
            errors.add(key, e.getMessage());
            return null;
        }
    }

    /**
     * Home ng student: lahat ng gawain niya (requirements, weekly reports, DTR) bilang cards.
     * Habang "For Approval" pa ang student, Initial requirements lang ang makikita niya.
     */
    @GetMapping("/requirements")
    @Transactional(readOnly = true)
    public ResponseEntity<?> requirements(Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");

        String status = s.getStatus() == null ? "" : s.getStatus();
        Set<String> worked = new java.util.HashSet<>();
        for (Object[] w : submissionFiles.workedOn(s.getId())) worked.add(w[0] + ":" + w[1]);

        List<WorkCard> cards = new ArrayList<>();
        for (StudentWorkService.Row r : workService.rows(s)) {
            boolean hasWork = worked.contains(r.scope() + ":" + r.id());
            cards.add(new WorkCard(r.scope(), r.id(), r.title(), r.subtitle(), r.type(), r.instructions(),
                    r.dueDate() == null ? null : r.dueDate().toInstant().toString(),
                    StudentWorkService.statusLabel(r.statusKey()), hasWork, r.closed(), r.locked(), r.systemKey()));
        }
        return ResponseEntity.ok(new HomeResponse(status, cards,
                s.getSemester() == null ? null : s.getSemester().getSemester(), coordinatorName(s), profileMissing(s)));
    }

    /** Batch 16: ang kulang sa profile (paalala lang sa Home, hindi harang) */
    private List<String> profileMissing(Student s) {
        List<String> missing = new ArrayList<>();
        if (ContactNumbers.of(s).isEmpty()) missing.add("contact");
        if (blank(s.getAddress())) missing.add("address");
        if (blank(s.getBirthday())) missing.add("birthday");
        if (blank(s.getParent()) && blank(s.getGuardian())) missing.add("family");
        if (skillService.studentSkills(s.getId()).isEmpty()) missing.add("skills");
        return missing;
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank();
    }

    @GetMapping("/companies")
    @Transactional(readOnly = true)
    public ResponseEntity<?> companies(Authentication authentication) {
        Student s = current(authentication);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");

        String status = s.getStatus() == null ? "" : s.getStatus();
        boolean canApply = CAN_APPLY.contains(status.trim().toLowerCase());

        if (s.getCoordinator() == null || s.getSemester() == null) {
            return ResponseEntity.ok(new CompaniesResponse(status, canApply, List.of()));
        }

        List<Company> companies = companyRepository.findForAssignment(
                s.getCoordinator().getId(), s.getSemester().getId());
        if (companies.isEmpty()) return ResponseEntity.ok(new CompaniesResponse(status, canApply, List.of()));

        List<Long> companyIds = companies.stream().map(Company::getId).toList();
        List<Department> departments = departmentRepository.findActiveByCompanyIds(companyIds).stream()
                .filter(d -> "approved".equalsIgnoreCase(d.getStatus()))
                .toList();

        Map<Long, Integer> filled = new HashMap<>();
        if (!departments.isEmpty()) {
            for (Object[] row : studentRepository.countByDepartmentIds(
                    departments.stream().map(Department::getId).toList())) {
                filled.put((Long) row[0], ((Long) row[1]).intValue());
            }
        }

        // Batch 17: kapag may totoong department ang company, hindi inaalok ang N/A (company lang)
        java.util.Set<Long> withDepartments = new java.util.HashSet<>();
        for (Department d : departments) {
            if (com.iodev.practicum.service.CompanyDepartments.isReal(d)) withDepartments.add(d.getCompany().getId());
        }
        Map<Long, List<CompanyDepartment>> byCompany = new HashMap<>();
        for (Department d : departments) {
            if (com.iodev.practicum.service.CompanyDepartments.isPlaceholder(d) && withDepartments.contains(d.getCompany().getId())) continue;
            byCompany.computeIfAbsent(d.getCompany().getId(), k -> new ArrayList<>())
                    .add(new CompanyDepartment(d.getId(), d.getName() == null ? "N/A" : d.getName(),
                            d.getSlots() == null ? 0 : d.getSlots(), filled.getOrDefault(d.getId(), 0)));
        }

        Map<Long, List<String>> skillsOf = skillService.companySkills(companyIds);
        List<CompanyEntry> out = new ArrayList<>();
        for (Company c : companies) {
            List<CompanyDepartment> deps = byCompany.get(c.getId());
            // Batch 17: ang company na wala pang department o slots ay ipinapakita pa rin ("No open slots right now"),
            // maliban sa may department na hindi pa approved (hiling na naghihintay)
            if (deps == null || deps.isEmpty()) {
                if (pendingOnly(c, departmentRepository)) continue;
                deps = List.of();
            }
            out.add(new CompanyEntry(c.getId(), c.getName(), c.getAddress(), c.getLocation(),
                    c.getContactNumber(), null, deps, skillsOf.getOrDefault(c.getId(), List.of())));
        }
        out.sort(Comparator.comparing(CompanyEntry::name, String.CASE_INSENSITIVE_ORDER));

        return ResponseEntity.ok(new CompaniesResponse(status, canApply, out));
    }

    /** May department ang company pero wala pang approved (hal. hiling ng student na naghihintay): hindi ipinapakita */
    private static boolean pendingOnly(Company c, DepartmentRepository repo) {
        return repo.findActiveByCompanyIds(List.of(c.getId())).stream()
                .anyMatch(d -> d.getStatus() != null && !"approved".equalsIgnoreCase(d.getStatus().trim()));
    }

    /** Kung may account ang email sa higit sa isang semester, ang pinakabago ang gagamitin */
    private Student current(Authentication authentication) {
        if (authentication == null) return null;
        return studentManagementRepository.findByEmail(authentication.getName()).stream()
                .max(Comparator.comparing(Student::getId))
                .orElse(null);
    }

    /** Ang sa student kung meron, kung wala ay ang training duration ng program ng coordinator */
    private static BigDecimal requiredHours(Student s, Coordinator coordinator) {
        if (s.getTrainingDuration() != null) return s.getTrainingDuration();
        return coordinator == null || coordinator.getProgram() == null
                ? null : coordinator.getProgram().getTrainingDuration();
    }
}

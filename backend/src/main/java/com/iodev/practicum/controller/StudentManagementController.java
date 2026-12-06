package com.iodev.practicum.controller;

import com.iodev.practicum.service.AccountEmailService;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.AccountEvents;
import com.iodev.practicum.service.StudentAccountService;
import com.iodev.practicum.service.StudentImportService;
import com.iodev.practicum.service.StudentProfileService;
import com.iodev.practicum.service.SupervisorResolver;
import com.iodev.practicum.dto.StudentManagementDtos.*;
import com.iodev.practicum.model.Company;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Program;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentAccountEvent;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.util.ContactNumbers;
import com.iodev.practicum.util.DefaultPassword;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Student management ng coordinator: list, add, inline edit, archive/restore,
 * reset password at detail. (Tinanggal na ang bulk import; nagre-register na ang student gamit ang link.)
 */
@RestController
@RequestMapping("/api/coordinator/student-management")
public class StudentManagementController {


    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private StudentManagementRepository repository;
    @Autowired private com.iodev.practicum.service.RequiredHoursService requiredHours;
    @Autowired private com.iodev.practicum.repository.StudentRegistrationRepository registrations;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private StudentProfileService studentProfileService;
    @Autowired private AccountEmailService accountEmails;
    @Autowired private StudentAccountService accounts;
    @Autowired private AccountEvents accountEvents;
    @Autowired private com.iodev.practicum.repository.StudentAccountEventRepository eventRepository;
    @PersistenceContext private EntityManager em;

    /** Mali ang input; ginagamit sa loob ng mga validator */
    private static class Invalid extends RuntimeException {
        Invalid(String message) { super(message); }
    }

    // ---------------------------------------------------------------------
    // Listahan
    // ---------------------------------------------------------------------

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> list(@RequestParam Long semesterId, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        List<StudentRow> rows = new ArrayList<>();
        java.util.Set<Long> pending = new java.util.HashSet<>(registrations.findPendingLinkStudentIds(coordinator.getId()));
        for (Student s : repository.findForManagement(coordinator.getId(), semesterId)) {
            rows.add(toRow(s, pending.contains(s.getId())));
        }
        Program p = coordinator.getProgram();
        return ResponseEntity.ok(new StudentListResponse(
                semesterId,
                p == null ? null : p.getName(),
                p == null ? null : p.getAbbreviation(),
                rows));
    }

    // ---------------------------------------------------------------------
    // Add
    // ---------------------------------------------------------------------

    @PostMapping
    @Transactional
    public ResponseEntity<?> create(@RequestBody StudentCreateRequest r, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        if (r == null || r.semesterId() == null) return bad("Choose a semester first.");

        boolean login = "login".equalsIgnoreCase(r.account());
        try {
            String number = validNumber(r.studentNumber());
            String last = validName(r.lastname(), "Last name");
            String first = validName(r.firstname(), "First name");
            String mi = validInitial(r.middleInitial());
            String gender = validGender(r.gender());
            String year = validYear(r.year());
            String course = validCourse(r.course());
            String ojtSubjectCode = wrap(() -> studentProfileService.validSubjectCode(r.ojtSubjectCode()));
            // Batch 16: puwedeng higit sa isang numero (hanggang 5; ang una ang pangunahin)
            List<String> numbers = wrapList(() -> ContactNumbers.clean(r.contacts() != null ? r.contacts()
                    : ContactNumbers.split(r.contact()), ContactNumbers.MAX));
            String rawEmail = r.email() == null ? "" : r.email().trim();
            String email = rawEmail.isEmpty() ? null : wrap(() -> studentProfileService.validEmail(rawEmail));
            java.math.BigDecimal hours = r.requiredHours() == null ? null
                    : wrapHours(r.requiredHours());
            if (!Boolean.TRUE.equals(r.attested())) {
                return bad("Confirm that the data comes from official school records.");
            }

            if (repository.numberExists(number, r.semesterId())) {
                return ResponseEntity.status(409).body("That student number already exists in this semester.");
            }
            if (registrations.numberTaken(number, r.semesterId(), null)) {
                return ResponseEntity.status(409).body(
                        "A registration with this Student ID is waiting in Registrations. Verify or reject it first.");
            }
            if (email != null && accountEmails.inUse(email, AccountEmailService.Exclude.NONE)) {
                return ResponseEntity.status(409).body(AccountEmailService.IN_USE);
            }

            Student s = build(coordinator, r.semesterId(), number, last, first, mi, gender, year, course);
            ContactNumbers.apply(s, numbers);
            s.setEmail(email);
            s.setOjtSubjectCode(ojtSubjectCode);
            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            s.setRecordSource(Student.SOURCE_COORDINATOR);
            s.setRecordEncodedBy(coordinator.getUser() == null ? null : coordinator.getUser().getId());
            s.setRecordEncodedAt(now);
            s.setRecordAttestedAt(now);
            java.time.LocalDateTime expires = null;
            if (login) {
                // Batch 16: kagaya ng na-import: pansamantalang password (30 araw) at setup sa unang sign in
                expires = now.plusDays(StudentAccountService.VALID_DAYS);
                s.setPassword(passwordEncoder.encode(DefaultPassword.of(s)));
                s.setMustChangePassword(true);
                s.setAccountState(Student.IMPORTED);
                s.setDefaultPasswordExpiresAt(expires);
            }
            repository.save(s);
            if (hours != null && (s.getTrainingDuration() == null || hours.compareTo(s.getTrainingDuration()) != 0)) {
                requiredHours.setForStudent(coordinator, s, hours, false, null);
            }
            StudentAccountService.Result credentials = null;
            if (login) {
                accountEvents.byCoordinator(s, StudentAccountEvent.LOGIN_GIVEN, coordinator, null, null);
                credentials = new StudentAccountService.Result(s.getId(), StudentAccountService.name(s),
                        s.accountDisplay(now), expires.toLocalDate().toString(), DefaultPassword.RULE,
                        StudentAccountService.example(s));
            }
            return ResponseEntity.ok(new StudentCreated(toRow(s, false), credentials));
        } catch (Invalid e) {
            return bad(e.getMessage());
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    private java.math.BigDecimal wrapHours(java.math.BigDecimal hours) {
        try {
            return com.iodev.practicum.service.RequiredHoursService.validate(hours);
        } catch (ActionException e) {
            throw new Invalid(e.getMessage());
        }
    }

    // ---------------------------------------------------------------------
    // Inline edit
    // ---------------------------------------------------------------------

    @PatchMapping("/{id}")
    @Transactional
    public ResponseEntity<?> edit(@PathVariable Long id, @RequestBody StudentEdit request,
                                  Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Student s = repository.findById(id).orElse(null);
        if (s == null) return ResponseEntity.notFound().build();
        if (!owns(coordinator, s)) return ResponseEntity.status(403).body("You can only edit your own students.");

        String field = request == null || request.field() == null ? "" : request.field();
        String raw = request == null ? null : request.value();

        // Nasa StudentProfileService ang pagsusuri (iisa para sa Students page at sa mga report)
        try {
            studentProfileService.check(s, field, raw).run();
        } catch (ActionException e) {
            return e.toResponse();
        }

        repository.save(s);
        // Pangalan lang ng field ang itinatala (walang value ng email o contact)
        accountEvents.byCoordinator(s, StudentAccountEvent.EDITED, coordinator, field, null);
        return ResponseEntity.ok(toRow(s));
    }

    // ---------------------------------------------------------------------
    // Archive / restore / reset password
    // ---------------------------------------------------------------------

    @PatchMapping("/{id}/archive")
    @Transactional
    public ResponseEntity<?> archive(@PathVariable Long id, @RequestParam boolean archived,
                                     Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        try {
            accounts.archive(coordinator, id, archived, null);
            return ResponseEntity.ok(toRow(accounts.owned(coordinator, id)));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Batch 16: Disable (nananatili ang datos; hindi makakapag-sign in) */
    @PostMapping("/{id}/disable")
    @Transactional
    public ResponseEntity<?> disable(@PathVariable Long id, @RequestBody(required = false) DisableRequest request,
                                     Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        try {
            accounts.disable(coordinator, id, request == null ? null : request.reason(), null);
            return ResponseEntity.ok(toRow(accounts.owned(coordinator, id)));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    @PostMapping("/{id}/enable")
    @Transactional
    public ResponseEntity<?> enable(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        try {
            accounts.enable(coordinator, id, null);
            return ResponseEntity.ok(toRow(accounts.owned(coordinator, id)));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Batch 16: ang huling 20 pangyayari sa account (ano, sino, kailan) */
    @GetMapping("/{id}/account-events")
    @Transactional(readOnly = true)
    public ResponseEntity<?> accountEvents(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        try {
            Student s = accounts.owned(coordinator, id);
            Map<Long, String> names = new HashMap<>();
            List<AccountEventItem> out = new ArrayList<>();
            for (StudentAccountEvent e : eventRepository.latest(s.getId(), org.springframework.data.domain.PageRequest.of(0, 20))) {
                String actor;
                if (e.isActorStudent()) actor = "Student";
                else if (e.getActorUserId() == null) actor = "System";
                else actor = names.computeIfAbsent(e.getActorUserId(), uid ->
                        em.find(com.iodev.practicum.model.User.class, uid) instanceof com.iodev.practicum.model.User u
                                ? u.getFullname() : "Coordinator");
                out.add(new AccountEventItem(e.getType(), str(e.getCreatedAt()), actor, e.getDetail(), e.getBulkId() != null));
            }
            return ResponseEntity.ok(out);
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Ang coordinator ang nagtatakda ng bagong password ng student na may account na */
    @PostMapping("/{id}/password")
    @Transactional
    public ResponseEntity<?> setPassword(@PathVariable Long id, @RequestBody SetPasswordRequest request,
                                         Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Student s = repository.findById(id).orElse(null);
        if (s == null) return ResponseEntity.notFound().build();
        if (!owns(coordinator, s)) return ResponseEntity.status(403).body("You can only edit your own students.");
        if (!hasAccount(s)) {
            return ResponseEntity.status(409).body("This student hasn't created an account yet.");
        }

        String password = request == null || request.password() == null ? "" : request.password();
        if (password.length() < 8) return bad("Password must be at least 8 characters.");
        if (password.length() > 72) return bad("Password is too long (max 72 characters).");

        s.setPassword(passwordEncoder.encode(password));
        s.setTemporaryPassword(null);
        s.setMustChangePassword(true);
        s.setPasswordChangedAt(java.time.LocalDateTime.now());
        repository.save(s);
        accountEvents.byCoordinator(s, StudentAccountEvent.PASSWORD_RESET, coordinator, "Typed by the coordinator", null);
        return ResponseEntity.ok().build();
    }

    /**
     * Batch 16: Give login (dating Create account). Pansamantalang password (Student ID + inisyal, 30 araw) at
     * setup sa unang sign in. Hindi na kailangan ang email. Walang password sa sagot: ang tuntunin lang.
     */
    @PostMapping("/{id}/create-account")
    @Transactional
    public ResponseEntity<?> createAccount(@PathVariable Long id, @RequestBody(required = false) CreateAccountRequest request,
                                           Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        try {
            return ResponseEntity.ok(accounts.giveLogin(coordinator, id, request == null ? null : request.email()));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Batch 16: pansamantalang password ulit (30 araw); napapaalis ang session; walang password sa sagot */
    @PostMapping("/{id}/reset-password")
    @Transactional
    public ResponseEntity<?> resetPassword(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        try {
            return ResponseEntity.ok(accounts.resetPassword(coordinator, id, null));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    /** Binabawi ang account: puwedeng mag-claim ulit ang student gamit ang QR */
    @PostMapping("/{id}/reset-account")
    @Transactional
    public ResponseEntity<?> resetAccount(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Student s = repository.findById(id).orElse(null);
        if (s == null) return ResponseEntity.notFound().build();
        if (!owns(coordinator, s)) return ResponseEntity.status(403).body("You can only edit your own students.");

        s.setEmail(null);
        s.setPassword(unusablePassword());
        s.setTemporaryPassword(null);
        s.setIsVerified(false);
        s.setMustChangePassword(false);
        // Batch 14: balik sa datos lang; tinatanggal din ang Google link para makapag-register ulit
        s.setAccountState(Student.NOT_REGISTERED);
        s.setGoogleSub(null);
        s.setGoogleLinkedAt(null);
        s.setPasswordLogin(true);
        s.setPasswordChangedAt(java.time.LocalDateTime.now());
        // Batch 16: walang pansamantalang password na naiiwan
        s.setDefaultPasswordExpiresAt(null);
        s.setEmailVerifiedAt(null);
        repository.save(s);
        accountEvents.byCoordinator(s, StudentAccountEvent.EDITED, coordinator, "Account reset to Not registered", null);
        return ResponseEntity.ok(toRow(s));
    }

    // ---------------------------------------------------------------------
    // Detail (drawer)
    // ---------------------------------------------------------------------

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<?> detail(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();

        Student s = repository.findById(id).orElse(null);
        if (s == null) return ResponseEntity.notFound().build();
        if (!owns(coordinator, s)) return ResponseEntity.status(403).body("You can only view your own students.");

        Department d = s.getDepartment();
        Company c = d == null ? null : d.getCompany();

        return ResponseEntity.ok(new StudentDetail(
                toRow(s), s.getParent(), s.getGuardian(), s.getMoaStatus(),
                s.getDeployedDate(), s.getStartTrainingDate(), s.getCompletedDate(),
                s.getRenderedHours(), s.getTrainingDuration(),
                c == null ? null : c.getAddress(),
                SupervisorResolver.forDepartment(d).nameOrNull(),
                SupervisorResolver.forDepartment(d).positionOrNull(),
                s.getEmployabilityLevel(),
                new LinkedHashMap<>(),
                com.iodev.practicum.service.DeployDates.display(s),
                s.getEndTrainingDate() == null ? null : s.getEndTrainingDate().toString(),
                recordInfo(s)));
    }

    /** Batch 14: pinagmulan ng datos at account (para sa note sa drawer at sa summary) */
    private RecordInfo recordInfo(Student s) {
        String by = null;
        if (s.getRecordEncodedBy() != null) {
            by = em.find(com.iodev.practicum.model.User.class, s.getRecordEncodedBy()) instanceof com.iodev.practicum.model.User u
                    ? u.getFullname() : null;
        }
        String state = accountStateOf(s, !s.isRegistered() && !registrations.findPendingLinks(s.getId()).isEmpty());
        return new RecordInfo(state, s.getRecordSource(), by, str(s.getRecordEncodedAt()), str(s.getRecordAttestedAt()),
                str(s.getRegisteredAt()), str(s.getPrivacyAckAt()), s.getPrivacyAckVersion());
    }

    private static String str(Object v) {
        return v == null ? null : v.toString();
    }

    // ---------------------------------------------------------------------
    // Validators (nagbabalik ng nilinis na halaga o nagtatapon ng Invalid)
    // ---------------------------------------------------------------------

    /** Ginagawang Invalid ang error ng service, para hindi magbago ang pagdagdag at pag-import */
    private String wrap(java.util.function.Supplier<String> check) {
        try {
            return check.get();
        } catch (ActionException e) {
            throw new Invalid(e.getMessage());
        }
    }

    private List<String> wrapList(java.util.function.Supplier<List<String>> check) {
        try {
            return check.get();
        } catch (ActionException e) {
            throw new Invalid(e.getMessage());
        }
    }

    private String validNumber(String raw) { return wrap(() -> studentProfileService.validNumber(raw)); }

    private String validName(String raw, String label) { return wrap(() -> studentProfileService.validName(raw, label)); }

    private String validInitial(String raw) { return wrap(() -> studentProfileService.validInitial(raw)); }

    private String validGender(String raw) { return wrap(() -> studentProfileService.validGender(raw)); }

    private String validYear(String raw) { return wrap(() -> studentProfileService.validYear(raw)); }

    private String validCourse(String raw) { return wrap(() -> studentProfileService.validCourse(raw)); }

    // ---------------------------------------------------------------------
    // Iba pang helper
    // ---------------------------------------------------------------------

    private Student build(Coordinator coordinator, Long semesterId, String number, String last,
                          String first, String mi, String gender, String year, String course) {
        Student s = new Student();
        s.setCoordinator(coordinator);
        s.setSemester(em.getReference(Semester.class, semesterId));
        // Batch 16: walang Course code = ang code ng program ng coordinator (hal. BSIT)
        String program = StudentImportService.defaultCourse(coordinator);
        s.setSubjectCode(course != null ? course : program != null ? program : "OJT");
        s.setStudentNumber(number);
        s.setLastname(last);
        s.setFirstname(first);
        s.setMiddleInitial(mi);
        s.setGender(gender);
        s.setYear(year);
        // Walang email o password hangga't hindi nagc-claim ang student sa QR
        s.setPassword(unusablePassword());
        s.setIsVerified(false);
        s.setIsArchived(false);
        s.setMustChangePassword(false);
        s.setAccountState(Student.NOT_REGISTERED);
        // Batch 13: required hours mula sa program ng coordinator
        requiredHours.applyProgramDefault(s);
        return s;
    }

    /** Random na hash na hindi malalaman ninuman; hindi makakapag-login hangga't hindi nagc-claim */
    private String unusablePassword() {
        // 32 hex characters lang: hindi lalampas sa 72-byte limit ng BCrypt
        return passwordEncoder.encode(UUID.randomUUID().toString().replace("-", ""));
    }

    private boolean hasAccount(Student s) {
        return s.isRegistered();
    }

    private StudentRow toRow(Student s) {
        return toRow(s, Student.NOT_REGISTERED.equals(s.effectiveAccountState())
                && !registrations.findPendingLinks(s.getId()).isEmpty());
    }

    private StudentRow toRow(Student s, boolean pendingLink) {
        Department d = s.getDepartment();
        Company c = d == null ? null : d.getCompany();
        return new StudentRow(
                s.getId(), s.getStudentNumber(), s.getLastname(), s.getFirstname(), s.getMiddleInitial(),
                s.getGender(), s.getYear(), s.getContact(), s.getEmail(), s.getBirthday(), s.getAddress(),
                s.getSubjectCode(), s.getStatus(), Boolean.TRUE.equals(s.getIsArchived()),
                c == null ? null : c.getName(), d == null ? null : SupervisorResolver.departmentLabel(d.getName()),
                hasAccount(s),
                accountStateOf(s, pendingLink),
                s.getOjtSubjectCode(), str(s.getDefaultPasswordExpiresAt()), str(s.getSetupCompletedAt()),
                s.getDisabledReason(), s.getEmailVerifiedAt() != null, ContactNumbers.of(s));
    }

    /** Batch 16: ang badge; PENDING lang kapag Not registered at may naghihintay na registration */
    private static String accountStateOf(Student s, boolean pendingLink) {
        String state = s.accountDisplay(java.time.LocalDateTime.now());
        return Student.NOT_REGISTERED.equals(state) && pendingLink ? "PENDING" : state;
    }

    private boolean owns(Coordinator coordinator, Student s) {
        return s.getCoordinator() != null && s.getCoordinator().getId().equals(coordinator.getId());
    }

    private Coordinator current(Authentication authentication) {
        return coordinatorRepository.findByUserEmail(authentication.getName()).orElse(null);
    }

    private ResponseEntity<?> noProfile() {
        return ResponseEntity.status(403).body("Coordinator profile not found.");
    }

    private ResponseEntity<?> bad(String message) {
        return ResponseEntity.badRequest().body(message);
    }
}

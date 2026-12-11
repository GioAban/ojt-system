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
    @Autowired private com.iodev.practicum.service.CompanyDepartments companyDepartments;
    @Autowired private StudentManagementRepository repository;
    @Autowired private com.iodev.practicum.service.RequiredHoursService requiredHours;
    @Autowired private com.iodev.practicum.service.StudentProgressService progress;
    @Autowired private com.iodev.practicum.service.StudentListExportService exportService;
    @Autowired private com.iodev.practicum.service.RateLimiter limiter;
    @Autowired private com.iodev.practicum.repository.SemesterRepository semesterRepository;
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
        List<Student> all = repository.findForManagement(coordinator.getId(), semesterId);
        // Batch 17: isang query para sa "may department ba ang company" ng lahat
        java.util.Set<Long> withDepartments = companyDepartments.withDepartments(all.stream()
                .filter(s -> s.getDepartment() != null).map(s -> s.getDepartment().getCompany().getId()).toList());
        // Batch 18: requirements (Checked / lahat) gaya ng Dashboard, isang beses para sa lahat
        com.iodev.practicum.service.StudentProgressService.Snapshot snap = progress.load(coordinator.getId(), semesterId, all);
        for (Student s : all) {
            rows.add(toRow(s, withDepartments, snap));
        }
        Program p = coordinator.getProgram();
        return ResponseEntity.ok(new StudentListResponse(
                semesterId,
                p == null ? null : p.getName(),
                p == null ? null : p.getAbbreviation(),
                rows));
    }

    // ---------------------------------------------------------------------
    // Batch 18: Export (Excel o CSV) ng Students list
    // ---------------------------------------------------------------------

    private static final long TEN_MINUTES = 10 * 60_000L;

    /**
     * Ang mga row ay ang tumutugma sa filter sa screen, sa parehong ayos (ids). Sariling student lang sa semester na
     * iyon ang isinasama (ang ibang id ay nilalaktawan). Mga column: ang nakikita, o lahat ("all").
     */
    @PostMapping("/export")
    @Transactional(readOnly = true)
    public ResponseEntity<?> export(@RequestBody StudentExportRequest r, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        if (r == null || r.semesterId() == null) return bad("Choose a semester first.");
        List<Long> ids = r.ids() == null ? List.of() : r.ids();
        if (ids.size() > com.iodev.practicum.service.StudentListExportService.MAX_ROWS) {
            return bad("Too many rows to export (up to "
                    + com.iodev.practicum.service.StudentListExportService.MAX_ROWS + "). Narrow the filter first.");
        }
        if (!limiter.allow("student-export:" + coordinator.getId(), 20, TEN_MINUTES)) {
            return ResponseEntity.status(429).body("Please wait a moment before downloading again.");
        }
        boolean csv = "csv".equalsIgnoreCase(r.format());
        boolean all = r.columns() != null && r.columns().size() == 1 && "all".equals(r.columns().get(0));
        List<String> keys = all ? com.iodev.practicum.service.StudentListExportService.allColumns()
                : com.iodev.practicum.service.StudentListExportService.columns(r.columns());

        // Sariling mga student lang ng coordinator sa semester; sa ayos ng ids
        List<Student> own = repository.findForManagement(coordinator.getId(), r.semesterId());
        Map<Long, Student> byId = new java.util.HashMap<>();
        for (Student s : own) byId.put(s.getId(), s);
        List<Student> chosen = new ArrayList<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        for (Long id : ids) {
            Student s = id == null ? null : byId.get(id);
            if (s != null && seen.add(id)) chosen.add(s);
        }
        java.util.Set<Long> withDepartments = companyDepartments.withDepartments(chosen.stream()
                .filter(s -> s.getDepartment() != null).map(s -> s.getDepartment().getCompany().getId()).toList());
        com.iodev.practicum.service.StudentProgressService.Snapshot snap =
                progress.load(coordinator.getId(), r.semesterId(), chosen);
        List<StudentRow> rows = new ArrayList<>();
        for (Student s : chosen) rows.add(toRow(s, withDepartments, snap));

        String semester = semesterRepository.findById(r.semesterId()).map(Semester::getSemester).orElse("");
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try {
            if (csv) exportService.writeCsv(rows, keys, bytes);
            else exportService.write(rows, keys, "Students · " + semester + " · " + java.time.LocalDate.now(), bytes);
        } catch (java.io.IOException e) {
            return ResponseEntity.status(500).body(csv ? "Couldn't create the CSV file." : "Couldn't create the Excel file.");
        }
        String filename = ("Students - " + semester).replaceAll("[\\\\/:*?\"<>|]+", " ").trim() + (csv ? ".csv" : ".xlsx");
        return ResponseEntity.ok()
                .contentType(csv
                        ? new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8)
                        : org.springframework.http.MediaType.parseMediaType(
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment()
                                .filename(filename, java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .body(bytes.toByteArray());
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
                // Batch 22: ginawa ng coordinator mismo, kaya walang verification pagkatapos ng setup
                s.setVerifyAfterSetup(false);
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
            return ResponseEntity.ok(new StudentCreated(toRow(s), credentials));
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

    @PatchMapping("/{id:\\d+}")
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

    /** Batch 29: ang address form ng student (bahagi-bahagi, o ang buong tinype: coordinator lang, Q5) */
    @PatchMapping("/{id:\\d+}/address")
    @Transactional
    public ResponseEntity<?> editAddress(@PathVariable Long id,
                                         @RequestBody com.iodev.practicum.dto.CompanyInfoDtos.AddressEdit request,
                                         Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        Student s = repository.findById(id).orElse(null);
        if (s == null) return ResponseEntity.notFound().build();
        if (!owns(coordinator, s)) return ResponseEntity.status(403).body("You can only edit your own students.");
        if (request == null) return ResponseEntity.badRequest().body("Nothing to save.");
        com.iodev.practicum.service.FieldErrors errors = new com.iodev.practicum.service.FieldErrors();
        try {
            if (request.previous() != null
                    && !com.iodev.practicum.service.CompanyListingService.sameValue(s.getAddress(), request.previous())) {
                throw ActionException.stale(s.getAddress());
            }
            com.iodev.practicum.service.PreparedChange change = studentProfileService.checkAddress(s,
                    request.addressParts(), request.address(), true, false, errors);
            if (change == null) return errors.toResponse();
            change.run();
        } catch (ActionException e) {
            return e.toResponse();
        }
        repository.save(s);
        accountEvents.byCoordinator(s, StudentAccountEvent.EDITED, coordinator, "address", null);
        return ResponseEntity.ok(toRow(s));
    }

    // ---------------------------------------------------------------------
    // Archive / restore / reset password
    // ---------------------------------------------------------------------

    @PatchMapping("/{id:\\d+}/archive")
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
    @PostMapping("/{id:\\d+}/disable")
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

    @PostMapping("/{id:\\d+}/enable")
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
    @GetMapping("/{id:\\d+}/account-events")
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
    @PostMapping("/{id:\\d+}/password")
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
    @PostMapping("/{id:\\d+}/create-account")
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
    @PostMapping("/{id:\\d+}/reset-password")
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
    @PostMapping("/{id:\\d+}/reset-account")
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
        // Batch 22: walang naiiwang verify link o waiting token
        s.setVerifyAfterSetup(false);
        accounts.closeVerification(s);
        repository.save(s);
        accountEvents.byCoordinator(s, StudentAccountEvent.EDITED, coordinator, "Account reset to Not registered", null);
        return ResponseEntity.ok(toRow(s));
    }

    // ---------------------------------------------------------------------
    // Detail (drawer)
    // ---------------------------------------------------------------------

    @GetMapping("/{id:\\d+}")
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
                recordInfo(s),
                com.iodev.practicum.service.StudentPhotoService.version(s)));
    }

    /** Batch 14: pinagmulan ng datos at account (para sa note sa drawer at sa summary) */
    private RecordInfo recordInfo(Student s) {
        String by = null;
        if (s.getRecordEncodedBy() != null) {
            by = em.find(com.iodev.practicum.model.User.class, s.getRecordEncodedBy()) instanceof com.iodev.practicum.model.User u
                    ? u.getFullname() : null;
        }
        String state = accountStateOf(s);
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
        Department d = s.getDepartment();
        return toRow(s, d == null ? java.util.Set.of()
                : companyDepartments.withDepartments(List.of(d.getCompany().getId())), null);
    }

    /**
     * withDepartments: mga company na may totoong department (Batch 17: "—" o "No department yet" para sa N/A).
     * snap: para sa requirements (null = hindi kinukuwenta, hal. sa sagot ng isang edit; pinapanatili ng browser ang dati).
     */
    StudentRow toRow(Student s, java.util.Set<Long> withDepartments,
                     com.iodev.practicum.service.StudentProgressService.Snapshot snap) {
        Department d = s.getDepartment();
        Company c = d == null ? null : d.getCompany();
        java.math.BigDecimal required = s.getTrainingDuration();
        java.math.BigDecimal rendered = s.getRenderedHours() == null ? java.math.BigDecimal.ZERO : s.getRenderedHours();
        Integer reqDone = null;
        Integer reqTotal = null;
        if (snap != null) {
            int done = 0;
            int total = 0;
            for (String type : com.iodev.practicum.service.StudentProgressService.REQ_TYPES) {
                var cat = progress.requirementCategory(s, type, snap, false);
                done += cat.done();
                total += cat.total();
            }
            reqDone = done;
            reqTotal = total;
        }
        String moa = null;
        Integer moaDays = null;
        if (d != null) {
            int warning = s.getCoordinator() == null ? com.iodev.practicum.service.MoaStatus.DEFAULT_WARNING_DAYS
                    : s.getCoordinator().getMoaWarningDays();
            moaDays = com.iodev.practicum.service.MoaStatus.daysLeft(d.getMoaExpiration(),
                    com.iodev.practicum.service.MoaStatus.today());
            moa = com.iodev.practicum.service.MoaStatus.state(moaDays, warning);
        }
        return new StudentRow(
                s.getId(), s.getStudentNumber(), s.getLastname(), s.getFirstname(), s.getMiddleInitial(),
                s.getGender(), s.getYear(), s.getContact(), s.getEmail(), s.getBirthday(), s.getAddress(),
                s.getSubjectCode(), s.getStatus(), Boolean.TRUE.equals(s.getIsArchived()),
                c == null ? null : c.getName(),
                com.iodev.practicum.service.CompanyDepartments.screenLabel(d, c != null && withDepartments.contains(c.getId())),
                hasAccount(s),
                accountStateOf(s),
                s.getOjtSubjectCode(), str(s.getDefaultPasswordExpiresAt()), str(s.getSetupCompletedAt()),
                s.getDisabledReason(), s.getEmailVerifiedAt() != null, ContactNumbers.of(s),
                c == null ? null : c.getId(), d == null ? null : d.getId(),
                d == null ? null : com.iodev.practicum.service.TrainingPeriod.from(s),
                d == null ? null : com.iodev.practicum.service.TrainingPeriod.to(s),
                d == null ? null : com.iodev.practicum.service.DeployDates.display(s),
                required, com.iodev.practicum.service.RequiredHoursService.sourceOf(s),
                com.iodev.practicum.service.RequiredHoursService.programHours(s.getCoordinator()),
                rendered, hoursProgress(required, rendered), reqDone, reqTotal, moa, moaDays, verificationOf(s),
                com.iodev.practicum.service.AddressRules.view(s.getAddressParts(), s.getAddress()));
    }

    @Autowired private com.iodev.practicum.repository.UserRepository userRepository;

    /** Batch 22: ang pag-verify ng student (null kapag hindi kailanman tinanong at hindi naghihintay) */
    private com.iodev.practicum.dto.StudentManagementDtos.Verification verificationOf(Student s) {
        String state = s.effectiveAccountState();
        String status = Student.VERIFY_EMAIL.equals(state) ? "WAITING_EMAIL"
                : Student.AWAITING_APPROVAL.equals(state) ? "WAITING_YOU"
                : s.getVerifiedAt() != null && s.isRegistered() ? "VERIFIED" : null;
        if (status == null && s.getVerifyLinkSentAt() == null) return null;
        String by = null;
        if (s.getVerifiedAt() != null) {
            if (Student.METHOD_EMAIL.equals(s.getVerificationMethod())) {
                by = "Email";
            } else if (s.getVerifiedBy() != null) {
                Long mine = s.getCoordinator() == null || s.getCoordinator().getUser() == null ? null : s.getCoordinator().getUser().getId();
                by = s.getVerifiedBy().equals(mine) ? "You"
                        : userRepository.findById(s.getVerifiedBy()).map(u -> u.getFullname()).orElse("Another coordinator");
            }
        }
        return new com.iodev.practicum.dto.StudentManagementDtos.Verification(status, str(s.getVerifiedAt()), by,
                str(s.getVerifyLinkSentAt()), status != null && status.startsWith("WAITING") ? s.getVerifyLinkProblem() : null);
    }

    /** % ng required hours (0-100), gaya ng Company information at ng Dashboard; null kapag walang required */
    static Double hoursProgress(java.math.BigDecimal required, java.math.BigDecimal rendered) {
        if (required == null || required.signum() <= 0) return null;
        java.math.BigDecimal done = rendered == null ? java.math.BigDecimal.ZERO : rendered.min(required);
        return Math.round(done.doubleValue() * 1000.0 / required.doubleValue()) / 10.0;
    }

    /** Batch 16: ang badge (wala nang PENDING: wala nang sariling pagpaparehistro) */
    private static String accountStateOf(Student s) {
        return s.accountDisplay(java.time.LocalDateTime.now());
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

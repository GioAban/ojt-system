package com.iodev.practicum.controller;

import com.iodev.practicum.dto.RegistrationDtos.BulkIds;
import com.iodev.practicum.dto.RegistrationDtos.CompareField;
import com.iodev.practicum.dto.RegistrationDtos.LinkCompare;
import com.iodev.practicum.dto.RegistrationDtos.BulkItem;
import com.iodev.practicum.dto.RegistrationDtos.BulkRejectRequest;
import com.iodev.practicum.dto.RegistrationDtos.BulkResult;
import com.iodev.practicum.dto.RegistrationDtos.ManualVerifyResult;
import com.iodev.practicum.dto.RegistrationDtos.RegistrationEdit;
import com.iodev.practicum.dto.RegistrationDtos.RegistrationPage;
import com.iodev.practicum.dto.RegistrationDtos.RegistrationRow;
import com.iodev.practicum.dto.RegistrationDtos.RejectRequest;
import com.iodev.practicum.dto.RegistrationDtos.ResendResult;
import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.mail.MailTemplates;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.EmailToken;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.EmailTokenRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.EmailTokenService;
import com.iodev.practicum.service.RegistrationEmailService;
import com.iodev.practicum.service.RegistrationService;
import com.iodev.practicum.service.StudentProfileService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/**
 * Registrations ng coordinator: listahan (lahat ng status, o isang pahina na may hinahanap), pagwawasto, resend
 * ng link, mano-manong verify ng email (isa o marami), approve (isa o marami), reject (isa o marami), at revoke.
 * Ang bulk ay may sagot para sa bawat id at sariling transaction bawat isa: walang nilalaktawan nang tahimik.
 */
@RestController
@RequestMapping("/api/coordinator/student-management/registrations")
public class RegistrationController {

    private static final Logger log = LoggerFactory.getLogger(RegistrationController.class);

    private static final int BULK_MAX = 500;
    /** Gaano katagal hinihintay ang "account ready" na email bago sabihing hindi ito naipadala */
    private static final long MAIL_WAIT_SECONDS = 15;
    private static final String SOMETHING_WRONG = "Something went wrong. Please try again.";

    /** Mga grupo ng tab at ang mga status nila */
    private static final Map<String, List<String>> GROUPS = new LinkedHashMap<>();
    static {
        GROUPS.put("EMAIL", List.of(StudentRegistration.EMAIL_PENDING));
        GROUPS.put("APPROVAL", List.of(StudentRegistration.PENDING));
        GROUPS.put("CREATED", List.of(StudentRegistration.VERIFIED));
        GROUPS.put("CLOSED", List.of(StudentRegistration.REJECTED, StudentRegistration.REVOKED));
    }

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private StudentRegistrationRepository registrations;
    @Autowired private RegistrationService registrationService;
    @Autowired private StudentProfileService profiles;
    @Autowired private RegistrationEmailService registrationEmails;
    @Autowired private EmailTokenService emailTokens;
    @Autowired private EmailTokenRepository tokenRepository;
    @Autowired private StudentManagementRepository students;
    @Autowired private MailService mail;
    @Autowired private PlatformTransactionManager transactionManager;

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<?> list(@RequestParam Long semesterId, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        // Lahat ng status: kita ng coordinator kung sino ang awtomatikong nagkaroon ng account (at puwedeng i-Revoke)
        List<StudentRegistration> all = registrations.findAllFor(coordinator.getId(), semesterId);
        Map<Long, LocalDateTime> sent = lastLinkSent(all);
        List<RegistrationRow> rows = new ArrayList<>();
        for (StudentRegistration r : all) rows.add(toRow(r, sent.get(r.getId())));
        return ResponseEntity.ok(rows);
    }

    /**
     * Isang pahina ng isang grupo (EMAIL, APPROVAL, CREATED, CLOSED), may hinahanap, at ang bilang kada grupo
     * para sa mga chip. Ang naghihintay ay pinakaluma ang una (pila); ang tapos na ay pinakabago ang una.
     */
    @GetMapping("/page")
    @Transactional(readOnly = true)
    public ResponseEntity<?> page(@RequestParam Long semesterId,
                                  @RequestParam(defaultValue = "APPROVAL") String group,
                                  @RequestParam(required = false) String q,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "25") int size,
                                  Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        String key = group == null ? "APPROVAL" : group.trim().toUpperCase(Locale.ROOT);
        List<String> statuses = GROUPS.get(key);
        if (statuses == null) return ResponseEntity.badRequest().body("Unknown group.");
        int pageSize = size == 10 || size == 25 || size == 50 ? size : 25;
        Sort.Direction dir = key.equals("CREATED") || key.equals("CLOSED") ? Sort.Direction.DESC : Sort.Direction.ASC;
        Sort sort = Sort.by(dir, "createdAt").and(Sort.by(dir, "id"));
        String like = like(q);

        Page<StudentRegistration> result = registrations.search(coordinator.getId(), semesterId, statuses, like,
                PageRequest.of(Math.max(0, page), pageSize, sort));
        // Lumampas ang pahina (hal. na-approve ang huling row ng huling pahina): ibalik ang huling may laman
        if (result.getContent().isEmpty() && result.getTotalElements() > 0 && page > 0) {
            int last = (int) ((result.getTotalElements() - 1) / pageSize);
            result = registrations.search(coordinator.getId(), semesterId, statuses, like,
                    PageRequest.of(last, pageSize, sort));
        }
        Map<Long, LocalDateTime> sent = lastLinkSent(result.getContent());
        List<RegistrationRow> rows = new ArrayList<>();
        for (StudentRegistration r : result.getContent()) rows.add(toRow(r, sent.get(r.getId())));
        return ResponseEntity.ok(new RegistrationPage(rows, result.getTotalElements(), result.getNumber(), pageSize,
                counts(coordinator.getId(), semesterId)));
    }

    /** Ayusin ang typo. Ang hindi pa tapos lang (hindi pa verified ang email, o hinihintay ang approval). */
    @PatchMapping("/{id}")
    @Transactional
    public ResponseEntity<?> edit(@PathVariable Long id, @RequestBody RegistrationEdit e, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        StudentRegistration r = own(id, coordinator);
        if (r == null) return ResponseEntity.status(404).body("Registration not found.");
        boolean awaitingEmail = StudentRegistration.EMAIL_PENDING.equals(r.getStatus());
        if (!StudentRegistration.PENDING.equals(r.getStatus()) && !awaitingEmail) {
            return ResponseEntity.status(409).body("This registration was already handled.");
        }
        if (e == null) return ResponseEntity.badRequest().body("Nothing to change.");

        boolean emailChanged = false;
        try {
            if (e.email() != null && !e.email().trim().equalsIgnoreCase(r.getEmail())) {
                // Napatunayan na ng student ang email kapag PENDING; huwag nang palitan
                if (!awaitingEmail) {
                    throw ActionException.conflict("This email was already verified by the student, so it can't be changed.");
                }
                String email = profiles.validEmail(e.email());
                boolean taken = r.getLinkStudentId() == null ? registrationService.emailTaken(email, r.getId())
                        : registrationService.emailTakenForLink(email, r.getLinkStudentId(), r.getId());
                if (taken) throw ActionException.conflict(RegistrationService.EMAIL_TAKEN);
                r.setEmail(email);
                emailChanged = true;
            }
            if (e.studentNumber() != null) {
                String number = profiles.validNumber(e.studentNumber());
                // Batch 14: ang Student ID ng record (Not registered) ay iuugnay, hindi tinatanggihan
                Student record = registrationService.linkCandidate(number, r.getSemester().getId(), coordinator.getId());
                boolean used = record == null
                        ? registrationService.numberTaken(number, r.getSemester().getId(), r.getId())
                        : registrations.numberTaken(number, r.getSemester().getId(), r.getId());
                if (used) throw ActionException.conflict("That Student ID already exists in this semester.");
                Long before = r.getLinkStudentId();
                r.setStudentNumber(number);
                r.setLinkStudentId(record == null ? null : record.getId());
                if (!java.util.Objects.equals(before, r.getLinkStudentId())) r.setLinkMatch(null);
            }
            if (e.lastname() != null) r.setLastname(registrationService.name(e.lastname(), "Last name"));
            if (e.firstname() != null) r.setFirstname(registrationService.name(e.firstname(), "First name"));
            if (e.middleInitial() != null) r.setMiddleInitial(registrationService.initial(e.middleInitial()));
            if (e.year() != null) r.setYear(registrationService.year(e.year()));
            if (e.gender() != null) r.setGender(profiles.validGender(e.gender()));
            if (e.course() != null) r.setCourse(registrationService.course(e.course()));
        } catch (ActionException ex) {
            return ex.toResponse();
        }
        registrations.save(r);
        if (emailChanged) {
            // Ang lumang link (sa maling address) ay hindi na gagana; bagong link sa tamang address
            emailTokens.closeAll(EmailToken.REGISTRATION, r.getId(), EmailToken.VERIFY_REGISTRATION);
            // Sa mano-manong paraan ay walang ipinapadala (sendVerification mismo ang tumatanggi)
            registrationEmails.sendVerification(r);
        }
        return ResponseEntity.ok(row(r));
    }

    /** Ipadala ulit ang verification link (hindi pa verified ang email) */
    @PostMapping("/{id}/resend")
    @Transactional
    public ResponseEntity<?> resend(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        StudentRegistration r = own(id, coordinator);
        if (r == null) return ResponseEntity.status(404).body("Registration not found.");
        if (!StudentRegistration.EMAIL_PENDING.equals(r.getStatus())) {
            return ResponseEntity.status(409).body("This student already verified their email.");
        }
        // Iisang paraan: kapag mano-mano, walang link na ipinapadala
        if (coordinator.isManualVerification()) {
            return ResponseEntity.status(409).body(RegistrationEmailService.MANUAL_MODE);
        }
        boolean sent = registrationEmails.sendVerification(r);
        return ResponseEntity.ok(new ResendResult(sent, sent
                ? "We sent a new link to " + r.getEmail() + "."
                : "A link was sent to this email recently. Please wait a minute, or try again tomorrow if it was sent many times today."));
    }

    /**
     * Mano-manong pag-verify ng email (hindi natanggap ng student ang link). Parehong katapusan ng pag-click
     * sa link. Kapag nagawa ang account, pinapadalhan ang student ng "Your account is ready"; kapag pumalya
     * ang email, nananatili ang verify at sinasabi lang sa coordinator.
     */
    @PostMapping("/{id}/verify-email")
    public ResponseEntity<?> verifyEmail(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        RegistrationEmailService.ManualResult m;
        try {
            m = registrationEmails.verifyManually(id, coordinator);
        } catch (ActionException ex) {
            return ex.toResponse();
        }
        Boolean emailSent = "created".equals(m.result()) ? waitFor(List.of(accountReady(m))).getFirst() : null;
        StudentRegistration r = registrations.findById(m.registrationId()).orElse(null);
        return ResponseEntity.ok(new ManualVerifyResult(r == null ? null : row(r), m.result(), emailSent,
                manualMessage(m.result(), emailSent)));
    }

    /** Mano-manong verify ng mga pinili (Awaiting email). Bawat id ay may sagot; sariling transaction bawat isa. */
    @PostMapping("/bulk-verify-email")
    public ResponseEntity<?> bulkVerifyEmail(@RequestBody(required = false) BulkIds body, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        List<Long> raw = body == null ? null : body.ids();
        List<Long> ids = cleanIds(raw);
        List<BulkItem> results = new ArrayList<>();
        List<Integer> mailRows = new ArrayList<>();
        List<CompletableFuture<Boolean>> mails = new ArrayList<>();
        for (Long id : ids) {
            StudentRegistration before = registrations.findById(id).orElse(null);
            String name = before != null && before.getCoordinator().getId().equals(coordinator.getId())
                    ? nameOf(before) : null;
            try {
                // verifyManually ay @Transactional: sariling transaction bawat id
                RegistrationEmailService.ManualResult m = registrationEmails.verifyManually(id, coordinator);
                if ("created".equals(m.result())) {
                    mailRows.add(results.size());
                    mails.add(accountReady(m));
                }
                results.add(new BulkItem(id, name, true, statusFor(m.result()), resultNote(m.result()), null));
            } catch (ActionException ex) {
                results.add(new BulkItem(id, name, false, null, ex.getMessage(), null));
            } catch (RuntimeException ex) {
                log.warn("Manual verify failed for registration {}", id, ex);
                results.add(new BulkItem(id, name, false, null, SOMETHING_WRONG, null));
            }
        }
        List<Boolean> sent = waitFor(mails);
        for (int i = 0; i < mailRows.size(); i++) {
            BulkItem b = results.get(mailRows.get(i));
            results.set(mailRows.get(i), new BulkItem(b.id(), b.name(), b.ok(), b.status(), b.reason(), sent.get(i)));
        }
        return ResponseEntity.ok(summary(results, raw));
    }

    /** Alisin ang access ng account na nagawa na; naka-archive ang student at sinasabihan sa email */
    @PostMapping("/{id}/revoke")
    @Transactional
    public ResponseEntity<?> revoke(@PathVariable Long id, @RequestBody(required = false) RejectRequest body,
                                    Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        StudentRegistration r = own(id, coordinator);
        if (r == null) return ResponseEntity.status(404).body("Registration not found.");
        Student s = r.getStudentId() == null ? null : students.findById(r.getStudentId()).orElse(null);
        if (s != null && (s.getCoordinator() == null || !s.getCoordinator().getId().equals(coordinator.getId()))) {
            return ResponseEntity.status(403).body("You can only revoke your own students.");
        }
        try {
            registrationService.revoke(r, s, body == null ? null : body.reason());
        } catch (ActionException ex) {
            return ex.toResponse();
        }
        return ResponseEntity.ok(row(r));
    }

    @PostMapping("/{id}/verify")
    @Transactional
    public ResponseEntity<?> verify(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        StudentRegistration r = own(id, coordinator);
        if (r == null) return ResponseEntity.status(404).body("Registration not found.");
        try {
            registrationService.verify(r);
        } catch (ActionException ex) {
            return ex.toResponse();
        }
        return ResponseEntity.ok(row(r));
    }

    /** I-approve ang mga pinili (Needs approval). Bawat id ay may sagot; sariling transaction bawat isa. */
    /** Batch 14: ang iuugnay sa record ay sinusuri muna nang isa-isa (side-by-side), hindi sabay-sabay */
    public static String bulkVerifyProblem(StudentRegistration r) {
        return r.getLinkStudentId() != null ? "Links to a student you added. Open it and use Compare and link." : null;
    }

    @PostMapping("/bulk-verify")
    public ResponseEntity<?> bulkVerify(@RequestBody(required = false) BulkIds body, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        return ResponseEntity.ok(bulk(body == null ? null : body.ids(), coordinator, r -> {
            String problem = bulkVerifyProblem(r);
            if (problem != null) throw ActionException.conflict(problem);
            registrationService.verify(r);
            return r.getStatus();
        }));
    }

    @PostMapping("/{id}/reject")
    @Transactional
    public ResponseEntity<?> reject(@PathVariable Long id, @RequestBody(required = false) RejectRequest body,
                                    Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        StudentRegistration r = own(id, coordinator);
        if (r == null) return ResponseEntity.status(404).body("Registration not found.");
        try {
            registrationService.reject(r, body == null ? null : body.reason());
        } catch (ActionException ex) {
            return ex.toResponse();
        }
        return ResponseEntity.ok(row(r));
    }

    /** I-reject ang mga pinili (Awaiting email o Needs approval), iisang dahilan. Bawat id ay may sagot. */
    @PostMapping("/bulk-reject")
    public ResponseEntity<?> bulkReject(@RequestBody(required = false) BulkRejectRequest body,
                                        Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        String reason = body == null ? null : body.reason();
        return ResponseEntity.ok(bulk(body == null ? null : body.ids(), coordinator, r -> {
            registrationService.reject(r, reason);
            return r.getStatus();
        }));
    }

    // ---------------------------------------------------------------------

    /**
     * Ginagawa ang action sa bawat id, sariling transaction bawat isa (ang pagkabigo ng isa ay hindi
     * nagbabalik sa mga nagawa na). Ang hindi kanya o wala na ay "Registration not found."
     */
    private BulkResult bulk(List<Long> raw, Coordinator coordinator, Function<StudentRegistration, String> action) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        List<BulkItem> results = new ArrayList<>();
        for (Long id : cleanIds(raw)) {
            BulkItem item;
            try {
                item = tx.execute(status -> {
                    StudentRegistration r = registrations.findForUpdate(id).orElse(null);
                    if (r == null || !r.getCoordinator().getId().equals(coordinator.getId())) {
                        return new BulkItem(id, null, false, null, "Registration not found.", null);
                    }
                    String name = nameOf(r);
                    try {
                        return new BulkItem(id, name, true, action.apply(r), null, null);
                    } catch (ActionException ex) {
                        status.setRollbackOnly();
                        return new BulkItem(id, name, false, null, ex.getMessage(), null);
                    }
                });
            } catch (RuntimeException ex) {
                log.warn("Bulk action failed for registration {}", id, ex);
                item = new BulkItem(id, null, false, null, SOMETHING_WRONG, null);
            }
            results.add(item);
        }
        return summary(results, raw);
    }

    /** Walang null, walang ulit, hanggang BULK_MAX */
    private static List<Long> cleanIds(List<Long> raw) {
        if (raw == null) return List.of();
        return raw.stream().filter(Objects::nonNull).distinct().limit(BULK_MAX).toList();
    }

    private static BulkResult summary(List<BulkItem> results, List<Long> raw) {
        List<BulkItem> all = new ArrayList<>(results);
        long distinct = raw == null ? 0 : raw.stream().filter(Objects::nonNull).distinct().count();
        if (distinct > results.size()) {
            // Hindi tahimik: sinasabi kung ilan ang lampas sa hangganan
            all.add(new BulkItem(null, null, false, null,
                    (distinct - results.size()) + " more were not processed (max " + BULK_MAX + " at a time).", null));
        }
        int done = 0, skipped = 0, emailsNotSent = 0;
        List<String> problems = new ArrayList<>();
        for (BulkItem b : all) {
            if (b.ok()) {
                done++;
            } else {
                skipped++;
                problems.add(b.name() == null ? b.reason() : b.name() + ": " + b.reason());
            }
            if (Boolean.FALSE.equals(b.emailSent())) emailsNotSent++;
        }
        return new BulkResult(done, skipped, problems, all, emailsNotSent);
    }

    /** "Your account is ready" sa student pagkatapos ng mano-manong verify (pagkatapos ng commit) */
    private CompletableFuture<Boolean> accountReady(RegistrationEmailService.ManualResult m) {
        try {
            return mail.sendTracked(m.emailTo(),
                    MailTemplates.accountReady(m.college(), m.firstName(), mail.webUrl("/login")));
        } catch (RuntimeException e) {
            log.warn("Couldn't queue the account-ready email for registration {}", m.registrationId(), e);
            return CompletableFuture.completedFuture(false);
        }
    }

    /** Hinihintay ang mga email (may hangganan); ang pumalya o hindi natapos ay false. Hindi nagbabato. */
    private static List<Boolean> waitFor(List<CompletableFuture<Boolean>> mails) {
        List<Boolean> out = new ArrayList<>();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(MAIL_WAIT_SECONDS);
        for (CompletableFuture<Boolean> f : mails) {
            try {
                long left = Math.max(0, deadline - System.nanoTime());
                out.add(Boolean.TRUE.equals(f.get(left, TimeUnit.NANOSECONDS)));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                out.add(false);
            } catch (Exception e) {
                out.add(false);
            }
        }
        return out;
    }

    private static String statusFor(String result) {
        return "created".equals(result) ? StudentRegistration.VERIFIED : StudentRegistration.PENDING;
    }

    /** Maikling paliwanag kapag hindi nagawa agad ang account */
    private static String resultNote(String result) {
        return switch (result) {
            case "awaiting_approval" -> "Moved to Needs approval.";
            case "taken" -> "Moved to Needs approval: the Student ID is already used. Fix it or reject.";
            default -> null;
        };
    }

    private static String manualMessage(String result, Boolean emailSent) {
        return switch (result) {
            case "created" -> Boolean.FALSE.equals(emailSent)
                    ? "Email verified and the account was created, but we couldn't send the \"account ready\" email. "
                            + "Let the student know they can log in."
                    : "Email verified. The account was created and we emailed the student.";
            case "awaiting_approval" -> "Email verified. The registration is now in Needs approval.";
            case "taken" -> "Email verified, but the Student ID is already used. It's now in Needs approval: fix it or reject.";
            default -> "Email verified.";
        };
    }

    private static String nameOf(StudentRegistration r) {
        return r.getLastname() + ", " + r.getFirstname();
    }

    /** Bilang kada grupo ng tab */
    private Map<String, Long> counts(Long coordinatorId, Long semesterId) {
        Map<String, Long> out = new LinkedHashMap<>();
        GROUPS.keySet().forEach(k -> out.put(k, 0L));
        for (Object[] row : registrations.countByStatus(coordinatorId, semesterId)) {
            String status = (String) row[0];
            long n = ((Number) row[1]).longValue();
            GROUPS.forEach((k, statuses) -> {
                if (statuses.contains(status)) out.merge(k, n, Long::sum);
            });
        }
        return out;
    }

    /** "%cruz%" (lowercase; inaalis ang % _ \ galing sa user); null kapag walang hinahanap */
    static String like(String q) {
        if (q == null) return null;
        String v = q.trim().toLowerCase(Locale.ROOT).replaceAll("[%_\\\\]", "").replaceAll("\\s+", " ");
        if (v.isEmpty()) return null;
        if (v.length() > 100) v = v.substring(0, 100);
        return "%" + v + "%";
    }

    /** Ang registration kung pag-aari ng coordinator na ito; null kung hindi */
    private StudentRegistration own(Long id, Coordinator coordinator) {
        StudentRegistration r = registrations.findById(id).orElse(null);
        return r != null && r.getCoordinator().getId().equals(coordinator.getId()) ? r : null;
    }

    /** Isang row, kasama kung kailan huling naipadala ang link */
    private RegistrationRow row(StudentRegistration r) {
        return toRow(r, lastLinkSent(List.of(r)).get(r.getId()));
    }

    private RegistrationRow toRow(StudentRegistration r, LocalDateTime linkSentAt) {
        return new RegistrationRow(r.getId(), r.getStudentNumber(), r.getLastname(), r.getFirstname(),
                r.getMiddleInitial(), r.getYear(), r.getGender(), r.getCourse(), r.getEmail(), r.getStatus(),
                r.getRejectReason(),
                r.getCreatedAt() == null ? null : r.getCreatedAt().toString(),
                r.getDecidedAt() == null ? null : r.getDecidedAt().toString(),
                r.getEmailVerifiedAt() != null,
                linkSentAt == null ? null : linkSentAt.toString(),
                r.getStudentId(),
                r.getManuallyVerifiedAt() == null ? null : r.getManuallyVerifiedAt().toString(),
                r.getAuthProvider(), r.getLinkStudentId(), r.getLinkMatch());
    }

    /**
     * Batch 14: paghahambing ng record na iuugnay at ng registration (coordinator lang; hindi kailanman ipinapakita
     * sa nagre-register). Ang "differs" ay pagkakaiba matapos alisin ang laki ng titik at dagdag na espasyo.
     */
    @GetMapping("/{id}/link-compare")
    @Transactional(readOnly = true)
    public ResponseEntity<?> linkCompare(@PathVariable Long id, Authentication authentication) {
        Coordinator coordinator = current(authentication);
        if (coordinator == null) return noProfile();
        StudentRegistration r = own(id, coordinator);
        if (r == null) return ResponseEntity.status(404).body("Registration not found.");
        if (r.getLinkStudentId() == null) return ResponseEntity.status(404).body("This registration doesn't link to a record.");
        Student s = students.findById(r.getLinkStudentId()).orElse(null);
        if (s == null || !s.getCoordinator().getId().equals(coordinator.getId())) {
            return ResponseEntity.status(404).body("The record was not found.");
        }
        List<CompareField> fields = new ArrayList<>();
        fields.add(compare("Student ID", s.getStudentNumber(), r.getStudentNumber()));
        fields.add(compare("Last name", s.getLastname(), r.getLastname()));
        fields.add(compare("First name", s.getFirstname(), r.getFirstname()));
        fields.add(compare("Middle initial", s.getMiddleInitial(), r.getMiddleInitial()));
        fields.add(compare("Gender", s.getGender(), r.getGender()));
        fields.add(compare("Year", s.getYear(), r.getYear()));
        fields.add(compare("Section", s.getSubjectCode(), r.getCourse()));
        fields.add(compare("Email", s.getEmail(), r.getEmail()));
        String match = r.getLinkMatch() != null ? r.getLinkMatch()
                : RegistrationService.strongMatch(s, r) ? StudentRegistration.MATCH_STRONG : StudentRegistration.MATCH_WEAK;
        return ResponseEntity.ok(new LinkCompare(r.getId(), s.getId(),
                s.getRecordEncodedAt() != null ? s.getRecordEncodedAt().toString()
                        : s.getCreatedAt() == null ? null : s.getCreatedAt().toString(),
                r.getCreatedAt() == null ? null : r.getCreatedAt().toString(),
                match, r.getEmailVerifiedAt() != null, fields));
    }

    private static CompareField compare(String label, String record, String registration) {
        String a = record == null ? "" : record.trim().replaceAll("\s+", " ");
        String b = registration == null ? "" : registration.trim().replaceAll("\s+", " ");
        return new CompareField(label, a.isEmpty() ? null : a, b.isEmpty() ? null : b,
                !a.replace(".", "").equalsIgnoreCase(b.replace(".", "")));
    }

    private Map<Long, LocalDateTime> lastLinkSent(List<StudentRegistration> list) {
        Map<Long, LocalDateTime> out = new HashMap<>();
        List<Long> ids = list.stream().filter(r -> StudentRegistration.EMAIL_PENDING.equals(r.getStatus()))
                .map(StudentRegistration::getId).toList();
        if (ids.isEmpty()) return out;
        for (Object[] row : tokenRepository.lastSentFor(EmailToken.REGISTRATION, EmailToken.VERIFY_REGISTRATION, ids)) {
            out.put((Long) row[0], (LocalDateTime) row[1]);
        }
        return out;
    }

    private Coordinator current(Authentication authentication) {
        return coordinatorRepository.findByUserEmail(authentication.getName()).orElse(null);
    }

    private ResponseEntity<?> noProfile() {
        return ResponseEntity.status(403).body("Coordinator profile not found.");
    }
}

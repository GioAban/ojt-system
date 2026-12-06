package com.iodev.practicum.service;

import com.iodev.practicum.model.EmailToken;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentAccountEvent;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.repository.EnrollmentLinkRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Batch 16: isang beses na pagsasara ng sariling pagpaparehistro (para sa mga naiwan pa sa araw ng deploy).
 * <ul>
 *   <li>Bawat EMAIL_PENDING/PENDING na registration: kapag may record na iuugnay (link_student_id), naiiwan ang record.
 *       Kung wala, gagawa ng Not registered na record mula sa hindi sensitibong datos (walang password). Laktaw kapag
 *       may Student ID na sa semester. Ang email ay kinokopya lang kapag pinapayagan ng isang-email na tuntunin.</li>
 *   <li>Ang registration ay nagiging REJECTED na may retired_at (bagong column lang, walang bagong status: ligtas ang
 *       rollback). Isinasara ang mga email link nito.</li>
 *   <li>Lahat ng bukas na enrollment link ay isinasara.</li>
 *   <li>Abiso sa bawat coordinator: ilan at ano ang susunod na gagawin (Reset password o Give login).</li>
 * </ul>
 * Walang binubura. Ligtas ulitin: ang na-retire na ay hindi na naghihintay, kaya hindi na nababasa ulit.
 */
@Service
public class RegistrationRetirement {

    private static final Logger log = LoggerFactory.getLogger(RegistrationRetirement.class);

    static final String REASON = "Registration is now done by your coordinator.";

    /** Bilang ng nagawa (para sa log at test) */
    public record Outcome(int records, int linked, int skipped, int linksClosed) {}

    private final StudentRegistrationRepository registrations;
    private final EnrollmentLinkRepository links;
    private final StudentManagementRepository students;
    private final AccountEmailService accountEmails;
    private final EmailTokenService tokens;
    private final CoordinatorNotifier notifier;
    private final AccountEvents events;
    private final RequiredHoursService requiredHours;
    private final PasswordEncoder encoder;
    private final TransactionTemplate tx;

    public RegistrationRetirement(StudentRegistrationRepository registrations, EnrollmentLinkRepository links,
                                  StudentManagementRepository students, AccountEmailService accountEmails,
                                  EmailTokenService tokens, CoordinatorNotifier notifier, AccountEvents events,
                                  RequiredHoursService requiredHours, PasswordEncoder encoder,
                                  PlatformTransactionManager transactionManager) {
        this.registrations = registrations;
        this.links = links;
        this.students = students;
        this.accountEmails = accountEmails;
        this.tokens = tokens;
        this.notifier = notifier;
        this.events = events;
        this.requiredHours = requiredHours;
        this.encoder = encoder;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public Outcome run() {
        int records = 0, linked = 0, skipped = 0;
        // coordinator id -> ilang record ang nagawa (para sa abiso)
        Map<Long, int[]> perCoordinator = new LinkedHashMap<>();
        for (StudentRegistration waiting : registrations.findWaiting()) {
            Long id = waiting.getId();
            String result;
            try {
                result = tx.execute(st -> retire(id));
            } catch (RuntimeException e) {
                log.error("Registration {} could not be retired. Will retry on the next start.", id, e);
                continue;
            }
            if (result == null) continue;
            Long cid = waiting.getCoordinator() == null ? null : waiting.getCoordinator().getId();
            switch (result) {
                case "record" -> {
                    records++;
                    perCoordinator.computeIfAbsent(cid, k -> new int[1])[0]++;
                }
                case "linked" -> linked++;
                default -> skipped++;
            }
        }
        Integer closed = tx.execute(st -> links.closeAll());
        int linksClosed = closed == null ? 0 : closed;
        perCoordinator.forEach((cid, n) -> notifyCoordinator(cid, n[0]));
        if (records + linked + skipped + linksClosed > 0) {
            log.info("Registration retirement: {} record(s) created, {} kept on an existing record, {} skipped, "
                    + "{} open link(s) closed", records, linked, skipped, linksClosed);
        }
        return new Outcome(records, linked, skipped, linksClosed);
    }

    /** Isang registration; ibinabalik ang "record", "linked" o "skipped" (null = hindi na naghihintay) */
    private String retire(Long registrationId) {
        StudentRegistration r = registrations.findById(registrationId).orElse(null);
        if (r == null || !(StudentRegistration.EMAIL_PENDING.equals(r.getStatus())
                || StudentRegistration.PENDING.equals(r.getStatus()))) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now();
        String result;
        Long studentId = null;
        if (r.getLinkStudentId() != null && students.existsById(r.getLinkStudentId())) {
            // May record na: naiiwan ito gaya ng dati
            studentId = r.getLinkStudentId();
            result = "linked";
        } else if (r.getCoordinator() == null || r.getSemester() == null || blank(r.getStudentNumber())
                || students.numberExists(r.getStudentNumber().trim(), r.getSemester().getId())) {
            log.info("Registration {}: Student ID already in the semester (or missing data); no record created.", r.getId());
            result = "skipped";
        } else {
            Student s = record(r, now);
            studentId = s.getId();
            result = "record";
        }
        r.setStatus(StudentRegistration.REJECTED);
        r.setRejectReason(REASON);
        r.setDecidedAt(now);
        r.setRetiredAt(now);
        if (studentId != null && r.getStudentId() == null) r.setStudentId(studentId);
        registrations.save(r);
        tokens.closeAll(EmailToken.REGISTRATION, r.getId(), EmailToken.VERIFY_REGISTRATION);
        return result;
    }

    /** Not registered na record mula sa hindi sensitibong datos (walang password na dinadala) */
    private Student record(StudentRegistration r, LocalDateTime now) {
        Student s = new Student();
        s.setCoordinator(r.getCoordinator());
        s.setSemester(r.getSemester());
        s.setStudentNumber(r.getStudentNumber().trim());
        s.setLastname(r.getLastname());
        s.setFirstname(r.getFirstname());
        s.setMiddleInitial(r.getMiddleInitial());
        s.setGender(r.getGender());
        s.setYear(r.getYear());
        s.setSubjectCode(blank(r.getCourse()) ? StudentImportService.defaultCourse(r.getCoordinator()) : r.getCourse().trim());
        String email = r.getEmail() == null ? "" : r.getEmail().trim().toLowerCase(Locale.ROOT);
        if (!email.isEmpty() && !accountEmails.inUse(email, AccountEmailService.Exclude.NONE)) s.setEmail(email);
        // Walang makakapag-login hangga't hindi binibigyan ng coordinator (Reset password / Give login)
        s.setPassword(encoder.encode(UUID.randomUUID().toString().replace("-", "")));
        s.setIsVerified(false);
        s.setIsArchived(false);
        s.setMustChangePassword(false);
        s.setAccountState(Student.NOT_REGISTERED);
        s.setRecordSource(Student.SOURCE_REGISTRATION);
        s.setRecordEncodedAt(now);
        requiredHours.applyProgramDefault(s);
        students.save(s);
        events.byCoordinator(s, StudentAccountEvent.RECORD_FROM_REGISTRATION, null, null, null);
        return s;
    }

    private void notifyCoordinator(Long coordinatorId, int n) {
        if (coordinatorId == null || n <= 0) return;
        String who = n == 1 ? "1 person who registered with your link is now a Not registered record"
                : n + " people who registered with your link are now Not registered records";
        notifier.toCoordinator(coordinatorId, "REGISTRATION_RETIRED", "Registrations moved to Students",
                who + " in Students. Next step: open each one and use Give login "
                        + "(or select them and use Reset password) to give them a temporary password.",
                "/coordinator/students?account=notregistered");
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank();
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.EmailToken;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentAccountEvent;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.util.DefaultPassword;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Batch 16: mga gawa ng coordinator sa account ng isang student (iisa para sa isang student at sa bulk).
 * Lahat ay sinusuri ang owns(), naglalagay sa student_account_events, at hindi kailanman nagbabalik ng password:
 * ang tuntunin at ang mga inisyal lang (hal. "Student ID + J + D").
 * Ang password_changed_at ay itinatakda sa bawat reset/disable/archive para mapaalis agad ang session at setup token.
 */
@Service
public class StudentAccountService {

    public static final int VALID_DAYS = 30;
    public static final int REASON_MAX = 300;
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    /** Resulta ng reset o pagbibigay ng login: walang password */
    public record Result(Long studentId, String name, String state, String expiresAt, String rule, String example) {}

    private final StudentManagementRepository students;
    private final PasswordEncoder encoder;
    private final AccountEmailService accountEmails;
    private final AccountEvents events;
    private final EmailTokenService emailTokens;

    public StudentAccountService(StudentManagementRepository students, PasswordEncoder encoder, AccountEmailService accountEmails,
                                 AccountEvents events, EmailTokenService emailTokens) {
        this.students = students;
        this.encoder = encoder;
        this.accountEmails = accountEmails;
        this.events = events;
        this.emailTokens = emailTokens;
    }

    /**
     * Batch 22: isinasara ang verify link at pinapatay ang waiting token (reset, disable, archive, pagpalit ng email).
     * Hindi binabago ang state.
     */
    public void closeVerification(Student s) {
        emailTokens.closeAll(EmailToken.STUDENT, s.getId(), EmailToken.VERIFY_SETUP);
        s.bumpVerifyEpoch();
    }

    /** Ang student ng coordinator na ito; 404 kapag wala, 403 kapag sa iba (hindi pinapangalanan) */
    public Student owned(Coordinator coordinator, Long id) {
        Student s = id == null ? null : students.findById(id).orElse(null);
        if (s == null) throw new ActionException(404, "Student not found.");
        if (s.getCoordinator() == null || !s.getCoordinator().getId().equals(coordinator.getId())) {
            throw ActionException.forbidden("Not your student.");
        }
        return s;
    }

    public static String name(Student s) {
        return s.getLastname() + ", " + s.getFirstname();
    }

    /** "Student ID + J + D": ang paliwanag para sa student na ito, hindi ang password */
    public static String example(Student s) {
        return "Student ID + " + DefaultPassword.initial(s.getFirstname()) + " + " + DefaultPassword.initial(s.getLastname());
    }

    private static Result result(Student s, LocalDateTime expires) {
        return new Result(s.getId(), name(s), s.accountDisplay(LocalDateTime.now()),
                expires == null ? null : expires.toLocalDate().toString(), DefaultPassword.RULE, example(s));
    }

    private void temporaryPassword(Student s, LocalDateTime now, LocalDateTime expires) {
        s.setPassword(encoder.encode(DefaultPassword.of(s)));
        s.setTemporaryPassword(null);
        s.setMustChangePassword(true);
        s.setPasswordLogin(true);
        s.setDefaultPasswordExpiresAt(expires);
        s.setPasswordChangedAt(now);
    }

    /** Reset password: pansamantalang password ulit (30 araw); kailangan ulit ang setup */
    public Result resetPassword(Coordinator coordinator, Long id, String bulkId) {
        Student s = owned(coordinator, id);
        if (Boolean.TRUE.equals(s.getIsArchived())) throw ActionException.conflict("Restore the student first.");
        String state = s.effectiveAccountState();
        if (Student.NOT_REGISTERED.equals(state)) {
            throw ActionException.conflict("This student has no login yet. Use Give login.");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expires = now.plusDays(VALID_DAYS);
        temporaryPassword(s, now, expires);
        // Batch 22: ang naghihintay ay babalik sa setup; ni-reset ng coordinator kaya wala nang verification (Q11)
        if (s.isWaitingVerification()) {
            s.setAccountState(Student.IMPORTED);
            s.setVerifyLinkProblem(null);
            s.setVerifyLinkProblemAt(null);
        }
        s.setVerifyAfterSetup(false);
        closeVerification(s);
        students.save(s);
        events.byCoordinator(s, StudentAccountEvent.PASSWORD_RESET, coordinator, null, bulkId);
        return result(s, expires);
    }

    /**
     * Give login (dating Create account): ang Not registered ay nagiging may pansamantalang password, kagaya ng
     * na-import. Hindi na kailangan ang email; kapag may ibinigay, sinusunod ang isang-email na tuntunin at hindi
     * ito napatunayan hangga't hindi kinukumpirma ng student.
     */
    public Result giveLogin(Coordinator coordinator, Long id, String rawEmail) {
        Student s = owned(coordinator, id);
        if (Boolean.TRUE.equals(s.getIsArchived())) throw ActionException.conflict("Restore the student first.");
        if (!Student.NOT_REGISTERED.equals(s.effectiveAccountState())) {
            throw ActionException.conflict("This student already has a login.");
        }
        String typed = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        if (!typed.isEmpty()) {
            if (typed.length() > 255 || !EMAIL.matcher(typed).matches()) throw ActionException.bad("Enter a valid email.");
            if (accountEmails.inUse(typed, AccountEmailService.Exclude.student(s.getId()))) {
                throw ActionException.conflict(AccountEmailService.IN_USE);
            }
            if (!typed.equals(s.getEmail())) s.setEmailVerifiedAt(null);
            s.setEmail(typed);
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expires = now.plusDays(VALID_DAYS);
        temporaryPassword(s, now, expires);
        s.setAccountState(Student.IMPORTED);
        // Batch 22: ginawa ng coordinator mismo, kaya walang verification pagkatapos ng setup
        s.setVerifyAfterSetup(false);
        s.setIsVerified(false);
        students.save(s);
        events.byCoordinator(s, StudentAccountEvent.LOGIN_GIVEN, coordinator, null, null);
        return result(s, expires);
    }

    /** Disable: nananatili ang lahat ng datos; hindi makakapag-sign in; ang dahilan ay ipinapakita sa student */
    public boolean disable(Coordinator coordinator, Long id, String rawReason, String bulkId) {
        Student s = owned(coordinator, id);
        if (s.isDisabled()) return false;
        String reason = rawReason == null ? "" : rawReason.trim().replaceAll("\\s+", " ");
        if (reason.length() > REASON_MAX) throw ActionException.bad("Reason is too long (max 300 characters).");
        LocalDateTime now = LocalDateTime.now();
        s.setDisabledAt(now);
        s.setDisabledBy(coordinator.getUser() == null ? null : coordinator.getUser().getId());
        s.setDisabledReason(reason.isEmpty() ? null : reason);
        s.setPasswordChangedAt(now);
        closeVerification(s);
        students.save(s);
        events.byCoordinator(s, StudentAccountEvent.DISABLED, coordinator, reason.isEmpty() ? null : reason, bulkId);
        return true;
    }

    public boolean enable(Coordinator coordinator, Long id, String bulkId) {
        Student s = owned(coordinator, id);
        if (!s.isDisabled()) return false;
        s.setDisabledAt(null);
        s.setDisabledBy(null);
        s.setDisabledReason(null);
        students.save(s);
        events.byCoordinator(s, StudentAccountEvent.ENABLED, coordinator, null, bulkId);
        return true;
    }

    /**
     * Archive o restore. Ang pagbalik sa student na na-revoke (dating Registrations) ay nag-aalis din ng revoke
     * (ang lumang registration row ay hindi na ginagalaw: kasaysayan na lang ito).
     * Ibinabalik kung may nagbago.
     */
    public boolean archive(Coordinator coordinator, Long id, boolean archived, String bulkId) {
        Student s = owned(coordinator, id);
        boolean was = Boolean.TRUE.equals(s.getIsArchived());
        if (was == archived) return false;
        s.setIsArchived(archived);
        if (archived) {
            s.setPasswordChangedAt(LocalDateTime.now());
            closeVerification(s);
        } else if (s.getAccessRevokedAt() != null) {
            s.setAccessRevokedAt(null);
            s.setAccessRevokeReason(null);
        }
        students.save(s);
        events.byCoordinator(s, archived ? StudentAccountEvent.ARCHIVED : StudentAccountEvent.UNARCHIVED,
                coordinator, null, bulkId);
        return true;
    }
}

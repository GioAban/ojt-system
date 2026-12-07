package com.iodev.practicum.service;

import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentAccountEvent;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.util.ContactNumbers;
import com.iodev.practicum.util.DefaultPassword;

import java.util.List;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Batch 16: ang unang setup ng student na may pansamantalang password (na-import, o ni-reset/ginawa ng coordinator).
 * Setup token lang ang tinatanggap (hindi session). Pagkatapos: sariling password, email, contact, privacy, at
 * normal na session. Walang approval o pag-verify ng email.
 */
@Service
public class StudentSetupService {

    public static final String SESSION_ENDED = "Your setup session ended. Please sign in again.";
    public static final String EMAIL_IN_USE = "This email is already used by another account. "
            + "Use a different email, or ask your coordinator if it's yours.";
    static final int MAX_SUBMITS_PER_HOUR = 20;

    private final JwtUtil jwt;
    private final StudentRepository students;
    private final PasswordEncoder encoder;
    private final StudentProfileService profiles;
    private final AccountEmailService accountEmails;
    private final PrivacySettings privacy;
    private final AccountEvents events;
    private final CoordinatorNotifier notifier;
    private final RateLimiter limiter;
    private final StudentVerificationService verification;

    public StudentSetupService(JwtUtil jwt, StudentRepository students, PasswordEncoder encoder,
                               StudentProfileService profiles, AccountEmailService accountEmails,
                               PrivacySettings privacy, AccountEvents events, CoordinatorNotifier notifier,
                               RateLimiter limiter, StudentVerificationService verification) {
        this.verification = verification;
        this.jwt = jwt;
        this.students = students;
        this.encoder = encoder;
        this.profiles = profiles;
        this.accountEmails = accountEmails;
        this.privacy = privacy;
        this.events = events;
        this.notifier = notifier;
        this.limiter = limiter;
    }

    /** Ano ang ipinapakita sa setup page (Batch 16: opsyonal ang contact number, kaya pagpapakita lang ito) */
    public record Needs(boolean email, boolean contact, boolean privacy) {}

    /** contacts: Batch 16, ang mga numerong nasa listahan na (hal. mula sa import), pang-umpisang laman */
    /** verifyAfter: Batch 22, EMAIL o MANUAL kapag may verification pagkatapos ng setup; null kapag wala */
    public record Info(String firstName, String lastName, String studentNumber, String kind, String email,
                       String contact, Needs needs, String privacyVersion, String coordinatorName,
                       List<String> contacts, String verifyAfter) {}

    /** contacts: Batch 16, hanggang 3 numero (opsyonal); kapag null, ang contact lang */
    public record Submit(String newPassword, String confirmPassword, String email, String contact,
                         Boolean privacyAccepted, String privacyVersion, List<String> contacts) {
        public Submit(String newPassword, String confirmPassword, String email, String contact,
                      Boolean privacyAccepted, String privacyVersion) {
            this(newPassword, confirmPassword, email, contact, privacyAccepted, privacyVersion, null);
        }
    }

    /** Ang nagawang session (kapareho ng sagot ng login); Batch 22: o, kapag na-import, ang paghihintay (walang session) */
    public record Done(String token, String email, String fullname, StudentVerificationService.Waiting waiting) {
        public Done(String token, String email, String fullname) {
            this(token, email, fullname, null);
        }
    }

    /** Ang student ng setup token; 401 kapag mali, expired, luma (bago ang huling reset), o tapos na ang setup */
    @Transactional(readOnly = true)
    public Student resolve(String token) {
        JwtUtil.SetupClaims c = token == null ? null : jwt.parseSetupToken(token);
        // Batch 22: ang waiting token ay hindi pambukas ng setup
        if (c == null || !JwtUtil.PURPOSE_SETUP.equals(c.purpose())) throw new ActionException(401, SESSION_ENDED);
        Student s = students.findById(c.studentId()).orElse(null);
        if (s == null || Boolean.TRUE.equals(s.getIsArchived()) || s.isDisabled() || !s.hasTemporaryPassword()
                || s.temporaryPasswordExpired(LocalDateTime.now())) {
            throw new ActionException(401, SESSION_ENDED);
        }
        if (s.getPasswordChangedAt() != null && c.issuedAt() != null) {
            long changed = s.getPasswordChangedAt().atZone(ZoneId.systemDefault()).toEpochSecond();
            if (c.issuedAt().getTime() / 1000 < changed) throw new ActionException(401, SESSION_ENDED);
        }
        return s;
    }

    public Needs needs(Student s) {
        boolean imported = Student.IMPORTED.equals(s.effectiveAccountState());
        return new Needs(imported || blank(s.getEmail()), imported || blank(s.getContact()),
                privacy.needsAcknowledgement(s.getPrivacyAckVersion()));
    }

    @Transactional(readOnly = true)
    public Info info(String token) {
        Student s = resolve(token);
        String coordinatorName = s.getCoordinator() == null || s.getCoordinator().getUser() == null
                ? null : s.getCoordinator().getUser().getFullname();
        return new Info(s.getFirstname(), s.getLastname(), s.getStudentNumber(),
                Student.IMPORTED.equals(s.effectiveAccountState()) ? "IMPORTED" : "TEMPORARY",
                s.getEmail(), s.getContact(), needs(s), privacy.getNoticeVersion(), coordinatorName,
                ContactNumbers.of(s),
                Student.IMPORTED.equals(s.effectiveAccountState()) && Boolean.TRUE.equals(s.getVerifyAfterSetup())
                        ? StudentVerificationService.modeOf(s.getCoordinator()) : null);
    }

    @Transactional
    public Done complete(String token, Submit in, String ip) {
        Student s = resolve(token);
        if (!limiter.allow("setup:" + s.getId(), MAX_SUBMITS_PER_HOUR, 60 * 60_000)) {
            throw new ActionException(429, "Too many tries. Wait a few minutes and try again.");
        }
        Needs needs = needs(s);
        FieldErrors errors = new FieldErrors();

        String password = in == null || in.newPassword() == null ? "" : in.newPassword();
        if (password.length() < 8) {
            errors.add("newPassword", "Password must be at least 8 characters.");
        } else if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            errors.add("newPassword", "Password is too long (max 72 characters).");
        } else if (password.trim().equalsIgnoreCase(s.getStudentNumber() == null ? "" : s.getStudentNumber().trim())) {
            errors.add("newPassword", "Don't use your Student ID as your password.");
        } else if (DefaultPassword.isDefaultOf(s, password)
                || DefaultPassword.matchesTemporary(encoder, password, s.getPassword())) {
            errors.add("newPassword", "Choose a new password, not your temporary password.");
        }
        if (in != null && in.confirmPassword() != null && !in.confirmPassword().equals(password)) {
            errors.add("confirmPassword", "Passwords don't match.");
        }

        String email = s.getEmail();
        if (needs.email()) {
            try {
                email = AccountEmailService.normalize(profiles.validEmail(in == null ? null : in.email()));
            } catch (ActionException e) {
                errors.add("email", blank(in == null ? null : in.email()) ? "Enter your email." : e.getMessage());
                email = null;
            }
        }
        // Batch 16: opsyonal ang contact number; hanggang 3 dito (o kung ilan ang galing sa listahan)
        List<String> contacts = ContactNumbers.of(s);
        if (needs.contact() && in != null && (in.contacts() != null || in.contact() != null)) {
            try {
                List<String> raw = in.contacts() != null ? in.contacts() : ContactNumbers.split(in.contact());
                contacts = ContactNumbers.clean(raw, Math.max(ContactNumbers.SETUP_MAX, contacts.size()));
            } catch (ActionException e) {
                errors.add("contact", e.getMessage());
            }
        }
        if (needs.privacy() && (in == null || !Boolean.TRUE.equals(in.privacyAccepted()))) {
            errors.add("privacyAccepted", "Please read and accept the Data Privacy Notice.");
        }
        if (!errors.isEmpty()) throw new FieldErrorsException(errors);
        if (email == null || email.isBlank()) throw ActionException.bad("Enter your email.");
        if (accountEmails.inUse(email, AccountEmailService.Exclude.student(s.getId()))) {
            throw ActionException.conflict(EMAIL_IN_USE);
        }

        String listEmail = s.getEmail();
        boolean emailChanged = listEmail == null || !AccountEmailService.normalize(listEmail).equals(email);
        LocalDateTime now = LocalDateTime.now();
        s.setPassword(encoder.encode(password));
        s.setTemporaryPassword(null);
        s.setPasswordLogin(true);
        s.setMustChangePassword(false);
        s.setDefaultPasswordExpiresAt(null);
        s.setPasswordChangedAt(now);
        s.setIsVerified(true);
        s.setEmail(email);
        if (emailChanged) s.setEmailVerifiedAt(null);
        ContactNumbers.apply(s, contacts);
        if (needs.privacy()) {
            s.setPrivacyAckAt(now);
            s.setPrivacyAckVersion(privacy.getNoticeVersion());
        }
        // Batch 16 (Q5): wala nang sapilitang "Complete your profile"; ang Home Alert ang nagpapaalala
        s.setProfileRequired(false);
        boolean wasImported = Student.IMPORTED.equals(s.effectiveAccountState());
        // Batch 22: ang na-import lang (verify_after_setup) ang naghihintay ng verification pagkatapos nito
        boolean verify = wasImported && Boolean.TRUE.equals(s.getVerifyAfterSetup());
        s.setAccountState(Student.REGISTERED);
        if (s.getRegisteredAt() == null) s.setRegisteredAt(now);
        s.setSetupCompletedAt(now);
        students.save(s);

        boolean differs = wasImported && listEmail != null && !listEmail.isBlank() && emailChanged;
        String waitNote = !verify ? "" : StudentVerificationService.modeOf(s.getCoordinator()).equals(
                com.iodev.practicum.model.Coordinator.VERIFY_MANUAL) ? " · waiting for your verification" : " · waiting for email verification";
        events.byStudent(s, StudentAccountEvent.SETUP_COMPLETED,
                "Email " + MailService.mask(email) + (differs ? " (different from the list)" : "") + waitNote, ip);
        if (s.getCoordinator() != null) {
            String name = s.getLastname() + ", " + s.getFirstname();
            notifier.quietToCoordinator(s.getCoordinator().getId(), "account",
                    (differs ? "Check this account: " : "Finished first sign-in: ") + name + waitNote,
                    s.getStudentNumber() + " set up their account with " + MailService.mask(email) + "."
                            + (differs ? " This email is different from your class list ("
                            + MailService.mask(listEmail) + "). If that's wrong, reset their password." : ""),
                    "/coordinator/students?student=" + s.getId());
        }
        if (verify) {
            // Walang session: naghihintay ng link (Email) o ng coordinator (Manual)
            return new Done(null, null, null, verification.afterSetup(s, ip));
        }
        return new Done(jwt.generateToken(email), email, s.getFirstname() + " " + s.getLastname());
    }

    private static boolean blank(String v) {
        return v == null || v.trim().isEmpty();
    }

    /** Mga mali kada field (400, hugis ng FieldErrors) */
    public static class FieldErrorsException extends RuntimeException {
        private final FieldErrors errors;

        public FieldErrorsException(FieldErrors errors) {
            super("Invalid fields");
            this.errors = errors;
        }

        public FieldErrors errors() { return errors; }
    }
}

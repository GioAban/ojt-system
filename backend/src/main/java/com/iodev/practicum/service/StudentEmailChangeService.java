package com.iodev.practicum.service;

import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.mail.MailTemplates;
import com.iodev.practicum.model.EmailToken;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.EmailTokenRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.StudentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Pagpapalit ng email ng student (Profile → Account).
 * 1. Kailangan ang kasalukuyang password; ang Google account na walang password ay magse-set muna nito.
 * 2. Ang link ay ipinapadala sa BAGONG address lang (ito ang verification email nito). Hindi pa nagbabago ang email:
 *    gumagana pa ang luma hanggang mabuksan ang link.
 * 3. Sa pagbukas: sinusuri ulit na walang ibang gumagamit ng email (isang email bawat account), saka pinapalitan,
 *    pinapa-log in ulit ang lahat ng device (password_changed_at), at may abiso sa LUMANG address (na-verify na).
 * Parehong limit ng ibang email link (60 s cooldown, 5 bawat 24 oras bawat address at bawat student).
 */
@Service
public class StudentEmailChangeService {

    private static final Logger log = LoggerFactory.getLogger(StudentEmailChangeService.class);

    public static final Duration LINK_VALID_FOR = Duration.ofHours(24);
    public static final String SET_PASSWORD_FIRST =
            "Set a password first (Profile → Set a password), then you can change your email.";

    /** changed | expired | used | taken | invalid */
    public record Confirmed(String result, String email) {}

    @Autowired private StudentProfileService profiles;
    @Autowired private AccountEmailService accountEmails;
    @Autowired private EmailTokenService tokens;
    @Autowired private EmailTokenRepository tokenRepository;
    @Autowired private MailService mail;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private StudentRepository studentRepository;
    @Autowired private StudentManagementRepository studentManagementRepository;

    /** Ang naghihintay na bagong email (bukas at hindi pa expired na link), o null */
    @Transactional(readOnly = true)
    public String pending(Student s) {
        for (EmailToken t : tokenRepository.findOpen(EmailToken.STUDENT, s.getId(), EmailToken.CHANGE_EMAIL)) {
            if (!t.isExpired()) return t.getEmail();
        }
        return null;
    }

    /** Puwede bang magpalit (may sariling password) */
    public static boolean allowed(Student s) {
        return s.isPasswordLogin();
    }

    /** Nagpapadala ng link sa bagong address. Ibinabato ang ActionException kapag hindi puwede. */
    @Transactional
    public String request(Student s, String rawEmail, String password) {
        if (!allowed(s)) throw ActionException.conflict(SET_PASSWORD_FIRST);
        if (password == null || password.isEmpty() || !passwordEncoder.matches(password, s.getPassword())) {
            throw ActionException.bad("Your current password is incorrect.");
        }
        String email = AccountEmailService.normalize(profiles.validEmail(rawEmail));
        if (email.equalsIgnoreCase(s.getEmail() == null ? "" : s.getEmail().trim())) {
            throw ActionException.bad("That's already your email.");
        }
        if (accountEmails.inUse(email, AccountEmailService.Exclude.student(s.getId()))) {
            throw ActionException.conflict(AccountEmailService.IN_USE);
        }
        if (!tokens.mayIssue(EmailToken.CHANGE_EMAIL, EmailToken.STUDENT, s.getId(), email)) {
            throw new ActionException(429, "We just sent a link. Please wait a minute, or try again tomorrow.");
        }
        // Isinasara ng issue() ang mga lumang link ng student na ito
        String raw = tokens.issue(EmailToken.CHANGE_EMAIL, EmailToken.STUDENT, s.getId(), email, LINK_VALID_FOR);
        mail.send(email, MailTemplates.confirmNewEmail(com.iodev.practicum.util.CollegeNames.of(s.getCoordinator()),
                s.getFirstname(), mail.webUrl("/confirm-email?token=" + raw)));
        return email;
    }

    /**
     * Batch 16: kinukumpirma ang KASALUKUYANG email (hindi pa napapatunayan, hal. itinype sa setup o ng coordinator).
     * Parehong link at /confirm-email page ng pagpapalit; kapag binuksan, napapatunayang sa student ang email at
     * magagamit na ang Forgot password. Hindi kailangan ng password: walang nagbabago hangga't hindi binubuksan.
     */
    @Transactional
    public String requestConfirm(Student s) {
        String email = s.getEmail() == null ? "" : AccountEmailService.normalize(s.getEmail());
        if (email.isEmpty()) throw ActionException.bad("Add your email first.");
        if (s.getEmailVerifiedAt() != null) throw ActionException.conflict("Your email is already confirmed.");
        if (!tokens.mayIssue(EmailToken.CHANGE_EMAIL, EmailToken.STUDENT, s.getId(), email)) {
            throw new ActionException(429, "We just sent a link. Please wait a minute, or try again tomorrow.");
        }
        String raw = tokens.issue(EmailToken.CHANGE_EMAIL, EmailToken.STUDENT, s.getId(), email, LINK_VALID_FOR);
        mail.send(email, MailTemplates.confirmNewEmail(com.iodev.practicum.util.CollegeNames.of(s.getCoordinator()),
                s.getFirstname(), mail.webUrl("/confirm-email?token=" + raw)));
        return email;
    }

    @Transactional
    public void cancel(Student s) {
        tokens.closeAll(EmailToken.STUDENT, s.getId(), EmailToken.CHANGE_EMAIL);
    }

    @Transactional
    public Confirmed confirm(String raw) {
        EmailTokenService.Lookup l = tokens.find(raw, EmailToken.CHANGE_EMAIL);
        switch (l.state()) {
            case EXPIRED -> { return new Confirmed("expired", null); }
            case USED -> { return new Confirmed("used", null); }
            case INVALID -> { return new Confirmed("invalid", null); }
            default -> { }
        }
        EmailToken t = l.token();
        Student s = EmailToken.STUDENT.equals(t.getSubjectType())
                ? studentRepository.findById(t.getSubjectId()).orElse(null) : null;
        if (s == null || Boolean.TRUE.equals(s.getIsArchived())) {
            tokens.markUsed(t);
            return new Confirmed("invalid", null);
        }
        String next = AccountEmailService.normalize(t.getEmail());
        // Baka may ibang kumuha ng email habang naghihintay
        if (accountEmails.inUse(next, AccountEmailService.Exclude.student(s.getId()))) {
            tokens.markUsed(t);
            return new Confirmed("taken", null);
        }

        String old = s.getEmail();
        LocalDateTime confirmedAt = LocalDateTime.now();
        // Batch 16: parehong email (pagkumpirma lang): napatunayan na, walang ibang nagbabago
        if (old != null && AccountEmailService.normalize(old).equals(next)) {
            s.setEmailVerifiedAt(confirmedAt);
            studentRepository.save(s);
            tokens.markUsed(t);
            tokens.closeAll(EmailToken.STUDENT, s.getId(), EmailToken.CHANGE_EMAIL);
            log.info("Student {} confirmed their email", s.getId());
            return new Confirmed("confirmed", next);
        }
        boolean oldConfirmed = s.getEmailVerifiedAt() != null;
        // Lahat ng account ng student na may lumang email (iba't ibang semester) ay sabay na pinapalitan
        List<Student> sameAccount = old == null ? List.of(s) : studentManagementRepository.findByEmail(old);
        LocalDateTime now = LocalDateTime.now();
        for (Student x : sameAccount.isEmpty() ? List.of(s) : sameAccount) {
            x.setEmail(next);
            // Binuksan ng student ang link sa bagong address: napatunayang kanya ito
            x.setEmailVerifiedAt(confirmedAt);
            // Kailangang mag-log in ulit gamit ang bagong email (hindi na tatanggapin ang lumang login)
            x.setPasswordChangedAt(now);
            studentRepository.save(x);
        }
        tokens.markUsed(t);
        tokens.closeAll(EmailToken.STUDENT, s.getId(), EmailToken.CHANGE_EMAIL);

        // Batch 16: abiso sa lumang address kapag napatunayan iyon (hindi kailanman sa hindi napatunayang email)
        if (old != null && !old.isBlank() && oldConfirmed) {
            mail.send(old, MailTemplates.emailChanged(com.iodev.practicum.util.CollegeNames.of(s.getCoordinator()),
                    s.getFirstname(), MailService.mask(next), "your coordinator"));
        }
        log.info("Student {} changed their email", s.getId());
        return new Confirmed("changed", next);
    }
}

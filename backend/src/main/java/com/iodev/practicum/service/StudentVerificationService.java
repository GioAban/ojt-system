package com.iodev.practicum.service;

import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.mail.MailTemplates;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.EmailToken;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentAccountEvent;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.util.CollegeNames;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Batch 22: pag-verify ng account pagkatapos ng unang setup (na-import na student lang, verify_after_setup = 1).
 * Iisang setting kada coordinator (coordinators.registration_verification): EMAIL (default; link sa email na itinype
 * ng student) o MANUAL (ang coordinator ang nagve-verify). Sa parehong paraan, puwedeng i-verify ng coordinator ang
 * naghihintay. Ang mode ang nasusunod: ang state ng naghihintay ay inaayos tuwing nababasa (hindi kailanman inaaprubahan).
 * Ang pag-verify ng coordinator ay HINDI nagkukumpirma ng email (tao ang sinuri, hindi ang address).
 */
@Service
public class StudentVerificationService {

    private static final Logger log = LoggerFactory.getLogger(StudentVerificationService.class);

    /** Gaano katagal gumagana ang link (Q5) */
    public static final Duration LINK_VALID = Duration.ofHours(48);
    /** Gaano katagal gumagana ang waiting token (kagaya ng setup token) */
    public static final long WAITING_TOKEN_MS = 30 * 60_000;
    /** "Link sent more than 1 day ago" (Q15) */
    public static final Duration STALE_AFTER = Duration.ofHours(24);
    static final int MAX_WAITING_CALLS_PER_HOUR = 20;

    public static final String SESSION_ENDED = "Your session ended. Please sign in again.";
    public static final String WAIT_A_MINUTE = "Please wait a minute before asking for another link.";
    public static final String DAILY_LIMIT = "You've asked for 5 links today. Try again tomorrow, or ask your coordinator to verify you.";
    public static final String MANUAL_NO_EMAIL = "Your coordinator verifies accounts, so no email is sent.";
    public static final String NOT_WAITING = "This student isn't waiting for verification.";
    public static final String ALREADY_VERIFIED = "Already verified.";
    public static final String NOT_SET_UP = "This student hasn't finished setting up yet.";

    private final StudentRepository students;
    private final CoordinatorRepository coordinators;
    private final EmailTokenService tokens;
    private final MailService mail;
    private final JwtUtil jwt;
    private final AccountEvents events;
    private final CoordinatorNotifier notifier;
    private final AccountEmailService accountEmails;
    private final StudentProfileService profiles;
    private final RateLimiter limiter;
    private final TransactionTemplate tx;

    @PersistenceContext private EntityManager em;

    public StudentVerificationService(StudentRepository students, CoordinatorRepository coordinators,
                                      EmailTokenService tokens, MailService mail, JwtUtil jwt, AccountEvents events,
                                      CoordinatorNotifier notifier, AccountEmailService accountEmails,
                                      StudentProfileService profiles, RateLimiter limiter,
                                      PlatformTransactionManager transactionManager) {
        this.students = students;
        this.coordinators = coordinators;
        this.tokens = tokens;
        this.mail = mail;
        this.jwt = jwt;
        this.events = events;
        this.notifier = notifier;
        this.accountEmails = accountEmails;
        this.profiles = profiles;
        this.limiter = limiter;
        TransactionTemplate t = new TransactionTemplate(transactionManager);
        t.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        this.tx = t;
    }

    // ---------------------------------------------------------------------
    // Mga sagot
    // ---------------------------------------------------------------------

    /** Sagot ng login at setup kapag naghihintay ang student (walang session) */
    public record Waiting(boolean waiting, String waitingToken, String mode, String email, String firstName,
                          boolean linkSent) {}

    /** Ang screen ng naghihintay */
    public record WaitingInfo(String mode, String email, String firstName, String coordinatorName,
                              String linkSentAt, String nextResendAt, String linkProblem, boolean sandboxNote) {}

    public record Sent(String email, boolean linkSent, String linkSentAt, String nextResendAt) {}

    /** Resulta ng link: VALID, EXPIRED, USED, CLOSED, INVALID (check) o VERIFIED, ALREADY_VERIFIED, ... (confirm) */
    public record LinkCheck(String state, String firstName, String lastInitial) {}

    public record Verified(Long studentId, String name, String state, String verifiedAt) {}

    public record ModeChange(String mode, int moved, int linksSent, int linksNotSent, int linksClosed) {}

    public record Mail(boolean configured, String limited) {}

    public record Settings(String mode, long waitingEmail, long waitingYou, Mail mail, String changedAt) {}

    public record Stale(Long id, String name, String linkSentAt, String linkProblem) {}

    // ---------------------------------------------------------------------
    // Mode
    // ---------------------------------------------------------------------

    public static String modeOf(Coordinator c) {
        return c == null ? Coordinator.VERIFY_EMAIL : c.getRegistrationVerification();
    }

    private static String stateFor(String mode) {
        return Coordinator.VERIFY_MANUAL.equals(mode) ? Student.AWAITING_APPROVAL : Student.VERIFY_EMAIL;
    }

    /**
     * Ang mode ang nasusunod: inaayos ang state ng naghihintay kapag hindi tugma (VERIFY_EMAIL ⇄ AWAITING_APPROVAL).
     * Hindi kailanman nag-aapruba at hindi nagpapadala ng link. Ang paglipat sa MANUAL ay nagsasara ng link.
     */
    public boolean syncMode(Student s) {
        if (!s.isWaitingVerification()) return false;
        String want = stateFor(modeOf(s.getCoordinator()));
        if (want.equals(s.effectiveAccountState())) return false;
        s.setAccountState(want);
        if (Student.AWAITING_APPROVAL.equals(want)) tokens.closeAll(EmailToken.STUDENT, s.getId(), EmailToken.VERIFY_SETUP);
        students.save(s);
        return true;
    }

    // ---------------------------------------------------------------------
    // Pagkatapos ng setup at sa sign in
    // ---------------------------------------------------------------------

    /** Tinatawag sa loob ng transaction ng setup: naghihintay na ang student (state, link, event, abiso) */
    public Waiting afterSetup(Student s, String ip) {
        String mode = modeOf(s.getCoordinator());
        s.setAccountState(stateFor(mode));
        s.setVerifyLinkProblem(null);
        s.setVerifyLinkProblemAt(null);
        s.bumpVerifyEpoch();
        students.save(s);
        boolean sent = false;
        if (Coordinator.VERIFY_EMAIL.equals(mode)) {
            sent = issueAndSend(s, StudentAccountEvent.VERIFY_LINK_SENT, null, null, ip);
        }
        if (s.getCoordinator() != null) {
            String name = StudentAccountService.name(s);
            String link = "/coordinator/students?account=waiting&student=" + s.getId();
            if (Coordinator.VERIFY_MANUAL.equals(mode)) {
                notifier.toCoordinator(s.getCoordinator().getId(), "account", "Waiting for your verification: " + name,
                        s.getStudentNumber() + " finished setting up their account. Verify them in Students.", link);
            }
        }
        return waiting(s, sent);
    }

    /** Ang sagot ng login/setup para sa naghihintay */
    public Waiting waiting(Student s, boolean linkSent) {
        return new Waiting(true, jwt.generateWaitingToken(s.getId(), s.getVerifyEpoch(), WAITING_TOKEN_MS),
                modeOf(s.getCoordinator()), MailService.mask(s.getEmail()), s.getFirstname(), linkSent);
    }

    /** Sa sign in (tamang sariling password): inaayos ang state ayon sa mode, at ibinibigay ang waiting token */
    @Transactional
    public Waiting atSignIn(Long studentId) {
        Student s = students.findById(studentId).orElseThrow();
        syncMode(s);
        return waiting(s, false);
    }

    /** Ang student ng waiting token; 401 kapag mali, luma, o hindi na naghihintay */
    public Student resolveWaiting(String token) {
        JwtUtil.SetupClaims c = token == null ? null : jwt.parseSetupToken(token);
        if (c == null || !JwtUtil.PURPOSE_WAITING.equals(c.purpose())) throw new ActionException(401, SESSION_ENDED);
        Student s = students.findById(c.studentId()).orElse(null);
        if (s == null || Boolean.TRUE.equals(s.getIsArchived()) || s.isDisabled() || !s.isWaitingVerification()
                || c.epoch() == null || c.epoch() != s.getVerifyEpoch()) {
            throw new ActionException(401, SESSION_ENDED);
        }
        if (s.getPasswordChangedAt() != null && c.issuedAt() != null) {
            long changed = s.getPasswordChangedAt().atZone(ZoneId.systemDefault()).toEpochSecond();
            if (c.issuedAt().getTime() / 1000 < changed) throw new ActionException(401, SESSION_ENDED);
        }
        if (!limiter.allow("waiting:" + s.getId(), MAX_WAITING_CALLS_PER_HOUR * 3, 60 * 60_000)) {
            throw new ActionException(429, "Too many tries. Wait a few minutes and try again.");
        }
        return s;
    }

    @Transactional
    public WaitingInfo info(String token) {
        Student s = resolveWaiting(token);
        syncMode(s);
        return infoOf(s);
    }

    private WaitingInfo infoOf(Student s) {
        String coordinatorName = s.getCoordinator() == null || s.getCoordinator().getUser() == null
                ? null : s.getCoordinator().getUser().getFullname();
        LocalDateTime sent = s.getVerifyLinkSentAt();
        String next = sent == null ? null : iso(sent.plus(EmailTokenService.COOLDOWN));
        return new WaitingInfo(modeOf(s.getCoordinator()), MailService.mask(s.getEmail()), s.getFirstname(),
                coordinatorName, iso(sent), next, s.getVerifyLinkProblem(), limitedFor(s.getCoordinator()));
    }

    /** "Send a new link" ng student */
    @Transactional
    public Sent resend(String token, String ip) {
        Student s = resolveWaiting(token);
        syncMode(s);
        if (!limiter.allow("waiting-send:" + s.getId(), MAX_WAITING_CALLS_PER_HOUR, 60 * 60_000)) {
            throw new ActionException(429, "Too many tries. Wait a few minutes and try again.");
        }
        if (Coordinator.VERIFY_MANUAL.equals(modeOf(s.getCoordinator()))) throw ActionException.conflict(MANUAL_NO_EMAIL);
        checkCaps(s);
        issueAndSend(s, StudentAccountEvent.VERIFY_RESENT, null, null, ip);
        return sent(s, true);
    }

    /** "Wrong email? Change it": isang-email na tuntunin; bagong link kapag Email mode */
    @Transactional
    public Sent changeEmailByStudent(String token, String rawEmail, String ip) {
        Student s = resolveWaiting(token);
        syncMode(s);
        if (!limiter.allow("waiting-send:" + s.getId(), MAX_WAITING_CALLS_PER_HOUR, 60 * 60_000)) {
            throw new ActionException(429, "Too many tries. Wait a few minutes and try again.");
        }
        String email = AccountEmailService.normalize(profiles.validEmail(rawEmail));
        String old = s.getEmail();
        if (old != null && AccountEmailService.normalize(old).equals(email)) {
            throw ActionException.bad("That's the same email. Check it, or press Send a new link.");
        }
        if (accountEmails.inUse(email, AccountEmailService.Exclude.student(s.getId()))) {
            throw ActionException.conflict(StudentSetupService.EMAIL_IN_USE);
        }
        boolean emailMode = Coordinator.VERIFY_EMAIL.equals(modeOf(s.getCoordinator()));
        if (emailMode) checkCaps(s, email);
        applyEmail(s, email);
        events.byStudent(s, StudentAccountEvent.VERIFY_EMAIL_CHANGED, MailService.mask(old) + " → " + MailService.mask(email), ip);
        if (s.getCoordinator() != null) {
            notifier.quietToCoordinator(s.getCoordinator().getId(), "account",
                    "Changed their email: " + StudentAccountService.name(s),
                    s.getStudentNumber() + " changed their email to " + MailService.mask(email)
                            + " while waiting for verification.",
                    "/coordinator/students?student=" + s.getId());
        }
        boolean sent = emailMode && issueAndSend(s, StudentAccountEvent.VERIFY_RESENT, null, null, ip);
        return sent(s, sent);
    }

    /** Bagong waiting token pagkatapos magbago ang epoch (hal. pagpalit ng email ng student) */
    public String freshToken(Student s) {
        return jwt.generateWaitingToken(s.getId(), s.getVerifyEpoch(), WAITING_TOKEN_MS);
    }

    private void applyEmail(Student s, String email) {
        s.setEmail(email);
        s.setEmailVerifiedAt(null);
        s.setVerifyLinkProblem(null);
        s.setVerifyLinkProblemAt(null);
        tokens.closeAll(EmailToken.STUDENT, s.getId(), EmailToken.VERIFY_SETUP);
        students.save(s);
    }

    private Sent sent(Student s, boolean linkSent) {
        LocalDateTime at = s.getVerifyLinkSentAt();
        return new Sent(MailService.mask(s.getEmail()), linkSent, iso(at),
                at == null ? null : iso(at.plus(EmailTokenService.COOLDOWN)));
    }

    private void checkCaps(Student s) {
        checkCaps(s, s.getEmail());
    }

    private void checkCaps(Student s, String email) {
        if (email == null || email.isBlank()) throw ActionException.conflict("No email to send the link to.");
        if (tokens.mayIssue(EmailToken.VERIFY_SETUP, EmailToken.STUDENT, s.getId(), email)) return;
        LocalDateTime last = s.getVerifyLinkSentAt();
        if (last != null && last.isAfter(LocalDateTime.now().minus(EmailTokenService.COOLDOWN))) {
            throw new ActionException(429, WAIT_A_MINUTE);
        }
        throw new ActionException(429, DAILY_LIMIT);
    }

    /**
     * Bagong link (isinasara ang luma), event, at padala pagkatapos ng commit. Kapag pumalya ang padala,
     * itinatala ang NOT_SENT sa sariling transaction. false = walang naipadala (walang email o naabot ang hangganan).
     */
    boolean issueAndSend(Student s, String eventType, Coordinator by, String bulkId, String ip) {
        String email = s.getEmail();
        if (email == null || email.isBlank()) return false;
        if (!tokens.mayIssue(EmailToken.VERIFY_SETUP, EmailToken.STUDENT, s.getId(), email)) return false;
        String raw = tokens.issue(EmailToken.VERIFY_SETUP, EmailToken.STUDENT, s.getId(), email, LINK_VALID);
        LocalDateTime now = LocalDateTime.now();
        s.setVerifyLinkSentAt(now);
        s.setVerifyLinkProblem(null);
        s.setVerifyLinkProblemAt(null);
        students.save(s);
        String detail = "To " + MailService.mask(email);
        if (by != null) events.byCoordinator(s, eventType, by, detail, bulkId);
        else events.byStudent(s, eventType, detail, ip);
        Long id = s.getId();
        String url = mail.webUrl("/verify-account?token=" + raw);
        mail.sendTracked(email, MailTemplates.verifyAccount(CollegeNames.of(s.getCoordinator()), s.getFirstname(), url))
                .thenAccept(ok -> { if (!Boolean.TRUE.equals(ok)) recordNotSent(id, now); });
        return true;
    }

    /** Hindi naipadala ang link na ginawa noong {@code sentAt}: NOT_SENT (kung wala pang mas bagong link) */
    public void recordNotSent(Long studentId, LocalDateTime sentAt) {
        try {
            tx.executeWithoutResult(st -> students.findById(studentId).ifPresent(s -> markNotSent(s, sentAt)));
        } catch (RuntimeException e) {
            log.warn("Couldn't record an unsent verification link for student {}", studentId, e);
        }
    }

    /** false kapag may mas bagong link na o hindi na naghihintay */
    boolean markNotSent(Student s, LocalDateTime sentAt) {
        if (s.getVerifyLinkSentAt() != null && sentAt != null && s.getVerifyLinkSentAt().isAfter(sentAt)) return false;
        if (!s.isWaitingVerification()) return false;
        s.setVerifyLinkProblem(Student.LINK_NOT_SENT);
        s.setVerifyLinkProblemAt(LocalDateTime.now());
        students.save(s);
        events.byCoordinator(s, StudentAccountEvent.VERIFY_LINK_FAILED, null, "To " + MailService.mask(s.getEmail()), null);
        return true;
    }

    // ---------------------------------------------------------------------
    // Ang link (walang login; kahit anong device)
    // ---------------------------------------------------------------------

    /** Tinitingnan lang (hindi ginagamit ang link): ligtas sa mga link scanner */
    @Transactional(readOnly = true)
    public LinkCheck check(String raw) {
        EmailTokenService.Lookup l = tokens.find(raw, EmailToken.VERIFY_SETUP);
        Student s = l.token() == null ? null : students.findById(l.token().getSubjectId()).orElse(null);
        String state = linkState(l, s);
        if (!"VALID".equals(state)) return new LinkCheck(state, null, null);
        String last = s.getLastname() == null || s.getLastname().isBlank() ? "" : s.getLastname().trim().substring(0, 1) + ".";
        return new LinkCheck(state, s.getFirstname(), last);
    }

    private String linkState(EmailTokenService.Lookup l, Student s) {
        if (l.state() == EmailTokenService.State.INVALID || s == null) return "INVALID";
        if (s.isRegistered() && s.getVerifiedAt() != null) return "ALREADY_VERIFIED";
        if (l.state() == EmailTokenService.State.USED) return "CLOSED";
        if (Boolean.TRUE.equals(s.getIsArchived()) || s.isDisabled() || !Student.VERIFY_EMAIL.equals(s.effectiveAccountState())
                || Coordinator.VERIFY_MANUAL.equals(modeOf(s.getCoordinator()))
                || s.getEmail() == null || !AccountEmailService.normalize(s.getEmail()).equals(l.token().getEmail())) {
            return "CLOSED";
        }
        if (l.state() == EmailTokenService.State.EXPIRED) return "EXPIRED";
        return "VALID";
    }

    /** "Verify my account": REGISTERED, at napatunayan ang email (ang link ang patunay) */
    @Transactional
    public String confirm(String raw) {
        EmailTokenService.Lookup l = tokens.find(raw, EmailToken.VERIFY_SETUP);
        Student s = l.token() == null ? null : students.findById(l.token().getSubjectId()).orElse(null);
        String state = linkState(l, s);
        if (!"VALID".equals(state)) return state;
        tokens.markUsed(l.token());
        LocalDateTime now = LocalDateTime.now();
        s.setAccountState(Student.REGISTERED);
        s.setVerifiedAt(now);
        s.setVerifiedBy(null);
        s.setVerificationMethod(Student.METHOD_EMAIL);
        s.setEmailVerifiedAt(now);
        s.setVerifyLinkProblem(null);
        s.setVerifyLinkProblemAt(null);
        if (s.getRegisteredAt() == null) s.setRegisteredAt(now);
        s.bumpVerifyEpoch();
        students.save(s);
        events.byStudent(s, StudentAccountEvent.EMAIL_VERIFIED, "Email " + MailService.mask(s.getEmail()), null);
        return "VERIFIED";
    }

    /** "This isn't me": isinasara ang link, at sinasabihan ang coordinator; naghihintay pa rin ang student */
    @Transactional
    public String notMe(String raw) {
        EmailTokenService.Lookup l = tokens.find(raw, EmailToken.VERIFY_SETUP);
        Student s = l.token() == null ? null : students.findById(l.token().getSubjectId()).orElse(null);
        String state = linkState(l, s);
        if (!"VALID".equals(state) && !"EXPIRED".equals(state)) return state;
        tokens.markUsed(l.token());
        s.setVerifyLinkProblem(Student.LINK_NOT_ME);
        s.setVerifyLinkProblemAt(LocalDateTime.now());
        students.save(s);
        events.byStudent(s, StudentAccountEvent.VERIFY_NOT_ME, "Email " + MailService.mask(s.getEmail()), null);
        if (s.getCoordinator() != null) {
            notifier.toCoordinator(s.getCoordinator().getId(), "account",
                    "Check this email: " + StudentAccountService.name(s),
                    "Someone said the email of " + StudentAccountService.name(s) + " isn't theirs. "
                            + "Check the email or verify them yourself.",
                    "/coordinator/students?student=" + s.getId());
        }
        return "REPORTED";
    }

    // ---------------------------------------------------------------------
    // Coordinator
    // ---------------------------------------------------------------------

    private Student owned(Coordinator c, Long id) {
        Student s = id == null ? null : students.findById(id).orElse(null);
        if (s == null) throw new ActionException(404, "Student not found.");
        if (s.getCoordinator() == null || !s.getCoordinator().getId().equals(c.getId())) {
            throw ActionException.forbidden("Not your student.");
        }
        return s;
    }

    private static void mustBeWaiting(Student s) {
        if (Boolean.TRUE.equals(s.getIsArchived())) throw ActionException.conflict("Restore the student first.");
        if (s.isDisabled()) throw ActionException.conflict("Enable the student first.");
        if (s.isWaitingVerification()) return;
        if (s.isRegistered() && !s.hasTemporaryPassword()) throw ActionException.conflict(ALREADY_VERIFIED);
        throw ActionException.conflict(NOT_SET_UP);
    }

    /**
     * "Verify" ng coordinator (sa parehong mode). Hindi kinukumpirma ang email; isinasara ang link (Q4).
     */
    public Verified verify(Coordinator c, Long id, String bulkId) {
        Student s = owned(c, id);
        mustBeWaiting(s);
        LocalDateTime now = LocalDateTime.now();
        tokens.closeAll(EmailToken.STUDENT, s.getId(), EmailToken.VERIFY_SETUP);
        s.setAccountState(Student.REGISTERED);
        s.setVerifiedAt(now);
        s.setVerifiedBy(c.getUser() == null ? null : c.getUser().getId());
        s.setVerificationMethod(Student.METHOD_MANUAL);
        if (s.getRegisteredAt() == null) s.setRegisteredAt(now);
        s.bumpVerifyEpoch();
        students.save(s);
        events.byCoordinator(s, StudentAccountEvent.VERIFIED_MANUALLY, c, null, bulkId);
        return new Verified(s.getId(), StudentAccountService.name(s), Student.REGISTERED, iso(now));
    }

    /** "Resend link" ng coordinator (Email mode lang) */
    public Sent resendByCoordinator(Coordinator c, Long id, String bulkId) {
        Student s = owned(c, id);
        if (Boolean.TRUE.equals(s.getIsArchived())) throw ActionException.conflict("Restore the student first.");
        if (s.isDisabled()) throw ActionException.conflict("Enable the student first.");
        syncMode(s);
        if (Coordinator.VERIFY_MANUAL.equals(modeOf(c))) {
            throw ActionException.conflict("You verify students yourself, so no email is sent. Switch in Settings to use email links.");
        }
        if (!Student.VERIFY_EMAIL.equals(s.effectiveAccountState())) throw ActionException.conflict("Not waiting for email verification.");
        if (s.getEmail() == null || s.getEmail().isBlank()) throw ActionException.conflict("No email.");
        if (!tokens.mayIssue(EmailToken.VERIFY_SETUP, EmailToken.STUDENT, s.getId(), s.getEmail())) {
            LocalDateTime last = s.getVerifyLinkSentAt();
            if (last != null && last.isAfter(LocalDateTime.now().minus(EmailTokenService.COOLDOWN))) {
                throw new ActionException(429, "Wait a minute before sending again.");
            }
            throw new ActionException(429, "Limit reached for this email today.");
        }
        issueAndSend(s, StudentAccountEvent.VERIFY_RESENT, c, bulkId, null);
        return sent(s, true);
    }

    /** "Change email" ng coordinator para sa naghihintay (isang-email na tuntunin; bagong link kapag pinili) */
    public Sent changeEmailByCoordinator(Coordinator c, Long id, String rawEmail, boolean sendLink) {
        Student s = owned(c, id);
        mustBeWaiting(s);
        syncMode(s);
        String email = AccountEmailService.normalize(profiles.validEmail(rawEmail));
        String old = s.getEmail();
        if (old != null && AccountEmailService.normalize(old).equals(email)) {
            throw ActionException.bad("That's the same email.");
        }
        if (accountEmails.inUse(email, AccountEmailService.Exclude.student(s.getId()))) {
            throw ActionException.conflict(AccountEmailService.IN_USE);
        }
        applyEmail(s, email);
        s.bumpVerifyEpoch();
        students.save(s);
        events.byCoordinator(s, StudentAccountEvent.VERIFY_EMAIL_CHANGED, c,
                MailService.mask(old) + " → " + MailService.mask(email), null);
        boolean sent = sendLink && Coordinator.VERIFY_EMAIL.equals(modeOf(c))
                && issueAndSend(s, StudentAccountEvent.VERIFY_RESENT, c, null, null);
        return sent(s, sent);
    }

    /**
     * Paglipat ng setting. Hindi kailanman nag-aapruba: ang naghihintay ay lumilipat sa katugmang state.
     * Sa MANUAL: isinasara ang mga link. Sa EMAIL: opsyonal na padala (may hangganan; binibilang ang hindi naipadala).
     */
    @Transactional
    public ModeChange changeMode(Coordinator c0, String rawMode, boolean sendLinks) {
        String mode = rawMode == null ? "" : rawMode.trim().toUpperCase(Locale.ROOT);
        if (!Coordinator.VERIFY_EMAIL.equals(mode) && !Coordinator.VERIFY_MANUAL.equals(mode)) {
            throw ActionException.bad("Choose Verify by email or I verify my students.");
        }
        Coordinator c = coordinators.findById(c0.getId()).orElseThrow();
        boolean changed = !mode.equals(c.getRegistrationVerification());
        if (changed) {
            c.setRegistrationVerification(mode);
            c.setRegistrationVerificationChangedAt(LocalDateTime.now());
            coordinators.save(c);
        }
        int moved = 0, sent = 0, notSent = 0, closed = 0;
        String from = Coordinator.VERIFY_MANUAL.equals(mode) ? Student.VERIFY_EMAIL : Student.AWAITING_APPROVAL;
        for (Student s : waitingOf(c.getId(), from)) {
            s.setAccountState(stateFor(mode));
            students.save(s);
            moved++;
            if (Coordinator.VERIFY_MANUAL.equals(mode)) {
                tokens.closeAll(EmailToken.STUDENT, s.getId(), EmailToken.VERIFY_SETUP);
                closed++;
                events.byCoordinator(s, StudentAccountEvent.VERIFY_MODE_SWITCHED, c, "Now waits for you", null);
            } else {
                events.byCoordinator(s, StudentAccountEvent.VERIFY_MODE_SWITCHED, c, "Now waits for an email link", null);
                if (sendLinks) {
                    if (issueAndSend(s, StudentAccountEvent.VERIFY_LINK_SENT, c, null, null)) sent++;
                    else notSent++;
                }
            }
        }
        return new ModeChange(mode, moved, sent, notSent, closed);
    }

    private List<Student> waitingOf(Long coordinatorId, String state) {
        return em.createQuery("SELECT s FROM Student s WHERE s.coordinator.id = :c AND s.accountState = :st "
                        + "AND (s.isArchived IS NULL OR s.isArchived = false) ORDER BY s.lastname, s.firstname", Student.class)
                .setParameter("c", coordinatorId).setParameter("st", state).getResultList();
    }

    /** Ilan ang naghihintay sa bawat state (lahat ng semester, hindi naka-archive at hindi naka-disable) */
    public long countWaiting(Long coordinatorId, String state) {
        return em.createQuery("SELECT COUNT(s) FROM Student s WHERE s.coordinator.id = :c AND s.accountState = :st "
                        + "AND (s.isArchived IS NULL OR s.isArchived = false) AND s.disabledAt IS NULL", Long.class)
                .setParameter("c", coordinatorId).setParameter("st", state).getSingleResult();
    }

    @Transactional(readOnly = true)
    public Settings settings(Coordinator c0) {
        Coordinator c = coordinators.findById(c0.getId()).orElseThrow();
        String mode = modeOf(c);
        // Ang mode ang nasusunod: ang bilang ay ayon sa mode (ang hindi tugma ay aayusin sa susunod na basa)
        long all = countWaiting(c.getId(), Student.VERIFY_EMAIL) + countWaiting(c.getId(), Student.AWAITING_APPROVAL);
        boolean manual = Coordinator.VERIFY_MANUAL.equals(mode);
        return new Settings(mode, manual ? 0 : all, manual ? all : 0, mailStatus(c),
                iso(c.getRegistrationVerificationChangedAt()));
    }

    public Mail mailStatus(Coordinator c) {
        MailService.Delivery d = mail.limited();
        String limited = d == MailService.Delivery.YES || recentFailures(c) ? "YES" : d.name();
        return new Mail(mail.configured(), limited);
    }

    /** Limitado ang padala para sa coordinator na ito (env, "log" na provider, o may pumalyang padala sa 24 oras) */
    public boolean limitedFor(Coordinator c) {
        return "YES".equals(mailStatus(c).limited());
    }

    private boolean recentFailures(Coordinator c) {
        if (c == null) return false;
        Long n = em.createQuery("SELECT COUNT(s) FROM Student s WHERE s.coordinator.id = :c "
                        + "AND s.verifyLinkProblem = :p AND s.verifyLinkProblemAt > :since", Long.class)
                .setParameter("c", c.getId()).setParameter("p", Student.LINK_NOT_SENT)
                .setParameter("since", LocalDateTime.now().minusHours(24)).getSingleResult();
        return n > 0;
    }

    /**
     * Para sa To do (Email mode lang): naipadala ang link mahigit 1 araw na ang nakalipas, hindi naipadala, o
     * "This isn't me". Pinakaluma muna.
     */
    public List<Stale> stale(Coordinator c, int limit) {
        if (Coordinator.VERIFY_MANUAL.equals(modeOf(c))) return List.of();
        List<Student> list = em.createQuery("SELECT s FROM Student s WHERE s.coordinator.id = :c AND s.accountState = :st "
                        + "AND (s.isArchived IS NULL OR s.isArchived = false) AND s.disabledAt IS NULL "
                        + "AND (s.verifyLinkProblem IS NOT NULL OR s.verifyLinkSentAt IS NULL OR s.verifyLinkSentAt < :before) "
                        + "ORDER BY s.verifyLinkSentAt, s.lastname", Student.class)
                .setParameter("c", c.getId()).setParameter("st", Student.VERIFY_EMAIL)
                .setParameter("before", LocalDateTime.now().minus(STALE_AFTER))
                .setMaxResults(limit).getResultList();
        List<Stale> out = new ArrayList<>();
        for (Student s : list) {
            out.add(new Stale(s.getId(), StudentAccountService.name(s), iso(s.getVerifyLinkSentAt()), s.getVerifyLinkProblem()));
        }
        return out;
    }

    public long staleCount(Coordinator c) {
        if (Coordinator.VERIFY_MANUAL.equals(modeOf(c))) return 0;
        return em.createQuery("SELECT COUNT(s) FROM Student s WHERE s.coordinator.id = :c AND s.accountState = :st "
                        + "AND (s.isArchived IS NULL OR s.isArchived = false) AND s.disabledAt IS NULL "
                        + "AND (s.verifyLinkProblem IS NOT NULL OR s.verifyLinkSentAt IS NULL OR s.verifyLinkSentAt < :before)", Long.class)
                .setParameter("c", c.getId()).setParameter("st", Student.VERIFY_EMAIL)
                .setParameter("before", LocalDateTime.now().minus(STALE_AFTER)).getSingleResult();
    }

    static String iso(LocalDateTime t) {
        return t == null ? null : t.withNano(0).toString();
    }
}

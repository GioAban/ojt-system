package com.iodev.practicum.service;

import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.mail.MailTemplates;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.EmailToken;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.repository.EmailTokenRepository;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Verification ng email ng nagparehistro: pagpapadala ng link, pagbukas nito (dito awtomatikong nagagawa ang
 * account, o napupunta sa Pending kapag naka-on ang "Also require my approval"), resend, at paglilinis.
 */
@Service
public class RegistrationEmailService {

    private static final Logger log = LoggerFactory.getLogger(RegistrationEmailService.class);

    public static final Duration LINK_VALID_FOR = Duration.ofHours(24);
    /** Binubura ang hindi na-verify na registration pagkalipas nito */
    public static final Duration UNVERIFIED_KEPT_FOR = Duration.ofDays(7);
    private static final Duration TOKENS_KEPT_FOR = Duration.ofDays(30);

    private static final String REGISTRATIONS_TAB = "/coordinator/students?tab=registrations";

    @Autowired private EmailTokenService tokens;
    @Autowired private EmailTokenRepository tokenRepository;
    @Autowired private MailService mail;
    @Autowired private StudentRegistrationRepository registrations;
    @Autowired private RegistrationService registrationService;
    @Autowired private CoordinatorNotifier notifier;
    @Autowired private com.iodev.practicum.repository.StudentManagementRepository students;

    /**
     * created = nagawa ang account; awaiting_approval = hinihintay ang coordinator; taken = verified ang email pero
     * may kapareho nang Student ID o email (titingnan ng coordinator); already_verified; replaced = may mas bagong link;
     * expired; invalid; manual = ang coordinator na ang nagve-verify (hindi na gumagana ang link).
     */
    public record VerifyResult(String result, String firstName, String college) {}

    /**
     * Nagpapadala ng link kapag hindi lampas sa hangganan (cooldown at 5 kada 24 oras kada address at kada
     * registration). Ibinabalik kung naipadala; ang tumatawag ang magpapasya kung ano ang sasabihin.
     */
    public boolean sendVerification(StudentRegistration r) {
        if (r == null || !StudentRegistration.EMAIL_PENDING.equals(r.getStatus())) return false;
        // Mano-mano ang pag-verify ng coordinator: walang email na ipinapadala
        if (manual(r)) return false;
        if (!tokens.mayIssue(EmailToken.VERIFY_REGISTRATION, EmailToken.REGISTRATION, r.getId(), r.getEmail())) {
            log.info("Verification email skipped (limit reached) for {}", MailService.mask(r.getEmail()));
            return false;
        }
        String raw = tokens.issue(EmailToken.VERIFY_REGISTRATION, EmailToken.REGISTRATION, r.getId(),
                r.getEmail(), LINK_VALID_FOR);
        mail.send(r.getEmail(), MailTemplates.verifyEmail(RegistrationService.collegeOf(r.getCoordinator()),
                r.getFirstname(), mail.webUrl("/verify-email?token=" + raw)));
        return true;
    }

    /** Resend gamit ang email. Walang sinasabi kung may registration o wala. */
    @Transactional
    public void resendByEmail(String email) {
        registrations.findUnverifiedByEmail(email).stream().findFirst().ifPresent(this::sendVerification);
    }

    /** Resend mula sa nag-expire na link. Walang sinasabi kung may nangyari. */
    @Transactional
    public void resendByToken(String raw) {
        EmailTokenService.Lookup l = tokens.find(raw, EmailToken.VERIFY_REGISTRATION);
        if (l.token() == null) return;
        registrations.findById(l.token().getSubjectId()).ifPresent(this::sendVerification);
    }

    @Transactional
    public VerifyResult verify(String raw) {
        EmailTokenService.Lookup l = tokens.find(raw, EmailToken.VERIFY_REGISTRATION);
        if (l.state() == EmailTokenService.State.INVALID) return result("invalid", null);

        StudentRegistration r = registrations.findForUpdate(l.token().getSubjectId()).orElse(null);
        if (r == null) return result("invalid", null); // nabura na (hal. lampas 7 araw)

        boolean waiting = StudentRegistration.EMAIL_PENDING.equals(r.getStatus());
        // Lumipat ang coordinator sa mano-manong pag-verify: hindi na tinatapos ng link
        if (waiting && manual(r)) return result("manual", r);
        if (l.state() == EmailTokenService.State.EXPIRED && waiting) return result("expired", r);
        if (l.state() != EmailTokenService.State.VALID || !waiting) {
            if (l.state() == EmailTokenService.State.VALID) tokens.markUsed(l.token());
            return afterTheFact(r);
        }

        tokens.markUsed(l.token());
        return completeEmailVerification(r, true, false);
    }

    /** Mano-mano ang paraan ng coordinator ng registration na ito */
    static boolean manual(StudentRegistration r) {
        return r.getCoordinator() != null && r.getCoordinator().isManualVerification();
    }

    /**
     * Sagot ng mano-manong verify ng coordinator. emailTo/firstName/college ay para sa "Your account is ready"
     * na email na ipinapadala ng controller pagkatapos ng commit (kapag result = created).
     */
    public static final String EMAIL_MODE = "Your registrations use email verification: students verify with the link. "
            + "You can switch to manual verification in Settings.";
    public static final String MANUAL_MODE = "You verify registrations yourself, so no email link is sent. "
            + "You can switch to email verification in Settings.";

    /** Sagot ng pagpalit ng paraan: ilan ang naghihintay, ilan ang napadalhan ng link, ilan ang hindi */
    public record ModeChange(String mode, int waiting, int linksSent, int linksNotSent) {}

    /**
     * Pinapalitan ang paraan ng pag-verify. Ang naghihintay ay sumusunod sa bagong paraan: sa MANUAL, isinasara ang mga
     * bukas na link; sa EMAIL, pinapadalhan sila ng link kapag sendLinks (may hangganan pa rin kada address).
     * Ang petsa ng pagpalit ay nagbibigay ng bagong 7 araw bago burahin ang hindi na-verify.
     */
    @Transactional
    public ModeChange changeMode(Coordinator c, String mode, boolean sendLinks) {
        String next = Coordinator.VERIFY_MANUAL.equalsIgnoreCase(mode) ? Coordinator.VERIFY_MANUAL
                : Coordinator.VERIFY_EMAIL.equalsIgnoreCase(mode) ? Coordinator.VERIFY_EMAIL : null;
        if (next == null) throw ActionException.bad("Verification must be EMAIL or MANUAL.");
        java.util.List<StudentRegistration> waiting = registrations.findWaitingFor(c.getId());
        if (next.equals(c.getRegistrationVerification())) return new ModeChange(next, waiting.size(), 0, 0);
        c.setRegistrationVerification(next);
        c.setRegistrationVerificationChangedAt(LocalDateTime.now());
        int sent = 0, notSent = 0;
        for (StudentRegistration r : waiting) {
            if (next.equals(Coordinator.VERIFY_MANUAL)) {
                tokens.closeAll(EmailToken.REGISTRATION, r.getId(), EmailToken.VERIFY_REGISTRATION);
            } else if (sendLinks) {
                if (sendVerification(r)) sent++; else notSent++;
            }
        }
        log.info("Coordinator {} registration verification changed to {} ({} waiting)", c.getId(), next, waiting.size());
        return new ModeChange(next, waiting.size(), sent, notSent);
    }

    public record ManualResult(String result, Long registrationId, String emailTo, String firstName, String college) {}

    /**
     * Mano-manong pag-verify ng email ng coordinator (hindi dumating ang link: sandbox, spam, mali ang address).
     * Parehong katapusan ng pag-click sa link (completeEmailVerification); itinatala kung sino at kailan.
     * 404 kapag hindi kanya, 409 kapag tapos na o ginagamit na ang email.
     */
    @Transactional
    public ManualResult verifyManually(Long registrationId, Coordinator coordinator) {
        StudentRegistration r = registrationId == null ? null : registrations.findForUpdate(registrationId).orElse(null);
        if (r == null || coordinator == null || !r.getCoordinator().getId().equals(coordinator.getId())) {
            throw new ActionException(404, "Registration not found.");
        }
        // Iisang paraan lang: kapag email ang napili, ang student ang nagve-verify gamit ang link
        if (!r.getCoordinator().isManualVerification()) {
            throw ActionException.conflict(EMAIL_MODE);
        }
        if (!StudentRegistration.EMAIL_PENDING.equals(r.getStatus())) {
            throw ActionException.conflict("This registration was already handled.");
        }
        // Sinusuri ulit ngayon mismo: baka may gumamit na ng email mula nang mag-register
        if (registrationService.emailTaken(r.getEmail(), r.getId())) {
            throw ActionException.conflict(AccountEmailService.IN_USE);
        }
        Long by = coordinator.getUser() == null ? null : coordinator.getUser().getId();
        r.setManuallyVerifiedAt(LocalDateTime.now());
        r.setManuallyVerifiedBy(by);
        log.info("Registration {} ({}) email verified manually by user {}", r.getId(), MailService.mask(r.getEmail()), by);

        // Ang coordinator mismo ang tumingin, kaya hindi na kailangan ang hiwalay na approval
        VerifyResult v = completeEmailVerification(r, false, true);
        String college = RegistrationService.collegeOf(r.getCoordinator());
        return new ManualResult(v.result(), r.getId(), r.getEmail(), r.getFirstname(),
                college == null ? MailTemplates.DEFAULT_COLLEGE : college);
    }

    /**
     * Ang nangyayari kapag napatunayan ang email (link man o coordinator): sarado ang lahat ng link, verified ang
     * email, tapos Pending (kapag "Also require my approval") o awtomatikong nagagawa ang account.
     * Ang r ay naka-lock (findForUpdate) at EMAIL_PENDING. notifyCoordinator = false kapag ang coordinator mismo
     * ang gumawa (walang saysay na abisuhan siya). skipApproval = true kapag ang coordinator ang nag-verify
     * (siya na mismo ang tumingin, kaya walang "Also require my approval" na hakbang).
     */
    VerifyResult completeEmailVerification(StudentRegistration r, boolean notifyCoordinator, boolean skipApproval) {
        tokens.closeAll(EmailToken.REGISTRATION, r.getId(), EmailToken.VERIFY_REGISTRATION);
        r.setEmailVerifiedAt(LocalDateTime.now());
        String name = r.getLastname() + ", " + r.getFirstname();
        Long coordinatorId = r.getCoordinator().getId();

        // Batch 14: may record na kaparehong Student ID. Awtomatikong iuugnay LAMANG kapag ang student mismo ang
        // nagpatunay ng email (link o Google; hindi ang mano-manong pag-verify ng coordinator), kapareho ito ng
        // email na naka-record, at walang "Also require my approval". Sa ibang kaso: ang coordinator ang magkukumpirma.
        if (r.getLinkStudentId() != null) {
            com.iodev.practicum.model.Student record = students.findById(r.getLinkStudentId()).orElse(null);
            boolean strong = RegistrationService.strongMatch(record, r);
            r.setLinkMatch(strong ? StudentRegistration.MATCH_STRONG : StudentRegistration.MATCH_WEAK);
            boolean auto = strong && !skipApproval && (r.getLink() == null || !r.getLink().isRequireApproval());
            if (!auto) {
                r.setStatus(StudentRegistration.PENDING);
                registrations.save(r);
                if (notifyCoordinator) {
                    notifier.toCoordinator(coordinatorId, "registration", "Check this registration: " + name,
                            r.getStudentNumber() + " registered with the Student ID of a record you added. "
                                    + "Compare them, then verify and link, or reject.", REGISTRATIONS_TAB);
                }
                return result("awaiting_approval", r);
            }
            try {
                registrationService.createAccount(r);
            } catch (ActionException e) {
                r.setStatus(StudentRegistration.PENDING);
                registrations.save(r);
                if (notifyCoordinator) {
                    notifier.toCoordinator(coordinatorId, "registration", "Check this registration: " + name,
                            r.getStudentNumber() + " verified their email, but it couldn't be linked to your record. "
                                    + "Check it or reject the registration.", REGISTRATIONS_TAB);
                }
                return result("taken", r);
            }
            if (notifyCoordinator) {
                notifier.quietToCoordinator(coordinatorId, "registration", "Student registered: " + name,
                        r.getStudentNumber() + " verified their email and was linked to the record you added.",
                        REGISTRATIONS_TAB);
            }
            return result("created", r);
        }

        if (!skipApproval && r.getLink() != null && r.getLink().isRequireApproval()) {
            r.setStatus(StudentRegistration.PENDING);
            registrations.save(r);
            if (notifyCoordinator) {
                notifier.toCoordinator(coordinatorId, "registration", "Waiting for your approval: " + name,
                        r.getStudentNumber() + " verified their email and is waiting for you to approve their account.",
                        REGISTRATIONS_TAB);
            }
            return result("awaiting_approval", r);
        }

        try {
            registrationService.createAccount(r);
        } catch (ActionException e) {
            // Ang unang nag-verify ang nananalo; ito ay titingnan ng coordinator (ayusin o i-reject)
            r.setStatus(StudentRegistration.PENDING);
            registrations.save(r);
            if (notifyCoordinator) {
                notifier.toCoordinator(coordinatorId, "registration", "Check this registration: " + name,
                        r.getStudentNumber() + " verified their email, but the Student ID or email is already used. "
                                + "Fix it or reject the registration.", REGISTRATIONS_TAB);
            }
            return result("taken", r);
        }
        if (notifyCoordinator) {
            notifier.quietToCoordinator(coordinatorId, "registration", "New student registered: " + name,
                    r.getStudentNumber() + " verified their email and their account was created.", REGISTRATIONS_TAB);
        }
        return result("created", r);
    }

    /**
     * Registration gamit ang Google: verified na ng Google ang email, kaya walang link at walang mano-manong
     * pag-verify (anuman ang paraan ng coordinator). Sumusunod pa rin sa "Also require my approval" ng link.
     * Ang r ay bagong save na EMAIL_PENDING. Sagot: created, awaiting_approval, o taken.
     */
    public String completeGoogleRegistration(StudentRegistration r) {
        return completeEmailVerification(r, true, false).result();
    }

    /** Ang sagot kapag nagamit na ang link o tapos na ang registration */
    private VerifyResult afterTheFact(StudentRegistration r) {
        return switch (r.getStatus()) {
            case StudentRegistration.VERIFIED -> result("already_verified", r);
            case StudentRegistration.PENDING -> result("awaiting_approval", r);
            case StudentRegistration.EMAIL_PENDING -> result("replaced", r);
            default -> result("invalid", null);
        };
    }

    private static VerifyResult result(String result, StudentRegistration r) {
        if (r == null) return new VerifyResult(result, null, null);
        String college = RegistrationService.collegeOf(r.getCoordinator());
        return new VerifyResult(result, r.getFirstname(), college == null ? MailTemplates.DEFAULT_COLLEGE : college);
    }

    /** Bawat oras: binubura ang hindi na-verify na lampas 7 araw, at ang lumang email token (lampas 30 araw) */
    @Scheduled(initialDelay = 5 * 60_000, fixedDelay = 60 * 60_000)
    @Transactional
    public void cleanup() {
        LocalDateTime now = LocalDateTime.now();
        int regs = registrations.deleteUnverifiedBefore(now.minus(UNVERIFIED_KEPT_FOR));
        int old = tokenRepository.deleteCreatedBefore(now.minus(TOKENS_KEPT_FOR));
        if (regs > 0 || old > 0) {
            log.info("Cleanup: removed {} unverified registration(s) and {} old email link(s)", regs, old);
        }
    }
}

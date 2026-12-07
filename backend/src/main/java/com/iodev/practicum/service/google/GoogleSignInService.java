package com.iodev.practicum.service.google;

import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentNotification;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.StudentNotificationRepository;
import com.iodev.practicum.service.CoordinatorNotifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;

/**
 * "Sign in with Google" ng student. Hindi kailanman gumagawa ng account.
 * 1) Student na naka-link sa sub na ito. 2) Kung wala: student na may parehong email (verified ng Google) at
 * wala pang naka-link na Google: iuugnay (ang Google ang nagpatunay na kanya ang email; kapareho ng epekto
 * ng "Forgot password"). Ang may ibang naka-link na Google ay hindi kailanman papalitan.
 * 3) Kung wala pa ring student: "No account" (Batch 16: ang coordinator ang gumagawa ng account).
 * Coordinator, staff at director: hindi kasama (password lang sila).
 */
@Service
public class GoogleSignInService {

    private static final Logger log = LoggerFactory.getLogger(GoogleSignInService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    public static final String NO_ACCOUNT_MESSAGE =
            "No account uses this Google email. Sign in with your Student ID and the temporary password from your coordinator.";
    public static final String MISMATCH_MESSAGE =
            "This Google account isn't linked to your OJT account. Sign in with your email and password.";
    public static final String INACTIVE_MESSAGE =
            "Your account is no longer active. If you think this is a mistake, contact your coordinator.";

    private final StudentManagementRepository students;
    private final StudentNotificationRepository studentNotifications;
    private final CoordinatorNotifier notifier;
    private final PasswordEncoder passwordEncoder;

    public GoogleSignInService(StudentManagementRepository students,
                               StudentNotificationRepository studentNotifications, CoordinatorNotifier notifier,
                               PasswordEncoder passwordEncoder) {
        this.students = students;
        this.studentNotifications = studentNotifications;
        this.notifier = notifier;
        this.passwordEncoder = passwordEncoder;
    }

    /** Ang student na puwedeng mag-login; ibinabato ang GoogleAuthException sa ibang kaso */
    @Transactional
    public Student signIn(GoogleIdentity id) {
        Student s = students.findByGoogleSub(id.sub()).orElse(null);
        // Batch 14: ang Not registered ay hindi makaka-login (kahit may naiwang Google link)
        if (s != null && !s.isRegistered() && !Student.IMPORTED.equals(s.effectiveAccountState()) && !s.isWaitingVerification()) {
            s = null;
        }
        if (s != null) {
            checkActive(s);
            return s;
        }

        // Batch 14: ang may account lang ang iniuugnay ayon sa email; ang Not registered na may parehong email ay
        // dadaan sa registration at sa pag-link (hindi ito ina-activate dito, at hindi sinasabing may record)
        // Batch 16: ayon sa email LAMANG kapag napatunayang sa student ang email (hindi itinype lang ng coordinator o
        // sa setup); kung hindi, puwedeng makapasok ang may-ari ng maling email na itinype
        List<Student> byEmail = students.findByEmail(id.email()).stream()
                .filter(x -> x.isRegistered() || Student.IMPORTED.equals(x.effectiveAccountState()) || x.isWaitingVerification())
                .toList();
        if (!byEmail.isEmpty()) {
            Student match = byEmail.get(0);
            checkActive(match);
            if (match.getEmailVerifiedAt() == null) {
                log.info("Google sign-in rejected: email not confirmed");
                throw new GoogleAuthException(404, GoogleAuthException.NO_ACCOUNT, NO_ACCOUNT_MESSAGE);
            }
            if (match.getGoogleSub() != null && !match.getGoogleSub().isBlank()) {
                log.info("Google sign-in rejected: other Google account linked");
                throw new GoogleAuthException(409, GoogleAuthException.MISMATCH, MISMATCH_MESSAGE);
            }
            link(match, id.sub());
            return match;
        }

        // Batch 16: wala nang Google registration; walang account = walang account
        throw new GoogleAuthException(404, GoogleAuthException.NO_ACCOUNT, NO_ACCOUNT_MESSAGE);
    }

    public static final String SETUP_FIRST = "Sign in with your Student ID and temporary password first.";
    /** Batch 22: naghihintay ng verification (hindi kailanman nagbubukas ng session ang Google dito) */
    public static final String VERIFY_FIRST = "Finish verifying your account first. Sign in with your Student ID and password.";
    public static final String COORDINATOR_FIRST = "Your coordinator hasn't verified your account yet.";

    private static void checkActive(Student s) {
        if (!Boolean.TRUE.equals(s.getIsArchived())) {
            // Batch 16: naka-disable, o pansamantalang password pa (kailangan munang tapusin ang setup)
            if (s.isDisabled()) {
                throw new GoogleAuthException(403, GoogleAuthException.BLOCKED,
                        com.iodev.practicum.controller.StudentAuthController.DISABLED);
            }
            if (s.hasTemporaryPassword()) {
                throw new GoogleAuthException(403, GoogleAuthException.BLOCKED, SETUP_FIRST);
            }
            if (s.isWaitingVerification()) {
                boolean manual = com.iodev.practicum.service.StudentVerificationService.modeOf(s.getCoordinator())
                        .equals(com.iodev.practicum.model.Coordinator.VERIFY_MANUAL);
                throw new GoogleAuthException(403, GoogleAuthException.BLOCKED, manual ? COORDINATOR_FIRST : VERIFY_FIRST);
            }
            return;
        }
        if (s.getAccessRevokedAt() != null) {
            String reason = s.getAccessRevokeReason() == null ? "" : " Reason: " + s.getAccessRevokeReason();
            throw new GoogleAuthException(403, GoogleAuthException.BLOCKED,
                    "Your coordinator removed your access to the OJT System." + reason
                            + " If you think this is a mistake, contact your coordinator.");
        }
        throw new GoogleAuthException(403, GoogleAuthException.BLOCKED, INACTIVE_MESSAGE);
    }

    /**
     * Unang Google sign-in ng dati nang account. Kapag pansamantalang password pa (gawa ng coordinator), hindi na
     * ito gagana: random na hash ang ipinapalit (walang tutugma), at puwedeng mag-set ng sariling password mamaya.
     */
    private void link(Student s, String sub) {
        s.setGoogleSub(sub);
        s.setGoogleLinkedAt(LocalDateTime.now());
        if (Boolean.TRUE.equals(s.getMustChangePassword())) {
            s.setPassword(unusablePasswordHash(passwordEncoder));
            s.setTemporaryPassword(null);
            s.setMustChangePassword(false);
            s.setPasswordLogin(false);
        }
        students.save(s);
        log.info("Google sign-in linked to student {}", s.getId());

        try {
            studentNotifications.save(new StudentNotification(s.getId(), "google_linked",
                    "You signed in with Google",
                    "You can now sign in with Google. If this wasn't you, contact your coordinator right away."));
        } catch (RuntimeException e) {
            log.warn("Couldn't save the student notification", e);
        }
        if (s.getCoordinator() != null) {
            notifier.quietToCoordinator(s.getCoordinator().getId(), "registration",
                    "Google sign-in linked: " + s.getLastname() + ", " + s.getFirstname(),
                    s.getStudentNumber() + " now signs in with Google (same email as their account).",
                    "/coordinator/students");
        }
    }

    /** BCrypt ng 32 random na byte na hindi ipinapakita kahit kanino: walang password na tutugma rito */
    public static String unusablePasswordHash(PasswordEncoder encoder) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return encoder.encode(Base64.getEncoder().encodeToString(bytes));
    }
}

package com.iodev.practicum.service.google;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.StudentNotificationRepository;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import com.iodev.practicum.service.CoordinatorNotifier;
import com.iodev.practicum.service.RegistrationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Sign in with Google: ayon sa sub; iniuugnay ang parehong email kapag walang naka-link; hindi pinapalitan ang
 * ibang naka-link; walang account = "Register first"; parehong mensahe ng naghihintay/na-reject/na-revoke.
 */
class GoogleSignInServiceTest {

    private final List<Student> all = new ArrayList<>();
    private StudentRegistrationRepository registrations;
    private StudentNotificationRepository notifications;
    private CoordinatorNotifier notifier;
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private GoogleSignInService service;

    @BeforeEach
    void setUp() {
        StudentManagementRepository students = mock(StudentManagementRepository.class);
        when(students.findByGoogleSub(anyString())).thenAnswer(inv -> all.stream()
                .filter(s -> inv.getArgument(0).equals(s.getGoogleSub())).findFirst());
        when(students.findByEmail(anyString())).thenAnswer(inv -> all.stream()
                .filter(s -> s.getEmail().equalsIgnoreCase(inv.getArgument(0))).toList());
        when(students.save(any())).thenAnswer(inv -> inv.getArgument(0));
        registrations = mock(StudentRegistrationRepository.class);
        when(registrations.findFirstByGoogleSubOrderByIdDesc(anyString())).thenReturn(Optional.empty());
        notifications = mock(StudentNotificationRepository.class);
        notifier = mock(CoordinatorNotifier.class);
        service = new GoogleSignInService(students, registrations, notifications, notifier, encoder);
    }

    private Student student(long id, String email, String sub) {
        Coordinator c = new Coordinator();
        c.setId(3L);
        Student s = new Student();
        s.setId(id);
        s.setCoordinator(c);
        s.setEmail(email);
        s.setGoogleSub(sub);
        s.setFirstname("Juan");
        s.setLastname("Cruz");
        s.setStudentNumber("23-0001");
        s.setIsArchived(false);
        s.setMustChangePassword(false);
        s.setPassword(encoder.encode("my-own-password"));
        // Batch 16: napatunayan ang email (kailangan para iugnay ang Google ayon sa email)
        s.setEmailVerifiedAt(java.time.LocalDateTime.now().minusDays(1));
        all.add(s);
        return s;
    }

    private static GoogleIdentity id(String sub, String email) {
        return new GoogleIdentity(sub, email, true, "Juan", "Cruz", "n");
    }

    private GoogleAuthException fails(int status, String code, GoogleIdentity id) {
        GoogleAuthException e = assertThrows(GoogleAuthException.class, () -> service.signIn(id));
        assertEquals(status, e.getStatus());
        assertEquals(code, e.getCode());
        return e;
    }

    @Test
    void linkedStudentSignsInBySubEvenIfEmailChanged() {
        Student s = student(1, "old@gmail.com", "sub-1");
        assertSame(s, service.signIn(id("sub-1", "new@gmail.com")));
        verifyNoInteractions(notifier);
    }

    @Test
    void sameVerifiedEmailLinksThePasswordAccount() {
        Student s = student(1, "juan@gmail.com", null);
        String hashBefore = s.getPassword();
        assertSame(s, service.signIn(id("sub-9", "juan@gmail.com")));
        assertEquals("sub-9", s.getGoogleSub());
        assertNotNull(s.getGoogleLinkedAt());
        assertEquals(hashBefore, s.getPassword(), "own password still works");
        assertTrue(s.isPasswordLogin());
        verify(notifications).save(any());
        verify(notifier).quietToCoordinator(eq(3L), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void temporaryPasswordMustFinishSetupBeforeGoogle() {
        // Batch 16: ang may pansamantalang password ay dadaan muna sa setup (walang pag-link, walang pagbabago)
        Student s = student(1, "juan@gmail.com", null);
        s.setPassword(encoder.encode("Temp1234"));
        s.setMustChangePassword(true);
        GoogleAuthException e = fails(403, GoogleAuthException.BLOCKED, id("sub-9", "juan@gmail.com"));
        assertEquals(GoogleSignInService.SETUP_FIRST, e.getMessage());
        assertNull(s.getGoogleSub());
        assertTrue(encoder.matches("Temp1234", s.getPassword()));
    }

    @Test
    void unconfirmedEmailIsNeverLinked() {
        Student s = student(1, "juan@gmail.com", null);
        s.setEmailVerifiedAt(null);
        fails(404, GoogleAuthException.NO_ACCOUNT, id("sub-9", "juan@gmail.com"));
        assertNull(s.getGoogleSub());
    }

    @Test
    void otherLinkedGoogleAccountIsNeverReplaced() {
        Student s = student(1, "juan@gmail.com", "sub-original");
        GoogleAuthException e = fails(409, GoogleAuthException.MISMATCH, id("sub-recycled", "juan@gmail.com"));
        assertEquals(GoogleSignInService.MISMATCH_MESSAGE, e.getMessage());
        assertEquals("sub-original", s.getGoogleSub());
    }

    @Test
    void unknownGoogleAccountMustRegisterFirst() {
        GoogleAuthException e = fails(404, GoogleAuthException.NO_ACCOUNT, id("sub-x", "nobody@gmail.com"));
        assertEquals(GoogleSignInService.NO_ACCOUNT_MESSAGE, e.getMessage());
        assertTrue(all.isEmpty(), "never creates an account");
    }

    @Test
    void pendingOrRejectedGoogleRegistrationGetsTheLoginMessage() {
        StudentRegistration r = new StudentRegistration();
        r.setStatus(StudentRegistration.PENDING);
        when(registrations.findFirstByGoogleSubOrderByIdDesc("sub-p")).thenReturn(Optional.of(r));
        GoogleAuthException e = fails(403, GoogleAuthException.BLOCKED, id("sub-p", "p@gmail.com"));
        assertEquals(RegistrationService.loginMessage(r), e.getMessage());

        r.setStatus(StudentRegistration.REJECTED);
        r.setRejectReason("Not in my class");
        e = fails(403, GoogleAuthException.BLOCKED, id("sub-p", "p@gmail.com"));
        assertTrue(e.getMessage().contains("Not in my class"));
    }

    @Test
    void revokedAndArchivedAccountsCannotSignIn() {
        Student revoked = student(1, "r@gmail.com", "sub-r");
        revoked.setIsArchived(true);
        revoked.setAccessRevokedAt(LocalDateTime.now());
        assertTrue(fails(403, GoogleAuthException.BLOCKED, id("sub-r", "r@gmail.com")).getMessage()
                .contains("removed your access"));

        Student archived = student(2, "a@gmail.com", null);
        archived.setIsArchived(true);
        fails(403, GoogleAuthException.BLOCKED, id("sub-a", "a@gmail.com"));
        assertNull(archived.getGoogleSub(), "archived accounts are not linked");
    }

    @Test
    void unusableHashMatchesNothing() {
        String hash = GoogleSignInService.unusablePasswordHash(encoder);
        assertFalse(encoder.matches("", hash));
        assertFalse(encoder.matches("password", hash));
        assertNotEquals(hash, GoogleSignInService.unusablePasswordHash(encoder));
    }
}

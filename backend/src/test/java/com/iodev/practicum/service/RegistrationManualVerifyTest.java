package com.iodev.practicum.service;

import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.EmailToken;
import com.iodev.practicum.model.EnrollmentLink;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.model.User;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mano-manong verify ng coordinator: parehong katapusan ng pag-click sa link, sinusuri ulit ang email,
 * at itinatala kung sino at kailan.
 */
class RegistrationManualVerifyTest {

    private final Map<Long, StudentRegistration> rows = new HashMap<>();
    private EmailTokenService tokens;
    private RegistrationService registrationService;
    private CoordinatorNotifier notifier;
    private RegistrationEmailService service;
    private Coordinator owner;
    /** Coordinator na email link ang paraan (para sa paghahambing) */
    private Coordinator emailOwner;

    @BeforeEach
    void setUp() {
        User user = new User();
        user.setId(77L);
        owner = new Coordinator();
        owner.setId(1L);
        owner.setUser(user);
        owner.setRegistrationVerification(Coordinator.VERIFY_MANUAL);
        emailOwner = new Coordinator();
        emailOwner.setId(3L);
        emailOwner.setUser(new User());

        StudentRegistrationRepository registrations = mock(StudentRegistrationRepository.class);
        when(registrations.findForUpdate(anyLong())).thenAnswer(inv -> Optional.ofNullable(rows.get((Long) inv.getArgument(0))));
        when(registrations.save(any())).thenAnswer(inv -> inv.getArgument(0));

        tokens = mock(EmailTokenService.class);
        registrationService = mock(RegistrationService.class);
        when(registrationService.emailTaken(anyString(), any())).thenReturn(false);
        when(registrationService.createAccount(any())).thenAnswer(inv -> {
            StudentRegistration r = inv.getArgument(0);
            r.setStatus(StudentRegistration.VERIFIED);
            r.setStudentId(500L + r.getId());
            return new Student();
        });
        notifier = mock(CoordinatorNotifier.class);

        service = new RegistrationEmailService();
        ReflectionTestUtils.setField(service, "tokens", tokens);
        ReflectionTestUtils.setField(service, "registrations", registrations);
        ReflectionTestUtils.setField(service, "registrationService", registrationService);
        ReflectionTestUtils.setField(service, "notifier", notifier);
        ReflectionTestUtils.setField(service, "mail", mock(MailService.class));
    }

    private StudentRegistration pending(long id, boolean requireApproval) {
        return pending(id, requireApproval, owner);
    }

    private StudentRegistration pending(long id, boolean requireApproval, Coordinator coordinator) {
        StudentRegistration r = new StudentRegistration();
        ReflectionTestUtils.setField(r, "id", id);
        r.setCoordinator(coordinator);
        r.setStatus(StudentRegistration.EMAIL_PENDING);
        r.setStudentNumber("23-000" + id);
        r.setLastname("Cruz");
        r.setFirstname("Juan");
        r.setEmail("juan" + id + "@gmail.com");
        EnrollmentLink link = new EnrollmentLink();
        link.setRequireApproval(requireApproval);
        r.setLink(link);
        rows.put(id, r);
        return r;
    }

    /** Ang link na binuksan ng student (valid, para sa registration na ito) */
    private void validLinkFor(long id) {
        EmailToken t = mock(EmailToken.class);
        when(t.getSubjectId()).thenReturn(id);
        when(tokens.find(eq("raw-" + id), anyString()))
                .thenReturn(new EmailTokenService.Lookup(EmailTokenService.State.VALID, t));
    }

    @Test
    void manualVerifyEndsLikeTheEmailLinkWhenAccountIsCreatedAutomatically() {
        StudentRegistration byLink = pending(1L, false, emailOwner);
        StudentRegistration byHand = pending(2L, false);
        validLinkFor(1L);

        assertEquals("created", service.verify("raw-1").result());
        RegistrationEmailService.ManualResult m = service.verifyManually(2L, owner);
        assertEquals("created", m.result());

        assertEquals(byLink.getStatus(), byHand.getStatus());
        assertEquals(StudentRegistration.VERIFIED, byHand.getStatus());
        assertNotNull(byLink.getEmailVerifiedAt());
        assertNotNull(byHand.getEmailVerifiedAt());
        assertNotNull(byHand.getStudentId());
        // Sarado ang lahat ng link sa parehong paraan
        verify(tokens).closeAll(EmailToken.REGISTRATION, 1L, EmailToken.VERIFY_REGISTRATION);
        verify(tokens).closeAll(EmailToken.REGISTRATION, 2L, EmailToken.VERIFY_REGISTRATION);
        // Ang link lang ang nag-aabiso sa coordinator (siya mismo ang gumawa ng mano-mano)
        verify(notifier, times(1)).quietToCoordinator(anyLong(), anyString(), anyString(), anyString(), anyString());
        // Para sa "account ready" na email
        assertEquals("juan2@gmail.com", m.emailTo());
        assertEquals("Juan", m.firstName());
    }

    @Test
    void manualModeSkipsTheExtraApprovalStep() {
        // Sa email link: "Also require my approval" -> Needs approval
        StudentRegistration byLink = pending(1L, true, emailOwner);
        validLinkFor(1L);
        assertEquals("awaiting_approval", service.verify("raw-1").result());
        assertEquals(StudentRegistration.PENDING, byLink.getStatus());

        // Mano-mano: ang coordinator na mismo ang tumingin, kaya nagagawa agad ang account
        StudentRegistration byHand = pending(2L, true);
        assertEquals("created", service.verifyManually(2L, owner).result());
        assertEquals(StudentRegistration.VERIFIED, byHand.getStatus());
        assertNotNull(byHand.getEmailVerifiedAt());
        verify(registrationService, times(1)).createAccount(any());
    }

    @Test
    void recordsWhoVerifiedManuallyAndWhen() {
        StudentRegistration r = pending(3L, false);
        service.verifyManually(3L, owner);
        assertEquals(77L, r.getManuallyVerifiedBy());
        assertNotNull(r.getManuallyVerifiedAt());
    }

    @Test
    void emailInUseAtConfirmTimeIs409AndChangesNothing() {
        StudentRegistration r = pending(4L, false);
        when(registrationService.emailTaken("juan4@gmail.com", 4L)).thenReturn(true);

        ActionException e = assertThrows(ActionException.class, () -> service.verifyManually(4L, owner));
        assertEquals(409, e.getStatus());
        assertEquals("This email is already in use.", e.getMessage());
        assertEquals(StudentRegistration.EMAIL_PENDING, r.getStatus());
        assertNull(r.getEmailVerifiedAt());
        assertNull(r.getManuallyVerifiedAt());
        verify(tokens, never()).closeAll(anyString(), anyLong(), anyString());
    }

    @Test
    void alreadyHandledIs409() {
        StudentRegistration r = pending(5L, false);
        r.setStatus(StudentRegistration.VERIFIED);
        assertEquals(409, assertThrows(ActionException.class, () -> service.verifyManually(5L, owner)).getStatus());
    }

    @Test
    void anotherCoordinatorsRegistrationIsNotFound() {
        pending(6L, false);
        Coordinator other = new Coordinator();
        other.setId(2L);
        other.setUser(new User());
        assertEquals(404, assertThrows(ActionException.class, () -> service.verifyManually(6L, other)).getStatus());
        assertEquals(404, assertThrows(ActionException.class, () -> service.verifyManually(999L, owner)).getStatus());
    }
}

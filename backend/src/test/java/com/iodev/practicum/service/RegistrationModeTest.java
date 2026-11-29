package com.iodev.practicum.service;

import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.EmailToken;
import com.iodev.practicum.model.EnrollmentLink;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.model.User;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Iisang paraan ng pag-verify bawat coordinator: EMAIL (link) o MANUAL (coordinator). Ang kabilang daan ay sarado
 * sa server, at ang naghihintay ay sumusunod sa bagong paraan kapag pinalitan.
 */
class RegistrationModeTest {

    private final Map<Long, StudentRegistration> rows = new HashMap<>();
    private EmailTokenService tokens;
    private MailService mail;
    private RegistrationService registrationService;
    private RegistrationEmailService service;
    private Coordinator coordinator;

    @BeforeEach
    void setUp() {
        User user = new User();
        user.setId(9L);
        coordinator = new Coordinator();
        coordinator.setId(1L);
        coordinator.setUser(user);

        StudentRegistrationRepository registrations = mock(StudentRegistrationRepository.class);
        when(registrations.findForUpdate(anyLong())).thenAnswer(inv -> Optional.ofNullable(rows.get((Long) inv.getArgument(0))));
        when(registrations.findById(anyLong())).thenAnswer(inv -> Optional.ofNullable(rows.get((Long) inv.getArgument(0))));
        when(registrations.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(registrations.findWaitingFor(anyLong())).thenAnswer(inv -> new ArrayList<>(rows.values().stream()
                .filter(r -> StudentRegistration.EMAIL_PENDING.equals(r.getStatus())).toList()));

        tokens = mock(EmailTokenService.class);
        when(tokens.mayIssue(anyString(), anyString(), anyLong(), anyString())).thenReturn(true);
        when(tokens.issue(anyString(), anyString(), anyLong(), anyString(), any())).thenReturn("raw");
        mail = mock(MailService.class);
        when(mail.webUrl(anyString())).thenAnswer(inv -> "https://x" + inv.getArgument(0));
        registrationService = mock(RegistrationService.class);

        service = new RegistrationEmailService();
        ReflectionTestUtils.setField(service, "tokens", tokens);
        ReflectionTestUtils.setField(service, "registrations", registrations);
        ReflectionTestUtils.setField(service, "registrationService", registrationService);
        ReflectionTestUtils.setField(service, "notifier", mock(CoordinatorNotifier.class));
        ReflectionTestUtils.setField(service, "mail", mail);
    }

    private StudentRegistration waiting(long id) {
        StudentRegistration r = new StudentRegistration();
        ReflectionTestUtils.setField(r, "id", id);
        r.setCoordinator(coordinator);
        r.setStatus(StudentRegistration.EMAIL_PENDING);
        r.setStudentNumber("23-00" + id);
        r.setLastname("Cruz");
        r.setFirstname("Juan");
        r.setEmail("juan" + id + "@gmail.com");
        r.setLink(new EnrollmentLink());
        rows.put(id, r);
        return r;
    }

    @Test
    void defaultModeIsEmail() {
        assertEquals(Coordinator.VERIFY_EMAIL, new Coordinator().getRegistrationVerification());
        assertFalse(new Coordinator().isManualVerification());
    }

    @Test
    void manualVerifyIsRefusedInEmailMode() {
        StudentRegistration r = waiting(1L);
        ActionException e = assertThrows(ActionException.class, () -> service.verifyManually(1L, coordinator));
        assertEquals(409, e.getStatus());
        assertEquals(RegistrationEmailService.EMAIL_MODE, e.getMessage());
        assertEquals(StudentRegistration.EMAIL_PENDING, r.getStatus());
    }

    @Test
    void noVerificationEmailIsSentInManualMode() {
        coordinator.setRegistrationVerification(Coordinator.VERIFY_MANUAL);
        StudentRegistration r = waiting(2L);
        assertFalse(service.sendVerification(r));
        verify(tokens, never()).issue(anyString(), anyString(), anyLong(), anyString(), any());
        verifyNoInteractions(mail);
    }

    @Test
    void anOldLinkDoesNothingInManualMode() {
        coordinator.setRegistrationVerification(Coordinator.VERIFY_MANUAL);
        StudentRegistration r = waiting(3L);
        EmailToken t = mock(EmailToken.class);
        when(t.getSubjectId()).thenReturn(3L);
        when(tokens.find(eq("old"), anyString())).thenReturn(new EmailTokenService.Lookup(EmailTokenService.State.VALID, t));

        assertEquals("manual", service.verify("old").result());
        assertEquals(StudentRegistration.EMAIL_PENDING, r.getStatus());
        assertNull(r.getEmailVerifiedAt());
        verify(registrationService, never()).createAccount(any());
    }

    @Test
    void switchingToManualClosesOpenLinksAndStartsTheClock() {
        waiting(4L);
        waiting(5L);
        RegistrationEmailService.ModeChange m = service.changeMode(coordinator, "MANUAL", true);
        assertEquals("MANUAL", m.mode());
        assertEquals(2, m.waiting());
        assertTrue(coordinator.isManualVerification());
        assertNotNull(coordinator.getRegistrationVerificationChangedAt());
        verify(tokens).closeAll(EmailToken.REGISTRATION, 4L, EmailToken.VERIFY_REGISTRATION);
        verify(tokens).closeAll(EmailToken.REGISTRATION, 5L, EmailToken.VERIFY_REGISTRATION);
        verifyNoInteractions(mail);
    }

    @Test
    void switchingBackToEmailSendsLinksWhenAsked() {
        coordinator.setRegistrationVerification(Coordinator.VERIFY_MANUAL);
        waiting(6L);
        waiting(7L);
        when(tokens.mayIssue(anyString(), anyString(), eq(7L), anyString())).thenReturn(false); // lampas sa hangganan

        RegistrationEmailService.ModeChange m = service.changeMode(coordinator, "EMAIL", true);
        assertEquals("EMAIL", m.mode());
        assertEquals(1, m.linksSent());
        assertEquals(1, m.linksNotSent());
        verify(mail, times(1)).send(eq("juan6@gmail.com"), any());
    }

    @Test
    void switchingBackToEmailWithoutLinksSendsNothing() {
        coordinator.setRegistrationVerification(Coordinator.VERIFY_MANUAL);
        waiting(8L);
        RegistrationEmailService.ModeChange m = service.changeMode(coordinator, "EMAIL", false);
        assertEquals(0, m.linksSent());
        verify(mail, never()).send(anyString(), any());
    }

    @Test
    void unknownModeIsRefused() {
        assertEquals(400, assertThrows(ActionException.class, () -> service.changeMode(coordinator, "SMS", true)).getStatus());
    }

    @Test
    void loginMessageFollowsTheMode() {
        StudentRegistration r = waiting(9L);
        assertEquals(RegistrationService.VERIFY_EMAIL_FIRST, RegistrationService.loginMessage(r));
        coordinator.setRegistrationVerification(Coordinator.VERIFY_MANUAL);
        assertEquals(RegistrationService.WAITING_FOR_COORDINATOR, RegistrationService.loginMessage(r));
    }

    @Test
    void waitingRowsInManualModeCanBeVerifiedByTheCoordinator() {
        coordinator.setRegistrationVerification(Coordinator.VERIFY_MANUAL);
        when(registrationService.createAccount(any())).thenAnswer(inv -> {
            StudentRegistration r = inv.getArgument(0);
            r.setStatus(StudentRegistration.VERIFIED);
            return null;
        });
        List<StudentRegistration> list = List.of(waiting(10L), waiting(11L));
        for (StudentRegistration r : list) assertEquals("created", service.verifyManually(r.getId(), coordinator).result());
        assertTrue(list.stream().allMatch(r -> StudentRegistration.VERIFIED.equals(r.getStatus())));
    }
}

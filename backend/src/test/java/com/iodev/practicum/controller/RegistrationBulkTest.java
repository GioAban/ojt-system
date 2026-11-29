package com.iodev.practicum.controller;

import com.iodev.practicum.dto.RegistrationDtos.BulkIds;
import com.iodev.practicum.dto.RegistrationDtos.BulkItem;
import com.iodev.practicum.dto.RegistrationDtos.BulkResult;
import com.iodev.practicum.dto.RegistrationDtos.ManualVerifyResult;
import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.EmailTokenRepository;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.RegistrationEmailService;
import com.iodev.practicum.service.RegistrationEmailService.ManualResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Bulk na mano-manong verify: bawat id ay may sagot, at ang pumalyang email ay hindi nagbabalik sa verify. */
class RegistrationBulkTest {

    private static final String EMAIL = "coord@ucu.edu.ph";

    private final Authentication auth = new UsernamePasswordAuthenticationToken(EMAIL, null, List.of());
    private RegistrationEmailService emails;
    private MailService mail;
    private RegistrationController controller;
    private Coordinator owner;

    @BeforeEach
    void setUp() {
        owner = new Coordinator();
        owner.setId(1L);
        CoordinatorRepository coordinators = mock(CoordinatorRepository.class);
        when(coordinators.findByUserEmail(EMAIL)).thenReturn(Optional.of(owner));

        StudentRegistrationRepository registrations = mock(StudentRegistrationRepository.class);
        when(registrations.findById(any())).thenAnswer(inv -> {
            long id = inv.getArgument(0);
            if (id > 3) return Optional.empty();
            StudentRegistration r = new StudentRegistration();
            ReflectionTestUtils.setField(r, "id", id);
            r.setCoordinator(owner);
            r.setLastname("Student" + id);
            r.setFirstname("Juan");
            r.setStatus(id == 1 ? StudentRegistration.VERIFIED : StudentRegistration.EMAIL_PENDING);
            return Optional.of(r);
        });

        emails = mock(RegistrationEmailService.class);
        when(emails.verifyManually(eq(1L), any())).thenReturn(new ManualResult("created", 1L, "a@gmail.com", "Juan", "CITE"));
        when(emails.verifyManually(eq(2L), any())).thenThrow(ActionException.conflict("This email is already in use."));
        when(emails.verifyManually(eq(3L), any())).thenReturn(new ManualResult("awaiting_approval", 3L, "c@gmail.com", "Juan", "CITE"));
        when(emails.verifyManually(eq(9L), any())).thenThrow(new ActionException(404, "Registration not found."));

        mail = mock(MailService.class);
        when(mail.webUrl(anyString())).thenReturn("http://localhost/login");
        // Pumapalya ang provider
        when(mail.sendTracked(anyString(), any())).thenReturn(CompletableFuture.completedFuture(false));

        controller = new RegistrationController();
        ReflectionTestUtils.setField(controller, "coordinatorRepository", coordinators);
        ReflectionTestUtils.setField(controller, "registrations", registrations);
        ReflectionTestUtils.setField(controller, "registrationEmails", emails);
        ReflectionTestUtils.setField(controller, "mail", mail);
        ReflectionTestUtils.setField(controller, "tokenRepository", mock(EmailTokenRepository.class));
    }

    @Test
    void everyIdGetsAResultAndNothingIsSilentlySkipped() {
        ResponseEntity<?> res = controller.bulkVerifyEmail(new BulkIds(Arrays.asList(1L, 2L, 3L, 9L, 1L, null)), auth);
        BulkResult b = (BulkResult) res.getBody();

        assertEquals(4, b.results().size()); // walang null, walang ulit
        assertEquals(2, b.done());
        assertEquals(2, b.skipped());

        BulkItem created = b.results().get(0);
        assertTrue(created.ok());
        assertEquals(StudentRegistration.VERIFIED, created.status());
        assertEquals(Boolean.FALSE, created.emailSent()); // hindi naipadala, pero verified pa rin

        BulkItem taken = b.results().get(1);
        assertFalse(taken.ok());
        assertEquals("This email is already in use.", taken.reason());
        assertEquals("Student2, Juan", taken.name());

        BulkItem approval = b.results().get(2);
        assertTrue(approval.ok());
        assertEquals(StudentRegistration.PENDING, approval.status());
        assertNull(approval.emailSent()); // walang "account ready" habang hinihintay ang approval

        BulkItem missing = b.results().get(3);
        assertFalse(missing.ok());
        assertEquals("Registration not found.", missing.reason());
        assertNull(missing.name());

        assertEquals(1, b.emailsNotSent());
    }

    @Test
    void singleVerifyStillSucceedsWhenTheEmailCannotBeSent() {
        ResponseEntity<?> res = controller.verifyEmail(1L, auth);
        assertEquals(200, res.getStatusCode().value());
        ManualVerifyResult m = (ManualVerifyResult) res.getBody();
        assertEquals("created", m.result());
        assertEquals(Boolean.FALSE, m.emailSent());
        assertTrue(m.message().contains("couldn't send"));
    }

    @Test
    void emailInUseIs409() {
        ResponseEntity<?> res = controller.verifyEmail(2L, auth);
        assertEquals(409, res.getStatusCode().value());
        assertEquals("This email is already in use.", res.getBody());
    }

    @Test
    void searchTextIsSafe() {
        assertNull(RegistrationController.like("   "));
        assertEquals("%dela cruz%", RegistrationController.like("  Dela   CRUZ "));
        assertEquals("%ab%", RegistrationController.like("a%_b"));
    }
}

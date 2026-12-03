package com.iodev.practicum.controller;

import com.iodev.practicum.dto.AuthResponse;
import com.iodev.practicum.dto.RegistrationDtos.GoogleStartRequest;
import com.iodev.practicum.dto.RegistrationDtos.RegisterRequest;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.EnrollmentLink;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentRegistration;
import com.iodev.practicum.repository.EnrollmentLinkRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.service.CoordinatorNotifier;
import com.iodev.practicum.service.EmailTokenService;
import com.iodev.practicum.service.PrivacySettings;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.RegistrationEmailService;
import com.iodev.practicum.service.RegistrationService;
import com.iodev.practicum.service.StudentProfileService;
import com.iodev.practicum.service.google.FakeGoogle;
import com.iodev.practicum.service.google.GoogleAuthException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Registration gamit ang Google (EnrollmentController): ticket mula sa /google, walang password, ang email ay
 * galing sa ticket (hindi mababago ng browser), isang beses lang ang ticket, account agad o approval, at 409
 * kapag may account na ang email.
 */
class GoogleRegistrationTest {

    private EnrollmentController controller;
    private FakeGoogle google;
    private EnrollmentLink link;
    private final List<StudentRegistration> saved = new ArrayList<>();
    private StudentManagementRepository students;
    private RegistrationService registrationService;
    private RegistrationEmailService registrationEmails;
    private HttpServletRequest http;
    private String result = "created";

    @BeforeEach
    void setUp() {
        google = new FakeGoogle().person("juan", "sub-1", "juan@gmail.com", true);
        Coordinator coordinator = new Coordinator();
        coordinator.setId(3L);
        Semester semester = new Semester();
        ReflectionTestUtils.setField(semester, "id", 11L);
        link = new EnrollmentLink();
        ReflectionTestUtils.setField(link, "id", 5L);
        link.setCoordinator(coordinator);
        link.setSemester(semester);
        link.setToken("link-token");
        link.setOpen(true);

        EnrollmentLinkRepository links = mock(EnrollmentLinkRepository.class);
        when(links.findByToken(anyString())).thenAnswer(inv -> "link-token".equals(inv.getArgument(0))
                ? Optional.of(link) : Optional.empty());
        StudentRegistrationRepository registrations = mock(StudentRegistrationRepository.class);
        when(registrations.save(any())).thenAnswer(inv -> {
            StudentRegistration r = inv.getArgument(0);
            if (!saved.contains(r)) saved.add(r);
            return r;
        });
        when(registrations.findUnverifiedByEmail(anyString())).thenReturn(List.of());

        registrationService = mock(RegistrationService.class);
        when(registrationService.name(anyString(), anyString())).thenAnswer(inv -> inv.getArgument(0));
        when(registrationService.year(anyString())).thenAnswer(inv -> inv.getArgument(0));
        when(registrationService.gender(anyString())).thenAnswer(inv -> inv.getArgument(0));
        when(registrationService.passwordProblem(any(), any(), any())).thenReturn("Password must be at least 8 characters.");

        StudentProfileService profiles = mock(StudentProfileService.class);
        when(profiles.validNumber(anyString())).thenAnswer(inv -> inv.getArgument(0));
        when(profiles.validEmail(anyString())).thenAnswer(inv -> inv.getArgument(0));

        students = mock(StudentManagementRepository.class);
        Student created = new Student();
        created.setId(77L);
        created.setEmail("juan@gmail.com");
        created.setFirstname("Juan");
        created.setLastname("Dela Cruz");
        when(students.findById(77L)).thenReturn(Optional.of(created));

        registrationEmails = mock(RegistrationEmailService.class);
        when(registrationEmails.completeGoogleRegistration(any())).thenAnswer(inv -> {
            StudentRegistration r = inv.getArgument(0);
            if ("created".equals(result)) {
                r.setStatus(StudentRegistration.VERIFIED);
                r.setStudentId(77L);
            } else {
                r.setStatus(StudentRegistration.PENDING);
            }
            return result;
        });
        JwtUtil jwt = mock(JwtUtil.class);
        when(jwt.generateToken(anyString())).thenReturn("jwt");
        PrivacySettings privacy = mock(PrivacySettings.class);
        when(privacy.getNoticeVersion()).thenReturn("2026-11");

        controller = new EnrollmentController();
        ReflectionTestUtils.setField(controller, "links", links);
        ReflectionTestUtils.setField(controller, "registrations", registrations);
        ReflectionTestUtils.setField(controller, "registrationService", registrationService);
        ReflectionTestUtils.setField(controller, "profiles", profiles);
        ReflectionTestUtils.setField(controller, "passwordEncoder", new BCryptPasswordEncoder(4));
        ReflectionTestUtils.setField(controller, "privacySettings", privacy);
        ReflectionTestUtils.setField(controller, "registrationEmails", registrationEmails);
        ReflectionTestUtils.setField(controller, "emailTokens", mock(EmailTokenService.class));
        ReflectionTestUtils.setField(controller, "notifier", mock(CoordinatorNotifier.class));
        ReflectionTestUtils.setField(controller, "googleAuth", google.service(true));
        ReflectionTestUtils.setField(controller, "students", students);
        ReflectionTestUtils.setField(controller, "limiter", new RateLimiter());
        ReflectionTestUtils.setField(controller, "jwtUtil", jwt);

        http = mock(HttpServletRequest.class);
        when(http.getRemoteAddr()).thenReturn("10.0.0.1");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> body(ResponseEntity<?> res) {
        return (Map<String, Object>) res.getBody();
    }

    private String ticket() {
        ResponseEntity<?> res = controller.google(new GoogleStartRequest("link-token", "juan", google.nonce()), http);
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        assertEquals("juan@gmail.com", body(res).get("email"));
        assertEquals("Juan", body(res).get("firstname"));
        return (String) body(res).get("ticket");
    }

    private RegisterRequest form(String ticket, String email) {
        return new RegisterRequest("link-token", "23-0001", "Dela Cruz", "Juan", null, "4th Year", "Male",
                email, null, null, true, null, ticket);
    }

    @Test
    void createdAccountIsSignedInAtOnceWithoutPassword() {
        ResponseEntity<?> res = controller.register(form(ticket(), null), http);
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        assertEquals("created", body(res).get("state"));
        assertEquals("jwt", ((AuthResponse) body(res).get("auth")).getToken());

        StudentRegistration r = saved.get(0);
        assertTrue(r.isGoogle());
        assertEquals("sub-1", r.getGoogleSub());
        assertNotNull(r.getPasswordHash());
        verify(registrationService, never()).passwordProblem(any(), any(), any());
        verify(registrationEmails, never()).sendVerification(any());
    }

    @Test
    void approvalLinkWaitsForTheCoordinator() {
        result = "awaiting_approval";
        ResponseEntity<?> res = controller.register(form(ticket(), null), http);
        assertEquals("approval", body(res).get("state"));
        assertNull(body(res).get("auth"));
    }

    @Test
    void emailFromTheBrowserIsIgnored() {
        controller.register(form(ticket(), "attacker@evil.com"), http);
        assertEquals("juan@gmail.com", saved.get(0).getEmail());
    }

    @Test
    void ticketCanBeUsedOnlyOnce() {
        String t = ticket();
        controller.register(form(t, null), http);
        ResponseEntity<?> again = controller.register(form(t, null), http);
        assertEquals(400, again.getStatusCode().value());
        assertEquals(GoogleAuthException.TICKET_USED, body(again).get("code"));
        assertEquals(1, saved.size());
    }

    @Test
    void expiredTicketAsksToTapAgain() {
        String t = ticket();
        google.only().orElseThrow().setExpiresAt(java.time.LocalDateTime.now().minusMinutes(1));
        ResponseEntity<?> res = controller.register(form(t, null), http);
        assertEquals(400, res.getStatusCode().value());
        assertEquals(GoogleAuthException.TICKET_EXPIRED, body(res).get("code"));
        assertTrue(saved.isEmpty());
    }

    @Test
    void emailAlreadyUsedByAStudentOffersGoogleSignIn() {
        when(students.emailExists("juan@gmail.com")).thenReturn(true);
        // Batch 14: ang student na may account (may email = Registered)
        Student existing = new Student();
        existing.setId(5L);
        existing.setEmail("juan@gmail.com");
        when(students.findByEmail("juan@gmail.com")).thenReturn(java.util.List.of(existing));
        ResponseEntity<?> res = controller.google(new GoogleStartRequest("link-token", "juan", google.nonce()), http);
        assertEquals(409, res.getStatusCode().value());
        assertEquals("This email is already in use.", body(res).get("message"));
        assertEquals(true, body(res).get("signInWithGoogle"));
    }

    @Test
    void emailTakenByStaffOrPendingIsPlain409() {
        when(registrationService.emailTaken(eq("juan@gmail.com"), any())).thenReturn(true);
        ResponseEntity<?> res = controller.google(new GoogleStartRequest("link-token", "juan", google.nonce()), http);
        assertEquals(409, res.getStatusCode().value());
        assertEquals(false, body(res).get("signInWithGoogle"));
    }

    @Test
    void emailTakenAfterTheTicketStillBlocksAndKeepsTheTicket() {
        String t = ticket();
        when(registrationService.emailTaken(eq("juan@gmail.com"), any())).thenReturn(true);
        assertEquals(409, controller.register(form(t, null), http).getStatusCode().value());
        assertNull(google.only().orElseThrow().getUsedAt(), "not consumed");
    }

    @Test
    void closedLinkRefusesGoogleToo() {
        link.setOpen(false);
        ResponseEntity<?> res = controller.google(new GoogleStartRequest("link-token", "juan", google.nonce()), http);
        assertEquals(410, res.getStatusCode().value());
    }

    @Test
    void featureOffAnswers404AndPasswordFormStillWorks() {
        ReflectionTestUtils.setField(controller, "googleAuth", google.service(false));
        ResponseEntity<?> res = controller.google(new GoogleStartRequest("link-token", "juan", "n"), http);
        assertEquals(404, res.getStatusCode().value());

        // Walang ticket: ang dating form (kailangan ng password)
        ResponseEntity<?> plain = controller.register(form(null, "juan@gmail.com"), http);
        assertEquals(400, plain.getStatusCode().value());
        verify(registrationService).passwordProblem(any(), any(), any());
    }

    @Test
    void wrongAudienceTokenIs400() {
        google.failures.put("bad", GoogleAuthException.invalid());
        ResponseEntity<?> res = controller.google(new GoogleStartRequest("link-token", "bad", google.nonce()), http);
        assertEquals(400, res.getStatusCode().value());
        assertEquals(GoogleAuthException.INVALID, body(res).get("code"));
    }
}

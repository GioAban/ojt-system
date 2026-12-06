package com.iodev.practicum.service;

import com.iodev.practicum.controller.StudentAuthController;
import com.iodev.practicum.dto.AuthResponse;
import com.iodev.practicum.dto.LoginRequest;
import com.iodev.practicum.model.*;
import com.iodev.practicum.security.CustomUserDetailsService;
import com.iodev.practicum.security.JwtAuthFilter;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.service.google.GoogleAuthException;
import com.iodev.practicum.service.google.GoogleIdentity;
import com.iodev.practicum.service.google.GoogleSignInService;
import com.iodev.practicum.util.DefaultPassword;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 16: ang buong sign-in matrix (bawat paraan ng pag-sign in x bawat kalagayan ng account), ang setup token,
 * ang pagtatapos ng setup, at ang mensahe kapag na-lock. Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class Batch16SignInTest {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentAuthController auth;
    @Autowired private StudentSetupService setup;
    @Autowired private CustomUserDetailsService userDetails;
    @Autowired private PasswordResetService passwordReset;
    @Autowired private GoogleSignInService google;
    @Autowired private JwtUtil jwt;
    @Autowired private JwtAuthFilter jwtFilter;
    @Autowired private PasswordEncoder encoder;
    @Autowired private PrivacySettings privacy;
    @Autowired private EmailEvidence emailEvidence;

    private static final String OWN = "my-own-pass-77";

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private enum State { NOT_REGISTERED, IMPORTED, IMPORTED_EXPIRED, TEMP, TEMP_EXPIRED, REGISTERED, DISABLED, ARCHIVED }

    private record Ctx(TestData t, Semester sem, Coordinator c) {}

    private Ctx ctx() {
        TestData t = new TestData(em);
        return new Ctx(t, t.semester("B16 " + t.tag), t.coordinator("b16"));
    }

    /** Student na nasa kalagayang ito; ang default password ay DefaultPassword.of, ang sarili ay OWN */
    private Student make(Ctx x, State state) {
        String id = "16-" + state.ordinal() + "-" + x.t().tag;
        Student s = x.t().student(x.c(), x.sem(), id, "For Approval", null);
        s.setFirstname("Juan Carlos");
        s.setLastname("dela Cruz");
        s.setEmail(id.toLowerCase() + "@b16.test");
        s.setTemporaryPassword(null);
        LocalDateTime now = LocalDateTime.now();
        String defaultHash = encoder.encode(DefaultPassword.of(s));
        switch (state) {
            case NOT_REGISTERED -> {
                s.setAccountState(Student.NOT_REGISTERED);
                s.setEmail(null);
                s.setPassword(defaultHash);
            }
            case IMPORTED, IMPORTED_EXPIRED -> {
                s.setAccountState(Student.IMPORTED);
                s.setMustChangePassword(true);
                s.setPassword(defaultHash);
                s.setDefaultPasswordExpiresAt(state == State.IMPORTED ? now.plusDays(30) : now.minusDays(1));
            }
            case TEMP, TEMP_EXPIRED -> {
                s.setAccountState(Student.REGISTERED);
                s.setMustChangePassword(true);
                s.setPassword(defaultHash);
                s.setEmailVerifiedAt(now.minusDays(10));
                s.setDefaultPasswordExpiresAt(state == State.TEMP ? now.plusDays(30) : now.minusDays(1));
            }
            default -> {
                s.setAccountState(Student.REGISTERED);
                s.setPassword(encoder.encode(OWN));
                s.setSetupCompletedAt(now.minusDays(3));
                s.setEmailVerifiedAt(now.minusDays(3));
                if (state == State.DISABLED) {
                    s.setDisabledAt(now);
                    s.setDisabledReason("Wrong class");
                }
                if (state == State.ARCHIVED) s.setIsArchived(true);
            }
        }
        em.flush();
        return s;
    }

    private ResponseEntity<?> login(String identifier, String password) {
        LoginRequest r = new LoginRequest();
        r.setEmail(identifier);
        r.setPassword(password);
        MockHttpServletRequest http = new MockHttpServletRequest();
        http.setRemoteAddr("10.16." + (int) (Math.random() * 200) + "." + (int) (Math.random() * 200));
        return auth.login(r, http);
    }

    private static int code(ResponseEntity<?> r) { return r.getStatusCode().value(); }

    private static boolean isSetup(ResponseEntity<?> r) {
        return r.getBody() instanceof StudentAuthController.SetupRequired sr && sr.setup() && sr.setupToken() != null;
    }

    private static boolean isSession(ResponseEntity<?> r) {
        return r.getBody() instanceof AuthResponse a && a.getToken() != null;
    }

    private static String body(ResponseEntity<?> r) { return String.valueOf(r.getBody()); }

    // ---------------------------------------------------------------- Student ID + default password

    @Test
    void studentIdWithDefaultPassword() {
        Ctx x = ctx();
        for (State st : State.values()) {
            Student s = make(x, st);
            String pw = DefaultPassword.of(s);
            ResponseEntity<?> r = login(s.getStudentNumber(), pw);
            switch (st) {
                case NOT_REGISTERED -> assertEquals(401, code(r), st.name());
                case IMPORTED, TEMP -> assertTrue(isSetup(r), st + " gets a setup token, never a session");
                case IMPORTED_EXPIRED, TEMP_EXPIRED -> {
                    assertEquals(403, code(r), st.name());
                    assertEquals(StudentAuthController.EXPIRED, body(r));
                }
                case REGISTERED -> {
                    assertEquals(403, code(r));
                    assertEquals(StudentAuthController.ALREADY_USED, body(r));
                }
                // Hindi tugma ang default sa sariling password: pangkaraniwang mensahe, walang ibang sinasabi
                case DISABLED, ARCHIVED -> assertEquals(403, code(r), st.name());
            }
        }
    }

    @Test
    void defaultPasswordIsForgivingOnlyForTemporaryPasswords() {
        Ctx x = ctx();
        Student imported = make(x, State.IMPORTED);
        String lower = "  " + DefaultPassword.of(imported).toLowerCase() + " ";
        assertTrue(isSetup(login(imported.getStudentNumber(), lower)));

        Student registered = make(x, State.REGISTERED);
        assertEquals(401, code(login(registered.getStudentNumber(), OWN.toUpperCase())), "own password is exact");
    }

    // ---------------------------------------------------------------- Student ID + own password

    @Test
    void studentIdWithOwnPassword() {
        Ctx x = ctx();
        for (State st : State.values()) {
            Student s = make(x, st);
            ResponseEntity<?> r = login(s.getStudentNumber(), OWN);
            switch (st) {
                case REGISTERED -> assertTrue(isSession(r));
                case DISABLED -> {
                    assertEquals(403, code(r));
                    assertTrue(body(r).startsWith(StudentAuthController.DISABLED));
                    assertTrue(body(r).contains("Wrong class"), "reason shown when the password is correct");
                }
                case ARCHIVED -> assertEquals(StudentAuthController.ARCHIVED, body(r));
                default -> assertEquals(401, code(r), st.name());
            }
        }
    }

    @Test
    void disabledReasonIsNotShownForAWrongPassword() {
        Ctx x = ctx();
        Student s = make(x, State.DISABLED);
        ResponseEntity<?> r = login(s.getStudentNumber(), "wrong-password");
        assertEquals(401, code(r));
        assertFalse(body(r).contains("Wrong class"));
    }

    // ---------------------------------------------------------------- Email + password

    @Test
    void emailWithPassword() {
        Ctx x = ctx();
        for (State st : State.values()) {
            Student s = make(x, st);
            if (s.getEmail() == null) {
                assertEquals(401, code(login(s.getStudentNumber() + "@b16.test", OWN)));
                continue;
            }
            String pw = st == State.REGISTERED || st == State.DISABLED || st == State.ARCHIVED ? OWN : DefaultPassword.of(s);
            ResponseEntity<?> r = login(s.getEmail(), pw);
            switch (st) {
                case IMPORTED, TEMP -> assertTrue(isSetup(r), st.name());
                case IMPORTED_EXPIRED, TEMP_EXPIRED -> assertEquals(StudentAuthController.EXPIRED, body(r));
                case REGISTERED -> assertTrue(isSession(r));
                case DISABLED -> assertTrue(body(r).startsWith(StudentAuthController.DISABLED));
                case ARCHIVED -> assertEquals(StudentAuthController.ARCHIVED, body(r));
                default -> fail();
            }
        }
    }

    // ---------------------------------------------------------------- Forgot password

    private long resetTokens(Student s) {
        return ((Number) em.createNativeQuery("SELECT COUNT(*) FROM email_tokens WHERE purpose = 'PASSWORD_RESET' "
                + "AND subject_type = 'STUDENT' AND subject_id = :id").setParameter("id", s.getId())
                .getSingleResult()).longValue();
    }

    @Test
    void forgotPasswordOnlyForConfirmedEmailsOfNormalAccounts() {
        Ctx x = ctx();
        for (State st : State.values()) {
            Student s = make(x, st);
            if (s.getEmail() == null) continue;
            passwordReset.forgot(s.getEmail());
            em.flush();
            assertEquals(st == State.REGISTERED ? 1 : 0, resetTokens(s), st.name());
        }
        // Registered pero hindi napatunayan ang email (itinype ng coordinator): walang link
        Student unconfirmed = make(x, State.REGISTERED);
        unconfirmed.setEmailVerifiedAt(null);
        em.flush();
        passwordReset.forgot(unconfirmed.getEmail());
        em.flush();
        assertEquals(0, resetTokens(unconfirmed));
    }

    // ---------------------------------------------------------------- Google

    private int google(Student s, String sub, String email) {
        try {
            google.signIn(new GoogleIdentity(sub, email, true, "Juan", "Cruz", "n"));
            return 200;
        } catch (GoogleAuthException e) {
            return e.getStatus();
        }
    }

    @Test
    void googleSignIn() {
        Ctx x = ctx();
        for (State st : State.values()) {
            Student s = make(x, st);
            String sub = "g-" + s.getStudentNumber();
            if (s.getEmail() == null) {
                assertEquals(404, google(s, sub, "nobody-" + x.t().tag + "@gmail.com"));
                continue;
            }
            int status = google(s, sub, s.getEmail());
            switch (st) {
                case REGISTERED -> assertEquals(200, status);
                case IMPORTED, IMPORTED_EXPIRED -> assertEquals(403, status, "setup first (" + st + ")");
                case TEMP, TEMP_EXPIRED, DISABLED, ARCHIVED -> assertEquals(403, status, st.name());
                default -> fail();
            }
        }
        // Registered pero hindi napatunayan ang email: hindi iuugnay ayon sa email
        Student unconfirmed = make(x, State.REGISTERED);
        unconfirmed.setStudentNumber(unconfirmed.getStudentNumber() + "u");
        unconfirmed.setEmail("u-" + unconfirmed.getEmail());
        unconfirmed.setEmailVerifiedAt(null);
        em.flush();
        assertEquals(404, google(unconfirmed, "g-unconfirmed-" + x.t().tag, unconfirmed.getEmail()));
        assertNull(em.find(Student.class, unconfirmed.getId()).getGoogleSub());
    }

    // ---------------------------------------------------------------- Old session JWT / setup token

    @Test
    void onlyNormalAccountsHaveSessions() {
        Ctx x = ctx();
        for (State st : State.values()) {
            Student s = make(x, st);
            if (s.getEmail() == null) continue;
            if (st == State.REGISTERED) {
                assertNotNull(userDetails.loadUserByUsername(s.getEmail()));
            } else {
                assertThrows(UsernameNotFoundException.class, () -> userDetails.loadUserByUsername(s.getEmail()),
                        st + " must not keep a session");
            }
        }
    }

    private boolean authenticates(String bearer) throws Exception {
        SecurityContextHolder.clearContext();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/student/me");
        req.addHeader("Authorization", "Bearer " + bearer);
        jwtFilter.doFilter(req, new MockHttpServletResponse(), new MockFilterChain());
        boolean ok = SecurityContextHolder.getContext().getAuthentication() != null;
        SecurityContextHolder.clearContext();
        return ok;
    }

    @Test
    void setupTokenIsNeverASessionAndSessionIsNeverASetupToken() throws Exception {
        Ctx x = ctx();
        Student imported = make(x, State.IMPORTED);
        String setupToken = ((StudentAuthController.SetupRequired)
                login(imported.getStudentNumber(), DefaultPassword.of(imported)).getBody()).setupToken();
        assertFalse(authenticates(setupToken), "setup token on /api/student/** is not authenticated");

        Student registered = make(x, State.REGISTERED);
        String session = jwt.generateToken(registered.getEmail());
        assertTrue(authenticates(session));
        ActionException e = assertThrows(ActionException.class, () -> setup.info(session));
        assertEquals(401, e.getStatus());
    }

    @Test
    void setupTokenStopsAfterResetDisableOrArchive() {
        Ctx x = ctx();
        for (String action : List.of("reset", "disable", "archive")) {
            Student s = make(x, State.IMPORTED);
            s.setStudentNumber(s.getStudentNumber() + action);
            em.flush();
            String token = jwt.generateSetupToken(s.getId(), 60_000);
            assertNotNull(setup.info(token));
            switch (action) {
                case "reset" -> s.setPasswordChangedAt(LocalDateTime.now().plusSeconds(2));
                case "disable" -> s.setDisabledAt(LocalDateTime.now());
                default -> s.setIsArchived(true);
            }
            em.flush();
            assertThrows(ActionException.class, () -> setup.info(token), action);
        }
    }

    // ---------------------------------------------------------------- Setup completion

    private StudentSetupService.Submit submit(String email) {
        return new StudentSetupService.Submit("new-pass-2026", "new-pass-2026", email, "09171234567", true,
                privacy.getNoticeVersion());
    }

    @Test
    void finishingSetupGivesANormalSessionAndLogsIt() {
        Ctx x = ctx();
        Student s = make(x, State.IMPORTED);
        String listEmail = s.getEmail();
        String token = jwt.generateSetupToken(s.getId(), 60_000);
        StudentSetupService.Info info = setup.info(token);
        assertEquals("IMPORTED", info.kind());
        assertTrue(info.needs().email() && info.needs().contact());

        StudentSetupService.Done done = setup.complete(token, submit("Juan.New." + x.t().tag + "@Gmail.com"), "10.1.1.1");
        em.flush();
        em.refresh(s);
        assertEquals(Student.REGISTERED, s.getAccountState());
        assertFalse(s.getMustChangePassword());
        assertNotNull(s.getSetupCompletedAt());
        assertNull(s.getDefaultPasswordExpiresAt());
        assertNull(s.getEmailVerifiedAt(), "the email typed at setup is not confirmed");
        assertEquals(("juan.new." + x.t().tag + "@gmail.com"), s.getEmail());
        assertEquals(privacy.getNoticeVersion(), s.getPrivacyAckVersion());
        assertNotNull(done.token());
        assertNotNull(userDetails.loadUserByUsername(s.getEmail()));

        // Hindi na magagamit ulit ang setup token, at ang default password ay "nagamit na"
        assertThrows(ActionException.class, () -> setup.info(token));
        assertEquals(StudentAuthController.ALREADY_USED, body(login(s.getStudentNumber(), DefaultPassword.of(s))));
        assertTrue(isSession(login(s.getStudentNumber(), "new-pass-2026")));

        // Talaan at abiso sa coordinator (iba ang email sa listahan)
        List<?> events = em.createQuery("select e from StudentAccountEvent e where e.studentId = :id and e.type = :t")
                .setParameter("id", s.getId()).setParameter("t", StudentAccountEvent.SETUP_COMPLETED).getResultList();
        assertEquals(1, events.size());
        StudentAccountEvent ev = (StudentAccountEvent) events.get(0);
        assertTrue(ev.isActorStudent());
        assertNotNull(ev.getIpHash());
        assertFalse(ev.getDetail().contains(s.getEmail()), "email is masked in the log");
        assertNotEquals(listEmail, s.getEmail());
        long flagged = ((Number) em.createNativeQuery("SELECT COUNT(*) FROM coordinator_notifications WHERE "
                + "coordinator_id = :c AND title LIKE 'Check this account:%'").setParameter("c", x.c().getId())
                .getSingleResult()).longValue();
        assertEquals(1, flagged);
    }

    @Test
    void setupRejectsWeakPasswordsMissingFieldsAndTakenEmails() {
        Ctx x = ctx();
        Student s = make(x, State.IMPORTED);
        Student other = make(x, State.REGISTERED);
        String token = jwt.generateSetupToken(s.getId(), 60_000);

        StudentSetupService.FieldErrorsException e = assertThrows(StudentSetupService.FieldErrorsException.class,
                () -> setup.complete(token, new StudentSetupService.Submit(DefaultPassword.of(s), DefaultPassword.of(s),
                        "", "", false, null), null));
        assertTrue(e.errors().map().keySet().containsAll(List.of("newPassword", "email", "privacyAccepted")));
        assertFalse(e.errors().map().containsKey("contact"), "the contact number is optional");

        ActionException taken = assertThrows(ActionException.class,
                () -> setup.complete(token, submit(other.getEmail().toUpperCase()), null));
        assertEquals(409, taken.getStatus());
        assertEquals(StudentSetupService.EMAIL_IN_USE, taken.getMessage());
    }

    @Test
    void contactNumbersAreOptionalAtSetupUpToThree() {
        Ctx x = ctx();
        Student four = make(x, State.IMPORTED);
        String t4 = jwt.generateSetupToken(four.getId(), 60_000);
        StudentSetupService.FieldErrorsException tooMany = assertThrows(StudentSetupService.FieldErrorsException.class,
                () -> setup.complete(t4, new StudentSetupService.Submit("new-pass-2026", "new-pass-2026",
                        "four-" + x.t().tag + "@example.test", null, true, null,
                        List.of("0917 000 0001", "0917 000 0002", "0917 000 0003", "0917 000 0004")), null));
        assertEquals("You can add up to 3 contact numbers here.", tooMany.errors().map().get("contact"));

        // Walang numero: ayos lang
        Student none = make(x, State.IMPORTED);
        setup.complete(jwt.generateSetupToken(none.getId(), 60_000), new StudentSetupService.Submit("new-pass-2026",
                "new-pass-2026", "none-" + x.t().tag + "@example.test", null, true, null, List.of()), null);
        // Tatlong numero, ang una ang pangunahin
        Student three = make(x, State.IMPORTED);
        setup.complete(jwt.generateSetupToken(three.getId(), 60_000), new StudentSetupService.Submit("new-pass-2026",
                "new-pass-2026", "three-" + x.t().tag + "@example.test", null, true, null,
                List.of(" 0917 000 0003 ", "0917 000 0001", "")), null);
        em.flush();
        em.refresh(none);
        em.refresh(three);
        assertEquals(Student.REGISTERED, none.getAccountState());
        assertNull(none.getContact());
        assertEquals("0917 000 0003", three.getContact());
        assertEquals("0917 000 0001", three.getOtherContacts());
    }

    @Test
    void temporaryPasswordStudentOnlyNeedsThePasswordStep() {
        Ctx x = ctx();
        Student s = make(x, State.TEMP);
        s.setPrivacyAckVersion(privacy.getNoticeVersion());
        em.flush();
        String token = jwt.generateSetupToken(s.getId(), 60_000);
        StudentSetupService.Needs needs = setup.info(token).needs();
        assertFalse(needs.email() || needs.contact() || needs.privacy());
        setup.complete(token, new StudentSetupService.Submit("new-pass-2026", "new-pass-2026", null, null, null, null), null);
        em.flush();
        em.refresh(s);
        assertNotNull(s.getEmailVerifiedAt(), "email unchanged, so it stays confirmed");
        assertFalse(s.hasTemporaryPassword());
    }

    // ---------------------------------------------------------------- Lockout

    @Test
    void lockoutSaysWhatToDo() {
        Ctx x = ctx();
        Student s = make(x, State.IMPORTED);
        LoginRequest r = new LoginRequest();
        r.setEmail(s.getStudentNumber());
        r.setPassword("wrong");
        MockHttpServletRequest http = new MockHttpServletRequest();
        http.setRemoteAddr("10.99.0." + (int) (Math.random() * 250));
        for (int i = 0; i < 20; i++) auth.login(r, http);
        r.setPassword(DefaultPassword.of(s));
        ResponseEntity<?> locked = auth.login(r, http);
        assertEquals(429, code(locked));
        assertEquals("Too many tries. Wait 15 minutes, or ask your coordinator.", body(locked));
    }

    // ---------------------------------------------------------------- Rule and evidence

    @Test
    void defaultPasswordRuleExamples() {
        assertEquals("2021-00123JD", DefaultPassword.of("2021-00123", "Juan Carlos", "Dela Cruz"));
        assertEquals("2022-0456MN", DefaultPassword.of("2022-0456", "María Ñiña", "Ñuñez"));
        assertEquals("21-UR-0789MD", DefaultPassword.of(" 21-ur-0789 ", "Ma. Cristina", "de la Peña Jr."));
        assertEquals("2023-1001JS", DefaultPassword.of("2023-1001", "José", "Santos III"));
        assertEquals("2024-1AE", DefaultPassword.of("2024-1", "'ANA", "ÉCIJA"));
        assertFalse(DefaultPassword.hasLetter("1234 ."));
    }

    @Test
    void emailEvidenceMarksOnlyProvenEmails() {
        Ctx x = ctx();
        Student typedByCoordinator = make(x, State.REGISTERED);
        Student withGoogle = make(x, State.REGISTERED);
        Student viaLink = make(x, State.REGISTERED);
        Student viaManualVerify = make(x, State.REGISTERED);
        Student changedEmail = make(x, State.REGISTERED);
        for (Student s : List.of(typedByCoordinator, withGoogle, viaLink, viaManualVerify, changedEmail)) {
            s.setStudentNumber(s.getStudentNumber() + "e" + s.getId());
            s.setEmail("ev" + s.getId() + "-" + x.t().tag + "@b16.test");
            s.setEmailVerifiedAt(null);
        }
        withGoogle.setGoogleSub("sub-ev-" + x.t().tag);
        StudentRegistration link = x.t().registration(x.c(), x.sem(), StudentRegistration.VERIFIED);
        link.setStudentId(viaLink.getId());
        link.setEmail(viaLink.getEmail().toUpperCase());
        link.setEmailVerifiedAt(LocalDateTime.now());
        StudentRegistration manual = x.t().registration(x.c(), x.sem(), StudentRegistration.VERIFIED);
        manual.setStudentId(viaManualVerify.getId());
        manual.setEmail(viaManualVerify.getEmail());
        manual.setEmailVerifiedAt(LocalDateTime.now());
        manual.setManuallyVerifiedAt(LocalDateTime.now());
        em.flush();
        em.createNativeQuery("INSERT INTO email_tokens (created_at, email, expires_at, purpose, subject_id, subject_type, "
                + "token_hash, used_at) VALUES (NOW(), :e, NOW(), 'CHANGE_EMAIL', :id, 'STUDENT', :h, NOW())")
                .setParameter("e", changedEmail.getEmail()).setParameter("id", changedEmail.getId())
                .setParameter("h", "h-" + x.t().tag).executeUpdate();

        em.createNativeQuery(EmailEvidence.SQL).executeUpdate();
        em.clear();
        assertNull(em.find(Student.class, typedByCoordinator.getId()).getEmailVerifiedAt());
        assertNull(em.find(Student.class, viaManualVerify.getId()).getEmailVerifiedAt(), "coordinator verify is no proof");
        assertNotNull(em.find(Student.class, withGoogle.getId()).getEmailVerifiedAt());
        assertNotNull(em.find(Student.class, viaLink.getId()).getEmailVerifiedAt());
        assertNotNull(em.find(Student.class, changedEmail.getId()).getEmailVerifiedAt());
        // Isang beses lang sa buong database
        assertEquals(-1, emailEvidence.backfillOnce());
    }

    @Test
    void unknownAccountStateNeverCountsAsRegistered() {
        Student s = new Student();
        s.setEmail("x@y.z");
        s.setAccountState(Student.IMPORTED);
        assertFalse(s.isRegistered());
        s.setAccountState("SOMETHING_NEW");
        assertFalse(s.isRegistered());
        s.setAccountState(null);
        assertTrue(s.isRegistered(), "legacy rule for rows not yet backfilled");
    }
}

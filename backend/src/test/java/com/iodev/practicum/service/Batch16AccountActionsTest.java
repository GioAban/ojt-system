package com.iodev.practicum.service;

import com.iodev.practicum.controller.StudentAuthController;
import com.iodev.practicum.controller.StudentManagementController;
import com.iodev.practicum.dto.LoginRequest;
import com.iodev.practicum.dto.StudentManagementDtos.*;
import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.util.DefaultPassword;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Batch 16: Reset password, Give login, Disable/Enable, Archive, Edit at ang talaan ng account. */
@SpringBootTest
@Transactional
class Batch16AccountActionsTest {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentManagementController controller;
    @Autowired private StudentAuthController auth;
    @Autowired private StudentSetupService setup;
    @Autowired private JwtUtil jwt;
    @Autowired private PasswordEncoder encoder;

    private record Ctx(TestData t, Semester sem, Coordinator c, Coordinator other) {}

    private Ctx ctx() {
        TestData t = new TestData(em);
        return new Ctx(t, t.semester("Acct " + t.tag), t.coordinator("acct"), t.coordinator("other"));
    }

    private static Authentication as(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    private Student registered(Ctx x, String number) {
        Student s = x.t().student(x.c(), x.sem(), number, "For Approval", null);
        s.setFirstname("Juan");
        s.setLastname("Dela Cruz");
        s.setEmail(number.toLowerCase() + "@acct.test");
        s.setAccountState(Student.REGISTERED);
        s.setPassword(encoder.encode("own-password-1"));
        s.setMustChangePassword(false);
        s.setEmailVerifiedAt(LocalDateTime.now().minusDays(2));
        em.flush();
        return s;
    }

    private ResponseEntity<?> login(String id, String pw) {
        LoginRequest r = new LoginRequest();
        r.setEmail(id);
        r.setPassword(pw);
        MockHttpServletRequest http = new MockHttpServletRequest();
        http.setRemoteAddr("10.66.0." + (int) (Math.random() * 250));
        return auth.login(r, http);
    }

    private long events(Student s, String type) {
        return em.createQuery("select count(e) from StudentAccountEvent e where e.studentId = :id and e.type = :t", Long.class)
                .setParameter("id", s.getId()).setParameter("t", type).getSingleResult();
    }

    @Test
    void resetPasswordGivesTheRuleNeverThePassword() {
        Ctx x = ctx();
        Student s = registered(x, "16D-" + x.t().tag);
        String setupBefore = jwt.generateSetupToken(s.getId(), 60_000);
        ResponseEntity<?> res = controller.resetPassword(s.getId(), as(x.c()));
        assertEquals(200, res.getStatusCode().value());
        StudentAccountService.Result r = (StudentAccountService.Result) res.getBody();
        assertEquals(Student.TEMPORARY, r.state());
        assertEquals("Student ID + J + D", r.example());
        assertFalse(String.valueOf(r).contains(DefaultPassword.of(s)), "no password in the response");
        assertNotNull(r.expiresAt());
        em.flush();
        em.refresh(s);
        assertTrue(s.hasTemporaryPassword());
        assertNotNull(s.getPasswordChangedAt());
        assertEquals(401, login(s.getStudentNumber(), "own-password-1").getStatusCode().value());
        assertTrue(login(s.getStudentNumber(), DefaultPassword.of(s)).getBody() instanceof StudentAuthController.SetupRequired);
        assertEquals(1, events(s, StudentAccountEvent.PASSWORD_RESET));
        s.setPasswordChangedAt(LocalDateTime.now().plusSeconds(2));
        em.flush();
        assertThrows(ActionException.class, () -> setup.info(setupBefore), "older setup tokens stop working");
    }

    @Test
    void giveLoginNeedsNoEmailAndOtherCoordinatorsCantTouchIt() {
        Ctx x = ctx();
        Student s = x.t().student(x.c(), x.sem(), "16G-" + x.t().tag, "For Approval", null);
        s.setEmail(null);
        s.setAccountState(Student.NOT_REGISTERED);
        em.flush();
        assertEquals(409, controller.resetPassword(s.getId(), as(x.c())).getStatusCode().value(), "Not registered: Give login");
        assertEquals(403, controller.createAccount(s.getId(), null, as(x.other())).getStatusCode().value());
        assertEquals(403, controller.disable(s.getId(), null, as(x.other())).getStatusCode().value());
        assertEquals(403, controller.archive(s.getId(), true, as(x.other())).getStatusCode().value());
        assertEquals(403, controller.accountEvents(s.getId(), as(x.other())).getStatusCode().value());

        ResponseEntity<?> res = controller.createAccount(s.getId(), null, as(x.c()));
        assertEquals(200, res.getStatusCode().value());
        assertEquals(Student.IMPORTED, ((StudentAccountService.Result) res.getBody()).state());
        em.flush();
        em.refresh(s);
        assertNull(s.getEmail());
        assertTrue(login(s.getStudentNumber(), DefaultPassword.of(s)).getBody() instanceof StudentAuthController.SetupRequired);
        assertEquals(1, events(s, StudentAccountEvent.LOGIN_GIVEN));
    }

    @Test
    void disableShowsTheReasonOnlyWithTheRightPasswordAndEnableRestores() {
        Ctx x = ctx();
        Student s = registered(x, "16E-" + x.t().tag);
        ResponseEntity<?> res = controller.disable(s.getId(), new DisableRequest("  Dropped   the subject "), as(x.c()));
        assertEquals(Student.DISABLED, ((StudentRow) res.getBody()).accountState());
        ResponseEntity<?> signIn = login(s.getStudentNumber(), "own-password-1");
        assertEquals(403, signIn.getStatusCode().value());
        assertEquals(StudentAuthController.DISABLED + " Reason: Dropped the subject", signIn.getBody());
        // Pangalawang disable: walang bagong talaan
        controller.disable(s.getId(), null, as(x.c()));
        assertEquals(1, events(s, StudentAccountEvent.DISABLED));

        res = controller.enable(s.getId(), as(x.c()));
        assertEquals(Student.REGISTERED, ((StudentRow) res.getBody()).accountState());
        assertEquals(200, login(s.getStudentNumber(), "own-password-1").getStatusCode().value());
        assertEquals(1, events(s, StudentAccountEvent.ENABLED));
    }

    @Test
    void archiveEditAndHistory() {
        Ctx x = ctx();
        Student s = registered(x, "16H-" + x.t().tag);
        controller.archive(s.getId(), true, as(x.c()));
        assertEquals(StudentAuthController.ARCHIVED, login(s.getStudentNumber(), "own-password-1").getBody());
        controller.archive(s.getId(), false, as(x.c()));
        controller.edit(s.getId(), new StudentEdit("ojtSubjectCode", " c223-c224 "), as(x.c()));
        controller.edit(s.getId(), new StudentEdit("contacts", "09171234567 / 0928 765 4321"), as(x.c()));
        em.flush();
        em.refresh(s);
        assertEquals("C223-C224", s.getOjtSubjectCode(), "trimmed and upper-cased");
        assertEquals("09171234567", s.getContact());
        assertEquals("0928 765 4321", s.getOtherContacts());
        assertEquals(400, controller.edit(s.getId(), new StudentEdit("ojtSubjectCode", "C223#"), as(x.c())).getStatusCode().value());
        assertEquals(400, controller.edit(s.getId(), new StudentEdit("contacts", "1 / 2 / 3 / 4 / 5 / 6"), as(x.c()))
                .getStatusCode().value(), "at most 5 numbers");

        @SuppressWarnings("unchecked")
        List<AccountEventItem> history = (List<AccountEventItem>) controller.accountEvents(s.getId(), as(x.c())).getBody();
        assertEquals(List.of("EDITED", "EDITED", "UNARCHIVED", "ARCHIVED"), history.stream().map(AccountEventItem::type).toList());
        assertTrue(history.stream().noneMatch(e -> e.detail() != null && e.detail().contains("0917")), "no contact values in the log");
        assertEquals("Coordinator acct", history.get(0).actor());
    }

    @Test
    void addStudentWithLoginNeedsNoEmailAndReturnsNoPassword() {
        Ctx x = ctx();
        ResponseEntity<?> res = controller.create(new StudentCreateRequest(x.sem().getId(), "16A-" + x.t().tag, "Santos",
                "Ana", null, "Female", null, "BSIT", null, null, null, "login", true), as(x.c()));
        assertEquals(200, res.getStatusCode().value());
        StudentCreated created = (StudentCreated) res.getBody();
        assertEquals(Student.IMPORTED, created.row().accountState());
        assertEquals("Student ID + A + S", created.credentials().example());
        assertNotNull(created.row().passwordExpiresAt());
    }
}

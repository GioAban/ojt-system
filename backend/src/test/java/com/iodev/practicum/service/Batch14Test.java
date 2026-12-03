package com.iodev.practicum.service;

import com.iodev.practicum.controller.CompanyListingController;
import com.iodev.practicum.controller.CompanyListingControllerAccess;
import com.iodev.practicum.controller.CompanyRequestController;
import com.iodev.practicum.controller.CoordinatorDashboardController;
import com.iodev.practicum.controller.CoordinatorSettingsController;
import com.iodev.practicum.controller.EnrollmentController;
import com.iodev.practicum.controller.RegistrationController;
import com.iodev.practicum.controller.StudentAuthController;
import com.iodev.practicum.controller.StudentManagementController;
import com.iodev.practicum.dto.DashboardDtos.Dashboard;
import com.iodev.practicum.dto.LoginRequest;
import com.iodev.practicum.dto.RegistrationDtos.LinkCompare;
import com.iodev.practicum.dto.RegistrationDtos.RegisterRequest;
import com.iodev.practicum.dto.StudentManagementDtos.StudentCreateRequest;
import com.iodev.practicum.dto.StudentManagementDtos.StudentCreated;
import com.iodev.practicum.dto.StudentManagementDtos.StudentEdit;
import com.iodev.practicum.model.*;
import com.iodev.practicum.security.CustomUserDetailsService;
import com.iodev.practicum.service.google.GoogleAuthException;
import com.iodev.practicum.service.google.GoogleIdentity;
import com.iodev.practicum.service.google.GoogleSignInService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 14: MOA na malapit nang matapos o tapos na, skills ng company (hanggang 30), detalye ng hiling, at ang
 * "Not registered" na student: Add student, walang login sa anumang paraan, pag-link kapag nag-register, at backfill.
 * Totoong MySQL, naka-rollback.
 */
@SpringBootTest
@Transactional
class Batch14Test {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentManagementController management;
    @Autowired private EnrollmentController enrollment;
    @Autowired private RegistrationController registrationController;
    @Autowired private RegistrationService registrationService;
    @Autowired private RegistrationEmailService registrationEmails;
    @Autowired private CustomUserDetailsService userDetails;
    @Autowired private StudentAuthController studentAuth;
    @Autowired private PasswordResetService passwordReset;
    @Autowired private GoogleSignInService googleSignIn;
    @Autowired private AccountStates accountStates;
    @Autowired private PasswordEncoder encoder;
    @Autowired private CompanyListingController listing;
    @Autowired private CompanyListingService listingService;
    @Autowired private CompanyRequestController requests;
    @Autowired private CoordinatorSettingsController settings;
    @Autowired private CoordinatorDashboardController dashboard;
    @Autowired private SkillService skills;

    private static final String PASSWORD = "correct-horse-9";

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    private record Setup(TestData t, Semester sem, Coordinator c, EnrollmentLink link) {}

    private Setup setup(String name) {
        TestData t = new TestData(em);
        Semester sem = t.semester("B14 " + name + " " + t.tag);
        Coordinator c = t.coordinator(name);
        EnrollmentLink link = new EnrollmentLink();
        link.setCoordinator(c);
        link.setSemester(sem);
        link.setToken("b14-" + UUID.randomUUID());
        link.setOpen(true);
        link.setDueDate(LocalDate.now().plusDays(30));
        link.setRequireApproval(false);
        em.persist(link);
        em.flush();
        return new Setup(t, sem, c, link);
    }

    /** Isang record (Not registered) gaya ng gawa ng "+ Add student" */
    private Student record(Setup s, String number, String email) {
        StudentCreateRequest r = new StudentCreateRequest(s.sem().getId(), number, "Recordlast", "Recordfirst", "Q",
                "Male", "4th Year", "BSIT 4A", email, "09170000001", null, "record", true);
        ResponseEntity<?> res = management.create(r, auth(s.c()));
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        StudentCreated created = (StudentCreated) res.getBody();
        assertNotNull(created);
        assertEquals(Student.NOT_REGISTERED, created.row().accountState());
        em.flush();
        return em.find(Student.class, created.row().id());
    }

    private MockHttpServletRequest http() {
        MockHttpServletRequest h = new MockHttpServletRequest();
        h.setRemoteAddr("10.14." + (int) (Math.random() * 250) + "." + (int) (Math.random() * 250));
        return h;
    }

    private ResponseEntity<?> register(Setup s, String number, String email) {
        return enrollment.register(new RegisterRequest(s.link().getToken(), number, "Signup", "Person", null,
                "4th Year", "Female", email, PASSWORD, PASSWORD, true, null, null), http());
    }

    private StudentRegistration latestRegistration(String number) {
        return em.createQuery("select r from StudentRegistration r where r.studentNumber = :n order by r.id desc",
                StudentRegistration.class).setParameter("n", number).setMaxResults(1).getSingleResult();
    }

    private long studentsWithNumber(Semester sem, String number) {
        return em.createQuery("select count(s) from Student s where s.semester.id = :sem and lower(s.studentNumber) = lower(:n)",
                Long.class).setParameter("sem", sem.getId()).setParameter("n", number).getSingleResult();
    }

    private Student fresh(Student s) {
        em.flush();
        em.refresh(s);
        return s;
    }

    // ---------------------------------------------------------------------
    // Backfill
    // ---------------------------------------------------------------------

    @Test
    void backfillMarksStudentsWithAnAccountAsRegisteredAndNeverTouchesAStoredState() {
        Setup s = setup("bf");
        Student withEmail = s.t().student(s.c(), s.sem(), "BF1-" + s.t().tag, "Deployed", null);
        Student noEmail = s.t().student(s.c(), s.sem(), "BF2-" + s.t().tag, "For Approval", null);
        noEmail.setEmail(null);
        Student stored = s.t().student(s.c(), s.sem(), "BF3-" + s.t().tag, "Deployed", null);
        stored.setAccountState(Student.NOT_REGISTERED);   // may state na: hindi ginagalaw kahit may email
        em.flush();
        em.createNativeQuery("UPDATE students SET account_state = NULL WHERE id IN (:a, :b)")
                .setParameter("a", withEmail.getId()).setParameter("b", noEmail.getId()).executeUpdate();

        AccountStates.BackfillResult first = accountStates.backfill();
        assertTrue(first.registered() >= 1 && first.notRegistered() >= 1);
        assertEquals(Student.REGISTERED, fresh(withEmail).getAccountState());
        assertEquals(Student.NOT_REGISTERED, fresh(noEmail).getAccountState());
        assertEquals(Student.NOT_REGISTERED, fresh(stored).getAccountState());

        AccountStates.BackfillResult second = accountStates.backfill();
        assertEquals(0, second.registered() + second.notRegistered(), "second run changes nothing");

        // Sa buong database: walang student na may email ang hindi REGISTERED pagkatapos ng backfill,
        // maliban sa sadyang record (Not registered na may email mula sa Add student, o ang sinadyang test sa itaas)
        Number bad = (Number) em.createNativeQuery("SELECT COUNT(*) FROM students WHERE account_state IS NULL "
                + "OR (account_state = 'REGISTERED' AND TRIM(COALESCE(email, '')) = '')").getSingleResult();
        assertEquals(0, bad.intValue());
    }

    // ---------------------------------------------------------------------
    // Hindi makaka-login ang Not registered
    // ---------------------------------------------------------------------

    /** Not registered na may email at (para sa test) may kilalang password: hindi pa rin makakapasok */
    private Student lockedRecord(Setup s) {
        Student r = record(s, "NL-" + s.t().tag, "stu-nl-" + s.t().tag + "@test.local");
        r.setPassword(encoder.encode(PASSWORD));
        em.flush();
        return r;
    }

    private ResponseEntity<?> studentLogin(String identifier) {
        LoginRequest req = new LoginRequest();
        req.setEmail(identifier);
        req.setPassword(PASSWORD);
        return studentAuth.login(req, http());
    }

    @Test
    void notRegisteredCannotSignInWithEmailOrStudentId() {
        Setup s = setup("nl");
        Student r = lockedRecord(s);
        assertEquals(401, studentLogin(r.getEmail()).getStatusCode().value());
        assertEquals(401, studentLogin(r.getStudentNumber()).getStatusCode().value());

        // Pareho ang password pero REGISTERED: nakakapasok (para malamang ang state ang humarang)
        r.setAccountState(Student.REGISTERED);
        em.flush();
        assertEquals(200, studentLogin(r.getEmail()).getStatusCode().value());
    }

    @Test
    void anOldSessionStopsWorkingOnceTheStudentIsNotRegistered() {
        Setup s = setup("os");
        Student st = s.t().student(s.c(), s.sem(), "OSS-" + s.t().tag, "Deployed", null);
        st.setAccountState(Student.REGISTERED);
        em.flush();
        // Ang JwtAuthFilter ay tumatawag dito sa bawat request
        assertNotNull(userDetails.loadUserByUsername(st.getEmail()));
        st.setAccountState(Student.NOT_REGISTERED);   // hal. ibinalik sa datos lang, naiwan ang email
        em.flush();
        assertThrows(UsernameNotFoundException.class, () -> userDetails.loadUserByUsername(st.getEmail()));

        // Reset account: Not registered, walang email, walang Google link
        st.setAccountState(Student.REGISTERED);
        st.setGoogleSub("g-" + s.t().tag);
        em.flush();
        assertEquals(200, management.resetAccount(st.getId(), auth(s.c())).getStatusCode().value());
        fresh(st);
        assertEquals(Student.NOT_REGISTERED, st.getAccountState());
        assertNull(st.getEmail());
        assertNull(st.getGoogleSub());
    }

    @Test
    void forgotPasswordNeverIssuesATokenForANotRegisteredStudent() {
        Setup s = setup("fp");
        Student r = lockedRecord(s);
        passwordReset.forgot(r.getEmail());
        em.flush();
        long tokens = em.createQuery("select count(t) from EmailToken t where t.subjectType = :type and t.subjectId = :id",
                Long.class).setParameter("type", EmailToken.STUDENT).setParameter("id", r.getId()).getSingleResult();
        assertEquals(0, tokens);
    }

    @Test
    void googleSignInDoesNotLinkOrActivateANotRegisteredStudent() {
        Setup s = setup("gs");
        Student r = lockedRecord(s);
        String sub = "sub-" + s.t().tag;
        GoogleAuthException byEmail = assertThrows(GoogleAuthException.class,
                () -> googleSignIn.signIn(new GoogleIdentity(sub, r.getEmail(), true, "A", "B", "n")));
        assertEquals(GoogleAuthException.NO_ACCOUNT, byEmail.getCode());
        assertNull(fresh(r).getGoogleSub(), "no Google link was made");
        assertEquals(Student.NOT_REGISTERED, r.getAccountState());

        // Naiwang Google link (hal. lumang datos): hindi pa rin makakapasok
        r.setGoogleSub(sub);
        em.flush();
        GoogleAuthException bySub = assertThrows(GoogleAuthException.class,
                () -> googleSignIn.signIn(new GoogleIdentity(sub, "other-" + s.t().tag + "@test.local", true, "A", "B", "n")));
        assertEquals(GoogleAuthException.NO_ACCOUNT, bySub.getCode());
    }

    @Test
    void coordinatorCannotSetOrResetAPasswordForANotRegisteredStudent() {
        Setup s = setup("pw");
        Student r = record(s, "PW-" + s.t().tag, null);
        assertEquals(409, management.resetPassword(r.getId(), auth(s.c())).getStatusCode().value());
    }

    // ---------------------------------------------------------------------
    // Add student
    // ---------------------------------------------------------------------

    @Test
    void addStudentKeepsMinimalDataAndChecksTheOneEmailRule() {
        Setup s = setup("add");
        Student r = record(s, "AD-" + s.t().tag, "  Rec-" + s.t().tag + "@Test.Local ");
        assertEquals(("rec-" + s.t().tag + "@test.local"), r.getEmail());
        assertEquals("09170000001", r.getContact());
        assertEquals(Student.SOURCE_COORDINATOR, r.getRecordSource());
        assertNotNull(r.getRecordAttestedAt());
        assertEquals(s.c().getUser().getId(), r.getRecordEncodedBy());
        assertNull(r.getBirthday());
        assertNull(r.getAddress());

        // Email ng coordinator (users), ng ibang student (kahit iba ang laki ng titik), o ng naghihintay na registration
        String[] used = {
                s.c().getUser().getEmail().toUpperCase(),
                " rec-" + s.t().tag + "@test.local",
                s.t().registration(s.c(), s.sem(), StudentRegistration.PENDING).getEmail()};
        int i = 0;
        for (String email : used) {
            ResponseEntity<?> res = management.create(new StudentCreateRequest(s.sem().getId(), "AE" + (i++) + "-" + s.t().tag,
                    "Last", "First", null, "Female", null, null, email, null, null, "record", true), auth(s.c()));
            assertEquals(409, res.getStatusCode().value(), email);
            assertEquals(AccountEmailService.IN_USE, res.getBody());
        }

        // Kailangan ang kumpirmasyon
        ResponseEntity<?> noAttest = management.create(new StudentCreateRequest(s.sem().getId(), "AN-" + s.t().tag,
                "Last", "First", null, "Female", null, null, null, null, null, "record", false), auth(s.c()));
        assertEquals(400, noAttest.getStatusCode().value());

        // Naghihintay na registration na may parehong Student ID
        StudentRegistration waiting = s.t().registration(s.c(), s.sem(), StudentRegistration.PENDING);
        ResponseEntity<?> pending = management.create(new StudentCreateRequest(s.sem().getId(), waiting.getStudentNumber(),
                "Last", "First", null, "Female", null, null, null, null, null, "record", true), auth(s.c()));
        assertEquals(409, pending.getStatusCode().value());

        // Hindi maidadagdag ang sensitibong datos habang Not registered; ang email ay puwede (natatangi)
        for (String field : List.of("birthday", "address", "parent", "guardian")) {
            ResponseEntity<?> res = management.edit(r.getId(), new StudentEdit(field, field.equals("birthday") ? "2003-01-01" : "x"), auth(s.c()));
            assertEquals(409, res.getStatusCode().value(), field);
        }
        assertEquals(200, management.edit(r.getId(), new StudentEdit("email", "new-" + s.t().tag + "@test.local"), auth(s.c()))
                .getStatusCode().value());
        assertEquals(200, management.edit(r.getId(), new StudentEdit("email", ""), auth(s.c())).getStatusCode().value());
        assertNull(fresh(r).getEmail());
    }

    @Test
    void createLoginNowMakesARegisteredStudentWithADefaultPassword() {
        Setup s = setup("lg");
        ResponseEntity<?> missing = management.create(new StudentCreateRequest(s.sem().getId(), "LG0-" + s.t().tag,
                "Last", "First", null, "Male", null, null, null, null, null, "login", true), auth(s.c()));
        assertEquals(400, missing.getStatusCode().value());

        ResponseEntity<?> res = management.create(new StudentCreateRequest(s.sem().getId(), "LG1-" + s.t().tag,
                "Dela Cruz", "Juan", null, "Male", null, null, "stu-lg-" + s.t().tag + "@test.local", null,
                new BigDecimal("350"), "login", true), auth(s.c()));
        assertEquals(200, res.getStatusCode().value());
        StudentCreated created = (StudentCreated) res.getBody();
        assertNotNull(created.credentials());
        assertEquals(Student.REGISTERED, created.row().accountState());
        Student st = em.find(Student.class, created.row().id());
        assertTrue(encoder.matches(created.credentials().temporaryPassword(), st.getPassword()));
        assertEquals(0, new BigDecimal("350").compareTo(st.getTrainingDuration()));
        assertEquals("custom", st.getTrainingDurationSource());
    }

    @Test
    void aNotRegisteredStudentIsCountedOnTheDashboardLikeAnyOther() {
        Setup s = setup("ct");
        Dashboard before = (Dashboard) dashboard.dashboard(s.sem().getId(), auth(s.c())).getBody();
        record(s, "CT-" + s.t().tag, null);
        em.flush();
        em.clear();
        Dashboard after = (Dashboard) dashboard.dashboard(s.sem().getId(), auth(s.c())).getBody();
        assertNotNull(before);
        assertNotNull(after);
        assertEquals(before.totals().students() + 1, after.totals().students());
    }

    // ---------------------------------------------------------------------
    // Pag-link kapag nag-register
    // ---------------------------------------------------------------------

    @Test
    void registeringWithTheRecordsIdLinksInsteadOfFailingAndExposesNothing() {
        Setup s = setup("lk");
        String number = "LK-" + s.t().tag;
        Student r = record(s, number, "secret-" + s.t().tag + "@test.local");

        ResponseEntity<?> res = register(s, number, "someone-" + s.t().tag + "@test.local");
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        // Ang sagot ay pareho sa karaniwang registration: walang datos ng record
        String body = String.valueOf(res.getBody());
        for (String secret : List.of("Recordlast", "Recordfirst", "secret-", "09170000001", "BSIT 4A")) {
            assertFalse(body.contains(secret), "response leaks " + secret + ": " + body);
        }
        assertEquals(Map.of("state", "submitted", "verification", "email"), res.getBody());

        StudentRegistration reg = latestRegistration(number);
        assertEquals(r.getId(), reg.getLinkStudentId());
        assertEquals(1, studentsWithNumber(s.sem(), number));
    }

    @Test
    void strongMatchWithAVerifiedEmailLinksAutomaticallyKeepingTheRecord() {
        Setup s = setup("st");
        String number = "ST-" + s.t().tag;
        String email = "strong-" + s.t().tag + "@test.local";
        Student r = record(s, number, email);
        assertEquals(200, register(s, number, email.toUpperCase()).getStatusCode().value());
        StudentRegistration reg = latestRegistration(number);

        RegistrationEmailService.VerifyResult v = registrationEmails.completeEmailVerification(reg, true, false);
        assertEquals("created", v.result());
        // Ang pangalan sa sagot ay galing sa registration, hindi sa record
        assertEquals("Person", v.firstName());

        fresh(r);
        assertEquals(Student.REGISTERED, r.getAccountState());
        assertEquals(email, r.getEmail());
        assertEquals("Recordlast", r.getLastname(), "the coordinator's data is kept");
        assertNotNull(r.getPrivacyAckAt());
        assertNotNull(r.getRegisteredAt());
        assertEquals(StudentRegistration.VERIFIED, reg.getStatus());
        assertEquals(StudentRegistration.MATCH_STRONG, reg.getLinkMatch());
        assertEquals(r.getId(), reg.getStudentId());
        assertEquals(1, studentsWithNumber(s.sem(), number));
        assertTrue(encoder.matches(PASSWORD, r.getPassword()));
        assertNotNull(userDetails.loadUserByUsername(email));
    }

    @Test
    void weakMatchWaitsForTheCoordinatorThenLinksOnVerify() {
        Setup s = setup("wk");
        String number = "WK-" + s.t().tag;
        Student r = record(s, number, null);   // walang email sa record
        assertEquals(200, register(s, number, "weak-" + s.t().tag + "@test.local").getStatusCode().value());
        StudentRegistration reg = latestRegistration(number);

        assertEquals("awaiting_approval", registrationEmails.completeEmailVerification(reg, true, false).result());
        assertEquals(StudentRegistration.PENDING, reg.getStatus());
        assertEquals(StudentRegistration.MATCH_WEAK, reg.getLinkMatch());
        assertEquals(Student.NOT_REGISTERED, fresh(r).getAccountState());
        assertEquals("PENDING", management.list(s.sem().getId(), auth(s.c())).getBody().toString()
                .contains("accountState=PENDING") ? "PENDING" : "missing");

        // Side-by-side (coordinator lang)
        LinkCompare cmp = (LinkCompare) registrationController.linkCompare(reg.getId(), auth(s.c())).getBody();
        assertNotNull(cmp);
        assertEquals("weak", cmp.match());
        assertTrue(cmp.fields().stream().anyMatch(f -> f.label().equals("Last name") && f.differs()));
        Coordinator other = s.t().coordinator("other");
        assertEquals(404, registrationController.linkCompare(reg.getId(), auth(other)).getStatusCode().value());

        Student linked = registrationService.verify(reg);
        assertEquals(r.getId(), linked.getId());
        assertEquals(Student.REGISTERED, fresh(r).getAccountState());
        assertEquals(1, studentsWithNumber(s.sem(), number));
    }

    @Test
    void sameEmailVerifiedByTheCoordinatorOrWithApprovalOnStillWaits() {
        Setup s = setup("mv");
        String number = "MV-" + s.t().tag;
        String email = "manual-" + s.t().tag + "@test.local";
        record(s, number, email);
        assertEquals(200, register(s, number, email).getStatusCode().value());
        StudentRegistration reg = latestRegistration(number);
        // skipApproval = true: ang coordinator ang nag-verify ng email (hindi ang student)
        assertEquals("awaiting_approval", registrationEmails.completeEmailVerification(reg, false, true).result());

        Setup s2 = setup("ap");
        s2.link().setRequireApproval(true);
        String number2 = "AP-" + s2.t().tag;
        String email2 = "approval-" + s2.t().tag + "@test.local";
        record(s2, number2, email2);
        assertEquals(200, register(s2, number2, email2).getStatusCode().value());
        assertEquals("awaiting_approval",
                registrationEmails.completeEmailVerification(latestRegistration(number2), true, false).result());
    }

    @Test
    void bulkApproveNeverLinksWithoutTheSideBySideCheck() {
        Setup s = setup("bk");
        String number = "BK-" + s.t().tag;
        record(s, number, null);
        register(s, number, "stu-bk-" + s.t().tag + "@test.local");
        StudentRegistration linked = latestRegistration(number);
        assertNotNull(RegistrationController.bulkVerifyProblem(linked));
        assertTrue(RegistrationController.bulkVerifyProblem(linked).contains("Compare and link"));
        assertNull(RegistrationController.bulkVerifyProblem(s.t().registration(s.c(), s.sem(), StudentRegistration.PENDING)));
    }

    @Test
    void rejectingALinkedRegistrationLeavesTheRecordUnchanged() {
        Setup s = setup("rj");
        String number = "RJ-" + s.t().tag;
        Student r = record(s, number, null);
        register(s, number, "stu-rj-" + s.t().tag + "@test.local");
        StudentRegistration reg = latestRegistration(number);
        registrationEmails.completeEmailVerification(reg, true, false);
        registrationService.reject(reg, "Not my student");
        fresh(r);
        assertEquals(Student.NOT_REGISTERED, r.getAccountState());
        assertNull(r.getEmail());
        assertEquals("Recordlast", r.getLastname());
    }

    @Test
    void otherCoordinatorsArchivedOrRegisteredRecordsAreNotLinked() {
        Setup s = setup("ox");
        // Record ng ibang coordinator sa parehong semester
        Coordinator other = s.t().coordinator("ox2");
        Student foreign = s.t().student(other, s.sem(), "OX1-" + s.t().tag, "For Approval", null);
        foreign.setEmail(null);
        foreign.setAccountState(Student.NOT_REGISTERED);
        // Naka-archive na record
        Student archived = record(s, "OX2-" + s.t().tag, null);
        archived.setIsArchived(true);
        em.flush();
        for (String number : List.of("OX1-" + s.t().tag, "OX2-" + s.t().tag)) {
            ResponseEntity<?> res = register(s, number, "ox-" + UUID.randomUUID() + "@test.local");
            assertEquals(409, res.getStatusCode().value(), number);
        }

        // Nagkaroon na ng account ang record bago ang pag-verify
        String number = "OX3-" + s.t().tag;
        Student r = record(s, number, null);
        register(s, number, "ox3-" + s.t().tag + "@test.local");
        StudentRegistration reg = latestRegistration(number);
        registrationEmails.completeEmailVerification(reg, true, false);
        r.setAccountState(Student.REGISTERED);
        r.setEmail("taken-" + s.t().tag + "@test.local");
        em.flush();
        ActionException e = assertThrows(ActionException.class, () -> registrationService.verify(reg));
        assertEquals(409, e.getStatus());
    }

    // ---------------------------------------------------------------------
    // MOA
    // ---------------------------------------------------------------------

    @Test
    void moaStateBoundaries() {
        LocalDate today = LocalDate.of(2026, 12, 3);
        assertEquals(MoaStatus.EXPIRED, MoaStatus.state(MoaStatus.daysLeft("2026-12-02", today), 60));
        assertEquals(MoaStatus.EXPIRING, MoaStatus.state(MoaStatus.daysLeft("2026-12-03", today), 60));
        assertEquals(MoaStatus.EXPIRING, MoaStatus.state(MoaStatus.daysLeft("2026-12-04", today), 60));
        assertEquals(MoaStatus.EXPIRING, MoaStatus.state(MoaStatus.daysLeft("2027-01-31", today), 59));
        assertEquals(MoaStatus.EXPIRING, MoaStatus.state(MoaStatus.daysLeft("2027-02-01", today), 60));   // 60 days
        assertEquals(MoaStatus.VALID, MoaStatus.state(MoaStatus.daysLeft("2027-02-02", today), 60));      // 61 days
        assertEquals(MoaStatus.NONE, MoaStatus.state(MoaStatus.daysLeft(null, today), 60));
        assertEquals(MoaStatus.NONE, MoaStatus.state(MoaStatus.daysLeft("Dec 1, 2026", today), 60));
        assertEquals("Expired 1 day ago", MoaStatus.label(-1, 60));
        assertEquals("Expires today", MoaStatus.label(0, 60));
        assertEquals("Expires tomorrow", MoaStatus.label(1, 60));
        assertEquals("Expires in 12 days", MoaStatus.label(12, 60));
        assertNull(MoaStatus.label(61, 60));
        assertEquals(60, MoaStatus.warningDays(6));
        assertEquals(7, MoaStatus.warningDays(7));
        assertEquals(180, MoaStatus.warningDays(180));
        assertEquals(60, MoaStatus.warningDays(181));
    }

    @Test
    void manilaDateIsUsedNotTheServerClock() {
        // 2026-12-03 16:30 UTC = 2026-12-04 00:30 sa Manila: isang MOA na natapos noong Dec 3 ay "Expired 1 day ago"
        LocalDate manila = java.time.ZonedDateTime.of(2026, 12, 3, 16, 30, 0, 0, java.time.ZoneOffset.UTC)
                .withZoneSameInstant(MoaStatus.ZONE).toLocalDate();
        assertEquals(LocalDate.of(2026, 12, 4), manila);
        assertEquals("Expired 1 day ago", MoaStatus.label(MoaStatus.daysLeft("2026-12-03", manila), 60));
    }

    @Test
    void warningDaysSettingAndListingFilterAndCounts() {
        Setup s = setup("moa");
        assertEquals(400, settings.moaWarningDays(new CoordinatorSettingsController.MoaWarning(6), auth(s.c())).getStatusCode().value());
        assertEquals(400, settings.moaWarningDays(new CoordinatorSettingsController.MoaWarning(181), auth(s.c())).getStatusCode().value());
        assertEquals(200, settings.moaWarningDays(new CoordinatorSettingsController.MoaWarning(30), auth(s.c())).getStatusCode().value());
        assertEquals(30, em.find(Coordinator.class, s.c().getId()).getMoaWarningDays());

        Company co = s.t().company(s.c(), s.sem(), "Moa Co " + s.t().tag);
        LocalDate today = MoaStatus.today();
        Department expired = s.t().department(co, "Expired");
        expired.setMoaExpiration(today.minusDays(1).toString());
        Department soon = s.t().department(co, "Soon");
        soon.setMoaExpiration(today.plusDays(30).toString());
        Department later = s.t().department(co, "Later");
        later.setMoaExpiration(today.plusDays(31).toString());
        s.t().department(co, "None");
        em.flush();
        em.clear();

        ResponseEntity<?> all = listing.list(s.sem().getId(), null, "active", null, null, null, null, null, false,
                null, 1, 50, auth(s.c()));
        CompanyListingService.Page page = (CompanyListingService.Page) all.getBody();
        assertNotNull(page);
        assertEquals(30, page.moaWarningDays());
        assertEquals(1, page.moaExpiring());
        assertEquals(1, page.moaExpired());
        Map<String, String> state = new java.util.HashMap<>();
        page.rows().forEach(r -> state.put(r.department(), r.moaState()));
        assertEquals(Map.of("Expired", "expired", "Soon", "expiring", "Later", "valid", "None", "none"), state);

        CompanyListingService.Page onlySoon = (CompanyListingService.Page) listing.list(s.sem().getId(), null, "active",
                null, null, null, null, null, false, "expiring", 1, 50, auth(s.c())).getBody();
        assertEquals(List.of("Soon"), onlySoon.rows().stream().map(CompanyListingService.Row::department).toList());
    }

    // ---------------------------------------------------------------------
    // Skills
    // ---------------------------------------------------------------------

    @Test
    void companySkillsLimitsAndStaleCheck() {
        Setup s = setup("sk");
        Company co = s.t().company(s.c(), s.sem(), "Skill Co " + s.t().tag);
        em.flush();
        ResponseEntity<?> ok = listing.skills(new CompanyListingController.SkillsBody(co.getId(),
                List.of("React JS", "reactjs", " Excel "), List.of()), auth(s.c()));
        assertEquals(200, ok.getStatusCode().value(), String.valueOf(ok.getBody()));
        assertEquals(List.of("React JS", "Excel"), ((Map<?, ?>) ok.getBody()).get("skills"));

        // Nakita ng user ang lumang listahan: 409 STALE
        ResponseEntity<?> stale = listing.skills(new CompanyListingController.SkillsBody(co.getId(),
                List.of("Excel"), List.of()), auth(s.c()));
        assertEquals(409, stale.getStatusCode().value());
        assertEquals("STALE", ((Map<?, ?>) stale.getBody()).get("code"));

        ResponseEntity<?> semi = listing.skills(new CompanyListingController.SkillsBody(co.getId(),
                List.of("Excel", "C; " + s.t().tag), List.of("Excel", "React JS")), auth(s.c()));
        assertEquals(400, semi.getStatusCode().value());
        ResponseEntity<?> tooLong = listing.skills(new CompanyListingController.SkillsBody(co.getId(),
                List.of("x".repeat(41)), List.of("Excel", "React JS")), auth(s.c()));
        assertEquals(400, tooLong.getStatusCode().value());

        List<String> thirtyOne = new java.util.ArrayList<>();
        for (int i = 0; i < 31; i++) thirtyOne.add("Skill" + i + s.t().tag);
        ResponseEntity<?> many = listing.skills(new CompanyListingController.SkillsBody(co.getId(), thirtyOne,
                List.of("Excel", "React JS")), auth(s.c()));
        assertEquals(400, many.getStatusCode().value());
        assertEquals("A company can have up to 30 skills.", many.getBody());
        // Ang dating mas marami sa 30 ay puwedeng magbawas lang
        assertNull(skills.companyProblem(thirtyOne.subList(0, 31), 35));
        assertNotNull(skills.companyProblem(thirtyOne, 30));

        Coordinator other = s.t().coordinator("sk2");
        assertEquals(403, listing.skills(new CompanyListingController.SkillsBody(co.getId(), List.of("Excel"), null),
                auth(other)).getStatusCode().value());
        co.setIsArchived(true);
        em.flush();
        assertEquals(409, listing.skills(new CompanyListingController.SkillsBody(co.getId(), List.of("Excel"), null),
                auth(s.c())).getStatusCode().value());
    }

    @Test
    void skillsExportIsOneCellSeparatedBySemicolons() throws Exception {
        Setup s = setup("ex");
        Company co = s.t().company(s.c(), s.sem(), "Export Co " + s.t().tag);
        s.t().department(co, "IT");
        em.flush();
        skills.setCompanySkills(co, List.of("Excel", "Encoding"));
        em.flush();
        em.clear();
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        List<CompanyListingService.Row> rows = listingService.rows(
                ((com.iodev.practicum.dto.CompanyManagementDtos.CompaniesResponse)
                        companiesList(s)).companies(), new CompanyListingService.Filter(null, "active", null, null, null,
                        null, null, false));
        CompanyListingControllerAccess.csv(rows, List.of("company", "skills"), out);
        String csv = out.toString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(csv.contains("Excel; Encoding") || csv.contains("Encoding; Excel"), csv);
    }

    @Autowired private com.iodev.practicum.controller.CompanyManagementController companyManagement;

    private Object companiesList(Setup s) {
        return companyManagement.list(s.sem().getId(), auth(s.c())).getBody();
    }

    // ---------------------------------------------------------------------
    // Detalye ng hiling
    // ---------------------------------------------------------------------

    @Test
    void requestDetailsAreScopedAndMaskTheIdNumber() {
        Setup s = setup("rq");
        Company co = s.t().company(s.c(), s.sem(), "Request Co " + s.t().tag);
        co.setImsupCompEvidIdentity("Driver's license");
        co.setImsupCompEvidIdentityNo("N01-23-456789");
        Department d = s.t().department(co, "Ops");
        d.setStatus("pending");
        em.flush();
        ResponseEntity<?> res = requests.detail(d.getId(), auth(s.c()));
        assertEquals(200, res.getStatusCode().value());
        CompanyRequestController.RequestDetail detail = (CompanyRequestController.RequestDetail) res.getBody();
        assertNotNull(detail);
        assertEquals("pending", detail.status());
        assertTrue(detail.company().idNumberMasked().endsWith("6789"));
        assertFalse(detail.company().idNumberMasked().contains("N01"));
        Coordinator other = s.t().coordinator("rq2");
        assertEquals(403, requests.detail(d.getId(), auth(other)).getStatusCode().value());
    }
}

package com.iodev.practicum.service;

import com.iodev.practicum.config.VerifyAfterSetupBackfill;
import com.iodev.practicum.mail.MailProvider;
import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.service.google.GoogleAuthException;
import com.iodev.practicum.service.google.GoogleIdentity;
import com.iodev.practicum.service.google.GoogleSignInService;
import com.iodev.practicum.util.DefaultPassword;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 22: pag-verify ng account pagkatapos ng unang setup (import lang). Sa totoong HTTP (buong filter chain, totoong
 * JWT). Bawat cell ng sign-in matrix sa parehong mode, ang dalawang daloy, ang override ng coordinator, bulk, ang
 * buhay ng link, mga hangganan, paglipat ng mode, isang-email na tuntunin, backfill at padala. Gawa-gawang datos lang;
 * naka-rollback lahat.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Batch22VerificationTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private PasswordEncoder encoder;
    @Autowired private PrivacySettings privacy;
    @Autowired private EmailTokenService tokens;
    @Autowired private StudentVerificationService verification;
    @Autowired private PasswordResetService passwordReset;
    @Autowired private GoogleSignInService google;
    @Autowired private MailService mail;
    @Autowired private VerifyAfterSetupBackfill backfill;

    private final JsonMapper json = JsonMapper.builder().build();
    private static final String OWN = "my-own-pass-22";
    private static final AtomicInteger IP = new AtomicInteger(1);

    // ------------------------------------------------------------------ mundo

    private record World(TestData t, Semester sem, Coordinator c) {}

    private World world(String mode) {
        TestData t = new TestData(em);
        Coordinator c = t.coordinator("b22");
        c.setRegistrationVerification(mode);
        em.flush();
        return new World(t, t.semester("B22 " + t.tag), c);
    }

    private enum S { NOT_REGISTERED, IMPORTED, IMPORTED_EXPIRED, TEMP, TEMP_EXPIRED, VERIFY_EMAIL, AWAITING_APPROVAL,
        REGISTERED, DISABLED_WAITING, ARCHIVED_WAITING }

    private int seq = 0;

    /** Student sa kalagayang ito. Default password = DefaultPassword.of; sariling password = OWN. */
    private Student make(World w, S state) {
        String id = "22-" + (seq++) + "-" + w.t().tag;
        Student s = w.t().student(w.c(), w.sem(), id, "For Approval", null);
        s.setFirstname("Maria Clara");
        s.setLastname("Santos");
        s.setEmail(id.toLowerCase() + "@b22.test");
        s.setTemporaryPassword(null);
        LocalDateTime now = LocalDateTime.now();
        String def = encoder.encode(DefaultPassword.of(s));
        switch (state) {
            case NOT_REGISTERED -> { s.setAccountState(Student.NOT_REGISTERED); s.setEmail(null); s.setPassword(def); }
            case IMPORTED, IMPORTED_EXPIRED -> {
                s.setAccountState(Student.IMPORTED);
                s.setVerifyAfterSetup(true);
                s.setMustChangePassword(true);
                s.setPassword(def);
                s.setDefaultPasswordExpiresAt(state == S.IMPORTED ? now.plusDays(30) : now.minusDays(1));
            }
            case TEMP, TEMP_EXPIRED -> {
                s.setAccountState(Student.REGISTERED);
                s.setMustChangePassword(true);
                s.setPassword(def);
                s.setEmailVerifiedAt(now.minusDays(9));
                s.setDefaultPasswordExpiresAt(state == S.TEMP ? now.plusDays(30) : now.minusDays(1));
            }
            case REGISTERED -> {
                s.setAccountState(Student.REGISTERED);
                s.setPassword(encoder.encode(OWN));
                s.setSetupCompletedAt(now.minusDays(2));
                s.setEmailVerifiedAt(now.minusDays(2));
            }
            default -> {
                // naghihintay: tapos na ang setup (sariling password), hindi pa verified
                s.setAccountState(state == S.AWAITING_APPROVAL ? Student.AWAITING_APPROVAL : Student.VERIFY_EMAIL);
                s.setVerifyAfterSetup(true);
                s.setPassword(encoder.encode(OWN));
                s.setSetupCompletedAt(now.minusHours(2));
                s.setRegisteredAt(null);
                if (state == S.DISABLED_WAITING) { s.setDisabledAt(now); s.setDisabledReason("Wrong class"); }
                if (state == S.ARCHIVED_WAITING) s.setIsArchived(true);
            }
        }
        em.flush();
        return s;
    }

    private Student reload(Student s) {
        em.flush();
        em.clear();
        return em.find(Student.class, s.getId());
    }

    // ------------------------------------------------------------------ HTTP

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        String ip = "10.22." + (IP.get() / 250) + "." + (IP.getAndIncrement() % 250);
        req.with(r -> { r.setRemoteAddr(ip); return r; });
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req).andReturn();
    }

    private static int code(MvcResult r) { return r.getResponse().getStatus(); }

    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(); }

    private JsonNode body(MvcResult r) throws Exception { return json.readTree(text(r)); }

    private MvcResult login(String id, String password) throws Exception {
        return send(post("/api/auth/student/login"), null, Map.of("email", id, "password", password));
    }

    private boolean isSession(MvcResult r) throws Exception {
        return code(r) == 200 && body(r).has("token") && !body(r).get("token").isNull();
    }

    private boolean isSetup(MvcResult r) throws Exception {
        return code(r) == 200 && body(r).has("setupToken");
    }

    private boolean isWaiting(MvcResult r, String mode) throws Exception {
        return code(r) == 200 && body(r).path("waiting").asBoolean() && body(r).has("waitingToken")
                && mode.equals(body(r).path("mode").asString()) && !body(r).has("token");
    }

    private String coord(World w) {
        return jwt.generateToken(w.c().getUser().getEmail());
    }

    private Map<String, Object> setupBody(String email) {
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("newPassword", OWN);
        b.put("confirmPassword", OWN);
        b.put("email", email);
        b.put("privacyAccepted", true);
        b.put("privacyVersion", privacy.getNoticeVersion());
        return b;
    }

    /** Default password → setup token → Finish setup; ibinabalik ang sagot ng setup */
    private MvcResult finishSetup(Student s, String email) throws Exception {
        MvcResult l = login(s.getStudentNumber(), DefaultPassword.of(s));
        assertTrue(isSetup(l), text(l));
        return send(post("/api/auth/student/setup"), body(l).get("setupToken").asString(), setupBody(email));
    }

    private long openLinks(Student s) {
        return em.createQuery("select count(t) from EmailToken t where t.subjectType = 'STUDENT' and t.subjectId = :id "
                        + "and t.purpose = 'VERIFY_SETUP' and t.usedAt is null", Long.class)
                .setParameter("id", s.getId()).getSingleResult();
    }

    private long events(Student s, String type) {
        return em.createQuery("select count(e) from StudentAccountEvent e where e.studentId = :id and e.type = :t", Long.class)
                .setParameter("id", s.getId()).setParameter("t", type).getSingleResult();
    }

    /** Isang bagong link na alam natin ang raw (ang dating link ng student ay sarado na) */
    private String link(Student s) {
        String raw = tokens.issue(EmailToken.VERIFY_SETUP, EmailToken.STUDENT, s.getId(), s.getEmail(), StudentVerificationService.LINK_VALID);
        // Ang bulk update (pagsara ng luma) ay hindi nakikita ng naka-cache na entity sa iisang test transaction
        em.flush();
        em.clear();
        return raw;
    }

    private String checkLink(String raw) throws Exception {
        return body(send(post("/api/public/account-verify/check"), null, Map.of("token", raw))).get("state").asString();
    }

    private String confirmLink(String raw) throws Exception {
        return body(send(post("/api/public/account-verify/confirm"), null, Map.of("token", raw))).get("result").asString();
    }

    private String waitingToken(Student s) throws Exception {
        MvcResult r = login(s.getStudentNumber(), OWN);
        assertEquals(200, code(r), text(r));
        return body(r).get("waitingToken").asString();
    }

    // ================================================================== daloy

    @Test
    void emailFlowSetupThenLinkThenSession() throws Exception {
        World w = world(Coordinator.VERIFY_EMAIL);
        Student s = make(w, S.IMPORTED);
        String email = "maria." + w.t().tag + "@b22.test";

        MvcResult done = finishSetup(s, email);
        assertTrue(isWaiting(done, "EMAIL"), text(done));
        assertTrue(body(done).get("linkSent").asBoolean());
        assertEquals(MailService.mask(email), body(done).get("email").asString());

        Student r = reload(s);
        assertEquals(Student.VERIFY_EMAIL, r.getAccountState());
        assertNull(r.getEmailVerifiedAt());
        assertNotNull(r.getVerifyLinkSentAt());
        assertEquals(1, openLinks(r));
        EmailToken t = em.createQuery("select t from EmailToken t where t.subjectId = :id and t.purpose = 'VERIFY_SETUP'", EmailToken.class)
                .setParameter("id", s.getId()).getSingleResult();
        long hours = Duration.between(LocalDateTime.now(), t.getExpiresAt()).toHours();
        assertTrue(hours >= 47 && hours <= 48, "48 h link: " + hours);
        assertEquals(1, events(r, StudentAccountEvent.SETUP_COMPLETED));
        assertEquals(1, events(r, StudentAccountEvent.VERIFY_LINK_SENT));

        // Sign in habang naghihintay: screen lang, walang session
        MvcResult again = login(s.getStudentNumber(), OWN);
        assertTrue(isWaiting(again, "EMAIL"), text(again));
        String w1 = body(again).get("waitingToken").asString();
        assertEquals(200, code(send(get("/api/auth/student/waiting"), w1, null)));
        assertNotEquals(200, code(send(get("/api/student/me"), w1, null)), "waiting token is never a session");

        // Ang link, mula sa ibang device (walang login): check ay hindi gumagamit; confirm lang
        String raw = link(r);
        assertEquals("VALID", checkLink(raw));
        JsonNode checked = body(send(post("/api/public/account-verify/check"), null, Map.of("token", raw)));
        assertEquals("Maria Clara", checked.get("firstName").asString());
        assertEquals("S.", checked.get("lastInitial").asString());
        assertEquals("VALID", checkLink(raw), "check doesn't use the link");
        assertEquals("VERIFIED", confirmLink(raw));
        assertEquals("ALREADY_VERIFIED", confirmLink(raw));

        r = reload(s);
        assertEquals(Student.REGISTERED, r.getAccountState());
        assertEquals(Student.METHOD_EMAIL, r.getVerificationMethod());
        assertNotNull(r.getVerifiedAt());
        assertNull(r.getVerifiedBy());
        assertNotNull(r.getEmailVerifiedAt(), "the link proves the address");
        assertEquals(1, events(r, StudentAccountEvent.EMAIL_VERIFIED));

        assertTrue(isSession(login(s.getStudentNumber(), OWN)));
        assertTrue(isSession(login(email, OWN)));
        assertEquals(401, code(send(get("/api/auth/student/waiting"), w1, null)), "old waiting token dies");
    }

    @Test
    void manualFlowNoEmailCoordinatorVerifies() throws Exception {
        World w = world(Coordinator.VERIFY_MANUAL);
        Student s = make(w, S.IMPORTED);
        MvcResult done = finishSetup(s, "ana." + w.t().tag + "@b22.test");
        assertTrue(isWaiting(done, "MANUAL"), text(done));
        assertFalse(body(done).get("linkSent").asBoolean());

        Student r = reload(s);
        assertEquals(Student.AWAITING_APPROVAL, r.getAccountState());
        assertEquals(0, openLinks(r));
        assertNull(r.getVerifyLinkSentAt());
        long unread = em.createQuery("select count(n) from CoordinatorNotification n where n.coordinatorId = :c "
                        + "and n.readAt is null and n.title like 'Waiting for your verification%'", Long.class)
                .setParameter("c", w.c().getId()).getSingleResult();
        assertEquals(1, unread, "manual mode: the coordinator is told (unread)");

        assertTrue(isWaiting(login(s.getStudentNumber(), OWN), "MANUAL"));
        String wt = waitingToken(s);
        assertEquals(409, code(send(post("/api/auth/student/waiting/resend"), wt, null)), "no email in manual mode");

        MvcResult v = send(post("/api/coordinator/student-management/" + s.getId() + "/verify"), coord(w), null);
        assertEquals(200, code(v), text(v));
        r = reload(s);
        assertEquals(Student.REGISTERED, r.getAccountState());
        assertEquals(Student.METHOD_MANUAL, r.getVerificationMethod());
        assertEquals(w.c().getUser().getId(), r.getVerifiedBy());
        assertNull(r.getEmailVerifiedAt(), "manual verify doesn't confirm the email");
        assertEquals(1, events(r, StudentAccountEvent.VERIFIED_MANUALLY));
        assertTrue(isSession(login(s.getStudentNumber(), OWN)));
        assertEquals(401, code(send(get("/api/auth/student/waiting"), wt, null)));
    }

    @Test
    void onlyImportedStudentsWaitOtherPathsGetASessionAsBefore() throws Exception {
        for (String mode : List.of(Coordinator.VERIFY_EMAIL, Coordinator.VERIFY_MANUAL)) {
            World w = world(mode);
            // Add student with login / Give login = flag 0; dati nang IMPORTED na walang flag = null
            Student added = make(w, S.IMPORTED);
            added.setVerifyAfterSetup(false);
            Student legacy = make(w, S.IMPORTED);
            legacy.setVerifyAfterSetup(null);
            Student temp = make(w, S.TEMP);
            em.flush();
            for (Student s : List.of(added, legacy, temp)) {
                MvcResult done = finishSetup(s, null == s.getEmail() ? "x" + s.getId() + "@b22.test" : s.getEmail());
                assertTrue(isSession(done), mode + " " + s.getStudentNumber() + ": " + text(done));
                assertEquals(Student.REGISTERED, reload(s).getAccountState());
            }

            // Give login (HTTP) → flag 0
            Student nr = make(w, S.NOT_REGISTERED);
            MvcResult g = send(post("/api/coordinator/student-management/" + nr.getId() + "/create-account"), coord(w),
                    Map.of("email", "given." + nr.getId() + "@b22.test"));
            assertEquals(200, code(g), text(g));
            assertEquals(Boolean.FALSE, reload(nr).getVerifyAfterSetup());
            assertTrue(isSession(finishSetup(reload(nr), "given." + nr.getId() + "@b22.test")), "give login: no verification");

            // Reset password ng naghihintay → setup ulit → session (Q11)
            Student waiting = make(w, Coordinator.VERIFY_MANUAL.equals(mode) ? S.AWAITING_APPROVAL : S.VERIFY_EMAIL);
            String wt = waitingToken(waiting);
            if (Coordinator.VERIFY_EMAIL.equals(mode)) link(waiting);
            MvcResult reset = send(post("/api/coordinator/student-management/" + waiting.getId() + "/reset-password"), coord(w), null);
            assertEquals(200, code(reset), text(reset));
            Student r = reload(waiting);
            assertEquals(Student.IMPORTED, r.getAccountState());
            assertEquals(Boolean.FALSE, r.getVerifyAfterSetup());
            assertEquals(0, openLinks(r), "reset closes the link");
            assertEquals(401, code(send(get("/api/auth/student/waiting"), wt, null)), "reset ends the waiting token");
            assertTrue(isSession(finishSetup(r, r.getEmail())), "after a reset: no verification");
        }
    }

    // ================================================================== sign-in matrix

    @Test
    void fullSignInMatrixInBothModes() throws Exception {
        for (String mode : List.of(Coordinator.VERIFY_EMAIL, Coordinator.VERIFY_MANUAL)) {
            World w = world(mode);
            Map<S, Student> st = new EnumMap<>(S.class);
            for (S x : S.values()) st.put(x, make(w, x));
            String wantMode = mode;

            for (S x : S.values()) {
                Student s = st.get(x);
                String cell = mode + " " + x + " ";
                String def = DefaultPassword.of(s);
                MvcResult idDef = login(s.getStudentNumber(), def);
                MvcResult idOwn = login(s.getStudentNumber(), OWN);
                MvcResult emOwn = s.getEmail() == null ? null : login(s.getEmail(), OWN);
                MvcResult emDef = s.getEmail() == null ? null : login(s.getEmail(), def);
                switch (x) {
                    case NOT_REGISTERED -> {
                        assertEquals(401, code(idDef), cell);
                        assertEquals(401, code(idOwn), cell);
                    }
                    case IMPORTED, TEMP -> {
                        assertTrue(isSetup(idDef), cell + text(idDef));
                        assertEquals(401, code(idOwn), cell);
                        assertEquals(401, code(emOwn), cell);
                        assertTrue(isSetup(emDef), cell);
                    }
                    case IMPORTED_EXPIRED, TEMP_EXPIRED -> {
                        assertEquals(403, code(idDef), cell);
                        assertTrue(text(idDef).contains("expired"), cell);
                        assertEquals(401, code(idOwn), cell);
                        assertEquals(403, code(emDef), cell);
                    }
                    case VERIFY_EMAIL, AWAITING_APPROVAL -> {
                        // Ang mode ang nasusunod (hal. VERIFY_EMAIL sa Manual = naghihintay sa coordinator)
                        assertTrue(isWaiting(idOwn, wantMode), cell + text(idOwn));
                        assertTrue(isWaiting(emOwn, wantMode), cell + text(emOwn));
                        assertEquals(403, code(idDef), cell + "default after setup");
                        assertTrue(text(idDef).contains("already used"), cell);
                        assertEquals(403, code(emDef), cell);
                        assertEquals(401, code(login(s.getStudentNumber(), "wrong-pass-1")), cell);
                        String want = Coordinator.VERIFY_MANUAL.equals(mode) ? Student.AWAITING_APPROVAL : Student.VERIFY_EMAIL;
                        assertEquals(want, reload(s).getAccountState(), cell + "state follows the mode");
                    }
                    case REGISTERED -> {
                        assertTrue(isSession(idOwn), cell);
                        assertTrue(isSession(emOwn), cell);
                        assertEquals(401, code(emDef) == 403 ? 401 : code(emDef), cell);
                    }
                    case DISABLED_WAITING -> {
                        assertEquals(403, code(idOwn), cell);
                        assertTrue(text(idOwn).contains("disabled"), cell);
                        assertEquals(403, code(emOwn), cell);
                    }
                    case ARCHIVED_WAITING -> {
                        assertEquals(403, code(idOwn), cell);
                        assertTrue(text(idOwn).contains("archived"), cell);
                        assertEquals(403, code(emOwn), cell);
                    }
                }

                // Forgot password: mail lang sa Registered na may kumpirmadong email
                if (s.getEmail() != null) {
                    passwordReset.forgot(s.getEmail());
                    long resetLinks = em.createQuery("select count(t) from EmailToken t where t.subjectId = :id "
                            + "and t.subjectType = 'STUDENT' and t.purpose = 'PASSWORD_RESET'", Long.class)
                            .setParameter("id", s.getId()).getSingleResult();
                    assertEquals(x == S.REGISTERED ? 1 : 0, resetLinks, cell + "forgot");
                }

                // Google: ang naghihintay ay hindi kailanman pumapasok
                if (x == S.VERIFY_EMAIL || x == S.AWAITING_APPROVAL) {
                    Student g = reload(s);
                    g.setEmailVerifiedAt(LocalDateTime.now());
                    em.flush();
                    GoogleAuthException e = assertThrows(GoogleAuthException.class,
                            () -> google.signIn(new GoogleIdentity("g22-" + s.getId(), s.getEmail(), true, "M", "S", "n")), cell);
                    assertEquals(Coordinator.VERIFY_MANUAL.equals(mode) ? GoogleSignInService.COORDINATOR_FIRST
                            : GoogleSignInService.VERIFY_FIRST, e.getMessage(), cell + "google");
                    g = reload(s);
                    g.setEmailVerifiedAt(null);
                    em.flush();
                }

                // Lumang session JWT: tanging Registered lang ang pumapasok
                MvcResult me = send(get("/api/student/me"), s.getEmail() == null ? "x" : jwt.generateToken(s.getEmail()), null);
                assertEquals(x == S.REGISTERED, code(me) == 200, cell + "old session " + code(me));
            }
        }
    }

    @Test
    void eachTokenReachesOnlyItsOwnEndpoints() throws Exception {
        World w = world(Coordinator.VERIFY_EMAIL);
        Student imported = make(w, S.IMPORTED);
        Student waiting = make(w, S.VERIFY_EMAIL);
        Student registered = make(w, S.REGISTERED);
        String setupToken = body(login(imported.getStudentNumber(), DefaultPassword.of(imported))).get("setupToken").asString();
        String wt = waitingToken(waiting);
        String session = jwt.generateToken(registered.getEmail());

        assertEquals(401, code(send(get("/api/auth/student/waiting"), setupToken, null)), "S on waiting");
        assertEquals(401, code(send(get("/api/auth/student/setup"), wt, null)), "W on setup");
        assertEquals(401, code(send(post("/api/auth/student/setup"), wt, setupBody("x@b22.test"))), "W on setup POST");
        assertEquals(401, code(send(get("/api/auth/student/waiting"), session, null)), "session on waiting");
        assertEquals(401, code(send(get("/api/auth/student/setup"), session, null)), "session on setup");
        for (String path : List.of("/api/student/me", "/api/student/requirements", "/api/student/notifications")) {
            assertNotEquals(200, code(send(get(path), wt, null)), "W on " + path);
            assertNotEquals(200, code(send(get(path), setupToken, null)), "S on " + path);
        }
        assertEquals(200, code(send(get("/api/auth/student/waiting"), wt, null)));
        assertNotEquals(200, code(send(get("/api/coordinator/settings/verification"), wt, null)));
    }

    @Test
    void waitingTokenDiesOnVerifyResetDisableArchiveAndCoordinatorEmailChange() throws Exception {
        World w = world(Coordinator.VERIFY_EMAIL);
        String c = coord(w);
        Map<String, String> actions = new LinkedHashMap<>();
        actions.put("verify", "/verify");
        actions.put("reset", "/reset-password");
        actions.put("disable", "/disable");
        actions.put("archive", "/archive");
        actions.put("email", "/verify-email");
        for (var a : actions.entrySet()) {
            Student s = make(w, S.VERIFY_EMAIL);
            String wt = waitingToken(s);
            link(s);
            assertEquals(200, code(send(get("/api/auth/student/waiting"), wt, null)));
            MvcResult r = switch (a.getKey()) {
                case "email" -> send(patch("/api/coordinator/student-management/" + s.getId() + "/verify-email"), c,
                        Map.of("email", "new." + s.getId() + "@b22.test", "sendLink", false));
                case "disable" -> send(post("/api/coordinator/student-management/" + s.getId() + "/disable"), c, Map.of("reason", ""));
                case "archive" -> send(patch("/api/coordinator/student-management/" + s.getId() + "/archive?archived=true"), c, null);
                default -> send(post("/api/coordinator/student-management/" + s.getId() + a.getValue()), c, null);
            };
            assertTrue(code(r) < 300, a.getKey() + ": " + code(r) + " " + text(r));
            assertEquals(401, code(send(get("/api/auth/student/waiting"), wt, null)), a.getKey());
            assertEquals(0, openLinks(reload(s)), a.getKey() + " closes the link");
        }
        // Ang student mismo ang nagpalit ng email: buhay pa ang token, bagong link
        Student s = make(w, S.VERIFY_EMAIL);
        String wt = waitingToken(s);
        MvcResult ch = send(post("/api/auth/student/waiting/email"), wt, Map.of("email", "fixed." + s.getId() + "@b22.test"));
        assertEquals(200, code(ch), text(ch));
        assertTrue(body(ch).get("linkSent").asBoolean());
        assertEquals(200, code(send(get("/api/auth/student/waiting"), wt, null)));
        assertEquals("fixed." + s.getId() + "@b22.test", reload(s).getEmail());
        assertEquals(1, openLinks(reload(s)));
        assertEquals(1, events(s, StudentAccountEvent.VERIFY_EMAIL_CHANGED));
    }

    // ================================================================== override

    @Test
    void coordinatorCanVerifyInBothModesAndGetsClearRefusals() throws Exception {
        for (String mode : List.of(Coordinator.VERIFY_EMAIL, Coordinator.VERIFY_MANUAL)) {
            World w = world(mode);
            String c = coord(w);
            Student a = make(w, S.VERIFY_EMAIL);
            String raw = link(a);
            MvcResult v = send(post("/api/coordinator/student-management/" + a.getId() + "/verify"), c, null);
            assertEquals(200, code(v), mode + text(v));
            Student r = reload(a);
            assertEquals(Student.REGISTERED, r.getAccountState());
            assertNull(r.getEmailVerifiedAt(), mode);
            assertEquals(0, openLinks(r), "manual verify closes the link (Q4)");
            assertEquals("ALREADY_VERIFIED", checkLink(raw));

            assertEquals("Already verified.", text(send(post("/api/coordinator/student-management/" + a.getId() + "/verify"), c, null)));
            Student imp = make(w, S.IMPORTED);
            assertEquals(StudentVerificationService.NOT_SET_UP,
                    text(send(post("/api/coordinator/student-management/" + imp.getId() + "/verify"), c, null)));
            Student arch = make(w, S.ARCHIVED_WAITING);
            assertEquals("Restore the student first.", text(send(post("/api/coordinator/student-management/" + arch.getId() + "/verify"), c, null)));
            Student dis = make(w, S.DISABLED_WAITING);
            assertEquals("Enable the student first.", text(send(post("/api/coordinator/student-management/" + dis.getId() + "/verify"), c, null)));

            // Ibang coordinator: 403, walang nagbabago
            World other = world(mode);
            Student foreign = make(other, S.AWAITING_APPROVAL);
            assertEquals(403, code(send(post("/api/coordinator/student-management/" + foreign.getId() + "/verify"), c, null)));
            assertEquals(Student.AWAITING_APPROVAL, reload(foreign).getAccountState());
        }
    }

    // ================================================================== bulk

    @Test
    void bulkVerifyAndResendWithMixedAndForeignIds() throws Exception {
        World w = world(Coordinator.VERIFY_EMAIL);
        World other = world(Coordinator.VERIFY_EMAIL);
        Student a = make(w, S.VERIFY_EMAIL);
        Student b = make(w, S.AWAITING_APPROVAL);
        Student reg = make(w, S.REGISTERED);
        Student imp = make(w, S.IMPORTED);
        Student foreign = make(other, S.VERIFY_EMAIL);
        long missing = 987_654_321L;

        MvcResult r = send(post("/api/coordinator/student-management/bulk/verify"), coord(w),
                Map.of("ids", List.of(a.getId(), b.getId(), reg.getId(), imp.getId(), foreign.getId(), missing)));
        assertEquals(200, code(r), text(r));
        JsonNode res = body(r);
        assertEquals(2, res.get("done").asInt());
        Map<Long, JsonNode> items = new HashMap<>();
        for (JsonNode i : res.get("results")) items.put(i.get("id").asLong(), i);
        assertTrue(items.get(a.getId()).get("ok").asBoolean());
        assertTrue(items.get(b.getId()).get("ok").asBoolean());
        assertTrue(items.get(reg.getId()).get("reason").asString().contains("already verified"), items.get(reg.getId()).toString());
        assertTrue(items.get(imp.getId()).get("reason").asString().contains("hasn't finished"));
        assertEquals("Not your student.", items.get(foreign.getId()).get("reason").asString());
        assertTrue(items.get(foreign.getId()).get("name").isNull(), "foreign names are never shown");
        assertEquals("Student not found.", items.get(missing).get("reason").asString());
        assertEquals(Student.VERIFY_EMAIL, reload(foreign).getAccountState(), "foreign untouched");
        assertEquals(Student.REGISTERED, reload(a).getAccountState());
        assertEquals(Student.REGISTERED, reload(b).getAccountState());
        long bulkEvents = em.createQuery("select count(e) from StudentAccountEvent e where e.type = 'VERIFIED_MANUALLY' "
                + "and e.studentId in :ids and e.bulkId is not null", Long.class)
                .setParameter("ids", List.of(a.getId(), b.getId())).getSingleResult();
        assertEquals(2, bulkEvents);

        // Resend link: Email mode lang, naghihintay ng email lang; cooldown
        Student c1 = make(w, S.VERIFY_EMAIL);
        // Sa Email mode, ang AWAITING_APPROVAL ay naghihintay din ng email (ang mode ang nasusunod), kaya Registered dito
        Student c2 = make(w, S.REGISTERED);
        MvcResult rr = send(post("/api/coordinator/student-management/bulk/resend-link"), coord(w),
                Map.of("ids", List.of(c1.getId(), c2.getId(), foreign.getId())));
        JsonNode rs = body(rr);
        assertEquals(1, rs.get("done").asInt(), text(rr));
        assertEquals(1, openLinks(reload(c1)));
        assertEquals(0, openLinks(reload(foreign)));
        MvcResult again = send(post("/api/coordinator/student-management/bulk/resend-link"), coord(w), Map.of("ids", List.of(c1.getId())));
        assertTrue(text(again).contains("wait a minute"), text(again));

        // Higit sa 500: ang sobra ay hindi ginagalaw
        List<Long> many = new ArrayList<>();
        for (long i = 0; i < 501; i++) many.add(900_000_000L + i);
        JsonNode big = body(send(post("/api/coordinator/student-management/bulk/verify"), coord(w), Map.of("ids", many)));
        assertTrue(big.get("results").get(500).get("reason").asString().startsWith("Not processed (max 500"));
    }

    // ================================================================== link

    @Test
    void linkExpiresWorksOnceAndIsClosedByEveryChange() throws Exception {
        World w = world(Coordinator.VERIFY_EMAIL);

        Student e = make(w, S.VERIFY_EMAIL);
        String raw = link(e);
        em.createNativeQuery("update email_tokens set expires_at = :t where subject_id = :id and purpose = 'VERIFY_SETUP' and used_at is null")
                .setParameter("t", LocalDateTime.now().minusMinutes(1)).setParameter("id", e.getId()).executeUpdate();
        em.clear();
        assertEquals("EXPIRED", checkLink(raw));
        assertEquals("EXPIRED", confirmLink(raw));
        assertEquals(Student.VERIFY_EMAIL, reload(e).getAccountState());

        Student once = make(w, S.VERIFY_EMAIL);
        String r1 = link(once);
        String r2 = link(once);
        assertEquals("CLOSED", checkLink(r1), "a new link closes the old one");
        assertEquals("VERIFIED", confirmLink(r2));
        assertEquals("ALREADY_VERIFIED", confirmLink(r2));
        assertEquals("INVALID", checkLink("not-a-real-token"));

        // Paglipat sa Manual: sarado
        Student m = make(w, S.VERIFY_EMAIL);
        String rm = link(m);
        assertEquals(200, code(send(put("/api/coordinator/settings/verification"), coord(w), Map.of("mode", "MANUAL"))));
        assertEquals("CLOSED", checkLink(rm));
        assertEquals("CLOSED", confirmLink(rm));
        assertEquals(Student.AWAITING_APPROVAL, reload(m).getAccountState(), "never approved by a switch");

        // "This isn't me": sarado, may problema, may abiso, naghihintay pa rin
        World w2 = world(Coordinator.VERIFY_EMAIL);
        Student n = make(w2, S.VERIFY_EMAIL);
        String rn = link(n);
        JsonNode nm = body(send(post("/api/public/account-verify/not-me"), null, Map.of("token", rn)));
        assertEquals("REPORTED", nm.get("result").asString());
        Student rn2 = reload(n);
        assertEquals(Student.LINK_NOT_ME, rn2.getVerifyLinkProblem());
        assertEquals(Student.VERIFY_EMAIL, rn2.getAccountState());
        assertEquals("CLOSED", confirmLink(rn));
        long unread = em.createQuery("select count(n) from CoordinatorNotification n where n.coordinatorId = :c "
                        + "and n.readAt is null and n.title like 'Check this email%'", Long.class)
                .setParameter("c", w2.c().getId()).getSingleResult();
        assertEquals(1, unread);
    }

    @Test
    void resendCapsAndOneEmailRule() throws Exception {
        World w = world(Coordinator.VERIFY_EMAIL);
        Student s = make(w, S.VERIFY_EMAIL);
        String wt = waitingToken(s);
        assertEquals(202, code(send(post("/api/auth/student/waiting/resend"), wt, null)));
        MvcResult soon = send(post("/api/auth/student/waiting/resend"), wt, null);
        assertEquals(429, code(soon));
        assertEquals(StudentVerificationService.WAIT_A_MINUTE, text(soon));
        // 5 sa loob ng 24 oras
        for (int i = 0; i < 4; i++) link(s);
        em.createNativeQuery("update email_tokens set created_at = :t where subject_id = :id and purpose = 'VERIFY_SETUP'")
                .setParameter("t", LocalDateTime.now().minusMinutes(10)).setParameter("id", s.getId()).executeUpdate();
        em.createNativeQuery("update students set verify_link_sent_at = :t where id = :id")
                .setParameter("t", LocalDateTime.now().minusMinutes(10)).setParameter("id", s.getId()).executeUpdate();
        em.clear();
        MvcResult day = send(post("/api/auth/student/waiting/resend"), wt, null);
        assertEquals(429, code(day));
        assertEquals(StudentVerificationService.DAILY_LIMIT, text(day));

        // Isang-email na tuntunin: email ng ibang student (kahit naghihintay din)
        Student other = make(w, S.VERIFY_EMAIL);
        Student s2 = make(w, S.VERIFY_EMAIL);
        String wt2 = waitingToken(s2);
        MvcResult taken = send(post("/api/auth/student/waiting/email"), wt2, Map.of("email", other.getEmail().toUpperCase()));
        assertEquals(409, code(taken));
        assertEquals(StudentSetupService.EMAIL_IN_USE, text(taken));
        MvcResult takenC = send(patch("/api/coordinator/student-management/" + s2.getId() + "/verify-email"), coord(w),
                Map.of("email", other.getEmail()));
        assertEquals(409, code(takenC));
        assertEquals(400, code(send(post("/api/auth/student/waiting/email"), wt2, Map.of("email", "not-an-email"))));
    }

    // ================================================================== mode switch

    @Test
    void switchingNeverStrandsOrApprovesAnyone() throws Exception {
        World w = world(Coordinator.VERIFY_EMAIL);
        Semester sem2 = w.t().semester("B22b " + w.t().tag);
        Student e1 = make(w, S.VERIFY_EMAIL);
        Student e2 = w.t().student(w.c(), sem2, "22x-" + w.t().tag, "For Approval", null);
        e2.setTemporaryPassword(null);
        e2.setAccountState(Student.VERIFY_EMAIL);
        e2.setSetupCompletedAt(LocalDateTime.now());
        Student y = make(w, S.AWAITING_APPROVAL);
        Student reg = make(w, S.REGISTERED);
        em.flush();
        link(e1);
        link(e2);

        JsonNode toManual = body(send(put("/api/coordinator/settings/verification"), coord(w), Map.of("mode", "MANUAL")));
        assertEquals("MANUAL", toManual.get("mode").asString());
        assertEquals(2, toManual.get("moved").asInt());
        assertEquals(2, toManual.get("linksClosed").asInt());
        for (Student s : List.of(e1, e2, y)) {
            assertEquals(Student.AWAITING_APPROVAL, reload(s).getAccountState());
            assertEquals(0, openLinks(s));
        }
        assertEquals(Student.REGISTERED, reload(reg).getAccountState());
        assertNotNull(em.find(Coordinator.class, w.c().getId()).getRegistrationVerificationChangedAt());

        JsonNode settings = body(send(get("/api/coordinator/settings/verification"), coord(w), null));
        assertEquals(3, settings.get("waitingYou").asInt());
        assertEquals(0, settings.get("waitingEmail").asInt());

        // Pabalik sa Email: walang naipadala kapag hindi pinili; may bilang ng hindi naipadala (walang email)
        Student noEmail = reload(y);
        noEmail.setEmail(null);
        em.flush();
        // Lampas na sa 60 segundong cooldown ang mga dating link
        em.createNativeQuery("update email_tokens set created_at = :t where subject_type = 'STUDENT' and subject_id in (:ids)")
                .setParameter("t", LocalDateTime.now().minusMinutes(10)).setParameter("ids", List.of(e1.getId(), e2.getId()))
                .executeUpdate();
        em.clear();
        JsonNode toEmail = body(send(put("/api/coordinator/settings/verification"), coord(w), Map.of("mode", "EMAIL", "sendLinks", true)));
        assertEquals(3, toEmail.get("moved").asInt());
        assertEquals(2, toEmail.get("linksSent").asInt());
        assertEquals(1, toEmail.get("linksNotSent").asInt());
        for (Student s : List.of(e1, e2, y)) assertEquals(Student.VERIFY_EMAIL, reload(s).getAccountState());

        send(put("/api/coordinator/settings/verification"), coord(w), Map.of("mode", "MANUAL"));
        JsonNode quiet = body(send(put("/api/coordinator/settings/verification"), coord(w), Map.of("mode", "EMAIL", "sendLinks", false)));
        assertEquals(0, quiet.get("linksSent").asInt());
        assertEquals(0, openLinks(e1));
        assertEquals(400, code(send(put("/api/coordinator/settings/verification"), coord(w), Map.of("mode", "BOTH"))));

        // Ang mode ang nasusunod kahit pinilit na hindi tugma
        Coordinator c = em.find(Coordinator.class, w.c().getId());
        c.setRegistrationVerification(Coordinator.VERIFY_MANUAL);
        em.flush();
        assertTrue(isWaiting(login(e1.getStudentNumber(), OWN), "MANUAL"));
        assertEquals(Student.AWAITING_APPROVAL, reload(e1).getAccountState());
    }

    @Test
    void existingSettingValuesCarryOver() throws Exception {
        World w = world(Coordinator.VERIFY_EMAIL);
        TestData t = new TestData(em);
        Coordinator fresh = t.coordinator("b22new");
        em.flush();
        assertEquals(Coordinator.VERIFY_EMAIL, em.find(Coordinator.class, fresh.getId()).getRegistrationVerification(), "new = Email");
        JsonNode s = body(send(get("/api/coordinator/settings/verification"), jwt.generateToken(fresh.getUser().getEmail()), null));
        assertEquals("EMAIL", s.get("mode").asString());
        World m = world(Coordinator.VERIFY_MANUAL);
        assertEquals("MANUAL", body(send(get("/api/coordinator/settings/verification"), coord(m), null)).get("mode").asString());
        assertEquals("EMAIL", body(send(get("/api/coordinator/settings/verification"), coord(w), null)).get("mode").asString());
    }

    // ================================================================== backfill, padala, To do

    @Test
    void backfillMarksOnlyImportSourcedRowsWithoutAResetOnce() {
        World w = world(Coordinator.VERIFY_EMAIL);
        Student fromImport = make(w, S.IMPORTED);
        fromImport.setVerifyAfterSetup(null);
        fromImport.setRecordSource(Student.SOURCE_IMPORT);
        Student resetAfter = make(w, S.IMPORTED);
        resetAfter.setVerifyAfterSetup(null);
        resetAfter.setRecordSource(Student.SOURCE_IMPORT);
        Student added = make(w, S.IMPORTED);
        added.setVerifyAfterSetup(null);
        added.setRecordSource(Student.SOURCE_COORDINATOR);
        Student reg = make(w, S.REGISTERED);
        em.flush();
        StudentAccountEvent ev = new StudentAccountEvent();
        ev.setStudentId(resetAfter.getId());
        ev.setCoordinatorId(w.c().getId());
        ev.setType(StudentAccountEvent.PASSWORD_RESET);
        ev.setCreatedAt(LocalDateTime.now());
        em.persist(ev);
        em.flush();

        backfill.run(null);
        assertEquals(Boolean.TRUE, reload(fromImport).getVerifyAfterSetup());
        assertEquals(Boolean.FALSE, reload(resetAfter).getVerifyAfterSetup());
        assertEquals(Boolean.FALSE, reload(added).getVerifyAfterSetup());
        assertNull(reload(reg).getVerifyAfterSetup(), "not IMPORTED: untouched");
        Student again = reload(fromImport);
        again.setVerifyAfterSetup(false);
        em.flush();
        backfill.run(null);
        assertEquals(Boolean.FALSE, reload(fromImport).getVerifyAfterSetup(), "only NULL rows are touched");
    }

    @Test
    void failedSendsAndTheDeliveryFlagShowTheWarning() throws Exception {
        World w = world(Coordinator.VERIFY_EMAIL);
        Student s = make(w, S.VERIFY_EMAIL);
        // Batch 25: microseconds lang ang naiimbak ng MySQL (ni-round); ang 100 ns ng Windows ay minsang nagiging "mas bago"
        LocalDateTime sentAt = LocalDateTime.now().minusSeconds(5).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        s.setVerifyLinkSentAt(sentAt);
        em.flush();
        // Mas bagong link na: hindi minamarkahan ang lumang pumalya
        assertFalse(verification.markNotSent(reload(s), sentAt.minusMinutes(5)));
        // Ang pumalyang padala ng kasalukuyang link: NOT_SENT + event
        assertTrue(verification.markNotSent(reload(s), sentAt));
        em.flush();
        Student r = reload(s);
        assertEquals(Student.LINK_NOT_SENT, r.getVerifyLinkProblem());
        assertEquals(1, events(r, StudentAccountEvent.VERIFY_LINK_FAILED));
        assertTrue(verification.limitedFor(em.find(Coordinator.class, w.c().getId())), "a failed send turns the warning on");
        JsonNode info = body(send(get("/api/auth/student/waiting"), waitingToken(s), null));
        assertEquals("NOT_SENT", info.get("linkProblem").asString());
        assertTrue(info.get("sandboxNote").asBoolean());
        JsonNode todo = body(send(get("/api/coordinator/dashboard/todo?semesterId=" + w.sem().getId()), coord(w), null));
        assertEquals(1, todo.get("waitingVerification").asInt());
        assertEquals(1, todo.get("waitingStale").asInt());
        assertEquals("NOT_SENT", todo.get("waitingStaleList").get(0).get("linkProblem").asString());

        // MAIL_SES_SANDBOX: true / false / blangko (walang AWS API na tinatanong)
        Object provider = ReflectionTestUtils.getField(mail, "provider");
        Object flag = ReflectionTestUtils.getField(mail, "sesSandbox");
        try {
            assertEquals(MailService.Delivery.YES, mail.limited(), "log provider = limited");
            ReflectionTestUtils.setField(mail, "provider", new MailProvider() {
                public String name() { return "test"; }
                public String send(com.iodev.practicum.mail.MailMessage m, String f, String r2) { return null; }
            });
            ReflectionTestUtils.setField(mail, "sesSandbox", "true");
            assertEquals(MailService.Delivery.YES, mail.limited());
            ReflectionTestUtils.setField(mail, "sesSandbox", "false");
            assertEquals(MailService.Delivery.NO, mail.limited());
            ReflectionTestUtils.setField(mail, "sesSandbox", "");
            assertEquals(MailService.Delivery.UNKNOWN, mail.limited());
        } finally {
            ReflectionTestUtils.setField(mail, "provider", provider);
            ReflectionTestUtils.setField(mail, "sesSandbox", flag);
        }
    }

    @Test
    void todoSeparatesWaitingFromNotSetUpAndNudgesOnlyInEmailMode() throws Exception {
        for (String mode : List.of(Coordinator.VERIFY_EMAIL, Coordinator.VERIFY_MANUAL)) {
            World w = world(mode);
            make(w, S.IMPORTED);
            Student fresh = make(w, S.VERIFY_EMAIL);
            fresh.setVerifyLinkSentAt(LocalDateTime.now().minusHours(1));
            Student old = make(w, S.VERIFY_EMAIL);
            old.setVerifyLinkSentAt(LocalDateTime.now().minusHours(30));
            make(w, S.AWAITING_APPROVAL);
            make(w, S.DISABLED_WAITING);
            make(w, S.ARCHIVED_WAITING);
            em.flush();
            JsonNode todo = body(send(get("/api/coordinator/dashboard/todo?semesterId=" + w.sem().getId()), coord(w), null));
            assertEquals(1, todo.get("notSetUp").asInt(), mode);
            assertEquals(3, todo.get("waitingVerification").asInt(), mode);
            if (Coordinator.VERIFY_EMAIL.equals(mode)) {
                // ang luma (30 oras) at ang AWAITING_APPROVAL na wala pang link (ang mode ang nasusunod); hindi ang bago
                assertEquals(2, todo.get("waitingStale").asInt());
                List<Long> ids = new ArrayList<>();
                for (JsonNode n : todo.get("waitingStaleList")) ids.add(n.get("id").asLong());
                assertTrue(ids.contains(old.getId()));
                assertFalse(ids.contains(fresh.getId()));
            } else {
                assertEquals(0, todo.get("waitingStale").asInt());
            }
            // Students list: verification ng bawat row
            JsonNode list = body(send(get("/api/coordinator/student-management?semesterId=" + w.sem().getId()), coord(w), null));
            int waitingRows = 0;
            for (JsonNode row : list.get("students")) {
                String st = row.get("accountState").asString();
                if (st.equals("VERIFY_EMAIL")) { waitingRows++; assertEquals("WAITING_EMAIL", row.get("verification").get("status").asString()); }
                if (st.equals("AWAITING_APPROVAL")) { waitingRows++; assertEquals("WAITING_YOU", row.get("verification").get("status").asString()); }
            }
            // kasama ang naka-archive sa listahan (may sariling Archived na status); ang naka-disable ay Disabled
            assertEquals(4, waitingRows, mode);
        }
    }
}

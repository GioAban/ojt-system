package com.iodev.practicum.service;

import com.iodev.practicum.mail.MailContent;
import com.iodev.practicum.mail.MailService;
import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 27: ang sariling Profile at Change password ng coordinator at ng director. Totoong HTTP (buong filter chain),
 * totoong MySQL, naka-rollback. Gawa-gawang datos lang.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Batch27ProfileTest {

    private static final String C_URL = "/api/coordinator/profile";
    private static final String D_URL = "/api/director/profile";
    private static final String CURRENT = "Current-pass-27";
    private static final String NEXT = "Brand-new-pass-27";

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private PasswordEncoder encoder;
    @Autowired private com.iodev.practicum.repository.StaffAccountEventRepository eventsRepo;
    @MockitoSpyBean private MailService mail;

    private final JsonMapper json = JsonMapper.builder().build();

    private TestData t;
    private Coordinator coord;
    private Coordinator other;
    private Director director;
    private Student student;

    @BeforeEach
    void setUp() {
        t = new TestData(em);
        coord = t.coordinator("b27c");
        coord.getUser().setPassword(encoder.encode(CURRENT));
        other = t.coordinator("b27other");
        director = new Director();
        director.setFullname("Director " + t.tag);
        director.setEmail("b27dir-" + t.tag + "@test.local");
        director.setPassword(encoder.encode(CURRENT));
        em.persist(director);
        Semester sem = t.semester("B27 Sem");
        student = t.student(coord, sem, "2099-B27-" + t.tag.substring(0, 4), "Pending", null);
        em.flush();
        clearInvocations(mail);
    }

    // ------------------------------------------------------------------ own profile only

    @Test
    void eachRoleReadsOnlyItsOwnProfile() throws Exception {
        JsonNode c = body(send(get(C_URL), tok(coord), null));
        assertEquals(coord.getUser().getFullname(), c.get("fullname").asString());
        assertEquals(coord.getUser().getEmail(), c.get("email").asString());
        assertEquals("Coordinator", c.get("role").asString());
        assertEquals(coord.getEmployeeNumber(), c.get("employeeNumber").asString());
        assertFalse(text(send(get(C_URL), tok(coord), null)).contains("password"), "no password field at all");

        JsonNode d = body(send(get(D_URL), dirTok(), null));
        assertEquals(director.getFullname(), d.get("fullname").asString());
        assertEquals("Director", d.get("role").asString());
        String raw = text(send(get(D_URL), dirTok(), null));
        assertFalse(raw.contains("ADMIN") || raw.contains("Admin"), "never Admin: " + raw);
        assertFalse(raw.toLowerCase().contains("password"), raw);
    }

    @Test
    void otherRolesAndAnonymousAreRefused() throws Exception {
        String st = jwt.generateToken(student.getEmail());
        Map<String, Object> details = Map.of("fullname", "Someone Else", "contacts", List.of());
        Map<String, Object> pw = Map.of("currentPassword", CURRENT, "newPassword", NEXT, "confirmPassword", NEXT);
        for (String bad : List.of(st, dirTok())) {
            assertEquals(403, code(send(get(C_URL), bad, null)));
            assertEquals(403, code(send(put(C_URL + "/details"), bad, details)));
            assertEquals(403, code(send(post(C_URL + "/password"), bad, pw)));
        }
        for (String bad : List.of(st, tok(coord))) {
            assertEquals(403, code(send(get(D_URL), bad, null)));
            assertEquals(403, code(send(put(D_URL + "/details"), bad, details)));
            assertEquals(403, code(send(post(D_URL + "/password"), bad, pw)));
        }
        for (String url : List.of(C_URL, D_URL)) {
            int c = code(send(get(url), null, null));
            assertTrue(c == 401 || c == 403, url + " anonymous " + c);
        }
        em.flush();
        em.refresh(coord.getUser());
        em.refresh(director);
        assertNotEquals("Someone Else", coord.getUser().getFullname());
        assertNotEquals("Someone Else", director.getFullname());
        assertTrue(encoder.matches(CURRENT, coord.getUser().getPassword()));
        assertTrue(encoder.matches(CURRENT, director.getPassword()));
    }

    @Test
    void aCoordinatorChangesOnlyTheirOwnRow() throws Exception {
        String otherName = other.getUser().getFullname();
        assertEquals(200, code(send(put(C_URL + "/details"), tok(coord),
                Map.of("fullname", "Maria Santos", "contacts", List.of("0917 000 0001"), "position", "OJT Office"))));
        em.flush();
        em.refresh(other.getUser());
        em.refresh(other);
        assertEquals(otherName, other.getUser().getFullname());
        assertNull(other.getContactNumbers());
        assertNull(other.getPosition());
    }

    // ------------------------------------------------------------------ details

    @Test
    void coordinatorDetailsAreCleanedSavedAndAudited() throws Exception {
        JsonNode r = body(send(put(C_URL + "/details"), tok(coord), Map.of(
                "fullname", "  María   dela Cruz-Santos ",
                "contacts", List.of(" 0917 000 0001 ", "", "09170000001", "(075) 000 0000"),
                "position", "  OJT Coordinator,  CITE Office ")));
        assertEquals("María dela Cruz-Santos", r.get("fullname").asString());
        assertEquals(List.of("0917 000 0001", "(075) 000 0000"), list(r.get("contacts")));
        assertEquals("OJT Coordinator, CITE Office", r.get("position").asString());
        em.flush();
        em.refresh(coord);
        assertEquals("0917 000 0001\n(075) 000 0000", coord.getContactNumbers());

        List<String> types = events(StaffAccountEvent.USER, coord.getUser().getId()).stream().map(StaffAccountEvent::getType).toList();
        assertEquals(List.of("NAME_CHANGED", "CONTACT_CHANGED", "POSITION_CHANGED"), types);
        StaffAccountEvent contact = events(StaffAccountEvent.USER, coord.getUser().getId()).get(1);
        assertEquals("changed", contact.getDetail(), "contact numbers are not copied into the audit");

        // Walang binago = walang bagong tala
        send(put(C_URL + "/details"), tok(coord), Map.of("fullname", "María dela Cruz-Santos",
                "contacts", List.of("0917 000 0001", "(075) 000 0000"), "position", "OJT Coordinator, CITE Office"));
        assertEquals(3, events(StaffAccountEvent.USER, coord.getUser().getId()).size());

        // Ang bagong pangalan ay nakikita agad ng student (binabasa nang live)
        JsonNode me = body(send(get("/api/student/me"), jwt.generateToken(student.getEmail()), null));
        assertEquals("María dela Cruz-Santos", me.get("coordinatorName").asString());
    }

    @Test
    void coordinatorDetailsValidation() throws Exception {
        assertField(C_URL, tok(coord), Map.of("fullname", "  ", "contacts", List.of()), "fullname", ProfileRules.NAME_REQUIRED);
        assertField(C_URL, tok(coord), Map.of("fullname", "A", "contacts", List.of()), "fullname", ProfileRules.NAME_SHORT);
        assertField(C_URL, tok(coord), Map.of("fullname", "A".repeat(101), "contacts", List.of()), "fullname", ProfileRules.NAME_LONG);
        assertField(C_URL, tok(coord), Map.of("fullname", "<b>Ana</b>", "contacts", List.of()), "fullname", ProfileRules.NAME_CHARS);
        assertField(C_URL, tok(coord), Map.of("fullname", "Ana 2", "contacts", List.of()), "fullname", ProfileRules.NAME_CHARS);
        assertField(C_URL, tok(coord), Map.of("fullname", "Ana Cruz", "contacts", List.of("1", "2", "3", "4", "5", "6")),
                "contacts", "You can add up to 5 contact numbers.");
        assertField(C_URL, tok(coord), Map.of("fullname", "Ana Cruz", "contacts", List.of("9".repeat(256))), "contacts", null);
        assertField(C_URL, tok(coord), Map.of("fullname", "Ana Cruz", "contacts", List.of(), "position", "P".repeat(101)),
                "position", ProfileRules.POSITION_LONG);
        assertField(C_URL, tok(coord), Map.of("fullname", "Ana Cruz", "contacts", List.of(), "position", "<script>"),
                "position", ProfileRules.NO_ANGLE);
        em.flush();
        em.refresh(coord.getUser());
        assertTrue(coord.getUser().getFullname().startsWith("Coordinator "), "nothing saved after a 400");
        assertTrue(events(StaffAccountEvent.USER, coord.getUser().getId()).isEmpty());
    }

    @Test
    void directorDetailsUseTheExistingContactColumn() throws Exception {
        JsonNode r = body(send(put(D_URL + "/details"), dirTok(), Map.of(
                "fullname", " Ana  Reyes ", "contacts", List.of("0917 000 0002", "0918 000 0003"))));
        assertEquals("Ana Reyes", r.get("fullname").asString());
        assertEquals(List.of("0917 000 0002", "0918 000 0003"), list(r.get("contacts")));
        assertFalse(r.has("position"), "the director has no position");
        em.flush();
        em.refresh(director);
        assertEquals("0917 000 0002\n0918 000 0003", director.getContact());
        assertEquals(List.of("NAME_CHANGED", "CONTACT_CHANGED"),
                events(StaffAccountEvent.DIRECTOR, director.getId()).stream().map(StaffAccountEvent::getType).toList());

        // Lima na pinakamahaba (255 bawat isa) ay hindi kasya sa 255 ng directors.contact: malinaw na error
        assertField(D_URL, dirTok(), Map.of("fullname", "Ana Reyes", "contacts", List.of("1".repeat(200), "2".repeat(200))),
                "contacts", ProfileRules.DIRECTOR_CONTACTS_LONG);
        assertField(D_URL, dirTok(), Map.of("fullname", "", "contacts", List.of()), "fullname", ProfileRules.NAME_REQUIRED);

        // Pagbura ng lahat ng numero
        send(put(D_URL + "/details"), dirTok(), Map.of("fullname", "Ana Reyes", "contacts", List.of()));
        em.flush();
        em.refresh(director);
        assertNull(director.getContact());
    }

    // ------------------------------------------------------------------ change password

    @Test
    void passwordRulesGiveFieldErrors() throws Exception {
        for (String url : List.of(C_URL, D_URL)) {
            String who = url.equals(C_URL) ? tok(coord) : dirTok();
            assertPw(url, who, "wrong-one-1", NEXT, NEXT, "currentPassword", StaffPasswordService.WRONG_CURRENT);
            assertPw(url, who, "", NEXT, NEXT, "currentPassword", StaffPasswordService.WRONG_CURRENT);
            assertPw(url, who, CURRENT, "short", "short", "newPassword", null);
            assertPw(url, who, CURRENT, NEXT, NEXT + "x", "confirmPassword", null);
            assertPw(url, who, CURRENT, "é".repeat(40), "é".repeat(40), "newPassword", null);
            assertPw(url, who, CURRENT, CURRENT, CURRENT, "newPassword", StaffPasswordService.SAME_AS_CURRENT);
        }
        coord.setEmployeeNumber("EMP-27-" + t.tag);
        em.flush();
        assertPw(C_URL, tok(coord), CURRENT, "emp-27-" + t.tag, "emp-27-" + t.tag, "newPassword",
                StaffPasswordService.EMPLOYEE_NUMBER);
        em.flush();
        em.refresh(coord.getUser());
        em.refresh(director);
        assertTrue(encoder.matches(CURRENT, coord.getUser().getPassword()), "unchanged after errors");
        assertTrue(encoder.matches(CURRENT, director.getPassword()));
        assertNull(coord.getUser().getPasswordChangedAt());
        assertNull(director.getPasswordChangedAt());
    }

    @Test
    void coordinatorPasswordChangeKeepsThisDeviceAndSignsOutOthers() throws Exception {
        String oldToken = olderToken(coord.getUser().getEmail());
        assertEquals(200, code(send(get(C_URL), oldToken, null)), "old token works before");

        MvcResult r = send(post(C_URL + "/password"), tok(coord),
                Map.of("currentPassword", CURRENT, "newPassword", NEXT, "confirmPassword", NEXT));
        assertEquals(200, code(r), text(r));
        JsonNode b = body(r);
        assertEquals(Set.of("token"), keys(b), "only a token comes back");
        assertFalse(text(r).contains(NEXT) || text(r).contains(CURRENT));
        String fresh = b.get("token").asString();

        em.flush();
        em.clear();
        User u = em.find(User.class, coord.getUser().getId());
        assertTrue(encoder.matches(NEXT, u.getPassword()));
        assertNotNull(u.getPasswordChangedAt());
        assertEquals(0, u.getPasswordChangedAt().getNano(), "whole seconds");

        assertEquals(200, code(send(get(C_URL), fresh, null)), "this device stays signed in");
        int old = code(send(get(C_URL), oldToken, null));
        assertTrue(old == 401 || old == 403, "the other device is signed out: " + old);

        // Abiso: ang dati nang "Your password was changed" na email, sa coordinator
        ArgumentCaptor<MailContent> content = ArgumentCaptor.forClass(MailContent.class);
        verify(mail).send(eq(u.getEmail()), content.capture());
        assertEquals("Your OJT System password was changed", content.getValue().subject());

        StaffAccountEvent e = events(StaffAccountEvent.USER, u.getId()).getLast();
        assertEquals(StaffAccountEvent.PASSWORD_CHANGED, e.getType());
        assertNull(e.getDetail(), "no password in the audit");
    }

    @Test
    void directorPasswordChangeSignsOutOtherDevicesAndSendsNoEmail() throws Exception {
        String oldToken = olderToken(director.getEmail());
        assertEquals(200, code(send(get(D_URL), oldToken, null)), "empty password_changed_at: old sign-ins keep working");

        MvcResult r = send(post(D_URL + "/password"), dirTok(),
                Map.of("currentPassword", CURRENT, "newPassword", NEXT, "confirmPassword", NEXT));
        assertEquals(200, code(r), text(r));
        String fresh = body(r).get("token").asString();

        em.flush();
        em.clear();
        Director d = em.find(Director.class, director.getId());
        assertTrue(encoder.matches(NEXT, d.getPassword()));
        assertNotNull(d.getPasswordChangedAt());
        assertEquals(200, code(send(get(D_URL), fresh, null)));
        int old = code(send(get(D_URL), oldToken, null));
        assertTrue(old == 401 || old == 403, "the director's other device is signed out: " + old);
        // Gumagana pa rin ang ibang bahagi ng director gamit ang bagong token
        assertEquals(200, code(send(get("/api/director/settings/privacy"), fresh, null)));

        verify(mail, never()).send(anyString(), any(MailContent.class));
        assertEquals(StaffAccountEvent.PASSWORD_CHANGED, events(StaffAccountEvent.DIRECTOR, d.getId()).getLast().getType());

        // Sign in gamit ang bagong password (luma ay hindi na)
        assertEquals(200, code(send(post("/api/auth/director/login"), null, Map.of("email", d.getEmail(), "password", NEXT))));
        int oldPw = code(send(post("/api/auth/director/login"), null, Map.of("email", d.getEmail(), "password", CURRENT)));
        assertTrue(oldPw == 401 || oldPw == 400 || oldPw == 403, "old password refused: " + oldPw);
    }

    @Test
    void wrongCurrentPasswordIsRateLimitedPerAccount() throws Exception {
        Map<String, Object> wrong = Map.of("currentPassword", "nope-nope-1", "newPassword", NEXT, "confirmPassword", NEXT);
        for (int i = 0; i < StaffPasswordService.MAX_FAILS_PER_ACCOUNT; i++) {
            assertEquals(400, code(send(post(D_URL + "/password"), dirTok(), wrong)), "try " + (i + 1));
        }
        MvcResult blocked = send(post(D_URL + "/password"), dirTok(), wrong);
        assertEquals(429, code(blocked));
        assertEquals(StaffPasswordService.TOO_MANY, text(blocked));
        // Kahit tama na: hinihintay ang 15 minuto
        assertEquals(429, code(send(post(D_URL + "/password"), dirTok(),
                Map.of("currentPassword", CURRENT, "newPassword", NEXT, "confirmPassword", NEXT))));
        // Ibang account: hiwalay ang bilang
        assertEquals(400, code(send(post(C_URL + "/password"), tok(coord), wrong)));
        // Ang mga error ng bagong password (tama ang current) ay hindi binibilang
        for (int i = 0; i < 25; i++) {
            assertEquals(400, code(send(post(C_URL + "/password"), tok(coord),
                    Map.of("currentPassword", CURRENT, "newPassword", "short", "confirmPassword", "short"))));
        }
    }

    // ------------------------------------------------------------------ director's reset of a coordinator (Q10)

    @Test
    void directorResetOfACoordinatorSignsOutTheirOtherDevicesAndIsAudited() throws Exception {
        String oldToken = olderToken(coord.getUser().getEmail());
        assertEquals(200, code(send(get(C_URL), oldToken, null)));
        MvcResult r = send(patch("/api/coordinators/" + coord.getId() + "/password"), dirTok(), Map.of("password", "Reset-by-dir-27"));
        assertEquals(200, code(r), text(r));
        int old = code(send(get(C_URL), oldToken, null));
        assertTrue(old == 401 || old == 403, "signed out after the director's reset: " + old);
        em.flush();
        em.clear();
        StaffAccountEvent e = events(StaffAccountEvent.USER, coord.getUser().getId()).getLast();
        assertEquals(StaffAccountEvent.PASSWORD_RESET_BY_DIRECTOR, e.getType());
        assertEquals(StaffAccountEvent.DIRECTOR, e.getActorType());
        assertEquals(director.getId(), e.getActorId());
        assertNull(e.getDetail());
    }

    @Test
    void directorEditOfACoordinatorNameAndEmailIsAudited() throws Exception {
        User u = coord.getUser();
        Map<String, Object> body = new HashMap<>();
        body.put("fullname", "Renamed By Director");
        body.put("email", "renamed-" + t.tag + "@test.local");
        body.put("employeeNumber", coord.getEmployeeNumber());
        body.put("programId", coord.getProgram().getId());
        MvcResult r = send(put("/api/coordinators/" + coord.getId()), dirTok(), body);
        assertEquals(200, code(r), text(r));
        em.flush();
        List<StaffAccountEvent> ev = events(StaffAccountEvent.USER, u.getId());
        assertEquals(List.of("NAME_CHANGED", "EMAIL_CHANGED_BY_DIRECTOR"), ev.stream().map(StaffAccountEvent::getType).toList());
        assertTrue(ev.get(1).getDetail().endsWith("→ renamed-" + t.tag + "@test.local"));
        assertTrue(ev.stream().allMatch(x -> StaffAccountEvent.DIRECTOR.equals(x.getActorType())));
    }

    // ------------------------------------------------------------------ archived semester

    @Test
    void anArchivedSemesterNeverBlocksProfileOrPassword() throws Exception {
        for (Semester s : em.createQuery("select s from Semester s", Semester.class).getResultList()) s.setIsArchived(true);
        em.flush();
        assertEquals(200, code(send(put(C_URL + "/details"), tok(coord), Map.of("fullname", "Ana Cruz", "contacts", List.of()))));
        assertEquals(200, code(send(put(D_URL + "/details"), dirTok(), Map.of("fullname", "Ana Reyes", "contacts", List.of()))));
        assertEquals(200, code(send(post(C_URL + "/password"), tok(coord),
                Map.of("currentPassword", CURRENT, "newPassword", NEXT, "confirmPassword", NEXT))));
        assertEquals(200, code(send(post(D_URL + "/password"), dirTok(),
                Map.of("currentPassword", CURRENT, "newPassword", NEXT, "confirmPassword", NEXT))));
    }

    // ------------------------------------------------------------------ helpers

    private void assertField(String url, String bearer, Map<String, Object> input, String field, String message) throws Exception {
        MvcResult r = send(put(url + "/details"), bearer, input);
        assertEquals(400, code(r), input + " -> " + text(r));
        JsonNode fe = body(r).get("fieldErrors");
        assertTrue(fe.has(field), input + " should flag " + field + ": " + text(r));
        if (message != null) assertEquals(message, fe.get(field).asString());
    }

    private void assertPw(String url, String bearer, String cur, String next, String confirm, String field, String message)
            throws Exception {
        Map<String, Object> b = new HashMap<>();
        b.put("currentPassword", cur);
        b.put("newPassword", next);
        b.put("confirmPassword", confirm);
        MvcResult r = send(post(url + "/password"), bearer, b);
        assertEquals(400, code(r), url + " " + field + " -> " + text(r));
        JsonNode fe = body(r).get("fieldErrors");
        assertTrue(fe.has(field), field + ": " + text(r));
        if (message != null) assertEquals(message, fe.get(field).asString());
        for (String secret : List.of(cur, next, confirm)) {
            if (secret != null && secret.length() >= 5) assertFalse(text(r).contains(secret), "no password echoed");
        }
    }

    private List<StaffAccountEvent> events(String type, Long id) {
        em.flush();
        return eventsRepo.findByAccountTypeAndAccountIdOrderByIdAsc(type, id);
    }

    /** Token na ginawa dalawang minuto na ang nakalipas (ibang device) */
    private String olderToken(String email) {
        String secret = (String) ReflectionTestUtils.getField(jwt, "secret");
        long now = System.currentTimeMillis();
        return Jwts.builder().subject(email).issuedAt(new Date(now - 120_000)).expiration(new Date(now + 3_600_000))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8))).compact();
    }

    private String tok(Coordinator c) { return jwt.generateToken(c.getUser().getEmail()); }

    private String dirTok() { return jwt.generateToken(director.getEmail()); }

    private static List<String> list(JsonNode arr) {
        List<String> out = new ArrayList<>();
        arr.forEach(n -> out.add(n.asString()));
        return out;
    }

    private static Set<String> keys(JsonNode n) {
        Set<String> out = new TreeSet<>();
        n.propertyNames().forEach(out::add);
        return out;
    }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req).andReturn();
    }

    private static int code(MvcResult r) { return r.getResponse().getStatus(); }

    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(StandardCharsets.UTF_8); }

    private JsonNode body(MvcResult r) throws Exception { return json.readTree(text(r)); }
}

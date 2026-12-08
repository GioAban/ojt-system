package com.iodev.practicum.service;

import com.iodev.practicum.controller.EmailChangeController;
import com.iodev.practicum.controller.ReviewController;
import com.iodev.practicum.controller.StudentProfileController;
import com.iodev.practicum.controller.StudentWorkController;
import com.iodev.practicum.dto.StudentProfileDtos.EmailChangeRequest;
import com.iodev.practicum.dto.StudentProfileDtos.EmailConfirmRequest;
import com.iodev.practicum.dto.StudentProfileDtos.HomeResponse;
import com.iodev.practicum.dto.StudentProfileDtos.Profile;
import com.iodev.practicum.model.*;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 11: sariling pag-edit ng student, pagpapalit ng email (may kumpirmasyon), semester sa Home, at ang
 * mga bagong file endpoint (sariling file lang). Totoong MySQL, naka-rollback; ang file ay sa pansamantalang folder.
 */
@SpringBootTest(properties = "app.storage.local-dir=target/batch11-test-files")
@Transactional
class StudentSelfServiceTest {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentProfileController profile;
    @Autowired private EmailChangeController emailChange;
    @Autowired private StudentWorkController work;
    @Autowired private ReviewController review;
    @Autowired private RequirementStorage storage;
    @Autowired private PasswordEncoder encoder;
    @Autowired private com.iodev.practicum.repository.EmailTokenRepository tokens;

    private static Authentication auth(String email) {
        return new UsernamePasswordAuthenticationToken(email, null, List.of());
    }

    private static Map<String, Object> body(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    @Test
    void studentEditsOwnInfoWithTheSameRules() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Self " + t.tag);
        Coordinator c = t.coordinator("slf");
        Student s = t.student(c, sem, "S1-" + t.tag, "Approved", null);
        em.flush();
        Authentication a = auth(s.getEmail());

        // Hindi puwedeng baguhin ang Student ID, Subject code o email dito (Batch 16: puwede na ang Course code)
        assertEquals(400, profile.updateProfile(body("studentNumber", "X"), a).getStatusCode().value());
        assertEquals(400, profile.updateProfile(body("ojtSubjectCode", "C223"), a).getStatusCode().value());
        assertEquals(400, profile.updateProfile(body("email", "x@y.z"), a).getStatusCode().value());

        // Error bawat field; walang naisusulat
        ResponseEntity<?> bad = profile.updateProfile(body("address", "", "gender", "Other", "contact", "0917"), a);
        assertEquals(400, bad.getStatusCode().value());
        @SuppressWarnings("unchecked")
        Map<String, Object> errors = (Map<String, Object>) ((Map<String, Object>) bad.getBody()).get("fieldErrors");
        // Batch 29: ang student ay pumipili sa listahan (walang buong tinype na address)
        assertTrue(errors.containsKey("addressProvince"), errors.toString());
        assertTrue(errors.containsKey("gender"));
        assertNotEquals("", s.getAddress());

        ResponseEntity<?> ok = profile.updateProfile(body("lastname", "  Dela  Cruz ", "year", "4th Year",
                "guardian", "Tita Ana", "addressParts", Map.of("provinceCode", "9900100000", "cityCode", "9900101000",
                        "barangayCode", "9900101001")), a);
        assertEquals(200, ok.getStatusCode().value());
        Profile p = (Profile) ok.getBody();
        assertEquals("Dela Cruz", p.lastname());
        assertEquals("Brgy. Poblacion, Bayanihan City, Lalawigan Demo", s.getAddress());
        em.flush();
        // Tahimik na abiso sa coordinator (pangalan/taon)
        Number quiet = (Number) em.createNativeQuery("SELECT COUNT(*) FROM coordinator_notifications "
                + "WHERE coordinator_id = :c AND type = 'profile_update' AND read_at IS NOT NULL")
                .setParameter("c", c.getId()).getSingleResult();
        assertEquals(1, quiet.intValue());

        // Semester sa Home
        HomeResponse home = (HomeResponse) profile.requirements(a).getBody();
        assertEquals("Self " + t.tag, home.semester());
    }

    @Test
    void profileGateStillComesFirst() {
        TestData t = new TestData(em);
        Student s = t.student(t.coordinator("gat"), t.semester("Gate " + t.tag), "G1-" + t.tag, "Approved", null);
        s.setProfileRequired(true);
        em.flush();
        assertEquals(409, profile.updateProfile(body("guardian", "X"), auth(s.getEmail())).getStatusCode().value());
    }

    @Test
    void emailChangeWaitsForTheNewAddressAndKeepsOneEmailPerAccount() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Mail " + t.tag);
        Coordinator c = t.coordinator("mal");
        Student s = t.student(c, sem, "M1-" + t.tag, "Approved", null);
        s.setPassword(encoder.encode("Secret123!"));
        Student other = t.student(c, sem, "M2-" + t.tag, "Approved", null);
        String old = s.getEmail();
        em.flush();
        Authentication a = auth(old);

        assertEquals(400, profile.requestEmailChange(new EmailChangeRequest("new-" + t.tag + "@test.local", "wrong"), a)
                .getStatusCode().value());
        assertEquals(409, profile.requestEmailChange(new EmailChangeRequest(other.getEmail(), "Secret123!"), a)
                .getStatusCode().value());
        assertEquals(409, profile.requestEmailChange(new EmailChangeRequest(c.getUser().getEmail(), "Secret123!"), a)
                .getStatusCode().value());

        String next = "new-" + t.tag + "@test.local";
        assertEquals(202, profile.requestEmailChange(new EmailChangeRequest(next, "Secret123!"), a).getStatusCode().value());
        // Hindi pa nagbabago: gumagana pa ang luma
        assertEquals(old, s.getEmail());
        assertEquals(next, ((Profile) profile.profile(a).getBody()).pendingEmail());

        // Gumawa ng kilalang token para sa test (ang totoo ay nasa email)
        String raw = "batch11-" + t.tag;
        EmailToken token = tokens.findOpen(EmailToken.STUDENT, s.getId(), EmailToken.CHANGE_EMAIL).getFirst();
        ReflectionTestUtils.setField(token, "tokenHash", EmailTokenService.hash(raw));
        em.flush();

        MockHttpServletRequest http = new MockHttpServletRequest();
        http.setRemoteAddr("10.11.0." + (int) (Math.random() * 200));
        @SuppressWarnings("unchecked")
        Map<String, Object> r = (Map<String, Object>) emailChange.confirm(new EmailConfirmRequest(raw), http).getBody();
        assertEquals("changed", r.get("result"));
        assertEquals(next, s.getEmail());
        assertNotNull(s.getPasswordChangedAt()); // kailangang mag-log in ulit
        @SuppressWarnings("unchecked")
        Map<String, Object> again = (Map<String, Object>) emailChange.confirm(new EmailConfirmRequest(raw), http).getBody();
        assertEquals("used", again.get("result"));
    }

    @Test
    void googleOnlyAccountMustSetAPasswordFirst() {
        TestData t = new TestData(em);
        Student s = t.student(t.coordinator("ggl"), t.semester("Google " + t.tag), "GO-" + t.tag, "Approved", null);
        s.setPasswordLogin(false);
        em.flush();
        ResponseEntity<?> res = profile.requestEmailChange(new EmailChangeRequest("g-" + t.tag + "@test.local", "x"),
                auth(s.getEmail()));
        assertEquals(409, res.getStatusCode().value());
        assertFalse(((Profile) profile.profile(auth(s.getEmail())).getBody()).emailChangeAllowed());
    }

    @Test
    void filesOpenInlineForTheOwnerOnly() throws Exception {
        TestData t = new TestData(em);
        Semester sem = t.semester("Files " + t.tag);
        Coordinator c = t.coordinator("fil");
        Coordinator otherCoordinator = t.coordinator("fio");
        Student s = t.student(c, sem, "F1-" + t.tag, "Approved", null);
        Student other = t.student(c, sem, "F2-" + t.tag, "Approved", null);
        DocumentRequirement r = new DocumentRequirement();
        r.setCoordinator(c);
        r.setSemester(sem);
        r.setTitle("Resume");
        r.setType("initial");
        r.setIsArchived(false);
        em.persist(r);

        byte[] pdf = "%PDF-1.4 test".getBytes();
        String key = "batch11/" + t.tag + "/resume.pdf";
        storage.put(key, new ByteArrayInputStream(pdf), pdf.length, "application/pdf");
        SubmissionFile f = new SubmissionFile();
        f.setStudentId(s.getId());
        f.setScope("requirement");
        f.setRefId(r.getId());
        f.setKind("FILE");
        f.setName("resume.pdf");
        f.setPath(key);
        f.setSizeBytes((long) pdf.length);
        em.persist(f);
        em.flush();

        ResponseEntity<?> own = work.itemFile("requirement", r.getId(), f.getId(), auth(s.getEmail()));
        assertEquals(200, own.getStatusCode().value());
        assertTrue(own.getHeaders().getFirst("Content-Disposition").startsWith("inline"));
        assertEquals("application/pdf", own.getHeaders().getContentType().toString());
        // Ibang student: hindi makikita
        assertEquals(404, work.itemFile("requirement", r.getId(), f.getId(), auth(other.getEmail())).getStatusCode().value());
        // Maling gawain
        assertEquals(404, work.itemFile("weekly", r.getId(), f.getId(), auth(s.getEmail())).getStatusCode().value());

        // Coordinator (View work): sariling student lang
        auth(c.getUser().getEmail());
        assertEquals(200, review.file("requirement", s.getId(), r.getId(), 0, auth(c.getUser().getEmail()))
                .getStatusCode().value());
        assertEquals(403, review.file("requirement", s.getId(), r.getId(), 0, auth(otherCoordinator.getUser().getEmail()))
                .getStatusCode().value());
        assertEquals(404, review.file("requirement", s.getId(), r.getId(), 5, auth(c.getUser().getEmail()))
                .getStatusCode().value());
        storage.delete(key);
    }

    /** Batch 16: sariling Course code (nasa Account history), mga contact number, at ang paalala sa Home */
    @Test
    void studentEditsCourseCodeAndContactNumbers() {
        TestData t = new TestData(em);
        Semester sem = t.semester("Self16 " + t.tag);
        Coordinator c = t.coordinator("slf16");
        Student s = t.student(c, sem, "S16-" + t.tag, "Approved", null);
        s.setContact(null);
        s.setOtherContacts(null);
        em.flush();
        Authentication a = auth(s.getEmail());

        HomeResponse before = (HomeResponse) profile.requirements(a).getBody();
        assertEquals("contact", before.profileMissing().get(0), "a missing contact number is in the Home reminder");

        assertEquals(400, profile.updateProfile(body("course", "BS*IT"), a).getStatusCode().value());
        String old = s.getSubjectCode();
        ResponseEntity<?> ok = profile.updateProfile(body("course", " bscs ",
                "contacts", java.util.List.of("0928 765 4321", "0917 123 4567")), a);
        assertEquals(200, ok.getStatusCode().value(), String.valueOf(ok.getBody()));
        em.flush();
        em.refresh(s);
        assertEquals("BSCS", s.getSubjectCode());
        assertEquals("0928 765 4321", s.getContact(), "the first one is the primary number");
        assertEquals("0917 123 4567", s.getOtherContacts());
        Object detail = em.createQuery("select e.detail from StudentAccountEvent e where e.studentId = :id and e.type = :t")
                .setParameter("id", s.getId()).setParameter("t", StudentAccountEvent.COURSE_CODE_CHANGED).getSingleResult();
        assertEquals(old + " → BSCS", detail);

        HomeResponse after = (HomeResponse) profile.requirements(a).getBody();
        assertFalse(after.profileMissing().contains("contact"));
        assertEquals(400, profile.updateProfile(body("contacts", java.util.List.of("1", "2", "3", "4", "5", "6")), a)
                .getStatusCode().value(), "at most 5 numbers");
        // Opsyonal: puwedeng alisin lahat
        assertEquals(200, profile.updateProfile(body("contacts", java.util.List.of()), a).getStatusCode().value());
    }
}

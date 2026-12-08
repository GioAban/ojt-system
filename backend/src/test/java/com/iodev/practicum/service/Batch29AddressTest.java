package com.iodev.practicum.service;

import com.iodev.practicum.controller.StudentProfileController;
import com.iodev.practicum.dto.StudentAccountDtos.CompleteProfileRequest;
import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * Batch 29: pormal na address (Street, Barangay, City / Municipality, Province, ZIP).
 * Gawa-gawang listahan ng lugar (batch29/psgc-test.json, itinakda sa src/test/resources/config) at gawa-gawang
 * address lang. Totoong HTTP at totoong commit; binubura ng TestPurge pagkatapos ng bawat test.
 */
@SpringBootTest
@AutoConfigureMockMvc
class Batch29AddressTest {

    // Gawa-gawang listahan
    static final String PROV = "9900100000";
    static final String CITY = "9900101000";      // City of Bayanihan
    static final String BRGY = "9900101001";      // Poblacion
    static final String BRGY_12 = "9900101003";   // Barangay 12
    static final String CITY_2 = "9900102000";    // Masagana (iba ang barangay)
    static final String PROV_2 = "9900200000";
    static final String CITY_P2 = "9900201000";

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;
    @Autowired private PsgcList psgc;
    @Autowired private StudentProfileController studentProfile;
    @Autowired private ReportWriteBackService reportWriteBack;

    private final JsonMapper json = JsonMapper.builder().build();
    private static final AtomicInteger IP = new AtomicInteger(1);

    private TestData t;
    private Coordinator c;
    private Semester sem;
    private CompanyRequestLink link;
    private long natureId;

    @BeforeEach
    void setUp() {
        tx.executeWithoutResult(s -> {
            t = new TestData(em);
            c = t.coordinator("b29");
            sem = t.semester("B29 " + t.tag);
            link = new CompanyRequestLink();
            link.setCoordinator(c);
            link.setSemester(sem);
            link.setToken("b29-" + t.tag);
            em.persist(link);
        });
        natureId = jdbc.queryForObject("select min(id) from company_natures where lower(name) <> 'other'", Long.class);
    }

    @AfterEach
    void cleanUp() {
        TestPurge.purge(jdbc, List.of(sem.getId()), List.of(c.getId()), List.of(c.getUser().getId()),
                t.program.getId(), t.program.getCollege().getId(), null);
        jdbc.update("delete from directors where id = ?", t.program.getCollege().getDirector().getId());
    }

    // ================================================================== the formatter (shared cases)

    @Test
    void theFormatterMatchesTheSharedCases() throws Exception {
        JsonNode cases;
        try (InputStream in = new ClassPathResource("batch29/address-format-cases.json").getInputStream()) {
            cases = json.readTree(in);
        }
        assertTrue(cases.get("format").size() >= 8);
        for (JsonNode k : cases.get("format")) {
            JsonNode in = k.get("in");
            String[] p = new String[5];
            for (int i = 0; i < 5; i++) p[i] = in.get(i).isNull() ? null : in.get(i).asString();
            assertEquals(k.get("out").asString(), AddressFormat.format(p[0], p[1], p[2], p[3], p[4]), in.toString());
        }
        for (JsonNode k : cases.get("city")) {
            assertEquals(k.get("out").asString(), AddressFormat.cityDisplay(k.get("in").asString()));
        }
        assertEquals("Bayanihan City, Lalawigan Demo",
                AddressFormat.location(new AddressParts(null, "Poblacion", BRGY, "City of Bayanihan", CITY, "Lalawigan Demo", PROV, null)));
    }

    // ================================================================== validation (the server never trusts the dropdown)

    @Test
    void validationChecksCodesParentsZipLengthsAndAngles() {
        assertTrue(psgc.available());
        assertEquals("TEST", psgc.version());

        AddressRules.Change ok = resolve(input("  12  Rizal St. ", PROV, CITY, BRGY, null, "2428"));
        assertEquals(AddressRules.Kind.STRUCTURED, ok.kind());
        assertEquals("12 Rizal St., Brgy. Poblacion, Bayanihan City, Lalawigan Demo 2428", ok.text());
        assertEquals("City of Bayanihan", ok.parts().getCity(), "the official PSGC name is kept");
        assertEquals("Poblacion", ok.parts().getBarangay(), "names come from the list, not the client");

        assertErrors(input("", "0000000000", CITY, BRGY, null, ""), "addressProvince");
        assertErrors(input("", PROV, CITY_P2, BRGY, null, ""), "addressCity");        // city of another province
        assertErrors(input("", PROV, CITY_2, BRGY, null, ""), "addressBarangay");     // barangay of another city
        assertErrors(input("", PROV, CITY, "9999999999", null, ""), "addressBarangay");
        assertErrors(input("", PROV, CITY, null, "", ""), "addressBarangay");          // nothing chosen
        assertErrors(input("", PROV, CITY, BRGY, null, "24280"), "addressZip");
        assertErrors(input("", PROV, CITY, BRGY, null, "24a8"), "addressZip");
        assertErrors(input("<b>", PROV, CITY, BRGY, null, ""), "addressStreet");
        assertErrors(input("x".repeat(151), PROV, CITY, BRGY, null, ""), "addressStreet");
        assertErrors(input("", PROV, CITY, null, "Sitio <X>", ""), "addressBarangay");
        assertErrors(input("", PROV, CITY, null, "y".repeat(121), ""), "addressBarangay");

        // "My barangay isn't listed": tinype, walang code
        AddressRules.Change typed = resolve(input("", PROV, CITY, null, "  Bagong  Silang ", ""));
        assertEquals("Brgy. Bagong Silang, Bayanihan City, Lalawigan Demo", typed.text());
        assertNull(typed.parts().getBarangayCode());
        assertNull(typed.parts().getStreet(), "a blank street is NULL");
        assertNull(typed.parts().getZip(), "a blank ZIP is NULL");

        // Numbered barangay
        assertEquals("Brgy. 12, Bayanihan City, Lalawigan Demo", resolve(input("", PROV, CITY, BRGY_12, null, "")).text());
    }

    @Test
    void textIsForCoordinatorsOnlyAndUnchangedTextIsKept() {
        FieldErrors e = new FieldErrors();
        assertEquals(AddressRules.Kind.KEEP, AddressRules.resolve(psgc, e, "address", null, " Old  text ", "Old text", false, true).kind());
        assertTrue(e.isEmpty(), "unchanged old text is kept, even where text isn't allowed");

        e = new FieldErrors();
        AddressRules.resolve(psgc, e, "address", null, "New text", "Old text", false, true);
        assertTrue(e.map().containsKey("addressProvince"), e.map().toString());

        e = new FieldErrors();
        AddressRules.Change text = AddressRules.resolve(psgc, e, "address", null, "Unit 5, 1 Abroad Rd, Singapore", "Old", true, true);
        assertTrue(e.isEmpty());
        assertEquals(AddressRules.Kind.TEXT, text.kind());

        e = new FieldErrors();
        AddressRules.resolve(psgc, e, "address", null, "a<b", "Old", true, true);
        assertTrue(e.map().containsKey("address"));

        e = new FieldErrors();
        AddressRules.resolve(psgc, e, "address", null, null, null, true, true);
        assertTrue(e.map().containsKey("addressProvince"), "required and nothing saved yet");
    }

    @Test
    void aMissingListRefusesStructuredAddressesButKeepsOldText() {
        PsgcList none = new PsgcList(new org.springframework.core.io.DefaultResourceLoader(), "classpath:batch29/missing.json");
        assertFalse(none.available());
        FieldErrors e = new FieldErrors();
        AddressRules.resolve(none, e, "address", input("", PROV, CITY, BRGY, null, ""), null, null, true, true);
        assertTrue(e.map().get("addressProvince").contains("isn't available"));
        e = new FieldErrors();
        assertEquals(AddressRules.Kind.KEEP, AddressRules.resolve(none, e, "address", null, "Old", "Old", false, true).kind());
        assertTrue(e.isEmpty());
    }

    // ================================================================== companies

    @Test
    void addCompanyStoresThePartsTheFormattedTextAndTheLocation() throws Exception {
        Map<String, Object> b = coordinatorForm("B29 Structured");
        b.remove("address");
        b.put("addressParts", parts("7 Mabini Rd", PROV, CITY, BRGY, null, "2428"));
        b.put("location", null);
        ok(send(post("/api/coordinator/companies"), coord(), b));

        Map<String, Object> row = companyRow("B29 Structured");
        assertEquals("7 Mabini Rd, Brgy. Poblacion, Bayanihan City, Lalawigan Demo 2428", row.get("address"));
        assertEquals("Bayanihan City, Lalawigan Demo", row.get("location"), "Q8: location is City, Province");
        assertEquals("7 Mabini Rd", row.get("addr_street"));
        assertEquals("Poblacion", row.get("addr_barangay"));
        assertEquals(BRGY, row.get("addr_barangay_code"));
        assertEquals("City of Bayanihan", row.get("addr_city"));
        assertEquals(CITY, row.get("addr_city_code"));
        assertEquals("Lalawigan Demo", row.get("addr_province"));
        assertEquals(PROV, row.get("addr_province_code"));
        assertEquals("2428", row.get("addr_zip"));

        // Sa listahan ng company: ang mga bahagi para punan ang form
        JsonNode list = ok(send(get("/api/coordinator/companies?semesterId=" + sem.getId()), coord(), null));
        JsonNode item = find(list, "B29 Structured");
        assertEquals(CITY, item.get("addressParts").get("cityCode").asString());

        // Mali: per-field na error
        Map<String, Object> bad = coordinatorForm("B29 Bad");
        bad.remove("address");
        bad.put("addressParts", parts("", PROV, CITY_P2, BRGY, null, "12"));
        JsonNode errs = body(send(post("/api/coordinator/companies"), coord(), bad)).get("fieldErrors");
        assertTrue(errs.has("addressCity") && errs.has("addressZip"), errs.toString());
    }

    @Test
    void editingAnOldCompanyDoesNotForceANewAddress() throws Exception {
        // Lumang tinype na address (gaya ng dati)
        Map<String, Object> add = coordinatorForm("B29 Old Co");
        add.put("address", "Km 5, Old National Highway, Somewhere");
        add.put("location", "Near the market");
        ok(send(post("/api/coordinator/companies"), coord(), add));
        long id = ((Number) companyRow("B29 Old Co").get("id")).longValue();

        JsonNode item = find(ok(send(get("/api/coordinator/companies?semesterId=" + sem.getId()), coord(), null)), "B29 Old Co");
        assertTrue(item.get("addressParts").isNull(), "old text: no parts (the nudge shows)");

        // Ibang field lang ang binago; ipinapadala ang lumang address na hindi binago
        Map<String, Object> edit = coordinatorForm("B29 Old Co Renamed");
        edit.put("address", "Km 5, Old National Highway, Somewhere");
        edit.put("location", "Near the market");
        ok(send(put("/api/coordinator/companies/" + id), coord(), edit));
        Map<String, Object> row = companyRowById(id);
        assertEquals("B29 Old Co Renamed", row.get("name"), "the other fields save normally");
        assertEquals("Km 5, Old National Highway, Somewhere", row.get("address"), "the address is untouched");
        assertNull(row.get("addr_city_code"));
        assertEquals("Near the market", row.get("location"));

        // Ang link-request review din (coordinator)
        Map<String, Object> pub = publicForm("B29 Pending");
        ok(send(post("/api/public/company-requests/submit"), null, pub));
        long pending = ((Number) companyRow("B29 Pending").get("id")).longValue();
        jdbc.update("update companies set address = 'Old typed address', addr_street = null, addr_barangay = null, "
                + "addr_barangay_code = null, addr_city = null, addr_city_code = null, addr_province = null, "
                + "addr_province_code = null, addr_zip = null where id = ?", pending);
        Map<String, Object> review = reviewForm("B29 Pending Edited");
        review.put("address", "Old typed address");
        ok(send(put("/api/coordinator/company-requests/link-requests/" + pending), coord(), review));
        Map<String, Object> pr = companyRowById(pending);
        assertEquals("B29 Pending Edited", pr.get("name"));
        assertEquals("Old typed address", pr.get("address"));

        // Ang "Update address": bahagi-bahagi na ngayon
        ok(send(patch("/api/coordinator/tracking/company-info/company/" + id + "/address"), coord(),
                Map.of("addressParts", parts("", PROV, CITY, BRGY, null, ""),
                        "previous", "Km 5, Old National Highway, Somewhere")));
        assertEquals("Brgy. Poblacion, Bayanihan City, Lalawigan Demo", companyRowById(id).get("address"));
        assertEquals("Bayanihan City, Lalawigan Demo", companyRowById(id).get("location"));
    }

    @Test
    void thePublicFormIsStructuredOnly() throws Exception {
        Map<String, Object> typed = publicForm("B29 Typed");
        typed.remove("addressParts");
        typed.put("address", "1 Typed St, Some City");
        MvcResult r = send(post("/api/public/company-requests/submit"), null, typed);
        assertEquals(400, code(r), text(r));
        assertTrue(body(r).get("fieldErrors").has("addressProvince"), text(r));

        ok(send(post("/api/public/company-requests/submit"), null, publicForm("B29 Public")));
        Map<String, Object> row = companyRow("B29 Public");
        assertEquals("1 Sample St, Brgy. Poblacion, Bayanihan City, Lalawigan Demo", row.get("address"));
        assertEquals("Bayanihan City, Lalawigan Demo", row.get("location"));

        JsonNode list = ok(send(get("/api/coordinator/company-requests?semesterId=" + sem.getId()), coord(), null));
        JsonNode mine = null;
        for (JsonNode n : list.path("linkRequests")) if ("B29 Public".equals(n.get("companyName").asString())) mine = n;
        assertNotNull(mine, list.toString());
        assertEquals(BRGY, mine.get("addressParts").get("barangayCode").asString());
    }

    @Test
    void theCoordinatorMayTypeTheFullAddressAndItClearsTheParts() throws Exception {
        Map<String, Object> b = coordinatorForm("B29 Text");
        b.remove("address");
        b.put("addressParts", parts("", PROV, CITY, BRGY, null, ""));
        ok(send(post("/api/coordinator/companies"), coord(), b));
        long id = ((Number) companyRow("B29 Text").get("id")).longValue();

        String url = "/api/coordinator/tracking/company-info/company/" + id + "/address";
        // Stale: iba na ang nasa system
        assertEquals(409, code(send(patch(url), coord(), Map.of("address", "Elsewhere", "previous", "Not what is saved"))));
        JsonNode res = ok(send(patch(url), coord(), Map.of("address", "Unit 5, 1 Abroad Rd, Singapore 000001",
                "previous", "Brgy. Poblacion, Bayanihan City, Lalawigan Demo")));
        assertTrue(res.get("addressParts").isNull());
        Map<String, Object> row = companyRowById(id);
        assertEquals("Unit 5, 1 Abroad Rd, Singapore 000001", row.get("address"));
        assertNull(row.get("addr_city_code"), "text clears the parts");

        // Error bawat bahagi mula sa dialog
        MvcResult bad = send(patch(url), coord(), Map.of("addressParts", parts("", PROV, CITY, null, "", "x")));
        assertEquals(400, code(bad));
        assertTrue(body(bad).get("fieldErrors").has("addressBarangay"));
        assertTrue(body(bad).get("fieldErrors").has("addressZip"));
    }

    @Test
    void aRowChangedBehindThePartsFallsBackToText() throws Exception {
        Map<String, Object> b = coordinatorForm("B29 Behind");
        b.remove("address");
        b.put("addressParts", parts("", PROV, CITY, BRGY, null, ""));
        ok(send(post("/api/coordinator/companies"), coord(), b));
        long id = ((Number) companyRow("B29 Behind").get("id")).longValue();
        // Gaya ng lumang bersyon pagkatapos ng rollback: address lang ang binago
        jdbc.update("update companies set address = 'Changed by an older version' where id = ?", id);
        JsonNode item = find(ok(send(get("/api/coordinator/companies?semesterId=" + sem.getId()), coord(), null)), "B29 Behind");
        assertTrue(item.get("addressParts").isNull(), "no longer matches: shown as old text");
        assertEquals("Changed by an older version", item.get("address").asString());
    }

    @Test
    void anOlderVersionCanStillInsertWithoutTheNewColumns() {
        jdbc.update("insert into companies (coordinator_id, semester_id, name, address, imsup_fullname, is_archived) "
                + "values (?, ?, 'B29 Old Insert', 'Plain old text', 'Someone', 0)", c.getId(), sem.getId());
        Map<String, Object> row = companyRow("B29 Old Insert");
        assertEquals("Plain old text", row.get("address"));
        assertNull(row.get("addr_city_code"));
        for (String table : List.of("companies", "students")) {
            for (String col : List.of("addr_street", "addr_barangay", "addr_barangay_code", "addr_city", "addr_city_code",
                    "addr_province", "addr_province_code", "addr_zip")) {
                assertEquals("YES", jdbc.queryForObject("select is_nullable from information_schema.columns where "
                        + "table_schema = database() and table_name = ? and column_name = ?", String.class, table, col),
                        table + "." + col);
            }
        }
    }

    @Test
    void exportsKeepTheirHeadersAndShowTheFormattedText() throws Exception {
        ok(send(post("/api/public/company-requests/submit"), null, publicForm("B29 Export")));
        long id = ((Number) companyRow("B29 Export").get("id")).longValue();
        ok(send(post("/api/coordinator/company-requests/link-requests/" + id + "/approve"), coord(), null));

        MvcResult list = send(get("/api/coordinator/companies/listing/export.csv?semesterId=" + sem.getId()
                + "&columns=company,address,location"), coord(), null);
        assertEquals(200, code(list), text(list));
        String csv = text(list);
        String header = csv.lines().filter(l -> l.toLowerCase().contains("address")).findFirst().orElseThrow();
        assertFalse(header.toLowerCase().contains("barangay"), "Q7: no new columns: " + header);
        assertTrue(csv.contains("1 Sample St, Brgy. Poblacion, Bayanihan City, Lalawigan Demo"), csv);
    }

    @Test
    void theReportCanNoLongerApplyACompanyAddress() throws Exception {
        Map<String, Object> b = coordinatorForm("B29 Report");
        ok(send(post("/api/coordinator/companies"), coord(), b));
        long id = ((Number) companyRow("B29 Report").get("id")).longValue();
        CoordinatorSavedReport report = tx.execute(x -> {
            CoordinatorSavedReport sr = new CoordinatorSavedReport();
            sr.setCoordinatorId(c.getId());
            sr.setSemesterId(sem.getId());
            sr.setReportType("LIST");
            sr.setTitle("B29 Saved");
            sr.setContent("{}");
            sr.setClientUpdatedAt(1L);
            em.persist(sr);
            return sr;
        });
        List<com.iodev.practicum.dto.ReportDtos.ApplyChange> changes = List.of(new com.iodev.practicum.dto.ReportDtos.ApplyChange(
                "company:" + id + ":address", "company", id, "address", "Somewhere new", "2 Sample Ave, Made-up City", null));
        com.iodev.practicum.dto.ReportDtos.ApplyPreview preview = tx.execute(x -> reportWriteBack.preview(c, report, changes));
        assertFalse(preview.ok());
        assertTrue(preview.rows().get(0).problem().contains("address form"), preview.toString());
        assertEquals("2 Sample Ave, Made-up City", companyRowById(id).get("address"));
    }

    @Test
    void anArchivedSemesterBlocksTheAddressForms() throws Exception {
        Map<String, Object> b = coordinatorForm("B29 Archived");
        ok(send(post("/api/coordinator/companies"), coord(), b));
        long id = ((Number) companyRow("B29 Archived").get("id")).longValue();
        jdbc.update("update semesters set is_archived = 1 where id = ?", sem.getId());
        try {
            MvcResult r = send(patch("/api/coordinator/tracking/company-info/company/" + id + "/address"), coord(),
                    Map.of("addressParts", parts("", PROV, CITY, BRGY, null, "")));
            assertEquals(409, code(r), text(r));
            assertEquals("2 Sample Ave, Made-up City", companyRowById(id).get("address"));
        } finally {
            jdbc.update("update semesters set is_archived = 0 where id = ?", sem.getId());
        }
    }

    // ================================================================== students

    @Test
    void editingAnOldStudentDoesNotForceANewAddress() {
        Student s = newStudent("29A");
        String old = s.getAddress();
        Authentication a = as(s.getEmail());

        // Ibang field lang (walang address sa body)
        assertEquals(200, studentProfile.updateProfile(Map.of("guardian", "Demo Guardian"), a).getStatusCode().value());
        // Kasama ang hindi binagong lumang address (gaya ng form na nagpapadala ng lahat)
        assertEquals(200, studentProfile.updateProfile(Map.of("parent", "Demo Parent", "address", old), a).getStatusCode().value());
        Map<String, Object> row = studentRow(s.getId());
        assertEquals(old, row.get("address"), "untouched");
        assertEquals("Demo Parent", row.get("parent"));
        assertNull(row.get("addr_city_code"));

        // Bagong tinype na teksto: hindi tinatanggap mula sa student
        ResponseEntity<?> typed = studentProfile.updateProfile(Map.of("address", "Some new typed text"), a);
        assertEquals(400, typed.getStatusCode().value());
        assertEquals(old, studentRow(s.getId()).get("address"));

        // Bahagi-bahagi
        ResponseEntity<?> ok = studentProfile.updateProfile(Map.of("addressParts",
                parts("", PROV, CITY, null, "Purok 3", "")), a);
        assertEquals(200, ok.getStatusCode().value(), String.valueOf(ok.getBody()));
        assertEquals("Brgy. Purok 3, Bayanihan City, Lalawigan Demo", studentRow(s.getId()).get("address"));
    }

    @Test
    void firstSetupKeepsAnOldAddressAndAcceptsAStructuredOne() {
        Student s = newStudent("29B");
        tx.executeWithoutResult(x -> em.createQuery("update Student st set st.profileRequired = true where st.id = :id")
                .setParameter("id", s.getId()).executeUpdate());
        String old = s.getAddress();
        ResponseEntity<?> r = studentProfile.completeProfile(new CompleteProfileRequest(null, "2003-01-01", old,
                "Demo Parent", null, null), as(s.getEmail()));
        assertEquals(200, r.getStatusCode().value(), String.valueOf(r.getBody()));
        assertEquals(old, studentRow(s.getId()).get("address"));

        Student s2 = newStudent("29C");
        tx.executeWithoutResult(x -> em.createQuery("update Student st set st.profileRequired = true, st.address = null where st.id = :id")
                .setParameter("id", s2.getId()).executeUpdate());
        ResponseEntity<?> missing = studentProfile.completeProfile(new CompleteProfileRequest(null, "2003-01-01", null,
                "Demo Parent", null, null), as(s2.getEmail()));
        assertEquals(400, missing.getStatusCode().value());
        ResponseEntity<?> done = studentProfile.completeProfile(new CompleteProfileRequest(null, "2003-01-01", null,
                "Demo Parent", null, new AddressRules.Input("", PROV, CITY, BRGY, null, "")), as(s2.getEmail()));
        assertEquals(200, done.getStatusCode().value(), String.valueOf(done.getBody()));
        assertEquals("Brgy. Poblacion, Bayanihan City, Lalawigan Demo", studentRow(s2.getId()).get("address"));
    }

    @Test
    void theCoordinatorEditsAStudentAddressStructuredOrTyped() throws Exception {
        Student s = newStudent("29D");
        String url = "/api/coordinator/student-management/" + s.getId() + "/address";
        JsonNode row = ok(send(patch(url), coord(), Map.of("addressParts", parts("3 Luna St", PROV, CITY, BRGY_12, null, "2428"))));
        assertEquals("3 Luna St, Brgy. 12, Bayanihan City, Lalawigan Demo 2428", row.get("address").asString());
        assertEquals(BRGY_12, row.get("addressParts").get("barangayCode").asString());

        row = ok(send(patch(url), coord(), Map.of("address", "Typed by the coordinator")));
        assertTrue(row.get("addressParts").isNull());
        assertNull(studentRow(s.getId()).get("addr_city_code"));

        // Ibang coordinator: hindi puwede
        Coordinator other = tx.execute(x -> t.coordinator("b29x"));
        try {
            assertEquals(403, code(send(patch(url), jwt.generateToken(other.getUser().getEmail()),
                    Map.of("address", "Not mine"))));
        } finally {
            TestPurge.purge(jdbc, List.of(), List.of(other.getId()), List.of(other.getUser().getId()), null, null, null);
        }
    }

    // ================================================================== data file (when present)

    @Test
    void theBundledListMatchesTheFrontendFilesWhenPresent() throws Exception {
        ClassPathResource gz = new ClassPathResource("psgc/psgc.json.gz");
        Path index = Path.of("../frontend/public/psgc/index.json");
        // Wala pa ang totoong listahan: "skipped" (hindi tahimik na pumapasa); tingnan ang result-batch-29.md
        Assumptions.assumeTrue(gz.exists() && Files.exists(index), "The PSGC list is not built yet");
        JsonNode backend;
        try (InputStream in = new GZIPInputStream(gz.getInputStream())) {
            backend = json.readTree(in);
        }
        JsonNode front = json.readTree(Files.readString(index));
        assertEquals(front.get("version").asString(), backend.get("version").asString());
        assertEquals(front.get("provinces").size(), backend.get("provinces").size());
        Set<String> codes = new HashSet<>();
        for (int i = 0; i < front.get("provinces").size(); i++) {
            JsonNode fp = front.get("provinces").get(i);
            JsonNode bp = backend.get("provinces").get(i);
            assertEquals(fp.get("code").asString(), bp.get("code").asString());
            assertTrue(codes.add(fp.get("code").asString()));
            JsonNode file = json.readTree(Files.readString(Path.of("../frontend/public/psgc/" + fp.get("code").asString() + ".json")));
            for (int j = 0; j < fp.get("cities").size(); j++) {
                String cc = fp.get("cities").get(j).get("code").asString();
                assertEquals(cc, bp.get("cities").get(j).get("code").asString());
                assertTrue(codes.add(cc), "every city is in one province: " + cc);
                assertEquals(file.get("cities").get(cc).toString(), bp.get("cities").get(j).get("barangays").toString());
            }
        }
    }

    // ================================================================== helpers

    private AddressRules.Input input(String street, String prov, String city, String brgyCode, String brgy, String zip) {
        return new AddressRules.Input(street, prov, city, brgyCode, brgy, zip);
    }

    private Map<String, Object> parts(String street, String prov, String city, String brgyCode, String brgy, String zip) {
        Map<String, Object> m = new HashMap<>();
        m.put("street", street);
        m.put("provinceCode", prov);
        m.put("cityCode", city);
        m.put("barangayCode", brgyCode);
        m.put("barangay", brgy);
        m.put("zip", zip);
        return m;
    }

    private AddressRules.Change resolve(AddressRules.Input in) {
        FieldErrors e = new FieldErrors();
        AddressRules.Change ch = AddressRules.resolve(psgc, e, "address", in, null, null, false, true);
        assertTrue(e.isEmpty(), e.map().toString());
        return ch;
    }

    private void assertErrors(AddressRules.Input in, String... keys) {
        FieldErrors e = new FieldErrors();
        e.add("other", "An error of another field stays.");
        AddressRules.Change ch = AddressRules.resolve(psgc, e, "address", in, null, null, false, true);
        assertEquals(AddressRules.Kind.KEEP, ch.kind());
        for (String k : keys) assertTrue(e.map().containsKey(k), k + " in " + e.map());
        assertTrue(e.map().containsKey("other"));
    }

    private Student newStudent(String key) {
        return tx.execute(x -> t.student(c, sem, "2099-" + key + "-" + t.tag, "Pending", null));
    }

    private static Authentication as(String email) {
        return new UsernamePasswordAuthenticationToken(email, null, List.of());
    }

    private Map<String, Object> publicForm(String name) {
        Map<String, Object> b = new HashMap<>();
        b.put("token", link.getToken());
        b.put("companyName", name);
        b.put("natureId", natureId);
        b.put("addressParts", parts("1 Sample St", PROV, CITY, BRGY, null, ""));
        b.put("contactFullname", "Ana Cruz");
        b.put("hasDepartments", false);
        b.put("departments", List.of(Map.of("slots", 2)));
        b.put("consent", true);
        b.put("supervisorPermission", true);
        return b;
    }

    private Map<String, Object> reviewForm(String name) {
        Map<String, Object> b = new HashMap<>();
        b.put("companyName", name);
        b.put("natureId", natureId);
        b.put("contactFullname", "Ana Cruz");
        b.put("hasDepartments", false);
        b.put("departments", List.of(Map.of("slots", 2)));
        return b;
    }

    private Map<String, Object> coordinatorForm(String name) {
        Map<String, Object> b = new HashMap<>();
        b.put("semesterId", sem.getId());
        b.put("name", name);
        b.put("address", "2 Sample Ave, Made-up City");
        b.put("natureId", natureId);
        b.put("supervisorName", "Ben Reyes");
        b.put("hasDepartments", false);
        b.put("naSlots", 1);
        return b;
    }

    private Map<String, Object> companyRow(String name) {
        return jdbc.queryForMap("select * from companies where semester_id = ? and name = ?", sem.getId(), name);
    }

    private Map<String, Object> companyRowById(long id) {
        return jdbc.queryForMap("select * from companies where id = ?", id);
    }

    private Map<String, Object> studentRow(long id) {
        return jdbc.queryForMap("select * from students where id = ?", id);
    }

    private JsonNode find(JsonNode list, String name) {
        for (JsonNode n : list.isArray() ? list : list.path("companies")) {
            if (name.equals(n.path("name").asString())) return n;
        }
        throw new AssertionError(name + " not in " + list);
    }

    private String coord() {
        return jwt.generateToken(c.getUser().getEmail());
    }

    private MvcResult send(AbstractMockHttpServletRequestBuilder<?> req, String bearer, Object body) throws Exception {
        String ip = "10.29." + (IP.get() / 250) + "." + (IP.getAndIncrement() % 250);
        req.with(r -> { r.setRemoteAddr(ip); return r; });
        if (bearer != null) req.header("Authorization", "Bearer " + bearer);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        return mvc.perform(req).andReturn();
    }

    private JsonNode ok(MvcResult r) throws Exception {
        assertEquals(200, code(r), r.getRequest().getRequestURI() + " -> " + text(r) + " " + r.getResolvedException());
        String s = text(r);
        return s.isBlank() ? json.createObjectNode() : json.readTree(s);
    }

    private JsonNode body(MvcResult r) throws Exception {
        return json.readTree(text(r));
    }

    private static int code(MvcResult r) { return r.getResponse().getStatus(); }
    private static String text(MvcResult r) throws Exception { return r.getResponse().getContentAsString(); }
}

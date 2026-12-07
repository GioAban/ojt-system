package com.iodev.practicum.service;

import com.iodev.practicum.controller.CompanyManagementController;
import com.iodev.practicum.controller.StudentCompanyDirectoryController;
import com.iodev.practicum.dto.CompanyManagementDtos.CompaniesResponse;
import com.iodev.practicum.dto.CompanyManagementDtos.CompanyItem;
import com.iodev.practicum.dto.CompanyManagementDtos.DepartmentItem;
import com.iodev.practicum.dto.StudentDirectoryDtos.DirectoryCompany;
import com.iodev.practicum.dto.StudentDirectoryDtos.DirectoryDepartment;
import com.iodev.practicum.dto.StudentDirectoryDtos.DirectoryList;
import com.iodev.practicum.model.*;
import com.iodev.practicum.security.JwtUtil;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Batch 19: Companies directory ng student (basa lang). Bawat sensitibong field ng fixture ay may natatanging
 * "marker" na halaga; tinitingnan ang mismong JSON (sa totoong filter chain) na wala ni isa sa mga ito. Gawa-gawang
 * datos lang.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Batch19DirectoryTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private StudentDirectoryService directory;
    @Autowired private StudentCompanyDirectoryController controller;
    @Autowired private CompanyManagementController coordinatorCompanies;

    private final JsonMapper json = JsonMapper.builder().build();

    /** Mga halagang hindi dapat lumabas kahit saan sa sagot */
    private static final List<String> MARKERS = List.of(
            "0917-111-0001", "Marker Supervisor Zeta", "Marker Position Zeta", "0917-111-0002",
            "marker-sup@example.test", "Marker ID Type", "MARK-ID-123", "Marker internal reason",
            "Marker request skills", "Marker Dept Supervisor", "Marker Dept Position", "0917-111-0003",
            "marker-dept@example.test", "marker-secret", "marker-photo.png", "marker-moa-file.pdf",
            "2026-01-15", "2099-12-31", "2001-01-01", "Marker decline reason", "Zebulon", "Markerson", "B19DIR-",
            "Archived Dept Marker", "Pending Dept Marker", "Archived Co Marker", "Hidden Request Marker",
            "Other Coord Marker", "Other Sem Marker", "N/A", "@test.local", "0917-111-0004");

    /** Mga key na hindi dapat nasa directory (kahit walang laman) */
    private static final Pattern FORBIDDEN_KEY = Pattern.compile(
            "(?i).*(supervisor|imsup|contact|email|phone|moa|signed|file|student|requested|decline|privacy"
                    + "|identity|idnumber|idtype|password|archived|request|coordinator|reason|photo|consent).*");

    private record World(TestData t, Semester sem, Coordinator c, Student viewer, Company acme, Department it,
                         Department hr, Company solo, Company mixed, Company archivedCo, Company hidden,
                         Company otherCoord, Company otherSem) {}

    private World world(String name) {
        TestData t = new TestData(em);
        Semester sem = t.semester("B19D " + name + " " + t.tag);
        Semester sem2 = t.semester("B19D2 " + name + " " + t.tag);
        Coordinator c = t.coordinator("b19d" + name);
        Coordinator other = t.coordinator("b19do" + name);

        Company acme = t.company(c, sem, "Northwind Logistics " + t.tag);
        acme.setContactNumber("0917-111-0001");
        acme.setImsupFullname("Marker Supervisor Zeta");
        acme.setImsupPosition("Marker Position Zeta");
        acme.setImsupContactNumber("0917-111-0002");
        acme.setImsupEmail("marker-sup@example.test");
        acme.setImsupCompEvidIdentity("Marker ID Type");
        acme.setImsupCompEvidIdentityNo("MARK-ID-123");
        acme.setRequestReason("Marker internal reason");
        acme.setRequestSkills("Marker request skills");
        acme.setDescription("Moves parcels around the demo city.");
        acme.setLocation("Near the port gate");
        Department it = t.department(acme, "IT Department");
        it.setSlots(4);
        it.setSupervisorFullname("Marker Dept Supervisor");
        it.setSupervisorPosition("Marker Dept Position");
        it.setSupervisorContactNumber("0917-111-0003");
        it.setSupervisorEmail("marker-dept@example.test");
        it.setSupervisorPassword("marker-secret");
        it.setSupervisorPhoto("marker-photo.png");
        it.setSignedMoa("marker-moa-file.pdf");
        it.setMoaStart("2026-01-15");
        it.setMoaExpiration("2099-12-31");
        it.setDeclineReason("Marker decline reason");
        Department hr = t.department(acme, "Human Resources");
        hr.setSlots(3);
        Department archivedDept = t.department(acme, "Archived Dept Marker");
        archivedDept.setSlots(5);
        archivedDept.setIsArchived(true);

        Company solo = t.company(c, sem, "Harbor Bakery " + t.tag);
        Department na = t.department(solo, "N/A");
        na.setSlots(2);
        na.setMoaExpiration("2001-01-01");

        Company mixed = t.company(c, sem, "Mabini Clinic " + t.tag);
        Department sales = t.department(mixed, "Sales");
        sales.setSlots(2);
        Department pending = t.department(mixed, "Pending Dept Marker");
        pending.setSlots(5);
        pending.setStatus("pending");

        Company archivedCo = t.company(c, sem, "Archived Co Marker " + t.tag);
        archivedCo.setIsArchived(true);
        t.department(archivedCo, "Ops");
        Company hidden = t.company(c, sem, "Hidden Request Marker " + t.tag);
        hidden.setRequestStatus("pending");
        t.department(hidden, "Ops");
        Company otherCoord = t.company(other, sem, "Other Coord Marker " + t.tag);
        t.department(otherCoord, "Ops");
        Company otherSem = t.company(c, sem2, "Other Sem Marker " + t.tag);
        t.department(otherSem, "Ops");

        // Mga naka-place (ang pangalan ay marker: hindi dapat lumabas)
        for (int i = 0; i < 2; i++) marked(t.student(c, sem, "B19DIR-IT" + i + "-" + t.tag, "Deployed", it));
        for (int i = 0; i < 3; i++) marked(t.student(c, sem, "B19DIR-HR" + i + "-" + t.tag, "Deployed", hr));
        marked(t.student(c, sem, "B19DIR-NA-" + t.tag, "Deployed", na));
        Student viewer = t.student(c, sem, "B19V-" + t.tag, "Approved", null);
        viewer.setContact("0917-111-0004");
        em.flush();
        return new World(t, sem, c, viewer, acme, it, hr, solo, mixed, archivedCo, hidden, otherCoord, otherSem);
    }

    private static void marked(Student s) {
        s.setFirstname("Zebulon");
        s.setLastname("Markerson");
    }

    private String token(Student s) {
        return "Bearer " + jwt.generateToken(s.getEmail());
    }

    private MvcResult call(String path, String authorization) throws Exception {
        var req = get(path);
        if (authorization != null) req = req.header("Authorization", authorization);
        return mvc.perform(req).andReturn();
    }

    private static void collectKeys(JsonNode node, Set<String> keys) {
        if (node.isObject()) {
            for (Map.Entry<String, JsonNode> e : node.properties()) {
                keys.add(e.getKey());
                collectKeys(e.getValue(), keys);
            }
        } else if (node.isArray()) {
            for (JsonNode n : node) collectKeys(n, keys);
        }
    }

    private void assertClean(String body) {
        Set<String> keys = new java.util.TreeSet<>();
        collectKeys(json.readTree(body), keys);
        List<String> bad = keys.stream().filter(k -> FORBIDDEN_KEY.matcher(k).matches()).toList();
        assertEquals(List.of(), bad, "sensitive keys in " + keys);
        for (String m : MARKERS) assertFalse(body.contains(m), "leaked: " + m);
        assertFalse(Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.]+").matcher(body).find(), "an email address leaked");
    }

    // ---------------------------------------------------------------------
    // Walang sensitibong datos (sa totoong JSON)
    // ---------------------------------------------------------------------

    @Test
    void listJsonCarriesNoSensitiveKeyOrValue() throws Exception {
        World w = world("list");
        MvcResult r = call("/api/student/company-directory", token(w.viewer()));
        assertEquals(200, r.getResponse().getStatus());
        String body = r.getResponse().getContentAsString();
        assertClean(body);

        JsonNode root = json.readTree(body);
        assertEquals(w.sem().getSemester(), root.get("semester").asString());
        List<String> names = new ArrayList<>();
        for (JsonNode c : root.get("companies")) names.add(c.get("name").asString());
        assertEquals(List.of(w.solo().getName(), w.mixed().getName(), w.acme().getName()), names);
        // Mga pampublikong field na nandoon
        JsonNode acme = root.get("companies").get(2);
        assertEquals("Moves parcels around the demo city.", acme.get("description").asString());
        assertEquals("Near the port gate", acme.get("location").asString());
        assertEquals("Address", acme.get("address").asString());
        assertEquals("NL", acme.get("initials").asString());
    }

    @Test
    void detailJsonCarriesNoSensitiveKeyOrValue() throws Exception {
        World w = world("detail");
        for (Company c : List.of(w.acme(), w.solo(), w.mixed())) {
            MvcResult r = call("/api/student/company-directory/" + c.getId(), token(w.viewer()));
            assertEquals(200, r.getResponse().getStatus(), c.getName());
            assertClean(r.getResponse().getContentAsString());
        }
    }

    // ---------------------------------------------------------------------
    // Saklaw
    // ---------------------------------------------------------------------

    @Test
    void onlyOwnCoordinatorSemesterAndVisibleCompaniesAndDepartments() throws Exception {
        World w = world("scope");
        DirectoryList list = directory.list(w.viewer());
        Set<Long> ids = list.companies().stream().map(DirectoryCompany::id).collect(Collectors.toSet());
        assertEquals(Set.of(w.acme().getId(), w.solo().getId(), w.mixed().getId()), ids);

        for (Company hiddenCo : List.of(w.archivedCo(), w.hidden(), w.otherCoord(), w.otherSem())) {
            assertEquals(404, call("/api/student/company-directory/" + hiddenCo.getId(), token(w.viewer()))
                    .getResponse().getStatus(), hiddenCo.getName());
        }
        assertEquals(404, call("/api/student/company-directory/999999999", token(w.viewer()))
                .getResponse().getStatus());

        DirectoryCompany acme = byId(list).get(w.acme().getId());
        assertEquals(List.of("Human Resources", "IT Department"),
                acme.departments().stream().map(DirectoryDepartment::name).toList());
        DirectoryCompany mixed = byId(list).get(w.mixed().getId());
        assertEquals(List.of("Sales"), mixed.departments().stream().map(DirectoryDepartment::name).toList());
    }

    @Test
    void companyOnlyShowsItsOwnSlotsAndNeverTheNaName() {
        World w = world("solo");
        DirectoryCompany solo = byId(directory.list(w.viewer())).get(w.solo().getId());
        assertEquals(List.of(), solo.departments());
        assertEquals(2, solo.slots());
        assertEquals(1, solo.filled());
        assertEquals(1, solo.open());
        assertEquals(CompanySlots.ALMOST_FULL, solo.availability());
    }

    // ---------------------------------------------------------------------
    // Mga bilang
    // ---------------------------------------------------------------------

    @Test
    void slotsEqualTheCoordinatorsListForCompaniesWithoutPendingDepartments() {
        World w = world("equal");
        Map<Long, DirectoryCompany> dir = byId(directory.list(w.viewer()));
        Map<Long, CompanyItem> coord = coordinatorList(w);

        for (Company c : List.of(w.acme(), w.solo())) {
            DirectoryCompany d = dir.get(c.getId());
            CompanyItem k = coord.get(c.getId());
            assertEquals(k.slots(), d.slots(), c.getName());
            assertEquals(k.placed(), d.filled(), c.getName());
            assertEquals(Math.max(0, k.slots() - k.placed()), d.open(), c.getName());
            Map<Long, DepartmentItem> kd = k.departments().stream()
                    .collect(Collectors.toMap(DepartmentItem::id, Function.identity()));
            for (DirectoryDepartment dd : d.departments()) {
                assertEquals(kd.get(dd.id()).slots(), dd.slots(), dd.name());
                assertEquals(kd.get(dd.id()).filled(), dd.filled(), dd.name());
            }
        }
        DirectoryCompany acme = dir.get(w.acme().getId());
        assertEquals(7, acme.slots());
        assertEquals(5, acme.filled());
        assertEquals(2, acme.open());
        Map<String, DirectoryDepartment> byName = acme.departments().stream()
                .collect(Collectors.toMap(DirectoryDepartment::name, Function.identity()));
        assertEquals(CompanySlots.FULL, byName.get("Human Resources").availability());
        assertEquals(0, byName.get("Human Resources").open());
        assertEquals(CompanySlots.OPEN, byName.get("IT Department").availability());
    }

    /** Q-A5: ang student ay nakakakita lang ng approved na department, kaya mas mababa ang kabuuan */
    @Test
    void aPendingDepartmentIsLeftOutOfTheStudentsTotalOnly() {
        World w = world("pending");
        DirectoryCompany mixed = byId(directory.list(w.viewer())).get(w.mixed().getId());
        CompanyItem coord = coordinatorList(w).get(w.mixed().getId());
        assertEquals(7, coord.slots(), "the coordinator counts the pending department's 5 slots");
        assertEquals(2, mixed.slots(), "the student sees Sales only");
        assertEquals(2, mixed.open());
    }

    /** Q-A5: ang naiwang "N/A" (No department yet) katabi ng totoong department ay hindi nakikita, kaya wala sa kabuuan */
    @Test
    void aLeftoverNaBesideRealDepartmentsIsLeftOutOfTheStudentsTotalOnly() {
        World w = world("leftover");
        Department leftover = w.t().department(w.acme(), "N/A");
        leftover.setSlots(4);
        w.t().student(w.c(), w.sem(), "B19DIR-LN-" + w.t().tag, "Deployed", leftover);
        em.flush();
        DirectoryCompany acme = byId(directory.list(w.viewer())).get(w.acme().getId());
        CompanyItem coord = coordinatorList(w).get(w.acme().getId());
        assertEquals(11, coord.slots(), "the coordinator counts the leftover N/A");
        assertEquals(6, coord.placed());
        assertEquals(7, acme.slots(), "the student sees IT and HR only");
        assertEquals(5, acme.filled());
        assertEquals(List.of("Human Resources", "IT Department"),
                acme.departments().stream().map(DirectoryDepartment::name).toList());
        assertEquals(acme.slots(), acme.departments().stream().mapToInt(DirectoryDepartment::slots).sum());
    }

    @Test
    void availabilityAndPartnerBadge() {
        assertEquals(CompanySlots.NO_SLOTS, CompanySlots.availability(0, 0));
        assertEquals(CompanySlots.FULL, CompanySlots.availability(3, 3));
        assertEquals(CompanySlots.FULL, CompanySlots.availability(3, 5));
        assertEquals(0, CompanySlots.open(3, 5));
        assertEquals(CompanySlots.ALMOST_FULL, CompanySlots.availability(5, 4));
        assertEquals(CompanySlots.ALMOST_FULL, CompanySlots.availability(8, 6));
        assertEquals(CompanySlots.OPEN, CompanySlots.availability(8, 5));
        assertEquals("NL", StudentDirectoryService.initials("Northwind  Logistics Inc."));
        assertEquals("H", StudentDirectoryService.initials("Harbor"));

        World w = world("partner");
        Map<Long, DirectoryCompany> dir = byId(directory.list(w.viewer()));
        assertTrue(dir.get(w.acme().getId()).partner(), "valid MOA");
        assertFalse(dir.get(w.solo().getId()).partner(), "expired MOA");
        assertFalse(dir.get(w.mixed().getId()).partner(), "no MOA");
    }

    // ---------------------------------------------------------------------
    // Sino ang puwede
    // ---------------------------------------------------------------------

    @Test
    void onlyAStudentWithAFullAccountGetsIn() throws Exception {
        World w = world("http");
        String path = "/api/student/company-directory";
        int none = call(path, null).getResponse().getStatus();
        assertTrue(none == 401 || none == 403, "no token: " + none);
        assertEquals(403, call(path, "Bearer " + jwt.generateToken(w.c().getUser().getEmail()))
                .getResponse().getStatus(), "coordinator");

        Student setup = w.t().student(w.c(), w.sem(), "B19S-" + w.t().tag, "Approved", null);
        setup.setMustChangePassword(true);
        Student disabled = w.t().student(w.c(), w.sem(), "B19X-" + w.t().tag, "Approved", null);
        disabled.setDisabledAt(LocalDateTime.now());
        Student archived = w.t().student(w.c(), w.sem(), "B19R-" + w.t().tag, "Approved", null);
        archived.setIsArchived(true);
        Student notRegistered = w.t().student(w.c(), w.sem(), "B19N-" + w.t().tag, "Approved", null);
        notRegistered.setAccountState(Student.NOT_REGISTERED);
        em.flush();
        for (Student s : List.of(setup, disabled, archived, notRegistered)) {
            int code = call(path, token(s)).getResponse().getStatus();
            assertTrue(code == 401 || code == 403, s.getStudentNumber() + ": " + code);
        }
        // Ang lumang listahan (may Apply) ay 410 pa rin
        assertEquals(410, call("/api/student/companies", token(w.viewer())).getResponse().getStatus());
    }

    @Test
    void rateLimitedPerStudent() {
        World w = world("rate");
        Authentication auth = new UsernamePasswordAuthenticationToken(w.viewer().getEmail(), null, List.of());
        for (int i = 0; i < StudentCompanyDirectoryController.LIMIT; i++) {
            assertEquals(200, controller.list(auth).getStatusCode().value(), "call " + (i + 1));
        }
        var over = controller.list(auth);
        assertEquals(429, over.getStatusCode().value());
        assertEquals(StudentCompanyDirectoryController.SLOW_DOWN, over.getBody());
        assertEquals(429, controller.one(w.acme().getId(), auth).getStatusCode().value());
    }

    // ---------------------------------------------------------------------

    private static Map<Long, DirectoryCompany> byId(DirectoryList list) {
        return list.companies().stream().collect(Collectors.toMap(DirectoryCompany::id, Function.identity()));
    }

    private Map<Long, CompanyItem> coordinatorList(World w) {
        Authentication auth = new UsernamePasswordAuthenticationToken(w.c().getUser().getEmail(), null, List.of());
        CompaniesResponse r = (CompaniesResponse) coordinatorCompanies.list(w.sem().getId(), auth).getBody();
        assertNotNull(r);
        return r.companies().stream().collect(Collectors.toMap(CompanyItem::id, Function.identity()));
    }
}

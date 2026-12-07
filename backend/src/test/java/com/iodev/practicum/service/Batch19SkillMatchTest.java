package com.iodev.practicum.service;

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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/**
 * Batch 19 Amendment 2: pagtutugma ng skills sa Companies directory (rekomendasyon lang, walang Apply). Gawa-gawang
 * datos lang; naka-rollback ang lahat.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Batch19SkillMatchTest {

    @PersistenceContext private EntityManager em;
    @Autowired private MockMvc mvc;
    @Autowired private JwtUtil jwt;
    @Autowired private StudentDirectoryService directory;
    @Autowired private SkillService skillService;

    private final JsonMapper json = JsonMapper.builder().build();

    /** Mga key ng tugma: wala dapat sa sagot para sa student na walang skills */
    private static final Set<String> MATCH_KEYS = Set.of("matchedSkills", "matchLevel", "recommended", "bestMatch");

    // ---------------------------------------------------------------------
    // Ang pagkuwenta (walang database)
    // ---------------------------------------------------------------------

    @Test
    void levelsUseTheThresholds() {
        assertEquals(SkillMatch.NONE, SkillMatch.level(0, 4));
        assertEquals(SkillMatch.SOME, SkillMatch.level(1, 4), "1 of 4 = 25%");
        assertEquals(SkillMatch.SOME, SkillMatch.level(2, 5), "2 of 5 = 40%");
        assertEquals(SkillMatch.GOOD, SkillMatch.level(2, 4), "half");
        assertEquals(SkillMatch.GOOD, SkillMatch.level(3, 10), "three skills");
        assertEquals(SkillMatch.GOOD, SkillMatch.level(1, 1), "one skill is not strong");
        assertEquals(SkillMatch.STRONG, SkillMatch.level(3, 4), "three quarters");
        assertEquals(SkillMatch.STRONG, SkillMatch.level(2, 2));
        assertEquals(SkillMatch.NONE, SkillMatch.level(0, 0));
    }

    @Test
    void namesAreMatchedAfterNormalizing() {
        SkillMatch.Result r = SkillMatch.of(
                List.of("React JS", "SQL", "C++", "Node.js", "Customer Service"),
                List.of("reactjs", "  sql ", "C#", "node-js", "customer_service"));
        assertNotNull(r);
        // Ang pangalan ay ayon sa company; ang C# ay hindi C++
        assertEquals(List.of("React JS", "SQL", "Node.js", "Customer Service"), r.matched());
        assertEquals(List.of("C++"), r.others());
        assertEquals(4, r.count());
        assertEquals(SkillMatch.STRONG, r.level());
        // Doble sa company (iisang key) ay isang skill lang
        SkillMatch.Result dup = SkillMatch.of(List.of("Excel", "excel", "MS Word"), List.of("EXCEL"));
        assertEquals(List.of("Excel"), dup.matched());
        assertEquals(SkillMatch.GOOD, dup.level(), "1 of 2");
    }

    @Test
    void noSkillsOnEitherSideMeansNoMatch() {
        assertNull(SkillMatch.of(List.of(), List.of("React")), "company has no skills");
        assertNull(SkillMatch.of(null, List.of("React")));
        assertNull(SkillMatch.of(List.of("React"), List.of()), "student has no skills");
        assertNull(SkillMatch.of(List.of("React"), List.of("  ")));
        SkillMatch.Result none = SkillMatch.of(List.of("Go", "Rust"), List.of("React"));
        assertEquals(SkillMatch.NONE, none.level());
        assertEquals(List.of(), none.matched());
    }

    @Test
    void bestMatchIsOneDepartmentAboveAllOthers() {
        SkillMatch.Result strong = SkillMatch.of(List.of("React", "SQL"), List.of("React", "SQL"));
        SkillMatch.Result some = SkillMatch.of(List.of("React", "Go", "Rust", "Java"), List.of("React"));
        SkillMatch.Result none = SkillMatch.of(List.of("Go"), List.of("React"));
        Map<Long, SkillMatch.Result> depts = new LinkedHashMap<>();
        depts.put(1L, some);
        depts.put(2L, strong);
        depts.put(3L, none);
        assertEquals(2L, SkillMatch.best(depts));

        depts.put(4L, strong);
        assertNull(SkillMatch.best(depts), "a tie has no Best match");
        assertNull(SkillMatch.best(Map.of(1L, strong)), "a single department has no Best match");
        assertNull(SkillMatch.best(Map.of(1L, none, 2L, none)), "no match, no Best match");
        // Parehong antas: mas maraming tugma ang panalo
        SkillMatch.Result good2 = SkillMatch.of(List.of("A1", "B1", "C1", "D1"), List.of("A1", "B1"));
        SkillMatch.Result good3 = SkillMatch.of(List.of("A1", "B1", "C1", "D1", "E1", "F1"), List.of("A1", "B1", "C1"));
        Map<String, SkillMatch.Result> two = new LinkedHashMap<>();
        two.put("x", good2);
        two.put("y", good3);
        assertEquals("y", SkillMatch.best(two));
    }

    @Test
    void recommendedNeedsAGoodMatchAndAnOpenSlot() {
        assertTrue(SkillMatch.recommended(SkillMatch.STRONG, 1));
        assertTrue(SkillMatch.recommended(SkillMatch.GOOD, 3));
        assertFalse(SkillMatch.recommended(SkillMatch.STRONG, 0), "full");
        assertFalse(SkillMatch.recommended(SkillMatch.SOME, 5));
        assertFalse(SkillMatch.recommended(SkillMatch.NONE, 5));
        assertFalse(SkillMatch.recommended(null, 5));
    }

    // ---------------------------------------------------------------------
    // Ang directory (totoong database at JSON)
    // ---------------------------------------------------------------------

    private record World(TestData t, Coordinator c, Semester sem, Student viewer, Student other,
                         Company aurora, Company bayside, Company cedar, Company delta, Company echo,
                         String secret) {}

    private World world(String name) {
        TestData t = new TestData(em);
        Semester sem = t.semester("B19M " + name + " " + t.tag);
        Coordinator c = t.coordinator("b19m" + name);

        // STRONG, may bakante, dalawang department
        Company aurora = t.company(c, sem, "Aurora Foods " + t.tag);
        t.department(aurora, "Kitchen").setSlots(2);
        t.department(aurora, "Office").setSlots(1);
        // GOOD pero puno
        Company bayside = t.company(c, sem, "Bayside Tech " + t.tag);
        Department full = t.department(bayside, "IT Department");
        full.setSlots(1);
        // SOME
        Company cedar = t.company(c, sem, "Cedar Clinic " + t.tag);
        t.department(cedar, "Front Desk").setSlots(2);
        // Walang skills, 1 bakante
        Company delta = t.company(c, sem, "Delta Works " + t.tag);
        t.department(delta, "N/A").setSlots(1);
        // NONE, 3 bakante
        Company echo = t.company(c, sem, "Echo Labs " + t.tag);
        t.department(echo, "Research").setSlots(3);
        em.flush();

        skillService.setCompanySkills(aurora, List.of("React JS", "SQL"));
        skillService.setCompanySkills(bayside, List.of("ReactJS", "SQL", "Java", "Python"));
        skillService.setCompanySkills(cedar, List.of("Excel", "Nursing", "First Aid", "Filing"));
        skillService.setCompanySkills(echo, List.of("Go", "Rust"));

        Student placed = t.student(c, sem, "B19MP-" + t.tag, "Deployed", full);
        placed.setFirstname("Zebulon");
        placed.setLastname("Markerson");
        Student viewer = t.student(c, sem, "B19MV-" + t.tag, "Approved", null);
        Student other = t.student(c, sem, "B19MO-" + t.tag, "Approved", null);
        em.flush();
        skillService.setStudentSkills(viewer, List.of("react.js", "sql", "Excel"));
        String secret = "Secretskill" + t.tag;
        skillService.setStudentSkills(other, List.of("Java", secret));
        skillService.setStudentSkills(placed, List.of("Python", secret));
        em.flush();
        return new World(t, c, sem, viewer, other, aurora, bayside, cedar, delta, echo, secret);
    }

    private String body(Student s, String path) throws Exception {
        var r = mvc.perform(get(path).header("Authorization", "Bearer " + jwt.generateToken(s.getEmail()))).andReturn();
        assertEquals(200, r.getResponse().getStatus());
        return r.getResponse().getContentAsString();
    }

    private static Map<Long, DirectoryCompany> byId(DirectoryList list) {
        return list.companies().stream().collect(Collectors.toMap(DirectoryCompany::id, Function.identity()));
    }

    @Test
    void levelsBadgesAndSortForAStudentWithSkills() {
        World w = world("levels");
        DirectoryList list = directory.list(w.viewer());
        assertTrue(list.hasSkills());
        Map<Long, DirectoryCompany> by = byId(list);

        DirectoryCompany aurora = by.get(w.aurora().getId());
        assertEquals(SkillMatch.STRONG, aurora.matchLevel());
        assertEquals(List.of("React JS", "SQL"), aurora.matchedSkills());
        assertEquals(Boolean.TRUE, aurora.recommended());

        DirectoryCompany bayside = by.get(w.bayside().getId());
        assertEquals(SkillMatch.GOOD, bayside.matchLevel(), "2 of 4");
        // Ang "ReactJS" ay naging "React JS" sa catalog (iisang key)
        assertEquals(List.of("React JS", "SQL"), bayside.matchedSkills());
        assertEquals(CompanySlots.FULL, bayside.availability());
        assertEquals(Boolean.FALSE, bayside.recommended(), "a full company is not Recommended");

        DirectoryCompany cedar = by.get(w.cedar().getId());
        assertEquals(SkillMatch.SOME, cedar.matchLevel());
        assertEquals(List.of("Excel"), cedar.matchedSkills());
        assertEquals(Boolean.FALSE, cedar.recommended());

        DirectoryCompany delta = by.get(w.delta().getId());
        assertNull(delta.matchLevel(), "no skills listed: no match information");
        assertNull(delta.matchedSkills());
        assertNull(delta.recommended());

        DirectoryCompany echo = by.get(w.echo().getId());
        assertEquals(SkillMatch.NONE, echo.matchLevel());
        assertEquals(List.of(), echo.matchedSkills());

        // Best match, saka bakanteng slots (Echo 3 bago Delta 1, parehong walang tugma), saka pangalan
        assertEquals(List.of(w.aurora().getId(), w.bayside().getId(), w.cedar().getId(), w.echo().getId(), w.delta().getId()),
                list.companies().stream().map(DirectoryCompany::id).toList());
        // "Recommended only"
        assertEquals(List.of(w.aurora().getId()),
                list.companies().stream().filter(c -> Boolean.TRUE.equals(c.recommended())).map(DirectoryCompany::id).toList());
    }

    @Test
    void departmentsCarryTheirMatchAndNoBestMatchWhenTheyAreEqual() {
        World w = world("depts");
        DirectoryCompany aurora = byId(directory.list(w.viewer())).get(w.aurora().getId());
        assertEquals(2, aurora.departments().size());
        for (DirectoryDepartment d : aurora.departments()) {
            assertEquals(SkillMatch.STRONG, d.matchLevel(), d.name());
            assertEquals(List.of("React JS", "SQL"), d.matchedSkills(), d.name());
            // Ang skills ay nasa company, kaya pantay ang mga department: walang "Best match"
            assertEquals(Boolean.FALSE, d.bestMatch(), d.name());
        }
        DirectoryCompany delta = byId(directory.list(w.viewer())).get(w.delta().getId());
        assertEquals(List.of(), delta.departments(), "company only");
        // Ang isang company ay pareho ang sagot sa listahan at sa detalye
        assertEquals(aurora, directory.one(w.viewer(), w.aurora().getId()).orElseThrow());
    }

    @Test
    void eachStudentSeesOnlyTheirOwnMatch() throws Exception {
        World w = world("privacy");
        String mine = body(w.viewer(), "/api/student/company-directory");
        String theirs = body(w.other(), "/api/student/company-directory");
        for (String b : List.of(mine, theirs, body(w.viewer(), "/api/student/company-directory/" + w.bayside().getId()))) {
            assertFalse(b.contains(w.secret()), "a student's own skill leaked");
            assertFalse(b.contains("Zebulon") || b.contains("Markerson") || b.contains("B19MP-") || b.contains("B19MO-") || b.contains("B19MV-"), "another student leaked");
            assertFalse(b.contains("@test.local"), "an email leaked");
        }
        JsonNode bayMine = company(mine, w.bayside());
        JsonNode bayTheirs = company(theirs, w.bayside());
        assertEquals("[\"React JS\",\"SQL\"]", bayMine.get("matchedSkills").toString());
        assertEquals("[\"Java\"]", bayTheirs.get("matchedSkills").toString(), "the other student's own match");
        assertEquals("SOME", bayTheirs.get("matchLevel").asString());
        // Ang Java ng ibang student ay hindi lumalabas bilang tugma ng viewer
        assertFalse(bayMine.get("matchedSkills").toString().contains("Java"));
        // Ang student ay nakakakita lang ng resulta, hindi ng sariling listahan ng skills
        assertFalse(mine.contains("\"studentSkills\"") || mine.contains("\"mySkills\""));
        assertFalse(mine.contains("Excel\",\"react") || mine.contains("react.js"), "the student's raw skills are not sent");
    }

    @Test
    void aStudentWithoutSkillsGetsNoMatchFields() throws Exception {
        World w = world("noskills");
        Student fresh = w.t().student(w.c(), w.sem(), "B19MN-" + w.t().tag, "Approved", null);
        em.flush();
        String b = body(fresh, "/api/student/company-directory");
        JsonNode root = json.readTree(b);
        assertFalse(root.get("hasSkills").asBoolean());
        Set<String> keys = new TreeSet<>();
        collectKeys(root, keys);
        assertEquals(Set.of(), keys.stream().filter(MATCH_KEYS::contains).collect(Collectors.toSet()), "keys: " + keys);
        // Ang ayos ay ang dati (pangalan), at buo pa rin ang skills ng company
        assertEquals(List.of("Aurora", "Bayside", "Cedar", "Delta", "Echo"),
                names(root).stream().map(n -> n.split(" ")[0]).toList());
        assertEquals("[\"React JS\",\"SQL\"]", company(b, w.aurora()).get("skills").toString());

        String detail = body(fresh, "/api/student/company-directory/" + w.aurora().getId());
        Set<String> detailKeys = new TreeSet<>();
        collectKeys(json.readTree(detail), detailKeys);
        assertTrue(detailKeys.stream().noneMatch(MATCH_KEYS::contains), "detail keys: " + detailKeys);
    }

    @Test
    void aCompanyWithoutSkillsHasNoMatchKeysInTheJson() throws Exception {
        World w = world("nocoskills");
        JsonNode delta = company(body(w.viewer(), "/api/student/company-directory"), w.delta());
        Set<String> keys = new TreeSet<>();
        collectKeys(delta, keys);
        assertTrue(keys.stream().noneMatch(MATCH_KEYS::contains), "keys: " + keys);
        assertEquals("[]", delta.get("skills").toString());
    }

    // ---------------------------------------------------------------------

    private JsonNode company(String body, Company c) {
        for (JsonNode n : json.readTree(body).get("companies")) {
            if (n.get("id").asLong() == c.getId()) return n;
        }
        throw new AssertionError("missing " + c.getName());
    }

    private static List<String> names(JsonNode root) {
        List<String> out = new java.util.ArrayList<>();
        for (JsonNode n : root.get("companies")) out.add(n.get("name").asString());
        return out;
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
}

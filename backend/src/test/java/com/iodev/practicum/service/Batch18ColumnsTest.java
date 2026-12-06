package com.iodev.practicum.service;

import com.iodev.practicum.controller.CoordinatorDashboardController;
import com.iodev.practicum.controller.StudentManagementController;
import com.iodev.practicum.dto.DashboardDtos.Count;
import com.iodev.practicum.dto.DashboardDtos.Dashboard;
import com.iodev.practicum.dto.StudentManagementDtos.StudentExportRequest;
import com.iodev.practicum.dto.StudentManagementDtos.StudentListResponse;
import com.iodev.practicum.dto.StudentManagementDtos.StudentRow;
import com.iodev.practicum.model.*;
import com.iodev.practicum.service.CompanyInfoListService.Filter;
import com.iodev.practicum.service.CompanyInfoListService.Row;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 18: Company information na magkahiwalay ang Company at Department (ayos, search, filter, export), at ang
 * Students list na may Advanced settings (dagdag na field, export na sariling student lang). Totoong MySQL,
 * naka-rollback. Puro gawa-gawang datos (TestData).
 */
@SpringBootTest
@Transactional
class Batch18ColumnsTest {

    @PersistenceContext private EntityManager em;
    @Autowired private CompanyInfoListService companyInfo;
    @Autowired private CompanyInfoExportService companyInfoExport;
    @Autowired private StudentManagementController students;
    @Autowired private CoordinatorDashboardController dashboard;
    @Autowired private AnalyticsService analytics;

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    private static Filter sorted(String sort) {
        return new Filter(null, null, null, null, "all", sort, null, null);
    }

    private static List<String> lastnames(List<Row> rows) {
        return rows.stream().map(Row::lastname).toList();
    }

    private Student named(TestData t, Coordinator c, Semester sem, String number, String last, String status, Department d) {
        Student s = t.student(c, sem, number + "-" + t.tag, status, d);
        s.setLastname(last);
        return s;
    }

    /** Acme (Zeta, Alpha), dalawang company na parehong "Same", at isang hindi naka-place */
    private record World(TestData t, Semester sem, Coordinator c, Company acme, Department zeta, Department alpha,
                         Company same1, Company same2, Student unplaced) {}

    private World world(String name) {
        TestData t = new TestData(em);
        Semester sem = t.semester("B18 " + name + " " + t.tag);
        Coordinator c = t.coordinator("b18" + name);
        Company acme = t.company(c, sem, "Acme " + t.tag);
        Department zeta = t.department(acme, "Zeta");
        Department alpha = t.department(acme, "Alpha");
        Company same1 = t.company(c, sem, "Same " + t.tag);
        Company same2 = t.company(c, sem, "Same " + t.tag);
        Department s1 = t.department(same1, "Ops");
        Department s2 = t.department(same2, "Ops");
        named(t, c, sem, "B18A", "Abad", "Deployed", zeta);
        named(t, c, sem, "B18B", "Zamora", "Deployed", alpha);
        named(t, c, sem, "B18C", "Bautista", "Deployed", s1);
        named(t, c, sem, "B18D", "Agustin", "Deployed", s2);
        named(t, c, sem, "B18E", "Castro", "Completed", s1);
        Student unplaced = named(t, c, sem, "B18F", "Diaz", "Approved", null);
        em.flush();
        return new World(t, sem, c, acme, zeta, alpha, same1, same2, unplaced);
    }

    // ---------------------------------------------------------------------
    // Company information
    // ---------------------------------------------------------------------

    @Test
    void companySortIsTheCompanyOnlyAndTheDefaultIsCompanyThenDepartment() {
        World w = world("sort");
        Long cid = w.c().getId();
        Long sid = w.sem().getId();

        // Company lang: sa loob ng Acme, ayon sa pangalan (hindi ang department ang nagpapasya)
        List<Row> byCompany = companyInfo.rows(cid, sid, sorted("company:asc"));
        assertEquals(List.of("Abad", "Zamora"), lastnames(byCompany).subList(0, 2));
        // Ang dalawang "Same" ay magkahiwalay: magkakatabi ang mga student ng bawat isa
        List<Long> sameIds = byCompany.subList(2, 5).stream().map(Row::companyId).toList();
        assertEquals(List.of(w.same1().getId(), w.same1().getId(), w.same2().getId()), sameIds,
                "the two companies with the same name must stay apart");

        // Default (walang sort): Company, saka Department → Acme/Alpha (Zamora) bago Acme/Zeta (Abad)
        assertEquals(CompanyInfoListService.DEFAULT_KEYS, CompanyInfoListService.keys(sorted(null)));
        List<Row> byDefault = companyInfo.rows(cid, sid, sorted(null));
        assertEquals(List.of("Zamora", "Abad"), lastnames(byDefault).subList(0, 2));
        assertEquals(byDefault, companyInfo.rows(cid, sid, sorted("company:asc,department:asc")));

        // Department lang
        List<Row> byDepartment = companyInfo.rows(cid, sid, sorted("department:asc"));
        assertEquals("Alpha", byDepartment.get(0).departmentName());
        assertEquals("Zeta", byDepartment.get(byDepartment.size() - 1).departmentName());

        // Ang lumang link (sort=name, dir=asc) ay gumagana pa
        Filter old = new Filter(null, null, null, null, "all", "name", "asc", null);
        assertEquals("Abad", companyInfo.rows(cid, sid, old).get(0).lastname());
    }

    @Test
    void searchAndFiltersWorkOnCompanyAndDepartmentSeparately() {
        World w = world("find");
        Long cid = w.c().getId();
        Long sid = w.sem().getId();

        List<Row> byCompanyText = companyInfo.rows(cid, sid,
                new Filter("acme " + w.t().tag, null, null, null, "all", null, null, null));
        assertEquals(2, byCompanyText.size());
        List<Row> byDepartmentText = companyInfo.rows(cid, sid, new Filter("zeta", null, null, null, "all", null, null, null));
        assertEquals(List.of("Abad"), lastnames(byDepartmentText));

        assertEquals(2, companyInfo.rows(cid, sid,
                new Filter(null, w.acme().getId(), null, null, "all", null, null, null)).size());
        assertEquals(List.of("Zamora"), lastnames(companyInfo.rows(cid, sid,
                new Filter(null, null, w.alpha().getId(), null, "all", null, null, null))));
        // Mga filter: walang N/A, may sariling Department option ang bawat isa
        CompanyInfoListService.Page page = companyInfo.page(cid, sid, sorted(null), 0, 10);
        assertTrue(page.filters().departments().stream().anyMatch(d -> d.name().equals("Zeta")));
    }

    @Test
    void exportHasCompanyNameAloneAndDepartmentRightAfterIt() throws Exception {
        World w = world("xls");
        Department na = w.t().department(w.t().company(w.c(), w.sem(), "=cmd " + w.t().tag), "N/A");
        named(w.t(), w.c(), w.sem(), "B18G", "Evangelista", "Deployed", na);
        em.flush();

        List<String> defaults = CompanyInfoExportService.columns(null);
        assertEquals(defaults.indexOf("company") + 1, defaults.indexOf("department"));
        List<String> all = CompanyInfoExportService.allColumns();
        assertEquals(all.indexOf("company") + 1, all.indexOf("department"));

        List<Row> rows = companyInfo.rows(w.c().getId(), w.sem().getId(), sorted("company:asc,department:asc"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        companyInfoExport.writeCsv(rows, List.of("studentId", "company", "department"), out);
        String csv = out.toString(StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("﻿"), "UTF-8 BOM");
        assertTrue(csv.contains("Student ID,COMPANY NAME,Department"));
        assertTrue(csv.contains(",Acme " + w.t().tag + ",Alpha"), csv);
        assertFalse(csv.contains(" - Alpha"), "COMPANY NAME no longer has the department");
        // Company lang (N/A): blangko ang Department; ang text na mukhang formula ay may ' sa unahan
        assertTrue(csv.contains(",'=cmd " + w.t().tag + ","), csv);

        ByteArrayOutputStream xlsx = new ByteArrayOutputStream();
        companyInfoExport.write(rows, CompanyInfoExportService.columns(null), "t", xlsx);
        assertTrue(xlsx.size() > 0);
    }

    // ---------------------------------------------------------------------
    // Students list
    // ---------------------------------------------------------------------

    private List<StudentRow> listOf(World w) {
        return ((StudentListResponse) students.list(w.sem().getId(), auth(w.c())).getBody()).students();
    }

    @Test
    void studentListHasTheNewFieldsForPlacedStudentsOnly() {
        World w = world("rows");
        List<StudentRow> rows = listOf(w);
        StudentRow abad = rows.stream().filter(r -> r.lastname().equals("Abad")).findFirst().orElseThrow();
        assertEquals(w.acme().getId(), abad.companyId());
        assertEquals(w.zeta().getId(), abad.departmentId());
        assertEquals(0, abad.requiredHours().compareTo(new java.math.BigDecimal("486")));
        assertEquals(0, abad.renderedHours().compareTo(new java.math.BigDecimal("100")));
        assertEquals(20.6, abad.hoursProgress());
        assertNotNull(abad.requirementsTotal());
        assertEquals(MoaStatus.NONE, abad.moaState());

        StudentRow diaz = rows.stream().filter(r -> r.lastname().equals("Diaz")).findFirst().orElseThrow();
        assertNull(diaz.companyId());
        assertNull(diaz.moaState());
        assertNull(diaz.startDate());
        // Ang dati: pareho pa rin
        assertEquals("Acme " + w.t().tag, abad.companyName());
        assertEquals("Zeta", abad.departmentName());
    }

    private String csv(ResponseEntity<?> res) {
        assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        return new String((byte[]) res.getBody(), StandardCharsets.UTF_8);
    }

    @Test
    void studentExportOnlyHasOwnStudentsInTheGivenOrderAndColumns() {
        World w = world("exp");
        World other = world("oth");
        List<StudentRow> mine = listOf(w);
        StudentRow abad = mine.stream().filter(r -> r.lastname().equals("Abad")).findFirst().orElseThrow();
        StudentRow zamora = mine.stream().filter(r -> r.lastname().equals("Zamora")).findFirst().orElseThrow();
        Long foreign = listOf(other).get(0).id();
        w.unplaced().setAddress("=HYPERLINK(\"http://x\")");
        em.flush();

        // Ibang coordinator: nilalaktawan; ang ayos ay ang ibinigay; Student ID at Name ay laging kasama
        String out = csv(students.export(new StudentExportRequest(w.sem().getId(),
                List.of(foreign, zamora.id(), abad.id(), w.unplaced().getId()), List.of("company", "department", "address"),
                "csv"), auth(w.c())));
        assertTrue(out.startsWith("﻿"), "UTF-8 BOM");
        String[] lines = out.substring(1).split("\r\n");
        assertEquals("Student ID,Last name,First name,Company,Department,Address", lines[0]);
        assertEquals(4, lines.length, out);
        assertTrue(lines[1].contains("Zamora") && lines[1].contains(",Alpha,"), lines[1]);
        assertTrue(lines[2].contains("Abad") && lines[2].contains(",Zeta,"), lines[2]);
        assertTrue(lines[3].contains("'=HYPERLINK"), "formula is neutralized: " + lines[3]);
        assertFalse(out.contains(listOf(other).get(0).studentNumber()), "another coordinator's student leaked");

        // Ibang semester ng parehong coordinator: wala rin
        String none = csv(students.export(new StudentExportRequest(other.sem().getId(),
                List.of(abad.id()), List.of("company"), "csv"), auth(w.c())));
        assertEquals(1, none.substring(1).split("\r\n").length);

        // Lahat ng column
        String all = csv(students.export(new StudentExportRequest(w.sem().getId(), List.of(abad.id()), List.of("all"), "csv"),
                auth(w.c())));
        assertEquals(StudentListExportService.allColumns().size(), all.substring(1).split("\r\n")[0].split(",").length);

        // Excel
        ResponseEntity<?> xlsx = students.export(new StudentExportRequest(w.sem().getId(), List.of(abad.id()),
                List.of("company", "requiredHours", "startDate", "moa", "requirements"), "xlsx"), auth(w.c()));
        assertEquals(200, xlsx.getStatusCode().value());
        assertTrue(((byte[]) xlsx.getBody()).length > 0);

        // Sobra sa 5000 → 400
        List<Long> tooMany = new ArrayList<>(Collections.nCopies(StudentListExportService.MAX_ROWS + 1, abad.id()));
        assertEquals(400, students.export(new StudentExportRequest(w.sem().getId(), tooMany, List.of("company"), "csv"),
                auth(w.c())).getStatusCode().value());
    }

    @Test
    void studentExportIsRateLimitedPerCoordinator() {
        World w = world("rate");
        Long id = listOf(w).get(0).id();
        int ok = 0;
        int limited = 0;
        for (int i = 0; i < 21; i++) {
            int code = students.export(new StudentExportRequest(w.sem().getId(), List.of(id), List.of("company"), "csv"),
                    auth(w.c())).getStatusCode().value();
            if (code == 200) ok++;
            if (code == 429) limited++;
        }
        assertEquals(20, ok);
        assertEquals(1, limited);
    }

    @Test
    void exportColumnsAlwaysKeepStudentIdAndName() {
        assertEquals(List.of("studentNumber", "lastname", "firstname"), StudentListExportService.columns(List.of()));
        assertEquals(List.of("num", "studentNumber", "lastname", "firstname", "email"),
                StudentListExportService.columns(List.of("num", "email", "bogus", "email")));
    }

    // ---------------------------------------------------------------------
    // Walang nagbabagong bilang
    // ---------------------------------------------------------------------

    @Test
    void countsAndFiltersAgreeEverywhere() {
        World w = world("eq");
        Long cid = w.c().getId();
        Long sid = w.sem().getId();
        List<StudentRow> rows = listOf(w);

        long placedOnStudents = rows.stream().filter(r -> !r.archived() && r.companyName() != null).count();
        long allWithCompany = companyInfo.page(cid, sid, sorted(null), 0, 10).total();
        assertEquals(5, placedOnStudents);
        assertEquals(placedOnStudents, allWithCompany);

        // Ang ayos ay hindi nagbabago ng bilang
        for (String sort : new String[] {null, "name:asc", "company:asc", "department:desc", "company:asc,department:asc"}) {
            assertEquals(allWithCompany, companyInfo.page(cid, sid, sorted(sort), 0, 10).total(), "sort " + sort);
        }
        // Bawat company filter: ang kabuuan ay pareho sa lahat
        long perCompany = 0;
        for (Company co : List.of(w.acme(), w.same1(), w.same2())) {
            perCompany += companyInfo.page(cid, sid, new Filter(null, co.getId(), null, null, "all", null, null, null), 0, 10).total();
        }
        assertEquals(allWithCompany, perCompany);

        // Deployed at Completed: Company information (default), Analytics, Dashboard
        long deployedInfo = companyInfo.page(cid, sid, new Filter(null, null, null, null, null, "company:asc", null, null), 0, 10).total();
        long analyticsPlaced = analytics.overview(AnalyticsService.Scope.semester(cid, sid)).kpis().placed();
        Dashboard dash = (Dashboard) dashboard.dashboard(sid, auth(w.c())).getBody();
        long dashboardDeployed = dash.status().stream()
                .filter(x -> x.label().equals("Deployed") || x.label().equals("Completed"))
                .mapToLong(Count::count).sum();
        assertEquals(5, deployedInfo);
        assertEquals(deployedInfo, analyticsPlaced);
        assertEquals(deployedInfo, dashboardDeployed);
    }
}

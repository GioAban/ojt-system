package com.iodev.practicum.service;

import com.iodev.practicum.controller.CoordinatorDashboardController;
import com.iodev.practicum.controller.StudentManagementController;
import com.iodev.practicum.dto.AnalyticsDtos.Overview;
import com.iodev.practicum.dto.AnalyticsDtos.Slice;
import com.iodev.practicum.dto.DashboardDtos.Dashboard;
import com.iodev.practicum.dto.StudentManagementDtos.StudentCreateRequest;
import com.iodev.practicum.model.*;
import com.iodev.practicum.service.StudentImportService.CommitRequest;
import com.iodev.practicum.service.StudentImportService.CommitResult;
import com.iodev.practicum.service.StudentImportService.ImportRow;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Batch 16 (§12): parehong bilang sa Dashboard at Analytics ang 3 student na idinagdag isa-isa ("Add student", may
 * login) at ang parehong 3 na in-import. Walang pagbabago sa formula; ang Account status ay katumbas ng bilang ng student.
 * Gawa-gawang datos lang.
 */
@SpringBootTest
@Transactional
class Batch16EqualityTest {

    @PersistenceContext private EntityManager em;
    @Autowired private StudentManagementController management;
    @Autowired private StudentImportService imports;
    @Autowired private CoordinatorDashboardController dashboard;
    @Autowired private AnalyticsService analytics;

    /** Apelyido, pangalan, initial, kasarian, taon, course code, subject code */
    private static final String[][] PEOPLE = {
            {"Dimaculangan", "Ana", "B", "Female", "4th Year", "BSIT", "C223-C224"},
            {"Ramos", "Carlo", "D", "Male", "4th Year", "BSIT", "C223-C224"},
            {"Villanueva", "Elena", "", "Female", "3rd Year", "BSCS", "C301"},
    };

    private static Authentication auth(Coordinator c) {
        return new UsernamePasswordAuthenticationToken(c.getUser().getEmail(), null, List.of());
    }

    @Test
    void addingThreeAndImportingTheSameThreeGiveTheSameNumbers() {
        TestData t = new TestData(em);
        Semester semA = t.semester("Eq A " + t.tag);
        Semester semB = t.semester("Eq B " + t.tag);
        Coordinator a = t.coordinator("eq-a");
        Coordinator b = t.coordinator("eq-b");

        for (int i = 0; i < PEOPLE.length; i++) {
            String[] p = PEOPLE[i];
            ResponseEntity<?> res = management.create(new StudentCreateRequest(semA.getId(), "EQA" + i + "-" + t.tag, p[0], p[1],
                    p[2], p[3], p[4], p[5], null, null, null, "login", true, p[6], null), auth(a));
            assertEquals(200, res.getStatusCode().value(), String.valueOf(res.getBody()));
        }
        List<ImportRow> rows = new ArrayList<>();
        for (int i = 0; i < PEOPLE.length; i++) {
            String[] p = PEOPLE[i];
            rows.add(new ImportRow(i + 2, "EQB" + i + "-" + t.tag, p[0], p[1], p[2], p[3], p[5], p[6], p[4], null, null));
        }
        CommitResult done = imports.commit(b, new CommitRequest(semB.getId(), "C223-C224", UUID.randomUUID().toString(),
                rows, false, true));
        assertEquals(3, done.created(), done.results().toString());
        em.flush();
        em.clear();

        // Pareho ang kalagayan ng account: parehong "Imported, first login pending"
        for (Coordinator c : List.of(a, b)) {
            List<String> states = em.createQuery("select s from Student s where s.coordinator.id = :c", Student.class)
                    .setParameter("c", c.getId()).getResultList().stream()
                    .map(s -> s.accountDisplay(java.time.LocalDateTime.now())).toList();
            assertEquals(List.of(Student.IMPORTED, Student.IMPORTED, Student.IMPORTED), states);
        }

        Dashboard da = (Dashboard) dashboard.dashboard(semA.getId(), auth(a)).getBody();
        Dashboard db = (Dashboard) dashboard.dashboard(semB.getId(), auth(b)).getBody();
        assertNotNull(da);
        assertNotNull(db);
        assertEquals(3, da.totals().students());
        assertEquals(da.totals(), db.totals());
        assertEquals(da.averageProgress(), db.averageProgress());
        assertEquals(da.needsAttentionCount(), db.needsAttentionCount());
        assertEquals(da.almostDoneCount(), db.almostDoneCount());
        assertEquals(da.inactiveCount(), db.inactiveCount());
        assertEquals(da.unassigned().size(), db.unassigned().size());
        assertEquals(da.status(), db.status());
        assertEquals(da.progressBuckets(), db.progressBuckets());
        assertEquals(da.submissions(), db.submissions());
        // Ang listahan ng walang training duration ay may id ng student (iba sa dalawa): ang bilang at pangalan ang pareho
        assertEquals(da.hours().rendered(), db.hours().rendered());
        assertEquals(da.hours().required(), db.hours().required());
        assertEquals(da.hours().studentsWithoutDuration(), db.hours().studentsWithoutDuration());
        assertEquals(da.hours().withoutDuration().stream().map(r -> r.name()).toList(),
                db.hours().withoutDuration().stream().map(r -> r.name()).toList());

        var sa = analytics.scope(a.getId(), "semester", null, semA.getId(), null, null);
        var sb = analytics.scope(b.getId(), "semester", null, semB.getId(), null, null);
        Overview oa = analytics.overview(sa);
        Overview ob = analytics.overview(sb);
        assertEquals(oa.kpis(), ob.kpis());
        assertEquals(oa.byStatus(), ob.byStatus());
        assertEquals(oa.bySection(), ob.bySection());
        assertEquals(oa.bySex(), ob.bySex());
        assertEquals(oa.byYear(), ob.byYear());
        assertEquals(oa.statusBySection(), ob.statusBySection());
        assertEquals(analytics.filters(sa).subjectCodes(), analytics.filters(sb).subjectCodes());
        assertEquals(List.of("C223-C224", "C301"), analytics.filters(sa).subjectCodes());

        // Account status: katumbas ng bilang ng student, at pareho sa dalawa
        List<Slice> accA = analytics.accountStatus(sa);
        assertEquals(accA, analytics.accountStatus(sb));
        assertEquals(oa.kpis().students(), (long) accA.stream().mapToDouble(Slice::value).sum());
    }
}

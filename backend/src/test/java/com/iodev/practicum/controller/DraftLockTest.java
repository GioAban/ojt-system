package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.MonthlyDtr;
import com.iodev.practicum.model.MonthlyWeeklyReport;
import com.iodev.practicum.model.Semester;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.DtrDraftRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.StudentWeeklyQueries;
import com.iodev.practicum.repository.StudentWorkQueries;
import com.iodev.practicum.repository.WeeklyReportDraftRepository;
import com.iodev.practicum.service.StudentWorkService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Checked na ng coordinator: hindi na nase-save ang draft ng weekly report at DTR (409), at nakikita ito sa GET. */
class DraftLockTest {

    private static final String EMAIL = "juan@ucu.edu.ph";
    private static final long REF = 11L;

    private final Authentication auth = new UsernamePasswordAuthenticationToken(EMAIL, null, List.of());
    private StudentWorkService work;
    private WeeklyReportDraftRepository weeklyDrafts;
    private DtrDraftRepository dtrDrafts;
    private StudentWeeklyDraftController weekly;
    private StudentDtrDraftController dtr;

    @BeforeEach
    void setUp() {
        Coordinator c = new Coordinator();
        c.setId(1L);
        Semester sem = new Semester();
        sem.setId(2L);
        Student s = new Student();
        s.setId(5L);
        s.setCoordinator(c);
        s.setSemester(sem);

        StudentManagementRepository students = mock(StudentManagementRepository.class);
        when(students.findByEmail(EMAIL)).thenReturn(List.of(s));

        work = mock(StudentWorkService.class);
        StudentWorkService.Row row = new StudentWorkService.Row("weekly", REF, "Week", null, "pre", null, null, null,
                null, "CHECKED", null, null, true);
        when(work.find(any(), any(), eq(REF))).thenReturn(row);

        MonthlyWeeklyReport week = new MonthlyWeeklyReport();
        week.setId(REF);
        StudentWeeklyQueries weeks = mock(StudentWeeklyQueries.class);
        when(weeks.weeksFor(1L, 2L)).thenReturn(List.of(week));

        MonthlyDtr month = new MonthlyDtr();
        month.setId(REF);
        StudentWorkQueries months = mock(StudentWorkQueries.class);
        when(months.dtrsFor(1L, 2L)).thenReturn(List.of(month));

        weeklyDrafts = mock(WeeklyReportDraftRepository.class);
        when(weeklyDrafts.findByStudentIdAndMonthlyWeeklyReportId(anyLong(), anyLong())).thenReturn(Optional.empty());
        dtrDrafts = mock(DtrDraftRepository.class);
        when(dtrDrafts.findByStudentIdAndMonthlyDtrId(anyLong(), anyLong())).thenReturn(Optional.empty());

        weekly = new StudentWeeklyDraftController();
        ReflectionTestUtils.setField(weekly, "studentManagementRepository", students);
        ReflectionTestUtils.setField(weekly, "work", work);
        ReflectionTestUtils.setField(weekly, "weeklyQueries", weeks);
        ReflectionTestUtils.setField(weekly, "drafts", weeklyDrafts);

        dtr = new StudentDtrDraftController();
        ReflectionTestUtils.setField(dtr, "studentManagementRepository", students);
        ReflectionTestUtils.setField(dtr, "work", work);
        ReflectionTestUtils.setField(dtr, "dtrQueries", months);
        ReflectionTestUtils.setField(dtr, "drafts", dtrDrafts);
    }

    @Test
    void checkedWeeklyReportRejectsSave() {
        when(work.isLocked(any(), eq(StudentWorkService.WEEKLY), eq(REF))).thenReturn(true);
        ResponseEntity<?> res = weekly.save(REF, new StudentWeeklyDraftController.SaveRequest("{}", 1L), auth);
        assertEquals(409, res.getStatusCode().value());
        assertEquals(StudentWorkService.LOCKED_MESSAGE, res.getBody());
        verify(weeklyDrafts, never()).save(any());
    }

    @Test
    void openWeeklyReportStillSaves() {
        when(work.isLocked(any(), eq(StudentWorkService.WEEKLY), eq(REF))).thenReturn(false);
        ResponseEntity<?> res = weekly.save(REF, new StudentWeeklyDraftController.SaveRequest("{}", 1L), auth);
        assertEquals(200, res.getStatusCode().value());
        verify(weeklyDrafts).save(any());
    }

    @Test
    void checkedDtrRejectsSave() {
        when(work.isLocked(any(), eq(StudentWorkService.DTR), eq(REF))).thenReturn(true);
        ResponseEntity<?> res = dtr.save(REF, new StudentDtrDraftController.SaveRequest("{}", 1L), auth);
        assertEquals(409, res.getStatusCode().value());
        verify(dtrDrafts, never()).save(any());
    }

    @Test
    void lockedRowRuleIsCheckedOnly() {
        StudentWorkService real = new StudentWorkService();
        StudentWorkService spy = org.mockito.Mockito.spy(real);
        for (String key : List.of("ASSIGNED", "FOR_CHECKING", "INVALID", "CHECKED")) {
            StudentWorkService.Row row = new StudentWorkService.Row("weekly", REF, "Week", null, "pre", null, null,
                    null, null, key, null, null, true);
            org.mockito.Mockito.doReturn(row).when(spy).find(any(), any(), eq(REF));
            assertEquals(key.equals("CHECKED"), spy.isLocked(new Student(), "weekly", REF), key);
        }
    }
}

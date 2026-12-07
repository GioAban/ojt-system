package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** To do ng Dashboard: requirement, weekly at DTR na naghihintay ng checking, Not set up yet; sariling coordinator lang. */
class CoordinatorTodoControllerTest {

    @Test
    void addsUpWorkWaitingForChecking() {
        Coordinator c = new Coordinator();
        c.setId(1L);
        CoordinatorRepository coordinators = mock(CoordinatorRepository.class);
        when(coordinators.findByUserEmail("coord@ucu.edu.ph")).thenReturn(Optional.of(c));
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        // requirements 3, weekly 2, DTR 1 (Batch 19: wala nang bilang ng application)
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(3L, 2L, 1L, 5L);
        // Batch 16: Not set up yet = Imported, Temporary, Expired; hindi kasama ang archived, disabled at Registered
        LocalDateTime now = LocalDateTime.now();
        StudentManagementRepository students = mock(StudentManagementRepository.class);
        when(students.findForManagement(1L, 7L)).thenReturn(List.of(
                student(Student.IMPORTED, true, now.plusDays(3), false, false),   // mag-e-expire sa loob ng 7 araw
                student(Student.REGISTERED, true, null, false, false),           // pansamantalang password, walang petsa
                student(Student.IMPORTED, true, now.minusDays(1), false, false),  // expired: kasama, hindi "soon"
                student(Student.REGISTERED, false, null, false, false),          // naka-set up na
                student(Student.IMPORTED, true, now.plusDays(20), true, false),   // archived
                student(Student.IMPORTED, true, now.plusDays(20), false, true),   // disabled
                student(Student.NOT_REGISTERED, false, null, false, false)));

        CoordinatorTodoController controller = new CoordinatorTodoController();
        ReflectionTestUtils.setField(controller, "coordinatorRepository", coordinators);
        ReflectionTestUtils.setField(controller, "jdbc", jdbc);
        ReflectionTestUtils.setField(controller, "students", students);

        ResponseEntity<?> res = controller.todo(7L, new UsernamePasswordAuthenticationToken("coord@ucu.edu.ph", null, List.of()));
        // Batch 19: pendingApplications ay laging 0 (para sa lumang naka-cache na app)
        assertEquals(new CoordinatorTodoController.Todo(6, 3, 1, 0), res.getBody());
    }

    private static Student student(String state, boolean mustChange, LocalDateTime expires, boolean archived, boolean disabled) {
        Student s = new Student();
        s.setAccountState(state);
        s.setMustChangePassword(mustChange);
        s.setDefaultPasswordExpiresAt(expires);
        s.setIsArchived(archived);
        if (disabled) s.setDisabledAt(LocalDateTime.now().minusDays(1));
        return s;
    }

    @Test
    void unknownCoordinatorIsRefused() {
        CoordinatorRepository coordinators = mock(CoordinatorRepository.class);
        when(coordinators.findByUserEmail(anyString())).thenReturn(Optional.empty());
        CoordinatorTodoController controller = new CoordinatorTodoController();
        ReflectionTestUtils.setField(controller, "coordinatorRepository", coordinators);
        ReflectionTestUtils.setField(controller, "jdbc", mock(JdbcTemplate.class));
        assertEquals(403, controller.todo(7L, new UsernamePasswordAuthenticationToken("x@y", null, List.of())).getStatusCode().value());
    }
}

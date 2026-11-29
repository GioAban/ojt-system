package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CoordinatorRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** To do ng Dashboard: pinagsasama ang requirement, weekly at DTR na naghihintay ng checking; sariling coordinator lang. */
class CoordinatorTodoControllerTest {

    @Test
    void addsUpWorkWaitingForChecking() {
        Coordinator c = new Coordinator();
        c.setId(1L);
        CoordinatorRepository coordinators = mock(CoordinatorRepository.class);
        when(coordinators.findByUserEmail("coord@ucu.edu.ph")).thenReturn(Optional.of(c));
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        // requirements 3, weekly 2, DTR 1, registrations 4, applications 5
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(3L, 2L, 1L, 4L, 5L);

        CoordinatorTodoController controller = new CoordinatorTodoController();
        ReflectionTestUtils.setField(controller, "coordinatorRepository", coordinators);
        ReflectionTestUtils.setField(controller, "jdbc", jdbc);

        ResponseEntity<?> res = controller.todo(7L, new UsernamePasswordAuthenticationToken("coord@ucu.edu.ph", null, List.of()));
        assertEquals(new CoordinatorTodoController.Todo(6, 4, 5), res.getBody());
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

package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.service.PlacementHistory;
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
import static org.mockito.Mockito.*;

/** Sa Pre-deployment tab, Approved at Deployed lang ang puwede, at sinusuri ito ng server. */
class PlacementStatusPreTest {

    private static final String EMAIL = "coord@ucu.edu.ph";
    private final Authentication auth = new UsernamePasswordAuthenticationToken(EMAIL, null, List.of());
    private StudentRepository students;
    private PlacementStatusController controller;
    private Student student;

    @BeforeEach
    void setUp() {
        Coordinator c = new Coordinator();
        c.setId(1L);
        student = new Student();
        student.setId(5L);
        student.setCoordinator(c);
        student.setStatus("Approved");
        CoordinatorRepository coordinators = mock(CoordinatorRepository.class);
        when(coordinators.findByUserEmail(EMAIL)).thenReturn(Optional.of(c));
        students = mock(StudentRepository.class);
        when(students.findById(5L)).thenReturn(Optional.of(student));
        controller = new PlacementStatusController();
        ReflectionTestUtils.setField(controller, "coordinatorRepository", coordinators);
        ReflectionTestUtils.setField(controller, "studentRepository", students);
        ReflectionTestUtils.setField(controller, "placementHistory", mock(PlacementHistory.class));
    }

    private ResponseEntity<?> set(String status, Boolean removePlacement, String context) {
        return controller.update(new PlacementStatusController.StatusRequest(5L, status, removePlacement, null, context), auth);
    }

    @Test
    void forApprovalIsRefusedOnThePreTab() {
        ResponseEntity<?> res = set("FOR_APPROVAL", null, "pre");
        assertEquals(400, res.getStatusCode().value());
        assertEquals(PlacementStatusController.PRE_ONLY, res.getBody());
        verify(students, never()).save(any());
    }

    @Test
    void forApprovalStillWorksOnTheInitialTab() {
        assertEquals(200, set("FOR_APPROVAL", null, null).getStatusCode().value());
        assertEquals("For Approval", student.getStatus());
    }

    @Test
    void deployedToApprovedIsAllowedOnThePreTab() {
        Department d = new Department();
        d.setId(9L);
        student.setDepartment(d);
        student.setStatus("Deployed");
        assertEquals(200, set("APPROVED", true, "pre").getStatusCode().value());
        assertEquals("Approved", student.getStatus());
    }

    @Test
    void aForApprovalStudentCannotBeChangedFromThePreTab() {
        student.setStatus("For Approval");
        ResponseEntity<?> res = set("APPROVED", null, "pre");
        assertEquals(409, res.getStatusCode().value());
        assertEquals("For Approval", student.getStatus());
    }

    @Test
    void completedStaysReadOnly() {
        student.setStatus("Completed");
        assertEquals(409, set("APPROVED", null, "pre").getStatusCode().value());
    }
}

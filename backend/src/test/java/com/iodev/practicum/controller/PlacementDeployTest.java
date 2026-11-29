package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Department;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.service.PlacementHistory;
import com.iodev.practicum.repository.StudentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Status cell → Deployed: itinatala ang petsa at oras (pinili o ngayon); hindi sa mali; hindi binabago kung Deployed na. */
class PlacementDeployTest {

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
        Department d = new Department();
        d.setId(9L);
        student.setDepartment(d);

        CoordinatorRepository coordinators = mock(CoordinatorRepository.class);
        when(coordinators.findByUserEmail(EMAIL)).thenReturn(Optional.of(c));
        students = mock(StudentRepository.class);
        when(students.findById(5L)).thenReturn(Optional.of(student));

        controller = new PlacementStatusController();
        ReflectionTestUtils.setField(controller, "coordinatorRepository", coordinators);
        ReflectionTestUtils.setField(controller, "studentRepository", students);
        ReflectionTestUtils.setField(controller, "placementHistory", mock(PlacementHistory.class));
    }

    @Test
    void chosenTimeIsSaved() {
        ResponseEntity<?> res = controller.update(
                new PlacementStatusController.StatusRequest(5L, "DEPLOYED", null, "2026-07-01T08:15", null), auth);
        assertEquals(200, res.getStatusCode().value());
        assertEquals(LocalDateTime.of(2026, 7, 1, 8, 15), student.getDeployedAt());
        assertEquals("2026-07-01", student.getDeployedDate());
        assertEquals("Deployed", student.getStatus());
    }

    @Test
    void skipSavesNow() {
        LocalDateTime before = LocalDateTime.now().minusMinutes(1);
        controller.update(new PlacementStatusController.StatusRequest(5L, "DEPLOYED", null, null, null), auth);
        assertNotNull(student.getDeployedAt());
        assertTrue(student.getDeployedAt().isAfter(before));
    }

    @Test
    void futureTimeIsRejectedAndNothingSaved() {
        ResponseEntity<?> res = controller.update(new PlacementStatusController.StatusRequest(
                5L, "DEPLOYED", null, LocalDateTime.now().plusDays(3).toString(), null), auth);
        assertEquals(400, res.getStatusCode().value());
        assertEquals("Approved", student.getStatus());
        verify(students, never()).save(student);
    }

    @Test
    void alreadyDeployedKeepsItsTime() {
        student.setStatus("Deployed");
        LocalDateTime original = LocalDateTime.of(2026, 6, 1, 7, 0);
        student.setDeployedAt(original);
        controller.update(new PlacementStatusController.StatusRequest(5L, "DEPLOYED", null, "2026-07-01T08:15", null), auth);
        assertEquals(original, student.getDeployedAt());
    }
}

package com.iodev.practicum.controller;

import com.iodev.practicum.dto.StudentManagementDtos.ChangePasswordRequest;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.service.RateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Google account na walang password: Set a password (walang current), at hindi ang Change password */
class StudentSetPasswordTest {

    private StudentPasswordController controller;
    private Student student;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final Authentication auth = new UsernamePasswordAuthenticationToken("juan@gmail.com", null, List.of());

    @BeforeEach
    void setUp() {
        student = new Student();
        student.setId(1L);
        student.setEmail("juan@gmail.com");
        student.setStudentNumber("23-0001");
        student.setPassword(encoder.encode("random-unusable"));
        student.setPasswordLogin(false);
        student.setGoogleSub("sub-1");
        StudentManagementRepository repo = mock(StudentManagementRepository.class);
        when(repo.findByEmail(anyString())).thenReturn(List.of(student));
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        controller = new StudentPasswordController();
        ReflectionTestUtils.setField(controller, "repository", repo);
        ReflectionTestUtils.setField(controller, "passwordEncoder", encoder);
        ReflectionTestUtils.setField(controller, "limiter", new RateLimiter());
    }

    @Test
    void statusShowsGoogleWithoutPassword() {
        assertEquals(Map.of("passwordLogin", false, "googleLinked", true), controller.status(auth).getBody());
    }

    @Test
    void googleAccountSetsItsFirstPassword() {
        var res = controller.set(new StudentPasswordController.SetPasswordRequest("my-new-pass", "my-new-pass"), auth);
        assertEquals(200, res.getStatusCode().value());
        assertTrue(student.isPasswordLogin());
        assertTrue(encoder.matches("my-new-pass", student.getPassword()));
        assertNull(student.getPasswordChangedAt(), "current session stays valid");
    }

    @Test
    void sameRulesAsRegistration() {
        assertEquals(400, controller.set(new StudentPasswordController.SetPasswordRequest("short", "short"), auth)
                .getStatusCode().value());
        assertEquals(400, controller.set(new StudentPasswordController.SetPasswordRequest("23-0001", "23-0001"), auth)
                .getStatusCode().value());
        assertEquals(400, controller.set(new StudentPasswordController.SetPasswordRequest("my-new-pass", "other-pass"), auth)
                .getStatusCode().value());
        assertFalse(student.isPasswordLogin());
    }

    @Test
    void setIsOnlyForAccountsWithoutPassword() {
        student.setPasswordLogin(true);
        assertEquals(409, controller.set(new StudentPasswordController.SetPasswordRequest("my-new-pass", "my-new-pass"), auth)
                .getStatusCode().value());
    }

    @Test
    void changePasswordPointsGoogleAccountsToSet() {
        assertEquals(409, controller.change(new ChangePasswordRequest("x", "my-new-pass"), auth).getStatusCode().value());
    }

    @Test
    void setIsRateLimited() {
        for (int i = 0; i < 5; i++) controller.set(new StudentPasswordController.SetPasswordRequest("a", "b"), auth);
        assertEquals(429, controller.set(new StudentPasswordController.SetPasswordRequest("my-new-pass", "my-new-pass"), auth)
                .getStatusCode().value());
    }
}

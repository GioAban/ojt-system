package com.iodev.practicum.controller;

import com.iodev.practicum.dto.LoginRequest;
import com.iodev.practicum.model.Role;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.User;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentRegistrationRepository;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.repository.UserRepository;
import com.iodev.practicum.security.JwtUtil;
import com.iodev.practicum.security.LoginIdentifierResolver;
import com.iodev.practicum.service.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Hangganan ng maling password sa student login: kada account (20 / 15 min) at kada IP (200 / 10 min, maluwag
 * para sa Wi-Fi ng paaralan). Ang tamang login ay hindi binibilang, at ang coordinator login ay hindi apektado.
 */
class StudentLoginRateLimitTest {

    private StudentAuthController controller;
    private RateLimiter limiter;
    private PasswordEncoder encoder;

    @BeforeEach
    void setUp() {
        limiter = new RateLimiter();
        encoder = mock(PasswordEncoder.class);
        when(encoder.matches(anyString(), anyString())).thenAnswer(inv -> inv.getArgument(0).equals(inv.getArgument(1)));

        StudentRepository students = mock(StudentRepository.class);
        when(students.findByEmail(anyString())).thenAnswer(inv -> {
            Student s = new Student();
            s.setEmail(inv.getArgument(0));
            s.setPassword("right-password");
            s.setFirstname("Juan");
            s.setLastname("Cruz");
            s.setIsArchived(false);
            return Optional.of(s);
        });
        StudentRegistrationRepository registrations = mock(StudentRegistrationRepository.class);
        when(registrations.findForLogin(anyString())).thenReturn(List.of());
        LoginIdentifierResolver resolver = mock(LoginIdentifierResolver.class);
        when(resolver.resolveEmail(anyString())).thenAnswer(inv -> inv.getArgument(0));
        JwtUtil jwt = mock(JwtUtil.class);
        when(jwt.generateToken(anyString())).thenReturn("jwt");

        controller = new StudentAuthController();
        ReflectionTestUtils.setField(controller, "studentRepository", students);
        ReflectionTestUtils.setField(controller, "registrations", registrations);
        ReflectionTestUtils.setField(controller, "loginIdentifierResolver", resolver);
        ReflectionTestUtils.setField(controller, "passwordEncoder", encoder);
        ReflectionTestUtils.setField(controller, "jwtUtil", jwt);
        ReflectionTestUtils.setField(controller, "limiter", limiter);
    }

    private static HttpServletRequest from(String ip) {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getRemoteAddr()).thenReturn(ip);
        return http;
    }

    private int login(String email, String password, String ip) {
        LoginRequest r = new LoginRequest();
        r.setEmail(email);
        r.setPassword(password);
        return controller.login(r, from(ip)).getStatusCode().value();
    }

    @Test
    void accountIsPausedAfterTwentyWrongPasswords() {
        for (int i = 0; i < StudentAuthController.MAX_FAILS_PER_ACCOUNT; i++) {
            assertEquals(401, login("juan@gmail.com", "wrong", "10.0.0.1"));
        }
        assertEquals(429, login("juan@gmail.com", "right-password", "10.0.0.1"));
        // Pareho kahit iba ang IP o malaki/maliit na titik
        assertEquals(429, login("JUAN@gmail.com", "right-password", "10.9.9.9"));
        // Ibang student sa parehong Wi-Fi: walang epekto
        assertEquals(200, login("maria@gmail.com", "right-password", "10.0.0.1"));
    }

    @Test
    void successfulLoginsAreNotCounted() {
        for (int i = 0; i < 300; i++) {
            assertEquals(200, login("s" + i + "@gmail.com", "right-password", "10.0.0.1"));
        }
        assertEquals(200, login("juan@gmail.com", "right-password", "10.0.0.1"));
    }

    @Test
    void schoolWifiToleratesManyTyposBeforeTheIpLimit() {
        // 199 na mali mula sa maraming student sa iisang IP: puwede pa rin ang tamang login
        for (int i = 0; i < StudentAuthController.MAX_FAILS_PER_IP - 1; i++) {
            assertEquals(401, login("s" + i + "@gmail.com", "wrong", "10.0.0.1"));
        }
        assertEquals(200, login("juan@gmail.com", "right-password", "10.0.0.1"));
        assertEquals(401, login("x@gmail.com", "wrong", "10.0.0.1"));
        assertEquals(429, login("juan@gmail.com", "right-password", "10.0.0.1"));
        assertEquals(200, login("juan@gmail.com", "right-password", "10.0.0.2"));
    }

    @Test
    void coordinatorLoginIsNotLockedByTheStudentLimit() {
        String coord = "coordinator@ucu.edu.ph";
        // Ang frontend ay sinusubukan din ang student endpoint kapag mali ang password ng coordinator
        for (int i = 0; i < StudentAuthController.MAX_FAILS_PER_IP; i++) {
            login(coord, "wrong", "10.0.0.1");
        }
        assertEquals(429, login(coord, "x", "10.0.0.1"));

        User u = new User();
        u.setId(1L);
        u.setEmail(coord);
        u.setPassword("coord-password");
        u.setFullname("Coordinator");
        u.setRoleAs(Role.COORDINATOR);
        u.setIsArchived(false);
        UserRepository users = mock(UserRepository.class);
        when(users.findByEmail(coord)).thenReturn(Optional.of(u));
        CoordinatorRepository coordinators = mock(CoordinatorRepository.class);
        when(coordinators.findByUserId(1L)).thenReturn(Optional.empty());
        LoginIdentifierResolver resolver = mock(LoginIdentifierResolver.class);
        when(resolver.resolveEmail(anyString())).thenAnswer(inv -> inv.getArgument(0));
        JwtUtil jwt = mock(JwtUtil.class);
        when(jwt.generateToken(anyString())).thenReturn("jwt");
        AuthController auth = new AuthController();
        ReflectionTestUtils.setField(auth, "userRepository", users);
        ReflectionTestUtils.setField(auth, "coordinatorRepository", coordinators);
        ReflectionTestUtils.setField(auth, "passwordEncoder", encoder);
        ReflectionTestUtils.setField(auth, "loginIdentifierResolver", resolver);
        ReflectionTestUtils.setField(auth, "jwtUtil", jwt);

        LoginRequest r = new LoginRequest();
        r.setEmail(coord);
        r.setPassword("coord-password");
        ResponseEntity<?> res = auth.login(r);
        assertEquals(200, res.getStatusCode().value());
    }
}

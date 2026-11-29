package com.iodev.practicum.config;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Evaluation;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.SubmissionFile;
import com.iodev.practicum.repository.SubmissionFileRepository;
import com.iodev.practicum.service.EvaluationFormService;
import com.iodev.practicum.service.StudentFeatures;
import com.iodev.practicum.service.StudentFeatures.Features;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Ang itinago ng coordinator sa Settings ay hinaharangan sa server (403), hindi lang sa UI. */
class StudentFeatureGateTest {

    private static final String EMAIL = "juan@ucu.edu.ph";
    private StudentFeatures features;

    @BeforeEach
    void setUp() {
        features = mock(StudentFeatures.class);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                EMAIL, null, List.of(new SimpleGrantedAuthority("ROLE_STUDENT"))));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static MockHttpServletRequest req(String method) {
        return new MockHttpServletRequest(method, "/api/student/x");
    }

    @Test
    void turnedOffEditorIsForbiddenWithAClearMessage() throws Exception {
        when(features.forStudentEmail(EMAIL)).thenReturn(new Features(false, true, true));
        MockHttpServletResponse res = new MockHttpServletResponse();

        boolean go = new StudentFeatureGate.Gate(features, StudentFeatures.WEEKLY, false).preHandle(req("GET"), res, null);

        assertFalse(go);
        assertEquals(403, res.getStatus());
        assertEquals(StudentFeatures.WEEKLY, res.getHeader(StudentFeatureGate.HEADER));
        assertTrue(res.getContentAsString().contains("turned off the online weekly report editor"));
    }

    @Test
    void turnedOnEditorPasses() throws Exception {
        when(features.forStudentEmail(EMAIL)).thenReturn(new Features(false, true, true));
        assertTrue(new StudentFeatureGate.Gate(features, StudentFeatures.DTR, false)
                .preHandle(req("PUT"), new MockHttpServletResponse(), null));
    }

    @Test
    void evaluationEncodingOffBlocksSavingButNotReading() throws Exception {
        when(features.forStudentEmail(EMAIL)).thenReturn(new Features(true, true, false));
        StudentFeatureGate.Gate gate = new StudentFeatureGate.Gate(features, StudentFeatures.EVAL, true);
        assertTrue(gate.preHandle(req("GET"), new MockHttpServletResponse(), null));
        MockHttpServletResponse res = new MockHttpServletResponse();
        assertFalse(gate.preHandle(req("PUT"), res, null));
        assertEquals(403, res.getStatus());
    }

    @Test
    void nonStudentsAreLeftToSecurityConfig() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "coord@ucu.edu.ph", null, List.of(new SimpleGrantedAuthority("ROLE_COORDINATOR"))));
        assertTrue(new StudentFeatureGate.Gate(features, StudentFeatures.WEEKLY, false)
                .preHandle(req("GET"), new MockHttpServletResponse(), null));
    }

    @Test
    void defaultsAreAllOn() {
        assertEquals(Features.ALL_ON, StudentFeatures.of(new Student()));
        Student s = new Student();
        s.setCoordinator(new Coordinator());
        assertEquals(Features.ALL_ON, StudentFeatures.of(s));
    }

    @Test
    void encodingOffNeedsOnlyTheSignedCopyToTurnIn() {
        Coordinator c = new Coordinator();
        c.setStudentEvalEncoding(false);
        Student s = new Student();
        s.setId(5L);
        s.setCoordinator(c);
        SubmissionFile copy = new SubmissionFile();
        copy.setKind("FILE");
        copy.setName("evaluation.pdf");
        SubmissionFileRepository files = mock(SubmissionFileRepository.class);
        when(files.findByStudentIdAndScopeAndRefIdOrderByIdAsc(eq(5L), anyString(), eq(3L))).thenReturn(List.of(copy));
        EvaluationFormService service = new EvaluationFormService();
        ReflectionTestUtils.setField(service, "fileRepository", files);
        Evaluation e = new Evaluation();
        e.setStudentInput(EvaluationFormService.MODE_ENCODE);

        // Walang score, pero naka-off ang encoding: puwedeng i-turn in
        assertNull(service.turnInProblem(e, s, 3L));
    }
}

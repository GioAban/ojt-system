package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.User;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.service.AnalyticsExportService;
import com.iodev.practicum.service.AnalyticsService;
import com.iodev.practicum.service.RateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.OutputStream;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Ang download ay talagang naipapadala bilang file (StreamingResponseBody), may tamang pangalan, at ang hangganan
 * at ang maling scope ay may maikling mensahe, hindi 500.
 */
class AnalyticsExportControllerTest {

    private MockMvc mvc;
    private AnalyticsExportService export;
    private RateLimiter limiter;
    private final UsernamePasswordAuthenticationToken auth =
            new UsernamePasswordAuthenticationToken("coord@ucu.edu.ph", null, List.of());

    @BeforeEach
    void setUp() throws Exception {
        Coordinator c = new Coordinator();
        c.setId(1L);
        User u = new User();
        u.setFullname("Coordinator One");
        c.setUser(u);
        CoordinatorRepository coordinators = mock(CoordinatorRepository.class);
        when(coordinators.findByUserEmail("coord@ucu.edu.ph")).thenReturn(Optional.of(c));
        AnalyticsService analytics = mock(AnalyticsService.class);
        when(analytics.scope(eq(1L), any(), any(), any(), any(), any())).thenAnswer(inv -> {
            if ("bogus".equals(inv.getArgument(1))) throw com.iodev.practicum.service.ActionException.bad("Scope must be all, year or semester.");
            return new AnalyticsService.Scope(1L, List.of(9L), null, null, "all", "All time");
        });
        export = mock(AnalyticsExportService.class);
        when(export.writeWorkbook(any(), anyString(), any())).thenAnswer(inv -> {
            ((OutputStream) inv.getArgument(2)).write(new byte[]{'P', 'K'});
            return new AnalyticsExportService.Result(new java.util.HashMap<>(Map.of()));
        });
        limiter = mock(RateLimiter.class);
        when(limiter.allow(anyString(), anyInt(), anyLong())).thenReturn(true);

        AnalyticsExportController controller = new AnalyticsExportController();
        ReflectionTestUtils.setField(controller, "coordinatorRepository", coordinators);
        ReflectionTestUtils.setField(controller, "analytics", analytics);
        ReflectionTestUtils.setField(controller, "export", export);
        ReflectionTestUtils.setField(controller, "limiter", limiter);
        mvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void excelIsStreamedAsAnAttachment() throws Exception {
        MvcResult started = mvc.perform(get("/api/coordinator/analytics/export.xlsx").param("scope", "all").principal(auth))
                .andExpect(request().asyncStarted()).andReturn();
        mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("analytics-all-time-")))
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(content().bytes(new byte[]{'P', 'K'}));
        // Natapos ang una, kaya puwede ulit
        mvc.perform(get("/api/coordinator/analytics/export.xlsx").principal(auth)).andExpect(request().asyncStarted());
    }

    @Test
    void rateLimitIsAShortMessageNot500() throws Exception {
        when(limiter.allow(anyString(), anyInt(), anyLong())).thenReturn(false);
        MvcResult r = mvc.perform(get("/api/coordinator/analytics/export.xlsx").principal(auth)).andReturn();
        mvc.perform(asyncDispatch(r)).andExpect(status().isTooManyRequests())
                .andExpect(content().string("Please wait a moment before downloading again."));
        verify(export, never()).writeWorkbook(any(), anyString(), any());
    }

    @Test
    void badScopeIs400() throws Exception {
        MvcResult r = mvc.perform(get("/api/coordinator/analytics/export.xlsx").param("scope", "bogus").principal(auth)).andReturn();
        mvc.perform(asyncDispatch(r)).andExpect(status().isBadRequest());
    }
}

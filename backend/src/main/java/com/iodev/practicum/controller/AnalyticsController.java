package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.AnalyticsService;
import com.iodev.practicum.service.AnalyticsService.Scope;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * Analytics ng coordinator: mga buod (hindi live) kada bahagi, para hiwa-hiwalay na naglo-load ang page
 * at hindi nadadamay ang iba kapag may pumalya. Ang coordinator ay laging galing sa token.
 * Saklaw: scope=all (default), scope=year&amp;schoolYear=2025-2026, o scope=semester&amp;semesterId=…
 * (ang lumang ?semesterId=… lang ay semester pa rin). Ang /activity ay para sa Dashboard (isang semester).
 */
@RestController
@RequestMapping("/api/coordinator/analytics")
public class AnalyticsController {

    /** Maikling cache sa browser; hindi ito real-time */
    private static final CacheControl CACHE = CacheControl.maxAge(Duration.ofSeconds(60)).cachePrivate();

    @Autowired private CoordinatorRepository coordinatorRepository;
    @Autowired private AnalyticsService analytics;
    /** Batch 16: para sa ?subjectCode= (proxy ng kasalukuyang request) */
    @Autowired(required = false) private jakarta.servlet.http.HttpServletRequest request;

    /** Mga pagpipilian sa Scope: school years at semesters na may datos ako */
    @GetMapping("/scopes")
    public ResponseEntity<?> scopes(Authentication auth) {
        return with(auth, c -> analytics.scopes(c.getId()));
    }

    @GetMapping("/filters")
    public ResponseEntity<?> filters(@RequestParam(required = false) String scope,
                                     @RequestParam(required = false) String schoolYear,
                                     @RequestParam(required = false) Long semesterId, Authentication auth) {
        return scoped(auth, scope, schoolYear, semesterId, null, null, (c, sc) -> analytics.filters(sc));
    }

    @GetMapping("/overview")
    public ResponseEntity<?> overview(@RequestParam(required = false) String scope,
                                      @RequestParam(required = false) String schoolYear,
                                      @RequestParam(required = false) Long semesterId,
                                      @RequestParam(required = false) String section,
                                      @RequestParam(required = false) Long companyId, Authentication auth) {
        return scoped(auth, scope, schoolYear, semesterId, section, companyId, (c, sc) -> analytics.overview(sc));
    }

    @GetMapping("/trends")
    public ResponseEntity<?> trends(@RequestParam(required = false) String scope,
                                    @RequestParam(required = false) String schoolYear,
                                    @RequestParam(required = false) Long semesterId,
                                    @RequestParam(required = false) String section,
                                    @RequestParam(required = false) Long companyId, Authentication auth) {
        return scoped(auth, scope, schoolYear, semesterId, section, companyId, (c, sc) -> analytics.trends(sc));
    }

    /** On time vs late (parehong kahulugan ng Dashboard) */
    @GetMapping("/requirements")
    public ResponseEntity<?> requirements(@RequestParam(required = false) String scope,
                                          @RequestParam(required = false) String schoolYear,
                                          @RequestParam(required = false) Long semesterId,
                                          @RequestParam(required = false) String section,
                                          @RequestParam(required = false) Long companyId, Authentication auth) {
        return scoped(auth, scope, schoolYear, semesterId, section, companyId, (c, sc) -> analytics.requirements(sc));
    }

    @GetMapping("/hours")
    public ResponseEntity<?> hours(@RequestParam(required = false) String scope,
                                   @RequestParam(required = false) String schoolYear,
                                   @RequestParam(required = false) Long semesterId,
                                   @RequestParam(required = false) String section,
                                   @RequestParam(required = false) Long companyId, Authentication auth) {
        return scoped(auth, scope, schoolYear, semesterId, section, companyId, (c, sc) -> analytics.hours(sc));
    }

    @GetMapping("/evaluations")
    public ResponseEntity<?> evaluations(@RequestParam(required = false) String scope,
                                         @RequestParam(required = false) String schoolYear,
                                         @RequestParam(required = false) Long semesterId,
                                         @RequestParam(required = false) String section,
                                         @RequestParam(required = false) Long companyId, Authentication auth) {
        return scoped(auth, scope, schoolYear, semesterId, section, companyId, (c, sc) -> analytics.evaluations(sc));
    }

    @GetMapping("/companies")
    public ResponseEntity<?> companies(@RequestParam(required = false) String scope,
                                       @RequestParam(required = false) String schoolYear,
                                       @RequestParam(required = false) Long semesterId,
                                       @RequestParam(required = false) String section,
                                       @RequestParam(required = false) Long companyId, Authentication auth) {
        return scoped(auth, scope, schoolYear, semesterId, section, companyId, (c, sc) -> analytics.companies(sc));
    }

    /** Para sa Dashboard: gawain ngayong semester (walang filter) */
    @GetMapping("/activity")
    public ResponseEntity<?> activity(@RequestParam Long semesterId, Authentication auth) {
        return with(auth, c -> analytics.activity(c.getId(), semesterId, c.getAcceptingCompanyRequests(),
                c.isManualVerification()));
    }

    private ResponseEntity<?> scoped(Authentication auth, String scope, String schoolYear, Long semesterId, String section,
                                     Long companyId, BiFunction<Coordinator, Scope, Object> body) {
        // Batch 16: ang Subject code ay galing sa parehong query (?subjectCode=), para hindi baguhin ang bawat endpoint
        String subjectCode = request == null ? null : request.getParameter("subjectCode");
        return with(auth, c -> body.apply(c,
                analytics.scope(c.getId(), scope, schoolYear, semesterId, section, companyId).withSubjectCode(subjectCode)));
    }

    private ResponseEntity<?> with(Authentication auth, Function<Coordinator, Object> body) {
        Coordinator c = auth == null ? null : coordinatorRepository.findByUserEmail(auth.getName()).orElse(null);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        try {
            return ResponseEntity.ok().cacheControl(CACHE).body(body.apply(c));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }
}

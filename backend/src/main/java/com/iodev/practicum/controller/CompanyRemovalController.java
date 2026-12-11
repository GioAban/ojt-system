package com.iodev.practicum.controller;

import com.iodev.practicum.dto.StudentManagementDtos.BulkItem;
import com.iodev.practicum.dto.StudentManagementDtos.BulkResult;
import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.CompanyBulkRunner;
import com.iodev.practicum.service.CompanyBulkRunner.Done;
import com.iodev.practicum.service.CompanyRemovalService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Batch 36: Remove ng company (isa o marami, iisang daan). Nasa sariling controller para ma-revert nang mag-isa.
 * Ang tala ay isang linya sa server log: mga id lang, walang pangalan.
 */
@RestController
@RequestMapping("/api/coordinator/companies/bulk")
public class CompanyRemovalController {

    private static final Logger log = LoggerFactory.getLogger(CompanyRemovalController.class);

    private final CoordinatorRepository coordinators;
    private final CompanyRemovalService removal;
    private final CompanyBulkRunner runner;

    public CompanyRemovalController(CoordinatorRepository coordinators, CompanyRemovalService removal,
                                    CompanyBulkRunner runner) {
        this.coordinators = coordinators;
        this.removal = removal;
        this.runner = runner;
    }

    public record RemoveBody(Long semesterId, List<Long> ids) {}

    @PostMapping("/remove")
    public ResponseEntity<?> remove(@RequestBody(required = false) RemoveBody body, Authentication auth) {
        Coordinator c = auth == null ? null : coordinators.findByUserEmail(auth.getName()).orElse(null);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        try {
            runner.checkSemester(body == null ? null : body.semesterId());
            List<Long> ids = CompanyBulkRunner.distinct(body.ids());
            BulkResult result = runner.run(c, ids, id -> new Done(removal.remove(c, body.semesterId(), id), "REMOVED"));
            if (result.done() > 0) {
                log.info("Companies removed: coordinator={} semester={} bulk={} count={} ids={}", c.getId(),
                        body.semesterId(), UUID.randomUUID(), result.done(),
                        result.results().stream().filter(BulkItem::ok).map(BulkItem::id).toList());
            }
            return ResponseEntity.ok(result);
        } catch (ActionException e) {
            return e.toResponse();
        }
    }
}

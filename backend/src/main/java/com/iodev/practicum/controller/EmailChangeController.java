package com.iodev.practicum.controller;

import com.iodev.practicum.dto.StudentProfileDtos.EmailConfirmRequest;
import com.iodev.practicum.service.RateLimiter;
import com.iodev.practicum.service.StudentEmailChangeService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * PUBLIC (/api/public/**): pagbukas ng link na nagkukumpirma ng bagong email ng student.
 * Sagot: changed | expired | used | taken | invalid. May limit bawat IP.
 */
@RestController
@RequestMapping("/api/public/email-change")
public class EmailChangeController {

    private static final long FIFTEEN_MINUTES = 15 * 60_000;

    @Autowired private StudentEmailChangeService emailChanges;
    @Autowired private RateLimiter limiter;

    @PostMapping("/confirm")
    public ResponseEntity<?> confirm(@RequestBody(required = false) EmailConfirmRequest body, HttpServletRequest http) {
        if (!limiter.allow("ip:email-change:" + http.getRemoteAddr(), 20, FIFTEEN_MINUTES)) {
            return ResponseEntity.status(429).body("Too many attempts. Please try again later.");
        }
        StudentEmailChangeService.Confirmed r = emailChanges.confirm(body == null ? null : body.token());
        return ResponseEntity.ok(r.email() == null ? Map.of("result", r.result())
                : Map.of("result", r.result(), "email", r.email()));
    }
}

package com.iodev.practicum.controller;

import com.iodev.practicum.service.StudentFeatures;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Kung alin sa mga online editor ang nakikita ng student (ayon sa Settings ng coordinator niya) */
@RestController
@RequestMapping("/api/student/features")
public class StudentFeaturesController {

    @Autowired private StudentFeatures features;

    @GetMapping
    public ResponseEntity<StudentFeatures.Features> get(Authentication auth) {
        return ResponseEntity.ok(features.forStudentEmail(auth == null ? null : auth.getName()));
    }
}

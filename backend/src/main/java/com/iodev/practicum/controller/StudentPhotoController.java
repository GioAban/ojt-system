package com.iodev.practicum.controller;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.repository.CoordinatorRepository;
import com.iodev.practicum.repository.StudentManagementRepository;
import com.iodev.practicum.repository.StudentRepository;
import com.iodev.practicum.service.ActionException;
import com.iodev.practicum.service.StudentPhotoImages;
import com.iodev.practicum.service.StudentPhotoService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;

/**
 * Batch 38: ang profile photo ng student. Walang public o presigned na link: ini-stream ng app, sa student mismo
 * (/api/student/…) at sa sariling coordinator (/api/coordinator/…, 404 sa hindi kanya). Walang endpoint para sa
 * director, sa company o sa supervisor. Ang pagsulat ng student sa naka-archive na semester ay hinaharangan ng
 * ArchivedSemesterGate; ang sa coordinator ay ng ArchivedSemesterGuard (sa pag-save ng student).
 */
@RestController
public class StudentPhotoController {

    private static final CacheControl CACHE = CacheControl.maxAge(Duration.ofDays(1)).cachePrivate();

    private final StudentManagementRepository studentLookup;
    private final StudentRepository students;
    private final CoordinatorRepository coordinators;
    private final StudentPhotoService photos;

    public StudentPhotoController(StudentManagementRepository studentLookup, StudentRepository students,
                                  CoordinatorRepository coordinators, StudentPhotoService photos) {
        this.studentLookup = studentLookup;
        this.students = students;
        this.coordinators = coordinators;
        this.photos = photos;
    }

    // ---------------------------------------------------------------- student

    @GetMapping("/api/student/profile/photo")
    public ResponseEntity<?> own(Authentication auth, @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        Student s = currentStudent(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        return image(s, ifNoneMatch);
    }

    @PostMapping("/api/student/profile/photo")
    public ResponseEntity<?> upload(@RequestParam("file") MultipartFile file, Authentication auth, HttpServletRequest http) {
        Student s = currentStudent(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        try {
            if (file == null || file.isEmpty()) throw ActionException.bad(StudentPhotoImages.NOT_A_PHOTO);
            if (file.getSize() > StudentPhotoImages.MAX_BYTES) throw ActionException.bad(StudentPhotoImages.TOO_LARGE);
            return ResponseEntity.ok(versionBody(photos.set(s.getId(), file.getBytes(), http.getRemoteAddr())));
        } catch (ActionException e) {
            return e.toResponse();
        } catch (IOException e) {
            return ResponseEntity.badRequest().body(StudentPhotoImages.UNREADABLE);
        }
    }

    @DeleteMapping("/api/student/profile/photo")
    public ResponseEntity<?> removeOwn(Authentication auth, HttpServletRequest http) {
        Student s = currentStudent(auth);
        if (s == null) return ResponseEntity.status(403).body("Student account not found.");
        try {
            photos.removeOwn(s.getId(), http.getRemoteAddr());
            return ResponseEntity.ok(versionBody(null));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    // ------------------------------------------------------------ coordinator

    @GetMapping("/api/coordinator/student-management/{id:\\d+}/photo")
    public ResponseEntity<?> ofStudent(@PathVariable Long id, Authentication auth,
                                       @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        Student s = ownStudent(id, auth);
        if (s == null) return ResponseEntity.notFound().build();
        return image(s, ifNoneMatch);
    }

    /** Inaalis ng coordinator ang hindi angkop na photo (hindi kailanman nag-a-upload para sa student) */
    @DeleteMapping("/api/coordinator/student-management/{id:\\d+}/photo")
    public ResponseEntity<?> removeByCoordinator(@PathVariable Long id, Authentication auth) {
        Coordinator c = coordinators.findByUserEmail(auth.getName()).orElse(null);
        if (c == null) return ResponseEntity.status(403).body("Coordinator profile not found.");
        Student s = ownStudent(id, auth);
        if (s == null) return ResponseEntity.notFound().build();
        try {
            photos.removeByCoordinator(s.getId(), c);
            return ResponseEntity.ok(versionBody(null));
        } catch (ActionException e) {
            return e.toResponse();
        }
    }

    // ---------------------------------------------------------------- helpers

    private ResponseEntity<?> image(Student s, String ifNoneMatch) {
        String version = StudentPhotoService.version(s);
        if (version == null) return ResponseEntity.notFound().build();
        String etag = "\"" + version + "\"";
        if (etag.equals(ifNoneMatch)) return ResponseEntity.status(304).eTag(etag).cacheControl(CACHE).build();
        byte[] jpeg = photos.read(s);
        if (jpeg == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_JPEG)
                .cacheControl(CACHE)
                .eTag(etag)
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .body(jpeg);
    }

    private static Map<String, Object> versionBody(String version) {
        Map<String, Object> body = new HashMap<>();
        body.put("photoVersion", version);
        return body;
    }

    private Student currentStudent(Authentication auth) {
        if (auth == null) return null;
        return studentLookup.findByEmail(auth.getName()).stream().max(Comparator.comparing(Student::getId)).orElse(null);
    }

    /** Ang student ng coordinator na ito; null (404) kapag wala o hindi kanya */
    private Student ownStudent(Long id, Authentication auth) {
        if (auth == null) return null;
        Coordinator c = coordinators.findByUserEmail(auth.getName()).orElse(null);
        if (c == null) return null;
        Student s = students.findById(id).orElse(null);
        if (s == null || s.getCoordinator() == null || !s.getCoordinator().getId().equals(c.getId())) return null;
        return s;
    }
}

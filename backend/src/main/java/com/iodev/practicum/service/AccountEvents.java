package com.iodev.practicum.service;

import com.iodev.practicum.model.Coordinator;
import com.iodev.practicum.model.Student;
import com.iodev.practicum.model.StudentAccountEvent;
import com.iodev.practicum.repository.StudentAccountEventRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.HexFormat;

/**
 * Batch 16: isinusulat ang student_account_events. Sa parehong transaction ng aksyon (kapag na-rollback ang aksyon,
 * wala ring talaan). Walang password kailanman; ang IP ng student ay HMAC-SHA256 gamit ang lihim ng server.
 */
@Service
public class AccountEvents {

    private final StudentAccountEventRepository repository;
    private final byte[] secret;

    public AccountEvents(StudentAccountEventRepository repository, @Value("${jwt.secret}") String secret) {
        this.repository = repository;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    /** Gawa ng coordinator (o ng system kapag null ang coordinator) */
    public void byCoordinator(Student s, String type, Coordinator by, String detail, String bulkId) {
        StudentAccountEvent e = base(s, type, detail);
        e.setActorUserId(by == null || by.getUser() == null ? null : by.getUser().getId());
        e.setBulkId(bulkId);
        repository.save(e);
    }

    /** Gawa ng student mismo */
    public void byStudent(Student s, String type, String detail, String ip) {
        StudentAccountEvent e = base(s, type, detail);
        e.setActorStudent(true);
        e.setIpHash(hashIp(ip));
        repository.save(e);
    }

    private static StudentAccountEvent base(Student s, String type, String detail) {
        StudentAccountEvent e = new StudentAccountEvent();
        e.setStudentId(s.getId());
        e.setCoordinatorId(s.getCoordinator() == null ? null : s.getCoordinator().getId());
        e.setType(type);
        e.setDetail(detail == null ? null : detail.length() > 300 ? detail.substring(0, 300) : detail);
        e.setCreatedAt(LocalDateTime.now());
        return e;
    }

    String hashIp(String ip) {
        if (ip == null || ip.isBlank()) return null;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(ip.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return null;
        }
    }
}

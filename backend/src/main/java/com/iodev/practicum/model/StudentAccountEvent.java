package com.iodev.practicum.model;

import jakarta.persistence.*;

import java.time.LocalDateTime;

/**
 * Batch 16: talaan ng mga nangyari sa account ng student (import, setup, reset, disable, archive, edit).
 * Idinadagdag lang, hindi binabago o binubura. Walang password kailanman; ang email ay naka-mask.
 */
@Entity
@Table(name = "student_account_events", indexes = {
        @Index(name = "idx_sae_student", columnList = "student_id"),
        @Index(name = "idx_sae_coordinator", columnList = "coordinator_id")
})
public class StudentAccountEvent {

    public static final String IMPORTED = "IMPORTED";
    public static final String SETUP_COMPLETED = "SETUP_COMPLETED";
    public static final String PASSWORD_RESET = "PASSWORD_RESET";
    public static final String LOGIN_GIVEN = "LOGIN_GIVEN";
    public static final String TEMPORARY_PASSWORD_EXPIRED = "TEMPORARY_PASSWORD_EXPIRED";
    public static final String DISABLED = "DISABLED";
    public static final String ENABLED = "ENABLED";
    public static final String ARCHIVED = "ARCHIVED";
    public static final String UNARCHIVED = "UNARCHIVED";
    public static final String EDITED = "EDITED";
    public static final String EMAIL_CONFIRMED = "EMAIL_CONFIRMED";
    /** Binago ng student ang sariling Course code; detail = "luma → bago" lang */
    public static final String COURSE_CODE_CHANGED = "COURSE_CODE_CHANGED";
    public static final String RECORD_FROM_REGISTRATION = "RECORD_FROM_REGISTRATION";
    // Batch 22: pag-verify pagkatapos ng setup
    public static final String VERIFY_LINK_SENT = "VERIFY_LINK_SENT";
    public static final String VERIFY_RESENT = "VERIFY_RESENT";
    public static final String VERIFY_LINK_FAILED = "VERIFY_LINK_FAILED";
    public static final String EMAIL_VERIFIED = "EMAIL_VERIFIED";
    public static final String VERIFIED_MANUALLY = "VERIFIED_MANUALLY";
    public static final String VERIFY_EMAIL_CHANGED = "VERIFY_EMAIL_CHANGED";
    public static final String VERIFY_NOT_ME = "VERIFY_NOT_ME";
    public static final String VERIFY_MODE_SWITCHED = "VERIFY_MODE_SWITCHED";
    // Batch 38: profile photo (walang pangalan o file key sa detail)
    public static final String PHOTO_SET = "PHOTO_SET";
    public static final String PHOTO_REMOVED = "PHOTO_REMOVED";
    public static final String PHOTO_REMOVED_BY_COORDINATOR = "PHOTO_REMOVED_BY_COORDINATOR";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "coordinator_id")
    private Long coordinatorId;

    @Column(nullable = false, length = 40)
    private String type;

    /** users.id ng gumawa (coordinator); null kapag ang student mismo o ang system */
    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "actor_student", nullable = false)
    private boolean actorStudent;

    /** Iisang id para sa lahat ng row ng isang bulk na aksyon */
    @Column(name = "bulk_id", length = 36)
    private String bulkId;

    @Column(length = 300)
    private String detail;

    /** SHA-256 (may lihim ng server) ng IP ng student; null sa gawa ng coordinator */
    @Column(name = "ip_hash", length = 64)
    private String ipHash;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public StudentAccountEvent() {}

    public Long getId() { return id; }
    public Long getStudentId() { return studentId; }
    public void setStudentId(Long studentId) { this.studentId = studentId; }
    public Long getCoordinatorId() { return coordinatorId; }
    public void setCoordinatorId(Long coordinatorId) { this.coordinatorId = coordinatorId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public Long getActorUserId() { return actorUserId; }
    public void setActorUserId(Long actorUserId) { this.actorUserId = actorUserId; }
    public boolean isActorStudent() { return actorStudent; }
    public void setActorStudent(boolean actorStudent) { this.actorStudent = actorStudent; }
    public String getBulkId() { return bulkId; }
    public void setBulkId(String bulkId) { this.bulkId = bulkId; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public String getIpHash() { return ipHash; }
    public void setIpHash(String ipHash) { this.ipHash = ipHash; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}

package com.iodev.practicum.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.sql.Timestamp;

/**
 * Batch 30: kasaysayan ng ginawa ng student sa isang gawain (requirement, evaluation, weekly report, DTR):
 * Turned in, Unsubmitted, Resubmitted. Mula Batch 30 lang; ang ginawa ng coordinator ay hindi rito itinatala.
 * Ang unang TURNED_IN ang batayan ng "on time / late" (hindi ang muling pagpasa).
 */
@jakarta.persistence.EntityListeners(com.iodev.practicum.service.ArchivedSemesterGuard.class)
@Entity
@Table(name = "submission_events", indexes = @Index(name = "idx_submission_events_item",
        columnList = "student_id, scope, ref_id"))
public class SubmissionEvent {

    public static final String TURNED_IN = "TURNED_IN";
    public static final String RESUBMITTED = "RESUBMITTED";
    public static final String UNSUBMITTED = "UNSUBMITTED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    /** requirement | weekly | dtr */
    @Column(nullable = false, length = 20)
    private String scope;

    @Column(name = "ref_id", nullable = false)
    private Long refId;

    @Column(nullable = false, length = 20)
    private String action;

    /** ASSIGNED / FOR_CHECKING / CHECKED / INVALID bago ang ginawa */
    @Column(name = "previous_status", length = 20)
    private String previousStatus;

    @Column(name = "was_checked", nullable = false)
    private boolean wasChecked;

    /** DTR: ang oras noong Checked pa (bago bawiin) */
    @Column(name = "previous_hours", precision = 10, scale = 2)
    private BigDecimal previousHours;

    /** Weekly report: ang rating ng coordinator noong Checked pa (binubura sa pagbawi) */
    @Column(name = "previous_rating")
    private Integer previousRating;

    /** Kailan; ang TURNED_IN na isinulat sa pagbawi ng gawaing naipasa bago ang Batch 30 ay may lumang oras */
    @Column(name = "created_at", nullable = false, updatable = false)
    private Timestamp createdAt = new Timestamp(System.currentTimeMillis());

    public SubmissionEvent() {}

    public SubmissionEvent(Student student, String scope, Long refId, String action, String previousStatus) {
        this.student = student;
        this.scope = scope;
        this.refId = refId;
        this.action = action;
        this.previousStatus = previousStatus;
        this.wasChecked = "CHECKED".equals(previousStatus);
    }

    public Long getId() { return id; }
    public Student getStudent() { return student; }
    public String getScope() { return scope; }
    public Long getRefId() { return refId; }
    public String getAction() { return action; }
    public String getPreviousStatus() { return previousStatus; }
    public boolean isWasChecked() { return wasChecked; }
    public BigDecimal getPreviousHours() { return previousHours; }
    public void setPreviousHours(BigDecimal previousHours) { this.previousHours = previousHours; }
    public Integer getPreviousRating() { return previousRating; }
    public void setPreviousRating(Integer previousRating) { this.previousRating = previousRating; }
    public Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(Timestamp createdAt) { this.createdAt = createdAt; }
}

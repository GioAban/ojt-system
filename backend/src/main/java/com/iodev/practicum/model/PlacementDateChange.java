package com.iodev.practicum.model;

import jakarta.persistence.*;

import java.sql.Timestamp;

/**
 * Talaan ng pagbabago ng petsa ng training (simula o katapusan). Idinadagdag lang, hindi binabago o binubura.
 * history_id = ang panahon sa student_department_history na kasalukuyan noong binago (null kung wala pang company).
 */
// Batch 24: read-only kapag naka-archive ang semester (ArchivedSemesterGuard)
@jakarta.persistence.EntityListeners(com.iodev.practicum.service.ArchivedSemesterGuard.class)
@Entity
@Table(name = "placement_date_changes", indexes = @Index(name = "idx_pdc_student", columnList = "student_id"))
public class PlacementDateChange {

    public static final String START = "start";
    public static final String END = "end";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(name = "history_id")
    private Long historyId;

    @Column(nullable = false, length = 20)
    private String field;

    @Column(name = "old_value", length = 10)
    private String oldValue;

    @Column(name = "new_value", length = 10)
    private String newValue;

    @Column(name = "changed_by_user_id")
    private Long changedByUserId;

    @Column(length = 300)
    private String reason;

    @org.hibernate.annotations.CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    public PlacementDateChange() {}

    public PlacementDateChange(Long studentId, Long historyId, String field, String oldValue, String newValue,
                               Long changedByUserId, String reason) {
        this.studentId = studentId;
        this.historyId = historyId;
        this.field = field;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.changedByUserId = changedByUserId;
        this.reason = reason;
    }

    public Long getId() { return id; }
    public Long getStudentId() { return studentId; }
    public Long getHistoryId() { return historyId; }
    public String getField() { return field; }
    public String getOldValue() { return oldValue; }
    public String getNewValue() { return newValue; }
    public Long getChangedByUserId() { return changedByUserId; }
    public String getReason() { return reason; }
    public Timestamp getCreatedAt() { return createdAt; }
}

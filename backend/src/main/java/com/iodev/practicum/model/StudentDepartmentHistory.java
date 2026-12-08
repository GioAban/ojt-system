package com.iodev.practicum.model;

import jakarta.persistence.*;
import java.sql.Timestamp;

// Batch 24: read-only kapag naka-archive ang semester (ArchivedSemesterGuard)
@jakarta.persistence.EntityListeners(com.iodev.practicum.service.ArchivedSemesterGuard.class)
@Entity
@Table(name = "student_department_history")
public class StudentDepartmentHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "student_id", nullable = false)
    private Student student;

    @ManyToOne
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @Column(nullable = false)
    private String type = "initial";

    @Column(name = "started_at", nullable = false)
    private Timestamp startedAt;

    @Column(name = "ended_at")
    private Timestamp endedAt;

    // Batch 9: kasaysayan ng company (hindi binubura; bagong row bawat lipat)

    /** Pangalan ng company at department noong panahong iyon (nananatili kahit palitan o i-archive) */
    @Column(name = "company_name", length = 255)
    private String companyName;

    @Column(name = "department_name", length = 255)
    private String departmentName;

    /** users.id ng coordinator na gumawa; null = backfill o hindi alam */
    @Column(name = "changed_by_user_id")
    private Long changedByUserId;

    /** Opsyonal na dahilan ng paglipat */
    @Column(length = 300)
    private String reason;

    /** assign, bulk, application, report, backfill */
    @Column(length = 20)
    private String source;

    /** transferred, unassigned, completed */
    @Column(name = "end_reason", length = 20)
    private String endReason;

    /** true = hindi alam ang totoong simula (backfill); ang started_at ay ang petsa ng pagkagawa ng student */
    @Column(name = "start_estimated", nullable = false, columnDefinition = "TINYINT(1) NOT NULL DEFAULT 0")
    private Boolean startEstimated = false;

    // Batch 11

    /** Opsyonal na dahilan kapag inalis ang student sa company */
    @Column(name = "end_note", length = 300)
    private String endNote;

    /** Petsa ng simula at katapusan ng training sa panahong ito (kopya ng nasa student habang ito ang kasalukuyan) */
    @Column(name = "training_start")
    private java.time.LocalDate trainingStart;

    @Column(name = "training_end")
    private java.time.LocalDate trainingEnd;

    @org.hibernate.annotations.CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @org.hibernate.annotations.UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;

    public StudentDepartmentHistory() {}

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Student getStudent() { return student; }
    public void setStudent(Student student) { this.student = student; }

    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public Timestamp getStartedAt() { return startedAt; }
    public void setStartedAt(Timestamp startedAt) { this.startedAt = startedAt; }

    public Timestamp getEndedAt() { return endedAt; }
    public void setEndedAt(Timestamp endedAt) { this.endedAt = endedAt; }

    public String getCompanyName() { return companyName; }
    public void setCompanyName(String v) { this.companyName = v; }
    public String getDepartmentName() { return departmentName; }
    public void setDepartmentName(String v) { this.departmentName = v; }
    public Long getChangedByUserId() { return changedByUserId; }
    public void setChangedByUserId(Long v) { this.changedByUserId = v; }
    public String getReason() { return reason; }
    public void setReason(String v) { this.reason = v; }
    public String getSource() { return source; }
    public void setSource(String v) { this.source = v; }
    public String getEndReason() { return endReason; }
    public void setEndReason(String v) { this.endReason = v; }
    public boolean isStartEstimated() { return Boolean.TRUE.equals(startEstimated); }
    public void setStartEstimated(Boolean v) { this.startEstimated = v; }

    public Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(Timestamp createdAt) { this.createdAt = createdAt; }

    public Timestamp getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Timestamp updatedAt) { this.updatedAt = updatedAt; }

    public String getEndNote() { return endNote; }
    public void setEndNote(String v) { this.endNote = v; }
    public java.time.LocalDate getTrainingStart() { return trainingStart; }
    public void setTrainingStart(java.time.LocalDate v) { this.trainingStart = v; }
    public java.time.LocalDate getTrainingEnd() { return trainingEnd; }
    public void setTrainingEnd(java.time.LocalDate v) { this.trainingEnd = v; }
}

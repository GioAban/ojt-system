package com.iodev.practicum.model;

import jakarta.persistence.*;

import java.sql.Timestamp;

/**
 * Batch 21: talaan ng pagbabago ng "Who needs this?" ng isang requirement. Idinadagdag lang, hindi binabago o binubura.
 * affected_students = ilang student ang tumigil o nagsimulang mangailangan nito; files_kept = sa mga tumigil,
 * ilan ang may naiwang file (hindi binubura ang file).
 */
// Batch 24: read-only kapag naka-archive ang semester (ArchivedSemesterGuard)
@jakarta.persistence.EntityListeners(com.iodev.practicum.service.ArchivedSemesterGuard.class)
@Entity
@Table(name = "requirement_audience_changes", indexes = @Index(name = "idx_rac_requirement", columnList = "requirement_id"))
public class RequirementAudienceChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "requirement_id", nullable = false)
    private Long requirementId;

    @Column(name = "coordinator_id", nullable = false)
    private Long coordinatorId;

    @Column(name = "old_value", nullable = false, length = 10)
    private String oldValue;

    @Column(name = "new_value", nullable = false, length = 10)
    private String newValue;

    @Column(name = "affected_students", nullable = false)
    private Integer affectedStudents;

    @Column(name = "files_kept", nullable = false)
    private Integer filesKept;

    @Column(name = "changed_by", nullable = false)
    private String changedBy;

    @org.hibernate.annotations.CreationTimestamp
    @Column(name = "changed_at", nullable = false, updatable = false)
    private Timestamp changedAt;

    public Long getId() { return id; }
    public Long getRequirementId() { return requirementId; }
    public void setRequirementId(Long requirementId) { this.requirementId = requirementId; }
    public Long getCoordinatorId() { return coordinatorId; }
    public void setCoordinatorId(Long coordinatorId) { this.coordinatorId = coordinatorId; }
    public String getOldValue() { return oldValue; }
    public void setOldValue(String oldValue) { this.oldValue = oldValue; }
    public String getNewValue() { return newValue; }
    public void setNewValue(String newValue) { this.newValue = newValue; }
    public Integer getAffectedStudents() { return affectedStudents; }
    public void setAffectedStudents(Integer affectedStudents) { this.affectedStudents = affectedStudents; }
    public Integer getFilesKept() { return filesKept; }
    public void setFilesKept(Integer filesKept) { this.filesKept = filesKept; }
    public String getChangedBy() { return changedBy; }
    public void setChangedBy(String changedBy) { this.changedBy = changedBy; }
    public Timestamp getChangedAt() { return changedAt; }
}

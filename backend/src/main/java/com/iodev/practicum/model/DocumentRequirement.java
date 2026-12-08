package com.iodev.practicum.model;

import jakarta.persistence.*;
import java.sql.Timestamp;

// Batch 24: read-only kapag naka-archive ang semester (ArchivedSemesterGuard)
@jakarta.persistence.EntityListeners(com.iodev.practicum.service.ArchivedSemesterGuard.class)
@Entity
@Table(name = "document_requirements", uniqueConstraints = @UniqueConstraint(
        name = "uk_document_requirements_system_key",
        columnNames = {"coordinator_id", "semester_id", "system_key"}))
public class DocumentRequirement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "semester_id", nullable = false)
    private Semester semester;

    @ManyToOne
    @JoinColumn(name = "coordinator_id", nullable = false)
    private Coordinator coordinator;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String type;

    @Column(columnDefinition = "LONGTEXT")
    private String instructions;

    @Column(name = "due_date")
    private Timestamp dueDate;

    private String template;

    @Column(name = "is_archived", nullable = false)
    private Boolean isArchived = false;

    /** May laman lang sa mga built-in (tingnan ang EvaluationAccess). Null sa karaniwang requirement. */
    @Column(name = "system_key", length = 40)
    private String systemKey;

    /**
     * Batch 21: para kanino ang requirement: ALL (lahat, default), FEMALE o MALE. Tingnan ang RequirementAudience.
     * May DEFAULT 'ALL' sa database para ang lumang bersyon ng app (rollback) ay makapag-save pa rin.
     */
    @Column(name = "applies_to", length = 10, nullable = false,
            columnDefinition = "varchar(10) not null default 'ALL'")
    private String appliesTo = "ALL";

    @org.hibernate.annotations.CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private Timestamp createdAt;

    @org.hibernate.annotations.UpdateTimestamp
    @Column(name = "updated_at")
    private Timestamp updatedAt;

    public DocumentRequirement() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Semester getSemester() { return semester; }
    public void setSemester(Semester semester) { this.semester = semester; }

    public Coordinator getCoordinator() { return coordinator; }
    public void setCoordinator(Coordinator coordinator) { this.coordinator = coordinator; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public String getInstructions() { return instructions; }
    public void setInstructions(String instructions) { this.instructions = instructions; }

    public Timestamp getDueDate() { return dueDate; }
    public void setDueDate(Timestamp dueDate) { this.dueDate = dueDate; }

    public String getTemplate() { return template; }
    public void setTemplate(String template) { this.template = template; }

    public Boolean getIsArchived() { return isArchived; }
    public void setIsArchived(Boolean isArchived) { this.isArchived = isArchived; }

    public String getSystemKey() { return systemKey; }
    public void setSystemKey(String systemKey) { this.systemKey = systemKey; }

    public String getAppliesTo() { return appliesTo; }
    public void setAppliesTo(String appliesTo) { this.appliesTo = appliesTo; }

    public Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(Timestamp createdAt) { this.createdAt = createdAt; }

    public Timestamp getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Timestamp updatedAt) { this.updatedAt = updatedAt; }
}
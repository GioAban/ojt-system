package com.iodev.practicum.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.sql.Timestamp;

/**
 * Batch 13: talaan ng pagbabago ng required hours. Idinadagdag lang, hindi binabago o binubura.
 * kind: "program" (binago ng director ang program; students_updated = ilang student na sumusunod sa program ang
 * nagbago), "student" (custom na halaga ng coordinator), "reset" (ibinalik sa program) o "backfill" (unang pag-start).
 */
// Batch 24: read-only kapag naka-archive ang semester (ArchivedSemesterGuard)
@jakarta.persistence.EntityListeners(com.iodev.practicum.service.ArchivedSemesterGuard.class)
@Entity
@Table(name = "required_hours_changes", indexes = {
        @Index(name = "idx_rhc_student", columnList = "student_id"),
        @Index(name = "idx_rhc_program", columnList = "program_id")})
public class RequiredHoursChange {

    public static final String PROGRAM = "program";
    public static final String STUDENT = "student";
    public static final String RESET = "reset";
    public static final String BACKFILL = "backfill";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "program_id")
    private Long programId;

    @Column(name = "student_id")
    private Long studentId;

    @Column(nullable = false, length = 10)
    private String kind;

    @Column(name = "old_hours", precision = 10, scale = 2)
    private BigDecimal oldHours;

    @Column(name = "new_hours", precision = 10, scale = 2)
    private BigDecimal newHours;

    @Column(name = "students_updated", nullable = false)
    private int studentsUpdated;

    @Column(name = "changed_by_email", length = 255)
    private String changedByEmail;

    @Column(name = "changed_by_role", length = 20)
    private String changedByRole;

    @org.hibernate.annotations.CreationTimestamp
    @Column(name = "changed_at", updatable = false)
    private Timestamp changedAt;

    public RequiredHoursChange() {}

    public RequiredHoursChange(Long programId, Long studentId, String kind, BigDecimal oldHours, BigDecimal newHours,
                               int studentsUpdated, String changedByEmail, String changedByRole) {
        this.programId = programId;
        this.studentId = studentId;
        this.kind = kind;
        this.oldHours = oldHours;
        this.newHours = newHours;
        this.studentsUpdated = studentsUpdated;
        this.changedByEmail = changedByEmail;
        this.changedByRole = changedByRole;
    }

    public Long getId() { return id; }
    public Long getProgramId() { return programId; }
    public Long getStudentId() { return studentId; }
    public String getKind() { return kind; }
    public BigDecimal getOldHours() { return oldHours; }
    public BigDecimal getNewHours() { return newHours; }
    public int getStudentsUpdated() { return studentsUpdated; }
    public String getChangedByEmail() { return changedByEmail; }
    public String getChangedByRole() { return changedByRole; }
    public Timestamp getChangedAt() { return changedAt; }
}
